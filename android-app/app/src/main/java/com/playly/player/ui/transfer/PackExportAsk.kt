package com.playly.player.ui.transfer

import android.text.format.Formatter
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.playly.player.R
import com.playly.player.data.transfer.ExportState
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.DialogText
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyDialogFrame
import com.playly.player.ui.importing.DialogButtons
import com.playly.player.ui.importing.DialogTitle
import com.playly.player.ui.importing.ScrollingBody

/** "Send or save?": what goes into the pack and how big it is. */
@Composable
internal fun ExportAskDialog(state: ExportState.Asking, onSend: () -> Unit, onSave: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    PlaylyDialogFrame(onDismissRequest = onDismiss) {
        DialogTitle(
            state.playlist?.let { stringResource(R.string.transfer_ask_playlist_title, it) }
                ?: stringResource(R.string.transfer_ask_title),
        )
        Spacer(Modifier.height(PlaylyTheme.spacing.sm))
        ScrollingBody {
            Text(
                stringResource(
                    R.string.summary_separator,
                    pluralStringResource(R.plurals.tracks_count, state.count, state.count),
                    Formatter.formatShortFileSize(context, state.bytes),
                ),
                style = PlaylyTheme.typography.title,
                color = PlaylyTheme.colors.textPrimary,
            )
            DialogText(stringResource(R.string.transfer_ask_message))
        }
        Spacer(Modifier.height(PlaylyTheme.spacing.xl))
        DialogButtons {
            PlaylyButton(stringResource(R.string.action_cancel), onDismiss, style = PlaylyButtonStyle.Secondary)
            PlaylyButton(stringResource(R.string.transfer_save), onSave, style = PlaylyButtonStyle.Secondary, icon = R.drawable.ic_file_upload)
            PlaylyButton(stringResource(R.string.transfer_send), onSend, icon = R.drawable.ic_share)
        }
    }
}
