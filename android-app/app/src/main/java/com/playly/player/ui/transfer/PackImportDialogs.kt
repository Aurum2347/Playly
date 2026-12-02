package com.playly.player.ui.transfer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
import com.playly.player.R
import com.playly.player.data.transfer.PackImportFailure
import com.playly.player.data.transfer.PackImportResult
import com.playly.player.data.transfer.PackImportState
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.DialogText
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyDialogFrame
import com.playly.player.ui.importing.DialogButtons
import com.playly.player.ui.importing.DialogTitle
import com.playly.player.ui.importing.PlaylyProgressBar
import com.playly.player.ui.importing.ResultHeader
import com.playly.player.ui.importing.ScrollingBody

/** Progress of the copy (or of an undo), then the result with "Undo" in the same window. */
@Composable
internal fun PackImportProgressDialog(state: PackImportState, onCancel: () -> Unit, onUndo: () -> Unit, onDismiss: () -> Unit) {
    val finished = state is PackImportState.Finished
    val motion = PlaylyTheme.motion
    // A running import ends with "Cancel" only, never by a stray tap or Back.
    PlaylyDialogFrame(
        onDismissRequest = { if (finished) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = finished, dismissOnClickOutside = finished),
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.enter()) togetherWith fadeOut(motion.exit())) using SizeTransform(clip = false) { _, _ -> motion.expand() }
            },
            label = "packImportPhase",
        ) { phase ->
            Column {
                when (phase) {
                    is PackImportState.Working -> WorkingBody(phase.fraction, phase.current, phase.cancelling, onCancel)
                    PackImportState.Undoing -> WorkingBody(-1f, stringResource(R.string.pack_undoing), cancelling = null, onCancel = {})
                    is PackImportState.Finished -> FinishedBody(phase.result, onUndo, onDismiss)
                    else -> Unit
                }
            }
        }
    }
}

/** [fraction] < 0: no percent (undo); [cancelling] null: no Cancel button. */
@Composable
private fun ColumnScope.WorkingBody(fraction: Float, current: String, cancelling: Boolean?, onCancel: () -> Unit) {
    val colors = PlaylyTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            DialogTitle(stringResource(if (cancelling == null) R.string.pack_undo_title else R.string.pack_working_title))
        }
        if (fraction >= 0f) {
            Text(
                stringResource(R.string.import_progress_percent, (fraction.coerceIn(0f, 1f) * 100).toInt()),
                style = PlaylyTheme.typography.label,
                color = colors.textMuted,
            )
        }
    }
    Spacer(Modifier.height(PlaylyTheme.spacing.md))
    PlaylyProgressBar(fraction.coerceIn(0f, 1f), stringResource(R.string.pack_progress_label))
    Spacer(Modifier.height(PlaylyTheme.spacing.sm))
    Text(
        current.ifEmpty { stringResource(R.string.transfer_preparing) },
        style = PlaylyTheme.typography.subtitle,
        color = colors.textMuted,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (cancelling != null) {
        Spacer(Modifier.height(PlaylyTheme.spacing.xl))
        DialogButtons {
            PlaylyButton(
                stringResource(if (cancelling) R.string.import_action_cancelling else R.string.action_cancel),
                onCancel,
                style = PlaylyButtonStyle.Secondary,
                enabled = !cancelling,
            )
        }
    }
}

@Composable
private fun ColumnScope.FinishedBody(result: PackImportResult, onUndo: () -> Unit, onDismiss: () -> Unit) {
    val tracks = pluralStringResource(R.plurals.tracks_count, result.imported, result.imported)
    ResultHeader(
        ok = result.ok,
        muted = result.cancelled,
        playOn = result,
        title = when {
            result.ok -> stringResource(R.string.pack_title_done, tracks)
            result.cancelled -> stringResource(R.string.pack_title_cancelled)
            else -> stringResource(R.string.pack_title_failed)
        },
    )
    Spacer(Modifier.height(PlaylyTheme.spacing.md))
    ScrollingBody {
        if (result.ok) {
            result.folderName?.let { DialogText(stringResource(R.string.import_ask_one_folder, it)) }
            result.playlistName?.let { DialogText(stringResource(R.string.pack_result_playlist, it)) }
        } else if (!result.cancelled) {
            DialogText(stringResource(failureText(result.failure)))
        }
        if (result.cancelled || result.failure in ROLLED_BACK) {
            DialogText(stringResource(R.string.pack_rolled_back))
        }
        if (result.missing > 0) DialogText(stringResource(R.string.pack_result_missing, result.missing))
        if (result.leftovers > 0) DialogText(stringResource(R.string.pack_result_leftovers, result.leftovers))
    }
    Spacer(Modifier.height(PlaylyTheme.spacing.xl))
    DialogButtons {
        if (result.ok) PlaylyButton(stringResource(R.string.action_undo), onUndo, style = PlaylyButtonStyle.Secondary)
        PlaylyButton(stringResource(R.string.import_action_done), onDismiss)
    }
}
