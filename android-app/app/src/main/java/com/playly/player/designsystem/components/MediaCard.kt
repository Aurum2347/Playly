package com.playly.player.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.artwork.Artwork
import com.playly.player.designsystem.PlaylyTheme

/**
 * Card for horizontal shelves (Home): square cover, title, one caption line.
 * The whole card is one touch target; [isActive] marks the current track like [MediaRow] does.
 * [onLongClick] opens the item's menu (also offered to TalkBack as [longClickLabel]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    artwork: Artwork? = null,
    @DrawableRes placeholderIcon: Int = R.drawable.ic_music_note,
    isActive: Boolean = false,
    width: Dp = CARD_WIDTH,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    /** Draws the square picture instead of [artwork] (a playlist's cover); gets its size. */
    cover: (@Composable (Dp) -> Unit)? = null,
) {
    val colors = PlaylyTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, PlaylyTheme.motion.press(), label = "cardScale")
    val nowPlaying = stringResource(R.string.playback_now_playing)
    Column(
        modifier = modifier
            .width(width + PADDING * 2)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(PlaylyTheme.shapes.card)
            .combinedClickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, role = Role.Button, onLongClick = onLongClick, onLongClickLabel = longClickLabel, onClick = onClick)
            .semantics(mergeDescendants = true) {
                if (isActive) stateDescription = nowPlaying
                if (onLongClick != null && longClickLabel != null) {
                    customActions = listOf(CustomAccessibilityAction(longClickLabel) { onLongClick(); true })
                }
            }
            .padding(PADDING),
    ) {
        if (cover != null) {
            cover(width)
        } else {
            TrackArtwork(
                artwork = artwork,
                size = width,
                placeholderIcon = placeholderIcon,
                shape = PlaylyTheme.shapes.small,
                iconSize = 40.dp,
            )
        }
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
        Text(
            title,
            style = if (isActive) PlaylyTheme.typography.label.copy(fontWeight = FontWeight.SemiBold) else PlaylyTheme.typography.label,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = PlaylyTheme.typography.caption, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val CARD_WIDTH = 140.dp
private val PADDING = 4.dp
