package com.playly.player.ui.screens.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.library.browse.CollectionKind
import com.playly.player.data.library.browse.TrackGroup
import com.playly.player.designsystem.PlaylyTheme

/** Which part of the results is shown; "All" shows a few of each. */
internal enum class ResultFilter(val label: Int) {
    All(R.string.search_filter_all),
    Tracks(R.string.search_section_tracks),
    Albums(R.string.search_section_albums),
    Artists(R.string.search_section_artists),
    Playlists(R.string.search_section_playlists),
}

/** How many tracks "All" lists before the "Tracks" chip shows the rest. */
internal const val ALL_TRACKS = 6

@Composable
internal fun FilterChips(filters: List<ResultFilter>, current: ResultFilter, onSelect: (ResultFilter) -> Unit) {
    val colors = PlaylyTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) {
        filters.forEach { filter ->
            val selected = filter == current
            val fill by animateColorAsState(if (selected) colors.accent else colors.surfaceRaised, PlaylyTheme.motion.standard(), label = "chipFill")
            val ink by animateColorAsState(if (selected) colors.onAccent else colors.textSecondary, PlaylyTheme.motion.standard(), label = "chipInk")
            Text(
                stringResource(filter.label),
                style = PlaylyTheme.typography.label,
                color = ink,
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .clip(PlaylyTheme.shapes.pill)
                    .background(fill)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(filter) })
                    .padding(horizontal = PlaylyTheme.spacing.md, vertical = 8.dp),
            )
        }
    }
}

/** Before typing: big coloured tiles of genres (or artists) to wander into, like a store's "Browse". */
@Composable
internal fun BrowseGrid(groups: List<TrackGroup>, onOpen: (CollectionKind, String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        item(key = "title", span = { GridItemSpan(maxLineSpan) }, contentType = "title") {
            Text(
                stringResource(R.string.search_browse),
                style = PlaylyTheme.typography.sectionTitle,
                color = PlaylyTheme.colors.textPrimary,
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.xxs, vertical = PlaylyTheme.spacing.xs).semantics { heading() },
            )
        }
        items(groups, key = { it.key }, contentType = { "tile" }) { group -> BrowseTile(group) { onOpen(group.kind, group.key) } }
    }
}

@Composable
private fun BrowseTile(group: TrackGroup, onClick: () -> Unit) {
    val name = group.name.orEmpty()
    val hue = remember(name) { TILE_COLORS[(name.hashCode() and Int.MAX_VALUE) % TILE_COLORS.size] }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, PlaylyTheme.motion.press(), label = "tileScale")
    val count = group.tracks.size
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(TILE_RATIO)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PlaylyTheme.shapes.card)
            .background(Brush.linearGradient(listOf(hue, hue.copy(alpha = 0.55f))))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(PlaylyTheme.spacing.sm),
    ) {
        Text(
            name,
            style = PlaylyTheme.typography.title,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Text(
            pluralStringResource(R.plurals.tracks_count, count, count),
            style = PlaylyTheme.typography.caption,
            color = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

private const val TILE_RATIO = 1.75f

/** Deep, desaturated tones that keep white text readable on the dark theme. */
private val TILE_COLORS = listOf(
    Color(0xFF8C3B5A), Color(0xFF3B5C8C), Color(0xFF2F7A62), Color(0xFF8A5A2B),
    Color(0xFF5B3F8F), Color(0xFF2D6E80), Color(0xFF7D3434), Color(0xFF4F6B2E),
)
