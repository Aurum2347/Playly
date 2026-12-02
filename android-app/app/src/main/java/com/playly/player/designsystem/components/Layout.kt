package com.playly.player.designsystem.components

import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import com.playly.player.designsystem.entrance
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme

/**
 * Page header: optional back button, title, trailing actions. Handles the status bar inset.
 * [scrolled]: the content below has moved under the bar, so a hairline fades in to separate them.
 */
@Composable
fun PlaylyTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    /** A smaller title that may wrap to two lines: for a bar crowded with actions (selection). */
    compactTitle: Boolean = false,
    scrolled: Boolean = false,
) {
    val divider = PlaylyTheme.colors.borderFaint
    val hairline = PlaylyTheme.spacing.hairline
    val dividerAlpha by animateFloatAsState(if (scrolled) 1f else 0f, PlaylyTheme.motion.fade(), label = "topBarDivider")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                if (dividerAlpha > 0f) {
                    val y = size.height - hairline.toPx() / 2
                    drawLine(divider.copy(alpha = divider.alpha * dividerAlpha), Offset(0f, y), Offset(size.width, y), hairline.toPx())
                }
            }
            .windowInsetsPadding(WindowInsets.statusBars)
            .defaultMinSize(minHeight = PlaylyTheme.spacing.topBarHeight)
            .padding(start = if (onBack != null) PlaylyTheme.spacing.xxs else PlaylyTheme.spacing.page, end = PlaylyTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            PlaylyIconButton(R.drawable.ic_back, stringResource(R.string.action_back), onBack)
            Spacer(Modifier.width(PlaylyTheme.spacing.xxs))
        }
        if (leading != null) {
            leading()
            Spacer(Modifier.width(if (compactTitle) PlaylyTheme.spacing.xxs else PlaylyTheme.spacing.sm))
        }
        // A title that comes and goes (a big header scrolled away) fades and rises in.
        val motion = PlaylyTheme.motion
        AnimatedContent(
            targetState = title,
            transitionSpec = {
                (fadeIn(motion.fade()) + slideInVertically(motion.enter()) { it / 3 }) togetherWith fadeOut(motion.fade())
            },
            modifier = Modifier.weight(1f),
            label = "topBarTitle",
        ) { shown ->
            Text(
                text = shown,
                style = when {
                    compactTitle -> PlaylyTheme.typography.sectionTitle
                    onBack != null -> PlaylyTheme.typography.sectionTitle
                    else -> PlaylyTheme.typography.pageTitle
                },
                color = PlaylyTheme.colors.textPrimary,
                maxLines = if (compactTitle) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        actions()
    }
}

/** A small round "Play" for a top bar, shown once the page's big header (and its Play) scrolled away. */
@Composable
fun TopBarPlay(visible: Boolean, label: String, onClick: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(PlaylyTheme.motion.fade()) + scaleIn(PlaylyTheme.motion.pop(), initialScale = 0.6f),
        exit = fadeOut(PlaylyTheme.motion.fade()) + scaleOut(PlaylyTheme.motion.exit(), targetScale = 0.6f),
    ) {
        PlaylyPlayButton(showPlay = true, onClick = onClick, size = 40.dp, contentDescription = label, modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.xxs))
    }
}

/** Small capitals above a group (desktop 11/700 uppercase labels). */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title.uppercase(),
        style = PlaylyTheme.typography.overline,
        color = PlaylyTheme.colors.textFaint,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = PlaylyTheme.spacing.page, end = PlaylyTheme.spacing.page, top = PlaylyTheme.spacing.xl, bottom = PlaylyTheme.spacing.xs)
            .semantics { heading() },
    )
}

/** Grouped block of rows on a card (desktop settings card: panel, soft border, radius 14). */
@Composable
fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .entrance()
            .padding(horizontal = PlaylyTheme.spacing.page)
            .fillMaxWidth()
            .clip(PlaylyTheme.shapes.card)
            .background(PlaylyTheme.colors.surface)
            .border(PlaylyTheme.spacing.hairline, PlaylyTheme.colors.borderSoft, PlaylyTheme.shapes.card),
    ) { content() }
}

@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = PlaylyTheme.spacing.settingsRow)
            .then(if (onClick != null) Modifier.clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.md),
    ) {
        if (icon != null) PlaylyIcon(icon, contentDescription = null, tint = PlaylyTheme.colors.textSecondary, interaction = interaction)
        Column(Modifier.weight(1f)) {
            Text(title, style = PlaylyTheme.typography.title, color = PlaylyTheme.colors.textPrimary)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = PlaylyTheme.typography.subtitle, color = PlaylyTheme.colors.textMuted)
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val colors = PlaylyTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = PlaylyTheme.spacing.settingsRow)
            // toggleable (not clickable) so TalkBack announces the on/off state.
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = PlaylyTheme.typography.title, color = colors.textPrimary)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = PlaylyTheme.typography.subtitle, color = colors.textMuted)
            }
        }
        // The row handles clicks so the whole line is one accessible switch.
        PlaylySwitch(checked)
    }
}

@Composable
fun RowDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(start = PlaylyTheme.spacing.md)
            .fillMaxWidth()
            .height(PlaylyTheme.spacing.hairline)
            .background(PlaylyTheme.colors.borderFaint),
    )
}

/** Square placeholder used wherever artwork is missing. */
@Composable
fun ArtworkPlaceholder(
    modifier: Modifier = Modifier,
    size: Dp = PlaylyTheme.spacing.listArt,
    @DrawableRes icon: Int = R.drawable.ic_music_note,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(PlaylyTheme.shapes.xs)
            .background(PlaylyTheme.colors.surfaceRaised)
            .border(PlaylyTheme.spacing.hairline, PlaylyTheme.colors.borderSoft, PlaylyTheme.shapes.xs),
        contentAlignment = Alignment.Center,
    ) {
        PlaylyIcon(icon, contentDescription = null, tint = PlaylyTheme.colors.textFaint)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dangerous: Boolean = false,
) {
    PlaylyDialog(
        title = title,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        dangerous = dangerous,
    ) { DialogText(message) }
}
