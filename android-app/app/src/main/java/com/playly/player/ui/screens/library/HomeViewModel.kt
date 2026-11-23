package com.playly.player.ui.screens.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.core.ErrorLog
import com.playly.player.data.artwork.artwork
import com.playly.player.data.db.TrackListItem
import com.playly.player.data.favorites.FavoritesRepository
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.library.browse.AlbumSort
import com.playly.player.data.library.browse.LibraryBrowser
import com.playly.player.data.library.browse.TrackGroup
import com.playly.player.data.library.browse.sortedFor
import com.playly.player.data.library.byFileAdded
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.ui.container
import com.playly.player.ui.screens.playlists.FavoritesCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What Home shows besides "Recently played": all prepared off the main thread. */
@Immutable
data class HomeShelves(
    val favorites: FavoritesCard = FavoritesCard(),
    val playlists: List<PlaylistCard> = emptyList(),
    /** Newest files first (see [byFileAdded]): a file copied in today is the first card. */
    val newTracks: List<TrackListItem> = emptyList(),
    val newAlbums: List<TrackGroup> = emptyList(),
    val trackCount: Int = 0,
)

class HomeViewModel(
    library: LibraryRepository,
    playlists: PlaylistRepository,
    favorites: FavoritesRepository,
    browser: LibraryBrowser,
) : ViewModel() {
    private val favoritesCard = favorites.tracks.map { rows ->
        FavoritesCard(rows.size, rows.sumOf { it.track.durationMs }, rows.maxByOrNull { it.addedAt }?.track?.artwork())
    }

    val shelves: StateFlow<HomeShelves?> = kotlinx.coroutines.flow.combine(
        library.trackList,
        browser.index,
        playlists.cards,
        favoritesCard,
    ) { tracks, index, cards, favs ->
        HomeShelves(
            favorites = favs,
            playlists = cards.take(QUICK_PLAYLISTS),
            newTracks = tracks.sortedWith(byFileAdded.reversed()).take(SHELF_SIZE),
            newAlbums = index.albums.filter { it.name != null }.sortedFor(AlbumSort.DateAdded).take(SHELF_SIZE),
            trackCount = tracks.size,
        )
    }
        .flowOn(Dispatchers.Default)
        .map<_, HomeShelves?> { it }
        .catch { error ->
            ErrorLog.e("PlaylyHome", "Home shelves failed", error)
            emit(HomeShelves())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    companion object {
        const val SHELF_SIZE = 15
        /** Quick tiles: favourites and shuffle, then up to four playlists (a 2×3 grid). */
        const val QUICK_PLAYLISTS = 4

        val Factory = viewModelFactory {
            initializer { HomeViewModel(container.library, container.playlists, container.favorites, container.browser) }
        }
    }
}
