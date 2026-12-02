package com.playly.player.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import com.playly.player.data.settings.AccentColors
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** True when the accent is a gradient (2.1), not one colour. */
val PlaylyColors.accentIsGradient: Boolean get() = accentStops.size >= 2

/**
 * The accent as a paint for filled controls (Play, primary buttons, progress, switches): the
 * plain [PlaylyColors.accent], or the user's gradient stretched over whatever it fills.
 */
val PlaylyColors.accentPaint: Brush
    get() = if (accentIsGradient) AngledGradient(accentStops, accentAngle) else SolidColor(accent)

/**
 * A linear gradient along [angle] degrees (0 = left to right, positive = clockwise), sized to the
 * area it paints, so the same brush fits a small button and a whole screen. Shared with the
 * gradient wallpaper.
 */
@Immutable
class AngledGradient(val stops: List<Color>, val angle: Float) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val (start, end) = gradientLine(angle, size)
        return LinearGradientShader(start, end, stops)
    }

    override fun equals(other: Any?): Boolean = other is AngledGradient && other.stops == stops && other.angle == angle

    override fun hashCode(): Int = stops.hashCode() * 31 + angle.hashCode()
}

/** The same gradient for a fixed [size]. */
fun gradientBrush(stops: List<Color>, angle: Float, size: Size): Brush {
    val (start, end) = gradientLine(angle, size)
    return Brush.linearGradient(stops, start = start, end = end)
}

/** Ends of the gradient line through the centre, long enough that the corners get the end colours. */
fun gradientLine(angle: Float, size: Size): Pair<Offset, Offset> {
    val rad = Math.toRadians(angle.toDouble())
    val dx = cos(rad).toFloat()
    val dy = sin(rad).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    return Offset(c.x - dx * half, c.y - dy * half) to Offset(c.x + dx * half, c.y + dy * half)
}

/**
 * 2.1 stage 4.2: this palette with [stops] (1–3 colours; one = a plain accent) as its accent and
 * the rest lightly toned by it (see [AccentTone]): panels, bars, sheets, the unfilled tracks,
 * chips, dividers, pressed rows, muted text and secondary icons. Built from the stock palette
 * each time, so toning never stacks; the panels keep their current opacity (background picture).
 * Text on the accent is chosen for the worst of its colours unless [onAccent] is given.
 */
fun PlaylyColors.withAccent(stops: List<Color>, angle: Float, onAccent: Color? = null): PlaylyColors {
    val stock = PlaylyColors()
    val first = stops.firstOrNull() ?: stock.accent
    val gradient = stops.size >= 2 && stops.any { it != first }
    val source = first.toArgb()
    val w = AccentTone.weight(source)
    fun tone(c: Color, amount: Float, alphaOf: Color) =
        Color(AccentTone.tone(c.toArgb(), source, amount * w)).copy(alpha = alphaOf.alpha)
    fun overlay(c: Color) = Color(AccentTone.overlay(c.toArgb(), source, AccentTone.OVERLAY * w))
    return copy(
        accent = first,
        onAccent = onAccent ?: if (gradient) Color(AccentColors.textOn(stops.map { it.toArgb() })) else contentOn(first),
        accentStops = if (gradient) stops else emptyList(),
        accentAngle = if (gradient) angle else 0f,
        elevated = tone(stock.elevated, AccentTone.SURFACE, elevated),
        surface = tone(stock.surface, AccentTone.SURFACE, surface),
        surfaceRaised = tone(stock.surfaceRaised, AccentTone.SURFACE, surfaceRaised),
        surfaceOverlay = tone(stock.surfaceOverlay, AccentTone.SURFACE, surfaceOverlay),
        track = tone(stock.track, AccentTone.TRACK, track),
        textMuted = tone(stock.textMuted, AccentTone.TEXT, textMuted),
        textFaint = tone(stock.textFaint, AccentTone.TEXT, textFaint),
        element = overlay(stock.element),
        elementStrong = overlay(stock.elementStrong),
        border = overlay(stock.border),
        borderSoft = overlay(stock.borderSoft),
        borderFaint = overlay(stock.borderFaint),
        pressed = overlay(stock.pressed),
        selected = overlay(stock.selected),
    )
}

/**
 * [base] with the accent [stops] at [angle], every derived colour animated when they change (a
 * new accent, a theme, a cover colour coming or going): each of three stops glides to its new
 * colour, so a gradient and a plain colour turn into each other without a jump at the end, and
 * the angle turns the short way round. Reduced motion: a short fade.
 */
@Composable
fun animatedAccentColors(base: PlaylyColors, stops: List<Color>, angle: Float, motion: PlaylyMotion): PlaylyColors {
    val raw = stops.ifEmpty { listOf(PlaylyColors().accent) }
    val gradient = raw.size >= 2
    val targets = remember(raw) { AccentTone.threeStops(raw.map { it.toArgb() }).map { Color(it) } }
    val onTarget = remember(raw) {
        if (gradient) Color(AccentColors.textOn(raw.map { it.toArgb() })) else contentOn(raw.first())
    }
    val spec = motion.tone<Color>()
    val s0 by animateColorAsState(targets[0], spec, label = "accentStop0")
    val s1 by animateColorAsState(targets[1], spec, label = "accentStop1")
    val s2 by animateColorAsState(targets[2], spec, label = "accentStop2")
    val on by animateColorAsState(onTarget, spec, label = "onAccent")
    // A plain colour keeps the last gradient's angle, so the next gradient turns from there.
    val lastAngle = remember { floatArrayOf(angle) }
    if (gradient) lastAngle[0] = AccentTone.nearestAngle(lastAngle[0], angle)
    val angleTarget = lastAngle[0]
    val turned by animateFloatAsState(angleTarget, motion.tone(), label = "accentAngle")
    return remember(base, s0, s1, s2, on, turned) {
        val animated = if (s0 == s1 && s1 == s2) listOf(s0) else listOf(s0, s1, s2)
        base.withAccent(animated, AccentColors.normalizeAngle(turned), on)
    }
}
