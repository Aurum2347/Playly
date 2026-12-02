package com.playly.player.ui.importing

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.playly.player.R
import com.playly.player.data.library.AddSourceResult
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.library.importing.MoveError
import com.playly.player.data.library.importing.MovePlan
import com.playly.player.data.library.importing.MoveProgress
import com.playly.player.data.library.importing.PickedFile
import com.playly.player.data.library.importing.SafMoveFileSystem
import com.playly.player.data.library.importing.TrackMover
import com.playly.player.ui.UiMessage
import com.playly.player.ui.UiMessageBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

enum class ImportMode { Move, Add }

/** Why one picked file did not make it. */
enum class ImportFailureReason { NoAccess, CreateFailed, CopyFailed, SizeMismatch, Unreadable, FolderUnavailable, GrantLimit }

data class ImportFailure(val name: String, val reason: ImportFailureReason)

/** The outcome shown at the end of an import and summed up in the toast. */
data class ImportResult(
    val mode: ImportMode,
    /** Moved into the folder, or added to the library. */
    val done: Int,
    /** Copied, but the original could not be deleted (it now exists twice). */
    val keptOriginal: List<String> = emptyList(),
    /** Already in the folder or in the library. */
    val already: Int = 0,
    val failures: List<ImportFailure> = emptyList(),
    val cancelled: Boolean = false,
    /** Files the cancel left untouched. */
    val notStarted: Int = 0,
    val folderName: String? = null,
) {
    /** Everything went through: the result closes by itself. */
    val clean: Boolean get() = failures.isEmpty() && keptOriginal.isEmpty() && !cancelled

    /** The lines of the result (and, joined, the toast). */
    fun summary(): List<UiMessage> = buildList {
        if (done > 0) {
            add(
                if (mode == ImportMode.Move) UiMessage(R.string.import_summary_moved, listOf(done, folderName.orEmpty()))
                else UiMessage(R.string.import_summary_added, listOf(done)),
            )
        }
        if (keptOriginal.isNotEmpty()) add(UiMessage(R.string.import_summary_kept, listOf(keptOriginal.size)))
        if (already > 0) {
            add(UiMessage(if (mode == ImportMode.Move) R.string.import_summary_already_there else R.string.import_summary_already, listOf(already)))
        }
        if (failures.isNotEmpty()) add(UiMessage(R.string.import_summary_failed, listOf(failures.size)))
        if (cancelled) add(UiMessage(R.string.import_summary_cancelled, listOf(notStarted)))
        if (isEmpty()) add(UiMessage(R.string.import_summary_nothing))
    }

    fun toast(): UiMessage = summary().reduce { a, b -> UiMessage(R.string.summary_separator, listOf(a, b)) }

    companion object {
        fun of(report: com.playly.player.data.library.importing.MoveReport, folderName: String) = ImportResult(
            mode = ImportMode.Move,
            done = report.moved.size,
            keptOriginal = report.keptOriginal,
            already = report.alreadyThere,
            failures = report.failed.map { (name, error) -> ImportFailure(name, error.reason) },
            cancelled = report.cancelled,
            notStarted = report.notStarted,
            folderName = folderName,
        )

        private val MoveError.reason: ImportFailureReason
            get() = when (this) {
                MoveError.NoAccess -> ImportFailureReason.NoAccess
                MoveError.CreateFailed -> ImportFailureReason.CreateFailed
                MoveError.CopyFailed -> ImportFailureReason.CopyFailed
                MoveError.SizeMismatch -> ImportFailureReason.SizeMismatch
            }
    }
}

sealed interface ImportState {
    data object Idle : ImportState

    /** Files picked: "Move them into your music folder?" */
    data class Asking(val files: List<PickedFile>) : ImportState

    data class Working(val mode: ImportMode, val progress: MoveProgress, val cancelling: Boolean = false) : ImportState

    data class Finished(val result: ImportResult) : ImportState
}

/**
 * 2.1 fix stage 2: "Add tracks" from Settings → Library and from All tracks. Lives as long as the
 * process (app scope, IO), so rotating or leaving the screen never stops a move; the UI only
 * shows [state] (see TrackImportHost).
 */
class TrackImporter(
    private val resolver: ContentResolver,
    private val library: LibraryRepository,
    private val messages: UiMessageBus,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private val cancelRequested = AtomicBoolean(false)

    /** The system picker returned [uris]: ask what to do with them. */
    fun offer(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            if (_state.value is ImportState.Working) {
                messages.send(UiMessage(R.string.import_busy))
                return@launch
            }
            val files = uris.distinct().map(::describe)
            _state.value = ImportState.Asking(files)
        }
    }

    /** Closes the question or the result. A running import is stopped with [cancel] instead. */
    fun dismiss() {
        _state.update { if (it is ImportState.Working) it else ImportState.Idle }
    }

    /** Stops after the file being copied; that file's copy is deleted, its original stays. */
    fun cancel() {
        cancelRequested.set(true)
        _state.update { if (it is ImportState.Working) it.copy(cancelling = true) else it }
    }

    /** Moves the asked-about files into the music folder [folderId]. */
    fun move(folderId: Long) {
        val files = (_state.value as? ImportState.Asking)?.files ?: return
        start(ImportMode.Move, files.size) {
            val folder = library.source(folderId)?.takeIf { it.isAccessible }
            if (folder == null) {
                ImportResult(ImportMode.Move, 0, failures = files.map { ImportFailure(it.name, ImportFailureReason.FolderUnavailable) })
            } else {
                val trees = library.folders().map { it.treeUri.toUri() }
                val fs = SafMoveFileSystem(resolver, folder.treeUri.toUri(), trees)
                val existing = fs.existingNames()
                if (existing == null) {
                    ImportResult(
                        ImportMode.Move, 0, folderName = folder.displayName,
                        failures = files.map { ImportFailure(it.name, ImportFailureReason.FolderUnavailable) },
                    )
                } else {
                    val plan = MovePlan.build(files, existing, fs::isInsideTarget)
                    val report = TrackMover.run(plan, fs, cancelRequested::get) { progress ->
                        _state.update { if (it is ImportState.Working) it.copy(progress = progress) else it }
                    }
                    ImportResult.of(report, folder.displayName)
                }
            }
        }
    }

    /** No folder yet: [treeUri] was just picked; it becomes a music folder and the files move there. */
    fun moveToNewFolder(treeUri: Uri) {
        scope.launch {
            when (val added = library.addSource(treeUri)) {
                is AddSourceResult.Added -> move(added.id)
                is AddSourceResult.AlreadyAdded -> move(added.id)
                AddSourceResult.AccessRefused -> messages.send(UiMessage(R.string.message_folder_refused))
            }
        }
    }

    /** "Don't move": the files join the library where they are. */
    fun addAsIs() {
        val files = (_state.value as? ImportState.Asking)?.files ?: return
        start(ImportMode.Add, files.size) {
            val report = library.addFiles(files.map { it.uri.toUri() }, cancelRequested::get) { index ->
                val progress = MoveProgress(index, files.size, files[index].name, index.toFloat() / files.size)
                _state.update { if (it is ImportState.Working) it.copy(progress = progress) else it }
            }
            ImportResult(
                mode = ImportMode.Add,
                done = report.added,
                already = report.already,
                failures = report.unreadable.map { ImportFailure(files[it].name, ImportFailureReason.Unreadable) } +
                    report.noAccess.map { ImportFailure(files[it].name, ImportFailureReason.NoAccess) } +
                    report.overLimit.map { ImportFailure(files[it].name, ImportFailureReason.GrantLimit) },
                cancelled = report.cancelled,
                notStarted = report.notStarted,
            )
        }
    }

    private fun start(mode: ImportMode, total: Int, work: suspend () -> ImportResult) {
        if (_state.value is ImportState.Working) return
        cancelRequested.set(false)
        _state.value = ImportState.Working(mode, MoveProgress(0, total, "", 0f))
        scope.launch {
            val result = try {
                work()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                com.playly.player.core.ErrorLog.e(TAG, "Import failed", e)
                ImportResult(mode, 0, failures = listOf(ImportFailure("", ImportFailureReason.CopyFailed)))
            }
            _state.value = ImportState.Finished(result)
            messages.send(result.toast())
            // Moved files are found in their new folder, and gone from where they were.
            if (mode == ImportMode.Move && (result.done > 0 || result.keptOriginal.isNotEmpty())) library.rescan()
        }
    }

    /** Name, size and type as the provider reports them. */
    private fun describe(uri: Uri): PickedFile {
        var name: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        return PickedFile(uri.toString(), name ?: uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString(), size, mime)
    }

    private companion object {
        const val TAG = "PlaylyImport"
    }
}
