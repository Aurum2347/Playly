package com.playly.player.playback

/**
 * Counts listening for the statistics (desktop parity): real time heard per track, and one
 * "play" once the track has run for 30 s or half its length, whichever is shorter. The
 * threshold is in track time, so at 2x a track counts after half the real time.
 *
 * Pure bookkeeping on an elapsed-time clock; the service feeds it events and writes the
 * [Chunk]s it returns. Pauses, calls and buffering stop the count (the service reports them as
 * not playing); a seek does not add time.
 */
internal class ListeningTracker(private val clock: () -> Long) {
    /** Heard time to add to [trackId]'s day; [play] is true once per track start. */
    data class Chunk(val trackId: Long, val millis: Long, val play: Boolean)

    private var trackId: Long? = null
    private var playing = false
    private var since = 0L
    private var speed = 1f
    private var durationMs = 0L
    private var heardTrackMs = 0L
    private var counted = false

    /** A different track (or the same one again, e.g. repeat one) starts from zero. */
    fun newTrack(id: Long?, isPlaying: Boolean, duration: Long): Chunk? {
        val chunk = flush()
        trackId = id
        heardTrackMs = 0
        counted = false
        durationMs = duration.coerceAtLeast(0)
        playing = isPlaying && id != null
        since = clock()
        return chunk
    }

    fun setPlaying(isPlaying: Boolean): Chunk? {
        val chunk = flush()
        playing = isPlaying && trackId != null
        since = clock()
        return chunk
    }

    /** Book what was heard at the old speed before switching. */
    fun setSpeed(value: Float): Chunk? {
        val chunk = flush()
        speed = value.coerceAtLeast(0.1f)
        return chunk
    }

    /** The duration often becomes known only after the track change. */
    fun setDuration(duration: Long) {
        if (duration > 0) durationMs = duration
    }

    /** Books the time since the last flush; null when nothing was heard. */
    fun flush(): Chunk? {
        val id = trackId ?: return null
        val now = clock()
        val elapsed = now - since
        since = now
        if (!playing || elapsed <= 0) return null
        heardTrackMs += (elapsed * speed).toLong()
        val play = !counted && heardTrackMs >= thresholdMs()
        if (play) counted = true
        return Chunk(id, elapsed, play)
    }

    private fun thresholdMs(): Long = if (durationMs > 0) minOf(PLAY_THRESHOLD_MS, durationMs / 2) else PLAY_THRESHOLD_MS

    companion object {
        const val PLAY_THRESHOLD_MS = 30_000L
    }
}
