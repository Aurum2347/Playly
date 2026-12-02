package com.playly.player.data.transfer

import android.content.ContentResolver
import android.net.Uri
import com.playly.player.data.transfer.PackWriter.Companion.toHex
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Reads `.playly` packs. [open] must return a fresh stream each call: a pack whose manifest is
 * not the first entry (re-zipped by hand) is read in two passes.
 */
class PackReader(private val limits: PackLimits = PackLimits()) {

    /** The manifest only; stops reading as soon as it is found. */
    fun peek(open: () -> InputStream): PackManifest = open().use { raw ->
        val zip = ZipInputStream(raw.buffered(PackWriter.BUFFER))
        var entry = zip.next(false)
        while (entry != null && entry.name != PlaylyPack.MANIFEST) entry = zip.next(true)
        if (entry == null) throw PackException.NotAPack()
        parse(zip)
    }

    /**
     * Extracts the tracks [include] accepts into [sink], in zip order. Progress counts the
     * wanted audio bytes. Throws [java.util.concurrent.CancellationException] on cancel.
     */
    fun read(
        open: () -> InputStream,
        sink: PackSink,
        include: (PackTrack) -> Boolean = { true },
        progress: PackProgress = PackProgress { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): PackReadResult {
        open().use { raw ->
            val zip = ZipInputStream(raw.buffered(PackWriter.BUFFER))
            val first = zip.next(false) ?: throw PackException.NotAPack()
            if (first.name == PlaylyPack.MANIFEST) {
                return extract(zip, parse(zip), sink, include, progress, isCancelled)
            }
        }
        val manifest = peek(open)
        return open().use { raw ->
            extract(ZipInputStream(raw.buffered(PackWriter.BUFFER)), manifest, sink, include, progress, isCancelled)
        }
    }

    private fun extract(
        zip: ZipInputStream, manifest: PackManifest, sink: PackSink, include: (PackTrack) -> Boolean,
        progress: PackProgress, isCancelled: () -> Boolean,
    ): PackReadResult {
        val wanted = manifest.tracks.filter(include)
        val byPath = wanted.associateBy { it.path }
        val byLyrics = wanted.filter { it.lyricsPath != null }.associateBy { it.lyricsPath!! }
        val byCover = wanted.filter { it.coverPath != null }.associateBy { it.coverPath!! }
        val total = wanted.sumOf { it.size }
        var done = 0L
        val tick = { n: Int -> done += n; progress.onProgress(done, maxOf(total, done)) }
        val extracted = LinkedHashSet<String>()
        while (true) {
            val entry = zip.next(true) ?: break
            val name = entry.name
            if (!PlaylyPack.isSafePath(name.removeSuffix("/"))) throw PackException.Corrupt("unsafe entry name")
            if (entry.isDirectory || name == PlaylyPack.MANIFEST) continue
            byPath[name]?.takeIf { it.path !in extracted }?.let { track ->
                val digest = track.sha256?.let { MessageDigest.getInstance("SHA-256") }
                val data = CountingInput(zip, track.size, digest, isCancelled, tick)
                sink.track(track, data)
                data.drain()
                if (data.count != track.size) throw PackException.Corrupt("truncated ${track.path}")
                if (digest != null && !digest.digest().toHex().equals(track.sha256, ignoreCase = true)) {
                    throw PackException.Corrupt("checksum mismatch ${track.path}")
                }
                extracted += track.path
            }
            byLyrics[name]?.takeIf { it.path in extracted }?.let { track ->
                zip.readAtMost(limits.maxLyricsBytes)?.let { sink.lyrics(track, String(it, Charsets.UTF_8)) }
            }
            byCover[name]?.takeIf { it.path in extracted }?.let { track ->
                val data = CountingInput(zip, limits.maxCoverBytes, null, isCancelled) {}
                sink.cover(track, data)
            }
        }
        return PackReadResult(manifest, wanted.filter { it.path in extracted }, wanted.filter { it.path !in extracted })
    }

    private fun parse(zip: ZipInputStream): PackManifest {
        val bytes = zip.readAtMost(limits.maxManifestBytes) ?: throw PackException.Corrupt("manifest too large")
        val obj = try {
            PlaylyPack.json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
        } catch (e: IllegalArgumentException) {
            throw PackException.Corrupt("manifest is not JSON")
        }
        val format = (obj["format"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        if (format != PlaylyPack.FORMAT) throw PackException.NotAPack()
        val version = runCatching { obj["version"]?.jsonPrimitive?.intOrNull }.getOrNull()
            ?: throw PackException.Corrupt("no version")
        if (version > PlaylyPack.VERSION) throw PackException.UnsupportedVersion(version)
        if (version < 1) throw PackException.Corrupt("bad version")
        val manifest = try {
            PlaylyPack.json.decodeFromJsonElement(PackManifest.serializer(), obj)
        } catch (e: IllegalArgumentException) {
            throw PackException.Corrupt("bad manifest")
        }
        validate(manifest)
        return manifest
    }

    private fun validate(m: PackManifest) {
        if (m.tracks.size > limits.maxTracks) throw PackException.Corrupt("too many tracks")
        val paths = HashSet<String>()
        fun check(path: String?, dir: String) {
            if (path == null) return
            if (!path.startsWith(dir) || !PlaylyPack.isSafePath(path)) throw PackException.Corrupt("unsafe path")
            if (!paths.add(path)) throw PackException.Corrupt("duplicate path")
        }
        for (t in m.tracks) {
            check(t.path, PlaylyPack.TRACKS_DIR)
            check(t.lyricsPath, PlaylyPack.LYRICS_DIR)
            check(t.coverPath, PlaylyPack.COVERS_DIR)
            if (t.size !in 0..limits.maxTrackBytes) throw PackException.Corrupt("bad size")
        }
    }

    /** Next entry; a broken zip is [PackException.NotAPack] before any entry, else Corrupt. */
    private fun ZipInputStream.next(seen: Boolean): ZipEntry? = try {
        nextEntry
    } catch (e: PackException) {
        throw e
    } catch (e: IOException) {
        if (seen) throw PackException.Corrupt(e.message ?: "bad zip") else throw PackException.NotAPack()
    } catch (e: IllegalArgumentException) {
        // Malformed entry names (bad UTF-8) surface as IllegalArgumentException.
        if (seen) throw PackException.Corrupt("bad entry name") else throw PackException.NotAPack()
    }
}

fun ContentResolver.packStream(uri: Uri): () -> InputStream =
    { openInputStream(uri) ?: throw FileNotFoundException(uri.toString()) }
