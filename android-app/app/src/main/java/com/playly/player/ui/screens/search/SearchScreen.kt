package com.playly.player.ui.screens.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.EmptyState
import com.playly.player.designsystem.components.ErrorState
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.PlaylistRow
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTextField
import com.playly.player.designsystem.components.SectionHeader
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.player.rememberListOrigin
import com.playly.player.ui.screens.library.trackItems
import com.playly.player.ui.tracksSummaryLabel

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    viewModel: SearchViewModel = viewModel(factory = SearchViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val nowPlayingId by viewModel.nowPlayingId.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val launcher = LocalPlayerLauncher.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Scrolling the results by hand puts the keyboard away, so the whole list is visible.
    val hideKeyboardOnScroll = remember(keyboard) { hideKeyboardOnDrag(keyboard) }
    Column(Modifier.fillMaxSize().imePadding()) {
        SearchBar(
            value = viewModel.input,
            onValueChange = viewModel::onFieldChange,
            onClear = { viewModel.setQuery("") },
            onBack = onBack,
            onSearch = {
                viewModel.rememberQuery(viewModel.query)
                keyboard?.hide()
            },
        )
        Box(Modifier.weight(1f).nestedScroll(hideKeyboardOnScroll)) {
            when (val current = state) {
                SearchUiState.Idle -> if (history.isEmpty()) {
                    EmptyState(
                        icon = R.drawable.ic_search,
                        title = stringResource(R.string.search_idle_title),
                        message = stringResource(R.string.search_idle_message),
                    )
                } else {
                    SearchHistoryList(history, onPick = viewModel::setQuery, onRemove = viewModel::forget)
                }
                SearchUiState.LibraryNotReady -> EmptyState(
                    icon = R.drawable.ic_library,
                    title = stringResource(R.string.search_not_ready_title),
                    message = stringResource(R.string.search_not_ready_message),
                )
                SearchUiState.Indexing -> LoadingState(stringResource(R.string.search_indexing))
                is SearchUiState.NoResults -> EmptyState(
                    icon = R.drawable.ic_search,
                    title = stringResource(R.string.search_no_results_title),
                    message = stringResource(R.string.search_no_results_message, current.query),
                )
                SearchUiState.Error -> ErrorState(
                    title = stringResource(R.string.state_error_title),
                    message = stringResource(R.string.search_error),
                    onRetry = viewModel::retry,
                )
                is SearchUiState.Results -> SearchResults(
                    current,
                    nowPlayingId,
                    onOpenPlaylist = { id -> viewModel.rememberQuery(current.query); onOpenPlaylist(id) },
                ) { index, origin ->
                    viewModel.play(current, index)
                    launcher.trackStarted(origin)
                }
            }
        }
    }
}

/** Back button and the query field, focused on arrival: the user explicitly opened search (spec §8). */
@Composable
private fun SearchBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = PlaylyTheme.spacing.xxs, end = PlaylyTheme.spacing.page, top = PlaylyTheme.spacing.xs, bottom = PlaylyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylyIconButton(R.drawable.ic_back, stringResource(R.string.action_back), onBack)
        PlaylyTextField(
            value = value,
            onValueChange = onValueChange,
            label = stringResource(R.string.search_hint),
            modifier = Modifier.weight(1f),
            leadingIcon = R.drawable.ic_search,
            imeAction = ImeAction.Search,
            onImeAction = onSearch,
            focusRequester = focus,
            onClear = onClear,
        )
    }
}

private fun hideKeyboardOnDrag(keyboard: SoftwareKeyboardController?) = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y != 0f) keyboard?.hide()
        return Offset.Zero
    }
}

/**
 * Grouped results. A track plays within the found tracks; a playlist opens its page. "All"
 * shows a few tracks and a "Show all" row that switches to the "Tracks" chip.
 */
@Composable
private fun SearchResults(
    results: SearchUiState.Results,
    nowPlayingId: Long?,
    onOpenPlaylist: (Long) -> Unit,
    onPlay: (Int, Offset?) -> Unit,
) {
    val listState = rememberLazyListState()
    val origins = rememberListOrigin(listState)
    var filter by rememberSaveable { mutableStateOf(ResultFilter.All) }
    val available = remember(results) {
        ResultFilter.entries.filter { f ->
            when (f) {
                ResultFilter.All -> true
                ResultFilter.Tracks -> results.tracks.isNotEmpty()
                ResultFilter.Playlists -> results.playlists.isNotEmpty()
            }
        }
    }
    val shown = if (filter in available) filter else ResultFilter.All
    fun visible(f: ResultFilter) = shown == ResultFilter.All || shown == f
    val hasMultipleSections = available.size > 2 // Includes the "All" filter.
    val shortened = hasMultipleSections && shown == ResultFilter.All && results.tracks.size > ALL_TRACKS
    val tracks = if (shortened) results.tracks.take(ALL_TRACKS) else results.tracks
    // A new chip starts its list from the top.
    LaunchedEffect(shown) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize().then(origins.modifier),
        state = listState,
        contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.md),
    ) {
        if (hasMultipleSections) {
            item(key = "filters", contentType = "filters") { FilterChips(available, shown) { filter = it } }
        }
        if (visible(ResultFilter.Tracks) && tracks.isNotEmpty()) {
            item(key = "tracks-header", contentType = "header") { SectionHeader(stringResource(R.string.search_section_tracks)) }
            trackItems(tracks, nowPlayingId) { index, key -> onPlay(index, origins.of(key)) }
            if (shortened) {
                item(key = "tracks-all", contentType = "showAll") {
                    ShowAllRow(stringResource(R.string.search_show_all_tracks, results.tracks.size)) { filter = ResultFilter.Tracks }
                }
            }
        }
        if (visible(ResultFilter.Playlists) && results.playlists.isNotEmpty()) {
            item(key = "playlists-header", contentType = "header") { SectionHeader(stringResource(R.string.search_section_playlists)) }
            items(results.playlists, key = { "p${it.id}" }, contentType = { "playlist" }) { card ->
                PlaylistRow(
                    name = card.name,
                    subtitle = tracksSummaryLabel(card.summary.trackCount, card.summary.totalDurationMs),
                    covers = card.covers,
                    coverUri = card.coverUri,
                    onClick = { onOpenPlaylist(card.id) },
                )
            }
        }
    }
}
