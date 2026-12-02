package com.playly.player.ui.screens.playlists

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import com.playly.player.data.playlists.PlaylistRules
import com.playly.player.data.playlists.PlaylistsOrder
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.RowReorder
import com.playly.player.designsystem.components.rememberReorderableListState
import com.playly.player.designsystem.components.reorderable
import com.playly.player.designsystem.listItemMotion
import com.playly.player.ui.screens.library.SortButton
import com.playly.player.designsystem.components.LikedCover
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.EmptyState
import com.playly.player.designsystem.components.ErrorState
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.MediaRow
import com.playly.player.designsystem.components.PlaylistRow
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.components.StateAction
import com.playly.player.ui.actions.PlaylistDialog
import com.playly.player.ui.player.LocalPlayerLauncher
import com.playly.player.ui.rememberCreateDocument
import com.playly.player.ui.rememberOpenDocument
import com.playly.player.ui.tracksSummaryLabel

/**
 * Playlists tab (spec §7): cover, name, count and length; "+" creates one and opens it.
 * A tap opens the page, "⋮" or a hold the playlist menu; a hold and move drags the playlist
 * (in the user's own order; Favourites stay on top).
 */
@Composable
fun PlaylistsScreen(
    onOpenPlaylist: (Long) -> Unit,
    onOpenFavorites: () -> Unit,
    viewModel: PlaylistsViewModel = viewModel(factory = PlaylistsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val favorites by viewModel.favoritesCard.collectAsStateWithLifecycle()
    val order by viewModel.order.collectAsStateWithLifecycle()
    val motion = PlaylyTheme.motion
    var creating by rememberSaveable { mutableStateOf(false) }
    var menuFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val menuLabel = stringResource(R.string.playlist_menu)
    // Stage 9.2: which playlist the "save as" is for; survives the trip to the picker.
    var exporting by rememberSaveable { mutableStateOf<Long?>(null) }
    val latestCards by rememberUpdatedState((state as? PlaylistsUiState.Ready)?.playlists.orEmpty())
    val transferPlaylist = com.playly.player.ui.transfer.rememberTransferPlaylist()
    val exportTo = rememberCreateDocument(PlaylistCommands.M3U_MIME) { uri ->
        latestCards.firstOrNull { it.id == exporting }?.let { viewModel.commands.export(it.id, it.name, uri) }
        exporting = null
    }
    val importFrom = rememberOpenDocument(PlaylistCommands.M3U_OPEN_MIMES) { uri ->
        viewModel.commands.import(uri, onImported = onOpenPlaylist)
    }

    Column(Modifier.fillMaxSize()) {
        PlaylyTopBar(
            title = stringResource(R.string.nav_playlists),
            actions = {
                PlaylyIconButton(R.drawable.ic_file_download, stringResource(R.string.action_import_playlist), importFrom)
                PlaylyIconButton(R.drawable.ic_add, stringResource(R.string.action_create_playlist), { creating = true })
            },
        )
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { fadeIn(motion.standard()) togetherWith fadeOut(motion.exit()) },
            label = "playlistsState",
        ) { current ->
            when (current) {
                PlaylistsUiState.Loading -> LoadingState(stringResource(R.string.state_loading_playlists))
                PlaylistsUiState.Error -> ErrorState(
                    title = stringResource(R.string.state_error_title),
                    message = stringResource(R.string.state_error_playlists),
                    onRetry = viewModel::retry,
                )
                is PlaylistsUiState.Ready -> if (current.playlists.isEmpty()) Column(Modifier.fillMaxSize()) {
                    FavoritesEntry(favorites, onOpenFavorites)
                    EmptyState(
                        modifier = Modifier.weight(1f),
                        icon = R.drawable.ic_playlists,
                        title = stringResource(R.string.state_no_playlists_title),
                        message = stringResource(R.string.state_no_playlists_message),
                        primaryAction = StateAction(stringResource(R.string.action_create_playlist), { creating = true }, R.drawable.ic_add),
                    )
                } else {
                    PlaylistList(
                        cards = current.playlists,
                        order = order,
                        favorites = favorites,
                        onOpenFavorites = onOpenFavorites,
                        onOpenPlaylist = onOpenPlaylist,
                        onMenu = { menuFor = it },
                        menuLabel = menuLabel,
                        onOrder = viewModel::setOrder,
                        onMove = viewModel::move,
                    )
                }
            }
        }
    }

    val cards = (state as? PlaylistsUiState.Ready)?.playlists.orEmpty()
    val launcher = LocalPlayerLauncher.current
    cards.firstOrNull { it.id == menuFor }?.let { card ->
        PlaylistMenuSheet(
            card = card,
            actions = PlaylistMenuActions(
                onPlay = { viewModel.commands.play(card.id, card.name, shuffle = false) { launcher.trackStarted(null) } },
                onShuffle = { viewModel.commands.play(card.id, card.name, shuffle = true) { launcher.trackStarted(null) } },
                onAddToQueue = { viewModel.commands.addToQueue(card.id) },
                onEdit = { editing = card.id },
                onDelete = { deleting = card.id },
                onExport = {
                    exporting = card.id
                    exportTo(PlaylistCommands.exportFileName(card.name))
                },
                onTransfer = { transferPlaylist(card.id, card.name) },
            ),
            onDismiss = { menuFor = null },
        )
    }
    if (creating) {
        PlaylistDialog(
            title = stringResource(R.string.playlist_new),
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = { name, _ ->
                creating = false
                viewModel.commands.create(name, onCreated = onOpenPlaylist)
            },
            onDismiss = { creating = false },
        )
    }
    cards.firstOrNull { it.id == editing }?.let { card ->
        PlaylistEditDialog(card, viewModel.commands, onDone = { editing = null })
    }
    cards.firstOrNull { it.id == deleting }?.let { card ->
        PlaylistDeleteDialog(card, onDone = { deleting = null }, onConfirm = { viewModel.commands.delete(card.id, card.name) })
    }
}

/** Name and description of an existing playlist. */
@Composable
internal fun PlaylistEditDialog(card: PlaylistCard, commands: PlaylistCommands, onDone: () -> Unit) {
    PlaylistDialog(
        title = stringResource(R.string.playlist_dialog_edit_title),
        confirmLabel = stringResource(R.string.action_save),
        initialName = card.name,
        initialDescription = card.summary.playlist.description,
        withDescription = true,
        onConfirm = { name, description ->
            onDone()
            commands.edit(card.id, name, description)
        },
        onDismiss = onDone,
    )
}

/** Deleting always asks first; tracks and files are never touched. */
@Composable
internal fun PlaylistDeleteDialog(card: PlaylistCard, onDone: () -> Unit, onConfirm: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.dialog_delete_playlist_title),
        message = stringResource(R.string.dialog_delete_playlist_message, card.name),
        confirmLabel = stringResource(R.string.action_delete),
        dangerous = true,
        onConfirm = {
            onDone()
            onConfirm()
        },
        onDismiss = onDone,
    )
}

/** Favourites always sit first on the tab, even with no playlists yet; heart until something is added. */
@Composable
private fun FavoritesEntry(card: FavoritesCard, onOpen: () -> Unit) {
    MediaRow(
        title = stringResource(R.string.favorites_title),
        subtitle = tracksSummaryLabel(card.count, card.totalDurationMs),
        onClick = onOpen,
        art = { LikedCover(it) },
    )
}

/** Favourites, the order line and the playlists; in the user's own order rows can be dragged. */
@Composable
private fun PlaylistList(
    cards: List<PlaylistCard>,
    order: PlaylistsOrder,
    favorites: FavoritesCard,
    onOpenFavorites: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onMenu: (Long) -> Unit,
    menuLabel: String,
    onOrder: (PlaylistsOrder) -> Unit,
    onMove: (id: Long, toIndex: Int) -> Unit,
) {
    val listState = rememberLazyListState()
    val manual = order == PlaylistsOrder.Manual
    var dragOrder by remember { mutableStateOf<List<PlaylistCard>?>(null) }
    val shown = dragOrder ?: cards
    val reorder = rememberReorderableListState(
        listState = listState,
        onMove = { from, to ->
            val list = dragOrder ?: cards
            val a = list.indexOfFirst { it.id == from }
            val b = list.indexOfFirst { it.id == to }
            if (a >= 0 && b >= 0) dragOrder = PlaylistRules.moved(list, a, b)
        },
        onDrop = { key ->
            val list = dragOrder
            val at = list?.indexOfFirst { it.id == key } ?: -1
            if (list != null && at >= 0) onMove(list[at].id, at)
        },
        // Only playlists change places: Favourites and the order line stay where they are.
        canMoveOver = { it is Long },
    )
    LaunchedEffect(cards) { if (reorder.draggingKey == null) dragOrder = null }
    var askManual by remember { mutableStateOf(false) }
    if (askManual) {
        ConfirmDialog(
            title = stringResource(R.string.reorder_need_manual_title),
            message = stringResource(R.string.reorder_playlists_need_manual_message, stringResource(R.string.sort_manual)),
            confirmLabel = stringResource(R.string.reorder_switch_to_manual),
            onConfirm = {
                askManual = false
                onOrder(PlaylistsOrder.Manual)
            },
            onDismiss = { askManual = false },
        )
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.md)) {
        item(key = "favorites", contentType = "favorites") { FavoritesEntry(favorites, onOpenFavorites) }
        item(key = "order", contentType = "order") {
            Row(
                Modifier.fillMaxWidth().padding(start = PlaylyTheme.spacing.page, end = PlaylyTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.playlists_count, cards.size, cards.size),
                    style = PlaylyTheme.typography.caption,
                    color = PlaylyTheme.colors.textMuted,
                    modifier = Modifier.weight(1f),
                )
                SortButton(PlaylistsOrder.entries, order, { it.label }, onOrder)
            }
        }
        itemsIndexed(shown, key = { _, card -> card.id }, contentType = { _, _ -> "playlist" }) { index, card ->
            PlaylistRow(
                name = card.name,
                subtitle = tracksSummaryLabel(card.summary.trackCount, card.summary.totalDurationMs),
                covers = card.covers,
                coverUri = card.coverUri,
                onClick = { onOpenPlaylist(card.id) },
                onMore = { onMenu(card.id) },
                moreDescription = menuLabel,
                reorder = RowReorder(reorder, card.id, canMove = manual, onBlocked = { askManual = true }),
                accessibilityActions = if (manual) moveActions(index, shown.size) { to -> onMove(card.id, to) } else emptyList(),
                modifier = if (reorder.isMoving(card.id)) Modifier.reorderable(reorder, card.id) else listItemMotion(),
            )
        }
    }
}

private val PlaylistsOrder.label: Int
    get() = when (this) {
        PlaylistsOrder.Recent -> R.string.sort_playlists_recent
        PlaylistsOrder.Manual -> R.string.sort_manual
        PlaylistsOrder.Name -> R.string.sort_title
    }
