package com.playly.player.data.transfer

import com.playly.player.data.library.importing.MoveFileSystem
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Writes what the reader extracts into the target music folder (2.2 S2c): the audio under a free
 * name, its `.lrc` beside it, the cover kept in memory for the app's custom covers. Every document
 * it creates is recorded before it is written, so [rollback] removes half-written files too.
 */
class PackImportSink(
    private val fs: MoveFileSystem,
    private val output: (String) -> OutputStream,
    existingNames: List<String>,
    private val onTrack: (PackTrack) -> Unit = {},
) : PackSink {
    private val taken = existingNames.mapTo(HashSet()) { it.lowercase() }
    private val names = HashMap<String, String>()

    /** Entry path → document uri of the copied audio, in copy order. */
    val audio = LinkedHashMap<String, String>()

    /** `.lrc` documents written. */
    val lyricsFiles = ArrayList<String>()

    /** Audio document uri → cover bytes. */
    val covers = LinkedHashMap<String, ByteArray>()

    override fun track(track: PackTrack, data: InputStream) {
        onTrack(track)
        val name = PackImportRules.targetName(PackImportRules.fileNameOf(track), track.lyricsPath != null, taken)
        taken += name.lowercase()
        if (track.lyricsPath != null) taken += PackImportRules.lyricsName(name).lowercase()
        val uri = fs.createTarget(name, null) ?: throw IOException("Cannot create $name")
        audio[track.path] = uri
        names[track.path] = name
        output(uri).use { data.copyTo(it, BUFFER) }
    }

    override fun lyrics(track: PackTrack, text: String) {
        val audioName = names[track.path] ?: return
        val name = PackImportRules.lyricsName(audioName)
        // Lyrics are a bonus: a folder that refuses them still gets the track.
        val uri = try {
            fs.createTarget(name, LRC_TYPE)
        } catch (_: Exception) {
            null
        } ?: return
        lyricsFiles += uri
        try {
            output(uri).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        } catch (_: IOException) {
            fs.delete(uri)
            lyricsFiles -= uri
        }
    }

    override fun cover(track: PackTrack, data: InputStream) {
        val uri = audio[track.path] ?: return
        covers[uri] = data.readBytes()
    }

    /** Deletes every document made so far; returns how many could not be deleted. */
    fun rollback(): Int = (audio.values + lyricsFiles).count { !fs.delete(it) }

    private companion object {
        const val BUFFER = 64 * 1024
        const val LRC_TYPE = "application/octet-stream"
    }
}
