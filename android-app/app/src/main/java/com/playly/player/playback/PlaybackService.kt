package com.playly.player.playback

import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.playly.player.data.favorites.FavoritesRepository
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.playly.player.widget.WidgetCommand
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import com.playly.player.MainActivity
import com.playly.player.PlaylyApplication
import com.playly.player.R
import com.playly.player.core.ErrorLog
import com.playly.player.core.i18n.AppLocale
import com.playly.player.data.db.ListeningDay
import com.playly.player.data.db.PlayHistoryDao
import com.playly.player.data.library.scan.ScanPlan
import com.playly.player.data.settings.AppSettings
import com.playly.player.data.settings.QueueEndAction
import com.playly.player.data.settings.SettingsRepository
import com.playly.player.playback.audio.PlaylyAudioProcessor
import com.playly.player.playback.audio.SoundParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The single audio engine. Owns the ExoPlayer and the media session; the app UI, the system
 * notification, the lock screen, headset buttons and Bluetooth all control it through the
 * session, so there is exactly one playback state.
 *
 * Media3 promotes the service to the foreground while audio plays and keeps the notification
 * while paused. An idle player (stopped, failed, or a restored queue nobody started) shows no
 * notification, so it never hangs around in an error state.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var store: PlaybackStateStore
    internal lateinit var items: TrackMediaItems
        private set
    private lateinit var queue: QueueEditor

    private var saveJob: Job? = null
    /** Listening statistics: what was heard, booked per day (stats screen). */
    private val listening = ListeningTracker(SystemClock::elapsedRealtime)

    private fun book(chunk: ListeningTracker.Chunk?) {
        chunk ?: return
        val day = LocalDate.now().toEpochDay()
        (application as PlaylyApplication).container.appScope.launch {
            // A failed write (full disk) must never take playback and its notification down.
            try {
                history.addListening(ListeningDay(day, chunk.trackId, chunk.millis, if (chunk.play) 1 else 0))
            } catch (e: Exception) {
                ErrorLog.record(TAG, "Listening statistics not saved", e)
            }
        }
    }

    /**
     * A saved queue handed to Media3 through playback resumption (headset button, resume card
     * after a reboot). Its user queue and shuffle order are put back once Media3 has set the
     * items; [resumptionInFlight] keeps the startup restore from loading the queue a second time.
     */
    private var pendingResume: Pair<SavedPlayback, List<Long>>? = null
    private var resumptionInFlight = false
    private var periodicSaveJob: Job? = null
    /** False until the saved queue was offered to the player, so an empty start never overwrites it. */
    private var restoreSettled = false
    private var consecutiveErrors = 0
    private var source: PlaybackSource? = null
    private lateinit var history: PlayHistoryDao
    /** Track that became current and is not in the play history yet; written once it actually plays. */
    private var unrecordedTrackId: Long? = null
    /** Stage 8.1: the running sleep timer, null when off. Not saved: a new process starts without one. */
    private var sleepTimer: SleepTimer? = null
    private var sleepJob: Job? = null
    /** Stage 8.3: equaliser, mono and normalisation inside the audio sink. */
    private val soundProcessor = PlaylyAudioProcessor()
    /** Stage 9.1: read on the main thread (the scope is Main), so a plain field is enough. */
    private var playbackPrefs = PlaybackPrefs()
    /** Stage 10: crossfade between tracks; volume = sleep-timer share x crossfade share. */
    private lateinit var crossfader: Crossfader
    /** 2.1 stage 8: volume levelling between tracks; its share multiplies the player volume. */
    private lateinit var leveller: VolumeLeveller
    private var sleepVolume = 1f
    /** Stage 10.6: the heart in the notification follows the current track's favourite state. */
    private lateinit var favorites: FavoritesRepository
    private val currentTrackId = MutableStateFlow<Long?>(null)
    private var currentFavorite = false
    private var fadeVolume = 1f
    private val favoriteLock = Mutex()
    /** One in-place retry after an audio output failure (Bluetooth, device switch) per track. */
    private var outputRetried = false

    /** 2.1 stage 8: the home-screen widget follows the player. */
    private var widget: com.playly.player.widget.WidgetUpdater? = null
    /** A widget skip that arrived before the saved queue was back (fix round stage 6.4). */
    private var pendingWidgetSkip: WidgetCommand? = null
    /** Key of the mode buttons last sent to the session (see publishModeButtons). */
    private var lastModeButtons: String? = null
    /** HyperOS / MIUI shade: no custom buttons, or it loses the seek bar (see [ShadeQuirks]). */
    private val noCustomButtons: Boolean by lazy { ShadeQuirks.noCustomButtons() }

    /** Notification texts and system media-control labels follow Playly's UI language. */
    override fun getResources(): android.content.res.Resources {
        val base = baseContext ?: return super.getResources()
        return AppLocale.resources(base, super.getResources())
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as PlaylyApplication).container
        store = container.playbackStore
        items = TrackMediaItems(container.database.trackDao())
        history = container.database.playHistoryDao()
        favorites = container.favorites

        player = ExoPlayer.Builder(this, renderersFactory())
            .setMediaSourceFactory(LocalMediaSources.factory(this))
            // Audio focus: pause for calls and other players, duck for navigation prompts.
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            // Headphones unplugged / Bluetooth gone: pause instead of playing out loud.
            .setHandleAudioBecomingNoisy(true)
            // Local files only: keep the CPU (not Wi-Fi, not the screen) awake while playing.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(PlayerEvents())
        queue = QueueEditor(player)
        leveller = VolumeLeveller(this, player, scope, LoudnessCache(java.io.File(filesDir, "loudness.tsv"))) { applyVolume() }
        crossfader = Crossfader(
            context = this,
            player = player,
            scope = scope,
            allowed = { sleepTimer != SleepTimer.EndOfTrack },
            setIncomingVolume = { fadeVolume = it; applyVolume() },
            masterVolume = { sleepVolume * leveller.outgoing },
        )
        observeSound(container.settings)
        observeAppIcon(container.settings)
        observeLanguage()
        widget = com.playly.player.widget.WidgetUpdater(this, scope, container.settings).also { it.update(player, settled = false) }

        // The session sees the player through SessionPlayer: a library length and seek stand in
        // while the player does not know them yet, so system controls keep the seek bar.
        session = MediaSession.Builder(this, SessionPlayer(player))
            .setCallback(PlaybackSessionCallback(this, scope, store))
            .setSessionActivity(openPlayerIntent())
            .setBitmapLoader(CacheBitmapLoader(ArtworkBitmapLoader(this, scope)))
            .setMediaButtonPreferences(modeButtons())
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.playback_channel_name)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification) },
        )
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)
        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                // Android refused to bring the service to the foreground from the background
                // (long pause, battery saver): no notification. Leave a trace in the error log.
                ErrorLog.record(TAG, "Foreground start not allowed: the notification could not be shown")
            }
        })
        observeFavorite()
        restoreSavedQueue()
    }

    /** The app's sound chain runs first, before Media3's own silence skipping and speed change. */
    private fun renderersFactory() = object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(soundProcessor))
                .build()
    }

    /** Sound settings apply live, also with the app closed: the service reads them itself. */
    private fun observeSound(settings: SettingsRepository) {
        scope.launch {
            settings.settings
                .map { soundParamsOf(it) to it.skipSilence }
                .distinctUntilChanged()
                .collect { (params, skipSilence) ->
                    soundProcessor.params = params
                    crossfader.soundParams = params
                    player.skipSilenceEnabled = skipSilence
                }
        }
        // Stage 9.1: playback behaviour from the "Playback" settings.
        scope.launch {
            settings.settings
                .map { PlaybackPrefs(it.pauseOnNoisy, it.resumePosition, it.queueEnd, it.keepPlayingOnSwipe) }
                .distinctUntilChanged()
                .collect { prefs ->
                    playbackPrefs = prefs
                    player.setHandleAudioBecomingNoisy(prefs.pauseOnNoisy)
                }
        }
        scope.launch {
            settings.settings
                .map { it.crossfadeSeconds }
                .distinctUntilChanged()
                .collect { seconds -> crossfader.fadeMs = seconds * 1000L }
        }
        scope.launch {
            settings.settings
                .map { it.levelVolume }
                .distinctUntilChanged()
                .collect { enabled -> leveller.enabled = enabled }
        }
    }

    /**
     * 2.3 S7: cover-less tracks show the chosen app icon in the system media controls. On a new
     * icon the current item gets an artwork URI with the new id, so Media3 loads the art again
     * (same file URI: ExoPlayer swaps the item without touching playback). Other rows pick the
     * icon up when they play: the loader always draws the current one.
     */
    /** A new UI language: relabel the media-control buttons and redraw the widgets. */
    private fun observeLanguage() {
        scope.launch {
            AppLocale.changes.drop(1).collect {
                publishModeButtons()
                com.playly.player.widget.WidgetRenderer.redrawAll(this@PlaybackService)
            }
        }
    }

    private fun observeAppIcon(settings: SettingsRepository) {
        scope.launch {
            settings.settings
                .map { it.appIcon }
                .distinctUntilChanged()
                .collect { stored -> if (IconArtwork.select(stored)) refreshCurrentArtwork() }
        }
    }

    private fun refreshCurrentArtwork() {
        val index = player.currentMediaItemIndex
        if (index < 0 || index >= player.mediaItemCount) return
        val item = player.getMediaItemAt(index)
        val uri = item.mediaMetadata.artworkUri
        if (!IconArtwork.isStale(ArtworkUri.iconKey(uri))) return
        val artwork = ArtworkUri.parse(uri) ?: return
        val metadata = item.mediaMetadata.buildUpon().setArtworkUri(ArtworkUri.from(artwork)).build()
        player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(metadata).build())
    }

    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private fun observeFavorite() {
        scope.launch {
            currentTrackId
                // The pair, not the bare flag: a first non-favourite track after an empty start
                // (false -> false) must still build the heart, and a new track refreshes it.
                .flatMapLatest { id -> (if (id == null) flowOf(false) else favorites.isFavorite(id)).map { id to it } }
                .distinctUntilChanged()
                .collect { (_, favorite) ->
                    currentFavorite = favorite
                    publishModeButtons()
                }
        }
    }

    internal fun toggleFavorite() {
        val id = currentTrackId.value ?: return
        // Two quick taps: the second waits for the first, so both count.
        scope.launch { favoriteLock.withLock { favorites.set(id, !favorites.isFavorite(id).first()) } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Fix round stage 6.4: widget buttons start this service directly (a foreground start, so
     * they work with the process gone). The command goes to the session as the media key a
     * headset would send: "play" on an empty player resumes the saved queue through Media3's
     * playback resumption. A command that does not start playback must still satisfy the
     * foreground start, so it posts and drops a silent notification at once.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val command = WidgetCommand.fromAction(intent?.action) ?: return super.onStartCommand(intent, flags, startId)
        val wasForeground = isPlaybackOngoing()
        val result = if (command.isSkip && player.mediaItemCount == 0) {
            // The saved queue is still being read: skip once it is there.
            if (!restoreSettled) pendingWidgetSkip = command
            super.onStartCommand(null, flags, startId)
        } else {
            super.onStartCommand(WidgetCommand.mediaButtonIntent(this, command), flags, startId)
        }
        if (!wasForeground) {
            if (command.startsPlayback) {
                // Playback brings the service to the foreground itself; if nothing could be resumed, do it here.
                scope.launch {
                    delay(WIDGET_FOREGROUND_GRACE_MS)
                    if (!isPlaybackOngoing()) satisfyForegroundStart()
                }
            } else {
                satisfyForegroundStart()
            }
        }
        return result
    }

    /** Answers a foreground start without playback: a silent notification, removed straight away. */
    private fun satisfyForegroundStart() {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
            if (manager != null && manager.getNotificationChannel(channel) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(channel, getString(R.string.playback_channel_name), NotificationManager.IMPORTANCE_LOW),
                )
            }
            val notification = NotificationCompat.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.app_name))
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            ServiceCompat.startForeground(this, WIDGET_NOTIFICATION_ID, notification, type)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            ErrorLog.record(TAG, "Widget command: foreground start could not be answered", e)
        }
    }

    /** True once an empty player really means "nothing to play" (no restore or resumption pending). */
    private fun widgetSettled(): Boolean = restoreSettled && !resumptionInFlight && pendingResume == null

    private fun applyPendingWidgetSkip() {
        val command = pendingWidgetSkip ?: return
        pendingWidgetSkip = null
        if (player.mediaItemCount == 0) return
        if (command == WidgetCommand.NEXT) player.seekToNext() else player.seekToPrevious()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveNow()
        if (!playbackPrefs.keepPlayingOnSwipe) {
            // Stage 9.3 "Stop when swiped away": pause, save, drop the notification and the service.
            pauseAllPlayersAndStopSelf()
            return
        }
        // Default: keep playing if audio is ongoing, otherwise pause and stop the service.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        saveNow()
        book(listening.newTrack(null, isPlaying = false, duration = 0))
        crossfader.release()
        leveller.release()
        widget?.stopped()
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    /**
     * A fresh queue from the app: starts at the beginning of [index] and keeps repeat. [shuffle]
     * null keeps the shuffle mode; true / false set it ("Shuffle" / "Play" buttons).
     */
    internal fun playQueue(queue: List<MediaItem>, index: Int, shuffle: Boolean? = null, source: PlaybackSource? = null, play: Boolean = true) {
        consecutiveErrors = 0
        pendingResume = null
        this.queue.reset()
        setSource(source)
        if (shuffle != null) player.shuffleModeEnabled = shuffle
        player.setMediaItems(queue, index, 0)
        shuffleFromCurrent()
        player.prepare()
        if (play) player.play() else player.pause()
    }

    /**
     * What the queue was started from. Published as session extras: every controller (the app's
     * player, a second window) reads the same value, and new controllers get it on connect.
     */
    internal fun setSource(value: PlaybackSource?) {
        source = value
        publishExtras()
    }

    /** Source, the user's queue and the sleep timer for every controller (session extras). */
    private fun publishExtras() {
        val extras = source?.toBundle() ?: Bundle()
        extras.putLongArray(PlaybackCommands.EXTRA_QUEUED_UIDS, queue.queuedUids().toLongArray())
        sleepTimer?.let { extras.putAll(it.toBundle()) }
        session?.setSessionExtras(extras)
    }

    internal fun applyModes(shuffle: Boolean, repeatMode: Int, speed: Float = player.playbackParameters.speed) {
        val keep = queue.queuedIndicesInPlayOrder()
        player.shuffleModeEnabled = shuffle
        player.repeatMode = repeatMode
        player.setPlaybackSpeed(PlaybackSpeed.snap(speed))
        shuffleFromCurrent(keep)
    }

    internal fun toggleShuffle() {
        if (player.shuffleModeEnabled) {
            queue.shuffleOff()
        } else {
            val keep = queue.queuedIndicesInPlayOrder()
            player.shuffleModeEnabled = true
            shuffleFromCurrent(keep)
        }
        publishExtras()
    }

    /**
     * With shuffle on, the current track comes first, then the user's own queue ([next], in
     * order), then every other track exactly once.
     */
    private fun shuffleFromCurrent(next: List<Int> = emptyList()) {
        val count = player.mediaItemCount
        if (!player.shuffleModeEnabled || count < 2) return
        player.setShuffleOrder(
            DefaultShuffleOrder(PlaybackPolicy.shuffledOrder(count, player.currentMediaItemIndex, next = next), System.nanoTime()),
        )
    }

    /** "Recently played": one entry each time a track starts playing (repeats of one track too). */
    private fun recordHistoryIfStarted() {
        val trackId = unrecordedTrackId ?: return
        if (!player.isPlaying) return
        unrecordedTrackId = null
        val now = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            try {
                history.record(trackId, now)
            } catch (e: Exception) {
                // The track row vanished meanwhile (foreign key) or the disk is full: history is optional.
                Log.w(TAG, "Cannot record play history", e)
            }
        }
    }

    /** Sleep timer command: [mode] is one of PlaybackCommands.SLEEP_*; "extend" with no timer starts one. */
    internal fun setSleepTimer(mode: String?, minutes: Int) {
        val now = SystemClock.elapsedRealtime()
        val running = sleepTimer as? SleepTimer.At
        val next: SleepTimer? = when (mode) {
            PlaybackCommands.SLEEP_MINUTES -> SleepTimerRules.start(now, minutes)
            PlaybackCommands.SLEEP_EXTEND ->
                if (running != null) SleepTimerRules.extend(running, now, minutes) else SleepTimerRules.start(now, minutes)
            PlaybackCommands.SLEEP_END_OF_TRACK -> SleepTimer.EndOfTrack
            else -> null
        }
        applySleepTimer(next)
    }

    private fun applySleepTimer(timer: SleepTimer?) {
        sleepJob?.cancel()
        sleepJob = null
        sleepTimer = timer
        // A cancelled or changed timer never leaves the audio faded.
        sleepVolume = 1f
        applyVolume()
        player.pauseAtEndOfMediaItems = timer == SleepTimer.EndOfTrack
        if (timer is SleepTimer.At) sleepJob = scope.launch { runSleepTimer(timer) }
        if (timer == SleepTimer.EndOfTrack) sleepJob = scope.launch { runEndOfTrackFade() }
        publishExtras()
    }

    /**
     * Waits for the deadline on the elapsed-time clock, fades the volume out over the last
     * seconds, then pauses. While audio plays the player's wake lock keeps this on time.
     */
    private fun applyVolume() {
        player.volume = sleepVolume * fadeVolume * leveller.current
    }

    /**
     * "End of track": fades the last seconds of whichever item is playing; the player itself
     * pauses at the item's end (pauseAtEndOfMediaItems), which clears the timer and the fade.
     * A skip or seek back simply lifts the volume again on the next check.
     */
    private suspend fun runEndOfTrackFade() {
        while (true) {
            val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: -1L
            val remaining = SleepTimerRules.trackRemainingMs(player.currentPosition, duration, player.playbackParameters.speed)
            val fade = SleepTimerRules.trackFadeMs(duration)
            val volume = if (remaining == null) 1f else SleepTimerRules.volumeAt(remaining, fade)
            if (volume != sleepVolume) {
                sleepVolume = volume
                applyVolume()
            }
            val near = remaining != null && remaining <= fade + END_FADE_POLL_MS
            delay(if (near) FADE_STEP_MS else END_FADE_POLL_MS)
        }
    }

    private suspend fun runSleepTimer(timer: SleepTimer.At) {
        val fade = SleepTimerRules.fadeMs(timer.totalMs)
        delay((timer.remainingMs(SystemClock.elapsedRealtime()) - fade).coerceAtLeast(0))
        while (true) {
            val remaining = timer.remainingMs(SystemClock.elapsedRealtime())
            if (remaining <= 0) break
            sleepVolume = SleepTimerRules.volumeAt(remaining, fade)
            applyVolume()
            delay(minOf(FADE_STEP_MS, remaining))
        }
        sleepJob = null
        player.pause()
        applySleepTimer(null)
    }

    internal fun cycleRepeat() {
        player.repeatMode = PlaybackPolicy.nextRepeatMode(player.repeatMode)
    }

    /**
     * Stage 9.1 "When the queue ends: back to the start": the first track in play order (the
     * shuffled one with shuffle on), paused at 0, so play runs the whole queue again.
     */
    private fun rewindFinishedQueue() {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        player.pause()
        player.seekTo(timeline.getFirstWindowIndex(player.shuffleModeEnabled), 0)
    }

    /**
     * "Play next" / "Add to queue". With nothing queued, [items] become the queue and start;
     * after a finished queue, playback continues with them. True when playback started.
     */
    internal fun addToQueue(items: List<MediaItem>, next: Boolean): Boolean {
        if (items.isEmpty()) return false
        if (player.mediaItemCount == 0) {
            playQueue(items, 0)
            return true
        }
        val ended = player.playbackState == Player.STATE_ENDED
        queue.insert(items, next)
        publishExtras()
        if (ended) {
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        }
        return ended
    }

    internal fun moveInQueue(uid: Long, afterUid: Long, toQueue: Boolean) {
        queue.move(uid, afterUid, toQueue)
        publishExtras()
    }

    internal fun removeFromQueue(uids: Set<Long>) {
        queue.remove(uids)
        publishExtras()
    }

    /** Rows of deleted files go, the current one included. */
    internal fun forgetTracks(trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        queue.removeTracks(trackIds)
        publishExtras()
    }

    /** Rows of re-tagged tracks get the new tags; each keeps its queue uid, so nothing else moves. */
    internal fun refreshTracks(trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        scope.launch {
            val fresh = items.resolveById(trackIds)
            for (index in 0 until player.mediaItemCount) {
                val old = player.getMediaItemAt(index)
                val track = TrackMediaItems.trackId(old)?.let(fresh::get) ?: continue
                // Same URI: ExoPlayer swaps the item without re-preparing what plays.
                player.replaceMediaItem(index, TrackMediaItems.toMediaItem(track, TrackMediaItems.uid(old)))
            }
        }
    }

    internal fun clearUpcoming() {
        queue.clearUpcoming()
        publishExtras()
    }

    /**
     * Sends the mode buttons only when they changed: an identical re-send still makes the system
     * rebuild the notification, which some shades (HyperOS) handle badly mid-seek.
     */
    private fun publishModeButtons() {
        val buttons = modeButtons()
        val key = buttons.joinToString("|") { "${it.icon}/${it.sessionCommand?.customAction}/${it.displayName}" }
        if (key == lastModeButtons) return
        lastModeButtons = key
        session?.setMediaButtonPreferences(buttons)
    }

    /**
     * Shuffle and repeat in the notification / system media controls, showing their state.
     * None on HyperOS / MIUI: any custom button there makes the shade drop its seek bar
     * (see [ShadeQuirks]); the shade keeps the standard previous / play / next.
     */
    private fun modeButtons(): List<CommandButton> {
        if (noCustomButtons) return emptyList()
        val shuffleOn = player.shuffleModeEnabled
        val shuffle = CommandButton.Builder(if (shuffleOn) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(getString(if (shuffleOn) R.string.playback_shuffle_on else R.string.playback_shuffle_off))
            .setSessionCommand(PlaybackCommands.TOGGLE_SHUFFLE)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        val (icon, label) = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL to R.string.playback_repeat_all
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to R.string.playback_repeat_one
            else -> CommandButton.ICON_REPEAT_OFF to R.string.playback_repeat_off
        }
        val repeat = CommandButton.Builder(icon)
            .setDisplayName(getString(label))
            .setSessionCommand(PlaybackCommands.CYCLE_REPEAT)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        // Order of the extra buttons: the heart first (shown next to play on Android 13+), then
        // shuffle; repeat follows where the system has room.
        val like = currentTrackId.value?.let {
            CommandButton.Builder(if (currentFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(getString(if (currentFavorite) R.string.favorite_remove else R.string.favorite_add))
                .setSessionCommand(PlaybackCommands.TOGGLE_FAVORITE)
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build()
        }
        return listOfNotNull(like, shuffle, repeat)
    }

    private fun openPlayerIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java)
            .setAction(PlaybackCommands.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * Puts the last queue back without preparing it: no audio focus, no notification, nothing
     * plays until the user presses play (then Media3 prepares it). Skipped if a controller set
     * a new queue first.
     */
    private fun restoreSavedQueue() {
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { store.read() } ?: return@launch
                val restored = PlaybackSessionCallback.resolveSaved(items, saved) ?: return@launch
                if (player.mediaItemCount > 0 || resumptionInFlight || pendingResume != null) return@launch
                player.setMediaItems(restored.mediaItems, restored.startIndex, restored.startPositionMs)
                val restoredIds = restored.mediaItems.map { TrackMediaItems.trackId(it) ?: -1L }
                queue.restore(PlaybackPolicy.survivingIndices(saved.trackIds, restoredIds, saved.queuedIndices))
                applyModes(saved.shuffle, saved.repeatMode, saved.speed)
                setSource(saved.source)
                applyPendingWidgetSkip()
            } finally {
                restoreSettled = true
                pendingWidgetSkip = null
                widget?.update(player, widgetSettled())
            }
        }
    }

    /** Called by the session callback as a resumption request arrives (main thread). */
    internal fun resumptionStarted() {
        resumptionInFlight = true
    }

    /** The resumption resolved [saved] into [ids]; null if it failed. */
    internal fun resumptionResolved(saved: SavedPlayback?, ids: List<Long>?) {
        resumptionInFlight = false
        pendingResume = if (saved != null && ids != null) saved to ids else null
        if (saved != null) setSource(saved.source)
        if (pendingResume == null) widget?.update(player, widgetSettled())
    }

    /** Media3 set the resumed items: put back the user's queue, shuffle order, repeat and speed. */
    private fun finishResumption() {
        val (saved, ids) = pendingResume ?: return
        if (player.mediaItemCount == 0) return
        pendingResume = null
        val current = (0 until player.mediaItemCount).map { TrackMediaItems.trackId(player.getMediaItemAt(it)) ?: -1L }
        // Something else replaced the queue meanwhile: leave it alone.
        if (current != ids) return
        queue.restore(PlaybackPolicy.survivingIndices(saved.trackIds, ids, saved.queuedIndices))
        applyModes(saved.shuffle, saved.repeatMode, saved.speed)
        publishExtras()
    }

    private fun snapshot(): SavedPlayback? {
        val count = player.mediaItemCount
        if (count == 0) return null
        val ids = ArrayList<Long>(count)
        var index = player.currentMediaItemIndex
        val queuedAt = queue.queuedIndices().toHashSet()
        val queuedOut = ArrayList<Int>()
        for (i in 0 until count) {
            val id = TrackMediaItems.trackId(player.getMediaItemAt(i))
            if (id != null) {
                if (i in queuedAt) queuedOut += ids.size
                ids += id
            } else if (i < index) {
                index--
            }
        }
        if (ids.isEmpty()) return null
        val ended = player.playbackState == Player.STATE_ENDED
        return SavedPlayback(
            trackIds = ids,
            index = index.coerceIn(0, ids.lastIndex),
            // A finished queue resumes from the start of its last track, not its very end;
            // with "Continue where I stopped" off (stage 9.1) every track starts from 0.
            positionMs = if (ended || !playbackPrefs.resumePosition) 0 else player.currentPosition.coerceAtLeast(0),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            sourceKind = source?.kind?.name,
            sourceLabel = source?.label,
            queuedIndices = queuedOut,
            speed = player.playbackParameters.speed,
        )
    }

    /** Coalesces bursts of events into one write; the snapshot itself is taken on the main thread. */
    private fun scheduleSave() {
        if (!restoreSettled && player.mediaItemCount == 0) return
        val snapshot = snapshot()
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DEBOUNCE_MS)
            withContext(Dispatchers.IO) { store.write(snapshot) }
        }
    }

    private fun saveNow() {
        if (!::player.isInitialized || (!restoreSettled && player.mediaItemCount == 0)) return
        saveJob?.cancel()
        store.write(snapshot())
    }

    private fun onPlaybackError(error: PlaybackException) {
        val item = player.currentMediaItem
        if (PlaybackPolicy.isOutputError(error.errorCode) && !outputRetried) {
            // The audio output failed (Bluetooth connect, device switch), not the file: try the
            // same track again at the same position once instead of skipping or stopping.
            outputRetried = true
            ErrorLog.record(TAG, "Audio output failed (${error.errorCodeName}), retrying", error)
            player.prepare()
            return
        }
        val kind = PlaybackPolicy.errorKind(error.errorCode)
        consecutiveErrors++
        val skip = PlaybackPolicy.shouldSkipAfterError(consecutiveErrors, player.mediaItemCount, player.hasNextMediaItem())
        Log.w(TAG, "Cannot play track ${item?.mediaId} (${error.errorCodeName}), skip=$skip", error)
        ErrorLog.record(TAG, "Cannot play “${item?.mediaMetadata?.title}” (${error.errorCodeName}), skipped: $skip", error)
        session?.broadcastCustomCommand(
            SessionCommand(PlaybackCommands.EVENT_ERROR, Bundle.EMPTY),
            Bundle().apply {
                putString(PlaybackCommands.ARG_KIND, kind.name)
                putString(PlaybackCommands.ARG_TITLE, item?.mediaMetadata?.title?.toString())
                item?.let(TrackMediaItems::trackId)?.let { putLong(PlaybackCommands.ARG_TRACK_ID, it) }
                putBoolean(PlaybackCommands.ARG_SKIPPED, skip)
            },
        )
        if (kind == PlaybackErrorKind.Missing || kind == PlaybackErrorKind.NoAccess) {
            // Let the library flag the file (or the revoked folder) so lists stop offering it.
            (application as PlaylyApplication).container.scanner.request(ScanPlan.FULL)
        }
        if (skip) {
            player.seekToNextMediaItem()
            player.prepare()
        } else {
            // Nothing playable left: settle in a clean paused state, the notification goes away.
            consecutiveErrors = 0
            player.pause()
            player.stop()
        }
    }

    private inner class PlayerEvents : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                )
            ) {
                scheduleSave()
            }
            // A queued track started, or rows went around it: keep the user's queue exact.
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION) && queue.normalize()) {
                publishExtras()
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) {
                recordHistoryIfStarted()
            }
            if (events.contains(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) {
                book(listening.setSpeed(player.playbackParameters.speed))
            }
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) finishResumption()
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                )
            ) {
                widget?.update(player, widgetSettled())
            }
            if (events.containsAny(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)) {
                publishModeButtons()
            }
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                )
            ) {
                crossfader.reschedule()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.let(TrackMediaItems::trackId)
            // A tag or cover edit replaces the current item in place: same track, nothing restarts.
            val sameTrackEdited = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && id != null && id == currentTrackId.value
            if (!sameTrackEdited) {
                book(listening.newTrack(id, player.isPlaying, player.duration.coerceAtLeast(0)))
                unrecordedTrackId = id
                currentTrackId.value = id
            }
            crossfader.onItemTransition()
            leveller.onItemTransition()
        }

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            leveller.onTracksChanged()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                consecutiveErrors = 0
                outputRetried = false
            }
            // The queue ran out before the track-end timer fired: nothing left to wait for.
            if (playbackState == Player.STATE_ENDED && sleepTimer == SleepTimer.EndOfTrack) applySleepTimer(null)
            if (playbackState == Player.STATE_ENDED && playbackPrefs.queueEnd == QueueEndAction.Rewind) rewindFinishedQueue()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) crossfader.onPaused()
            // "End of track" did its job: the player paused itself at the end of the item.
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepTimer == SleepTimer.EndOfTrack) {
                applySleepTimer(null)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // Audio resumed: re-arm the timer on the real clock (the wait may have slept with the
            // CPU while paused). One that ran out meanwhile is just dropped, not applied now.
            val timer = sleepTimer
            if (isPlaying && timer is SleepTimer.At && sleepJob != null) {
                applySleepTimer(timer.takeIf { it.remainingMs(SystemClock.elapsedRealtime()) > 0 })
            }
            listening.setDuration(player.duration)
            book(listening.setPlaying(isPlaying))
            periodicSaveJob?.cancel()
            // While audio plays, refresh the saved position now and then, so even a process the
            // system kills resumes close to where it was. Stops the moment playback stops.
            if (isPlaying) {
                periodicSaveJob = scope.launch {
                    while (isActive) {
                        delay(PERIODIC_SAVE_MS)
                        listening.setDuration(player.duration)
                        book(listening.flush())
                        scheduleSave()
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) = onPlaybackError(error)
    }

    private companion object {
        const val TAG = "PlaylyPlayback"
        const val SAVE_DEBOUNCE_MS = 400L
        /** A widget "play" that resumed nothing: answer the foreground start well inside the system's 10 s. */
        const val WIDGET_FOREGROUND_GRACE_MS = 3_000L
        /** Own id for that momentary notification; Media3's player notification keeps its own. */
        const val WIDGET_NOTIFICATION_ID = 0x504C59
        const val PERIODIC_SAVE_MS = 20_000L
        /** Volume steps of the sleep-timer fade: smooth to the ear, ~50 updates over 10 s. */
        const val FADE_STEP_MS = 200L
        /** How often "end of track" checks the position while the fade is still far off. */
        const val END_FADE_POLL_MS = 1_000L
    }
}

/** What the sound chain plays with, from the app settings (the equaliser only when on). */
internal fun soundParamsOf(settings: AppSettings) = SoundParams(
    eqGains = if (settings.eqEnabled) settings.eqGains else null,
    mono = settings.monoAudio,
    normalize = settings.normalizeVolume,
)

/** Stage 9.1: the "Playback" settings the service acts on. */
internal data class PlaybackPrefs(
    val pauseOnNoisy: Boolean = true,
    val resumePosition: Boolean = true,
    val queueEnd: QueueEndAction = QueueEndAction.Stop,
    /** Stage 9.3. */
    val keepPlayingOnSwipe: Boolean = true,
)
