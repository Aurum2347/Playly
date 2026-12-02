package com.playly.player.ui.transfer

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.RowDivider
import com.playly.player.designsystem.components.SettingsRow

/**
 * Settings → Library: "Undo the last import (N tracks)" while the last `.playly` import can still
 * be taken back, with a confirmation. Draws nothing (not even a divider) otherwise.
 */
@Composable
fun PackUndoSettingsRow(viewModel: PackImportViewModel = viewModel(factory = PackImportViewModel.Factory)) {
    val last by viewModel.last.collectAsStateWithLifecycle()
    val record = last ?: return
    val context = LocalContext.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    val tracks = pluralStringResource(R.plurals.tracks_count, record.count, record.count)
    val date = DateUtils.formatDateTime(context, record.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
    SettingsRow(
        title = stringResource(R.string.pack_undo_last, tracks),
        subtitle = stringResource(R.string.pack_undo_last_subtitle, date),
        icon = R.drawable.ic_undo,
        onClick = { confirm = true },
    )
    RowDivider()
    if (confirm) {
        val message = buildString {
            append(stringResource(R.string.pack_undo_confirm_message, tracks, record.folderName ?: "—"))
            record.playlistName?.let { append(' ').append(stringResource(R.string.pack_undo_confirm_playlist, it)) }
        }
        ConfirmDialog(
            title = stringResource(R.string.pack_undo_confirm_title),
            message = message,
            confirmLabel = stringResource(R.string.action_undo),
            onConfirm = {
                confirm = false
                viewModel.undo()
            },
            onDismiss = { confirm = false },
            dangerous = true,
        )
    }
}
