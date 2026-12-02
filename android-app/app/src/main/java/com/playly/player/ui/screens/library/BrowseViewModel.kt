package com.playly.player.ui.screens.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.data.db.TrackListItem
import com.playly.player.data.library.TrackSort
import com.playly.player.data.library.browse.LibraryBrowser
import com.playly.player.data.library.sortedFor
import com.playly.player.data.settings.AppSettings
import com.playly.player.data.settings.SettingsRepository
import com.playly.player.ui.container
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the list shows after its filter, and how many there are without it. */
data class TabList<T>(val items: List<T>, val total: Int, val query: String)

/**
 * Filter and sort of the Library's track list, computed off the main thread only while it is on
 * screen; the filter survives process death.
 */
class BrowseViewModel(
    private val savedState: SavedStateHandle,
    browser: LibraryBrowser,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val index = browser.index
    private val prefs: Flow<AppSettings> = settings.settings

    val query: StateFlow<String> = savedState.getStateFlow(KEY_QUERY, "")

    fun setQuery(value: String) {
        savedState[KEY_QUERY] = value
    }

    /** Null until settings load. */
    val sorts: StateFlow<AppSettings?> = prefs.map<_, AppSettings?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val tracks: StateFlow<TabList<TrackListItem>?> = combine(
        index,
        prefs.map { it.trackSort }.distinctUntilChanged(),
        query,
    ) { idx, sort, q -> TabList(idx.filterTracks(idx.tracks.sortedFor(sort), q), idx.tracks.size, q.trim()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setTrackSort(sort: TrackSort) {
        viewModelScope.launch { settings.setTrackSort(sort) }
    }

    companion object {
        private const val KEY_QUERY = "library.query.Tracks"
        val Factory = viewModelFactory {
            initializer { BrowseViewModel(createSavedStateHandle(), container.browser, container.settings) }
        }
    }
}
