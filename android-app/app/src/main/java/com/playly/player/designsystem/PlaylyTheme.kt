package com.playly.player.designsystem

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

val LocalPlaylyColors = staticCompositionLocalOf { PlaylyColors() }
val LocalPlaylyTypography = staticCompositionLocalOf { PlaylyTypography() }
val LocalPlaylySpacing = staticCompositionLocalOf { PlaylySpacing() }
val LocalPlaylyShapes = staticCompositionLocalOf { PlaylyShapes() }
val LocalPlaylyMotion = staticCompositionLocalOf { PlaylyMotion() }
val LocalPlaylyListStyle = staticCompositionLocalOf { PlaylyListStyle() }

object PlaylyTheme {
    val colors: PlaylyColors @Composable @ReadOnlyComposable get() = LocalPlaylyColors.current
    val typography: PlaylyTypography @Composable @ReadOnlyComposable get() = LocalPlaylyTypography.current
    val spacing: PlaylySpacing @Composable @ReadOnlyComposable get() = LocalPlaylySpacing.current
    val shapes: PlaylyShapes @Composable @ReadOnlyComposable get() = LocalPlaylyShapes.current
    val motion: PlaylyMotion @Composable @ReadOnlyComposable get() = LocalPlaylyMotion.current
    val listStyle: PlaylyListStyle @Composable @ReadOnlyComposable get() = LocalPlaylyListStyle.current
}

/**
 * Playly's own design system. Material 3 is kept underneath only so stock widgets
 * (text fields, switches, dialogs, snackbars) pick up the same monochrome palette.
 */
@Composable
fun PlaylyTheme(
    reduceMotion: Boolean = false,
    accent: Color = PlaylyColors().accent,
    /** 2.1: a gradient accent for filled controls; fewer than two colours = plain [accent]. */
    accentStops: List<Color> = emptyList(),
    accentAngle: Float = 0f,
    listStyle: PlaylyListStyle = PlaylyListStyle(),
    fontFamily: FontFamily? = null,
    /** 2.1 stage 7: how opaque panels and bars are over a background picture (1 = solid). */
    surfaceAlpha: Float = 1f,
    content: @Composable () -> Unit,
) {
    val motion = remember(reduceMotion) { PlaylyMotion(reduced = reduceMotion) }
    // 2.1 stage 4.2: the accent tones the whole palette, and every derived colour glides when it changes.
    val base = remember(surfaceAlpha) { PlaylyColors().withSurfaceAlpha(surfaceAlpha) }
    val stops = if (accentStops.size >= 2) accentStops else listOf(accent)
    val colors = animatedAccentColors(base, stops, accentAngle, motion)
    val typography = remember(fontFamily) { PlaylyTypography().withFontFamily(fontFamily) }
    val scheme = remember(colors) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            primaryContainer = colors.surfaceRaised,
            onPrimaryContainer = colors.textPrimary,
            secondary = colors.textSecondary,
            onSecondary = colors.background,
            secondaryContainer = colors.surfaceRaised,
            onSecondaryContainer = colors.textPrimary,
            background = colors.background,
            onBackground = colors.textPrimary,
            surface = colors.background,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.surface,
            onSurfaceVariant = colors.textMuted,
            surfaceContainerLowest = colors.background,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surfaceRaised,
            surfaceContainerHighest = colors.surfaceOverlay,
            inverseSurface = colors.textPrimary,
            inverseOnSurface = colors.background,
            outline = colors.textFaint,
            outlineVariant = colors.border,
            error = colors.danger,
            onError = colors.background,
        )
    }
    val materialType = remember(typography) {
        Typography(
            headlineSmall = typography.pageTitle,
            titleLarge = typography.sectionTitle,
            titleMedium = typography.title,
            bodyLarge = typography.body,
            bodyMedium = typography.subtitle,
            labelLarge = typography.button,
            labelMedium = typography.caption,
        )
    }
    MaterialTheme(colorScheme = scheme, typography = materialType) {
        CompositionLocalProvider(
            LocalPlaylyColors provides colors,
            LocalPlaylyTypography provides typography,
            LocalPlaylySpacing provides PlaylySpacing(),
            LocalPlaylyShapes provides PlaylyShapes(),
            LocalPlaylyMotion provides motion,
            LocalPlaylyListStyle provides listStyle,
            LocalIndication provides ripple(color = colors.textPrimary),
            LocalTextSelectionColors provides TextSelectionColors(
                handleColor = colors.accent,
                backgroundColor = colors.accent.copy(alpha = 0.25f),
            ),
            content = content,
        )
    }
}

/**
 * Like [withSurfaceAlpha], but replaces the opacity already in these colours instead of stacking on
 * it: the backdrop editor previews its draft over a theme that already wears the saved opacity.
 */
fun PlaylyColors.withSurfaceOpacity(alpha: Float): PlaylyColors {
    val stock = PlaylyColors()
    val a = alpha.coerceIn(0f, 1f)
    return copy(surface = surface.copy(alpha = stock.surface.alpha * a), elevated = elevated.copy(alpha = stock.elevated.alpha * a))
}

/** Panels ([PlaylyColors.surface]) and bars ([PlaylyColors.elevated]) let the background through; sheets and menus stay solid. */
fun PlaylyColors.withSurfaceAlpha(alpha: Float): PlaylyColors {
    val a = alpha.coerceIn(0f, 1f)
    if (a >= 1f) return this
    return copy(surface = surface.copy(alpha = surface.alpha * a), elevated = elevated.copy(alpha = elevated.alpha * a))
}
