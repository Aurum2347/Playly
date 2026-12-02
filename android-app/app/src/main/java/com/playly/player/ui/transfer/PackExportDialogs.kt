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
import com.playly.player.data.transfer.ExportResult
import com.playly.player.data.transfer.ExportState
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.DialogText
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyDialogFrame
import com.playly.player.ui.importing.DialogButtons
import com.playly.player.ui.importing.DialogTitle
import com.playly.player.ui.importing.PlaylyProgressBar
import com.playly.player.ui.importing.ProblemList
import com.playly.player.ui.importing.ResultHeader
import com.playly.player.ui.importing.ScrollingBody

/** Progress while the pack is written, then (when there is something to tell) the result. */
@Composable
internal fun ExportProgressDialog(state: ExportState, onCancel: () -> Unit, onDismiss: () -> Unit) {
    val working = state is ExportState.Working
    val motion = PlaylyTheme.motion
    PlaylyDialogFrame(
        onDismissRequest = { if (!working) onDismiss() },
        // A running export ends with "Cancel" only, never by a stray tap or Back.
        properties = DialogProperties(dismissOnBackPress = !working, dismissOnClickOutside = !working),
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.enter()) togetherWith fadeOut(motion.exit())) using SizeTransform(clip = false) { _, _ -> motion.expand() }
            },
            label = "exportPhase",
        ) { phase ->
            Column {
                when (phase) {
                    is ExportState.Working -> WorkingBody(phase, onCancel)
                    is ExportState.Finished -> FinishedBody(phase.result, onDismiss)
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.WorkingBody(state: ExportState.Working, onCancel: () -> Unit) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { DialogTitle(stringResource(R.string.transfer_working_title)) }
        Text(
            stringResource(R.string.import_progress_percent, (state.fraction.coerceIn(0f, 1f) * 100).toInt()),
            style = PlaylyTheme.typography.label,
            color = colors.textMuted,
        )
    }
    Spacer(Modifier.height(PlaylyTheme.spacing.md))
    PlaylyProgressBar(state.fraction, stringResource(R.string.transfer_progress_label))
    Spacer(Modifier.height(PlaylyTheme.spacing.sm))
    AnimatedContent(
        targetState = state.current.ifEmpty { stringResource(R.string.transfer_preparing) },
        transitionSpec = { fadeIn(motion.fade()) togetherWith fadeOut(motion.fade()) },
        label = "exportTrack",
    ) { name ->
        Text(
            name,
            style = PlaylyTheme.typography.subtitle,
            color = colors.textMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    Spacer(Modifier.height(PlaylyTheme.spacing.xl))
    DialogButtons {
        PlaylyButton(
            stringResource(if (state.cancelling) R.string.import_action_cancelling else R.string.action_cancel),
            onCancel,
            style = PlaylyButtonStyle.Secondary,
            enabled = !state.cancelling,
        )
    }
}

@Composable
private fun ColumnScope.FinishedBody(result: ExportResult, onDismiss: () -> Unit) {
    val ok = !result.failed && result.exported > 0
    ResultHeader(
        ok = ok,
        muted = false,
        playOn = result.copy(shareUri = null),
        title = stringResource(
            when {
                result.failed -> R.string.transfer_title_failed
                result.exported == 0 -> R.string.transfer_title_empty
                result.skipped.isNotEmpty() -> R.string.transfer_title_partial
                else -> R.string.transfer_title_done
            },
        ),
    )
    Spacer(Modifier.height(PlaylyTheme.spacing.md))
    ScrollingBody {
        if (result.failed) DialogText(stringResource(R.string.transfer_failed_message))
        if (result.exported > 0) {
            DialogText(stringResource(R.string.transfer_in_pack, pluralStringResource(R.plurals.tracks_count, result.exported, result.exported)))
        }
        if (result.skipped.isNotEmpty()) {
            val shown = result.skipped.take(SHOWN_SKIPPED)
            val more = result.skipped.size - shown.size
            ProblemList(
                title = stringResource(R.string.transfer_skipped_title),
                lines = if (more > 0) shown + stringResource(R.string.transfer_more, more) else shown,
            )
        }
    }
    Spacer(Modifier.height(PlaylyTheme.spacing.xl))
    DialogButtons { PlaylyButton(stringResource(R.string.import_action_done), onDismiss) }
}

private const val SHOWN_SKIPPED = 20
