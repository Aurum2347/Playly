package com.playly.player.ui.screens.playlists

import com.playly.player.core.ErrorLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.data.artwork.Artwork
import com.playly.player.data.backup.BackupRepository
import com.playly.player.data.artwork.artwork
import com.playly.player.data.favorites.FavoritesRepository
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.playlists.PlaylistsOrder
import com.playly.player.data.settings.SettingsRepository
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import com.playly.player.playback.PlaybackController
import com.playly.player.ui.UiMessageBus
import com.playly.player.ui.container
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class FavoritesCard(val count: Int = 0, val totalDurationMs: Long = 0, val cover: Artwork? = null)

sealed interface PlaylistsUiState {
    data object Loading : PlaylistsUiState
    data object Error : PlaylistsUiState
    data class Ready(val playlists: List<PlaylistCard>) : PlaylistsUiState
}

/** The Playlists tab: every playlist with its cover, recently changed first. */
class PlaylistsViewModel(
    playlists: PlaylistRepository,
    favorites: FavoritesRepository,
    playback: PlaybackController,
    bus: UiMessageBus,
    backup: BackupRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val repository = playlists

    /** Order of the tab (2.1). */
    val order: StateFlow<PlaylistsOrder> = settings.settings
        .map { it.playlistsOrder }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaylistsOrder.Recent)

    /** The "Favourites" row above the playlists: count, length and the newest favourite's cover. */
    val favoritesCard: StateFlow<FavoritesCard> = favorites.tracks
        .map { rows ->
            FavoritesCard(rows.size, rows.sumOf { it.track.durationMs }, rows.maxByOrNull { it.addedAt }?.track?.artwork())
        }
        .catch { error ->
            ErrorLog.e("PlaylyPlaylists", "Favourites summary failed", error)
            emit(FavoritesCard())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavoritesCard())

    private val retryTick = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<PlaylistsUiState> = retryTick
        .flatMapLatest {
            combine(playlists.cards, order) { cards, order -> PlaylistsOrder.apply(cards, order) }
                .map<_, PlaylistsUiState> { PlaylistsUiState.Ready(it) }
                .catch { error ->
                    ErrorLog.e("PlaylyPlaylists", "Playlists failed", error)
                    emit(PlaylistsUiState.Error)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistsUiState.Loading)

    val commands = PlaylistCommands(playlists, playback, backup, viewModelScope, bus::send)

    fun retry() = retryTick.update { it + 1 }

    fun setOrder(order: PlaylistsOrder) {
        viewModelScope.launch { settings.setPlaylistsOrder(order) }
    }

    /** Drops [id] at [toIndex] of the tab's own order (dragging happens only in that order). */
    fun move(id: Long, toIndex: Int) {
        viewModelScope.launch {
            runCatching { repository.movePlaylist(id, toIndex) }
                .onFailure { ErrorLog.e("PlaylyPlaylists", "Move failed", it) }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { PlaylistsViewModel(container.playlists, container.favorites, container.playback, container.messages, container.backup, container.settings) }
        }
    }
}
