package com.playly.player.data.library

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.playly.player.core.SearchText
import com.playly.player.data.db.LibrarySourceEntity
import com.playly.player.data.db.PlaylistSummary
import com.playly.player.data.db.PlaylyDatabase
import com.playly.player.data.db.SQLITE_MAX_ARGS
import com.playly.player.data.db.SourceSummary
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.db.TrackListItem
import com.playly.player.data.db.TrackOverrideEntity
import com.playly.player.data.library.scan.FileRead
import com.playly.player.data.library.scan.LibraryScanner
import com.playly.player.data.library.scan.ScanPlan
import com.playly.player.data.library.scan.ScanProgress
import com.playly.player.data.library.scan.ScanReport
import com.playly.player.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What "Don't move" did with the picked files (2.1 fix stage 2). */
data class AddFilesReport(
    val added: Int = 0,
    /** Already in the library. */
    val already: Int = 0,
    /** Indices (into the picked files) of files that are not audio the phone can read. */
    val unreadable: List<Int> = emptyList(),
    /** Indices of files whose provider refused a lasting grant, or that are gone. */
    val noAccess: List<Int> = emptyList(),
    /** Indices of files not added because the system's limit of lasting grants is near. */
    val overLimit: List<Int> = emptyList(),
    val cancelled: Boolean = false,
    val notStarted: Int = 0,
)

sealed interface AddSourceResult {
    data class Added(val id: Long, val name: String) : AddSourceResult
    data class AlreadyAdded(val id: Long, val name: String) : AddSourceResult
    /** The provider refused a persistable grant (e.g. a removed SD card or a non-SAF URI). */
    data object AccessRefused : AddSourceResult
}

/**
 * Single entry point for library data. UI and (later) the player go through it,
 * never through DAOs directly.
 */
class LibraryRepository(
    private val resolver: ContentResolver,
    private val database: PlaylyDatabase,
    settings: SettingsRepository,
    private val scanner: LibraryScanner,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val tracks = database.trackDao()
    private val sourcesDao = database.librarySourceDao()
    private val playlists = database.playlistDao()
    private val overrides = database.trackOverrideDao()

    /** The music folders (2.1 fix stage 2: any number of them), without the separately added files. */
    val sources: Flow<List<LibrarySourceEntity>> = sourcesDao.observeAll().map { all -> all.filterNot { it.isLoose } }

    private val allSummaries: Flow<List<SourceSummary>> = sourcesDao.observeSummaries()

    /** Folders with how many available tracks each one contributes. */
    val sourceSummaries: Flow<List<SourceSummary>> = allSummaries.map { all -> all.filterNot { it.source.isLoose } }

    /** Available tracks added as single files, outside the folders. */
    val looseTrackCount: Flow<Int> = allSummaries.map { all -> all.firstOrNull { it.source.isLoose }?.trackCount ?: 0 }.distinctUntilChanged()

    /** Every available track, sorted for display. */
    val trackList: Flow<List<TrackListItem>> = tracks.observeList()

    /** Tracks whose files vanished or became unreadable; kept for playlists. */
    val missingTracks = tracks.missingTracks()

    /**
     * Gives the vanished track [missing] the file the listener picked, keeping its playlists,
     * favourite and history. The file must be in a scanned folder: it is matched to its scanned
     * row by uri, by document id, or (picked through another app) by file name and size.
     */
    suspend fun relink(missing: Long, uri: Uri): Boolean = withContext(io) {
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        val available = tracks.availableTracks()
        val replacement = available.firstOrNull { row ->
            val candidate = row.uri.toUri()
            candidate == uri || (documentId != null && candidate.authority == uri.authority &&
                runCatching { DocumentsContract.getDocumentId(candidate) }.getOrNull() == documentId)
        } ?: nameAndSize(uri)?.let { (name, size) ->
            available.filter { it.fileName == name && it.sizeBytes == size }.singleOrNull()
        } ?: return@withContext false
        database.withTransaction {
            val rows = tracks.byIds(listOf(missing, replacement.id))
            if (rows.none { it.id == missing && !it.isAvailable } || rows.none { it.id == replacement.id && it.isAvailable }) return@withTransaction false
            val original = rows.first { it.id == missing }
            val found = rows.first { it.id == replacement.id }
            tracks.relinkPlaylists(found.id, original.id)
            tracks.relinkHistory(found.id, original.id)
            tracks.relinkFavorite(found.id, original.id)
            val history = database.playHistoryDao()
            history.daysFor(found.id).forEach { history.addListening(it.copy(trackId = original.id)) }
            history.removeDays(found.id)
            tracks.deleteAll(listOf(found.id))
            val moved = found.copy(id = original.id, dateAdded = original.dateAdded)
            // Tags changed in the app stay on the relinked row (stage 8 batch C).
            val override = overrides.get(original.id)
            if (override == null) {
                tracks.updateAll(listOf(moved))
            } else {
                val (shown, remembered) = TagOverrides.onFileRead(moved, override)
                tracks.updateAll(listOf(shown))
                overrides.upsert(remembered)
            }
            true
        }
    }

    private fun nameAndSize(uri: Uri): Pair<String, Long>? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (!c.moveToFirst() || c.isNull(0) || c.isNull(1)) null else c.getString(0) to c.getLong(1)
        }
    }.getOrNull()

    val unavailableCount: Flow<Int> = tracks.observeUnavailableCount()

    val scanProgress: StateFlow<ScanProgress?> = scanner.progress

    val playlistSummaries: Flow<List<PlaylistSummary>> = playlists.observeSummaries()

    /** Distinct available tracks, most recently started first (Home, "Recently played"). */
    fun recentlyPlayed(limit: Int): Flow<List<TrackListItem>> = database.playHistoryDao().observeRecent(limit)

    /** 2.3 S3, the dice: plays and last start of every track that has any (see [LuckyPick]). */
    suspend fun luckStats(): Map<Long, LuckyStats> =
        database.playHistoryDao().luckStats().associate { it.trackId to LuckyStats(it.plays, it.lastPlayedAt) }

    val snapshot: Flow<LibrarySnapshot> = combine(
        sources,
        tracks.observeSummary(),
        settings.settings.map { it.lastScanAt }.distinctUntilChanged(),
        combine(scanner.progress.map { it != null }.distinctUntilChanged(), scanner.lastFailed, ::Pair),
    ) { sourceList, summary, lastScanAt, (isScanning, failed) ->
        LibrarySnapshot(
            sources = sourceList,
            trackCount = summary.trackCount,
            totalDurationMs = summary.totalDurationMs,
            scan = when {
                isScanning -> ScanStatus.Scanning
                failed -> ScanStatus.Failed(lastScanAt)
                lastScanAt == null -> ScanStatus.NeverScanned
                else -> ScanStatus.Idle(lastScanAt)
            },
        )
    }

    suspend fun searchTracks(query: String, limit: Int = 200): List<TrackEntity> {
        val key = SearchText.normalize(query)
        if (key.isEmpty()) return emptyList()
        return tracks.search(SearchText.escapeLike(key), limit)
    }

    /** One track with all its tags, for "File details". Null once it left the library. */
    suspend fun idForUri(uri: String): Long? = tracks.idForUri(uri)

    suspend fun track(id: Long): TrackEntity? = tracks.byIds(listOf(id)).firstOrNull()

    /**
     * Adds the folder picked with ACTION_OPEN_DOCUMENT_TREE to the music folders (2.1 fix stage 2:
     * any number; before, a new folder replaced the old one, which simply stays now). Its access
     * is persisted and it is scanned.
     */
    suspend fun addSource(treeUri: Uri): AddSourceResult = withContext(io) {
        // Read and write (tag editing, stage 8.4); a provider that refuses writing still gives a
        // read-only library.
        val granted = takeGrant(treeUri, READ_WRITE) || takeGrant(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (!granted) return@withContext AddSourceResult.AccessRefused
        val uriString = treeUri.toString()
        sourcesDao.findByUri(uriString)?.let { existing ->
            // Picking a known folder again renews its grant: rescan so lost access recovers.
            scanner.request(ScanPlan.folder(existing.id))
            return@withContext AddSourceResult.AlreadyAdded(existing.id, existing.displayName)
        }
        val name = displayName(treeUri)
        val id = sourcesDao.insert(
            LibrarySourceEntity(treeUri = uriString, displayName = name, addedAt = System.currentTimeMillis()),
        )
        if (id == -1L) return@withContext AddSourceResult.AlreadyAdded(sourcesDao.findByUri(uriString)?.id ?: -1L, name)
        scanner.request(ScanPlan.folder(id))
        AddSourceResult.Added(id, name)
    }

    /** Full incremental rescan; completes with what changed. */
    suspend fun rescan(): ScanReport = scanner.request(ScanPlan.FULL).await()

    /** Rescans one music folder (files were just copied into it); completes with what changed. */
    suspend fun rescanFolder(id: Long): ScanReport = scanner.request(ScanPlan.folder(id)).await()

    /** Forgets a folder and gives its URI grant back. Files on the device are never touched. */
    suspend fun removeSource(id: Long) = withContext(io) {
        val source = sourcesDao.get(id) ?: return@withContext
        // Separately added files hold one grant each.
        val looseUris = if (source.isLoose) tracks.sourceTracks(id).map { it.uri } else emptyList()
        database.withTransaction {
            // Tracks only this folder provided disappear; those in playlists stay as unavailable.
            tracks.deleteUnreferencedFromSource(id)
            tracks.markSourceMissing(id, clock())
            sourcesDao.delete(id)
        }
        if (source.isLoose) looseUris.forEach { releaseGrant(it.toUri()) } else releaseGrant(source.treeUri.toUri())
    }

    /**
     * 2.1 fix stage 2 "Reset": every folder and separately added file leaves the library and its
     * grant is given back; tracks in playlists or favourites stay as unavailable. Then a rescan.
     */
    suspend fun resetLibrary() = withContext(io) {
        sourcesDao.all().forEach { removeSource(it.id) }
        scanner.request(ScanPlan.FULL)
    }

    /** Every music folder (not the separately added files), for picking where moved files go. */
    suspend fun folders(): List<LibrarySourceEntity> = withContext(io) { sourcesDao.all().filterNot { it.isLoose } }

    /**
     * 2.1 fix stage 2 "Don't move": adds picked files to the library where they are. Each keeps a
     * persisted grant; files already in the library (by URI, or the same file seen through a
     * folder) are skipped. [cancelled] is checked between files.
     */
    suspend fun addFiles(
        files: List<Uri>,
        cancelled: () -> Boolean = { false },
        onFile: (index: Int) -> Unit = {},
    ): AddFilesReport = withContext(io) {
        val loose = looseSource()
        val known = tracks.availableLocations().mapNotNullTo(HashSet()) { location ->
            location.folderPath?.takeIf { location.sizeBytes > 0 }?.let { Triple(it, location.fileName, location.sizeBytes) }
        }
        var report = AddFilesReport()
        var recheck = false
        for ((index, uri) in files.withIndex()) {
            if (cancelled()) return@withContext report.copy(cancelled = true, notStarted = files.size - index)
            onFile(index)
            if (tracks.idForUri(uri.toString()) != null) {
                // Already listed (maybe unavailable since): a rescan brings it back.
                recheck = true
                report = report.copy(already = report.already + 1)
                continue
            }
            // Past the system's limit the oldest grants are dropped silently, the music folders' too.
            if (resolver.persistedUriPermissions.size >= GRANT_BUDGET) {
                report = report.copy(overLimit = report.overLimit + index)
                continue
            }
            val granted = takeGrant(uri, READ_WRITE) || takeGrant(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!granted) {
                report = report.copy(noAccess = report.noAccess + index)
                continue
            }
            report = when (val read = scanner.readFile(uri, loose.id, clock())) {
                is FileRead.Found -> {
                    val track = read.track
                    val key = track.folderPath?.takeIf { track.sizeBytes > 0 }?.let { Triple(it, track.fileName, track.sizeBytes) }
                    if (key != null && key in known) {
                        releaseGrant(uri)
                        report.copy(already = report.already + 1)
                    } else if (tracks.insertAll(listOf(track)).firstOrNull() == -1L) {
                        releaseGrant(uri)
                        report.copy(already = report.already + 1)
                    } else {
                        key?.let(known::add)
                        report.copy(added = report.added + 1)
                    }
                }
                FileRead.Unreadable -> {
                    releaseGrant(uri)
                    report.copy(unreadable = report.unreadable + index)
                }
                FileRead.Gone -> {
                    releaseGrant(uri)
                    report.copy(noAccess = report.noAccess + index)
                }
            }
        }
        if (recheck) scanner.request(ScanPlan.folder(loose.id))
        report
    }

    /** The hidden source of separately added files, made on first use. */
    private suspend fun looseSource(): LibrarySourceEntity {
        sourcesDao.findByUri(LooseFiles.SOURCE_URI)?.let { return it }
        sourcesDao.insert(LibrarySourceEntity(treeUri = LooseFiles.SOURCE_URI, displayName = "", addedAt = clock()))
        return checkNotNull(sourcesDao.findByUri(LooseFiles.SOURCE_URI))
    }

    /** Gives a persisted grant back; one already revoked by the system is simply gone. */
    private fun releaseGrant(uri: Uri) {
        val held = resolver.persistedUriPermissions.firstOrNull { it.uri == uri } ?: return
        val flags = (if (held.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
            (if (held.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        if (flags != 0) runCatching { resolver.releasePersistableUriPermission(uri, flags) }
    }

    /** Whether [track]'s file may be changed: its folder's grant, or its own for a separately added file. */
    suspend fun canWrite(track: TrackEntity): Boolean {
        val source = track.sourceId?.let { source(it) } ?: return false
        if (!source.isLoose) return canWrite(source)
        val uri = track.uri.toUri()
        return resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    }

    private fun takeGrant(uri: Uri, flags: Int): Boolean = try {
        resolver.takePersistableUriPermission(uri, flags)
        true
    } catch (_: SecurityException) {
        false
    }

    /**
     * Whether files of [sourceId]'s folder may be changed. Folders picked before stage 8.4 were
     * granted for reading only: picking the folder again adds writing.
     */
    fun canWrite(source: LibrarySourceEntity): Boolean {
        val uri = source.treeUri.toUri()
        return resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    }

    suspend fun source(id: Long): LibrarySourceEntity? = withContext(io) { sourcesDao.get(id) }

    /** Playable tracks of the music folder (duplicate search). */
    suspend fun availableFolderTracks(): List<TrackEntity> = withContext(io) { tracks.availableFolderTracks() }

    /** Rows of tracks whose files were deleted: playlists, favourites and history lose them too. */
    suspend fun forgetTracks(ids: Collection<Long>) = withContext(io) {
        val looseId = sourcesDao.findByUri(LooseFiles.SOURCE_URI)?.id
        val looseUris = if (looseId == null) emptyList() else {
            ids.toList().chunked(SQLITE_MAX_ARGS).flatMap { tracks.byIds(it) }.filter { it.sourceId == looseId }.map { it.uri }
        }
        ids.toList().chunked(SQLITE_MAX_ARGS).forEach { tracks.deleteAll(it) }
        // A separately added file that leaves the library gives its grant back.
        looseUris.forEach { releaseGrant(it.toUri()) }
    }

    /**
     * Stage 9.1 "Forget unavailable files": rows of vanished or hidden files go, out of playlists
     * and favourites too. Returns their ids (the player's queue drops them).
     */
    suspend fun forgetUnavailable(): List<Long> = withContext(io) {
        val ids = tracks.unavailableIds()
        forgetTracks(ids)
        ids
    }

    /** Saves tags written to the file, with the file's new size and time (so a rescan keeps the row). */
    suspend fun updateTrack(track: TrackEntity) = withContext(io) {
        database.withTransaction {
            // Tags written into the file replace those changed only in the app.
            // Year and number are not in the file editor: back to the file's own.
            val override = overrides.get(track.id)
            overrides.delete(track.id)
            tracks.updateAll(listOf(if (override == null) track else track.copy(year = override.fileYear, trackNumber = override.fileTrackNumber)))
        }
    }

    /** The in-app tag override of a track, or null (stage 8 batch C). */
    fun observeOverride(trackId: Long): Flow<TrackOverrideEntity?> = overrides.observe(trackId)

    /** The file's own tags of [trackId] (the remembered ones when the app changed them). */
    suspend fun fileInfo(trackId: Long): TrackInfo? = withContext(io) {
        val track = track(trackId) ?: return@withContext null
        overrides.get(trackId)?.let(TagOverrides::fileInfo) ?: TrackInfo.of(track)
    }

    /**
     * Shows [edited] for the track everywhere in the app; the file is not touched. Fields equal
     * to the file's tags are not overridden, so they follow the file after a later change.
     * Returns false when the track is gone.
     */
    suspend fun saveOverride(trackId: Long, edited: TrackInfo): Boolean = withContext(io) {
        database.withTransaction {
            val track = track(trackId) ?: return@withTransaction false
            val previous = overrides.get(trackId)
            val file = previous?.let(TagOverrides::fileInfo) ?: TrackInfo.of(track)
            val next = TagOverrides.build(trackId, file, edited, clock())
            if (next == null) {
                overrides.delete(trackId)
                tracks.updateAll(listOf(TagOverrides.withInfo(track, file)))
            } else {
                overrides.upsert(next)
                tracks.updateAll(listOf(TagOverrides.apply(track, next)))
            }
            true
        }
    }

    /** Back to the file's tags. */
    suspend fun resetOverride(trackId: Long): Boolean = withContext(io) {
        database.withTransaction {
            val track = track(trackId) ?: return@withTransaction false
            val override = overrides.get(trackId) ?: return@withTransaction false
            overrides.delete(trackId)
            tracks.updateAll(listOf(TagOverrides.reset(track, override)))
            true
        }
    }

    /** Every override, for the backup. */
    suspend fun allOverrides(): List<TrackOverrideEntity> = withContext(io) { overrides.all() }

    private companion object {
        const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /**
         * Lasting grants Playly lets separately added files use: the system keeps 128 (512 from
         * Android 11) per app and drops the oldest beyond that; some stay free for folders and covers.
         */
        val GRANT_BUDGET = (if (android.os.Build.VERSION.SDK_INT >= 30) 512 else 128) - 24
    }

    private fun displayName(treeUri: Uri): String {
        val documentId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val documentUri = documentId?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it) }
        val queried = documentUri?.let { uri ->
            runCatching {
                resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
        }
        return queried?.takeIf { it.isNotBlank() }
            ?: documentId?.substringAfter(':')?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment
            ?: treeUri.toString()
    }
}
