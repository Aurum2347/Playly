package com.playly.player.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/**
 * Pull down at the very top of the list inside to run [onRefresh]. A round badge follows the pull
 * (at most [PullRefreshRules.MAX], with growing resistance); the arrow in it winds up with the pull,
 * turns accent with a tick at the threshold and, let go there, becomes a spinner until
 * [refreshing] is false again. Reduced motion: no winding or spinning, the badge only fades.
 */
@Composable
fun PlaylyPullRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    refreshingDescription: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val maxPx = with(density) { PullRefreshRules.MAX.toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestRefresh by rememberUpdatedState(onRefresh)
    // Finger travel since the pull began; the badge sits at PullRefreshRules.shown(raw).
    var raw by remember { mutableFloatStateOf(0f) }
    // After letting go: where the badge is drawn while it rests, spins and leaves.
    val rest = remember { Animatable(0f) }
    var released by remember { mutableStateOf(false) }
    val busy by rememberUpdatedState(refreshing)
    // The refresh was seen running (so its end retracts the badge).
    var started by remember { mutableStateOf(false) }

    val connection = remember(maxPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Pushing back up while pulled shrinks the pull first.
                if (raw <= 0f || available.y >= 0f || released) return Offset.Zero
                val used = maxOf(available.y, -raw)
                raw += used
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (released || busy || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                val before = PullRefreshRules.shown(raw, maxPx)
                raw += available.y
                val after = PullRefreshRules.shown(raw, maxPx)
                val threshold = maxPx * PullRefreshRules.THRESHOLD
                if (before < threshold && after >= threshold) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (raw <= 0f || released) return Velocity.Zero
                val shown = PullRefreshRules.shown(raw, maxPx)
                val armed = shown >= maxPx * PullRefreshRules.THRESHOLD
                released = true
                raw = 0f
                rest.snapTo(shown)
                if (armed) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    latestRefresh()
                    scope.launch {
                        rest.animateTo(maxPx * PullRefreshRules.REST, tween(PlaylyMotion.DURATION_MEDIUM, easing = PlaylyMotion.Smooth))
                        // A refresh so quick it was never seen running: leave anyway.
                        delay(QUICK_REFRESH_MS)
                        if (!started && !busy && released) {
                            rest.animateTo(0f, tween(PlaylyMotion.DURATION_LONG, easing = PlaylyMotion.Smooth))
                            released = false
                        }
                    }
                } else {
                    scope.launch {
                        rest.animateTo(0f, tween(PlaylyMotion.DURATION_MEDIUM, easing = PlaylyMotion.Smooth))
                        released = false
                    }
                }
                return available
            }
        }
    }
    // The badge leaves once the work is done.
    LaunchedEffect(refreshing) {
        if (refreshing) {
            started = true
        } else if (started) {
            started = false
            rest.animateTo(0f, tween(PlaylyMotion.DURATION_LONG, easing = PlaylyMotion.Smooth))
            released = false
        }
    }
    val offset by remember { derivedStateOf { if (released) rest.value else PullRefreshRules.shown(raw, maxPx) } }
    Box(modifier.nestedScroll(connection)) {
        content()
        PullBadge(
            offset = { offset },
            maxPx = maxPx,
            spinning = released && refreshing,
            description = if (refreshing) refreshingDescription else null,
        )
    }
}

@Composable
private fun BoxScope.PullBadge(offset: () -> Float, maxPx: Float, spinning: Boolean, description: String?) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val size = PullRefreshRules.BADGE
    val sizePx = with(LocalDensity.current) { size.toPx() }
    // The spinner runs only while refreshing; idle lists keep no frame clock ticking.
    val turnAnim = remember { Animatable(0f) }
    val breatheAnim = remember { Animatable(0.25f) }
    val animate = spinning && !motion.reduced
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        turnAnim.snapTo(0f)
        breatheAnim.snapTo(0.25f)
        launch { turnAnim.animateTo(360f, infiniteRepeatable(tween(900, easing = LinearEasing))) }
        breatheAnim.animateTo(0.75f, infiniteRepeatable(tween(700, easing = PlaylyMotion.SineInOut), RepeatMode.Reverse))
    }
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .padding(top = PlaylyTheme.spacing.xs)
            .graphicsLayer {
                val y = offset()
                val p = (y / maxPx).coerceIn(0f, 1f)
                translationY = y - sizePx
                alpha = (p * 2.5f).coerceIn(0f, 1f)
                val s = if (motion.reduced) 1f else 0.6f + 0.4f * (p / PullRefreshRules.THRESHOLD).coerceAtMost(1f)
                scaleX = s
                scaleY = s
            }
            .size(size)
            .shadow(6.dp, CircleShape, ambientColor = colors.shadow, spotColor = colors.shadow)
            .background(colors.surfaceRaised, CircleShape)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.5f)) {
            val p = (offset() / maxPx / PullRefreshRules.THRESHOLD).coerceIn(0f, 1f)
            val armed = p >= 1f || spinning
            val color = lerp(colors.textMuted, colors.accent, if (armed) 1f else p * 0.4f)
            val stroke = 2.2.dp.toPx()
            val r = this.size.minDimension / 2 - stroke
            val sweep = when {
                spinning && !motion.reduced -> 360f * breatheAnim.value
                spinning -> 270f
                else -> PullRefreshRules.sweep(p)
            }
            val angle = when {
                spinning && !motion.reduced -> turnAnim.value
                motion.reduced -> 0f
                else -> PullRefreshRules.winding(p)
            }
            rotate(angle) {
                val topLeft = Offset(center.x - r, center.y - r)
                drawArc(color, -90f, sweep, useCenter = false, topLeft = topLeft, size = Size(r * 2, r * 2), style = Stroke(stroke, cap = StrokeCap.Round))
                if (!spinning) {
                    // Arrowhead at the end of the arc, pointing along it.
                    val end = (-90f + sweep) * PI.toFloat() / 180f
                    val tip = Offset(center.x + r * cos(end), center.y + r * sin(end))
                    val head = stroke * 2.2f
                    val along = Offset(-sin(end), cos(end))
                    val out = Offset(cos(end), sin(end))
                    val path = Path().apply {
                        moveTo(tip.x + along.x * head, tip.y + along.y * head)
                        lineTo(tip.x - out.x * head, tip.y - out.y * head)
                        lineTo(tip.x + out.x * head, tip.y + out.y * head)
                        close()
                    }
                    drawPath(path, color)
                }
            }
        }
    }
}

private const val QUICK_REFRESH_MS = 600L

/** Pull maths, apart for tests. */
object PullRefreshRules {
    val MAX = 80.dp
    val BADGE = 40.dp

    /** Share of [MAX] to reach before letting go refreshes. */
    const val THRESHOLD = 0.8f

    /** Where the badge rests while the refresh runs. */
    const val REST = 0.7f

    /** The badge follows the finger less and less, never past [max]. */
    fun shown(raw: Float, max: Float): Float = if (raw <= 0f) 0f else max * (1f - exp(-raw / max))

    /** Finger travel that puts the badge at [shown] (inverse of [shown]). */
    fun rawFor(shown: Float, max: Float): Float = if (shown <= 0f) 0f else -max * ln(1f - (shown / max).coerceAtMost(0.999f))

    /** Arc length of the arrow at pull [progress] (0..1 of the threshold), degrees. */
    fun sweep(progress: Float): Float = 30f + 250f * progress.coerceIn(0f, 1f)

    /** How far the arrow has turned at [progress]. */
    fun winding(progress: Float): Float = 200f * progress.coerceIn(0f, 1f)
}
