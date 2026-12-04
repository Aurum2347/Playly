package com.playly.player.designsystem.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import com.playly.player.designsystem.entrance
import com.playly.player.designsystem.pressScale
import androidx.compose.foundation.layout.size
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.playly.player.R
import com.playly.player.data.artwork.Artwork
import com.playly.player.designsystem.PlaylyTheme

/**
 * List row: artwork, title, subtitle, optional trailing text. Long text is ellipsised.
 * [onClick] makes the whole row one touch target; [isActive] marks the current track with the
 * "selected" surface and an accent bar (no glow) and tells TalkBack "Now playing". [onMore] adds a "⋮" button; a long
 * press opens the same menu (spec §8, §12). [dimmed] is for files that cannot be played now.
 * [leading] / [trailing] hold extra controls such as a drag handle or a remove button.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    @DrawableRes placeholderIcon: Int = R.drawable.ic_music_note,
    artwork: Artwork? = null,
    isActive: Boolean = false,
    dimmed: Boolean = false,
    onClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    moreDescription: String? = null,
    /** Replaces the long press (by default it opens the [onMore] menu), e.g. "start selecting". */
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    accessibilityActions: List<CustomAccessibilityAction> = emptyList(),
    /** Draws the cover slot itself (e.g. LikedCover) instead of [artwork]. */
    art: (@Composable (Modifier) -> Unit)? = null,
    /** Bouncing bars over the cover of the current track (off for non-track rows). */
    showNowPlaying: Boolean = true,
    /** Hold and move drags the row ([RowReorder]); hold and let go still does the long press. */
    reorder: RowReorder? = null,
    /**
     * Non-null while the list is selecting: the row is a check box for TalkBack (role, checked
     * state, "selected" / "not selected") and a ticked row gets a light accent wash.
     */
    selected: Boolean? = null,
) {
    val colors = PlaylyTheme.colors
    val listStyle = PlaylyTheme.listStyle
    val motion = PlaylyTheme.motion
    val background by animateColorAsState(
        targetValue = when {
            selected == true -> colors.accent.copy(alpha = SELECTED_WASH)
            isActive -> colors.selected
            else -> Color.Transparent
        },
        animationSpec = motion.press(),
        label = "rowActive",
    )
    // Desktop "playing" marker: a short accent bar on the left edge that grows in.
    val bar by animateFloatAsState(if (isActive) 1f else 0f, motion.pop(), label = "rowBar")
    val accent = colors.accent
    val nowPlaying = stringResource(R.string.playback_now_playing)
    val moreLabel = moreDescription ?: stringResource(R.string.player_track_menu)
    val longPress = onLongClick ?: onMore
    val interaction = remember { MutableInteractionSource() }
    val longLabel = if (onLongClick != null) longClickLabel else moreLabel
    val clickRole = if (selected != null) Role.Checkbox else Role.Button
    val selectedState = if (selected != null) {
        stringResource(if (selected) R.string.selection_state_on else R.string.selection_state_off)
    } else {
        null
    }
    val clicks = when {
        reorder != null && onClick != null -> Modifier
            .clickable(interaction, LocalIndication.current, role = clickRole, onClick = onClick)
            .semantics { if (longPress != null) onLongClick(longLabel) { longPress(); true } }
            .holdToReorder(reorder, longPress)
        onClick != null && longPress != null -> Modifier.combinedClickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            role = clickRole,
            onLongClick = longPress,
            onLongClickLabel = longLabel,
            onClick = onClick,
        )
        onClick != null -> Modifier.clickable(interaction, LocalIndication.current, role = clickRole, onClick = onClick)
        else -> Modifier
    }
    val hasEndControls = onMore != null || trailing != null
    Row(
        modifier = modifier
            .entrance()
            .pressScale(interaction)
            .fillMaxWidth()
            .padding(horizontal = ROW_INSET)
            .defaultMinSize(minHeight = listStyle.rowMinHeight)
            .clip(PlaylyTheme.shapes.small)
            .drawBehind {
                drawRect(background)
                if (bar > 0f) {
                    val width = BAR_WIDTH.toPx()
                    val height = size.height * BAR_HEIGHT * bar
                    drawRoundRect(
                        accent,
                        // The bar marks the start edge: the right one in RTL.
                        topLeft = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f, (size.height - height) / 2),
                        size = Size(width, height),
                        cornerRadius = CornerRadius(width / 2),
                    )
                }
            }
            .then(clicks)
            .semantics(mergeDescendants = true) {
                when {
                    selected != null -> {
                        role = Role.Checkbox
                        toggleableState = ToggleableState(selected)
                        semanticsSelected = selected
                        stateDescription = listOfNotNull(nowPlaying.takeIf { isActive }, selectedState).joinToString(", ")
                    }
                    isActive -> stateDescription = nowPlaying
                }
                val more = if (onMore != null) listOf(CustomAccessibilityAction(moreLabel) { onMore(); true }) else emptyList()
                if (more.isNotEmpty() || accessibilityActions.isNotEmpty()) customActions = more + accessibilityActions
            }
            .padding(
                start = if (leading != null) PlaylyTheme.spacing.xxs else PlaylyTheme.spacing.sm,
                end = if (hasEndControls) 0.dp else PlaylyTheme.spacing.sm,
                top = listStyle.verticalPadding,
                bottom = listStyle.verticalPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        leading?.invoke(this)
        val faded = if (dimmed) Modifier.alpha(DIMMED_ALPHA) else Modifier
        // "Covers in lists" off: the icon only, no image is decoded (big libraries scroll lighter).
        Box(contentAlignment = Alignment.Center) {
            if (art != null) {
                art(faded.size(listStyle.artSize))
            } else if (artwork != null && listStyle.showArtwork) {
                TrackArtwork(artwork, modifier = faded, size = listStyle.artSize, placeholderIcon = placeholderIcon)
            } else {
                ArtworkPlaceholder(modifier = faded, size = listStyle.artSize, icon = placeholderIcon)
            }
            if (isActive && showNowPlaying) NowPlayingBars(listStyle.artSize)
        }
        Column(Modifier.weight(1f).then(faded)) {
            Text(
                title,
                style = if (isActive) PlaylyTheme.typography.title.copy(fontWeight = FontWeight.SemiBold) else PlaylyTheme.typography.title,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailingText != null) {
            Text(trailingText, style = PlaylyTheme.typography.caption, color = colors.textMuted, modifier = faded)
        }
        trailing?.invoke(this)
        if (onMore != null) {
            PlaylyIconButton(R.drawable.ic_more_vert, moreLabel, onMore, tint = colors.textMuted)
        }
    }
}

private const val DIMMED_ALPHA = 0.45f

/** Rows sit inside the page margin with rounded highlights, like the desktop list. */
private val ROW_INSET = 8.dp
private val BAR_WIDTH = 3.dp
private const val SELECTED_WASH = 0.12f
private const val BAR_HEIGHT = 0.42f
