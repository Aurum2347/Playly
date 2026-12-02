package com.playly.player.ui.screens.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.core.ErrorLog
import com.playly.player.core.SearchText
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.db.TrackListItem
import com.playly.player.data.library.LibraryContent
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.search.SearchHistory
import com.playly.player.playback.PlaybackController
import com.playly.player.playback.PlaybackSource
import com.playly.player.ui.container
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SearchUiState {
    /** Empty query over a library that has tracks. */
    data object Idle : SearchUiState
    /** The library has nothing to search yet (no access, not scanned or empty). */
    data object LibraryNotReady : SearchUiState
    /** A scan is running, so results may be incomplete or missing. */
    data object Indexing : SearchUiState
    data class NoResults(val query: String) : SearchUiState
    data class Results(
        val query: String,
        val tracks: List<TrackListItem>,
        val playlists: List<PlaylistCard>,
    ) : SearchUiState {
        val isEmpty: Boolean get() = tracks.isEmpty() && playlists.isEmpty()
    }
    data object Error : SearchUiState
}

/** Local-only search: Unicode/Cyrillic aware, debounced, newest query wins. */
class SearchViewModel(
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val playback: PlaybackController,
    private val searchHistory: SearchHistory,
) : ViewModel() {
    /** The field's text and cursor; [query] is its text. */
    var input by mutableStateOf(TextFieldValue(""))
        private set

    val query: String get() = input.text

    fun onFieldChange(value: TextFieldValue) {
        input = value
    }

    /** Puts [text] in the field with the cursor at its end (a picked history entry, "Clear"). */
    fun setQuery(text: String) {
        input = TextFieldValue(text, TextRange(text.length))
    }

    /** Id of the current track, to mark its row. */
    val nowPlayingId: StateFlow<Long?> = playback.state
        .map { it.nowPlaying?.trackId }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playback.state.value.nowPlaying?.trackId)

    /** Recent searches, newest first, shown before anything is typed. */
    val history: StateFlow<List<String>> = searchHistory.queries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Keeps the current query in the history (the user searched or opened a result). */
    fun rememberQuery(text: String) {
        if (text.isNotBlank()) viewModelScope.launch { searchHistory.add(text) }
    }

    fun forget(item: String) {
        viewModelScope.launch { searchHistory.remove(item) }
    }

    /** Plays the found tracks as the queue (spec section 8: the result set is the context). */
    fun play(results: SearchUiState.Results, index: Int) {
        rememberQuery(results.query)
        playback.playTracks(results.tracks.map { it.id }, index, source = PlaybackSource(PlaybackSource.Kind.Search, results.query))
    }

    private val retryTick = MutableStateFlow(0)

    /** After an error: runs the same search again. */
    fun retry() = retryTick.update { it + 1 }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val state: StateFlow<SearchUiState> = retryTick
        .flatMapLatest {
            combine(
                snapshotFlow { input.text.trim() }
                    .debounce { if (it.isEmpty()) 0L else DEBOUNCE_MS }
                    .distinctUntilChanged(),
                library.snapshot.map { LibraryContent.from(it) }.distinctUntilChanged(),
                playlists.cards,
                ::Triple,
            )
                .mapLatest { (text, content, cards) -> resolve(text, content, cards) }
                .catch { error ->
                    ErrorLog.e("PlaylySearch", "Search failed", error)
                    emit(SearchUiState.Error)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState.Idle)

    private suspend fun resolve(text: String, content: LibraryContent, cards: List<PlaylistCard>): SearchUiState {
        if (text.isEmpty()) {
            return when (content) {
                is LibraryContent.Tracks -> SearchUiState.Idle
                LibraryContent.Scanning -> SearchUiState.Indexing
                else -> SearchUiState.LibraryNotReady
            }
        }
        val key = SearchText.normalize(text)
        val results = SearchUiState.Results(
            query = text,
            tracks = library.searchTracks(text).map { it.toListItem() },
            playlists = cards.filter { SearchText.normalize(it.name).contains(key) },
        )
        return when {
            !results.isEmpty -> results
            content == LibraryContent.Scanning -> SearchUiState.Indexing
            content !is LibraryContent.Tracks -> SearchUiState.LibraryNotReady
            else -> SearchUiState.NoResults(text)
        }
    }

    companion object {
        const val DEBOUNCE_MS = 250L
        val Factory = viewModelFactory {
            initializer { SearchViewModel(container.library, container.playlists, container.playback, container.searchHistory) }
        }
    }
}

/** The list-row columns of a found track, so results share the library's track rows. */
private fun TrackEntity.toListItem() = TrackListItem(
    id = id,
    uri = uri,
    mediaStoreId = mediaStoreId,
    albumId = albumId,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    dateModified = dateModified,
    dateAdded = dateAdded,
    trackNumber = trackNumber,
    discNumber = discNumber,
)
