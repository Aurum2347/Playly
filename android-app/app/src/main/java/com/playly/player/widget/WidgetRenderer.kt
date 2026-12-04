package com.playly.player.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.playly.player.data.settings.AccentChoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Everything one widget update draws. */
data class WidgetSnapshot(
    val state: WidgetState,
    val progress: WidgetProgress = WidgetProgress(),
    val cover: Bitmap? = null,
    val accent: Int = DEFAULT_ACCENT,
) {
    companion object {
        val DEFAULT_ACCENT: Int = WidgetRules.accent(null, AccentChoice.Neutral.argb)
    }
}

/**
 * Pushes [WidgetSnapshot]s to every placed widget of every variant. The playback service is the
 * source while it runs ([render]); without it (fresh process, launcher refresh) the widgets draw
 * the last track saved in [WidgetStore], paused.
 */
object WidgetRenderer {
    @Volatile private var current: WidgetSnapshot? = null

    /** Set by the running service: a widget was placed or refreshed, so the cover may be needed now. */
    @Volatile var onRefresh: (() -> Unit)? = null

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    fun hasAny(context: Context): Boolean = WidgetVariant.entries.any { it.ids(context).isNotEmpty() }

    fun has(context: Context, variant: WidgetVariant): Boolean = variant.ids(context).isNotEmpty()

    /** Draws [snapshot] on every placed widget. Cheap when none is placed. */
    fun render(context: Context, snapshot: WidgetSnapshot, only: Set<WidgetVariant>? = null) {
        current = snapshot
        val manager = AppWidgetManager.getInstance(context) ?: return
        for (variant in WidgetVariant.entries) {
            if (only != null && variant !in only) continue
            draw(context, manager, variant, variant.ids(context), snapshot)
        }
    }

    /** Draws the widgets again with the same state (the UI language changed). */
    fun redrawAll(context: Context) {
        val live = current
        if (live != null) {
            render(context, live)
            return
        }
        for (variant in WidgetVariant.entries) {
            val ids = variant.ids(context)
            if (ids.isEmpty()) continue
            context.sendBroadcast(
                android.content.Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .setClass(context, variant.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            )
        }
    }

    /** The service is going away: later refreshes come from the store again. */
    fun detach() {
        onRefresh = null
        current = current?.let { it.copy(state = it.state.copy(playing = false)) }
    }

    internal fun refresh(context: Context, variant: WidgetVariant, ids: IntArray, pending: BroadcastReceiver.PendingResult) {
        val app = context.applicationContext
        // A running service redraws with the live state (and loads the cover if none was placed before).
        onRefresh?.let { main.post(it) }
        val live = current
        if (live != null) {
            try {
                draw(app, AppWidgetManager.getInstance(app), variant, ids, live)
            } finally {
                pending.finish()
            }
            return
        }
        io.launch {
            try {
                val store = WidgetStore(app)
                val state = store.read() ?: WidgetState()
                val snapshot = WidgetSnapshot(state, cover = store.readCover(state.artworkKey), accent = store.accent(WidgetSnapshot.DEFAULT_ACCENT))
                // The service may have drawn the live state meanwhile: that one wins.
                draw(app, AppWidgetManager.getInstance(app), variant, ids, current ?: snapshot)
            } catch (_: Exception) {
                // A failed refresh leaves the widget as it was.
            } finally {
                pending.finish()
            }
        }
    }

    private fun draw(context: Context, manager: AppWidgetManager?, variant: WidgetVariant, ids: IntArray, snapshot: WidgetSnapshot) {
        manager ?: return
        ids.forEach { id ->
            runCatching { manager.updateAppWidget(id, WidgetViews.build(context, variant, snapshot, manager.getAppWidgetOptions(id))) }
        }
    }
}
