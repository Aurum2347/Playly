package com.playly.player.ui.screens.playlists

import com.playly.player.designsystem.components.HeroHeader
import com.playly.player.designsystem.components.PlaylyIconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.playlists.PlaylistSort
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylistCover
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.ui.screens.library.SortButton
import com.playly.player.designsystem.components.HeaderAction
import com.playly.player.designsystem.components.HeaderActions
import com.playly.player.ui.tracksSummaryLabel

/**
 * Big cover on the cover's colour, name, "N tracks · length · unavailable: K", description, then
 * shuffle / add tracks / the sort and a round "Play".
 */
@Composable
internal fun PlaylistHeader(
    page: PlaylistPage,
    banner: Pair<com.playly.player.data.playlists.PlaylistBanner, java.io.File>? = null,
    onPlay: (shuffle: Boolean) -> Unit,
    onAddTracks: () -> Unit,
    onSort: (PlaylistSort) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState? = null,
) {
    val colors = PlaylyTheme.colors
    val summary = page.card.summary
    val playable = page.rows.size > page.unavailable
    val count = tracksSummaryLabel(summary.trackCount, summary.totalDurationMs)
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth()) {
    if (banner != null) PlaylistBannerBackground(banner.first, banner.second)
    Column(Modifier.fillMaxWidth()) {
        HeroHeader(
            title = page.card.name,
            listState = listState,
            tintFrom = page.card.covers.firstOrNull(),
            art = { size -> PlaylistCover(page.card.covers, page.card.coverUri, size = size, shape = PlaylyTheme.shapes.medium) },
            onPlay = if (playable) ({ onPlay(false) }) else null,
            playLabel = stringResource(R.string.action_play_all),
            meta = if (page.unavailable > 0) {
                stringResource(R.string.summary_separator, count, stringResource(R.string.playlist_unavailable_count, page.unavailable))
            } else {
                count
            },
            description = summary.playlist.description,
            actions = {
                val shuffle = stringResource(R.string.action_shuffle_all)
                val add = stringResource(R.string.action_add_short)
                HeaderActions(
                    listOfNotNull(
                        if (playable) HeaderAction(R.drawable.ic_shuffle, shuffle) { onPlay(true) } else null,
                        HeaderAction(R.drawable.ic_add, add, onAddTracks),
                    ),
                ) {
                    // The order sits in the action row, not on a line of its own.
                    if (page.rows.size > 1) SortButton(PlaylistSort.entries, page.sort, { it.label }, onSort)
                }
            },
        )
    }
    }
}

/** Shown under the header while the playlist has no tracks, with the way to fill it. */
@Composable
internal fun PlaylistEmptyNote(onAddTracks: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PlaylyTheme.spacing.xxl, vertical = PlaylyTheme.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.playlist_empty_title),
            style = PlaylyTheme.typography.title,
            color = PlaylyTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
        Text(
            stringResource(R.string.playlist_empty_message),
            style = PlaylyTheme.typography.subtitle,
            color = PlaylyTheme.colors.textMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(PlaylyTheme.spacing.lg))
        PlaylyButton(stringResource(R.string.action_add_tracks), onAddTracks, icon = R.drawable.ic_add)
    }
}

val PlaylistSort.label: Int
    get() = when (this) {
        PlaylistSort.Manual -> R.string.sort_manual
        PlaylistSort.Title -> R.string.sort_title
        PlaylistSort.Artist -> R.string.sort_artist
        PlaylistSort.Album -> R.string.sort_album
        PlaylistSort.DateAdded -> R.string.sort_recently_added
        PlaylistSort.Duration -> R.string.sort_duration
    }

