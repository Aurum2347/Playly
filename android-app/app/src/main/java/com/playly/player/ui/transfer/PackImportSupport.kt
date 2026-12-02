package com.playly.player.ui.transfer

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.net.toUri
import com.playly.player.data.artwork.CoverStore
import com.playly.player.data.library.LibraryRepository
import com.playly.player.data.playlists.PlaylistRepository
import com.playly.player.data.transfer.LastImport
import java.io.FileNotFoundException
import java.io.OutputStream

/** Resolver and undo plumbing of [PackImporter]. */
internal class PackImportSupport(
    private val resolver: ContentResolver,
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val covers: CoverStore,
) {
    fun displayName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    fun type(uri: Uri): String? = runCatching { resolver.getType(uri) }.getOrNull()

    fun output(uri: String): OutputStream =
        resolver.openOutputStream(uri.toUri(), "w") ?: throw java.io.IOException("No output")

    /**
     * Takes back everything [record] added: the copied files (and their lyrics), their library
     * rows and custom covers, and the playlist. Returns how many files stayed (no access);
     * a file already gone counts as removed.
     */
    suspend fun undo(record: LastImport): Int {
        val ids = (record.trackIds + record.files.mapNotNull { library.idForUri(it) }).distinct()
        var kept = 0
        (record.files + record.lyrics).forEach { if (!delete(it)) kept++ }
        record.files.forEach { runCatching { covers.resetTrackCover(it) } }
        if (ids.isNotEmpty()) library.forgetTracks(ids)
        record.playlistId?.let { runCatching { playlists.delete(it) } }
        return kept
    }

    private fun delete(uri: String): Boolean = try {
        DocumentsContract.deleteDocument(resolver, uri.toUri())
    } catch (_: FileNotFoundException) {
        true
    } catch (e: SecurityException) {
        Log.i(TAG, "No access to delete ${uri.toUri().lastPathSegment}: ${e.message}")
        false
    } catch (e: Exception) {
        // Some providers report a missing document as IllegalArgumentException / IllegalStateException.
        val gone = runCatching { resolver.query(uri.toUri(), null, null, null, null)?.use { !it.moveToFirst() } ?: true }
            .getOrDefault(true)
        if (!gone) Log.i(TAG, "Cannot delete ${uri.toUri().lastPathSegment}: ${e.message}")
        gone
    }

    private companion object {
        const val TAG = "PlaylyPackImport"
    }
}
