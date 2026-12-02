package com.playly.player.ui.importing

import com.playly.player.ui.showNow
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.R
import com.playly.player.data.db.LibrarySourceEntity
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.library.importing.PickedFile
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.DialogText
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyDialogFrame
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.ui.LocalSnackbarHostState
import com.playly.player.ui.container
import com.playly.player.ui.rememberFolderPicker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Thin view of the app-wide [TrackImporter]; any number of these may exist at once. */
class TrackImportViewModel(private val importer: TrackImporter, library: LibraryRepository) : ViewModel() {
    val state: StateFlow<ImportState> = importer.state

    /** Folders the files can move to. */
    val folders: StateFlow<List<LibrarySourceEntity>> = library.sources
        .map { all -> all.filter { it.isAccessible } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun offer(uris: List<Uri>) = importer.offer(uris)
    fun move(folderId: Long) = importer.move(folderId)
    fun moveToNewFolder(treeUri: Uri) = importer.moveToNewFolder(treeUri)
    fun addAsIs() = importer.addAsIs()
    fun cancel() = importer.cancel()
    fun dismiss() = importer.dismiss()

    companion object {
        val Factory = viewModelFactory { initializer { TrackImportViewModel(container.importer, container.library) } }
    }
}

/** "Add tracks": opens the system picker for one or more audio files. */
@Composable
fun rememberAddTracks(viewModel: TrackImportViewModel = viewModel(factory = TrackImportViewModel.Factory)): () -> Unit {
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val unavailable = stringResource(R.string.message_picker_unavailable)
    val latest by rememberUpdatedState(viewModel)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) latest.offer(uris)
    }
    return remember(launcher) {
        {
            try {
                launcher.launch(arrayOf("audio/*"))
            } catch (_: ActivityNotFoundException) {
                scope.launch { snackbar.showNow(unavailable) }
            }
        }
    }
}

/** The question, progress and result dialogs of "Add tracks"; once, at the root of the UI. */
@Composable
fun TrackImportHost(viewModel: TrackImportViewModel = viewModel(factory = TrackImportViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val pickFolder = rememberFolderPicker(viewModel::moveToNewFolder)
    when (val current = state) {
        ImportState.Idle -> Unit
        is ImportState.Asking -> AskDialog(
            files = current.files,
            folders = folders,
            onMove = viewModel::move,
            onPickFolder = pickFolder,
            onAddAsIs = viewModel::addAsIs,
            onDismiss = viewModel::dismiss,
        )
        is ImportState.Working, is ImportState.Finished -> ProgressDialog(current, viewModel::cancel, viewModel::dismiss)
    }
}

@Composable
private fun AskDialog(
    files: List<PickedFile>,
    folders: List<LibrarySourceEntity>,
    onMove: (Long) -> Unit,
    onPickFolder: () -> Unit,
    onAddAsIs: () -> Unit,
    onDismiss: () -> Unit,
) {
    var chosenId by rememberSaveable { mutableStateOf<Long?>(null) }
    val target = folders.firstOrNull { it.id == chosenId } ?: folders.firstOrNull()
    PlaylyDialogFrame(onDismissRequest = onDismiss) {
        DialogTitle(stringResource(R.string.import_ask_title))
        Spacer(Modifier.height(PlaylyTheme.spacing.sm))
        ScrollingBody {
            DialogText(stringResource(if (folders.isEmpty()) R.string.import_ask_no_folder else R.string.import_ask_message))
            PickedFiles(files)
            when {
                folders.size > 1 -> {
                    Text(
                        stringResource(R.string.import_ask_target).uppercase(),
                        style = PlaylyTheme.typography.overline,
                        color = PlaylyTheme.colors.textMuted,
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
                    color = PlaylyTheme.colors.textSecondary,
                )
            }
        }
        Spacer(Modifier.height(PlaylyTheme.spacing.xl))
        DialogButtons {
            PlaylyButton(stringResource(R.string.import_action_dont_move), onAddAsIs, style = PlaylyButtonStyle.Text)
            if (target == null) {
                PlaylyButton(stringResource(R.string.import_action_pick_folder), onPickFolder, icon = R.drawable.ic_folder)
            } else {
                PlaylyButton(stringResource(R.string.import_action_move), { onMove(target.id) })
            }
        }
    }
}

/** The first few picked names, then "and N more". */
@Composable
private fun PickedFiles(files: List<PickedFile>) {
    val colors = PlaylyTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PlaylyTheme.shapes.medium)
            .background(colors.element)
            .border(PlaylyTheme.spacing.hairline, colors.borderSoft, PlaylyTheme.shapes.medium)
            .padding(horizontal = PlaylyTheme.spacing.sm, vertical = PlaylyTheme.spacing.xs),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.import_picked_files, files.size),
            style = PlaylyTheme.typography.caption,
            color = colors.textMuted,
        )
        files.take(SHOWN_NAMES).forEach { file ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs)) {
                PlaylyIcon(R.drawable.ic_music_note, contentDescription = null, tint = colors.textFaint, size = 16.dp)
                Text(file.name, style = PlaylyTheme.typography.subtitle, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (files.size > SHOWN_NAMES) {
            Text(stringResource(R.string.import_ask_more, files.size - SHOWN_NAMES), style = PlaylyTheme.typography.subtitle, color = colors.textMuted)
        }
    }
}

@Composable
internal fun FolderChoice(name: String, selected: Boolean, onSelect: () -> Unit) {
    val colors = PlaylyTheme.colors
    val motion = PlaylyTheme.motion
    val fill by animateColorAsState(if (selected) colors.selected else Color.Transparent, motion.tint(), label = "folderFill")
    val border by animateColorAsState(if (selected) colors.accent.copy(alpha = 0.55f) else colors.borderSoft, motion.tint(), label = "folderBorder")
    val check by animateFloatAsState(if (selected) 1f else 0f, motion.pop(), label = "folderCheck")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(PlaylyTheme.shapes.small)
            .background(fill)
            .border(PlaylyTheme.spacing.hairline, border, PlaylyTheme.shapes.small)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = PlaylyTheme.spacing.sm, vertical = PlaylyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.sm),
    ) {
        PlaylyIcon(R.drawable.ic_folder, contentDescription = null, tint = if (selected) colors.textPrimary else colors.textSecondary, size = 20.dp)
        Text(name, style = PlaylyTheme.typography.title, color = colors.textPrimary, modifier = Modifier.weight(1f))
        PlaylyIcon(
            R.drawable.ic_check,
            contentDescription = null,
            tint = colors.accent,
            size = 20.dp,
            modifier = Modifier.graphicsLayer {
                alpha = check
                scaleX = 0.6f + 0.4f * check
                scaleY = 0.6f + 0.4f * check
            },
        )
    }
}

/** Progress while files move (or are added), then the result in the same window. */
@Composable
private fun ProgressDialog(state: ImportState, onCancel: () -> Unit, onDismiss: () -> Unit) {
    val working = state is ImportState.Working
    val motion = PlaylyTheme.motion
    PlaylyDialogFrame(
        onDismissRequest = { if (!working) onDismiss() },
        // A running move ends with "Cancel" only, never by a stray tap or Back.
        properties = DialogProperties(dismissOnBackPress = !working, dismissOnClickOutside = !working),
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.enter()) togetherWith fadeOut(motion.exit())) using SizeTransform(clip = false) { _, _ -> motion.expand() }
            },
            label = "importPhase",
        ) { phase ->
            Column {
                when (phase) {
                    is ImportState.Working -> WorkingBody(phase, onCancel)
                    is ImportState.Finished -> FinishedBody(phase.result, onDismiss)
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.WorkingBody(state: ImportState.Working, onCancel: () -> Unit) {
    val colors = PlaylyTheme.colors
    val progress = state.progress
    DialogTitle(stringResource(if (state.mode == ImportMode.Move) R.string.import_title_moving else R.string.import_title_adding))
    Spacer(Modifier.height(PlaylyTheme.spacing.md))
    val percent = (progress.fraction.coerceIn(0f, 1f) * 100).toInt()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.import_progress_count, (progress.index + 1).coerceAtMost(progress.total), progress.total),
            style = PlaylyTheme.typography.label,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(stringResource(R.string.import_progress_percent, percent), style = PlaylyTheme.typography.label, color = colors.textMuted)
    }
    Spacer(Modifier.height(PlaylyTheme.spacing.xs))
    PlaylyProgressBar(progress.fraction, stringResource(R.string.import_progress_label))
    Spacer(Modifier.height(PlaylyTheme.spacing.sm))
    val motion = PlaylyTheme.motion
    AnimatedContent(
        targetState = progress.currentName,
        transitionSpec = { fadeIn(motion.fade()) togetherWith fadeOut(motion.fade()) },
        label = "importFile",
    ) { name ->
        Text(
            name,
            style = PlaylyTheme.typography.subtitle,
            color = colors.textMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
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
private fun ColumnScope.FinishedBody(result: ImportResult, onDismiss: () -> Unit) {
    val colors = PlaylyTheme.colors
    val resources = LocalResources.current
    val latestDismiss by rememberUpdatedState(onDismiss)
    // Everything went through: the toast says it, the window goes by itself.
    LaunchedEffect(result) {
        if (result.clean) {
            delay(AUTO_CLOSE_MS)
            latestDismiss()
        }
    }
    val ok = result.failures.isEmpty() && result.keptOriginal.isEmpty()
    ResultHeader(
        ok = ok,
        muted = result.cancelled,
        playOn = result,
        title = stringResource(
            when {
                result.cancelled -> R.string.import_title_cancelled
                ok -> R.string.import_title_done
                else -> R.string.import_title_partial
            },
        ),
    )
    Spacer(Modifier.height(PlaylyTheme.spacing.md))
    ScrollingBody {
        result.summary().forEach { line ->
            Text(line.resolve(resources), style = PlaylyTheme.typography.body, color = colors.textSecondary)
        }
        if (result.failures.isNotEmpty()) {
            ProblemList(
                title = stringResource(R.string.import_problems),
                lines = result.failures.map { failure ->
                    val reason = stringResource(failure.reason.label)
                    if (failure.name.isEmpty()) reason else stringResource(R.string.import_failure_line, failure.name, reason)
                },
            )
        }
        if (result.keptOriginal.isNotEmpty()) {
            ProblemList(title = stringResource(R.string.import_kept_title), lines = result.keptOriginal)
        }
    }
    Spacer(Modifier.height(PlaylyTheme.spacing.xl))
    DialogButtons { PlaylyButton(stringResource(R.string.import_action_done), onDismiss) }
}

private val ImportFailureReason.label: Int
    get() = when (this) {
        ImportFailureReason.NoAccess -> R.string.import_reason_no_access
        ImportFailureReason.CreateFailed -> R.string.import_reason_create
        ImportFailureReason.CopyFailed -> R.string.import_reason_copy
        ImportFailureReason.SizeMismatch -> R.string.import_reason_size
        ImportFailureReason.Unreadable -> R.string.import_reason_unreadable
        ImportFailureReason.FolderUnavailable -> R.string.import_reason_folder
        ImportFailureReason.GrantLimit -> R.string.import_reason_limit
    }

private const val SHOWN_NAMES = 3
private const val AUTO_CLOSE_MS = 1_600L
