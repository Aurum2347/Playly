package com.playly.player.ui.backdrop

import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure pixel work for soft particles (2.2): instead of blurring the whole layer every frame
 * (RenderEffect needs API 31), each particle is drawn from a small pre-blurred sprite. Pixels
 * are ARGB ints, not premultiplied (what Bitmap.getPixels / createBitmap use).
 */
object ParticleSprites {
    /** Half size of a dot / ring sprite, px. */
    const val HALF = 32

    /** A blurred shape is cut where the blur has faded out: this many sigmas past the edge. */
    const val SPREAD = 2.5f

    /** Box radius whose three passes blur like a gaussian of [sigma] (variance b(b+1)). */
    fun boxRadius(sigma: Float): Int = if (sigma <= 0f) 0 else ((sqrt(1f + 4f * sigma * sigma) - 1f) / 2f).roundToInt()

    /** Half size on screen of a particle of radius [radius] blurred by [sigma] (both px). */
    fun extent(radius: Float, sigma: Float): Float = radius + SPREAD * sigma.coerceAtLeast(0f)

    /** Padding a picture needs so a blur of [sigma] px is not cut at its edge. */
    fun padFor(sigma: Float): Int = ceil(SPREAD * sigma.coerceAtLeast(0f)).toInt()

    /**
     * A white dot (or a ring of [ring] px, when > 0) of [radius] px, blurred by [sigma] px, in a
     * square of 2 * [HALF]: [radius] + SPREAD * [sigma] fills the half size.
     */
    fun soft(radius: Float, sigma: Float, ring: Float = 0f): IntArray {
        val size = 2 * HALF
        val k = HALF / extent(radius + ring / 2f, sigma)
        val r = radius * k
        val inner = if (ring > 0f) r - ring * k / 2f else -1f
        val outer = if (ring > 0f) r + ring * k / 2f else r
        val px = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) {
            val dx = x + 0.5f - HALF
            val dy = y + 0.5f - HALF
            val d = sqrt(dx * dx + dy * dy)
            val a = (outer - d + 0.5f).coerceIn(0f, 1f) * (if (inner < 0f) 1f else (d - inner + 0.5f).coerceIn(0f, 1f))
            px[y * size + x] = ((a * 255f).roundToInt() shl 24) or 0xFFFFFF
        }
        return blur(px, size, size, boxRadius(sigma * k))
    }

    /** [argb] ([w] x [h]) in the middle of a transparent frame of [pad] px on every side. */
    fun pad(argb: IntArray, w: Int, h: Int, pad: Int): IntArray {
        if (pad <= 0) return argb
        val nw = w + 2 * pad
        val out = IntArray(nw * (h + 2 * pad))
        for (y in 0 until h) System.arraycopy(argb, y * w, out, (y + pad) * nw + pad, w)
        return out
    }

    /** Three box passes each way of [radius] px; colours are weighted by alpha, so edges do not darken. */
    fun blur(argb: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius <= 0 || w <= 0 || h <= 0) return argb
        val n = w * h
        val ch = Array(4) { FloatArray(n) }
        for (i in 0 until n) {
            val c = argb[i]
            val a = (c ushr 24) / 255f
            ch[0][i] = a
            ch[1][i] = ((c shr 16) and 0xFF) * a
            ch[2][i] = ((c shr 8) and 0xFF) * a
            ch[3][i] = (c and 0xFF) * a
        }
        val tmp = FloatArray(n)
        for (plane in ch) repeat(3) {
            pass(plane, tmp, w, h, radius, horizontal = true)
            pass(plane, tmp, w, h, radius, horizontal = false)
        }
        return IntArray(n) { i ->
            val a = ch[0][i]
            if (a <= 0.002f) 0 else {
                val alpha = (a * 255f).roundToInt().coerceIn(0, 255)
                fun c(p: Int) = (ch[p][i] / a).roundToInt().coerceIn(0, 255)
                (alpha shl 24) or (c(1) shl 16) or (c(2) shl 8) or c(3)
            }
        }
    }

    /** One running-sum box pass over [data]; outside the picture counts as transparent. */
    private fun pass(data: FloatArray, tmp: FloatArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val norm = 1f / (2 * r + 1)
        for (line in 0 until lines) {
            fun at(j: Int) = if (horizontal) line * w + j else j * w + line
            var sum = 0f
            for (j in 0..minOf(r, len - 1)) sum += data[at(j)]
            for (j in 0 until len) {
                tmp[at(j)] = sum * norm
                val add = j + r + 1
                val drop = j - r
                if (add < len) sum += data[at(add)]
                if (drop >= 0) sum -= data[at(drop)]
            }
        }
        System.arraycopy(tmp, 0, data, 0, data.size)
    }
}
