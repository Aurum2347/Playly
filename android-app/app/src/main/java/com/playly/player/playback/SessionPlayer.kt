package com.playly.player.playback

import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi

/**
 * The player as the media session (notification, shade, lock screen, Bluetooth) sees it.
 * Everything is forwarded, except that while the real player does not know the current track's
 * length or seekability yet (a new item before prepare, a file without a seek table) the length
 * read from the library is shown and seeking stays offered: system players such as the HyperOS
 * shade otherwise drop the seek bar and squeeze the buttons, and do not always recover (2.3).
 * Decisions live in [SessionSeekPolicy].
 */
@UnstableApi
internal class SessionPlayer(player: Player) : ForwardingPlayer(player) {
    private val listeners = HashMap<Player.Listener, Patching>()

    private fun libraryDurationMs(): Long? = wrappedPlayer.currentMediaItem?.mediaMetadata?.durationMs

    private fun bridgesSeek(): Boolean {
        val p = wrappedPlayer
        val active = p.playbackState == Player.STATE_BUFFERING || p.playbackState == Player.STATE_READY
        return !p.isPlayingAd && SessionSeekPolicy.seekable(false, p.currentMediaItem != null, active, libraryDurationMs())
    }

    private fun patch(commands: Player.Commands): Player.Commands =
        if (commands.contains(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) || !bridgesSeek()) commands
        else commands.buildUpon().add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM).build()

    // Seek blip mask (SeekMaskPolicy): item index the seek was made on, and until when it holds.
    private var maskIndex = -1
    private var maskUntilMs = 0L
    private val handler by lazy { Handler(wrappedPlayer.applicationLooper) }
    private val expireMask = Runnable {
        maskIndex = -1
        synchronized(listeners) { listeners.values.toList() }.forEach { it.syncAfterMask() }
    }

    private fun masking(): Boolean = SeekMaskPolicy.masking(
        wrappedPlayer.playbackState, maskIndex, wrappedPlayer.currentMediaItemIndex, maskUntilMs, SystemClock.uptimeMillis(),
    )

    private fun beginMask(sameItem: Boolean) {
        if (!SeekMaskPolicy.starts(wrappedPlayer.playbackState, sameItem)) return
        maskIndex = wrappedPlayer.currentMediaItemIndex
        maskUntilMs = SystemClock.uptimeMillis() + SeekMaskPolicy.WINDOW_MS
        handler.removeCallbacks(expireMask)
        handler.postDelayed(expireMask, SeekMaskPolicy.WINDOW_MS + 20)
    }

    private fun settleMask(realState: Int) {
        if (maskIndex >= 0 && realState != Player.STATE_BUFFERING) {
            maskIndex = -1
            handler.removeCallbacks(expireMask)
        }
    }

    override fun getPlaybackState(): Int = SeekMaskPolicy.state(super.getPlaybackState(), masking())

    override fun isPlaying(): Boolean = SeekMaskPolicy.isPlaying(
        super.isPlaying(), masking(), wrappedPlayer.playWhenReady, wrappedPlayer.playbackSuppressionReason,
    )

    override fun seekTo(positionMs: Long) { beginMask(true); super.seekTo(positionMs) }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        beginMask(mediaItemIndex == wrappedPlayer.currentMediaItemIndex)
        super.seekTo(mediaItemIndex, positionMs)
    }

    override fun seekToDefaultPosition() { beginMask(true); super.seekToDefaultPosition() }
    override fun seekBack() { beginMask(true); super.seekBack() }
    override fun seekForward() { beginMask(true); super.seekForward() }

    override fun getDuration(): Long = SessionSeekPolicy.duration(super.getDuration(), libraryDurationMs())

    override fun isCurrentMediaItemSeekable(): Boolean = super.isCurrentMediaItemSeekable() || bridgesSeek()

    override fun getAvailableCommands(): Player.Commands = patch(super.getAvailableCommands())

    override fun isCommandAvailable(command: Int): Boolean =
        super.isCommandAvailable(command) || (command == COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM && bridgesSeek())

    override fun addListener(listener: Player.Listener) {
        val patching = Patching(listener)
        synchronized(listeners) { listeners.put(listener, patching) }?.let { super.removeListener(it) }
        super.addListener(patching)
    }

    override fun removeListener(listener: Player.Listener) {
        synchronized(listeners) { listeners.remove(listener) }?.let { super.removeListener(it) }
    }

    /**
     * Forwards every callback and hands out the patched commands, also when only the bridge
     * changed them. Spelled out on purpose: Kotlin's `by` delegation skips Java default methods,
     * and every Player.Listener method is one (a delegated listener got no isPlaying changes).
     */
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    private inner class Patching(private val inner: Player.Listener) : Player.Listener {
        // What the listener reads when it registers.
        private var delivered: Player.Commands = getAvailableCommands()

        private fun deliver(commands: Player.Commands) {
            if (commands == delivered) return
            delivered = commands
            inner.onAvailableCommandsChanged(commands)
        }

        private fun refresh() = deliver(getAvailableCommands())

        // State and isPlaying as last handed out (the masked view), and whether this batch sent them.
        private var deliveredState = this@SessionPlayer.playbackState
        private var deliveredPlaying = this@SessionPlayer.isPlaying
        private var deliveredLegacy = Pair(wrappedPlayer.playWhenReady, deliveredState)
        private var sentState = false
        private var sentPlaying = false

        private fun syncState() {
            val state = this@SessionPlayer.playbackState
            if (state == deliveredState) return
            deliveredState = state
            sentState = true
            inner.onPlaybackStateChanged(state)
        }

        private fun syncPlaying() {
            val playing = this@SessionPlayer.isPlaying
            if (playing == deliveredPlaying) return
            deliveredPlaying = playing
            sentPlaying = true
            inner.onIsPlayingChanged(playing)
        }

        /** The mask ran out while the seek still buffers: tell the truth now. */
        fun syncAfterMask() {
            syncState()
            syncPlaying()
            refresh()
            val flags = FlagSet.Builder()
            if (sentState) flags.add(Player.EVENT_PLAYBACK_STATE_CHANGED)
            if (sentPlaying) flags.add(Player.EVENT_IS_PLAYING_CHANGED)
            sentState = false
            sentPlaying = false
            val built = flags.build()
            if (built.size() > 0) inner.onEvents(this@SessionPlayer, Player.Events(built))
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) = deliver(patch(availableCommands))
        override fun onPlaybackStateChanged(playbackState: Int) { settleMask(playbackState); syncState(); syncPlaying(); refresh() }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { inner.onMediaItemTransition(mediaItem, reason); refresh() }
        override fun onTimelineChanged(timeline: Timeline, reason: Int) { inner.onTimelineChanged(timeline, reason); refresh() }

        /** Drops the state/isPlaying events the mask swallowed, adds the ones it sent on its own. */
        override fun onEvents(player: Player, events: Player.Events) {
            val flags = FlagSet.Builder()
            for (i in 0 until events.size()) {
                val e = events.get(i)
                if (e == Player.EVENT_PLAYBACK_STATE_CHANGED && !sentState) continue
                if (e == Player.EVENT_IS_PLAYING_CHANGED && !sentPlaying) continue
                flags.add(e)
            }
            if (sentState) flags.add(Player.EVENT_PLAYBACK_STATE_CHANGED)
            if (sentPlaying) flags.add(Player.EVENT_IS_PLAYING_CHANGED)
            sentState = false
            sentPlaying = false
            val built = flags.build()
            if (built.size() > 0) inner.onEvents(player, Player.Events(built))
        }
        override fun onTracksChanged(tracks: Tracks) = inner.onTracksChanged(tracks)
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = inner.onMediaMetadataChanged(mediaMetadata)
        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) = inner.onPlaylistMetadataChanged(mediaMetadata)
        override fun onIsLoadingChanged(isLoading: Boolean) = inner.onIsLoadingChanged(isLoading)
        override fun onLoadingChanged(isLoading: Boolean) = inner.onLoadingChanged(isLoading)
        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) = inner.onTrackSelectionParametersChanged(parameters)
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
            val now = Pair(playWhenReady, this@SessionPlayer.playbackState)
            if (now == deliveredLegacy) return
            deliveredLegacy = now
            inner.onPlayerStateChanged(now.first, now.second)
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { inner.onPlayWhenReadyChanged(playWhenReady, reason); syncPlaying() }
        override fun onPlaybackSuppressionReasonChanged(reason: Int) { inner.onPlaybackSuppressionReasonChanged(reason); syncPlaying() }
        override fun onIsPlayingChanged(isPlaying: Boolean) = syncPlaying()
        override fun onRepeatModeChanged(repeatMode: Int) = inner.onRepeatModeChanged(repeatMode)
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = inner.onShuffleModeEnabledChanged(shuffleModeEnabled)
        override fun onPlayerError(error: PlaybackException) = inner.onPlayerError(error)
        override fun onPlayerErrorChanged(error: PlaybackException?) = inner.onPlayerErrorChanged(error)
        override fun onPositionDiscontinuity(reason: Int) = inner.onPositionDiscontinuity(reason)
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) =
            inner.onPositionDiscontinuity(oldPosition, newPosition, reason)
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = inner.onPlaybackParametersChanged(playbackParameters)
        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) = inner.onSeekBackIncrementChanged(seekBackIncrementMs)
        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) = inner.onSeekForwardIncrementChanged(seekForwardIncrementMs)
        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) =
            inner.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
        override fun onAudioSessionIdChanged(audioSessionId: Int) = inner.onAudioSessionIdChanged(audioSessionId)
        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) = inner.onAudioAttributesChanged(audioAttributes)
        override fun onVolumeChanged(volume: Float) = inner.onVolumeChanged(volume)
        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) = inner.onSkipSilenceEnabledChanged(skipSilenceEnabled)
        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) = inner.onDeviceInfoChanged(deviceInfo)
        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) = inner.onDeviceVolumeChanged(volume, muted)
        override fun onVideoSizeChanged(videoSize: VideoSize) = inner.onVideoSizeChanged(videoSize)
        override fun onSurfaceSizeChanged(width: Int, height: Int) = inner.onSurfaceSizeChanged(width, height)
        override fun onRenderedFirstFrame() = inner.onRenderedFirstFrame()
        override fun onCues(cues: List<Cue>) = inner.onCues(cues)
        override fun onCues(cueGroup: CueGroup) = inner.onCues(cueGroup)
        override fun onMetadata(metadata: Metadata) = inner.onMetadata(metadata)
    }
}
