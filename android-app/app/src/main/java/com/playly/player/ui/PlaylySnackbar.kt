package com.playly.player.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** Pure rules of a dismissable snackbar, kept apart for unit tests. */
object SnackbarRules {
    /** Share of the card's width a sideways drag must pass to throw the card away. */
    const val SIDE_FRACTION = 0.3f

    /** Share of the card's height a downward drag must pass. */
    const val DOWN_FRACTION = 0.5f

    /** A fling this fast (dp/s) throws the card away whatever the distance. */
    const val FLING_VELOCITY_DP = 900f

    enum class Exit { Stay, Left, Right, Down }

    /** How long a toast stays (Material's timings), before accessibility settings stretch it. */
    fun timeoutMs(duration: SnackbarDuration): Long = when (duration) {
        SnackbarDuration.Short -> 4_000L
        SnackbarDuration.Long -> 10_000L
        SnackbarDuration.Indefinite -> Long.MAX_VALUE
    }

    /**
     * 2.1 stage 4.6: which toasts are on screen. The newest is shown; the ones it replaced stay
     * only while they play their exit, each as its own card, so a new message never just swaps the
     * text inside the old card. [T] is the snackbar data, compared by identity.
     */
    fun <T> onScreen(shown: List<T>, current: T?): List<T> =
        if (current == null || shown.any { it === current }) shown else shown + current

    /**
     * Where the card goes when the finger lifts. Sideways wins over down when both pass; a fling
     * counts only in the direction the finger actually moved. Up never dismisses (there is no room).
     */
    fun onRelease(dx: Float, dy: Float, vx: Float, vy: Float, width: Float, height: Float, flingPx: Float): Exit {
        val side = abs(dx) >= width * SIDE_FRACTION || (abs(vx) >= flingPx && sign(vx) == sign(dx) && dx != 0f)
        if (side && abs(dx) >= abs(dy)) return if (dx < 0) Exit.Left else Exit.Right
        val down = dy >= height * DOWN_FRACTION || (vy >= flingPx && dy > 0f)
        return if (down) Exit.Down else Exit.Stay
    }
}

/**
 * The app's toast: a floating card above the bottom bar and the mini-player. A tap closes it, a
 * swipe sideways or down throws it away, the card following the finger. An action ("Undo")
 * keeps its own button, so a tap on it runs the action instead of closing.
 */
@Composable
fun PlaylySnackbar(
    message: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    onDismiss: (() -> Unit)? = null,
) {
    val motion = PlaylyTheme.motion
    val scope = rememberCoroutineScope()
    val flingPx = with(LocalDensity.current) { SnackbarRules.FLING_VELOCITY_DP.dp.toPx() }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var fade by remember { mutableFloatStateOf(1f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var leaving by remember { mutableStateOf(false) }
    val closeLabel = stringResource(R.string.snackbar_close)

    fun leave(toX: Float, toY: Float) {
        val dismiss = onDismiss ?: return
        if (leaving) return
        leaving = true
        scope.launch {
            coroutineScope {
                launch { animate(offsetX, toX, animationSpec = motion.exit()) { v, _ -> offsetX = v } }
                launch { animate(offsetY, toY, animationSpec = motion.exit()) { v, _ -> offsetY = v } }
                launch { animate(fade, 0f, animationSpec = motion.fade(PlaylyMotion.DURATION_EXIT)) { v, _ -> fade = v } }
            }
            dismiss()
        }
    }

    fun settle() {
        scope.launch {
            coroutineScope {
                launch { animate(offsetX, 0f, animationSpec = motion.gesture()) { v, _ -> offsetX = v } }
                launch { animate(offsetY, 0f, animationSpec = motion.gesture()) { v, _ -> offsetY = v } }
            }
        }
    }

    val gestures = if (onDismiss == null) {
        Modifier
    } else {
        Modifier
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDrag = { change, amount ->
                        if (leaving) return@detectDragGestures
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        offsetX += amount.x
                        // Up has nowhere to go: it only gives a little.
                        offsetY = (offsetY + amount.y).let { if (it < 0f) it.coerceAtLeast(-size.height * 0.15f) else it }
                    },
                    onDragEnd = {
                        val v = tracker.calculateVelocity()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        when (SnackbarRules.onRelease(offsetX, offsetY, v.x, v.y, w, h, flingPx)) {
                            SnackbarRules.Exit.Left -> leave(-w * 1.1f, offsetY)
                            SnackbarRules.Exit.Right -> leave(w * 1.1f, offsetY)
                            SnackbarRules.Exit.Down -> leave(offsetX, h * 1.5f)
                            SnackbarRules.Exit.Stay -> settle()
                        }
                    },
                    onDragCancel = { settle() },
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = closeLabel,
            ) { leave(0f, size.height * 0.4f) }
            .semantics { customActions = listOf(CustomAccessibilityAction(closeLabel) { leave(0f, 0f); true }) }
    }

    Snackbar(
        modifier = Modifier
            .padding(PlaylyTheme.spacing.md)
            .onSizeChanged { size = it }
            .then(gestures)
            .graphicsLayer {
                translationX = offsetX
                translationY = offsetY
                val w = size.width.toFloat().coerceAtLeast(1f)
                alpha = fade * (1f - (abs(offsetX) / w * 0.8f).coerceIn(0f, 0.8f))
                // A slight tilt while thrown sideways, like a card leaving the hand.
                if (!motion.reduced) rotationZ = (offsetX / w * 4f).coerceIn(-4f, 4f)
            }
            .shadow(12.dp, PlaylyTheme.shapes.medium, ambientColor = PlaylyTheme.colors.shadow, spotColor = PlaylyTheme.colors.shadow)
            .border(1.dp, PlaylyTheme.colors.border, PlaylyTheme.shapes.medium),
        containerColor = PlaylyTheme.colors.surfaceOverlay,
        contentColor = PlaylyTheme.colors.textPrimary,
        shape = PlaylyTheme.shapes.medium,
        action = actionLabel?.let { label ->
            {
                TextButton(onClick = onAction) {
                    // One line: a long action (de, fi) must not squeeze the message to nothing.
                    Text(label, style = PlaylyTheme.typography.button, color = PlaylyTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
    ) { Text(message, style = PlaylyTheme.typography.subtitle) }
}


/**
 * The app's toast host (2.1 stage 4.6), instead of Material's SnackbarHost: every message is a
 * card of its own. When a new one arrives the one on screen is let go at once and sinks away
 * (fade, a little smaller) while the new one rises in from below just after it, so it reads as
 * a new message, not new text in the old card. Times out like Material's host, stretched by the
 * accessibility timeout. Reduced motion: plain cross-fades.
 */
@Composable
fun PlaylySnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    content: @Composable (SnackbarData) -> Unit = { data ->
        PlaylySnackbar(data.visuals.message, data.visuals.actionLabel, data::performAction, data::dismiss)
    },
) {
    val motion = PlaylyTheme.motion
    val current = hostState.currentSnackbarData
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        val base = SnackbarRules.timeoutMs(current.visuals.duration)
        val timeout = accessibility?.calculateRecommendedTimeoutMillis(
            base,
            containsIcons = true,
            containsText = true,
            containsControls = current.visuals.actionLabel != null,
        ) ?: base
        delay(timeout)
        current.dismiss()
    }
    val shown = remember { mutableStateListOf<SnackbarData>() }
    val onScreen = SnackbarRules.onScreen(shown.toList(), current)
    if (onScreen.size != shown.size) SideEffect { if (current != null && shown.none { it === current }) shown.add(current) }
    val replacing = onScreen.size > 1
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        onScreen.forEach { data ->
            key(data) {
                val visible = remember { MutableTransitionState(false) }
                visible.targetState = data === current
                AnimatedVisibility(
                    visibleState = visible,
                    enter = fadeIn(motion.fade(PlaylyMotion.DURATION_MEDIUM, delayMs = if (replacing) ENTER_DELAY_MS else 0)) +
                        slideInVertically(motion.enter(delayMs = if (replacing) ENTER_DELAY_MS else 0)) { it / 2 },
                    exit = fadeOut(motion.fade(PlaylyMotion.DURATION_EXIT)) +
                        scaleOut(motion.exit(), targetScale = EXIT_SCALE) +
                        slideOutVertically(motion.exit()) { it / 4 },
                ) {
                    Box(
                        Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                            dismiss { data.dismiss(); true }
                        },
                    ) { content(data) }
                }
                if (data !== current && visible.isIdle && !visible.currentState) {
                    SideEffect { shown.removeAll { it === data } }
                }
            }
        }
    }
}

/** The new toast waits for the old one to be half gone, so the two do not sit on top of each other. */
private const val ENTER_DELAY_MS = 90

/** The replaced toast shrinks a little as it sinks away. */
private const val EXIT_SCALE = 0.94f

/** Shows [message] right away: a toast on screen is let go (its exit plays) instead of queueing behind it. */
suspend fun SnackbarHostState.showNow(
    message: String,
    actionLabel: String? = null,
    duration: SnackbarDuration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
): SnackbarResult {
    currentSnackbarData?.dismiss()
    return showSnackbar(message = message, actionLabel = actionLabel, duration = duration)
}
