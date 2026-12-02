package com.playly.player.widget

import androidx.compose.ui.graphics.toArgb
import com.playly.player.designsystem.AccentTone
import com.playly.player.designsystem.PlaylyColors
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 2.3 S6: the widget cover placeholder, the app's own one (TrackArtwork): the raised surface and
 * the faint note, both toned by the accent exactly as [com.playly.player.designsystem.withAccent]
 * tones them, with the soft 1dp border. Drawn into a bitmap (RemoteViews cannot tint reliably),
 * at the cover's exact pixel size so nothing is scaled and the note sits dead centre.
 */
object WidgetPlaceholder {
    /** Cover edges (dp) per variant: the strips' 48dp, the large widget's [WidgetRules.LARGE_COVER_DP]. */
    const val STRIP_COVER_DP = 48

    /** The 2x2 square has no cover tile: its note (this many dp) sits on the panel. */
    const val SQUARE_NOTE_DP = 44

    data class Colors(val background: Int, val note: Int, val border: Int)

    data class Geometry(
        /** Bitmap edge (px). */
        val sizePx: Int,
        /** Note edge (px); the same parity as [sizePx], so [noteInsetPx] centres it exactly. */
        val notePx: Int,
        val noteInsetPx: Int,
        val radiusPx: Float,
        val borderPx: Float,
    )

    /** The in-app placeholder colours for [accent] (opaque; the widgets are always dark). */
    fun colors(accent: Int): Colors {
        val stock = PlaylyColors()
        val a = accent or OPAQUE
        val w = AccentTone.weight(a)
        return Colors(
            background = AccentTone.tone(stock.surfaceRaised.toArgb(), a, AccentTone.SURFACE * w) or OPAQUE,
            note = AccentTone.tone(stock.textFaint.toArgb(), a, AccentTone.TEXT * w) or OPAQUE,
            border = AccentTone.overlay(stock.borderSoft.toArgb(), a, AccentTone.OVERLAY * w),
        )
    }

    /** The note on a [coverDp] tile: 24dp on a list-size cover (as in the app's rows), a quarter of a big one. */
    fun noteDp(coverDp: Int): Float = (coverDp * NOTE_SHARE).coerceIn(MIN_NOTE_DP, MAX_NOTE_DP)

    /**
     * Pixel layout of a [coverDp] tile at [density] with corners of [radiusPx] (the widget's inner
     * radius, already in px), never above [maxPx] (then everything scales down together).
     */
    fun geometry(coverDp: Int, density: Float, radiusPx: Float, maxPx: Int = WidgetRules.MAX_COVER_PX): Geometry {
        val d = density.coerceAtLeast(MIN_DENSITY)
        val wanted = coverDp.coerceAtLeast(1) * d
        val size = ceil(wanted.toDouble()).toInt().coerceIn(1, maxPx.coerceAtLeast(1))
        val scale = size / wanted
        val note = evenWith(size, (noteDp(coverDp) * d * scale).roundToInt().coerceIn(1, size))
        return Geometry(
            sizePx = size,
            notePx = note,
            noteInsetPx = (size - note) / 2,
            radiusPx = (radiusPx * scale).coerceIn(0f, size / 2f),
            borderPx = (BORDER_DP * d * scale).coerceAtLeast(1f),
        )
    }

    /** [note] nudged by one px to [size]'s parity (never past [size]). */
    internal fun evenWith(size: Int, note: Int): Int = when {
        (size - note) % 2 == 0 -> note
        note + 1 <= size -> note + 1
        else -> note - 1
    }

    /** Cache key: a placeholder is redrawn only for a new accent, density, radius or variant. */
    fun key(coverDp: Int, accent: Int, density: Float, radiusPx: Float): String =
        "$coverDp:${Integer.toHexString(accent or OPAQUE)}:$density:$radiusPx"

    private const val OPAQUE = 0xFF shl 24
    private const val NOTE_SHARE = 0.25f
    private const val MIN_NOTE_DP = 24f
    private const val MAX_NOTE_DP = 48f
    private const val BORDER_DP = 1f
    private const val MIN_DENSITY = 0.5f
}
