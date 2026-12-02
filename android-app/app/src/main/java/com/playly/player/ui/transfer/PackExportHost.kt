package com.playly.player.ui.transfer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.R
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.transfer.ExportState
import com.playly.player.data.transfer.ExportTarget
import com.playly.player.data.transfer.PackExportNames
import com.playly.player.data.transfer.PackExporter
import com.playly.player.data.transfer.PlaylyPack
import com.playly.player.ui.LocalSnackbarHostState
import com.playly.player.ui.container
import com.playly.player.ui.rememberCreateDocument
import com.playly.player.ui.showNow
import java.time.LocalDate
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Thin view of the app-wide [PackExporter]; any number of these may exist at once. */
class PackExportViewModel(private val exporter: PackExporter, private val playlists: PlaylistRepository) : ViewModel() {
    val state: StateFlow<ExportState> = exporter.state

    fun offer(trackIds: List<Long>) = exporter.offer(trackIds)

    /** The playlist's playable tracks, in its order; its name goes into the pack. */
    fun offerPlaylist(id: Long, name: String) {
        viewModelScope.launch { exporter.offer(playlists.playableTrackIds(id), name) }
    }

    fun share(fileName: String) = exporter.share(fileName)
    fun saveTo(uri: Uri) = exporter.saveTo(uri)
    fun cancel() = exporter.cancel()
    fun dismiss() = exporter.dismiss()
    fun shared() = exporter.shared()

    companion object {
        val Factory = viewModelFactory { initializer { PackExportViewModel(container.exporter, container.playlists) } }
    }
}

/** "Передать" for a set of tracks (the selection bar). */
@Composable
fun rememberTransferTracks(viewModel: PackExportViewModel = viewModel(factory = PackExportViewModel.Factory)): (List<Long>) -> Unit =
    remember(viewModel) { { ids -> viewModel.offer(ids) } }

/** "Передать плейлист" (the playlist menu): id and name. */
@Composable
fun rememberTransferPlaylist(viewModel: PackExportViewModel = viewModel(factory = PackExportViewModel.Factory)): (Long, String) -> Unit =
    remember(viewModel) { { id, name -> viewModel.offerPlaylist(id, name) } }

/** The question, progress and result windows of "Передать"; once, at the root of the UI. */
@Composable
fun PackExportHost(viewModel: PackExportViewModel = viewModel(factory = PackExportViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = LocalSnackbarHostState.current
    // The host stays composed, so its messages outlive the windows.
    val scope = rememberCoroutineScope()
    val saveTo = rememberCreateDocument(PlaylyPack.MIME, viewModel::saveTo)
    val chooser = stringResource(R.string.transfer_chooser)
    val result = (state as? ExportState.Finished)?.result
    LaunchedEffect(result) {
        val r = result ?: return@LaunchedEffect
        r.shareUri?.let { uri ->
            val opened = openShareSheet(context, uri.toUri(), chooser)
            viewModel.shared()
            if (!opened) scope.launch { snackbar.showNow(resources.getString(R.string.transfer_no_app)) }
        }
        if (!r.clean) return@LaunchedEffect
        viewModel.dismiss()
        val message = when {
            r.cancelled -> resources.getString(R.string.transfer_cancelled)
            r.target == ExportTarget.File -> resources.getString(
                R.string.transfer_saved,
                resources.getQuantityString(R.plurals.tracks_count, r.exported, r.exported),
            )
            else -> null
        }
        message?.let { scope.launch { snackbar.showNow(it) } }
    }
    when (val current = state) {
        ExportState.Idle -> Unit
        is ExportState.Asking -> {
            val countLabel = pluralStringResource(R.plurals.tracks_count, current.count, current.count)
            val fileName = PackExportNames.fileName(current.playlist, countLabel, LocalDate.now())
            ExportAskDialog(
                state = current,
                onSend = { viewModel.share(fileName) },
                onSave = { saveTo(fileName) },
                onDismiss = viewModel::dismiss,
            )
        }
        // One call site for both phases, so the window morphs from progress into the result.
        is ExportState.Working, is ExportState.Finished ->
            if ((current as? ExportState.Finished)?.result?.clean != true) ExportProgressDialog(current, viewModel::cancel, viewModel::dismiss)
    }
}

/** ACTION_SEND of the pack with a read grant; false when no app can take it. */
private fun openShareSheet(context: Context, uri: Uri, title: String): Boolean {
    val send = Intent(Intent.ACTION_SEND)
        .setType(PlaylyPack.MIME)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    return try {
        context.startActivity(Intent.createChooser(send, title))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
