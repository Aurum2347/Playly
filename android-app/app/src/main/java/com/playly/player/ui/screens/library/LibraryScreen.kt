package com.playly.player.ui.screens.library

import com.playly.player.designsystem.components.initialOf
import com.playly.player.designsystem.components.FastScrollBox
import com.playly.player.designsystem.components.SheetAction
import com.playly.player.designsystem.components.PlaylySheet
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.data.db.TrackListItem
import com.playly.player.data.library.LibraryContent
import com.playly.player.data.library.TrackSort
import com.playly.player.data.library.scan.ScanProgress
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyPullRefresh
import com.playly.player.designsystem.components.EmptyState
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTextField
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.ui.CollectMessages
import com.playly.player.ui.importing.AddTracksChooser
import com.playly.player.ui.actions.SelectionTopBar
import com.playly.player.ui.actions.TrackSelection
import com.playly.player.ui.actions.rememberTrackSelection
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.rememberListOrigin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Library tab (spec §6): every track, with a count, a sort, a filter and its own empty state.
 * The list keeps its scroll position across pages and rotation; tracks can be selected in bulk.
 */
@Composable
fun LibraryScreen(
    onOpenSettings: () -> Unit,
    onOpenDuplicates: () -> Unit,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
    browse: BrowseViewModel = viewModel(factory = BrowseViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selection = rememberTrackSelection()
    CollectMessages(viewModel.messages)
    val tracks = browse.tracks.collectAsStateWithLifecycle().value

    var menuOpen by rememberSaveable { mutableStateOf(false) }
    // 2.2 S2c: one "Add" for a folder, files or a .playly pack (the chooser stays composed for its pickers).
    var addOpen by rememberSaveable { mutableStateOf(false) }
    val openAdd = { addOpen = true }
    AddTracksChooser(addOpen, onDismiss = { addOpen = false }, onFolderPicked = { viewModel.addSource(it) })
    if (menuOpen) {
        val hasTracks = (state as? LibraryUiState.Ready)?.content is LibraryContent.Tracks
        PlaylySheet(onDismiss = { menuOpen = false }) { close ->
            Spacer(Modifier.height(PlaylyTheme.spacing.xs))
            SheetAction(R.drawable.ic_refresh, stringResource(R.string.action_rescan), onClick = { close(viewModel::rescan) })
            if (hasTracks) {
                SheetAction(R.drawable.ic_duplicates, stringResource(R.string.action_find_duplicates), onClick = { close(onOpenDuplicates) })
            }
            SheetAction(R.drawable.ic_settings, stringResource(R.string.action_settings), onClick = { close(onOpenSettings) })
            Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        if (selection.isActive && tracks != null) {
            SelectionTopBar(selection, tracks.items)
        } else {
            PlaylyTopBar(
                title = stringResource(R.string.nav_library),
                actions = {
                    // Always in reach (the header's "Add" scrolls away): the same folder / files / pack chooser.
                    PlaylyIconButton(R.drawable.ic_add, stringResource(R.string.action_add_tracks), openAdd)
                    // One "⋮" instead of three icons: rarely used tools stay out of the way.
                    PlaylyIconButton(R.drawable.ic_more_vert, stringResource(R.string.library_menu), { menuOpen = true })
                },
            )
        }
        LibraryStateContent(
            state = state,
            onRetry = viewModel::retry,
            onRescan = viewModel::rescan,
            onFolderPicked = { viewModel.addSource(it) },
            onAddTracks = openAdd,
        ) { content ->
            LibraryTracks(content, tracks, selection, viewModel, browse, openAdd)
        }
    }
}

@Composable
private fun LibraryTracks(
    content: LibraryContent.Tracks,
    tracks: TabList<TrackListItem>?,
    selection: TrackSelection,
    viewModel: LibraryViewModel,
    browse: BrowseViewModel,
    onAdd: () -> Unit,
) {
    val progress by viewModel.scanProgress.collectAsStateWithLifecycle()
    val nowPlayingId by viewModel.nowPlayingId.collectAsStateWithLifecycle()
    val sorts by browse.sorts.collectAsStateWithLifecycle()
    val query by browse.query.collectAsStateWithLifecycle()
    val tracksState = rememberLazyListState()
    when (tracks) {
        null -> LoadingState(stringResource(R.string.state_loading_library))
        else -> AllTracksList(content, tracks, query, progress, sorts?.trackSort, nowPlayingId, selection, tracksState, viewModel, browse, onAdd)
    }
}

/**
 * Filter field, header, then every (matching) track. The field is the list's first item, so it
 * scrolls away with the list and short (landscape) windows keep their height for the tracks; it
 * stays in place while typing, even with no match. The list state is remembered through the navigation back
 * stack, so the position survives tab switches, the player and rotation.
 */
@Composable
private fun AllTracksList(
    content: LibraryContent.Tracks,
    tracks: TabList<TrackListItem>,
    query: String,
    progress: ScanProgress?,
    sort: TrackSort?,
    nowPlayingId: Long?,
    selection: TrackSelection,
    listState: LazyListState,
    viewModel: LibraryViewModel,
    browse: BrowseViewModel,
    onAdd: () -> Unit,
) {
    val list = tracks.items
    val origins = rememberListOrigin(listState)
    val launcher = LocalPlayerLauncher.current
    val scope = rememberCoroutineScope()
    val labels = rememberTrackRowLabels()
    val noMatch = list.isEmpty() && tracks.query.isNotEmpty()
    // Index 0 is the filter, 1 the header; the bubble follows the current sort where it is alphabetical.
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    // Pull down at the top = "Refresh library" from the menu (the toast tells what changed).
    PlaylyPullRefresh(refreshing, viewModel::rescan, Modifier.fillMaxSize(), stringResource(R.string.library_refreshing)) {
    FastScrollBox(listState, Modifier.fillMaxSize(), label = { i ->
        list.getOrNull(i - FIRST_TRACK_INDEX)?.let { t ->
            when (sort) {
                TrackSort.Artist -> initialOf(t.artist)
                TrackSort.Album -> initialOf(t.album)
                TrackSort.Title, null -> initialOf(t.title)
                else -> null
            }
        }
    }) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().then(origins.modifier),
        contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.md),
    ) {
        item(key = FILTER_KEY, contentType = "filter") {
            PlaylyTextField(
                value = query,
                onValueChange = { browse.setQuery(it) },
                label = stringResource(R.string.library_filter_tracks),
                leadingIcon = R.drawable.ic_search,
                onClear = { browse.setQuery("") },
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
            )
        }
        if (noMatch) {
            item(key = NO_MATCH_KEY, contentType = "empty") {
                NoMatch(tracks.query, Modifier.fillParentMaxHeight(NO_MATCH_HEIGHT))
            }
            return@LazyColumn
        }
        item(key = HEADER_KEY, contentType = "header") {
            TrackListHeader(
                content = content,
                progress = progress,
                sort = sort,
                summary = if (tracks.query.isEmpty()) null else stringResource(R.string.library_filter_found, list.size, tracks.total),
                onSort = { option ->
                    scope.revealHeader(listState, headerIndex = HEADER_INDEX)
                    browse.setTrackSort(option)
                },
                onPlayAll = {
                    viewModel.playAll(list, shuffle = false)
                    launcher.trackStarted(origins.of(HEADER_KEY))
                },
                onShuffleAll = {
                    viewModel.playAll(list, shuffle = true)
                    launcher.trackStarted(origins.of(HEADER_KEY))
                },
                onAdd = onAdd,
            )
        }
        trackItems(list, nowPlayingId, selection, labels) { index, key ->
            viewModel.play(list, index)
            launcher.trackStarted(origins.of(key))
        }
    }
    }
    }
}

@Composable
private fun NoMatch(query: String, modifier: Modifier = Modifier) = EmptyState(
    modifier = modifier,
    icon = R.drawable.ic_search,
    title = stringResource(R.string.search_no_results_title),
    message = stringResource(R.string.library_filter_no_match, query),
)

/** A new sort starts at the top of the list (the header stays where the user can see it). */
internal fun CoroutineScope.revealHeader(listState: LazyListState, headerIndex: Int) {
    if (listState.firstVisibleItemIndex > headerIndex) launch { listState.scrollToItem(headerIndex) }
}

internal const val HEADER_KEY = "tracks-header"
private const val FILTER_KEY = "tracks-filter"
private const val NO_MATCH_KEY = "tracks-no-match"
private const val HEADER_INDEX = 1
private const val FIRST_TRACK_INDEX = 2
/** Share of the list height "no match" takes under the field, so it sits centred below it. */
private const val NO_MATCH_HEIGHT = 0.8f
