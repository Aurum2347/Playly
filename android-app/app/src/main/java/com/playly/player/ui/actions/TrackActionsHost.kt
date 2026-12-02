package com.playly.player.ui.actions

import android.os.Build
import com.playly.player.data.artwork.TrackCovers
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.playly.player.R
import com.playly.player.data.db.TrackEntity
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.SheetAction
import com.playly.player.designsystem.components.SheetTrackHeader
import com.playly.player.ui.CollectMessages
import com.playly.player.ui.UiMessage
import com.playly.player.ui.rememberOpenDocument
import com.playly.player.ui.player.TrackDetailsSheet
import com.playly.player.ui.player.shareTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The activity-wide [TrackActionsViewModel]. Rows anywhere (tabs, playlist pages, the player,
 * the queue) open their "⋮" menu through it; null only in previews and tests.
 */
val LocalTrackActions = staticCompositionLocalOf<TrackActionsViewModel?> { null }

/** Shows the one open track sheet and the confirmations of its actions. */
@Composable
fun TrackActionsHost(viewModel: TrackActionsViewModel) {
    CollectMessages(viewModel.messages)
    val sheet by viewModel.sheet.collectAsStateWithLifecycle()
    // Outlives the sheets: "Share" finishes after its sheet has closed.
    val scope = rememberCoroutineScope()
    when (val current = sheet) {
        null -> Unit
        is TrackSheet.Menu -> TrackMenu(current.target, viewModel, scope)
        is TrackSheet.Details -> TrackDetailsSheet(current.trackId, viewModel::track, viewModel::facts, viewModel::dismiss)
        is TrackSheet.AddToPlaylist -> AddToPlaylistSheet(current, viewModel)
        is TrackSheet.EditTags -> EditTagsSheet(current, viewModel)
        is TrackSheet.EditInfo -> EditInfoSheet(current, viewModel)
        is TrackSheet.Cover -> CoverMenu(current, viewModel)
        is TrackSheet.Copy -> CopyMenu(current, viewModel)
        is TrackSheet.Edit -> EditMenu(current, viewModel)
        is TrackSheet.PickCover -> CoverPickerSheet(
            onPick = { art -> viewModel.setCover(current.trackUri, art) },
            onDismiss = viewModel::dismiss,
        )
        is TrackSheet.ConfirmDelete -> ConfirmDialog(
            title = stringResource(R.string.delete_confirm_title),
            message = stringResource(R.string.delete_confirm_message, current.title),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                viewModel.dismiss()
                viewModel.deleteFiles(listOf(current.trackId))
            },
            onDismiss = viewModel::dismiss,
            dangerous = true,
        )
    }
}

/** "Copy": the title, the artist or "Artist — Title" to the clipboard, with a toast. */
@Composable
private fun CopyMenu(sheet: TrackSheet.Copy, viewModel: TrackActionsViewModel) {
    val context = LocalContext.current
    PlaylySheet(onDismiss = viewModel::dismiss) { close ->
        SheetTrackHeader(sheet.target.title, sheet.target.subtitle, sheet.target.artwork)
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
        TrackCopy.parts(sheet.artist).forEach { part ->
            val label = when (part) {
                CopyPart.Title -> R.string.copy_title
                CopyPart.Artist -> R.string.copy_artist
                CopyPart.Both -> R.string.copy_both
            }
            SheetAction(R.drawable.ic_copy, stringResource(label), onClick = {
                val copied = TrackCopy.toClipboard(context, TrackCopy.text(part, sheet.title, sheet.artist))
                // Android 13+ confirms a copy itself; ours only on older systems or on failure.
                close {
                    if (TrackCopy.ownToast(Build.VERSION.SDK_INT, copied)) {
                        viewModel.notify(UiMessage(if (copied) R.string.copy_done else R.string.copy_failed))
                    }
                }
            })
        }
        Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
    }
}

/** "Edit…": what to change, explained: Playly's own data (the file stays) or the file's tags. */
@Composable
private fun EditMenu(sheet: TrackSheet.Edit, viewModel: TrackActionsViewModel) {
    PlaylySheet(onDismiss = viewModel::dismiss) { close ->
        SheetTrackHeader(sheet.target.title, sheet.target.subtitle, sheet.target.artwork)
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
        SheetAction(
            R.drawable.ic_edit,
            stringResource(R.string.edit_menu_info),
            description = stringResource(R.string.edit_menu_info_hint),
            onClick = { close { viewModel.openEditInfo(sheet.target.trackId) } },
        )
        SheetAction(
            R.drawable.ic_save,
            stringResource(R.string.edit_menu_tags),
            description = stringResource(R.string.edit_menu_tags_hint),
            onClick = { close { viewModel.openEditTags(sheet.target.trackId) } },
        )
        Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
    }
}

/** "Cover…": the track's three cover actions, kept off the main menu. */
@Composable
private fun CoverMenu(sheet: TrackSheet.Cover, viewModel: TrackActionsViewModel) {
    // The picker returns after this sheet would have closed, so the sheet stays open meanwhile.
    val chooseImage = rememberOpenDocument(arrayOf("image/*")) { uri ->
        viewModel.setCover(sheet.trackUri, uri)
        viewModel.dismiss()
    }
    PlaylySheet(onDismiss = viewModel::dismiss) { close ->
        SheetTrackHeader(sheet.target.title, sheet.target.subtitle, sheet.target.artwork)
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
        SheetAction(R.drawable.ic_image, stringResource(R.string.cover_file), onClick = chooseImage)
        SheetAction(R.drawable.ic_library, stringResource(R.string.cover_from_track), onClick = {
            close { viewModel.openPickCover(sheet.trackUri) }
        })
        if (sheet.hasCustom) {
            SheetAction(R.drawable.ic_refresh, stringResource(R.string.cover_reset_track), onClick = {
                close { viewModel.resetCover(sheet.trackUri) }
            })
        }
        Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
    }
}

/**
 * "⋮" of a track (spec §12): only actions that work for it here. Queue actions are hidden for
 * the current track; a queue row offers "Play next" as a move and "Remove from queue".
 */
@Composable
private fun TrackMenu(target: TrackTarget, viewModel: TrackActionsViewModel, scope: CoroutineScope) {
    val context = LocalContext.current
    // The file's row, for the cover and file actions; those items appear once it is read (a few ms).
    val track by produceState<TrackEntity?>(null, target.trackId) { value = viewModel.track(target.trackId) }
    val isFavorite by remember(target.trackId) { viewModel.isFavorite(target.trackId) }.collectAsStateWithLifecycle(initialValue = null)
    PlaylySheet(onDismiss = viewModel::dismiss) { close ->
        SheetTrackHeader(target.title, target.subtitle, target.artwork)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(PlaylyTheme.spacing.xs))
            val uid = target.queueUid
            if (uid != null) {
                SheetAction(R.drawable.ic_play_next, stringResource(R.string.track_menu_play_next), onClick = {
                    close { viewModel.playNextInQueue(uid) }
                })
                SheetAction(R.drawable.ic_remove_circle, stringResource(R.string.track_menu_remove_from_queue), onClick = {
                    close { viewModel.removeFromQueue(uid) }
                })
            } else if (target.queueActions) {
                SheetAction(R.drawable.ic_play_next, stringResource(R.string.track_menu_play_next), onClick = {
                    close { viewModel.queue(listOf(target.trackId), next = true) }
                })
                SheetAction(R.drawable.ic_queue_music, stringResource(R.string.track_menu_add_to_queue), onClick = {
                    close { viewModel.queue(listOf(target.trackId), next = false) }
                })
            }
            SheetAction(R.drawable.ic_playlist_add, stringResource(R.string.track_menu_add_to_playlist), onClick = {
                close { viewModel.openAddToPlaylist(listOf(target.trackId), single = target) }
            })
            // Shown once known (a few ms), so the label never flips under the finger.
            val favorite = isFavorite
            if (favorite != null) {
                SheetAction(
                    if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                    stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
                    onClick = { close { viewModel.setFavorite(target.trackId, !favorite) } },
                )
            }
            target.playlistEntry?.let { entry ->
                SheetAction(R.drawable.ic_remove_circle, stringResource(R.string.track_menu_remove_from_playlist), onClick = {
                    close { viewModel.removeFromPlaylist(entry) }
                })
            }
            SheetAction(R.drawable.ic_info, stringResource(R.string.track_menu_details), onClick = {
                close { viewModel.openDetails(target.trackId) }
            })
            SheetAction(R.drawable.ic_share, stringResource(R.string.track_menu_share), onClick = {
                close {
                    scope.launch {
                        if (!shareTrack(context, viewModel.track(target.trackId))) viewModel.notify(UiMessage(R.string.share_failed))
                    }
                }
            })
            val file = track
            if (file != null) {
                SheetAction(R.drawable.ic_copy, stringResource(R.string.track_menu_copy), onClick = {
                    close { viewModel.openCopy(target, file.title, file.artist) }
                })
                if (!file.isAvailable) {
                    val locate = rememberOpenDocument(arrayOf("audio/*")) { viewModel.relink(file.id, it) }
                    SheetAction(R.drawable.ic_file_search, stringResource(R.string.relink), onClick = locate)
                }
                SheetAction(R.drawable.ic_image, stringResource(R.string.track_menu_cover), onClick = {
                    close { viewModel.openCoverMenu(target, file.uri, hasCustom = TrackCovers.pathFor(file.uri) != null) }
                })
            }
            // One "Edit…" (fix stage 7): in Playly only, or the file's own tags when it may be
            // written; with only the first possible it opens at once.
            if (file != null) {
                SheetAction(R.drawable.ic_edit, stringResource(R.string.track_menu_edit), onClick = {
                    close {
                        if (viewModel.canEditTags(file)) viewModel.openEditMenu(target) else viewModel.openEditInfo(target.trackId)
                    }
                })
            }
            if (file != null && viewModel.canDelete(file)) {
                SheetAction(R.drawable.ic_delete, stringResource(R.string.track_menu_delete_file), danger = true, onClick = {
                    close { viewModel.openDelete(target.trackId, file.title) }
                })
            }
            Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
        }
    }
}
