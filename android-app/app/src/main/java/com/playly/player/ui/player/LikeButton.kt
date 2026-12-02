package com.playly.player.ui.player

import com.playly.player.designsystem.components.riseCount
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.playly.player.R
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIconButton

/**
 * Favourite toggle with the desktop "like pop": the heart fills in red and bounces
 * 1 → 1.3 → 1 when it is switched on. No bounce on first show or with reduced motion.
 */
@Composable
fun LikeButton(liked: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val pop = remember { Animatable(1f) }
    val seen = remember { LikeSeen(liked) }
    LaunchedEffect(liked) {
        if (liked && !seen.value && !motion.reduced) {
            pop.animateTo(POP_SCALE, tween(PlaylyMotion.DURATION_SHORT, easing = PlaylyMotion.Standard))
            pop.animateTo(1f, tween(PlaylyMotion.DURATION_MEDIUM, easing = PlaylyMotion.Overshoot))
        }
        seen.value = liked
    }
    val haptics = LocalHapticFeedback.current
    val tint by animateColorAsState(if (liked) colors.like else colors.textSecondary, motion.tint(), label = "likeTint")
    PlaylyIconButton(
        if (liked) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
        stringResource(if (liked) R.string.favorite_remove else R.string.favorite_add),
        {
            haptics.performHapticFeedback(if (liked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            onToggle()
        },
        modifier = modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
        tint = tint,
        playOn = riseCount(liked),
    )
}

private class LikeSeen(var value: Boolean)

private const val POP_SCALE = 1.3f
