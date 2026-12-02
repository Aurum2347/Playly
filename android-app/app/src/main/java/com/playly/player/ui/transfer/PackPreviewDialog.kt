package com.playly.player.ui.transfer

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.playly.player.R
import com.playly.player.data.db.LibrarySourceEntity
import com.playly.player.data.transfer.PackImportOptions
import com.playly.player.data.transfer.PackImportRules
import com.playly.player.data.transfer.PackPreview
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.DialogText
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyDialogFrame
import com.playly.player.designsystem.components.PlaylyTextField
import com.playly.player.designsystem.components.SettingsSwitchRow
import com.playly.player.ui.importing.DialogButtons
import com.playly.player.ui.importing.DialogTitle
import com.playly.player.ui.importing.FolderChoice
import com.playly.player.ui.importing.ScrollingBody
import java.time.LocalDate

/** What the pack holds, where it goes, and whether the new tracks form a playlist. */
@Composable
internal fun PackPreviewDialog(
    preview: PackPreview,
    folders: List<LibrarySourceEntity>,
    onImport: (PackImportOptions) -> Unit,
    onPickFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = PlaylyTheme.colors
    val prefix = stringResource(R.string.pack_playlist_prefix)
    val key = preview.uri
    var chosenId by rememberSaveable(key) { mutableStateOf<Long?>(null) }
    var skipPresent by rememberSaveable(key) { mutableStateOf(true) }
    var makePlaylist by rememberSaveable(key) { mutableStateOf(preview.manifest.playlist != null) }
    var name by rememberSaveable(key) {
        mutableStateOf(PackImportRules.defaultPlaylistName(preview.manifest, prefix, LocalDate.now()))
    }
    val target = folders.firstOrNull { it.id == chosenId } ?: folders.firstOrNull()
    val included = preview.included(skipPresent)
    val presentPaths = preview.present.mapTo(HashSet()) { it.path }
    PlaylyDialogFrame(onDismissRequest = onDismiss) {
        DialogTitle(preview.manifest.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.pack_preview_title))
        Spacer(Modifier.height(PlaylyTheme.spacing.sm))
        ScrollingBody {
            val total = preview.tracks.size
            DialogText(
                stringResource(
                    R.string.pack_preview_summary,
                    pluralStringResource(R.plurals.tracks_count, total, total),
                    Formatter.formatShortFileSize(context, preview.tracks.sumOf { it.size }),
                ),
            )
            Text(
                stringResource(R.string.pack_preview_split, preview.new.size, preview.present.size),
                style = PlaylyTheme.typography.label,
                color = colors.textSecondary,
            )
            PackTrackList(preview.tracks, presentPaths)
            if (preview.present.isNotEmpty()) {
                SettingsSwitchRow(stringResource(R.string.pack_skip_present), skipPresent, { skipPresent = it })
            }
            SettingsSwitchRow(stringResource(R.string.pack_make_playlist), makePlaylist, { makePlaylist = it })
            AnimatedVisibility(
                visible = makePlaylist,
                enter = fadeIn(PlaylyTheme.motion.enter()) + expandVertically(PlaylyTheme.motion.expand()),
                exit = fadeOut(PlaylyTheme.motion.exit()) + shrinkVertically(PlaylyTheme.motion.exit()),
            ) {
                PlaylyTextField(value = name, onValueChange = { name = it }, label = stringResource(R.string.pack_playlist_name))
            }
            when {
                folders.size > 1 -> {
                    Text(
                        stringResource(R.string.pack_target).uppercase(),
                        style = PlaylyTheme.typography.overline,
                        color = colors.textMuted,
                        modifier = Modifier.semantics { heading() },
                    )
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        folders.forEach { folder ->
                            FolderChoice(folder.displayName, selected = folder.id == target?.id) { chosenId = folder.id }
                        }
                    }
                }
                target != null -> Text(
                    stringResource(R.string.import_ask_one_folder, target.displayName),
                    style = PlaylyTheme.typography.label,
                    color = colors.textSecondary,
                )
                else -> DialogText(stringResource(R.string.pack_no_folder))
            }
            DialogText(
                if (included.isEmpty()) stringResource(R.string.pack_nothing_new) else stringResource(
                    R.string.pack_will_copy,
                    pluralStringResource(R.plurals.tracks_count, included.size, included.size),
                    Formatter.formatShortFileSize(context, included.sumOf { it.size }),
                ),
            )
        }
        Spacer(Modifier.height(PlaylyTheme.spacing.xl))
        DialogButtons {
            PlaylyButton(stringResource(R.string.action_cancel), onDismiss, style = PlaylyButtonStyle.Text)
            if (target == null) {
                PlaylyButton(stringResource(R.string.import_action_pick_folder), onPickFolder, icon = R.drawable.ic_folder)
            } else {
                PlaylyButton(
                    stringResource(R.string.pack_action_import),
                    { onImport(PackImportOptions(target.id, skipPresent, name.trim().takeIf { makePlaylist && it.isNotEmpty() })) },
                    enabled = included.isNotEmpty(),
                )
            }
        }
    }
}
