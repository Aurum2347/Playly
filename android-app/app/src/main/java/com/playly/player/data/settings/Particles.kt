package com.playly.player.data.settings

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * A fixed set of particles in screen shares (0..1 both ways), so a resize or rotation needs no
 * reset. [step] moves them and never allocates; the drawing reads [drawX], [y], [radius], [alpha],
 * [angle] (own pictures turn slowly).
 */
class ParticleField(val capacity: Int = ParticleRules.CAPACITY) {
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    private val vx = FloatArray(capacity)
    private val vy = FloatArray(capacity)
    val radius = FloatArray(capacity)
    private val phase = FloatArray(capacity)
    private val rate = FloatArray(capacity)
    private val spin = FloatArray(capacity)
    private val turn = FloatArray(capacity)

    var count: Int = 0
        private set
    var kind: ParticleKind = ParticleKind.None
        private set

    fun reset(kind: ParticleKind, count: Int, seed: Int = 7) {
        this.kind = kind
        this.count = if (kind == ParticleKind.None) 0 else count.coerceIn(0, capacity)
        val rnd = Random(seed)
        for (i in 0 until capacity) {
            x[i] = rnd.nextFloat()
            y[i] = rnd.nextFloat()
            radius[i] = 0.5f + rnd.nextFloat()
            phase[i] = rnd.nextFloat() * TWO_PI
            rate[i] = 0.6f + rnd.nextFloat() * 1.4f
            turn[i] = rnd.nextFloat() * 360f
            spin[i] = (rnd.nextFloat() - 0.5f) * 40f
            val a = rnd.nextFloat()
            val b = rnd.nextFloat()
            when (kind) {
                ParticleKind.Dots -> {
                    val angle = a * TWO_PI
                    val v = 0.008f + b * 0.02f
                    vx[i] = kotlin.math.cos(angle) * v
                    vy[i] = sin(angle) * v
                }
                ParticleKind.Bubbles -> { vx[i] = (a - 0.5f) * 0.01f; vy[i] = -(0.03f + b * 0.05f) }
                ParticleKind.Snow -> { vx[i] = (a - 0.5f) * 0.01f; vy[i] = 0.035f + b * 0.06f * radius[i] }
                ParticleKind.Stars -> { vx[i] = 0f; vy[i] = -(0.002f + b * 0.004f) }
                ParticleKind.Custom -> { vx[i] = (a - 0.5f) * 0.012f; vy[i] = 0.012f + b * 0.025f }
                ParticleKind.None -> { vx[i] = 0f; vy[i] = 0f }
            }
        }
    }

    /** Moves every particle by [dtSec] at [speed] (a [ParticleRules.speedFactor]). */
    fun step(dtSec: Float, speed: Float) {
        if (dtSec <= 0f) return
        val d = dtSec * speed
        for (i in 0 until count) {
            x[i] = ParticleRules.wrap(x[i] + vx[i] * d)
            y[i] = ParticleRules.wrap(y[i] + vy[i] * d)
            var p = phase[i] + rate[i] * d
            if (p > TWO_PI) p -= TWO_PI
            phase[i] = p
            var t = turn[i] + spin[i] * d
            if (t > 360f) t -= 360f else if (t < 0f) t += 360f
            turn[i] = t
        }
    }

    /** Horizontal position with the sway of snow and bubbles. */
    fun drawX(i: Int): Float = when (kind) {
        ParticleKind.Snow -> x[i] + sin(phase[i]) * 0.012f
        ParticleKind.Bubbles -> x[i] + sin(phase[i]) * 0.006f
        ParticleKind.Custom -> x[i] + sin(phase[i]) * 0.01f
        else -> x[i]
    }

    /** Opacity 0..1; stars twinkle. */
    fun alpha(i: Int): Float = when (kind) {
        ParticleKind.Stars -> 0.2f + 0.8f * (0.5f + 0.5f * sin(phase[i] * 2f))
        ParticleKind.Dots -> 0.35f + 0.25f * radius[i] / 1.5f
        ParticleKind.Bubbles -> 0.45f
        ParticleKind.Snow -> 0.55f + 0.3f * (radius[i] - 0.5f)
        ParticleKind.Custom -> 0.85f
        ParticleKind.None -> 0f
    }

    /** Rotation in degrees (used by own pictures). */
    fun angle(i: Int): Float = turn[i]

    private companion object {
        const val TWO_PI = (2 * PI).toFloat()
    }
}
