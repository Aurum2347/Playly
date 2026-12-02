package com.playly.player.data.transfer

import com.playly.player.data.db.TrackEntity
import kotlin.math.abs

/** What the dedupe compares for a track already in the library. */
data class LibraryKey(
    val fileName: String?,
    val size: Long,
    val durationMs: Long,
    val title: String?,
    val artist: String?,
    val sha256: String? = null,
) {
    companion object {
        fun of(track: TrackEntity) = LibraryKey(
            fileName = track.fileName, size = track.sizeBytes, durationMs = track.durationMs,
            title = track.title, artist = track.artist,
        )
    }
}

data class DedupeResult(val new: List<PackTrack>, val present: List<PackTrack>)

/**
 * Splits pack tracks into new and already present. When both sides know a SHA-256 it alone
 * decides. Otherwise a track is present when the library has the same file name (ignoring
 * case) with the same size, or the same title and artist (ignoring case and spacing) with a
 * duration within [DURATION_SLACK_MS]. A track listed twice in the pack counts once.
 */
object PackDedupe {
    const val DURATION_SLACK_MS = 2_000L

    /** File-name and title indexes; a pair of tracks that both know a SHA never meets here. */
    private class Index {
        val files = HashSet<Pair<String, Long>>()
        val names = HashMap<Pair<String, String>, MutableList<Long>>()

        fun add(fileName: String?, size: Long, title: String?, artist: String?, duration: Long) {
            fileKey(fileName)?.let { files += it to size }
            nameKey(title, artist)?.let { names.getOrPut(it) { mutableListOf() } += duration }
        }

        fun has(t: PackTrack): Boolean {
            if (fileKey(t.fileName)?.let { (it to t.size) in files } == true) return true
            val durations = nameKey(t.title, t.artist)?.let { names[it] } ?: return false
            return t.durationMs > 0 && durations.any { it > 0 && abs(it - t.durationMs) <= DURATION_SLACK_MS }
        }
    }

    fun split(tracks: List<PackTrack>, library: List<LibraryKey>): DedupeResult {
        val shas = HashSet<String>()
        val all = Index()
        val withoutSha = Index()
        fun remember(sha: String?, fileName: String?, size: Long, title: String?, artist: String?, duration: Long) {
            all.add(fileName, size, title, artist, duration)
            if (sha == null) withoutSha.add(fileName, size, title, artist, duration) else shas += sha.lowercase()
        }
        for (l in library) remember(l.sha256, l.fileName, l.size, l.title, l.artist, l.durationMs)
        val new = ArrayList<PackTrack>()
        val present = ArrayList<PackTrack>()
        for (t in tracks) {
            val found = if (t.sha256 != null) t.sha256.lowercase() in shas || withoutSha.has(t) else all.has(t)
            if (found) present += t else new += t
            remember(t.sha256, t.fileName, t.size, t.title, t.artist, t.durationMs)
        }
        return DedupeResult(new, present)
    }

    private fun fileKey(fileName: String?) = fileName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun nameKey(title: String?, artist: String?): Pair<String, String>? {
        val t = title?.normalized()?.takeIf { it.isNotEmpty() } ?: return null
        return t to artist?.normalized().orEmpty()
    }

    private val spaces = Regex("\\s+")

    private fun String.normalized() = trim().lowercase().replace(spaces, " ")
}
