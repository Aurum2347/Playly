package com.playly.player.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.settings.AccentColors
import com.playly.player.designsystem.PlaylyTheme
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Playly's own colour picker: a ring of hues around a saturation / brightness square. Drag on
 * the ring to turn the hue, in the square to pick how vivid and how bright. [color] is ARGB.
 * TalkBack gets the HEX value and actions to step hue, saturation and brightness.
 */
@Composable
fun PlaylyColorWheel(color: Int, onColor: (Int) -> Unit, modifier: Modifier = Modifier, maxSize: Dp = 280.dp) {
    val haptics = LocalHapticFeedback.current
    // Kept as HSV so a grey keeps its hue while the user drags saturation back up.
    var hsv by remember { mutableStateOf(AccentColors.toHsv(color)) }
    LaunchedEffect(color) {
        if (AccentColors.fromHsv(hsv[0], hsv[1], hsv[2]) != color) hsv = AccentColors.toHsv(color)
    }
    val latest by rememberUpdatedState(onColor)
    fun set(h: Float, s: Float, v: Float) {
        hsv = floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        latest(AccentColors.fromHsv(hsv[0], hsv[1], hsv[2]))
    }
    val hueUp = stringResource(R.string.picker_hue_up)
    val hueDown = stringResource(R.string.picker_hue_down)
    val satUp = stringResource(R.string.picker_saturation_up)
    val satDown = stringResource(R.string.picker_saturation_down)
    val valUp = stringResource(R.string.picker_brightness_up)
    val valDown = stringResource(R.string.picker_brightness_down)
    val description = stringResource(R.string.picker_description)
    val hex = AccentColors.toHex(color)
    BoxWithConstraints(modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)) {
        val side = minOf(maxWidth, maxSize)
        Canvas(
            Modifier
                .size(side)
                .semantics {
                    contentDescription = description
                    stateDescription = hex
                    customActions = listOf(
                        CustomAccessibilityAction(hueUp) { set(hsv[0] + 15f, hsv[1], hsv[2]); true },
                        CustomAccessibilityAction(hueDown) { set(hsv[0] - 15f, hsv[1], hsv[2]); true },
                        CustomAccessibilityAction(satUp) { set(hsv[0], hsv[1] + 0.1f, hsv[2]); true },
                        CustomAccessibilityAction(satDown) { set(hsv[0], hsv[1] - 0.1f, hsv[2]); true },
                        CustomAccessibilityAction(valUp) { set(hsv[0], hsv[1], hsv[2] + 0.1f); true },
                        CustomAccessibilityAction(valDown) { set(hsv[0], hsv[1], hsv[2] - 0.1f); true },
                    )
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val geo = WheelGeometry(size.width.toFloat())
                        val onRing = geo.onRing(down.position)
                        val inSquare = geo.inSquare(down.position)
                        if (!onRing && !inSquare) return@awaitEachGesture
                        fun apply(p: Offset) {
                            if (onRing) {
                                set(geo.hueAt(p), hsv[1], hsv[2])
                            } else {
                                val (s, v) = geo.svAt(p)
                                set(hsv[0], s, v)
                            }
                        }
                        apply(down.position)
                        down.consume()
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            apply(change.position)
                            change.consume()
                        }
                    }
                },
        ) {
            val geo = WheelGeometry(size.width)
            val ring = geo.ringWidth
            // Hue ring: the sweep starts at 3 o'clock and turns clockwise, like WheelGeometry.hueAt.
            drawCircle(
                Brush.sweepGradient(HUES, center),
                radius = geo.ringRadius,
                style = Stroke(ring),
            )
            val sq = geo.squareSide
            val tl = Offset(center.x - sq / 2, center.y - sq / 2)
            val corner = CornerRadius(sq * 0.06f)
            drawRoundRect(Color.hsv(hsv[0], 1f, 1f), tl, Size(sq, sq), corner)
            drawRoundRect(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), tl.x, tl.x + sq), tl, Size(sq, sq), corner)
            drawRoundRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), tl.y, tl.y + sq), tl, Size(sq, sq), corner)
            // Thumbs: a ring with the picked colour inside.
            val hueRad = Math.toRadians(hsv[0].toDouble())
            val hueAt = Offset(center.x + geo.ringRadius * cos(hueRad).toFloat(), center.y + geo.ringRadius * sin(hueRad).toFloat())
            thumb(hueAt, ring * 0.42f, Color.hsv(hsv[0], 1f, 1f))
            val svAt = Offset(tl.x + hsv[1] * sq, tl.y + (1f - hsv[2]) * sq)
            thumb(svAt, ring * 0.42f, Color(color))
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.thumb(at: Offset, radius: Float, fill: Color) {
    drawCircle(Color.Black.copy(alpha = 0.35f), radius + 3.dp.toPx(), at + Offset(0f, 1.dp.toPx()))
    drawCircle(Color.White, radius + 2.dp.toPx(), at)
    drawCircle(fill, radius - 1.dp.toPx(), at)
}

/** Where the ring and the square sit in a wheel [side] pixels wide; apart for tests. */
class WheelGeometry(side: Float) {
    val ringWidth = side * 0.09f
    val ringRadius = side / 2f - ringWidth / 2f
    private val inner = side / 2f - ringWidth
    val squareSide = (inner - side * 0.04f) * sqrt(2f)
    private val c = Offset(side / 2f, side / 2f)

    fun onRing(p: Offset): Boolean {
        val d = hypot(p.x - c.x, p.y - c.y)
        // A little extra on both sides of the ring makes it easy to catch.
        return d >= inner - ringWidth * 0.4f && d <= c.x + ringWidth * 0.3f
    }

    fun inSquare(p: Offset): Boolean {
        val h = squareSide / 2f + ringWidth * 0.3f
        return p.x in (c.x - h)..(c.x + h) && p.y in (c.y - h)..(c.y + h)
    }

    /** Hue at [p]: 0 at 3 o'clock, growing clockwise. */
    fun hueAt(p: Offset): Float {
        val deg = Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat()
        return (deg + 360f) % 360f
    }

    /** Saturation (left to right) and value (bottom to top) at [p], clamped to the square. */
    fun svAt(p: Offset): Pair<Float, Float> {
        val left = c.x - squareSide / 2f
        val top = c.y - squareSide / 2f
        return ((p.x - left) / squareSide).coerceIn(0f, 1f) to (1f - (p.y - top) / squareSide).coerceIn(0f, 1f)
    }
}

private val HUES = (0..6).map { Color.hsv((it * 60f) % 360f, 1f, 1f) }

/**
 * The full picker block: wheel, HEX field and the presets (the first preset is the monochrome
 * accent).
 */
@Composable
fun PlaylyColorPicker(
    color: Int,
    onColor: (Int) -> Unit,
    presets: List<Int>,
    modifier: Modifier = Modifier,
    wheelSize: Dp = 260.dp,
) {
    val spacing = PlaylyTheme.spacing
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        PlaylyColorWheel(color, onColor, maxSize = wheelSize)
        HexField(color, onColor)
        if (presets.isNotEmpty()) SwatchRow(stringResource(R.string.picker_presets), presets, color, onColor)
    }
}

@Composable
private fun HexField(color: Int, onColor: (Int) -> Unit) {
    val hex = AccentColors.toHex(color)
    var text by remember { mutableStateOf(hex) }
    // The field follows the wheel; a half-typed value stays until the wheel moves.
    LaunchedEffect(hex) {
        if (AccentColors.parseHex(text)?.let { it and 0xFFFFFF } != (color and 0xFFFFFF)) text = hex
    }
    val digits = text.removePrefix("#")
    // Shown once the user leaves a value that is not a colour (3 digits expand on Done).
    var tried by remember { mutableStateOf(false) }
    val invalid = tried && AccentColors.parseHex(text) == null
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm)) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(color)).border(1.dp, PlaylyTheme.colors.border, CircleShape),
            )
            PlaylyTextField(
                value = text,
                onValueChange = { value ->
                    // Only hex digits, at most six; a full value applies at once.
                    val clean = value.filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }.take(6).uppercase()
                    text = "#$clean"
                    tried = false
                    if (clean.length == 6) AccentColors.parseHex(clean)?.let(onColor)
                },
                label = stringResource(R.string.picker_hex),
                onImeAction = {
                    tried = true
                    AccentColors.parseHex(text)?.let(onColor)
                },
                modifier = Modifier.weight(1f),
            )
        }
        if (invalid && digits.isNotEmpty()) {
            Text(
                stringResource(R.string.picker_hex_invalid),
                style = PlaylyTheme.typography.caption,
                color = PlaylyTheme.colors.danger,
                modifier = Modifier.padding(start = 44.dp, top = PlaylyTheme.spacing.xxs),
            )
        }
    }
}

@Composable
private fun SwatchRow(title: String, swatches: List<Int>, current: Int, onPick: (Int) -> Unit) {
    val colors = PlaylyTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
        Text(title, style = PlaylyTheme.typography.caption, color = colors.textMuted)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
            items(swatches) { swatch ->
                val chosen = (swatch and 0xFFFFFF) == (current and 0xFFFFFF)
                val name = AccentColors.toHex(swatch)
                Row(
                    Modifier
                        .size(PlaylyTheme.spacing.minTouch)
                        .clip(CircleShape)
                        .clickable { onPick(swatch) }
                        .semantics {
                            contentDescription = name
                            selected = chosen
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Canvas(Modifier.size(34.dp)) {
                        val r = size.minDimension / 2
                        if (chosen) drawCircle(colors.textPrimary, r)
                        drawCircle(colors.background, if (chosen) r - 2.dp.toPx() else r)
                        drawCircle(Color(swatch), if (chosen) r - 4.dp.toPx() else r - 1.dp.toPx())
                    }
                }
            }
        }
    }
}
