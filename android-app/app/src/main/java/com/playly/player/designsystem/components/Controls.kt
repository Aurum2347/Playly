package com.playly.player.designsystem.components

import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import com.playly.player.designsystem.popIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.accentIsGradient
import com.playly.player.designsystem.accentPaint

/**
 * Desktop switch (42×24 track, 18 knob): accent track when on, the knob slides with a small
 * overshoot. Purely visual: the row around it owns the click and the TalkBack state.
 */
@Composable
fun PlaylySwitch(checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val position by animateFloatAsState(if (checked) 1f else 0f, motion.pop(), label = "switchKnob")
    val trackColor by animateColorAsState(if (checked) colors.accent else colors.track, motion.tint(), label = "switchTrack")
    val knobColor by animateColorAsState(if (checked) colors.onAccent else colors.textMuted, motion.tint(), label = "switchKnobColor")
    // 2.1: with a gradient accent the "on" track fades in as the gradient over the plain track.
    val gradient = colors.accentIsGradient
    val onAmount by animateFloatAsState(if (checked && gradient) 1f else 0f, motion.tint(), label = "switchGradient")
    val paint = colors.accentPaint
    Box(
        modifier
            .size(width = SWITCH_WIDTH, height = SWITCH_HEIGHT)
            .drawBehind {
                val alpha = if (enabled) 1f else 0.4f
                if (gradient) {
                    drawRoundRect(colors.track.copy(alpha = colors.track.alpha * alpha), cornerRadius = CornerRadius(size.height / 2))
                    if (onAmount > 0f) drawRoundRect(paint, alpha = onAmount * alpha, cornerRadius = CornerRadius(size.height / 2))
                } else {
                    drawRoundRect(trackColor.copy(alpha = trackColor.alpha * alpha), cornerRadius = CornerRadius(size.height / 2))
                }
                val inset = 3.dp.toPx()
                val radius = size.height / 2 - inset
                val start = inset + radius
                val end = size.width - inset - radius
                // RTL: "on" sits at the start edge, so the knob travels right to left (as Android's switch).
                val travel = if (layoutDirection == LayoutDirection.Rtl) 1f - position else position
                drawCircle(knobColor.copy(alpha = alpha), radius, Offset(start + (end - start) * travel, size.height / 2))
            },
    )
}

/** Filter / choice chip (desktop: 30px pill, active = accent fill). The touch target is 48dp high. */
@Composable
fun PlaylyChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: Int? = null,
) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val container by animateColorAsState(if (selected) colors.accent else colors.elementStrong, motion.tint(), label = "chipFill")
    val content by animateColorAsState(if (selected) colors.onAccent else colors.textSecondary, motion.tint(), label = "chipText")
    Box(
        modifier
            .heightIn(min = PlaylyTheme.spacing.minTouch)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .height(CHIP_HEIGHT)
                .clip(PlaylyTheme.shapes.pill)
                .background(container)
                .then(if (selected) Modifier else Modifier.border(1.dp, colors.borderSoft, PlaylyTheme.shapes.pill))
                .padding(horizontal = PlaylyTheme.spacing.sm + 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) PlaylyIcon(leadingIcon, contentDescription = null, tint = content, size = 16.dp)
            Text(label, style = PlaylyTheme.typography.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Grey placeholder block for content that is still loading. A slow shimmer runs unless motion
 * is reduced; it only redraws (no recomposition per frame).
 */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, width: Dp? = null, height: Dp = 12.dp) {
    val colors = PlaylyTheme.colors
    val reduced = PlaylyTheme.motion.reduced
    val shimmer = if (reduced) {
        null
    } else {
        rememberInfiniteTransition(label = "skeleton").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(SHIMMER_MS, easing = PlaylyMotion.SineInOut), RepeatMode.Restart),
            label = "skeletonShift",
        )
    }
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .clip(PlaylyTheme.shapes.xs)
            .drawBehind {
                drawRect(colors.surfaceRaised)
                val t = shimmer?.value ?: return@drawBehind
                val x = -size.width + 3 * size.width * t
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, colors.elementStrong, Color.Transparent), startX = x, endX = x + size.width))
            },
    )
}

/** A track-row-shaped skeleton (cover and two text lines) for lists that are loading. */
@Composable
fun SkeletonRow(modifier: Modifier = Modifier) {
    val style = PlaylyTheme.listStyle
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = style.rowMinHeight)
            .padding(horizontal = PlaylyTheme.spacing.page),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        SkeletonBlock(width = style.artSize, height = style.artSize)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SkeletonBlock(Modifier.fillMaxWidth(0.6f), height = 12.dp)
            SkeletonBlock(Modifier.fillMaxWidth(0.35f), height = 10.dp)
        }
    }
}

/**
 * Playly dialog (desktop modal: panel gradient, radius 16, title 18/700, buttons on the right).
 * [content] goes between the title and the buttons; [confirmEnabled] guards forms.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaylyDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dangerous: Boolean = false,
    confirmEnabled: Boolean = true,
    dismissLabel: String = stringResource(R.string.action_cancel),
    content: @Composable () -> Unit,
) {
    val colors = PlaylyTheme.colors
    PlaylyDialogFrame(onDismissRequest = onDismiss) {
            Text(title, style = PlaylyTheme.typography.sectionTitle, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(PlaylyTheme.spacing.sm))
            content()
            Spacer(Modifier.height(PlaylyTheme.spacing.xl))
            // Long labels (de, fi, ru...) wrap the buttons onto a second line instead of squeezing one.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
            ) {
                PlaylyButton(dismissLabel, onDismiss, style = PlaylyButtonStyle.Text)
                PlaylyButton(
                    confirmLabel,
                    onConfirm,
                    style = if (dangerous) PlaylyButtonStyle.Danger else PlaylyButtonStyle.Primary,
                    enabled = confirmEnabled,
                )
            }
    }
}

/**
 * The Playly dialog panel without fixed content (2.1 fix stage 2): for dialogs whose buttons or
 * body change while they are open (a running move). [properties] can keep it open on Back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylyDialogFrame(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = PlaylyTheme.colors
    BasicAlertDialog(onDismissRequest = onDismissRequest, properties = properties) {
        Column(
            Modifier
                // Grows in from a little smaller as it fades in (the window itself only fades).
                .popIn(PlaylyTheme.motion, from = DIALOG_FROM_SCALE)
                .widthIn(max = DIALOG_MAX_WIDTH)
                .fillMaxWidth()
                .clip(PlaylyTheme.shapes.large)
                .background(Brush.linearGradient(listOf(colors.surfaceRaised, colors.surface)))
                .border(1.dp, colors.border, PlaylyTheme.shapes.large)
                .padding(PlaylyTheme.spacing.xl),
            content = content,
        )
    }
}

/** Plain-text body for [PlaylyDialog]. */
@Composable
fun DialogText(text: String) {
    Text(text, style = PlaylyTheme.typography.body, color = PlaylyTheme.colors.textSecondary)
}

/** A full-width quiet row button used in lists of choices (e.g. "Create playlist"). */
@Composable
fun PlaylyListAction(icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .heightIn(min = 56.dp)
            .clip(PlaylyTheme.shapes.small)
            .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        Box(
            Modifier.size(PlaylyTheme.listStyle.artSize).clip(PlaylyTheme.shapes.xs).background(PlaylyTheme.colors.elementStrong),
            contentAlignment = Alignment.Center,
        ) { PlaylyIcon(icon, contentDescription = null, tint = PlaylyTheme.colors.textPrimary, size = 22.dp, interaction = interaction) }
        Text(label, style = PlaylyTheme.typography.title, color = PlaylyTheme.colors.textPrimary)
    }
}

private val SWITCH_WIDTH = 44.dp
private val SWITCH_HEIGHT = 26.dp
private val CHIP_HEIGHT = 34.dp
private val DIALOG_MAX_WIDTH = 420.dp
private const val SHIMMER_MS = 1400

private const val DIALOG_FROM_SCALE = 0.92f
