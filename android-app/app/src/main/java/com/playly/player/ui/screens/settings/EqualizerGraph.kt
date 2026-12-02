package com.playly.player.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.playback.audio.Biquad
import com.playly.player.playback.audio.Equalizer
import com.playly.player.playback.audio.SpectrumAnalyzer
import com.playly.player.playback.audio.SpectrumTap
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/** The graph shows ±14 dB so a curve built from neighbouring boosts still fits. */
private const val VIEW_DB = 14f
private const val CURVE_POINTS = 96
private const val RESPONSE_RATE = 48_000.0
private val LOG_SPAN = ln(SpectrumAnalyzer.MAX_HZ / SpectrumAnalyzer.MIN_HZ)

/** 0..1 across the graph for [hz] on the 20 Hz - 20 kHz log axis. */
internal fun freqToX(hz: Double): Float = (ln(hz / SpectrumAnalyzer.MIN_HZ) / LOG_SPAN).toFloat().coerceIn(0f, 1f)

/** What the 15 filters do together, in dB, at [CURVE_POINTS] frequencies on the log axis. */
internal fun responseCurve(gains: List<Float>): FloatArray {
    val filters = gains.mapIndexed { band, gain ->
        Biquad.design(Biquad.typeOf(band), Equalizer.BANDS[band].toDouble(), gain.toDouble(), Equalizer.Q, RESPONSE_RATE)
    }
    return FloatArray(CURVE_POINTS) { i ->
        val hz = SpectrumAnalyzer.MIN_HZ * (SpectrumAnalyzer.MAX_HZ / SpectrumAnalyzer.MIN_HZ).pow(i / (CURVE_POINTS - 1.0))
        filters.sumOf { it.responseDb(hz, RESPONSE_RATE) }.toFloat()
    }
}

/**
 * The equaliser as a picture: what is playing right now (live spectrum, only while this is on
 * screen), the response curve of the bands, and a handle per band. A finger moves the nearest
 * handle; drawn sideways it shapes several bands in one stroke. Values go out on release.
 */
@Composable
internal fun EqualizerGraph(
    gains: List<Float>,
    enabled: Boolean,
    onSet: (Map<Int, Float>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PlaylyTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val density = LocalDensity.current
    // Bands under the finger in the current stroke; cleared once the store has them.
    val stroke = remember { mutableStateMapOf<Int, Float>() }
    var activeBand by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(gains) { if (activeBand == null) stroke.clear() }
    val shown = gains.mapIndexed { band, g -> stroke[band] ?: g }
    val curve = remember(shown) { responseCurve(shown) }
    val latestSet by rememberUpdatedState(onSet)

    val analyzer = remember { SpectrumAnalyzer() }
    val samples = remember { FloatArray(analyzer.size) }
    val frame = remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        SpectrumTap.acquire()
        onDispose { SpectrumTap.release() }
    }
    LaunchedEffect(analyzer) {
        var last = 0L
        var lastPosition = -1L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                val position = SpectrumTap.position
                if (position != lastPosition && SpectrumTap.read(samples)) {
                    analyzer.update(samples, SpectrumTap.sampleRate, dt)
                } else {
                    analyzer.decay(dt)
                }
                lastPosition = position
                frame.intValue++
            }
        }
    }

    com.playly.player.designsystem.components.TickWhen(activeBand?.let { shown[it] == 0f } == true)
    val description = stringResource(R.string.eq_graph_description)
    val label = activeBand?.let { band ->
        "${Equalizer.bandLabel(Equalizer.BANDS[band])} · ${formatDb(shown[band], locale)}"
    }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(18.dp)) {
            if (label != null) {
                Text(
                    label,
                    style = PlaylyTheme.typography.caption,
                    color = colors.accent,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(196.dp)
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    val padPx = with(density) { HANDLE_PAD.toPx() }
                    fun bandAt(x: Float): Int {
                        val w = size.width - 2 * padPx
                        var best = 0
                        var bestDist = Float.MAX_VALUE
                        Equalizer.BANDS.forEachIndexed { i, hz ->
                            val d = abs(padPx + freqToX(hz.toDouble()) * w - x)
                            if (d < bestDist) {
                                bestDist = d
                                best = i
                            }
                        }
                        return best
                    }
                    fun dbAt(y: Float): Float {
                        val h = size.height - 2 * padPx
                        val db = VIEW_DB - (y - padPx) / h * 2 * VIEW_DB
                        return Equalizer.clampDb(db)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        stroke.clear()
                        var band = bandAt(down.position.x)
                        activeBand = band
                        stroke[band] = dbAt(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            band = bandAt(change.position.x)
                            activeBand = band
                            stroke[band] = dbAt(change.position.y)
                        }
                        activeBand = null
                        if (stroke.isNotEmpty()) latestSet(stroke.toMap())
                    }
                },
        ) {
            val pad = HANDLE_PAD.toPx()
            val w = size.width - 2 * pad
            val h = size.height - 2 * pad
            fun y(db: Float) = pad + (VIEW_DB - db.coerceIn(-VIEW_DB, VIEW_DB)) / (2 * VIEW_DB) * h

            drawRoundRect(colors.surfaceRaised, cornerRadius = CornerRadius(14.dp.toPx()))
            // Grid: 0 dB stronger, ±6 and ±12 faint; one hairline per band.
            listOf(-12f, -6f, 6f, 12f).forEach { db ->
                drawLine(colors.borderFaint, Offset(pad, y(db)), Offset(pad + w, y(db)), 1.dp.toPx())
            }
            drawLine(colors.borderSoft, Offset(pad, y(0f)), Offset(pad + w, y(0f)), 1.dp.toPx())

            frame.intValue // redraw every frame, without recomposing
            drawSpectrum(analyzer.output, pad, w, h, colors.textPrimary.copy(alpha = if (enabled) 0.10f else 0.07f))

            val curveColor = if (enabled) colors.accent else colors.textMuted
            val line = Path()
            val fill = Path()
            curve.forEachIndexed { i, db ->
                val px = pad + i / (CURVE_POINTS - 1f) * w
                val py = y(db)
                if (i == 0) {
                    line.moveTo(px, py)
                    fill.moveTo(px, y(0f))
                    fill.lineTo(px, py)
                } else {
                    line.lineTo(px, py)
                    fill.lineTo(px, py)
                }
            }
            fill.lineTo(pad + w, y(0f))
            fill.close()
            drawPath(
                fill,
                Brush.verticalGradient(
                    listOf(curveColor.copy(alpha = 0.28f), curveColor.copy(alpha = 0.04f), curveColor.copy(alpha = 0.28f)),
                    startY = y(VIEW_DB),
                    endY = y(-VIEW_DB),
                ),
            )
            drawPath(line, curveColor, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            Equalizer.BANDS.forEachIndexed { band, hz ->
                val cx = pad + freqToX(hz.toDouble()) * w
                val cy = y(shown[band])
                val active = band == activeBand
                val r = (if (active) 8.dp else 5.dp).toPx()
                if (active) drawCircle(curveColor.copy(alpha = 0.25f), radius = r * 2.2f, center = Offset(cx, cy))
                drawCircle(colors.background, radius = r + 1.5.dp.toPx(), center = Offset(cx, cy))
                drawCircle(if (shown[band] == 0f && !active) colors.textMuted else curveColor, radius = r, center = Offset(cx, cy))
            }
        }
        // Band labels under their handles: every other one, so they never collide on a phone.
        Box(Modifier.fillMaxWidth().height(16.dp).padding(horizontal = HANDLE_PAD)) {
            BandLabels()
        }
    }
}

private val HANDLE_PAD = 12.dp
private val LABEL_WIDTH = 36.dp

@Composable
private fun BandLabels() {
    val colors = PlaylyTheme.colors
    val style = PlaylyTheme.typography.caption
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Equalizer.BANDS.forEachIndexed { band, hz ->
            if (band % 2 == 0) {
                val x = width * freqToX(hz.toDouble())
                Text(
                    Equalizer.bandLabel(hz),
                    style = style,
                    color = colors.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .offset(x = x - LABEL_WIDTH / 2)
                        .width(LABEL_WIDTH),
                )
            }
        }
    }
}

/** Spectrum bars behind the curve, rounded at the top. */
private fun DrawScope.drawSpectrum(levels: FloatArray, pad: Float, w: Float, h: Float, color: Color) {
    val n = levels.size
    val slot = w / n
    val barW = slot * 0.62f
    val bottom = pad + h
    for (i in 0 until n) {
        val level = levels[i]
        if (level <= 0.01f) continue
        val bh = level * h
        drawRoundRect(
            color,
            topLeft = Offset(pad + i * slot + (slot - barW) / 2, bottom - bh),
            size = Size(barW, bh),
            cornerRadius = CornerRadius(barW / 2),
        )
    }
}
