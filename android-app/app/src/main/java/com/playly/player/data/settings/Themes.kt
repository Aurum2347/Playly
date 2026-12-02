package com.playly.player.data.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlin.math.abs

/**
 * Stage 8 batch C: a ready-made look, applied with one tap: the accent (one colour or a
 * gradient) and the app background. Built-in themes have an id starting with [BUILT_IN] and
 * no name (the UI names them); the user's own carry the name they typed.
 */
@Serializable
data class ThemePreset(
    val id: String,
    val name: String = "",
    /** ARGB of the accent. */
    val accent: Int,
    /** [AccentGradient.encode]; null = one colour. */
    val gradient: String? = null,
    val backdrop: BackdropStyle = BackdropStyle(),
    /**
     * 2.1 stage 4: the theme's own copy of its picture (ThemeImageStore) when [backdrop] is a
     * picture. Null in themes saved before: those show the wallpaper in use.
     */
    val image: String? = null,
) {
    val isBuiltIn: Boolean get() = id.startsWith(BUILT_IN)
    val gradientValue: AccentGradient? get() = AccentGradient.decode(gradient)
    val isStandard: Boolean get() = id == ThemePresets.STANDARD_ID

    companion object {
        const val BUILT_IN = "builtin:"
    }
}

/** The look in use, as the themes compare it. [wallpaperFile] is the picture file the settings name. */
data class ThemeLook(
    val accent: Int,
    val gradient: AccentGradient?,
    val backdrop: BackdropStyle,
    val wallpaperFile: String? = null,
)

object ThemePresets {
    const val MAX_USER = 12
    const val MAX_NAME = 40
    /** Accent against the darkest background colour: at least this (WCAG non-text contrast). */
    const val MIN_ACCENT_CONTRAST = 3.0
    const val STANDARD_ID = "${ThemePreset.BUILT_IN}standard"

    /** Floats of the background compared with this slack (a JSON round trip, a slider step). */
    private const val EPS = 0.005f

    private fun gradient(angle: Float, vararg colors: Long) = AccentGradient(colors.map { it.toInt() }, angle).encode()
    private fun gradientBackdrop(angle: Float, vararg colors: Long, vignette: Float = 0f) =
        BackdropRules.defaultsFor(BackdropKind.Gradient).copy(gradient = gradient(angle, *colors), vignette = vignette)
    private fun solidBackdrop(color: Long, vignette: Float = 0f) =
        BackdropRules.defaultsFor(BackdropKind.Solid).copy(solidColor = color.toInt(), vignette = vignette)
    private fun theme(key: String, accent: Long, gradient: String?, backdrop: BackdropStyle) =
        ThemePreset(id = "${ThemePreset.BUILT_IN}$key", accent = accent.toInt(), gradient = gradient, backdrop = backdrop)

    /** The app as it ships: monochrome accent, plain background. Its tile resets to it. */
    val standard: ThemePreset = ThemePreset(id = STANDARD_ID, accent = AccentLibrary.DEFAULT.color, backdrop = BackdropStyle())

    /**
     * Designed looks: a deep background (gradient top to bottom or along a diagonal, a soft
     * vignette) under an accent from the same family, light enough for dark text on it.
     */
    val builtIn: List<ThemePreset> = listOf(
        theme(
            "midnight", 0xFF8AB8FF, gradient(45f, 0xFF8AB8FF, 0xFFBBA6FF),
            gradientBackdrop(60f, 0xFF101B3A, 0xFF0B1024, 0xFF1A1033, vignette = 0.3f),
        ),
        theme(
            "aurora", 0xFF84DDB0, gradient(-30f, 0xFF84DDB0, 0xFF7DD3FC),
            gradientBackdrop(90f, 0xFF072B26, 0xFF0A1C30, 0xFF120F2A, vignette = 0.25f),
        ),
        theme(
            "sunset", 0xFFFFB57A, gradient(30f, 0xFFFFB57A, 0xFFFF8FA3),
            gradientBackdrop(90f, 0xFF3A1626, 0xFF26102F, 0xFF120B1F, vignette = 0.3f),
        ),
        theme(
            "ocean", 0xFF7DD3FC, gradient(45f, 0xFF7DD3FC, 0xFFA5B4FC),
            gradientBackdrop(90f, 0xFF062A40, 0xFF061826, vignette = 0.35f),
        ),
        theme(
            "sakura", 0xFFFF9EC4, gradient(45f, 0xFFFF9EC4, 0xFFFFC7A8),
            gradientBackdrop(-45f, 0xFF2E1430, 0xFF1A1230, 0xFF14142B, vignette = 0.2f),
        ),
        theme("forest", 0xFFB5E48C, null, gradientBackdrop(90f, 0xFF15291D, 0xFF0A1510, vignette = 0.4f)),
        theme(
            "ember", 0xFFFBBF24, gradient(30f, 0xFFFDE68A, 0xFFFF8F7A),
            gradientBackdrop(90f, 0xFF2C1508, 0xFF1A0D0A, 0xFF0F0A0A, vignette = 0.45f),
        ),
        theme("lavender", 0xFFC4B5FD, null, gradientBackdrop(120f, 0xFF231B40, 0xFF120F22, vignette = 0.3f)),
        theme(
            "cosmos", 0xFFE39CFF, gradient(-45f, 0xFFE39CFF, 0xFF8AB8FF),
            gradientBackdrop(45f, 0xFF1C0B30, 0xFF0B0B1F, 0xFF04192A, vignette = 0.4f),
        ),
        theme("sand", 0xFFE7D3B0, null, gradientBackdrop(90f, 0xFF2A2118, 0xFF14100C, vignette = 0.35f)),
        theme("graphite", 0xFFF0F0F0, null, solidBackdrop(0xFF17191D, vignette = 0.35f)),
    )

    /** The tiles in order: the standard look first, the designed ones, then the user's. */
    fun tiles(user: List<ThemePreset>): List<ThemePreset> = listOf(standard) + builtIn + user

    private val listSerializer = ListSerializer(ThemePreset.serializer())

    fun encode(list: List<ThemePreset>): String = BackdropRules.json.encodeToString(listSerializer, list)

    /** The user's themes; a broken value reads as none, built-in ids are never taken from storage. */
    fun decode(text: String?): List<ThemePreset> {
        if (text.isNullOrBlank()) return emptyList()
        return runCatching { BackdropRules.json.decodeFromString(listSerializer, text) }.getOrDefault(emptyList())
            .filter { !it.isBuiltIn && it.id.isNotBlank() && it.name.isNotBlank() }
            .map {
                it.copy(
                    name = it.name.trim().take(MAX_NAME),
                    backdrop = it.backdrop.normalized(),
                    image = it.image?.takeIf(ThemeImages::isSafeName),
                )
            }
            .distinctBy { it.id }
            .take(MAX_USER)
    }

    /** The look in use now as a theme named [name]; [image] is the theme's own copy of the picture. */
    fun fromCurrent(id: String, name: String, accent: Int, gradient: AccentGradient?, backdrop: BackdropStyle, image: String? = null) =
        ThemePreset(
            id = id,
            name = name.trim().take(MAX_NAME),
            accent = accent or 0xFF000000.toInt(),
            gradient = gradient?.encode(),
            backdrop = backdrop.normalized(),
            image = image.takeIf { backdrop.kind == BackdropKind.Image },
        )

    /** [theme] is the look in use (accent, gradient and background). */
    fun matches(theme: ThemePreset, accent: Int, gradient: AccentGradient?, backdrop: BackdropStyle): Boolean =
        matches(theme, ThemeLook(accent, gradient, backdrop))

    /**
     * [theme] is the look in use. Only what shows is compared: the gradient (not the plain colour
     * under it), the background's own colours or picture placement, its effects unless it is the
     * plain one, particles only when the theme has some. Colours ignore alpha; numbers have a
     * little slack. A picture theme with its own copy matches only a wallpaper made from it.
     */
    fun matches(theme: ThemePreset, look: ThemeLook): Boolean =
        accentMatches(theme, look) && backdropMatches(theme, look)

    private fun accentMatches(theme: ThemePreset, look: ThemeLook): Boolean {
        val mine = theme.gradientValue
        return if (mine == null) {
            look.gradient == null && AccentPreset.sameRgb(theme.accent, look.accent)
        } else {
            look.gradient != null && AccentPreset.sameGradient(mine, look.gradient)
        }
    }

    /** The kind that shows: a picture background without its file shows the plain one. */
    fun shownKind(backdrop: BackdropStyle, wallpaperFile: String?): BackdropKind =
        if (backdrop.kind == BackdropKind.Image && wallpaperFile == null) BackdropKind.None else backdrop.kind

    private fun backdropMatches(theme: ThemePreset, look: ThemeLook): Boolean {
        val a = theme.backdrop.normalized()
        val b = look.backdrop.normalized()
        val kind = a.kind
        if (kind == BackdropKind.Image && theme.image == null) {
            // Saved before 2.1 stage 4: the picture is whatever wallpaper is in use.
            if (b.kind != BackdropKind.Image) return false
        } else if (kind != shownKind(b, look.wallpaperFile)) {
            return false
        }
        if (a.particles != ParticleKind.None) {
            if (a.particles != b.particles || !near(a.particleDensity, b.particleDensity) ||
                !near(a.particleSpeed, b.particleSpeed) || !near(a.particleSize, b.particleSize)
            ) return false
        }
        if (kind == BackdropKind.None) return true
        val effects = near(a.dim, b.dim) && near(a.blur, b.blur) && near(a.brightness, b.brightness) &&
            near(a.saturation, b.saturation) && near(a.uiOpacity, b.uiOpacity) && near(a.vignette, b.vignette) &&
            (a.vignette == 0f || (near(a.vignetteSize, b.vignetteSize) && near(a.vignetteSoftness, b.vignetteSoftness)))
        if (!effects) return false
        return when (kind) {
            BackdropKind.Gradient -> AccentPreset.sameGradient(a.gradientValue, b.gradientValue)
            BackdropKind.Solid -> AccentPreset.sameRgb(a.solidColor, b.solidColor)
            BackdropKind.Image -> near(a.offsetX, b.offsetX) && near(a.offsetY, b.offsetY) && near(a.scale, b.scale) &&
                (theme.image == null || ThemeImages.sourceOf(look.wallpaperFile) == theme.image)
            else -> true
        }
    }

    private fun near(a: Float, b: Float) = abs(a - b) <= EPS

    /**
     * The background [theme] puts in place over [current]: the theme's, keeping the particles in
     * use when the theme has none of its own.
     */
    fun backdropFor(theme: ThemePreset, current: BackdropStyle): BackdropStyle {
        val style = theme.backdrop.normalized()
        if (style.particles != ParticleKind.None) return style
        return style.withParticlesOf(current).normalized()
    }

    /** The first tile [look] matches (the standard one before the others), or null. */
    fun active(tiles: List<ThemePreset>, look: ThemeLook): ThemePreset? = tiles.firstOrNull { matches(it, look) }

    /** [list] with [theme] added (newest first) or replacing one of the same name. */
    fun add(list: List<ThemePreset>, theme: ThemePreset): List<ThemePreset> =
        (listOf(theme) + list.filter { !it.name.equals(theme.name, ignoreCase = true) && it.id != theme.id }).take(MAX_USER)

    fun remove(list: List<ThemePreset>, id: String): List<ThemePreset> = list.filter { it.id != id }

    /** Picture files of [before] no theme of [after] uses any more (to delete with them). */
    fun orphanImages(before: List<ThemePreset>, after: List<ThemePreset>): List<String> {
        val kept = after.mapNotNull { it.image }.toSet()
        return before.mapNotNull { it.image }.filter { it !in kept }.distinct()
    }

    /** Themes saved before 2.1 stage 4 that show the wallpaper in use instead of a picture of their own. */
    fun needsOwnImage(theme: ThemePreset): Boolean = !theme.isBuiltIn && theme.backdrop.kind == BackdropKind.Image && theme.image == null

    /** The colours a preview tile shows for the background. */
    fun backdropColors(theme: ThemePreset): List<Int>? = when (theme.backdrop.kind) {
        BackdropKind.Gradient -> theme.backdrop.gradientValue.colors
        BackdropKind.Solid -> listOf(theme.backdrop.solidColor)
        else -> null
    }
}

/**
 * 2.1 stage 4: names of theme pictures. A theme keeps its own copy ("theme-<id>.jpg"); applying
 * it copies that into a new wallpaper file whose name carries the source after [MARK], so the
 * theme tile can tell its own picture is the one in use.
 */
object ThemeImages {
    const val MARK = "~"

    fun isSafeName(name: String): Boolean =
        name.isNotBlank() && name.length <= 120 && name.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' } && !name.startsWith(".")

    /** The picture file for the theme with [themeId]. */
    fun imageNameFor(themeId: String): String = "theme-" + themeId.filter { it.isLetterOrDigit() }.ifEmpty { "x" } + ".jpg"

    /** A new wallpaper file made from the theme picture [image]. */
    fun wallpaperNameFrom(image: String, nowMs: Long): String = "wallpaper-$nowMs$MARK$image"

    /** The theme picture [wallpaperFile] was made from, or null for a picture the user chose. */
    fun sourceOf(wallpaperFile: String?): String? =
        wallpaperFile?.substringAfter(MARK, "")?.takeIf { it.isNotEmpty() && isSafeName(it) }
}
