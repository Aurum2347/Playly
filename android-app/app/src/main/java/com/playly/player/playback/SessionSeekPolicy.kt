package com.playly.player.playback

import androidx.media3.common.C

/**
 * What the media session shows the system controls about the current track's length and
 * seeking (2.3: the HyperOS shade lost its seek bar and squeezed the buttons whenever the
 * session reported an unknown duration or no seek, even for a moment).
 *
 * The player's own values win once known; until then (a new item still being prepared, a file
 * without a seek table) the length read from the library stands in, so the controls keep their
 * seek bar. Pure, so it is unit-tested.
 */
internal object SessionSeekPolicy {
    /** Shortest library length trusted as a real one. */
    const val MIN_KNOWN_MS = 1_000L

    /** The duration to expose: the player's when known, else the library's, else unknown. */
    fun duration(playerDurationMs: Long, libraryDurationMs: Long?): Long = when {
        playerDurationMs != C.TIME_UNSET && playerDurationMs > 0 -> playerDurationMs
        libraryDurationMs != null && libraryDurationMs >= MIN_KNOWN_MS -> libraryDurationMs
        else -> playerDurationMs
    }

    /**
     * Whether seeking in the current item is offered. Local files are always seekable once their
     * length is known, so a transient "not seekable" (placeholder before prepare) is bridged.
     * Not for an idle/ended player or when there is no current item.
     */
    fun seekable(playerSeekable: Boolean, hasCurrentItem: Boolean, active: Boolean, libraryDurationMs: Long?): Boolean =
        playerSeekable || (hasCurrentItem && active && libraryDurationMs != null && libraryDurationMs >= MIN_KNOWN_MS)
}
