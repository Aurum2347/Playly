package com.playly.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.playly.player.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lives in the playback service: turns the player's track and play state into [WidgetState]
 * and renders the widgets only when that (or the accent) changes. The cover is decoded once
 * per track at widget size and saved with the track ([WidgetStore]) so a fresh process shows
 * it too. The large widget's bar is refreshed on changes and, only while playing with the
 * screen on, every [WidgetRules.PROGRESS_TICK_MS]. Does nothing while no widget is placed.
 */
@UnstableApi
class WidgetUpdater(context: Context, private val scope: CoroutineScope, settings: SettingsRepository) {
    private val context = context.applicationContext
    private val store = WidgetStore(this.context)
    private val saved: WidgetState? = runCatching { store.read() }.getOrNull()
    private var state: WidgetState? = null
    private var progress = WidgetProgress()
    private var cover: Bitmap? = null
    private var coverKey: String? = null
    private var accent: Int = runCatching { store.accent(WidgetSnapshot.DEFAULT_ACCENT) }.getOrDefault(WidgetSnapshot.DEFAULT_ACCENT)
    private var coverJob: Job? = null
    private var missingKey: String? = null
    private var tickJob: Job? = null
    private var player: Player? = null

    init {
        WidgetRenderer.onRefresh = {
            val p = player
            val s = state
            if (p != null && s != null) {
                loadCoverIfNeeded(s)
                push(s, progressOf(p))
                scheduleTick(s.playing)
            }
        }
        scope.launch {
            settings.settings
                .map { WidgetRules.accent(it.accentColor, it.accent.argb) }
                .distinctUntilChanged()
                .collect { argb ->
                    accent = argb
                    store.writeAccent(argb)
                    state?.let { push(it) }
                }
        }
    }

    /** [settled]: the saved queue was offered to the player, so an empty player really is empty. */
    fun update(player: Player, settled: Boolean) {
        this.player = player
        val hasItem = player.currentMediaItem != null
        val meta = player.mediaMetadata
        val live = WidgetRules.state(
            title = meta.title ?: meta.displayTitle,
            artist = meta.artist,
            showPlayButton = Util.shouldShowPlayButton(player),
            artworkUri = meta.artworkUri?.toString(),
            hasItem = hasItem,
        )
        if (hasItem) store.write(live) else if (settled) store.clear()
        val next = WidgetRules.shown(live, saved, hasItem, settled)
        val nextProgress = progressOf(player)
        if (next == state && !jumped(nextProgress, next.playing)) return
        state = next
        if (!WidgetRenderer.hasAny(context)) return
        loadCoverIfNeeded(next)
        push(next, nextProgress)
        scheduleTick(next.playing)
    }

    /** The service stops: the widget shows "play" and keeps the last track. */
    fun stopped() {
        tickJob?.cancel()
        val s = state
        if (s != null && s.playing) push(s.copy(playing = false).also { state = it }, progress)
        WidgetRenderer.detach()
    }

    private fun push(s: WidgetState, p: WidgetProgress = progress) {
        progress = p
        WidgetRenderer.render(context, WidgetSnapshot(s, p, cover, accent))
    }

    private fun progressOf(player: Player): WidgetProgress {
        if (player.currentMediaItem == null) return WidgetProgress()
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0
        return WidgetProgress(player.currentPosition.coerceAtLeast(0), duration, SystemClock.elapsedRealtime())
    }

    /** A seek or a new length: the drawn bar (and the running clock) would be off by more than a moment. */
    private fun jumped(next: WidgetProgress, playing: Boolean): Boolean {
        if (next.durationMs != progress.durationMs) return true
        val expected = progress.positionMs + if (playing) next.atElapsedMs - progress.atElapsedMs else 0
        return kotlin.math.abs(next.positionMs - expected) > JUMP_MS
    }

    private fun scheduleTick(playing: Boolean) {
        tickJob?.cancel()
        if (!playing) return
        tickJob = scope.launch {
            while (isActive) {
                delay(WidgetRules.PROGRESS_TICK_MS)
                val p = player ?: break
                val s = state ?: break
                val interactive = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true
                if (!WidgetRules.shouldTick(s.playing, WidgetVariant.TICKING.any { WidgetRenderer.has(context, it) }, interactive)) continue
                progress = progressOf(p)
                WidgetRenderer.render(context, WidgetSnapshot(s, progress, cover, accent), only = WidgetVariant.TICKING)
            }
        }
    }

    private fun loadCoverIfNeeded(s: WidgetState) {
        val key = s.artworkKey
        // Same track: loaded, loading, or known to have no cover (no new decode on every play / pause).
        if (key == coverKey && (cover != null || coverJob?.isActive == true || key == null || key == missingKey)) return
        coverKey = key
        cover = null
        coverJob?.cancel()
        if (key == null) return
        coverJob = scope.launch {
            val bitmap = withContext(Dispatchers.IO) { store.readCover(key) }
                ?: WidgetCovers.load(context, key)?.also { b -> withContext(Dispatchers.IO) { store.writeCover(key, b) } }
            if (coverKey != key) return@launch
            if (bitmap == null) {
                missingKey = key
            } else {
                cover = bitmap
                state?.let { push(it) }
            }
        }
    }

    private companion object {
        const val JUMP_MS = 3_000L
    }
}
