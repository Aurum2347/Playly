package com.playly.player.ui.player

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIconButton
import kotlinx.coroutines.launch

/**
 * Previous / next with a nudge: on a tap the icon jumps a few dp the way the track goes and
 * springs back. Reduced motion: a plain icon button.
 */
@Composable
internal fun NudgeIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    direction: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 24.dp,
    size: Dp = PlaylyTheme.spacing.minTouch,
    tint: Color = PlaylyTheme.colors.textPrimary,
) {
    val motion = PlaylyTheme.motion
    val scope = rememberCoroutineScope()
    val nudge = remember { Animatable(0f) }
    val distance = with(LocalDensity.current) { NUDGE.toPx() }
    PlaylyIconButton(
        icon,
        contentDescription,
        {
            onClick()
            if (!motion.reduced) {
                scope.launch {
                    nudge.animateTo(direction * distance, motion.press())
                    nudge.animateTo(0f, motion.pop())
                }
            }
        },
        modifier = modifier.graphicsLayer { translationX = nudge.value },
        enabled = enabled,
        tint = tint,
        iconSize = iconSize,
        size = size,
    )
}

/**
 * A short "pop" each time [key] changes after the first composition (a mode switched, a track
 * changed): the element dips to [from] and springs back with a slight overshoot.
 */
@Composable
internal fun Modifier.popOnChange(key: Any?, from: Float = POP_FROM): Modifier {
    val motion = PlaylyTheme.motion
    val pop = remember { Animatable(1f) }
    val first = remember { FirstRun() }
    LaunchedEffect(key) {
        if (first.value) {
            first.value = false
            return@LaunchedEffect
        }
        if (motion.reduced) return@LaunchedEffect
        pop.snapTo(from)
        pop.animateTo(1f, motion.pop())
    }
    return graphicsLayer {
        scaleX = pop.value
        scaleY = pop.value
    }
}

private class FirstRun {
    var value = true
}

private val NUDGE = 5.dp
private const val POP_FROM = 0.8f
