package com.playly.player.ui.screens.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.core.ErrorLog
import com.playly.player.data.artwork.artwork
import com.playly.player.data.favorites.FavoritesRepository
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.ui.container
import com.playly.player.ui.screens.playlists.FavoritesCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What Home shows besides "Recently played": all prepared off the main thread. */
@Immutable
data class HomeShelves(
    val favorites: FavoritesCard = FavoritesCard(),
    val trackCount: Int = 0,
    /** The user's playlists for the Home shelf, at most [HomeViewModel.SHELF_SIZE]. */
    val playlists: List<PlaylistCard> = emptyList(),
)

class HomeViewModel(
    library: LibraryRepository,
    favorites: FavoritesRepository,
    playlists: PlaylistRepository,
) : ViewModel() {
    private val favoritesCard = favorites.tracks.map { rows ->
        FavoritesCard(rows.size, rows.sumOf { it.track.durationMs }, rows.maxByOrNull { it.addedAt }?.track?.artwork())
    }

    val shelves: StateFlow<HomeShelves?> = combine(
        library.trackList,
        favoritesCard,
        playlists.cards,
    ) { tracks, favs, cards ->
        HomeShelves(
            favorites = favs,
            trackCount = tracks.size,
            playlists = cards.take(SHELF_SIZE),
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

        val Factory = viewModelFactory {
            initializer { HomeViewModel(container.library, container.favorites, container.playlists) }
        }
    }
}
