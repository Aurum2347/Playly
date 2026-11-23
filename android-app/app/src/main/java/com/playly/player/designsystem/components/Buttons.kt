package com.playly.player.designsystem.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme

@Composable
fun PlaylyIcon(
    @DrawableRes icon: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = PlaylyTheme.colors.textPrimary,
    size: Dp = 24.dp,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}

/** Icon-only action with a 48dp touch target. */
@Composable
fun PlaylyIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = PlaylyTheme.colors.textPrimary,
    iconSize: Dp = 24.dp,
    size: Dp = PlaylyTheme.spacing.minTouch,
) {
    val colors = PlaylyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) ICON_PRESS_SCALE else 1f,
        animationSpec = PlaylyTheme.motion.press(),
        label = "iconScale",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(PlaylyTheme.shapes.pill)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        PlaylyIcon(icon, contentDescription, tint = if (enabled) tint else colors.textFaint, size = iconSize)
    }
}

enum class PlaylyButtonStyle { Primary, Secondary, Text, Danger }

/** Pill button. Shrinks slightly while pressed unless motion is reduced. */
@Composable
fun PlaylyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PlaylyButtonStyle = PlaylyButtonStyle.Primary,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    val colors = PlaylyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = PlaylyTheme.motion.press(),
        label = "buttonScale",
    )
    val (container, content) = when (style) {
        PlaylyButtonStyle.Primary -> colors.accent to colors.onAccent
        PlaylyButtonStyle.Secondary -> colors.elementStrong to colors.textPrimary
        PlaylyButtonStyle.Text -> Color.Transparent to colors.textSecondary
        PlaylyButtonStyle.Danger -> colors.danger.copy(alpha = 0.12f) to colors.danger
    }
    val shape = PlaylyTheme.shapes.medium
    // Desktop .btn: a faint top shine and a hairline border on the quiet styles.
    val outline = when {
        style == PlaylyButtonStyle.Text -> null
        style == PlaylyButtonStyle.Danger -> colors.danger.copy(alpha = 0.2f)
        style == PlaylyButtonStyle.Secondary || !enabled -> colors.border
        else -> null
    }
    Row(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .defaultMinSize(minHeight = PlaylyTheme.spacing.minTouch)
            .clip(shape)
            .background(if (enabled) container else colors.element)
            .then(if (style != PlaylyButtonStyle.Text) Modifier.background(ButtonShine) else Modifier)
            .then(if (outline != null) Modifier.border(1.dp, outline, shape) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = PlaylyTheme.spacing.lg, vertical = PlaylyTheme.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) content else colors.textFaint
        if (icon != null) PlaylyIcon(icon, contentDescription = null, tint = tint, size = 20.dp)
        Text(text = text, style = PlaylyTheme.typography.button, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Round accent play / pause button (desktop: accent circle, overshoot on press). The icon
 * swaps with a small scale-and-fade, so the state change is felt but never delays the tap.
 */
@Composable
fun PlaylyPlayButton(
    showPlay: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    iconSize: Dp = size * 0.42f,
    contentDescription: String? = null,
) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) PLAY_PRESS_SCALE else 1f,
        animationSpec = if (pressed) motion.press() else motion.pop(),
        label = "playScale",
    )
    val label = contentDescription
        ?: androidx.compose.ui.res.stringResource(if (showPlay) R.string.player_play else R.string.player_pause)
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(PlaylyTheme.shapes.pill)
            .background(colors.accent)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics { this.contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = showPlay,
            transitionSpec = {
                (fadeIn(motion.fade()) + scaleIn(motion.pop(), initialScale = 0.6f)) togetherWith
                    (fadeOut(motion.fade()) + scaleOut(motion.exit(), targetScale = 0.6f))
            },
            label = "playIcon",
        ) { play ->
            PlaylyIcon(if (play) R.drawable.ic_play else R.drawable.ic_pause, contentDescription = null, tint = colors.onAccent, size = iconSize)
        }
    }
}

private const val ICON_PRESS_SCALE = 0.9f
private const val PLAY_PRESS_SCALE = 0.93f
private val ButtonShine = Brush.verticalGradient(0f to Color(0x0BFFFFFF), 0.7f to Color.Transparent)

/** The Playly brand mark (same artwork as the desktop and launcher icons). Decorative by default. */
@Composable
fun PlaylyLogo(modifier: Modifier = Modifier, size: Dp = 32.dp, contentDescription: String? = null) {
    Image(
        painter = painterResource(R.drawable.playly_logo),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
    )
}
