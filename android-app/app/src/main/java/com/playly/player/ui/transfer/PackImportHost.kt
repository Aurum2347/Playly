package com.playly.player.ui.transfer

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.R
import com.playly.player.data.db.LibrarySourceEntity
import com.playly.player.data.library.AddSourceResult
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.transfer.LastImport
import com.playly.player.data.transfer.PackImportFailure
import com.playly.player.data.transfer.PackImportOptions
import com.playly.player.data.transfer.PackImportState
import com.playly.player.ui.UiMessage
import com.playly.player.ui.UiMessageBus
import com.playly.player.ui.container
import com.playly.player.ui.rememberFolderPicker
import com.playly.player.ui.rememberOpenDocument
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Thin view of the app-wide [PackImporter]; any number of these may exist at once. */
class PackImportViewModel(
    private val importer: PackImporter,
    private val library: LibraryRepository,
    private val messages: UiMessageBus,
) : ViewModel() {
    val state: StateFlow<PackImportState> = importer.state
    val last: StateFlow<LastImport?> = importer.last

    /** Music folders the tracks can go to (the same list as "Add tracks"). */
    val folders: StateFlow<List<LibrarySourceEntity>> = library.sources
        .map { all -> all.filter { it.isAccessible } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun open(uri: Uri) = importer.open(uri)
    fun import(options: PackImportOptions) = importer.import(options)
    fun cancel() = importer.cancel()
    fun dismiss() = importer.dismiss()
    fun undo() = importer.undoLast()

    /** No folder yet: the picked one joins the library and becomes the target. */
    fun addFolder(treeUri: Uri) {
        viewModelScope.launch {
            if (library.addSource(treeUri) == AddSourceResult.AccessRefused) messages.send(UiMessage(R.string.message_folder_refused))
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { PackImportViewModel(container.packImporter, container.library, container.messages) }
        }
    }
}

/** "Пакет Playly (.playly)…": the system picker; the importer itself checks the name. */
@Composable
fun rememberImportPack(viewModel: PackImportViewModel = viewModel(factory = PackImportViewModel.Factory)): () -> Unit =
    rememberOpenDocument(arrayOf("*/*")) { viewModel.open(it) }

/** The preview, progress and result windows of a pack import; once, at the root of the UI. */
@Composable
fun PackImportHost(viewModel: PackImportViewModel = viewModel(factory = PackImportViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val pickFolder = rememberFolderPicker(viewModel::addFolder)
    when (val current = state) {
        PackImportState.Idle, PackImportState.Opening -> Unit
        is PackImportState.Preview -> PackPreviewDialog(
            preview = current.preview,
            folders = folders,
            onImport = viewModel::import,
            onPickFolder = pickFolder,
            onDismiss = viewModel::dismiss,
        )
        // One call site for every phase, so the window morphs from progress into the result.
        is PackImportState.Working, is PackImportState.Finished, PackImportState.Undoing ->
            PackImportProgressDialog(current, viewModel::cancel, viewModel::undo, viewModel::dismiss)
    }
}

/** What went wrong, in a sentence. */
internal fun failureText(failure: PackImportFailure?): Int = when (failure) {
    PackImportFailure.FolderUnavailable -> R.string.pack_failed_folder
    PackImportFailure.Corrupt -> R.string.pack_corrupt
    PackImportFailure.Unreadable -> R.string.pack_unreadable
    PackImportFailure.Nothing -> R.string.pack_nothing_new
    PackImportFailure.CopyFailed, null -> R.string.pack_failed_copy
}

/** Failures after which the copies were deleted. */
internal val ROLLED_BACK = setOf(PackImportFailure.Corrupt, PackImportFailure.Unreadable, PackImportFailure.CopyFailed)
