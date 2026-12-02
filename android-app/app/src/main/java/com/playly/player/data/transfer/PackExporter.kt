package com.playly.player.data.transfer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.playly.player.data.db.TrackDao
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.lyrics.LyricsRepository
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Writes library tracks into a `.playly` pack, for the share sheet (a copy under
 * cacheDir/packs, kept a day) or into a file picked with "Save to file". Outlives screens.
 */
class PackExporter(
    private val context: Context,
    private val tracks: TrackDao,
    private val lyrics: LyricsRepository,
    private val appName: String,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val resolver = context.contentResolver
    private val prep = PackExportPrep(resolver, tracks, lyrics)
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()
    private val cancelRequested = AtomicBoolean(false)

    /** Asks how to pass [trackIds] on; [playlist] names the pack's playlist. */
    fun offer(trackIds: List<Long>, playlist: String? = null) {
        if (_state.value is ExportState.Working) return
        scope.launch(Dispatchers.IO) {
            val found = prep.load(trackIds.distinct())
            if (found.isEmpty() || _state.value is ExportState.Working) return@launch
            _state.value = ExportState.Asking(found.map { it.id }, found.sumOf { it.sizeBytes.coerceAtLeast(0) }, playlist)
        }
    }

    /** Writes the pack as cacheDir/packs/[fileName], then hands it to the share sheet. */
    fun share(fileName: String) {
        val dir = File(context.cacheDir, PackExportNames.CACHE_DIR)
        val file = File(dir, fileName)
        start(ExportTarget.Share, open = {
            dir.mkdirs()
            PackExportNames.cleanup(dir, clock(), keep = file)
            file.outputStream()
        }, discard = { file.delete() }, shareUri = {
            FileProvider.getUriForFile(context, authority(context), file).toString()
        })
    }

    /** Writes the pack into [uri], a document just created with the system picker. */
    fun saveTo(uri: Uri) = start(ExportTarget.File, open = {
        resolver.openOutputStream(uri, "wt") ?: throw IOException("cannot open $uri")
    }, discard = { runCatching { DocumentsContract.deleteDocument(resolver, uri) } }, shareUri = { null })

    fun cancel() {
        cancelRequested.set(true)
        _state.update { if (it is ExportState.Working) it.copy(cancelling = true) else it }
    }

    /** Closes the question or the result; a running export ends with [cancel]. */
    fun dismiss() = _state.update { if (it is ExportState.Working) it else ExportState.Idle }

    /** The share sheet was opened: the uri is not offered again (e.g. after rotation). */
    fun shared() = _state.update { s ->
        if (s is ExportState.Finished) s.copy(result = s.result.copy(shareUri = null)) else s
    }

    private fun start(target: ExportTarget, open: () -> OutputStream, discard: () -> Unit, shareUri: () -> String?) {
        val ask = _state.value as? ExportState.Asking ?: return
        cancelRequested.set(false)
        _state.value = ExportState.Working(target, 0f, "")
        scope.launch(Dispatchers.IO) {
            val result = try {
                run(ask, target, open, discard, shareUri)
            } catch (_: CancellationException) {
                discard()
                ExportResult(target, 0, cancelled = true)
            } catch (_: Exception) {
                discard()
                ExportResult(target, 0, failed = true)
            }
            _state.value = ExportState.Finished(result)
        }
    }

    private suspend fun run(
        ask: ExportState.Asking,
        target: ExportTarget,
        open: () -> OutputStream,
        discard: () -> Unit,
        shareUri: () -> String?,
    ): ExportResult {
        val all = prep.load(ask.trackIds)
        val skipped = ArrayList<String>()
        val sources = ArrayList<PackSource>()
        val onOpen = { t: TrackEntity -> report(null, t.title) }
        all.forEachIndexed { i, t ->
            if (cancelRequested.get()) throw CancellationException()
            report(PREPARE * i / all.size, t.title)
            if (!prep.readable(t)) skipped += t.title else sources += prep.source(t, prep.lyricsOf(t), onOpen)
        }
        if (sources.isEmpty()) return ExportResult(target, 0, skipped)
        open().buffered().use { out ->
            PackWriter(appName, clock).write(
                out, sources, title = ask.playlist, playlist = ask.playlist,
                progress = { done, total -> report(PREPARE + (1 - PREPARE) * done / total.coerceAtLeast(1), null) },
                isCancelled = cancelRequested::get,
            )
        }
        if (cancelRequested.get()) throw CancellationException()
        val uri = try { shareUri() } catch (e: IllegalArgumentException) { discard(); throw e }
        return ExportResult(target, sources.size, skipped, shareUri = uri)
    }

    /** Moves the bar; a new title always shows, the bar itself only by whole percents. */
    private fun report(fraction: Float?, current: String?) = _state.update { s ->
        if (s !is ExportState.Working) return@update s
        val f = fraction ?: s.fraction
        if (current == null && (f * 100).toInt() == (s.fraction * 100).toInt()) s else s.copy(fraction = f, current = current ?: s.current)
    }

    companion object {
        private const val PREPARE = 0.05f

        fun authority(context: Context) = "${context.packageName}.packs"
    }
}
