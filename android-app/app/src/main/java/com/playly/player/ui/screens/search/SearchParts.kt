package com.playly.player.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyChip
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.SectionHeader

/** Which part of the results is shown; "All" shows a few of each. */
internal enum class ResultFilter(val label: Int) {
    All(R.string.search_filter_all),
    Tracks(R.string.search_section_tracks),
    Playlists(R.string.search_section_playlists),
}

/** How many tracks "All" lists before the "Tracks" chip shows the rest. */
internal const val ALL_TRACKS = 6

@Composable
internal fun FilterChips(filters: List<ResultFilter>, current: ResultFilter, onSelect: (ResultFilter) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PlaylyTheme.spacing.page)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) {
        filters.forEach { filter ->
            PlaylyChip(stringResource(filter.label), selected = filter == current, onClick = { onSelect(filter) })
        }
    }
}

/** "Show all (N)" under a shortened section. */
@Composable
internal fun ShowAllRow(label: String, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = PlaylyTheme.spacing.minTouch)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = PlaylyTheme.spacing.page),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = PlaylyTheme.typography.label, color = colors.textSecondary, modifier = Modifier.weight(1f))
        PlaylyIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.textMuted, size = 20.dp)
    }
}

/**
 * Before typing: the recent searches, newest first. A tap searches again; the cross removes just
 * that one, and the rest slide up to close the gap.
 */
@Composable
internal fun SearchHistoryList(history: List<String>, onPick: (String) -> Unit, onRemove: (String) -> Unit) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.md)) {
        item(key = "title", contentType = "title") { SectionHeader(stringResource(R.string.search_history_title)) }
        items(history, key = { it }, contentType = { "query" }) { item ->
            Row(
                Modifier
                    .animateItem(
                        fadeInSpec = motion.fade(),
                        placementSpec = motion.expand(),
                        fadeOutSpec = motion.fade(),
                    )
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(item) }
                    .padding(start = PlaylyTheme.spacing.page, end = PlaylyTheme.spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylyIcon(R.drawable.ic_search, contentDescription = null, tint = colors.textMuted, size = 20.dp)
                Text(
                    item,
                    style = PlaylyTheme.typography.body,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = PlaylyTheme.spacing.md),
                )
                PlaylyIconButton(
                    R.drawable.ic_close,
                    stringResource(R.string.search_history_remove, item),
                    { onRemove(item) },
                    tint = colors.textMuted,
                )
            }
        }
    }
}
