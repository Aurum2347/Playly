package com.playly.player.ui.transfer

import android.content.ContentResolver
import androidx.core.net.toUri
import com.playly.player.core.ErrorLog
import com.playly.player.data.artwork.CoverStore
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.library.importing.SafMoveFileSystem
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.transfer.LastImport
import com.playly.player.data.transfer.PackException
import com.playly.player.data.transfer.PackImportFailure
import com.playly.player.data.transfer.PackImportOptions
import com.playly.player.data.transfer.PackImportResult
import com.playly.player.data.transfer.PackImportRules
import com.playly.player.data.transfer.PackImportSink
import com.playly.player.data.transfer.PackPreview
import com.playly.player.data.transfer.PackProgress
import com.playly.player.data.transfer.PackReader
import com.playly.player.data.transfer.packStream

/** One import: copy → covers → rescan → playlist. Any failure or cancel takes everything back. */
internal class PackImportRun(
    private val resolver: ContentResolver,
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val covers: CoverStore,
    private val support: PackImportSupport,
) {
    /** [onProgress] gets the fraction and, when a new track starts, its title. */
    suspend fun run(
        preview: PackPreview,
        options: PackImportOptions,
        isCancelled: () -> Boolean,
        onProgress: (Float, String?) -> Unit,
    ): Pair<PackImportResult, LastImport?> {
        val wanted = preview.included(options.skipPresent)
        if (wanted.isEmpty()) return PackImportResult(0, failure = PackImportFailure.Nothing) to null
        val folder = library.source(options.folderId)?.takeIf { it.isAccessible }
            ?: return PackImportResult(0, failure = PackImportFailure.FolderUnavailable) to null
        val fs = SafMoveFileSystem(resolver, folder.treeUri.toUri(), library.folders().map { it.treeUri.toUri() })
        val existing = fs.existingNames()
            ?: return PackImportResult(0, failure = PackImportFailure.FolderUnavailable, folderName = folder.displayName) to null
        val sink = PackImportSink(fs, support::output, existing) { onProgress(-1f, it.title) }
        val paths = wanted.mapTo(HashSet()) { it.path }
        val read = try {
            PackReader().read(
                resolver.packStream(preview.uri.toUri()), sink, { it.path in paths },
                PackProgress { done, total -> if (total > 0) onProgress(done.toFloat() / total * COPY_SHARE, null) },
                isCancelled,
            )
        } catch (e: Exception) {
            val left = sink.rollback()
            val cancelled = isCancelled()
            if (!cancelled && e is kotlinx.coroutines.CancellationException) throw e
            if (!cancelled) ErrorLog.e(TAG, "Pack import failed", e)
            val failure = when {
                cancelled -> null
                e is PackException -> PackImportFailure.Corrupt
                e is SecurityException || e is java.io.FileNotFoundException -> PackImportFailure.Unreadable
                else -> PackImportFailure.CopyFailed
            }
            return PackImportResult(0, failure = failure, cancelled = cancelled, leftovers = left, folderName = folder.displayName) to null
        }
        if (sink.audio.isEmpty()) {
            return PackImportResult(0, missing = read.missing.size, failure = PackImportFailure.Corrupt) to null
        }
        var record = LastImport(System.currentTimeMillis(), sink.audio.values.toList(), sink.lyricsFiles.toList(), folderName = folder.displayName)
        return try {
            onProgress(COPY_SHARE, null)
            sink.covers.forEach { (uri, bytes) -> runCatching { covers.setTrackCover(uri, bytes) } }
            library.rescanFolder(folder.id)
            val idByPath = sink.audio.mapNotNull { (path, uri) -> library.idForUri(uri)?.let { path to it } }.toMap()
            record = record.copy(trackIds = idByPath.values.toList())
            val name = options.playlistName?.trim()?.takeIf { it.isNotEmpty() }
            val order = PackImportRules.playlistOrder(preview.manifest, idByPath)
            val playlistId = if (name != null && order.isNotEmpty()) playlists.create(name) else null
            record = record.copy(playlistId = playlistId, playlistName = name.takeIf { playlistId != null })
            playlistId?.let { playlists.add(it, order) }
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("import cancelled")
            onProgress(1f, null)
            PackImportResult(
                imported = sink.audio.size, missing = read.missing.size,
                playlistName = record.playlistName, folderName = folder.displayName,
            ) to record
        } catch (e: Exception) {
            val cancelled = isCancelled()
            if (!cancelled) ErrorLog.e(TAG, "Pack import failed after copying", e)
            val left = runCatching { support.undo(record) }.getOrDefault(record.count)
            PackImportResult(
                0, failure = if (cancelled) null else PackImportFailure.CopyFailed,
                cancelled = cancelled, leftovers = left, folderName = folder.displayName,
            ) to null
        }
    }

    private companion object {
        const val TAG = "PlaylyPackImport"
        /** Copying is most of the work; covers, the rescan and the playlist the rest. */
        const val COPY_SHARE = 0.9f
    }
}
