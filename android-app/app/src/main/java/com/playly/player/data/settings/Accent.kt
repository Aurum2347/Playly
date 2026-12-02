package com.playly.player.data.settings

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 2.1: a gradient for accent fills (Play, main buttons, progress, switches): 2–3 colours along a
 * line turned by [angle] degrees (0 = left to right, positive = clockwise, as on screen).
 */
data class AccentGradient(val colors: List<Int>, val angle: Float) {
    fun encode(): String = colors.joinToString(",") { AccentColors.toHex(it).drop(1) } + ";" + angle

    companion object {
        const val MIN_STOPS = 2
        const val MAX_STOPS = 3
        val ANGLE_PRESETS = listOf(-90f, -45f, -15f, 15f, 45f, 90f)

        fun decode(text: String?): AccentGradient? {
            if (text.isNullOrBlank()) return null
            val parts = text.split(";")
            if (parts.size != 2) return null
            val colors = parts[0].split(",").map { AccentColors.parseHex(it) ?: return null }
            val angle = parts[1].toFloatOrNull() ?: return null
            if (colors.size !in MIN_STOPS..MAX_STOPS) return null
            return AccentGradient(colors, AccentColors.normalizeAngle(angle))
        }
    }
}

/** Colour maths for the accent picker, plain Kotlin so unit tests can run it. */
object AccentColors {
    /** WCAG AA for normal text. Below it the picker shows a soft warning. */
    const val MIN_CONTRAST = 4.5
    const val BLACK = 0xFF0A0A0C.toInt()
    const val WHITE = 0xFFF5F5F7.toInt()

    /** The monochrome preset (the desktop's neutral accent). */
    val MONOCHROME: Int = AccentChoice.Neutral.argb.toInt()

    fun toHex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

    /** "#RRGGBB", "RRGGBB" or "#RGB"; null when it is not a colour. */
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        val full = when (t.length) {
            3 -> t.map { "$it$it" }.joinToString("")
            6 -> t
            else -> return null
        }
        if (!full.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return (0xFF000000.toInt()) or full.toInt(16)
    }

    private fun channel(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    fun luminance(argb: Int): Double =
        0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Dark or light text, whichever reads better on every colour of [fills] (its worst one). */
    fun textOn(fills: List<Int>): Int =
        if (worstContrast(fills, BLACK) >= worstContrast(fills, WHITE)) BLACK else WHITE

    fun worstContrast(fills: List<Int>, text: Int): Double = fills.minOf { contrast(it, text) }

    /** True when even the better text colour reads poorly on [fills]. */
    fun lowContrast(fills: List<Int>): Boolean = worstContrast(fills, textOn(fills)) < MIN_CONTRAST

    /** Hue 0..360, saturation and value 0..1. */
    fun toHsv(argb: Int): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val d = hi - lo
        var h = when {
            d == 0f -> 0f
            hi == r -> 60f * (((g - b) / d) % 6f)
            hi == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }
        if (h < 0) h += 360f
        return floatArrayOf(h, if (hi == 0f) 0f else d / hi, hi)
    }

    fun fromHsv(h: Float, s: Float, v: Float): Int {
        val hue = ((h % 360f) + 360f) % 360f
        val c = v * s
        val x = c * (1 - abs((hue / 60f) % 2 - 1))
        val m = v - c
        val (r, g, b) = when ((hue / 60f).toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    /** -180 < angle <= 180. */
    fun normalizeAngle(angle: Float): Float {
        var a = angle % 360f
        if (a <= -180f) a += 360f
        if (a > 180f) a -= 360f
        return a
    }

    /** The turn from [from] to [to] the short way round (for animating a dial needle). */
    fun shortestTurn(from: Float, to: Float): Float = normalizeAngle(to - from)
}

/**
 * 2.1 stage 4: a ready-made accent of the editor: one colour or a gradient. [key] names it
 * (the UI maps it to a string); every preset reads well on the dark theme background.
 */
data class AccentPreset(val key: String, val color: Int, val gradient: AccentGradient? = null) {
    val fills: List<Int> get() = gradient?.colors ?: listOf(color)

    /** This preset is the accent [color] + [gradient] in use. */
    fun matches(color: Int, gradient: AccentGradient?): Boolean {
        val mine = this.gradient
        return if (mine == null) gradient == null && sameRgb(this.color, color) else gradient != null && sameGradient(mine, gradient)
    }

    companion object {
        fun sameRgb(a: Int, b: Int): Boolean = (a and 0xFFFFFF) == (b and 0xFFFFFF)

        /** Same colours in the same order and an angle within half a degree. */
        fun sameGradient(a: AccentGradient, b: AccentGradient): Boolean =
            a.colors.size == b.colors.size && a.colors.zip(b.colors).all { (x, y) -> sameRgb(x, y) } &&
                kotlin.math.abs(AccentColors.shortestTurn(a.angle, b.angle)) < 0.5f
    }
}

/** 2.1 stage 4: the accent editor's presets, monochrome first. */
object AccentLibrary {
    /** The theme background the presets are checked against. */
    const val DARK_BACKGROUND = 0xFF0A0A0C.toInt()
    /** Accent fill against the background: at least this (WCAG non-text contrast). */
    const val MIN_BACKGROUND_CONTRAST = 3.0

    private fun c(v: Long) = v.toInt()
    private fun g(a: Long, b: Long, angle: Float) = AccentGradient(listOf(a.toInt(), b.toInt()), angle)

    /** The default accent (Settings reset, the "Standard" theme). */
    val DEFAULT = AccentPreset("neutral", AccentChoice.Neutral.argb.toInt())

    val solid: List<AccentPreset> = listOf(
        DEFAULT,
        AccentPreset("silver", c(0xFFB8C2CC)),
        AccentPreset("sand", c(0xFFE7D3B0)),
        AccentPreset("blue", AccentChoice.Blue.argb.toInt()),
        AccentPreset("sky", c(0xFF7DD3FC)),
        AccentPreset("teal", c(0xFF5EEAD4)),
        AccentPreset("mint", AccentChoice.Green.argb.toInt()),
        AccentPreset("sage", c(0xFFB7C9A8)),
        AccentPreset("lime", c(0xFFBEF264)),
        AccentPreset("lemon", c(0xFFFDE68A)),
        AccentPreset("amber", c(0xFFFBBF24)),
        AccentPreset("orange", AccentChoice.Orange.argb.toInt()),
        AccentPreset("coral", c(0xFFFF8F7A)),
        AccentPreset("rose", c(0xFFFF8FA3)),
        AccentPreset("pink", AccentChoice.Pink.argb.toInt()),
        AccentPreset("orchid", c(0xFFE39CFF)),
        AccentPreset("violet", AccentChoice.Violet.argb.toInt()),
        AccentPreset("indigo", c(0xFFA5B4FC)),
    )

    val gradients: List<AccentPreset> = listOf(
        g(0xFFF0F0F0, 0xFF9AA4B0, 45f).let { AccentPreset("chrome", it.colors[0], it) },
        g(0xFFFFB57A, 0xFFFF8FA3, 30f).let { AccentPreset("sunset", it.colors[0], it) },
        g(0xFF84DDB0, 0xFF7DD3FC, 45f).let { AccentPreset("aurora", it.colors[0], it) },
        g(0xFF7DD3FC, 0xFFA5B4FC, 45f).let { AccentPreset("ocean", it.colors[0], it) },
        g(0xFFBBA6FF, 0xFFFF9EC4, 45f).let { AccentPreset("lilac", it.colors[0], it) },
        g(0xFFFDE68A, 0xFFFF8F7A, 30f).let { AccentPreset("ember", it.colors[0], it) },
    )

    val all: List<AccentPreset> = solid + gradients

    fun find(color: Int, gradient: AccentGradient?): AccentPreset? = all.firstOrNull { it.matches(color, gradient) }

    fun isDefault(color: Int, gradient: AccentGradient?): Boolean = DEFAULT.matches(color, gradient)
}
