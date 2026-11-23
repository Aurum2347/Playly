package com.playly.player.designsystem

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Page transitions built from [PlaylyMotion]; screens never pick their own timings.
 * Tabs cross-fade with a short rise (desktop `viewIn`: fade + 8px up), nested pages slide in
 * from the end by a sixth of the width. With reduced motion both become plain fades.
 */
object PlaylyTransitions {
    fun tabEnter(m: PlaylyMotion): EnterTransition =
        if (m.reduced) fadeIn(m.fade()) else fadeIn(m.fade(PlaylyMotion.DURATION_MEDIUM)) + slideInVertically(m.expand()) { it / 40 }

    fun tabExit(m: PlaylyMotion): ExitTransition = fadeOut(m.fade())

    fun pushEnter(m: PlaylyMotion): EnterTransition =
        if (m.reduced) fadeIn(m.fade()) else fadeIn(m.fade(PlaylyMotion.DURATION_MEDIUM)) + slideInHorizontally(m.expand()) { it / 6 }

    fun pushExit(m: PlaylyMotion): ExitTransition =
        if (m.reduced) fadeOut(m.fade()) else fadeOut(m.fade()) + slideOutHorizontally(m.expand()) { -it / 12 }

    fun popEnter(m: PlaylyMotion): EnterTransition =
        if (m.reduced) fadeIn(m.fade()) else fadeIn(m.fade(PlaylyMotion.DURATION_MEDIUM)) + slideInHorizontally(m.expand()) { -it / 12 }

    fun popExit(m: PlaylyMotion): ExitTransition =
        if (m.reduced) fadeOut(m.fade()) else fadeOut(m.fade()) + slideOutHorizontally(m.expand()) { it / 6 }
}

/**
 * Fades the element in with a short rise the first time it is shown (desktop list entry:
 * opacity 0 → 1, translateY 8px → 0). Runs on the graphics layer only; skipped when motion is reduced.
 */
fun Modifier.appear(motion: PlaylyMotion, delayMs: Int = 0): Modifier = if (motion.reduced) this else composed {
    val progress = remember { Animatable(0f) }
    val rise = with(LocalDensity.current) { APPEAR_RISE.toPx() }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(PlaylyMotion.DURATION_LONG, delayMillis = delayMs, easing = PlaylyMotion.Smooth))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * rise
    }
}

private val APPEAR_RISE = 8.dp
