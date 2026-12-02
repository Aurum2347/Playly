package com.playly.player.ui.screens.playlists

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.padding
import com.playly.player.designsystem.PlaylyMotion
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.rememberLazyListState
import com.playly.player.ui.actions.CoverPickerSheet
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.components.TopBarPlay
import com.playly.player.ui.UiMessage
import com.playly.player.ui.rememberCreateDocument
import com.playly.player.ui.actions.LocalTrackActions
import com.playly.player.ui.actions.SelectionTopBar
import com.playly.player.ui.actions.rememberTrackSelection
import com.playly.player.ui.player.LocalPlayerLauncher

/**
 * A playlist's page (spec §7): cover, name, description, play / shuffle, sort, selecting tracks
 * (hold a row or the pencil: play next, add to the queue or another playlist, remove from this
 * playlist with "Undo", drag into a new order), remove a track from the playlist (never from the
 * device), add from the library, edit, cover, delete with confirmation. If the playlist
 * disappears, the page closes. The selection survives rotation and ends on leaving the page.
 */
@Composable
fun PlaylistScreen(
    onBack: () -> Unit,
    onAddTracks: (Long) -> Unit,
    viewModel: PlaylistViewModel = viewModel(factory = PlaylistViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val nowPlayingId by viewModel.nowPlayingId.collectAsStateWithLifecycle()
    val launcher = LocalPlayerLauncher.current
    val actions = LocalTrackActions.current
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    // Ids are playlist entry ids (a track can be in a playlist twice).
    val selection = rememberTrackSelection()
    var coverFromTracks by rememberSaveable { mutableStateOf(false) }
    val id = viewModel.playlistId
    val listState = rememberLazyListState()
    val headerGone by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    LaunchedEffect(state) {
        if (state is PlaylistPageState.Missing) {
            viewModel.onMissing()
            onBack()
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.commands.setCover(id, uri)
    }
    val pickCover: () -> Unit = {
        try {
            coverPicker.launch(arrayOf("image/*"))
        } catch (_: ActivityNotFoundException) {
            actions?.notify(UiMessage(R.string.playlist_message_picker_unavailable))
        }
    }

    val savedBanner by viewModel.banner.collectAsStateWithLifecycle()
    var bannerDraft by remember { mutableStateOf<com.playly.player.data.playlists.PlaylistBanner?>(null) }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            viewModel.importBanner(uri) { name -> bannerDraft = com.playly.player.data.playlists.PlaylistBanner(name) }
        }
    }
    val pickBanner: () -> Unit = {
        try {
            bannerPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            actions?.notify(UiMessage(R.string.playlist_message_picker_unavailable))
        }
    }

    val page = (state as? PlaylistPageState.Ready)?.page
    val latestName by rememberUpdatedState(page?.card?.name.orEmpty())
    val transferPlaylist = com.playly.player.ui.transfer.rememberTransferPlaylist()
    val exportTo = rememberCreateDocument(PlaylistCommands.M3U_MIME) { uri -> viewModel.commands.export(id, latestName, uri) }
    // Entries removed elsewhere (or by "Remove") leave the selection too.
    LaunchedEffect(page?.rows) {
        val rows = page?.rows ?: return@LaunchedEffect
        selection.retain(rows.mapTo(HashSet()) { it.entryId })
        if (rows.isEmpty() && selection.isActive) selection.close()
    }
    val order = page?.rows?.map { it.entryId }.orEmpty()
    Column(Modifier.fillMaxSize()) {
        if (selection.isActive && page != null) {
            SelectionTopBar(selection, order) {
                // The ticked entries as tracks, in the playlist's order; missing files are skipped.
                val chosen = selection.ids.orEmpty()
                page.rows.filter { it.entryId in chosen && it.isAvailable }.map { it.track.id }
            }
        } else {
            PlaylyTopBar(
                // The big header carries the name; the bar shows it once the header scrolls away.
                title = if (headerGone) page?.card?.name.orEmpty() else "",
                onBack = onBack,
                actions = {
                    TopBarPlay(headerGone && page != null && page.rows.size > page.unavailable, stringResource(R.string.action_play_all)) {
                        page?.let { p -> viewModel.commands.play(p.card.id, p.card.name, false) { launcher.trackStarted(null) } }
                    }
                    if (page != null && page.rows.isNotEmpty()) {
                        PlaylyIconButton(R.drawable.ic_edit, stringResource(R.string.playlist_edit_tracks), selection::start)
                    }
                    if (page != null) PlaylyIconButton(R.drawable.ic_more_vert, stringResource(R.string.playlist_menu), { menuOpen = true })
                },
            )
        }
        val motion = PlaylyTheme.motion
        AnimatedVisibility(
            visible = selection.isActive,
            enter = expandVertically(motion.expand()) + fadeIn(motion.fade(PlaylyMotion.DURATION_MEDIUM)),
            exit = shrinkVertically(motion.exit()) + fadeOut(motion.fade()),
        ) {
            PlaylyButton(
                stringResource(R.string.playlist_edit_remove),
                onClick = {
                    // "Undo" in the toast puts them back.
                    page?.let { p -> viewModel.remove(selection.pickIds(order), p.card.name) }
                    selection.close()
                },
                style = PlaylyButtonStyle.Danger,
                icon = R.drawable.ic_delete,
                enabled = selection.ids?.isNotEmpty() == true,
                modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
            )
        }
        when (state) {
            PlaylistPageState.Loading, PlaylistPageState.Missing -> LoadingState(stringResource(R.string.state_loading_playlists))
            is PlaylistPageState.Ready -> if (page != null) PlaylistTracks(
                page,
                nowPlayingId,
                viewModel,
                onAddTracks = { onAddTracks(id) },
                selection = selection,
                listState = listState,
            )
        }
    }

    if (page == null) return
    val card = page.card
    if (menuOpen) {
        PlaylistMenuSheet(
            card = card,
            actions = PlaylistMenuActions(
                onPlay = { viewModel.commands.play(id, card.name, shuffle = false) { launcher.trackStarted(null) } },
                onShuffle = { viewModel.commands.play(id, card.name, shuffle = true) { launcher.trackStarted(null) } },
                onAddToQueue = { viewModel.commands.addToQueue(id) },
                onEdit = { editing = true },
                onDelete = { deleting = true },
                onPickCover = pickCover,
                onResetCover = { viewModel.commands.setCover(id, null) },
                onCoverFromTracks = { coverFromTracks = true },
                onExport = { exportTo(PlaylistCommands.exportFileName(card.name)) },
                onTransfer = { transferPlaylist(id, card.name) },
                onBanner = { savedBanner?.let { bannerDraft = it } ?: pickBanner() },
            ),
            onDismiss = { menuOpen = false },
        )
    }
    if (coverFromTracks) {
        CoverPickerSheet(
            onPick = { art -> viewModel.commands.setCoverFrom(id, art) },
            onDismiss = { coverFromTracks = false },
        )
    }
    bannerDraft?.let { draft ->
        PlaylistBannerEditor(
            draft = draft,
            file = viewModel.bannerFile(draft),
            hasSaved = savedBanner != null,
            onChange = { bannerDraft = it },
            onPickOther = pickBanner,
            onRemove = {
                bannerDraft = null
                viewModel.removeBanner()
            },
            onSave = {
                bannerDraft?.let(viewModel::saveBanner)
                bannerDraft = null
            },
            onCancel = {
                bannerDraft = null
                viewModel.discardBannerDraft()
            },
        )
    }
    if (editing) PlaylistEditDialog(card, viewModel.commands, onDone = { editing = false })
    // The page closes by itself once the playlist is gone (state Missing).
    if (deleting) PlaylistDeleteDialog(card, onDone = { deleting = false }, onConfirm = { viewModel.delete(card.name) })
}
