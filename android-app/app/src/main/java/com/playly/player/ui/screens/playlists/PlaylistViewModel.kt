package com.playly.player.ui.screens.playlists

import com.playly.player.data.artwork.CoverStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.toRoute
import com.playly.player.R
import com.playly.player.data.backup.BackupRepository
import com.playly.player.data.db.PLAYLIST_COVER_CANDIDATES
import com.playly.player.data.db.PlaylistSummary
import com.playly.player.data.db.PlaylistTrackRow
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.playlists.PlaylistRules
import com.playly.player.data.playlists.PlaylistSort
import com.playly.player.playback.PlaybackController
import com.playly.player.ui.UiAction
import com.playly.player.ui.UiMessage
import com.playly.player.ui.UiMessageBus
import com.playly.player.ui.container
import com.playly.player.ui.navigation.PlaylistRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A playlist page: its card (for the menu and dialogs), rows in the chosen order, the order. */
data class PlaylistPage(
    val card: PlaylistCard,
    val rows: List<PlaylistTrackRow>,
    val sort: PlaylistSort,
    val unavailable: Int,
)

sealed interface PlaylistPageState {
    data object Loading : PlaylistPageState
    /** Deleted (here or elsewhere) while the page was open. */
    data object Missing : PlaylistPageState
    data class Ready(val page: PlaylistPage) : PlaylistPageState
}

class PlaylistViewModel(
    val playlistId: Long,
    private val playlists: PlaylistRepository,
    private val playback: PlaybackController,
    private val bus: UiMessageBus,
    backup: BackupRepository,
    covers: CoverStore,
    private val banners: com.playly.player.data.playlists.PlaylistBannerStore,
) : ViewModel() {
    val state: StateFlow<PlaylistPageState> = combine(playlists.playlist(playlistId), playlists.tracks(playlistId)) { playlist, rows ->
        if (playlist == null) return@combine PlaylistPageState.Missing
        val sort = PlaylistSort.fromCode(playlist.sortOrder)
        val available = rows.filter { it.isAvailable }
        val summary = PlaylistSummary(playlist, rows.size, rows.sumOf { it.track.durationMs })
        val covers = PlaylistRules.coverArtworks(available.take(PLAYLIST_COVER_CANDIDATES).map { it.track })
        PlaylistPageState.Ready(PlaylistPage(PlaylistCard(summary, covers), PlaylistRules.sorted(rows, sort), sort, rows.size - available.size))
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistPageState.Loading)

    val commands = PlaylistCommands(playlists, playback, backup, viewModelScope, bus::send, covers)

    val nowPlayingId: StateFlow<Long?> = playback.state
        .map { it.nowPlaying?.trackId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playback.state.value.nowPlaying?.trackId)

    /** A tap on a row: the playlist's playable tracks, as shown, from that row. */
    fun play(rows: List<PlaylistTrackRow>, row: PlaylistTrackRow, name: String) {
        if (!row.isAvailable) {
            viewModelScope.launch { bus.send(UiMessage(R.string.playback_nothing_playable)) }
            return
        }
        val playable = rows.filter { it.isAvailable }
        val index = playable.indexOfFirst { it.entryId == row.entryId }
        if (index < 0) return
        playback.playTracks(playable.map { it.track.id }, index, source = PlaylistCommands.source(name))
    }

    /** 2.1 stage 8: the picture across the top of the page. */
    val banner: StateFlow<com.playly.player.data.playlists.PlaylistBanner?> = banners.banner(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun bannerFile(banner: com.playly.player.data.playlists.PlaylistBanner): java.io.File = banners.fileOf(banner)

    /** Copies the picked picture; [onReady] gets the new file name for the editor's draft. */
    fun importBanner(uri: android.net.Uri, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val name = banners.import(uri)
            if (name == null) bus.send(UiMessage(R.string.message_wallpaper_invalid)) else onReady(name)
        }
    }

    fun saveBanner(banner: com.playly.player.data.playlists.PlaylistBanner) {
        viewModelScope.launch { banners.set(playlistId, banner) }
    }

    fun removeBanner() {
        viewModelScope.launch { banners.set(playlistId, null) }
    }

    /** The editor closed without saving: pictures imported for it go. */
    fun discardBannerDraft() {
        viewModelScope.launch { banners.prune() }
    }

    private var deletedHere = false

    /** Delete from this page: the page then closes without a "not found" note. */
    fun delete(name: String) {
        deletedHere = true
        commands.delete(playlistId, name)
    }

    /** The playlist vanished while open (deleted elsewhere, or a stale link). */
    fun onMissing() {
        if (!deletedHere) viewModelScope.launch { bus.send(UiMessage(R.string.playlist_not_found)) }
    }

    fun setSort(sort: PlaylistSort) {
        viewModelScope.launch { playlists.setSort(playlistId, sort) }
    }

    /** "Delete" in edit mode: the ticked entries leave the playlist (the files stay), with "Undo". */
    fun remove(entryIds: Collection<Long>, name: String) {
        if (entryIds.isEmpty()) return
        viewModelScope.launch {
            val removed = playlists.remove(playlistId, entryIds)
            if (removed.count == 0) return@launch
            bus.send(
                UiMessage(
                    R.string.playlist_message_removed,
                    listOf(name),
                    action = UiAction(R.string.action_undo) { viewModelScope.launch { playlists.restore(removed) } },
                ),
            )
        }
    }

    /** Drag and drop (or TalkBack "move up/down") in the user's own order. */
    fun move(entryId: Long, toIndex: Int) {
        viewModelScope.launch { playlists.move(playlistId, entryId, toIndex) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val route = createSavedStateHandle().toRoute<PlaylistRoute>()
                PlaylistViewModel(route.id, container.playlists, container.playback, container.messages, container.backup, container.covers, container.banners)
            }
        }
    }
}
