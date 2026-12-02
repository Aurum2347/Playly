package com.playly.player.ui.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure geometry of the spectrum around the cover: points and outward normals along the
 * perimeter of a rounded rectangle, and a mirrored band mapping so left/right and top/bottom
 * look the same. Positions run clockwise from the middle of the top edge, as a share
 * 0..1 of the perimeter. Coordinates are relative to the rectangle's top-left corner.
 */
internal object VisualizerGeometry {

    fun perimeter(w: Float, h: Float, r: Float): Float {
        val rr = clampRadius(w, h, r)
        return 2f * (w - 2f * rr) + 2f * (h - 2f * rr) + 2f * PI.toFloat() * rr
    }

    /**
     * Writes x, y, nx, ny of the point at share [t] (0..1, clockwise from the top middle) of the
     * perimeter of a [w] x [h] rectangle with corner radius [r] into [out] (size >= 4).
     */
    fun pointAt(t: Float, w: Float, h: Float, r: Float, out: FloatArray) {
        val rr = clampRadius(w, h, r)
        val total = perimeter(w, h, rr)
        var a = (((t % 1f) + 1f) % 1f) * total
        val arc = PI.toFloat() / 2f * rr
        val halfTop = w / 2f - rr
        val side = h - 2f * rr
        val bottom = w - 2f * rr
        // 1. top edge, right half
        if (a <= halfTop) return put(out, w / 2f + a, 0f, 0f, -1f)
        a -= halfTop
        // 2. top-right corner
        if (a <= arc) return corner(out, w - rr, rr, rr, -PI.toFloat() / 2f, a)
        a -= arc
        // 3. right edge
        if (a <= side) return put(out, w, rr + a, 1f, 0f)
        a -= side
        // 4. bottom-right corner
        if (a <= arc) return corner(out, w - rr, h - rr, rr, 0f, a)
        a -= arc
        // 5. bottom edge
        if (a <= bottom) return put(out, w - rr - a, h, 0f, 1f)
        a -= bottom
        // 6. bottom-left corner
        if (a <= arc) return corner(out, rr, h - rr, rr, PI.toFloat() / 2f, a)
        a -= arc
        // 7. left edge
        if (a <= side) return put(out, 0f, h - rr - a, -1f, 0f)
        a -= side
        // 8. top-left corner
        if (a <= arc) return corner(out, rr, rr, rr, PI.toFloat(), a)
        a -= arc
        // 9. top edge, left half
        put(out, rr + a.coerceAtMost(halfTop), 0f, 0f, -1f)
    }

    /**
     * Folds share [t] onto a quarter of the perimeter: 0 at the middle of the top and bottom
     * edges, 1 at the middle of the left and right edges. The mirror images of a point (left and
     * right, top and bottom) get the same value, so the spectrum is symmetric.
     */
    fun fold(t: Float): Float {
        val u = ((t % 1f) + 1f) % 1f
        val half = if (u > 0.5f) 1f - u else u
        val quarter = if (half > 0.25f) 0.5f - half else half
        return (quarter / 0.25f).coerceIn(0f, 1f)
    }

    /** Level at folded position [f] (0..1) across [levels], linearly between bands; bass at 0. */
    fun levelAt(levels: FloatArray, f: Float): Float {
        if (levels.isEmpty()) return 0f
        if (levels.size == 1) return levels[0].coerceIn(0f, 1f)
        val x = f.coerceIn(0f, 1f) * (levels.size - 1)
        val i = x.toInt().coerceAtMost(levels.size - 2)
        val frac = x - i
        return (levels[i] * (1f - frac) + levels[i + 1] * frac).coerceIn(0f, 1f)
    }

    /**
     * How many ticks fit around [perimeter] px at about [spacing] px apart: a multiple of 4 (at
     * least 8), so with ticks at (i + 0.5) / n every tick has its mirror images.
     */
    fun tickCount(perimeter: Float, spacing: Float): Int {
        if (perimeter <= 0f || spacing <= 0f) return 8
        return ((perimeter / spacing / 4f).roundToInt() * 4).coerceAtLeast(8)
    }

    /** Share of the perimeter where tick [i] of [n] sits. */
    fun tickShare(i: Int, n: Int): Float = (i + 0.5f) / n

    private fun clampRadius(w: Float, h: Float, r: Float): Float = r.coerceIn(0f, minOf(w, h) / 2f)

    private fun corner(out: FloatArray, cx: Float, cy: Float, r: Float, start: Float, a: Float) {
        val angle = if (r > 0f) start + a / r else start
        val nx = cos(angle)
        val ny = sin(angle)
        put(out, cx + r * nx, cy + r * ny, nx, ny)
    }

    private fun put(out: FloatArray, x: Float, y: Float, nx: Float, ny: Float) {
        out[0] = x
        out[1] = y
        out[2] = nx
        out[3] = ny
    }
}
