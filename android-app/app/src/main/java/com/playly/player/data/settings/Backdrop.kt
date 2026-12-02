package com.playly.player.data.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.math.min

/** What fills the app background (2.1, stage 7). */
@Serializable
enum class BackdropKind {
    /** The plain theme background. */
    None,
    /** The user's picture (WallpaperStore), placed with [BackdropStyle.offsetX]/[BackdropStyle.offsetY]/[BackdropStyle.scale]. */
    Image,
    /** The cover of the track that plays now, like the desktop "cover" mode. */
    Cover,
    /** A 2–3 colour gradient ([BackdropStyle.gradient]). */
    Gradient,
    /** One colour ([BackdropStyle.solidColor]). */
    Solid,
}

/**
 * The background and its effects. Stored as one JSON string, so a new field never needs a new
 * key; every value is clamped on read ([normalized]), a broken value falls back to its default.
 *
 * Ranges: offsets -1..1 (share of the picture that overflows the screen, 0 = centred), scale
 * 1..4 over "fill the screen", dim 0..0.95, blur 0..1 (of [BackdropRules.MAX_BLUR_DP]),
 * brightness 0.3..1.7 and saturation 0..2 (1 = unchanged), uiOpacity 0.2..1 (panels over the
 * background), vignette strength/size/softness 0..1.
 */
@Serializable
data class BackdropStyle(
    val kind: BackdropKind = BackdropKind.None,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val dim: Float = BackdropRules.DEFAULT_DIM,
    val blur: Float = 0f,
    val brightness: Float = 1f,
    val saturation: Float = 1f,
    val uiOpacity: Float = BackdropRules.DEFAULT_UI_OPACITY,
    val vignette: Float = 0f,
    val vignetteSize: Float = BackdropRules.DEFAULT_VIGNETTE_SIZE,
    val vignetteSoftness: Float = BackdropRules.DEFAULT_VIGNETTE_SOFTNESS,
    /** [AccentGradient.encode]; null = [BackdropRules.DEFAULT_GRADIENT]. */
    val gradient: String? = null,
    val solidColor: Int = BackdropRules.DEFAULT_SOLID,
    /** Particles drawn over the background (2.1, stage 8); amounts 0..1, see [ParticleRules]. */
    val particles: ParticleKind = ParticleKind.None,
    val particleDensity: Float = ParticleRules.DEFAULT_AMOUNT,
    val particleSpeed: Float = ParticleRules.DEFAULT_AMOUNT,
    val particleSize: Float = ParticleRules.DEFAULT_AMOUNT,
    /** 2.2: particle blur 0..1 ([ParticleRules.blurDp]) and darkening 0..1 ([ParticleRules.brightness]). */
    val particleBlur: Float = 0f,
    val particleDim: Float = 0f,
    /** 2.2: own particle pictures, file names in filesDir/particles (device only, like the wallpaper). */
    val particleImages: List<String> = emptyList(),
    /** 2.2: colour own pictures with the particle colour. */
    val particleTint: Boolean = false,
) {
    val gradientValue: AccentGradient get() = AccentGradient.decode(gradient) ?: BackdropRules.DEFAULT_GRADIENT

    fun normalized(): BackdropStyle = copy(
        offsetX = offsetX.clampOr(-1f, 1f, 0f),
        offsetY = offsetY.clampOr(-1f, 1f, 0f),
        scale = scale.clampOr(1f, BackdropRules.MAX_SCALE, 1f),
        dim = dim.clampOr(0f, BackdropRules.MAX_DIM, BackdropRules.DEFAULT_DIM),
        blur = blur.clampOr(0f, 1f, 0f),
        brightness = brightness.clampOr(BackdropRules.MIN_BRIGHTNESS, BackdropRules.MAX_BRIGHTNESS, 1f),
        saturation = saturation.clampOr(0f, BackdropRules.MAX_SATURATION, 1f),
        uiOpacity = uiOpacity.clampOr(BackdropRules.MIN_UI_OPACITY, 1f, BackdropRules.DEFAULT_UI_OPACITY),
        vignette = vignette.clampOr(0f, 1f, 0f),
        vignetteSize = vignetteSize.clampOr(0f, 1f, BackdropRules.DEFAULT_VIGNETTE_SIZE),
        vignetteSoftness = vignetteSoftness.clampOr(0f, 1f, BackdropRules.DEFAULT_VIGNETTE_SOFTNESS),
        gradient = AccentGradient.decode(gradient)?.encode(),
        solidColor = solidColor or OPAQUE,
        particleDensity = particleDensity.clampOr(0f, 1f, ParticleRules.DEFAULT_AMOUNT),
        particleSpeed = particleSpeed.clampOr(0f, 1f, ParticleRules.DEFAULT_AMOUNT),
        particleSize = particleSize.clampOr(0f, 1f, ParticleRules.DEFAULT_AMOUNT),
        particleBlur = particleBlur.clampOr(0f, 1f, 0f),
        particleDim = particleDim.clampOr(0f, 1f, 0f),
        particleImages = ParticleRules.cleanImages(particleImages),
    )

    /** The same background with the effects of a fresh one of this kind (position and colours stay). */
    fun withDefaultEffects(): BackdropStyle {
        val d = BackdropRules.defaultsFor(kind)
        return copy(
            dim = d.dim, blur = d.blur, brightness = d.brightness, saturation = d.saturation, uiOpacity = d.uiOpacity,
            vignette = d.vignette, vignetteSize = d.vignetteSize, vignetteSoftness = d.vignetteSoftness,
        )
    }

    fun encode(): String = BackdropRules.json.encodeToString(serializer(), this)

    companion object {
        private const val OPAQUE = 0xFF shl 24
    }
}

private fun Float.clampOr(lo: Float, hi: Float, fallback: Float): Float = if (isNaN()) fallback else coerceIn(lo, hi)

/** Where the picture lands on the screen: left/top may be negative (the part that overflows). */
data class BackdropPlacement(val left: Float, val top: Float, val width: Float, val height: Float)

/** Where the vignette starts (clear inside) and where it is fully dark, as shares of the half-diagonal. */
data class VignetteParams(val start: Float, val end: Float, val alpha: Float)

/** Plain maths of the background, so unit tests can run it. */
object BackdropRules {
    const val MAX_SCALE = 4f
    const val MAX_DIM = 0.95f
    const val MIN_BRIGHTNESS = 0.3f
    const val MAX_BRIGHTNESS = 1.7f
    const val MAX_SATURATION = 2f
    const val MIN_UI_OPACITY = 0.2f
    const val MAX_BLUR_DP = 48f
    const val DEFAULT_DIM = 0.55f
    const val DEFAULT_UI_OPACITY = 0.8f
    const val DEFAULT_VIGNETTE_SIZE = 0.5f
    const val DEFAULT_VIGNETTE_SOFTNESS = 0.6f
    const val DEFAULT_SOLID = 0xFF1B2A41.toInt()
    val DEFAULT_GRADIENT = AccentGradient(listOf(0xFF2B1B4D.toInt(), 0xFF0F3B4F.toInt()), 45f)

    /** Zoom and pan steps of the buttons / TalkBack actions. */
    const val SCALE_STEP = 0.25f
    const val OFFSET_STEP = 0.2f

    internal val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = false }

    /** Fresh effects per kind; the cover one follows the desktop (blurred, richer colour). */
    fun defaultsFor(kind: BackdropKind): BackdropStyle = when (kind) {
        BackdropKind.Cover -> BackdropStyle(
            kind = kind, dim = 0.5f, blur = 0.6f, brightness = 0.95f, saturation = 1.4f, uiOpacity = 0.7f, vignette = 0.5f,
        )
        BackdropKind.Image -> BackdropStyle(kind = kind, dim = 0.45f, vignette = 0.45f)
        BackdropKind.Gradient, BackdropKind.Solid -> BackdropStyle(kind = kind, dim = 0f)
        BackdropKind.None -> BackdropStyle()
    }

    fun decode(text: String?): BackdropStyle? {
        if (text.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(BackdropStyle.serializer(), text) }.getOrNull()?.normalized()
    }

    /**
     * The saved background: the new "backdrop" value, or (before 2.1) the old wallpaper file with
     * its three-step dim. Old wallpapers keep their look: opaque panels, no vignette.
     */
    fun migrate(saved: String?, oldFile: String?, oldDim: String?): BackdropStyle {
        decode(saved)?.let { return it }
        if (oldFile.isNullOrBlank()) return BackdropStyle()
        return BackdropStyle(kind = BackdropKind.Image, dim = WallpaperDim.fromName(oldDim).alpha, uiOpacity = 1f)
    }

    /**
     * The picture fills [boxW]×[boxH] (like "crop"), is zoomed by [scale] and moved by the offsets:
     * -1 shows its left (top) edge, 1 its right (bottom) edge. The screen never shows past it.
     */
    fun place(imgW: Float, imgH: Float, boxW: Float, boxH: Float, scale: Float, offsetX: Float, offsetY: Float): BackdropPlacement {
        if (imgW <= 0f || imgH <= 0f || boxW <= 0f || boxH <= 0f) return BackdropPlacement(0f, 0f, boxW, boxH)
        val fill = max(boxW / imgW, boxH / imgH) * scale.coerceIn(1f, MAX_SCALE)
        val w = imgW * fill
        val h = imgH * fill
        val ox = offsetX.coerceIn(-1f, 1f)
        val oy = offsetY.coerceIn(-1f, 1f)
        // Centred, then moved by half the overflow per unit of offset.
        val left = (boxW - w) / 2f - ox * (w - boxW) / 2f
        val top = (boxH - h) / 2f - oy * (h - boxH) / 2f
        return BackdropPlacement(left, top, w, h)
    }

    /** A finger drag of [dx]/[dy] px moves the picture with the finger; no overflow = no move. */
    fun pan(style: BackdropStyle, dx: Float, dy: Float, imgW: Float, imgH: Float, boxW: Float, boxH: Float): BackdropStyle {
        val p = place(imgW, imgH, boxW, boxH, style.scale, 0f, 0f)
        val overX = p.width - boxW
        val overY = p.height - boxH
        val nx = if (overX > 0.5f) (style.offsetX - 2f * dx / overX).coerceIn(-1f, 1f) else 0f
        val ny = if (overY > 0.5f) (style.offsetY - 2f * dy / overY).coerceIn(-1f, 1f) else 0f
        return style.copy(offsetX = nx, offsetY = ny)
    }

    /** A step of the TalkBack / button controls: -1 shows the left (top) edge, 1 the right (bottom). */
    fun nudge(style: BackdropStyle, dx: Float, dy: Float): BackdropStyle =
        style.copy(offsetX = (style.offsetX + dx).coerceIn(-1f, 1f), offsetY = (style.offsetY + dy).coerceIn(-1f, 1f))

    fun zoom(style: BackdropStyle, factor: Float): BackdropStyle =
        if (factor.isNaN() || factor <= 0f) style else style.copy(scale = (style.scale * factor).coerceIn(1f, MAX_SCALE))

    /**
     * A pinch by [factor] around the point ([fx], [fy]) of the [boxW]×[boxH] screen: the scale
     * changes as in [zoom] and the offsets move so the picture point under the fingers stays put
     * (as far as the edges allow; the screen never shows past the picture).
     */
    fun zoomAt(style: BackdropStyle, factor: Float, fx: Float, fy: Float, imgW: Float, imgH: Float, boxW: Float, boxH: Float): BackdropStyle {
        val zoomed = zoom(style, factor)
        if (zoomed.scale == style.scale || imgW <= 0f || imgH <= 0f || boxW <= 0f || boxH <= 0f) return zoomed
        val before = place(imgW, imgH, boxW, boxH, style.scale, style.offsetX, style.offsetY)
        val after = place(imgW, imgH, boxW, boxH, zoomed.scale, 0f, 0f)
        // Where on the picture (0..1) the fingers are, and the left / top edge that keeps it there.
        val u = (fx - before.left) / before.width
        val v = (fy - before.top) / before.height
        fun offsetFor(edge: Float, size: Float, box: Float): Float {
            val over = size - box
            if (over <= 0.5f) return 0f
            return (((box - size) / 2f - edge) * 2f / over).coerceIn(-1f, 1f)
        }
        return zoomed.copy(
            offsetX = offsetFor(fx - u * after.width, after.width, boxW),
            offsetY = offsetFor(fy - v * after.height, after.height, boxH),
        )
    }

    /**
     * A 4×5 colour matrix (row-major, offsets in 0..255) for saturation then brightness, the
     * CSS filter maths the desktop uses; null when both are unchanged (nothing to apply).
     */
    fun colorMatrix(brightness: Float, saturation: Float): FloatArray? {
        val b = brightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        val s = saturation.coerceIn(0f, MAX_SATURATION)
        if (b == 1f && s == 1f) return null
        val r = 0.213f
        val g = 0.715f
        val bl = 0.072f
        return floatArrayOf(
            (r + 0.787f * s) * b, (g - g * s) * b, (bl - bl * s) * b, 0f, 0f,
            (r - r * s) * b, (g + 0.285f * s) * b, (bl - bl * s) * b, 0f, 0f,
            (r - r * s) * b, (g - g * s) * b, (bl + 0.928f * s) * b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** [argb] through [matrix] (for the gradient and solid colours, which need no image filter). */
    fun applyMatrix(argb: Int, matrix: FloatArray?): Int {
        if (matrix == null) return argb
        val a = (argb ushr 24) and 0xFF
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        fun ch(row: Int): Int {
            val o = row * 5
            val v = matrix[o] * r + matrix[o + 1] * g + matrix[o + 2] * b + matrix[o + 3] * a + matrix[o + 4]
            return (v + 0.5f).toInt().coerceIn(0, 255)
        }
        return (a shl 24) or (ch(0) shl 16) or (ch(1) shl 8) or ch(2)
    }

    /**
     * The vignette: [size] moves the darkening inward (0 = only the corners, 1 = towards the
     * middle), [softness] widens the fade, [strength] is the darkness at the edge. Null = none.
     */
    fun vignette(strength: Float, size: Float, softness: Float): VignetteParams? {
        val alpha = strength.coerceIn(0f, 1f)
        if (alpha <= 0f) return null
        val mid = 1f - 0.65f * size.coerceIn(0f, 1f)
        val width = 0.08f + 0.8f * softness.coerceIn(0f, 1f)
        val start = max(0f, mid - width / 2f)
        val end = min(1.2f, max(start + 0.02f, mid + width / 2f))
        return VignetteParams(start, end, alpha)
    }

    /** Blur radius in dp; 0 = no blur. */
    fun blurDp(blur: Float): Float = blur.coerceIn(0f, 1f) * MAX_BLUR_DP

    /** Whether anything but the plain theme background is drawn. */
    fun visible(style: BackdropStyle, hasImage: Boolean): Boolean = when (style.kind) {
        BackdropKind.None -> false
        BackdropKind.Image -> hasImage
        else -> true
    }
}
