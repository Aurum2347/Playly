package com.playly.player.designsystem

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 2.1 stage 4.2: the accent lightly tones the rest of the palette (panels, tracks, chips,
 * dividers, secondary icons), not only filled controls. Plain Kotlin on ARGB ints so unit tests
 * can check it.
 *
 * Dark opaque colours (panels, tracks, muted text) are pulled toward the accent's hue at the
 * same relative luminance, mixed in linear light, so the WCAG contrast of text over them does
 * not change. White overlays (chips, borders, pressed rows) are mixed toward the accent itself;
 * they are only a few percent opaque. A neutral accent (monochrome, silver) has no hue and
 * leaves the palette as it is; the strength grows with the accent's chroma.
 */
object AccentTone {
    /** Panels, cards, bars, sheets. */
    const val SURFACE = 0.35f

    /** The unfilled part of sliders, progress and switches. */
    const val TRACK = 0.55f

    /** Muted and faint text, secondary icons. */
    const val TEXT = 0.3f

    /** White overlays: chips, borders, dividers, pressed and selected rows. */
    const val OVERLAY = 0.4f

    /** Chroma (0..1) from which the accent tones at full [SURFACE] etc. strength. */
    private const val FULL_CHROMA = 0.35f

    /** How strongly [accent] tones the palette, 0 (grey) .. 1. */
    fun weight(accent: Int): Float {
        val r = (accent shr 16) and 0xFF
        val g = (accent shr 8) and 0xFF
        val b = accent and 0xFF
        val chroma = (max(r, max(g, b)) - min(r, min(g, b))) / 255f
        return (chroma / FULL_CHROMA).coerceIn(0f, 1f)
    }

    /**
     * [base] (opaque, its alpha kept) moved by [amount] toward [accent]'s hue at [base]'s own
     * relative luminance. The luminance is kept exactly (up to 8-bit rounding).
     */
    fun tone(base: Int, accent: Int, amount: Float): Int {
        if (amount <= 0f) return base
        val b = linear(base)
        val a = linear(accent)
        val lb = lum(b)
        val la = lum(a)
        if (la <= 1e-6 || lb <= 1e-6) return base
        val target = DoubleArray(3) { a[it] / la * lb }
        // No channel may pass 1: that would clip and lose luminance.
        var k = amount.toDouble()
        for (i in 0..2) if (target[i] > b[i] && target[i] > 1.0) k = min(k, (1.0 - b[i]) / (target[i] - b[i]))
        val out = DoubleArray(3) { b[it] + (target[it] - b[it]) * k }
        return (base and 0xFF000000.toInt()) or (encode(out[0]) shl 16) or (encode(out[1]) shl 8) or encode(out[2])
    }

    /** [overlay] (a translucent white) mixed by [amount] toward [accent]; its alpha kept. */
    fun overlay(overlay: Int, accent: Int, amount: Float): Int {
        if (amount <= 0f) return overlay
        fun ch(shift: Int): Int {
            val o = (overlay shr shift) and 0xFF
            val a = (accent shr shift) and 0xFF
            return (o + (a - o) * amount).roundToInt().coerceIn(0, 255)
        }
        return (overlay and 0xFF000000.toInt()) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun linear(argb: Int): DoubleArray = doubleArrayOf(
        toLinear((argb shr 16) and 0xFF), toLinear((argb shr 8) and 0xFF), toLinear(argb and 0xFF),
    )

    private fun lum(c: DoubleArray): Double = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]

    private fun toLinear(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun encode(l: Double): Int {
        val v = l.coerceIn(0.0, 1.0)
        val s = if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055
        return (s * 255).roundToInt().coerceIn(0, 255)
    }

    /**
     * Gradient stops brought to three, so any accent can animate into any other stop by stop: one
     * colour repeats, two get their middle (the same picture as a two-stop gradient).
     */
    fun threeStops(stops: List<Int>): List<Int> = when {
        stops.isEmpty() -> emptyList()
        stops.size == 1 -> listOf(stops[0], stops[0], stops[0])
        stops.size == 2 -> listOf(stops[0], mid(stops[0], stops[1]), stops[1])
        else -> stops.take(3)
    }

    /** [to] turned by whole turns to lie within half a turn of [from]: an angle animates the short way round. */
    fun nearestAngle(from: Float, to: Float): Float {
        var t = to
        while (t - from > 180f) t -= 360f
        while (t - from < -180f) t += 360f
        return t
    }

    private fun mid(a: Int, b: Int): Int {
        fun ch(shift: Int) = ((((a shr shift) and 0xFF) + ((b shr shift) and 0xFF)) / 2.0).roundToInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
