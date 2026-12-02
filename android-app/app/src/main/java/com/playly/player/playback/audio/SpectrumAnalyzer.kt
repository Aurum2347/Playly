package com.playly.player.playback.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns a block of mono samples into [bars] levels 0..1 on a logarithmic frequency axis
 * ([MIN_HZ]..[MAX_HZ]), with a fast rise and a slow fall like a hardware analyser. Pure Kotlin
 * for JVM tests; not thread-safe, one instance per screen.
 */
class SpectrumAnalyzer(val bars: Int = 48, val size: Int = 2048) {
    init {
        require(size >= 64 && size and (size - 1) == 0) { "size must be a power of two" }
    }

    private val re = FloatArray(size)
    private val im = FloatArray(size)
    private val window = FloatArray(size) { i -> (0.5 - 0.5 * cos(2 * PI * i / (size - 1))).toFloat() }
    private val cosTable = FloatArray(size / 2) { i -> cos(-2 * PI * i / size).toFloat() }
    private val sinTable = FloatArray(size / 2) { i -> sin(-2 * PI * i / size).toFloat() }
    private val levels = FloatArray(bars)
    private var edgesFor = -1
    private var edges = IntArray(bars + 1)

    /** Current levels; the same array every call. */
    val output: FloatArray get() = levels

    /** Analyses [samples] (exactly [size] of them) at [sampleRate]; [dtSec] is the time since the last call. */
    fun update(samples: FloatArray, sampleRate: Int, dtSec: Float) {
        for (i in 0 until size) {
            re[i] = samples[i] * window[i]
            im[i] = 0f
        }
        fft()
        if (edgesFor != sampleRate) computeEdges(sampleRate)
        val fall = FALL_PER_SEC * dtSec
        for (b in 0 until bars) {
            var peak = 0f
            for (k in edges[b] until max(edges[b + 1], edges[b] + 1)) {
                val m = re[k] * re[k] + im[k] * im[k]
                if (m > peak) peak = m
            }
            // Hann window halves the amplitude; 2/size scales a full-scale sine to 1.
            val amp = sqrt(peak) * 4f / size
            val db = 20f * log10(max(amp, 1e-7f))
            val target = ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)
            levels[b] = if (target > levels[b]) levels[b] + (target - levels[b]) * RISE else max(target, levels[b] - fall)
        }
    }

    /** Nothing playing: lets the bars sink back to zero. */
    fun decay(dtSec: Float) {
        val fall = FALL_PER_SEC * dtSec
        for (b in 0 until bars) levels[b] = max(0f, levels[b] - fall)
    }

    val isSilent: Boolean get() = levels.all { it <= 0f }

    private fun computeEdges(sampleRate: Int) {
        edgesFor = sampleRate
        val binHz = sampleRate.toDouble() / size
        val top = min(MAX_HZ, sampleRate / 2.0)
        edges = IntArray(bars + 1) { b ->
            val hz = MIN_HZ * (top / MIN_HZ).pow(b.toDouble() / bars)
            (hz / binHz).toInt().coerceIn(1, size / 2 - 1)
        }
    }

    /** In-place iterative radix-2 FFT of [re]/[im]. */
    private fun fft() {
        val n = size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val step = n / len
            var i = 0
            while (i < n) {
                for (k in 0 until half) {
                    val wr = cosTable[k * step]
                    val wi = sinTable[k * step]
                    val a = i + k
                    val b = a + half
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                }
                i += len
            }
            len = len shl 1
        }
    }

    companion object {
        const val MIN_HZ = 20.0
        const val MAX_HZ = 20_000.0
        private const val FLOOR_DB = -72f
        private const val RISE = 0.6f
        private const val FALL_PER_SEC = 1.4f
    }
}
