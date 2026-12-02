package com.playly.player.ui.transfer

import android.content.ContentResolver
import android.net.Uri
import com.playly.player.R
import com.playly.player.core.ErrorLog
import com.playly.player.data.db.TrackDao
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.transfer.LastImport
import com.playly.player.data.transfer.LastImportStore
import com.playly.player.data.transfer.LibraryKey
import com.playly.player.data.transfer.PackDedupe
import com.playly.player.data.transfer.PackException
import com.playly.player.data.transfer.PackImportOptions
import com.playly.player.data.transfer.PackImportResult
import com.playly.player.data.transfer.PackImportRules
import com.playly.player.data.transfer.PackImportState
import com.playly.player.data.transfer.PackPreview
import com.playly.player.data.transfer.PackReader
import com.playly.player.data.transfer.packStream
import com.playly.player.ui.UiMessage
import com.playly.player.ui.UiMessageBus
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 2.2 S2c: receiving a `.playly` pack — open (from another app or the in-app picker), preview,
 * copy into a music folder, undo. Lives as long as the process (app scope, IO) like TrackImporter;
 * the UI only shows [state]. [last] is the import Settings can still take back.
 */
class PackImporter internal constructor(
    private val resolver: ContentResolver,
    private val trackDao: TrackDao,
    private val support: PackImportSupport,
    private val run: PackImportRun,
    private val store: LastImportStore,
    private val messages: UiMessageBus,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<PackImportState>(PackImportState.Idle)
    val state: StateFlow<PackImportState> = _state.asStateFlow()
    private val _last = MutableStateFlow<LastImport?>(null)
    val last: StateFlow<LastImport?> = _last.asStateFlow()
    private val cancelRequested = AtomicBoolean(false)

    init {
        scope.launch { _last.value = store.read() }
    }

    private fun busy() = _state.value.let {
        it is PackImportState.Working || it is PackImportState.Undoing || it is PackImportState.Opening
    }

    /** A document to read as a pack; [mimeType] as the sender declared it (null: ask the provider). */
    fun open(uri: Uri, mimeType: String? = null) {
        scope.launch {
            if (busy()) return@launch messages.send(UiMessage(R.string.pack_import_busy))
            val name = support.displayName(uri)
            if (!PackImportRules.looksLikePack(mimeType ?: support.type(uri), name)) {
                return@launch messages.send(UiMessage(R.string.pack_not_a_pack))
            }
            _state.value = PackImportState.Opening
            val preview = try {
                val manifest = PackReader().peek(resolver.packStream(uri))
                val split = PackDedupe.split(manifest.tracks, trackDao.availableTracks().map(LibraryKey::of))
                PackPreview(uri.toString(), manifest, split.new, split.present)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                ErrorLog.e(TAG, "Cannot open pack", e)
                _state.value = PackImportState.Idle
                return@launch messages.send(UiMessage(openError(e)))
            }
            if (preview.tracks.isEmpty()) {
                _state.value = PackImportState.Idle
                messages.send(UiMessage(R.string.pack_empty))
            } else {
                _state.value = PackImportState.Preview(preview)
            }
        }
    }

    /** Copies the chosen tracks; the window shows progress, then the result with "Undo". */
    fun import(options: PackImportOptions) {
        val preview = (_state.value as? PackImportState.Preview)?.preview ?: return
        cancelRequested.set(false)
        _state.value = PackImportState.Working(0f, "")
        scope.launch {
            // A new import replaces the one Settings could still undo.
            store.clear()
            _last.value = null
            val (result, record) = run.run(preview, options, cancelRequested::get) { fraction, current ->
                _state.update {
                    if (it is PackImportState.Working) it.copy(fraction = if (fraction < 0f) it.fraction else fraction, current = current ?: it.current) else it
                }
            }
            record?.let {
                runCatching { store.write(it) }.onFailure { e -> ErrorLog.e(TAG, "Cannot save the import record", e) }
                _last.value = it
            }
            _state.value = PackImportState.Finished(result)
        }
    }

    fun cancel() {
        cancelRequested.set(true)
        _state.update { if (it is PackImportState.Working) it.copy(cancelling = true) else it }
    }

    /** Closes the preview or the result. */
    fun dismiss() {
        _state.update { if (it is PackImportState.Preview || it is PackImportState.Finished) PackImportState.Idle else it }
    }

    /** Takes back the last import: from its result window or from Settings. */
    fun undoLast() {
        val record = _last.value ?: return
        if (_state.value is PackImportState.Working || _state.value is PackImportState.Undoing) return
        _state.value = PackImportState.Undoing
        scope.launch {
            val kept = try {
                support.undo(record)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                ErrorLog.e(TAG, "Undo failed", e)
                record.count
            }
            store.clear()
            _last.value = null
            _state.value = PackImportState.Idle
            val tracks = UiMessage(R.plurals.tracks_count, listOf(record.count), quantity = record.count)
            messages.send(if (kept == 0) UiMessage(R.string.pack_undo_done, listOf(tracks)) else UiMessage(R.string.pack_undo_partial, listOf(kept)))
        }
    }

    private fun openError(e: Exception): Int = when (e) {
        is PackException.NotAPack -> R.string.pack_not_a_pack
        is PackException.UnsupportedVersion -> R.string.pack_newer_version
        is PackException.Corrupt -> R.string.pack_corrupt
        else -> R.string.pack_unreadable
    }

}

private const val TAG = "PlaylyPackImport"
