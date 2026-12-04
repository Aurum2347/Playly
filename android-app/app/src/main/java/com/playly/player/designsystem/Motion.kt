package com.playly.player.designsystem

import android.os.SystemClock
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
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
 * [rtl]: "the end" is the left edge in Arabic, Persian or Hebrew, so the slides flip
 * (offsets of slideInHorizontally are physical pixels, they do not mirror on their own).
 */
object PlaylyTransitions {
    fun tabEnter(m: PlaylyMotion): EnterTransition =
        if (m.reduced) fadeIn(m.fade()) else fadeIn(m.fade(PlaylyMotion.DURATION_MEDIUM)) + slideInVertically(m.expand()) { it / 40 }

    fun tabExit(m: PlaylyMotion): ExitTransition = fadeOut(m.fade())

    fun pushEnter(m: PlaylyMotion, rtl: Boolean = false): EnterTransition =
        if (m.reduced) fadeIn(m.fade()) else fadeIn(m.fade(PlaylyMotion.DURATION_MEDIUM)) + slideInHorizontally(m.expand()) { dir(rtl) * it / 6 }

    fun pushExit(m: PlaylyMotion, rtl: Boolean = false): ExitTransition =
        if (m.reduced) fadeOut(m.fade()) else fadeOut(m.fade()) + slideOutHorizontally(m.expand()) { -dir(rtl) * it / 12 }

    fun popEnter(m: PlaylyMotion, rtl: Boolean = false): EnterTransition =
        if (m.reduced) fadeIn(m.fade()) else fadeIn(m.fade(PlaylyMotion.DURATION_MEDIUM)) + slideInHorizontally(m.expand()) { -dir(rtl) * it / 12 }

    // Shrinks a little as it leaves: with the predictive back gesture the page follows the finger as a card.
    fun popExit(m: PlaylyMotion, rtl: Boolean = false): ExitTransition =
        if (m.reduced) fadeOut(m.fade()) else fadeOut(m.fade()) + slideOutHorizontally(m.expand()) { dir(rtl) * it / 6 } + scaleOut(m.expand(), targetScale = 0.92f)

    /** +1 when "the end" is on the right (LTR), -1 when it is on the left (RTL). */
    private fun dir(rtl: Boolean): Int = if (rtl) -1 else 1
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

/** A control that shows up in place (a check box, a drag handle): it grows from 60 % and fades in. */
fun Modifier.popIn(motion: PlaylyMotion, from: Float = 0.6f): Modifier = if (motion.reduced) this else composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(PlaylyMotion.DURATION_MEDIUM, easing = PlaylyMotion.Smooth)) }
    graphicsLayer {
        val t = progress.value
        alpha = t
        scaleX = from + (1 - from) * t
        scaleY = from + (1 - from) * t
    }
}

private val APPEAR_RISE = 8.dp

/**
 * A list row that moves to its new place (a new sort, a row removed above it) instead of jumping,
 * and fades in or out when it comes or goes. Reduced motion: only the fades.
 */
@Composable
fun LazyItemScope.listItemMotion(): Modifier {
    val m = PlaylyTheme.motion
    return Modifier.animateItem(fadeInSpec = m.fade(), placementSpec = if (m.reduced) null else m.expand(), fadeOutSpec = m.fade())
}

/** [listItemMotion] for grid cells (album covers). */
@Composable
fun LazyGridItemScope.gridItemMotion(): Modifier {
    val m = PlaylyTheme.motion
    return Modifier.animateItem(fadeInSpec = m.fade(), placementSpec = if (m.reduced) null else m.expand(), fadeOutSpec = m.fade())
}

/**
 * The first rows of a screen show up one after another (a short rise and fade, desktop list
 * entry) the first time the screen opens. One per navigation entry, saved with it: coming back,
 * rotating or scrolling never replays it. Rows claim their place in the order they first
 * compose; only those composed within [WINDOW_MS] of the first one, and at most [MAX_ROWS], take
 * part, so a long list or late data never plays it.
 */
class ListEntrance(started: Boolean = false) {
    private var startMs = if (started) Long.MIN_VALUE else -1L
    private var count = 0

    val started: Boolean get() = startMs != -1L

    /** Delay before the row at [nowMs] shows up, or -1 when it simply appears. */
    fun claim(nowMs: Long): Int {
        if (startMs == Long.MIN_VALUE) return -1
        if (startMs == -1L) startMs = nowMs
        if (nowMs - startMs > WINDOW_MS || count >= MAX_ROWS) return -1
        return count++ * STEP_MS
    }

    companion object {
        const val WINDOW_MS = 400L
        const val MAX_ROWS = 10
        const val STEP_MS = 35

        val Saver: Saver<ListEntrance, Boolean> = Saver(save = { it.started }, restore = { ListEntrance(started = it) })
    }
}

/** Provided per navigation entry by the app shell; null outside (sheets, the player). */
val LocalListEntrance = staticCompositionLocalOf<ListEntrance?> { null }

/** Takes part in the screen's [ListEntrance], if one is running. Reduced motion: nothing. */
@Composable
fun Modifier.entrance(): Modifier {
    val entrance = LocalListEntrance.current ?: return this
    val motion = PlaylyTheme.motion
    val delay = remember(entrance) { if (motion.reduced) -1 else entrance.claim(SystemClock.uptimeMillis()) }
    return if (delay < 0) this else appear(motion, delay)
}

/**
 * The press felt on the element itself: it dips to [pressedScale] while held and springs back
 * (with the slight overshoot of [PlaylyMotion.pop]). Graphics layer only, no relayout.
 */
@Composable
fun Modifier.pressScale(interaction: InteractionSource, pressedScale: Float = ROW_PRESSED_SCALE): Modifier {
    val motion = PlaylyTheme.motion
    if (motion.reduced) return this
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        if (pressed) motion.press() else motion.pop(),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

const val ROW_PRESSED_SCALE = 0.98f
