package com.playly.player.ui.screens.favorites

import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.HeroHeader
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.data.favorites.FavoriteSort
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.EmptyState
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.ui.actions.SelectionTopBar
import com.playly.player.ui.actions.rememberTrackSelection
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.rememberListOrigin
import com.playly.player.ui.screens.library.SortButton
import com.playly.player.ui.screens.library.trackItems
import com.playly.player.ui.tracksSummaryLabel

/**
 * Favourites (stage 8.1): opened from the Playlists tab. "N tracks · length", play / shuffle,
 * order and selection; the track menu removes a track from here (with "Undo").
 */
@Composable
fun FavoritesScreen(onBack: () -> Unit, viewModel: FavoritesViewModel = viewModel(factory = FavoritesViewModel.Factory)) {
    val page by viewModel.page.collectAsStateWithLifecycle()
    val nowPlayingId by viewModel.nowPlayingId.collectAsStateWithLifecycle()
    val launcher = LocalPlayerLauncher.current
    val selection = rememberTrackSelection()
    val listState = rememberLazyListState()
    val origins = rememberListOrigin(listState)
    val headerGone by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val current = page

    Column(Modifier.fillMaxSize()) {
        if (current != null && selection.isActive) {
            SelectionTopBar(selection, current.tracks)
        } else {
            PlaylyTopBar(title = if (headerGone) stringResource(R.string.favorites_title) else "", onBack = onBack)
        }
        when {
            current == null -> LoadingState(stringResource(R.string.state_loading_library))
            current.tracks.isEmpty() -> EmptyState(
                icon = R.drawable.ic_favorite_border,
                title = stringResource(R.string.favorites_empty_title),
                message = stringResource(R.string.favorites_empty_message),
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().then(origins.modifier),
                contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.md),
            ) {
                item(key = "header", contentType = "header") {
                    FavoritesHeader(
                        page = current,
                        onPlay = { shuffle ->
                            viewModel.playAll(current.tracks, shuffle)
                            launcher.trackStarted(origins.of("header"))
                        },
                        onSort = viewModel::setSort,
                        onSelect = selection::start,
                    )
                }
                trackItems(current.tracks, nowPlayingId, selection) { index, key ->
                    viewModel.play(current.tracks, index)
                    launcher.trackStarted(origins.of(key))
                }
            }
        }
    }
}

@Composable
private fun FavoritesHeader(page: FavoritesPage, onPlay: (shuffle: Boolean) -> Unit, onSort: (FavoriteSort) -> Unit, onSelect: () -> Unit) {
    val colors = PlaylyTheme.colors
    Column(Modifier.fillMaxWidth()) {
        HeroHeader(
            title = stringResource(R.string.favorites_title),
            tintFrom = null,
            fallbackTint = colors.like,
            art = { size ->
                Box(
                    Modifier
                        .size(size)
                        .clip(PlaylyTheme.shapes.medium)
                        .background(Brush.linearGradient(listOf(colors.like, colors.like.copy(alpha = 0.35f), colors.element))),
                    contentAlignment = Alignment.Center,
                ) { PlaylyIcon(R.drawable.ic_favorite, contentDescription = null, tint = Color.White, size = size * 0.36f) }
            },
            onPlay = { onPlay(false) },
            playLabel = stringResource(R.string.action_play_all),
            meta = tracksSummaryLabel(page.tracks.size, page.totalDurationMs),
            actions = {
                PlaylyIconButton(R.drawable.ic_shuffle, stringResource(R.string.action_shuffle_all), { onPlay(true) }, tint = colors.textSecondary)
                PlaylyIconButton(R.drawable.ic_select, stringResource(R.string.action_select), onSelect, tint = colors.textSecondary)
            },
        )
        Row(Modifier.fillMaxWidth().padding(end = PlaylyTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            SortButton(FavoriteSort.entries, page.sort, { it.label }, onSort)
        }
    }
}

private val FavoriteSort.label: Int
    get() = when (this) {
        FavoriteSort.Added -> R.string.sort_favorite_added
        FavoriteSort.Title -> R.string.sort_title
        FavoriteSort.Artist -> R.string.sort_artist
        FavoriteSort.Album -> R.string.sort_album
        FavoriteSort.Duration -> R.string.sort_duration
    }
