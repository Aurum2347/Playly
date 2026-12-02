package com.playly.player.playback.audio

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan

/**
 * Volume levelling between tracks (2.1 stage 8): pure rules, unit-tested on the JVM.
 *
 * Every track is brought towards [TARGET_LUFS] by turning the player's volume down. Only down:
 * the player volume cannot go above 1, and never boosting means levelling can never clip. A
 * track quieter than the target therefore plays as it is.
 */
object LoudnessRules {
    /** Where tracks are levelled to; a little under the streaming services' -14 so more tracks fit. */
    const val TARGET_LUFS = -16.0

    /** ReplayGain 2 gains are relative to -18 LUFS. */
    const val REPLAYGAIN_REFERENCE_LUFS = -18.0

    /** R128_TRACK_GAIN (Opus) is relative to -23 LUFS, in 1/256 dB. */
    const val R128_REFERENCE_LUFS = -23.0

    /** Deepest cut: a broken tag or a test tone never silences a track. */
    const val MAX_CUT_DB = -15.0

    /** "-6.54 dB", "+2.1dB", "-6,54", " -3 ": the dB number of a ReplayGain tag, null if none. */
    fun parseReplayGain(text: String?): Double? {
        val match = NUMBER.find(text ?: return null) ?: return null
        return match.value.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in -60.0..60.0 }
    }

    /** R128_TRACK_GAIN: an integer in 1/256 dB, e.g. "-1536" = -6 dB. */
    fun parseR128(text: String?): Double? =
        text?.trim()?.toIntOrNull()?.let { it / 256.0 }?.takeIf { it in -60.0..60.0 }

    /** Track loudness implied by a ReplayGain track gain. */
    fun loudnessFromReplayGain(gainDb: Double): Double = REPLAYGAIN_REFERENCE_LUFS - gainDb

    /** Track loudness implied by an R128 track gain. */
    fun loudnessFromR128(gainDb: Double): Double = R128_REFERENCE_LUFS - gainDb

    /** The cut for a track of [loudnessLufs]: 0 for quiet tracks, at most [MAX_CUT_DB]. */
    fun gainDb(loudnessLufs: Double?): Double {
        if (loudnessLufs == null || !loudnessLufs.isFinite()) return 0.0
        return (TARGET_LUFS - loudnessLufs).coerceIn(MAX_CUT_DB, 0.0)
    }

    /** dB to the player's linear volume (0..1 for cuts). */
    fun linear(gainDb: Double): Float = 10.0.pow(gainDb / 20).toFloat().coerceIn(0f, 1f)

    /** Volume for a track of [loudnessLufs], ready for Player.volume. */
    fun volumeFor(loudnessLufs: Double?): Float = linear(gainDb(loudnessLufs))

    /**
     * Integrated loudness after BS.1770 gating from the mean squares of 400 ms blocks (K-weighted,
     * summed over channels): blocks under -70 LUFS are dropped, then those 10 LU under the mean of
     * the rest. Null when nothing is left (silence).
     */
    fun gatedLoudness(blockPowers: List<Double>): Double? {
        val absolute = blockPowers.filter { it > 0 && lufs(it) > ABSOLUTE_GATE }
        if (absolute.isEmpty()) return null
        val relativeGate = lufs(absolute.average()) - RELATIVE_GATE_LU
        val kept = absolute.filter { lufs(it) > relativeGate }
        if (kept.isEmpty()) return null
        return lufs(kept.average())
    }

    fun lufs(meanSquare: Double): Double = -0.691 + 10 * log10(meanSquare)

    const val ABSOLUTE_GATE = -70.0
    const val RELATIVE_GATE_LU = 10.0

    private val NUMBER = Regex("[-+]?\\d+(?:[.,]\\d+)?")
}

/**
 * BS.1770 loudness of interleaved float samples: K-weighting (shelf + high-pass) per channel,
 * 400 ms blocks with 75 % overlap, then [LoudnessRules.gatedLoudness]. Feed it, then [result].
 * Pure Kotlin; surround channels count like front ones (close enough for levelling music).
 */
class LoudnessMeter(sampleRate: Int, private val channels: Int) {
    private val shelf = KStage.shelf(sampleRate.toDouble())
    private val highPass = KStage.highPass(sampleRate.toDouble())
    private val state = Array(channels) { DoubleArray(8) }
    private val stepFrames = (sampleRate / 10).coerceAtLeast(1)
    private var stepSum = 0.0
    private var stepCount = 0
    private val steps = ArrayList<Double>()
    private val blocks = ArrayList<Double>()

    /** Adds [frames] frames of [buf] (interleaved, -1..1). */
    fun feed(buf: FloatArray, frames: Int) {
        for (f in 0 until frames) {
            var sum = 0.0
            for (c in 0 until channels) {
                val x = buf[f * channels + c].toDouble()
                val y = highPass.run(shelf.run(x, state[c], 0), state[c], 4)
                sum += y * y
            }
            stepSum += sum
            if (++stepCount == stepFrames) {
                steps += stepSum / stepFrames
                stepSum = 0.0
                stepCount = 0
                if (steps.size >= 4) blocks += (steps[steps.size - 1] + steps[steps.size - 2] + steps[steps.size - 3] + steps[steps.size - 4]) / 4
            }
        }
    }

    /** A gap in the audio (the next window of a sampled scan): the filters and blocks start over. */
    fun gap() {
        state.forEach { it.fill(0.0) }
        steps.clear()
        stepSum = 0.0
        stepCount = 0
    }

    val blockCount: Int get() = blocks.size

    fun result(): Double? = LoudnessRules.gatedLoudness(blocks)

    /** One biquad in direct form I; its 4 state values live at [at] in the caller's array. */
    internal class KStage(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
        fun run(x: Double, s: DoubleArray, at: Int): Double {
            val y = b0 * x + b1 * s[at] + b2 * s[at + 1] - a1 * s[at + 2] - a2 * s[at + 3]
            s[at + 1] = s[at]
            s[at] = x
            s[at + 3] = s[at + 2]
            s[at + 2] = y
            return y
        }

        companion object {
            /** The BS.1770 pre-filter (+4 dB above ~1.7 kHz), designed for any sample rate. */
            fun shelf(rate: Double): KStage {
                val f0 = 1681.974450955533
                val g = 3.999843853973347
                val q = 0.7071752369554196
                val k = tan(PI * f0 / rate)
                val vh = 10.0.pow(g / 20)
                val vb = vh.pow(0.4996667741545416)
                val a0 = 1 + k / q + k * k
                return KStage((vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
            }

            /** The BS.1770 RLB high-pass (~38 Hz). */
            fun highPass(rate: Double): KStage {
                val f0 = 38.13547087602444
                val q = 0.5003270373238773
                val k = tan(PI * f0 / rate)
                val a0 = 1 + k / q + k * k
                return KStage(1.0, -2.0, 1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
            }
        }
    }
}
