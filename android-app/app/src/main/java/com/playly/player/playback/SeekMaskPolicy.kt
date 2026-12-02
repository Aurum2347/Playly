package com.playly.player.playback

import androidx.media3.common.Player

/**
 * Hides the short "buffering" blip of a seek inside the current track from the media session.
 *
 * Every seek makes ExoPlayer go READY -> BUFFERING -> READY for a few dozen ms. Media3 turns each
 * state change into a platform PlaybackState change AND a re-posted notification, so a single tap
 * on the shade seek bar produced two notification updates and a moment of STATE_BUFFERING with
 * speed 0. Stock SystemUI recovers; HyperOS kept the buffering frame and dropped its seek bar
 * (2.3 phone test). With the mask the system controls see only a position jump: the state stays
 * READY, isPlaying follows playWhenReady, and nothing re-posts the notification.
 *
 * A seek on a track that really keeps loading is shown honestly after [WINDOW_MS]. Pure, so it is
 * unit-tested.
 */
internal object SeekMaskPolicy {
    /** How long a seek may buffer before the session reports it. */
    const val WINDOW_MS = 1_500L

    /** A seek masks only when the track was ready and stays the same item. */
    fun starts(stateBefore: Int, sameItem: Boolean): Boolean = sameItem && stateBefore == Player.STATE_READY

    /** Whether the real state is still the masked seek blip. */
    fun masking(realState: Int, maskIndex: Int, currentIndex: Int, untilMs: Long, nowMs: Long): Boolean =
        realState == Player.STATE_BUFFERING && maskIndex >= 0 && maskIndex == currentIndex && nowMs < untilMs

    fun state(realState: Int, masking: Boolean): Int = if (masking) Player.STATE_READY else realState

    fun isPlaying(realIsPlaying: Boolean, masking: Boolean, playWhenReady: Boolean, suppression: Int): Boolean =
        if (masking) playWhenReady && suppression == Player.PLAYBACK_SUPPRESSION_REASON_NONE else realIsPlaying
}
