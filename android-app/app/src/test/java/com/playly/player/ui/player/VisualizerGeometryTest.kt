package com.playly.player.ui.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/** 2.1 fix stage 7: the spectrum around the cover. */
class VisualizerGeometryTest {
    private val out = FloatArray(4)
    private val eps = 1e-3f

    private fun at(t: Float, w: Float = 200f, h: Float = 200f, r: Float = 20f): FloatArray {
        VisualizerGeometry.pointAt(t, w, h, r, out)
        return out.copyOf()
    }

    @Test
    fun perimeterOfRoundedRect() {
        assertEquals(800f, VisualizerGeometry.perimeter(200f, 200f, 0f), eps)
        assertEquals(2f * 160f * 2f + 2f * PI.toFloat() * 20f, VisualizerGeometry.perimeter(200f, 200f, 20f), eps)
        // A radius larger than half the side is clamped: a circle.
        assertEquals(PI.toFloat() * 100f, VisualizerGeometry.perimeter(100f, 100f, 80f), eps)
    }

    @Test
    fun pointsAndNormalsAtTheSideMiddles() {
        val top = at(0f)
        assertEquals(100f, top[0], eps); assertEquals(0f, top[1], eps); assertEquals(-1f, top[3], eps)
        val right = at(0.25f)
        assertEquals(200f, right[0], eps); assertEquals(100f, right[1], eps); assertEquals(1f, right[2], eps)
        val bottom = at(0.5f)
        assertEquals(100f, bottom[0], eps); assertEquals(200f, bottom[1], eps); assertEquals(1f, bottom[3], eps)
        val left = at(0.75f)
        assertEquals(0f, left[0], eps); assertEquals(100f, left[1], eps); assertEquals(-1f, left[2], eps)
        val wrap = at(1f)
        assertEquals(100f, wrap[0], eps); assertEquals(0f, wrap[1], eps)
    }

    @Test
    fun cornerNormalPointsOutwardDiagonally() {
        val p = VisualizerGeometry.perimeter(200f, 200f, 20f)
        // Half way round the top-right arc: 80 px of edge then half of the 90 degree arc.
        val c = at((80f + PI.toFloat() * 20f / 4f) / p)
        val d = (kotlin.math.sqrt(2.0) / 2).toFloat()
        assertEquals(d, c[2], eps); assertEquals(-d, c[3], eps)
        assertEquals(180f + 20f * d, c[0], eps); assertEquals(20f - 20f * d, c[1], eps)
    }

    @Test
    fun everyPointIsOnTheOutlineWithAUnitNormal() {
        for (i in 0 until 400) {
            val q = at(i / 400f, w = 240f, h = 160f, r = 30f)
            assertEquals(1f, hypot(q[2], q[3]), eps)
            assertTrue(q[0] in -eps..240f + eps && q[1] in -eps..160f + eps)
        }
    }

    @Test
    fun foldIsMirroredLeftRightAndTopBottom() {
        assertEquals(0f, VisualizerGeometry.fold(0f), eps)
        assertEquals(1f, VisualizerGeometry.fold(0.25f), eps)
        assertEquals(0f, VisualizerGeometry.fold(0.5f), eps)
        assertEquals(1f, VisualizerGeometry.fold(0.75f), eps)
        for (i in 0 until 100) {
            val t = i / 100f
            val f = VisualizerGeometry.fold(t)
            assertEquals(f, VisualizerGeometry.fold(1f - t), eps) // left / right
            assertEquals(f, VisualizerGeometry.fold(0.5f - t), eps) // top / bottom
        }
    }

    @Test
    fun ticksComeInMirroredFours() {
        val n = VisualizerGeometry.tickCount(VisualizerGeometry.perimeter(300f, 300f, 40f), 18f)
        assertEquals(0, n % 4)
        assertTrue(n >= 8)
        assertEquals(8, VisualizerGeometry.tickCount(10f, 18f))
        for (i in 0 until n) {
            val mirror = VisualizerGeometry.tickShare(n - 1 - i, n)
            assertEquals(1f - VisualizerGeometry.tickShare(i, n), mirror, eps)
            val a = at(VisualizerGeometry.tickShare(i, n), 300f, 300f, 40f)
            val b = at(mirror, 300f, 300f, 40f)
            assertEquals(300f - a[0], b[0], 0.01f); assertEquals(a[1], b[1], 0.01f)
        }
    }

    @Test
    fun levelInterpolatesBetweenBands() {
        val levels = floatArrayOf(0f, 1f, 0.5f)
        assertEquals(0f, VisualizerGeometry.levelAt(levels, 0f), eps)
        assertEquals(0.5f, VisualizerGeometry.levelAt(levels, 0.25f), eps)
        assertEquals(1f, VisualizerGeometry.levelAt(levels, 0.5f), eps)
        assertEquals(0.5f, VisualizerGeometry.levelAt(levels, 1f), eps)
        assertEquals(0f, VisualizerGeometry.levelAt(FloatArray(0), 0.3f), eps)
        assertTrue(abs(VisualizerGeometry.levelAt(floatArrayOf(3f), 0f) - 1f) < eps)
    }

    @Test
    fun ringIsCappedForSmallCovers() {
        assertEquals(20f, VisualizerRules.ring(360.dp).value, eps)
        assertEquals(12f, VisualizerRules.ring(150.dp).value, eps)
    }
}
