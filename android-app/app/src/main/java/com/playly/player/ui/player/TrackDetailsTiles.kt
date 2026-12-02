package com.playly.player.ui.player

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.library.TrackDetailsFormat
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.appear
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyIconButton

/** One tile of the details card: a label, its value (null shows a dash) and an optional note. */
internal data class DetailTile(@DrawableRes val icon: Int, val label: String, val value: String?, val note: String? = null)

/**
 * Tiles in rows of equal width. The column count follows the width and the font size, so large
 * text wraps to fewer, wider tiles; a short last row stretches across. Tiles rise in one after
 * another, starting at [firstIndex] in the card's stagger (none with reduced motion).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailTileGrid(tiles: List<DetailTile>, minTileWidth: Dp, maxColumns: Int, firstIndex: Int) {
    val gap = PlaylyTheme.spacing.xs
    val motion = PlaylyTheme.motion
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minWidth = minTileWidth * fontScale.coerceIn(1f, MAX_TILE_SCALE)
        val columns = ((maxWidth + gap) / (minWidth + gap)).toInt().coerceIn(1, maxColumns.coerceAtMost(tiles.size).coerceAtLeast(1))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = columns,
        ) {
            tiles.forEachIndexed { index, tile ->
                DetailTileView(
                    tile,
                    Modifier
                        .weight(1f)
                        .fillMaxRowHeight()
                        .appear(motion, delayMs = (firstIndex + index) * STAGGER_MS),
                )
            }
        }
    }
}

@Composable
private fun DetailTileView(tile: DetailTile, modifier: Modifier) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    val shape = PlaylyTheme.shapes.card
    val unknown = stringResource(R.string.details_unknown)
    // TalkBack reads "Bitrate: 320 kbps, average" as one item; a dash is read as "unknown".
    val spoken = buildString {
        append(tile.label).append(": ").append(tile.value ?: unknown)
        tile.note?.let { append(", ").append(it) }
    }
    Column(
        modifier
            .clip(shape)
            .background(colors.elementStrong)
            .border(1.dp, colors.borderSoft, shape)
            .padding(horizontal = spacing.sm, vertical = spacing.sm)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlaylyIcon(tile.icon, contentDescription = null, tint = colors.accent, size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text(tile.label, style = PlaylyTheme.typography.caption, color = colors.textMuted, maxLines = 2)
        }
        Text(
            TrackDetailsFormat.orDash(tile.value),
            style = PlaylyTheme.typography.sectionTitle,
            color = if (tile.value == null) colors.textFaint else colors.textPrimary,
        )
        tile.note?.let { Text(it, style = PlaylyTheme.typography.caption, color = colors.textSecondary) }
    }
}

/** Small heading above a group of tiles. */
@Composable
internal fun DetailsSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = PlaylyTheme.typography.overline,
        color = PlaylyTheme.colors.textMuted,
        modifier = modifier
            .padding(top = PlaylyTheme.spacing.lg, bottom = PlaylyTheme.spacing.xs)
            .semantics { heading() },
    )
}

/** The file's path, selectable, with a copy button. */
@Composable
internal fun DetailsPathCard(path: String, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    val spacing = PlaylyTheme.spacing
    val shape = PlaylyTheme.shapes.card
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.element)
            .border(1.dp, colors.borderSoft, shape)
            .padding(start = spacing.sm, top = spacing.xs, bottom = spacing.xs, end = spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylyIcon(R.drawable.ic_folder, contentDescription = null, tint = colors.textMuted, size = 20.dp)
        Spacer(Modifier.width(spacing.sm))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
            Text(stringResource(R.string.details_path), style = PlaylyTheme.typography.caption, color = colors.textMuted)
            SelectionContainer {
                Text(path, style = PlaylyTheme.typography.subtitle, color = colors.textSecondary)
            }
        }
        PlaylyIconButton(R.drawable.ic_copy, stringResource(R.string.details_copy_path), onClick = onCopy, tint = colors.accent, iconSize = 20.dp)
    }
}

internal const val STAGGER_MS = 40

/** Tiles grow with the font up to this factor, then wrap instead. */
private const val MAX_TILE_SCALE = 2f
