package com.playly.player.ui.importing

import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylySheet
import com.playly.player.designsystem.components.SheetAction
import com.playly.player.ui.rememberFolderPicker
import com.playly.player.ui.transfer.rememberImportPack

/**
 * 2.2 S2c "Add" on All tracks: a music folder (as in Settings → Library), single files (stage-2
 * import) or a `.playly` pack. Keep this composed while [open] is false: the pickers' results
 * arrive after the sheet has closed.
 */
@Composable
fun AddTracksChooser(open: Boolean, onDismiss: () -> Unit, onFolderPicked: (Uri) -> Unit) {
    val pickFolder = rememberFolderPicker(onFolderPicked)
    val addFiles = rememberAddTracks()
    val importPack = rememberImportPack()
    if (!open) return
    PlaylySheet(onDismiss = onDismiss) { close ->
        Text(
            stringResource(R.string.add_chooser_title),
            style = PlaylyTheme.typography.sectionTitle,
            color = PlaylyTheme.colors.textPrimary,
            modifier = Modifier
                .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm)
                .semantics { heading() },
        )
        SheetAction(
            R.drawable.ic_folder,
            stringResource(R.string.add_chooser_folder),
            onClick = { close(pickFolder) },
            description = stringResource(R.string.add_chooser_folder_hint),
        )
        SheetAction(
            R.drawable.ic_music_note,
            stringResource(R.string.add_chooser_files),
            onClick = { close(addFiles) },
            description = stringResource(R.string.add_chooser_files_hint),
        )
        SheetAction(
            R.drawable.ic_file_download,
            stringResource(R.string.add_chooser_pack),
            onClick = { close(importPack) },
            description = stringResource(R.string.add_chooser_pack_hint),
        )
        Spacer(Modifier.navigationBarsPadding().height(PlaylyTheme.spacing.md))
    }
}
