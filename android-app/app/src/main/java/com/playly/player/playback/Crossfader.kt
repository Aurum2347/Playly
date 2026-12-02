package com.playly.player.playback

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.playly.player.playback.audio.PlaylyAudioProcessor
import com.playly.player.playback.audio.SoundParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Pure timing rules of the crossfade, for tests. */
internal object CrossfadeRules {
    /** A track must be at least this many times the fade long, or it plays without one. */
    const val MIN_TRACK_FACTOR = 2.5

    /** Equal power: the two volumes squared always add up to 1, so the middle never dips. */
    fun incoming(progress: Float): Float = sin(progress.coerceIn(0f, 1f) * PI.toFloat() / 2)

    fun outgoing(progress: Float): Float = cos(progress.coerceIn(0f, 1f) * PI.toFloat() / 2)

    /** Whether a track of [durationMs] may fade into the next one over [fadeMs]. */
    fun fits(durationMs: Long, fadeMs: Long): Boolean =
        fadeMs > 0 && durationMs != C.TIME_UNSET && durationMs >= fadeMs * MIN_TRACK_FACTOR
}

/**
 * Crossfade on top of the one ExoPlayer the session owns. Shortly before a track ends naturally,
 * its last seconds move to a short-lived second player that fades them out, while the main
 * player goes on to the next item and fades in. Queue, notification and controls never leave
 * the main player. A pause, a skip or an error during the fade just ends it at full volume.
 * Main thread only.
 */
@OptIn(UnstableApi::class)
internal class Crossfader(
    private val context: Context,
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    /** May the next natural track change fade? (false e.g. with "stop at end of track"). */
    private val allowed: () -> Boolean,
    /** Sets the main player's crossfade share of its volume (the sleep timer owns the other). */
    private val setIncomingVolume: (Float) -> Unit,
    /** The sleep timer's volume, applied to the fading tail too. */
    private val masterVolume: () -> Float,
) {
    var fadeMs: Long = 0
        set(value) {
            field = value
            if (value <= 0) cancel()
            reschedule()
        }

    var soundParams: SoundParams = SoundParams.OFF
        set(value) {
            field = value
            tailProcessor?.params = value
        }

    private var watchJob: Job? = null
    private var fadeJob: Job? = null
    private var tail: ExoPlayer? = null
    private var tailProcessor: PlaylyAudioProcessor? = null

    /** True between our own skip to the next item and its transition event. */
    private var ownTransition = false

    val fading: Boolean get() = fadeJob != null

    /** Watches the position of the current track; call on play/pause, seeks and item changes. */
    fun reschedule() {
        watchJob?.cancel()
        watchJob = null
        if (fadeMs <= 0 || fading || !player.isPlaying) return
        watchJob = scope.launch {
            while (isActive) {
                if (!CrossfadeRules.fits(player.duration, fadeMs) || !player.hasNextMediaItem() || player.repeatMode == Player.REPEAT_MODE_ONE) {
                    return@launch
                }
                val lead = leftMs() - fadeMs - PREPARE_LEAD_MS
                if (lead <= 0) {
                    if (allowed()) start()
                    return@launch
                }
                delay(lead.coerceIn(MIN_POLL_MS, MAX_POLL_MS))
            }
        }
    }

    /** The main player moved to another item; an outside skip ends the fade. */
    fun onItemTransition() {
        if (ownTransition) {
            ownTransition = false
        } else if (fading) {
            cancel()
        }
        reschedule()
    }

    /** The user paused (or focus was lost): stop the tail and leave the next track at full volume. */
    fun onPaused() {
        cancel()
        watchJob?.cancel()
        watchJob = null
    }

    fun release() {
        cancel()
        watchJob?.cancel()
    }

    private fun start() {
        val item = player.currentMediaItem ?: return
        val position = player.currentPosition
        val processor = PlaylyAudioProcessor(feedsSpectrum = false).also { it.params = soundParams }
        val second = ExoPlayer.Builder(context, renderersFactory(processor))
            .setMediaSourceFactory(LocalMediaSources.factory(context))
            // The main player keeps audio focus; the tail only finishes what was already playing.
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                false,
            )
            .build()
        tail = second
        tailProcessor = processor
        second.playbackParameters = player.playbackParameters
        second.skipSilenceEnabled = player.skipSilenceEnabled
        second.volume = 0f
        second.setMediaItem(item, position)
        second.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = cancel()
        })
        second.prepare()
        fadeJob = scope.launch {
            // Wait until the tail can play, so the outgoing track has no gap; give up after a while.
            var waited = 0L
            while (second.playbackState != Player.STATE_READY && waited < READY_TIMEOUT_MS) {
                delay(STEP_MS)
                waited += STEP_MS
            }
            if (second.playbackState != Player.STATE_READY || !player.isPlaying) {
                finish()
                return@launch
            }
            // The tail runs silently alongside the main player, so at the hand-over the outgoing
            // track goes on without a gap (a seek at that moment would leave one).
            second.volume = 0f
            second.seekTo(player.currentPosition)
            second.play()
            while (leftMs() > fadeMs && player.isPlaying) delay(STEP_MS)
            if (!second.isPlaying || !player.isPlaying || !player.hasNextMediaItem()) {
                finish()
                return@launch
            }
            val length = leftMs().coerceIn(STEP_MS, fadeMs)
            second.volume = masterVolume()
            setIncomingVolume(0f)
            ownTransition = true
            player.seekToNextMediaItem()
            val startedAt = SystemClock.elapsedRealtime()
            while (isActive) {
                // A call or a navigation prompt took the audio: the old track must not go on under it.
                if (player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) break
                val progress = (SystemClock.elapsedRealtime() - startedAt).toFloat() / length
                second.volume = CrossfadeRules.outgoing(progress) * masterVolume()
                setIncomingVolume(CrossfadeRules.incoming(progress))
                if (progress >= 1f || second.playbackState == Player.STATE_ENDED) break
                // Each volume change goes out to every session controller: a few steps a second
                // sound smooth and keep the notification and the app from churning.
                delay(VOLUME_STEP_MS)
            }
            finish()
            // The new track may fade into the one after it in turn.
            reschedule()
        }
    }

    /** Real time left in the current item, with the playback speed. */
    private fun leftMs(): Long {
        val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
        return ((player.duration - player.currentPosition) / speed).toLong()
    }

    private fun cancel() {
        fadeJob?.cancel()
        finish()
    }

    private fun finish() {
        fadeJob = null
        tail?.release()
        tail = null
        tailProcessor = null
        setIncomingVolume(1f)
    }

    private fun renderersFactory(processor: PlaylyAudioProcessor) = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(processor))
                .build()
    }

    private companion object {
        const val STEP_MS = 40L
        const val VOLUME_STEP_MS = 150L
        const val MIN_POLL_MS = 40L
        const val MAX_POLL_MS = 1_000L
        const val READY_TIMEOUT_MS = 1_500L
        /** The tail player is prepared this long before the fade, so it is ready in time. */
        const val PREPARE_LEAD_MS = 1_000L
    }
}
