package com.playly.player.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.playly.player.data.settings.VisualizerStyle
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.accentPaint
import com.playly.player.playback.audio.SpectrumAnalyzer
import com.playly.player.playback.audio.SpectrumTap
import com.playly.player.ui.backdrop.decorativeMotionAllowed

/** Pure sizes of the player spectrum, for tests. */
internal object VisualizerRules {
    const val BANDS = 28
    const val FFT_SIZE = 2048

    /** Room kept free around the cover for the spectrum, and its share cap for a small cover. */
    val RING_MAX = 20.dp
    const val RING_SHARE = 0.08f

    /** Space between the cover's edge and the start of a bar or the wave. */
    const val GAP_SHARE = 0.18f

    /** The ring around a cover box [art] wide: at most [RING_MAX], at most [RING_SHARE] of it. */
    fun ring(art: Dp): Dp = minOf(RING_MAX, art * RING_SHARE)
}

/** True when the visualizer is drawn (not off, no reduced motion, no battery saver). */
@Composable
internal fun visualizerShown(style: VisualizerStyle): Boolean = style != VisualizerStyle.Off && decorativeMotionAllowed()

/**
 * Bars or a wave around the cover, from the sound the speaker plays now ([SpectrumTap], the same
 * tap the equaliser graph uses). Fills a box [ring] larger than the cover on every side; the
 * cover (corner radius [corner]) sits centred in it, the spectrum only in the ring, so it never
 * overlaps the cover. Mirrored: left and right, top and bottom match. The frame loop runs only
 * while the app is on screen and something plays (then lets the levels sink to zero), and not
 * at all when off, with reduced motion or on battery saver.
 */
@Composable
internal fun PlayerVisualizer(style: VisualizerStyle, playing: Boolean, ring: Dp, corner: Dp, modifier: Modifier = Modifier) {
    if (!visualizerShown(style)) return
    val analyzer = remember { SpectrumAnalyzer(bars = VisualizerRules.BANDS, size = VisualizerRules.FFT_SIZE) }
    val samples = remember { FloatArray(analyzer.size) }
    val frame = remember { mutableLongStateOf(0L) }
    DisposableEffect(Unit) {
        SpectrumTap.acquire()
        onDispose { SpectrumTap.release() }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(analyzer, playing, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            var lastPosition = -1L
            while (playing || !analyzer.isSilent) {
                withFrameNanos { now ->
                    val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                    last = now
                    val position = SpectrumTap.position
                    if (playing && position != lastPosition && SpectrumTap.read(samples)) {
                        analyzer.update(samples, SpectrumTap.sampleRate, dt)
                    } else {
                        analyzer.decay(dt)
                    }
                    lastPosition = position
                    frame.longValue = now
                }
            }
        }
    }
    val brush = PlaylyTheme.colors.accentPaint
    val cache = remember { RingCache() }
    Canvas(modifier.clearAndSetSemantics { }) {
        frame.longValue // redraw each frame, without recomposition
        val ringPx = ring.toPx()
        val w = size.width - ringPx * 2f
        val h = size.height - ringPx * 2f
        if (w <= 0f || h <= 0f || ringPx <= 0f) return@Canvas
        val gap = ringPx * VisualizerRules.GAP_SHARE
        val reach = ringPx - gap
        val bars = style == VisualizerStyle.Bars
        cache.update(w, h, corner.toPx(), spacing = (if (bars) 6.dp else 5.dp).toPx())
        val levels = analyzer.output
        if (bars) {
            val stroke = 2.5.dp.toPx()
            val usable = (reach - stroke / 2f).coerceAtLeast(0f)
            for (i in 0 until cache.count) {
                val o = i * 5
                val level = VisualizerGeometry.levelAt(levels, cache.geometry[o + 4])
                val nx = cache.geometry[o + 2]
                val ny = cache.geometry[o + 3]
                val x = ringPx + cache.geometry[o] + nx * gap
                val y = ringPx + cache.geometry[o + 1] + ny * gap
                val len = usable * level
                drawLine(brush, Offset(x, y), Offset(x + nx * len, y + ny * len), strokeWidth = stroke, cap = StrokeCap.Round, alpha = 0.8f)
            }
        } else {
            drawWave(brush, cache, levels, ringPx, gap, reach, corner.toPx())
        }
    }
}

private fun DrawScope.drawWave(brush: Brush, cache: RingCache, levels: FloatArray, ringPx: Float, gap: Float, reach: Float, corner: Float) {
    val n = cache.count
    val pts = cache.points
    for (i in 0 until n) {
        val o = i * 5
        val off = gap + reach * 0.9f * VisualizerGeometry.levelAt(levels, cache.geometry[o + 4])
        pts[i * 2] = ringPx + cache.geometry[o] + cache.geometry[o + 2] * off
        pts[i * 2 + 1] = ringPx + cache.geometry[o + 1] + cache.geometry[o + 3] * off
    }
    val path = cache.path
    path.reset()
    // A smooth closed curve: through the midpoints, each point a control point.
    path.moveTo((pts[2 * n - 2] + pts[0]) / 2f, (pts[2 * n - 1] + pts[1]) / 2f)
    for (i in 0 until n) {
        val j = (i + 1) % n
        path.quadraticTo(pts[i * 2], pts[i * 2 + 1], (pts[i * 2] + pts[j * 2]) / 2f, (pts[i * 2 + 1] + pts[j * 2 + 1]) / 2f)
    }
    path.close()
    // Fill only the ring between the cover and the wave (even-odd with the cover's outline), so a
    // neighbour cover sliding in during a swipe never shows a tinted square under it.
    val inner = gap * 0.5f
    path.addRoundRect(
        RoundRect(
            left = ringPx - inner,
            top = ringPx - inner,
            right = ringPx + cache.w + inner,
            bottom = ringPx + cache.h + inner,
            cornerRadius = CornerRadius(corner + inner, corner + inner),
        ),
    )
    path.fillType = PathFillType.EvenOdd
    drawPath(path, brush, alpha = 0.22f)
    drawPath(path, brush, alpha = 0.9f, style = cache.stroke(1.5f * density))
}

/** Perimeter points, normals and folded band positions for one cover size, rebuilt on resize. */
private class RingCache {
    var w = 0f
        private set
    var h = 0f
        private set
    private var r = -1f
    private var spacing = 0f
    var count = 0
        private set

    /** Per tick: x, y, nx, ny, folded position (0..1). */
    var geometry = FloatArray(0)
        private set
    var points = FloatArray(0)
        private set
    val path = Path()
    private var line: Stroke? = null

    fun stroke(width: Float): Stroke = line?.takeIf { it.width == width } ?: Stroke(width).also { line = it }

    fun update(w: Float, h: Float, r: Float, spacing: Float) {
        if (w == this.w && h == this.h && r == this.r && spacing == this.spacing) return
        this.w = w
        this.h = h
        this.r = r
        this.spacing = spacing
        count = VisualizerGeometry.tickCount(VisualizerGeometry.perimeter(w, h, r), spacing)
        geometry = FloatArray(count * 5)
        points = FloatArray(count * 2)
        val out = FloatArray(4)
        for (i in 0 until count) {
            val t = VisualizerGeometry.tickShare(i, count)
            VisualizerGeometry.pointAt(t, w, h, r, out)
            out.copyInto(geometry, i * 5)
            geometry[i * 5 + 4] = VisualizerGeometry.fold(t)
        }
    }
}
