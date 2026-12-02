package com.playly.player.data.transfer

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One track to pack. [openStream] is called twice (hash pass, then copy pass). */
interface PackSource {
    val title: String
    val artist: String?
    val album: String?
    val durationMs: Long
    /** Original file name; its extension names the entry. */
    val fileName: String
    /** Expected size, used for progress only (the real size is measured). */
    val size: Long
    fun openStream(): InputStream
    /** LRC/plain lyrics text when the app has them cheaply at hand. */
    fun lyrics(): String? = null
    /** Cover extension such as "jpg" when [openCover] has one. */
    val coverExtension: String? get() = null
    fun openCover(): InputStream? = null
}

/** Progress in bytes; [total] covers both passes over the audio. */
fun interface PackProgress {
    fun onProgress(done: Long, total: Long)
}

class PackWriter(
    private val app: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Planned(val source: PackSource, val track: PackTrack, val crc: Long, val lyrics: String?)

    /**
     * Writes the pack to [out] (left open). Throws [CancellationException] when [isCancelled]
     * turns true; the caller then deletes the partial file. Returns the manifest written.
     */
    fun write(
        out: OutputStream,
        sources: List<PackSource>,
        title: String? = null,
        playlist: String? = null,
        progress: PackProgress = PackProgress { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): PackManifest {
        val total = sources.sumOf { it.size.coerceAtLeast(0) } * 2
        var done = 0L
        val tick = { n: Int -> done += n; progress.onProgress(done, maxOf(total, done)) }
        val used = HashSet<String>()
        val planned = sources.mapIndexed { i, s ->
            val base = PlaylyPack.baseName(i, sources.size, s.artist, s.title, used)
            val crc = CRC32()
            val sha = MessageDigest.getInstance("SHA-256")
            var size = 0L
            s.openStream().use { input ->
                pump(input, isCancelled) { buf, n -> crc.update(buf, 0, n); sha.update(buf, 0, n); size += n; tick(n) }
            }
            val lyrics = s.lyrics()?.takeIf { it.isNotBlank() }
            // Only a cover that opens now is listed; a missing entry later is tolerated by the reader.
            val cover = s.coverExtension?.let { PlaylyPack.extension("x.$it") }
                ?.takeIf { s.openCover()?.use { true } == true }
            val track = PackTrack(
                path = PlaylyPack.entry(PlaylyPack.TRACKS_DIR, base, PlaylyPack.extension(s.fileName)),
                title = s.title, artist = s.artist, album = s.album, durationMs = s.durationMs,
                size = size, sha256 = sha.digest().toHex(), fileName = s.fileName,
                lyricsPath = lyrics?.let { PlaylyPack.entry(PlaylyPack.LYRICS_DIR, base, "lrc") },
                coverPath = cover?.let { PlaylyPack.entry(PlaylyPack.COVERS_DIR, base, it) },
            )
            Planned(s, track, crc.value, lyrics)
        }
        val manifest = PackManifest(
            format = PlaylyPack.FORMAT, version = PlaylyPack.VERSION, createdAt = clock(),
            app = app, title = title, playlist = playlist, tracks = planned.map { it.track },
        )
        val zip = ZipOutputStream(out)
        zip.putText(PlaylyPack.MANIFEST, PlaylyPack.json.encodeToString(PackManifest.serializer(), manifest))
        zip.putText(PlaylyPack.README, PlaylyPack.README_TEXT)
        for (p in planned) {
            zip.putNextEntry(ZipEntry(p.track.path).apply {
                method = ZipEntry.STORED
                size = p.track.size
                compressedSize = p.track.size
                crc = p.crc
            })
            // A file that changed between the passes fails closeEntry with a ZipException.
            p.source.openStream().use { input -> pump(input, isCancelled) { buf, n -> zip.write(buf, 0, n); tick(n) } }
            zip.closeEntry()
            p.lyrics?.let { zip.putText(p.track.lyricsPath!!, it) }
            p.track.coverPath?.let { path ->
                val bytes = p.source.openCover()?.use { it.readBytes() }
                if (bytes != null && bytes.size <= MAX_COVER) zip.putStored(path, bytes)
            }
        }
        zip.finish()
        zip.flush()
        return manifest
    }

    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name).apply { method = ZipEntry.DEFLATED })
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipOutputStream.putStored(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            crc = CRC32().apply { update(bytes) }.value
        })
        write(bytes)
        closeEntry()
    }

    companion object {
        internal const val BUFFER = 64 * 1024
        /** Same cap the reader applies to a cover entry. */
        const val MAX_COVER = 16 * 1024 * 1024

        internal inline fun pump(input: InputStream, isCancelled: () -> Boolean, block: (ByteArray, Int) -> Unit) {
            val buf = ByteArray(BUFFER)
            while (true) {
                if (isCancelled()) throw CancellationException("pack cancelled")
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) block(buf, n)
            }
        }

        internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
