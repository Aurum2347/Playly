package com.playly.player.data.settings

import kotlinx.serialization.Serializable

/** Particles over the background (2.1, stage 8). */
@Serializable
enum class ParticleKind {
    None,
    /** Soft accent dots that wander slowly. */
    Dots,
    /** Rings that rise. */
    Bubbles,
    /** Flakes that fall and sway. */
    Snow,
    /** Small points that twinkle in place. */
    Stars,
    /** The user's own pictures ([BackdropStyle.particleImages]) drifting and turning slowly (2.2). */
    Custom,
}

object ParticleRules {
    const val DEFAULT_AMOUNT = 0.5f
    const val CAPACITY = 140
    const val MIN_COUNT = 12

    /** Pictures cost more to draw than dots: fewer of them at full density. */
    const val CUSTOM_CAPACITY = 48

    /** Most own pictures kept at once. */
    const val MAX_IMAGES = 8

    /** Long edge of a stored own picture, px. */
    const val IMAGE_EDGE = 128

    /** Blur 1 in dp (the blur slider is 0..1). */
    const val MAX_BLUR_DP = 16f

    /** Dim 1 keeps this share of the brightness. */
    const val MIN_BRIGHTNESS = 0.15f

    /** How far past an edge a particle may go before it comes back on the other side (share of the screen). */
    const val MARGIN = 0.05f

    /** Number of particles for a density 0..1. */
    fun count(density: Float): Int = (MIN_COUNT + density.coerceIn(0f, 1f) * (CAPACITY - MIN_COUNT)).toInt()

    /** Number of particles of [kind] for a density 0..1; own pictures are capped at [CUSTOM_CAPACITY]. */
    fun count(density: Float, kind: ParticleKind): Int =
        if (kind == ParticleKind.Custom) (4 + density.coerceIn(0f, 1f) * (CUSTOM_CAPACITY - 4)).toInt() else count(density)

    /** Speed multiplier for a speed 0..1: a quarter to twice the base speed. */
    fun speedFactor(speed: Float): Float = 0.25f + speed.coerceIn(0f, 1f) * 1.75f

    /** Size multiplier for a size 0..1: half to twice the base size. */
    fun sizeFactor(size: Float): Float = 0.5f + size.coerceIn(0f, 1f) * 1.5f

    /** Blur radius in dp for a blur 0..1. */
    fun blurDp(blur: Float): Float = if (blur.isNaN()) 0f else blur.coerceIn(0f, 1f) * MAX_BLUR_DP

    /** Brightness multiplier for a dim 0..1: 1 (as is) down to [MIN_BRIGHTNESS]. */
    fun brightness(dim: Float): Float = 1f - (if (dim.isNaN()) 0f else dim.coerceIn(0f, 1f)) * (1f - MIN_BRIGHTNESS)

    /** Base radius in dp per kind. */
    fun baseRadiusDp(kind: ParticleKind): Float = when (kind) {
        ParticleKind.Dots -> 2.5f
        ParticleKind.Bubbles -> 6f
        ParticleKind.Snow -> 2.5f
        ParticleKind.Stars -> 1.5f
        ParticleKind.Custom -> 9f
        ParticleKind.None -> 0f
    }

    /** Keeps [v] in -MARGIN..1+MARGIN by moving it to the other side. */
    fun wrap(v: Float): Float {
        val span = 1f + 2f * MARGIN
        var r = v
        while (r < -MARGIN) r += span
        while (r > 1f + MARGIN) r -= span
        return r
    }

    private val IMAGE_NAME = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.png")

    /** Whether [name] is a file name the app gave an own picture (no paths, so a restored backup cannot point elsewhere). */
    fun isImageName(name: String): Boolean = IMAGE_NAME.matches(name)

    /** [names] with only valid, distinct names, at most [MAX_IMAGES]. */
    fun cleanImages(names: List<String>): List<String> = names.filter(::isImageName).distinct().take(MAX_IMAGES)

    /** How many more pictures fit next to [names]. */
    fun roomFor(names: List<String>): Int = (MAX_IMAGES - cleanImages(names).size).coerceAtLeast(0)

    /** [names] with [added] at the end; what does not fit is dropped. */
    fun addImages(names: List<String>, added: List<String>): List<String> = cleanImages(names + added)

    fun removeImage(names: List<String>, name: String): List<String> = names.filter { it != name }

    /** The picture particle [i] shows out of [n]; spread so neighbours differ. */
    fun imageIndex(i: Int, n: Int): Int = if (n <= 0) -1 else (i * 7 + i / n) % n
}

/** [this] with the particles of [other] (kind, amounts, blur, dim and own pictures). */
fun BackdropStyle.withParticlesOf(other: BackdropStyle): BackdropStyle = copy(
    particles = other.particles,
    particleDensity = other.particleDensity,
    particleSpeed = other.particleSpeed,
    particleSize = other.particleSize,
    particleBlur = other.particleBlur,
    particleDim = other.particleDim,
    particleImages = other.particleImages,
    particleTint = other.particleTint,
)
