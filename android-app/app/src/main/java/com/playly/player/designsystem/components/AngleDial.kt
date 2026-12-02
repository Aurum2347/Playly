package com.playly.player.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.settings.AccentColors
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A round dial for an angle over the full circle (0° = to the right, clockwise positive). Drag
 * anywhere to turn the needle; it catches on the [presets] with a tick. The presets sit around
 * the face like hours on a clock; tapping one turns the needle there with an animation. With
 * [preview] the face shows those colours as a gradient at the current angle.
 */
@Composable
fun AngleDial(
    angle: Float,
    onAngle: (Float) -> Unit,
    modifier: Modifier = Modifier,
    presets: List<Float> = AngleDialRules.PRESETS,
    preview: List<Color>? = null,
    /** Null (default): sized from the width it gets and the font scale (see AngleDialRules.side). */
    size: Dp? = null,
) {
    BoxWithConstraints(modifier) {
        val fontScale = LocalDensity.current.fontScale
        val available = if (constraints.hasBoundedWidth) maxWidth.value else Float.POSITIVE_INFINITY
        val side = size?.value ?: AngleDialRules.side(available, fontScale)
        DialFace(angle, onAngle, presets, preview, side.dp, AngleDialRules.labelSize(fontScale, side).dp)
    }
}

@Composable
private fun DialFace(
    angle: Float,
    onAngle: (Float) -> Unit,
    presets: List<Float>,
    preview: List<Color>?,
    size: Dp,
    labelSize: Dp,
) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onAngle)
    // The needle is drawn from this; it follows [angle] and animates preset taps.
    val needle = remember { Animatable(angle) }
    // Set while a tap turns the needle, so the new [angle] coming back does not cut the animation short.
    val turning = remember { mutableStateOf(false) }
    LaunchedEffect(angle) {
        if (!turning.value && abs(AccentColors.shortestTurn(needle.value, angle)) > 0.01f) needle.snapTo(angle)
    }
    val turnTo: (Float) -> Unit = { target ->
        turning.value = true
        latest(target)
        scope.launch {
            try {
                if (motion.reduced) {
                    needle.snapTo(target)
                } else {
                    val from = needle.value
                    needle.animateTo(from + AccentColors.shortestTurn(from, target), motion.softSpring())
                    needle.snapTo(AccentColors.normalizeAngle(needle.value))
                }
            } finally {
                turning.value = false
            }
        }
    }
    val measurer = rememberTextMeasurer()
    // Sized in dp (already scaled for the font in AngleDialRules.labelSize), so it fits the band.
    val labelStyle = TextStyle(fontSize = with(LocalDensity.current) { labelSize.toSp() }, color = colors.textMuted)
    val description = stringResource(R.string.dial_description)
    val presetLabels = presets.map { AngleDialRules.label(it) }
    val presetActions = presets.mapIndexed { i, p ->
        CustomAccessibilityAction(presetLabels[i]) { turnTo(p); true }
    }
    Canvas(
        Modifier
            .size(size)
            .semantics {
                contentDescription = description
                stateDescription = AngleDialRules.label(angle)
                progressBarRangeInfo = ProgressBarRangeInfo(angle, -180f..180f, steps = 0)
                setProgress { target ->
                    latest(AccentColors.normalizeAngle(target))
                    true
                }
                customActions = presetActions
            }
            .pointerInput(presets, motion.reduced) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val geo = AngleDialRules.Geometry(this.size.width.toFloat())
                    val tapped = presets.indexOfFirst { geo.hitsLabel(down.position, it) }
                    down.consume()
                    var moved = false
                    var last = needle.value
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        if (moved) {
                            val raw = geo.angleAt(change.position)
                            val caught = AngleDialRules.snap(raw, presets)
                            if (caught != null && caught != last) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            val next = caught ?: raw
                            last = next
                            scope.launch { needle.snapTo(next) }
                            latest(next)
                        }
                        change.consume()
                    }
                    if (!moved) {
                        // A tap: on a preset label turns there, elsewhere points the needle at the finger.
                        val target = if (tapped >= 0) presets[tapped] else geo.angleAt(down.position)
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        turnTo(target)
                    }
                }
            },
    ) {
        val geo = AngleDialRules.Geometry(this.size.width)
        val face = geo.faceRadius
        if (preview != null && preview.size >= 2) {
            val r = Math.toRadians(needle.value.toDouble())
            val dir = Offset(cos(r).toFloat(), sin(r).toFloat())
            drawCircle(Brush.linearGradient(preview, start = center - dir * face, end = center + dir * face), radius = face)
        } else {
            drawCircle(colors.surfaceRaised, face)
        }
        drawCircle(colors.border, face, style = Stroke(1.dp.toPx()))
        // Ticks every 15°, longer at the presets.
        for (i in 0 until 24) {
            val a = i * 15f
            val isPreset = presets.any { abs(AccentColors.shortestTurn(it, a)) < 0.5f }
            val rad = Math.toRadians(a.toDouble())
            val outer = face - 3.dp.toPx()
            val inner = outer - (if (isPreset) 9.dp else 5.dp).toPx()
            drawLine(
                if (isPreset) colors.textSecondary else colors.textFaint,
                Offset(center.x + inner * cos(rad).toFloat(), center.y + inner * sin(rad).toFloat()),
                Offset(center.x + outer * cos(rad).toFloat(), center.y + outer * sin(rad).toFloat()),
                strokeWidth = (if (isPreset) 2.dp else 1.dp).toPx(),
                cap = StrokeCap.Round,
            )
        }
        // Preset labels around the face.
        presets.forEachIndexed { i, p ->
            val layout = measurer.measure(presetLabels[i], labelStyle)
            val at = geo.labelCenter(p)
            drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
        }
        // Needle with a knob at its tip and a hub in the middle.
        val rad = Math.toRadians(needle.value.toDouble())
        val tipR = face - 14.dp.toPx()
        val tip = Offset(center.x + tipR * cos(rad).toFloat(), center.y + tipR * sin(rad).toFloat())
        val ink = if (preview != null) Color.White else colors.accent
        drawLine(Color.Black.copy(alpha = 0.25f), center, tip + Offset(0f, 1.dp.toPx()), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        drawLine(ink, center, tip, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(ink, 7.dp.toPx(), tip)
        drawCircle(colors.background, 3.dp.toPx(), tip)
        drawCircle(ink, 5.dp.toPx(), center)
    }
}

/** Dial maths, apart for tests. */
object AngleDialRules {
    val PRESETS = listOf(-90f, -45f, -15f, 15f, 45f, 90f)

    /** How close (degrees) a drag must come to a preset to catch on it. */
    const val SNAP = 4f

    /** Dial side (dp) at font scale 1. */
    const val BASE = 200f
    private const val MIN = 140f
    private const val MAX_GROWTH = 1.6f

    /** Side (dp): grows with large fonts (labels need room), never wider than [available]. */
    fun side(available: Float, fontScale: Float): Float {
        val wanted = BASE * fontScale.coerceIn(1f, MAX_GROWTH)
        return minOf(wanted, available).coerceAtLeast(minOf(MIN, available)).coerceAtLeast(0f)
    }

    /** Label text (dp): follows the font scale, but no larger than the label band of a [side] dial allows. */
    fun labelSize(fontScale: Float, side: Float): Float = 11f * minOf(fontScale.coerceAtLeast(0.5f), 1.3f * side / BASE)

    fun label(angle: Float): String {
        val a = AccentColors.normalizeAngle(angle).roundToInt()
        return if (a > 0) "+$a°" else "$a°"
    }

    fun snap(angle: Float, presets: List<Float>): Float? =
        presets.firstOrNull { abs(AccentColors.shortestTurn(it, angle)) <= SNAP }

    class Geometry(private val side: Float) {
        private val c = Offset(side / 2f, side / 2f)

        /** The face leaves an outer band for the labels. */
        val faceRadius = side / 2f * 0.74f
        private val labelRadius = side / 2f * 0.88f

        fun angleAt(p: Offset): Float =
            Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat().let { AccentColors.normalizeAngle(it) }

        fun labelCenter(angle: Float): Offset {
            val rad = Math.toRadians(angle.toDouble())
            return Offset(c.x + labelRadius * cos(rad).toFloat(), c.y + labelRadius * sin(rad).toFloat())
        }

        fun hitsLabel(p: Offset, angle: Float): Boolean {
            val l = labelCenter(angle)
            return hypot(p.x - l.x, p.y - l.y) <= side * 0.1f
        }
    }
}
