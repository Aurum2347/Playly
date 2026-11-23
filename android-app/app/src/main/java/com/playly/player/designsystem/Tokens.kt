package com.playly.player.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Dark palette of the desktop app (src/index.css `:root`): near-black background, a few
 * surface layers, white overlays for hover/pressed, four text levels, one accent.
 */
@Immutable
data class PlaylyColors(
    val background: Color = Color(0xFF0A0A0C),
    /** --bg-elevated: bars that sit on the page (bottom navigation, mini-player base). */
    val elevated: Color = Color(0xFF0D0D0F),
    /** --panel: cards, settings groups, search field. */
    val surface: Color = Color(0xFF141417),
    /** --panel-solid: artwork placeholders, secondary buttons, the active segment. */
    val surfaceRaised: Color = Color(0xFF1C1C20),
    /** --menu: sheets, dialogs, menus, snackbars. */
    val surfaceOverlay: Color = Color(0xFF1E1E22),
    /** --element: quiet fill of chips and segment rails. */
    val element: Color = Color(0x08FFFFFF),
    /** --element-strong: secondary button fill. */
    val elementStrong: Color = Color(0x0FFFFFFF),
    val border: Color = Color(0x14FFFFFF),
    val borderSoft: Color = Color(0x0FFFFFFF),
    val borderFaint: Color = Color(0x0AFFFFFF),
    /** --hover: pressed rows and buttons. */
    val pressed: Color = Color(0x0FFFFFFF),
    /** --hover-strong: the current track, the selected item. */
    val selected: Color = Color(0x14FFFFFF),
    /** --scrollbar: the unfilled part of sliders and switches. */
    val track: Color = Color(0xFF2A2A2D),
    val textPrimary: Color = Color(0xFFF0F0F0),
    val textSecondary: Color = Color(0xFFC8C8CE),
    val textMuted: Color = Color(0xFF8A8A90),
    val textFaint: Color = Color(0xFF6A6A72),
    /** The single configurable accent; neutral by default, like the desktop. */
    val accent: Color = Color(0xFFF0F0F0),
    val onAccent: Color = Color(0xFF0A0A0C),
    val danger: Color = Color(0xFFFF6B6B),
    /** --danger-strong: the filled "liked" heart. */
    val like: Color = Color(0xFFFF4757),
    val success: Color = Color(0xFF7EE0A3),
    /** Drop shadow colour (--shadow). */
    val shadow: Color = Color(0x99000000),
    val scrim: Color = Color(0x99000000),
)

private val Tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * Type scale: the desktop's system font and weights, one to two steps larger for the phone.
 * Sizes are in sp so system font scaling applies.
 */
@Immutable
data class PlaylyTypography(
    /** Track title in the full-screen player (desktop now-playing 28/800). */
    val display: TextStyle = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, lineHeightStyle = Tight),
    val pageTitle: TextStyle = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp, lineHeightStyle = Tight),
    val sectionTitle: TextStyle = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, lineHeightStyle = Tight),
    /** Row title (track, album, setting). */
    val title: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.1).sp, lineHeightStyle = Tight),
    val body: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    /** Artist line, explanations. */
    val subtitle: TextStyle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal, lineHeightStyle = Tight),
    val label: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    val button: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    val caption: TextStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    /** Small capitals above groups (desktop 11/700 uppercase, wide tracking). */
    val overline: TextStyle = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp),
    val navLabel: TextStyle = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
)

/** 8dp grid with 4dp half-steps. */
@Immutable
data class PlaylySpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val xxxl: Dp = 48.dp,
    /** Horizontal page margin (spec: 16–20dp). */
    val page: Dp = 20.dp,
    val minTouch: Dp = 48.dp,
    val listArt: Dp = 48.dp,
    val bottomBarHeight: Dp = 64.dp,
)

/** Desktop radii: 8 small covers, 10 buttons and rows, 12 menus, 14 cards, 16 dialogs, 22 player card. */
@Immutable
data class PlaylyShapes(
    val xs: RoundedCornerShape = RoundedCornerShape(8.dp),
    val small: RoundedCornerShape = RoundedCornerShape(10.dp),
    val medium: RoundedCornerShape = RoundedCornerShape(12.dp),
    val card: RoundedCornerShape = RoundedCornerShape(14.dp),
    val large: RoundedCornerShape = RoundedCornerShape(16.dp),
    val xl: RoundedCornerShape = RoundedCornerShape(22.dp),
    val pill: RoundedCornerShape = RoundedCornerShape(percent = 50),
)

/**
 * One motion system for the whole app (desktop curves and timings): short 150 ms for presses
 * and colour, medium 250 ms for content changes, long 350 ms for pages and the player.
 *
 * When [reduced] is true (app setting or system animations off) movement collapses: [press],
 * [standard], [enter], [exit], [expand], [pop] and [gesture] become instant, while [fade] stays
 * a short cross-fade so changes are still readable. Screens never need their own branches.
 */
@Immutable
data class PlaylyMotion(val reduced: Boolean = false) {
    fun <T> press(): FiniteAnimationSpec<T> = spec(DURATION_SHORT, Standard)
    fun <T> standard(): FiniteAnimationSpec<T> = spec(DURATION_MEDIUM, Standard)
    fun <T> enter(): FiniteAnimationSpec<T> = spec(DURATION_MEDIUM, Smooth)
    fun <T> exit(): FiniteAnimationSpec<T> = spec(DURATION_EXIT, Accelerate)
    fun <T> expand(): FiniteAnimationSpec<T> = spec(DURATION_LONG, Smooth)

    /** Small overshoot for play buttons, the like heart, switch knobs. */
    fun <T> pop(): FiniteAnimationSpec<T> = spec(DURATION_MEDIUM, Overshoot)

    /** Alpha only: stays a short fade even with reduced motion. */
    fun <T> fade(durationMs: Int = DURATION_SHORT): FiniteAnimationSpec<T> =
        tween(durationMillis = if (reduced) DURATION_SHORT else durationMs, easing = if (reduced) LinearEasing else Standard)

    /** Settling after a drag (sheets, the player, swipes): follows the finger's speed. */
    fun <T> gesture(): FiniteAnimationSpec<T> =
        if (reduced) snap() else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)

    private fun <T> spec(durationMs: Int, easing: Easing): FiniteAnimationSpec<T> =
        if (reduced) snap() else tween(durationMillis = durationMs, easing = easing)

    companion object {
        const val DURATION_SHORT = 150
        const val DURATION_EXIT = 200
        const val DURATION_MEDIUM = 250
        const val DURATION_LONG = 350

        /** Desktop "UI standard" (.2,.8,.2,1). */
        val Standard: Easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

        /** Desktop "smooth decelerate" (.16,1,.3,1): pages, the player, hero blocks. */
        val Smooth: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

        /** Leaving the screen: picks up speed, no overshoot. */
        val Accelerate: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

        /** Desktop spring-like overshoot (.34,1.4,.64,1). */
        val Overshoot: Easing = CubicBezierEasing(0.34f, 1.4f, 0.64f, 1f)

        // Kept for callers written before stage 10.
        val EmphasizedDecelerate: Easing = Smooth
        val EmphasizedAccelerate: Easing = Accelerate
    }
}

/** Stage 9.3: list rows as the user set them (Settings → Appearance). */
@Immutable
data class PlaylyListStyle(val compact: Boolean = false, val showArtwork: Boolean = true) {
    val rowMinHeight: Dp get() = if (compact) 52.dp else 64.dp
    val artSize: Dp get() = if (compact) 38.dp else 48.dp
    val verticalPadding: Dp get() = if (compact) 4.dp else 8.dp
}
