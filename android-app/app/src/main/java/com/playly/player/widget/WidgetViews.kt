package com.playly.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.playly.player.MainActivity
import com.playly.player.R
import com.playly.player.core.i18n.AppLocale
import com.playly.player.playback.PlaybackCommands

/** RemoteViews for every variant; the layouts share view ids (each sets only the ones it has). */
internal object WidgetViews {
    fun build(context: Context, variant: WidgetVariant, s: WidgetSnapshot, options: Bundle?): RemoteViews {
        if (variant == WidgetVariant.LARGE) return large(context, s, options)
        if (variant != WidgetVariant.STRIP) return views(context, variant, s, full = true)
        // The strip leaves the cover out when squeezed to two cells.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(
                mapOf(
                    SizeF(100f, 40f) to views(context, variant, s, full = false),
                    SizeF(WidgetRules.FULL_MIN_WIDTH_DP.toFloat(), 40f) to views(context, variant, s, full = true),
                ),
            )
        }
        val width = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
        return views(context, variant, s, WidgetRules.full(width))
    }

    /** The 5x2 player: a two-line title when the launcher gives it the height. */
    private fun large(context: Context, s: WidgetSnapshot, options: Bundle?): RemoteViews {
        fun sized(heightDp: Int) = views(context, WidgetVariant.LARGE, s, full = true).apply {
            setInt(R.id.widget_title, "setMaxLines", WidgetRules.largeTitleLines(heightDp))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(
                mapOf(
                    SizeF(250f, 100f) to sized(100),
                    SizeF(250f, WidgetRules.LARGE_TALL_DP.toFloat()) to sized(WidgetRules.LARGE_TALL_DP),
                ),
            )
        }
        // Portrait height is the max one the launcher reports.
        return sized(options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0)
    }

    private fun views(base: Context, variant: WidgetVariant, s: WidgetSnapshot, full: Boolean): RemoteViews {
        // The launcher would resolve layout strings in the device language: texts are set here instead.
        val context = AppLocale.wrap(base)
        val state = s.state
        val v = RemoteViews(context.packageName, variant.layout)
        v.setInt(R.id.widget_bg, "setColorFilter", WidgetRules.background(s.accent))
        v.setViewVisibility(R.id.widget_cover, if (full) View.VISIBLE else View.GONE)
        cover(context, v, variant, s)
        v.setOnClickPendingIntent(android.R.id.background, openApp(context))
        if (variant == WidgetVariant.SMALL) {
            v.setOnClickPendingIntent(R.id.widget_cover, openApp(context))
        } else if (variant == WidgetVariant.SQUARE) {
            // Only a title on the scrim; no track: the app name over the placeholder art.
            v.setOnClickPendingIntent(R.id.widget_cover, openApp(context))
            v.setTextViewText(R.id.widget_title, state.title ?: context.getString(R.string.app_name))
            v.setContentDescription(R.id.widget_cover, listOfNotNull(state.title, state.artist).joinToString(", ").ifEmpty { context.getString(R.string.widget_open_player) })
        } else {
            v.setTextViewText(R.id.widget_title, state.title ?: context.getString(R.string.widget_nothing_playing))
            v.setTextViewText(R.id.widget_artist, state.artist ?: if (state.hasTrack) "" else context.getString(R.string.widget_open_app))
            v.setViewVisibility(R.id.widget_artist, if (state.artist != null || !state.hasTrack) View.VISIBLE else View.GONE)
            v.setOnClickPendingIntent(R.id.widget_previous, WidgetCommand.pendingIntent(context, WidgetCommand.PREVIOUS))
            v.setContentDescription(R.id.widget_previous, context.getString(R.string.widget_previous))
            v.setContentDescription(R.id.widget_next, context.getString(R.string.widget_next))
            v.setOnClickPendingIntent(R.id.widget_next, WidgetCommand.pendingIntent(context, WidgetCommand.NEXT))
        }
        playButton(context, v, s)
        if (variant == WidgetVariant.LARGE) progress(v, s)
        return v
    }

    /**
     * The cover, else (2.3 S6) the app's accent placeholder drawn at the tile's exact size; the 2x2
     * square keeps its cover transparent and puts the accent note on its panel instead.
     */
    private fun cover(context: Context, v: RemoteViews, variant: WidgetVariant, s: WidgetSnapshot) {
        if (s.cover != null) {
            v.setImageViewBitmap(R.id.widget_cover, s.cover)
            return
        }
        if (variant == WidgetVariant.SQUARE) {
            v.setImageViewResource(R.id.widget_cover, R.drawable.widget_square_empty)
            WidgetCovers.placeholder(context, WidgetPlaceholder.SQUARE_NOTE_DP, s.accent, noteOnly = true)
                ?.let { v.setImageViewBitmap(R.id.widget_note, it) }
            return
        }
        val dp = if (variant == WidgetVariant.LARGE) WidgetRules.LARGE_COVER_DP else WidgetPlaceholder.STRIP_COVER_DP
        val bitmap = WidgetCovers.placeholder(context, dp, s.accent)
        // Without the bitmap, a transparent src lets the layout's static placeholder background show.
        if (bitmap != null) v.setImageViewBitmap(R.id.widget_cover, bitmap) else v.setImageViewResource(R.id.widget_cover, R.drawable.widget_square_empty)
    }

    private fun playButton(context: Context, v: RemoteViews, s: WidgetSnapshot) {
        val state = s.state
        v.setInt(R.id.widget_play_bg, "setColorFilter", s.accent)
        v.setInt(R.id.widget_play, "setColorFilter", WidgetRules.onAccent(s.accent))
        v.setImageViewResource(R.id.widget_play, if (state.playing) R.drawable.ic_pause else R.drawable.ic_play)
        v.setContentDescription(R.id.widget_play_box, context.getString(if (state.playing) R.string.widget_pause else R.string.widget_play))
        // Nothing to resume: "play" opens the app instead of doing nothing.
        v.setOnClickPendingIntent(
            R.id.widget_play_box,
            if (state.hasTrack) WidgetCommand.pendingIntent(context, WidgetCommand.toggle(state.playing)) else openApp(context),
        )
    }

    /** Bar refreshed by the service now and then; the elapsed time runs in the launcher (Chronometer). */
    private fun progress(v: RemoteViews, s: WidgetSnapshot) {
        val p = s.progress
        val known = s.state.hasTrack && p.durationMs > 0
        val visibility = if (known) View.VISIBLE else View.INVISIBLE
        v.setViewVisibility(R.id.widget_progress, visibility)
        v.setViewVisibility(R.id.widget_elapsed, visibility)
        v.setViewVisibility(R.id.widget_duration, visibility)
        v.setProgressBar(R.id.widget_progress, 1000, p.permille, false)
        val position = p.positionMs.coerceAtLeast(0)
        val running = known && s.state.playing
        val base = (if (running) p.atElapsedMs else SystemClock.elapsedRealtime()) - position
        v.setChronometer(R.id.widget_elapsed, base, null, running)
        // Stopped, a Chronometer would recount from "now" on every re-inflation: fixed text instead.
        if (!running) v.setTextViewText(R.id.widget_elapsed, WidgetRules.duration(position))
        v.setTextViewText(R.id.widget_duration, if (known) WidgetRules.duration(p.durationMs) else "")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            v.setColorStateList(R.id.widget_progress, "setProgressTintList", ColorStateList.valueOf(s.accent))
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setAction(PlaybackCommands.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
