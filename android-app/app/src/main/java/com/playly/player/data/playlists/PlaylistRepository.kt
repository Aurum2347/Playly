package com.playly.player.data.playlists

import com.playly.player.data.artwork.CoverStore
import java.io.File
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.playly.player.data.db.PlaylistEntity
import com.playly.player.data.db.PlaylistEntryEntity
import com.playly.player.data.db.PlaylistTrackRow
import com.playly.player.data.db.PlaylyDatabase
import com.playly.player.data.db.SQLITE_MAX_ARGS
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What "Add to playlist" did: the new entries (for "Undo") and how many duplicates it left out. */
data class AddToPlaylistResult(val playlistId: Long, val addedEntryIds: List<Long>, val skippedDuplicates: Int)

/** Entries taken out of a playlist with their former places, so "Undo" puts them back exactly. */
data class RemovedEntries(val playlistId: Long, val entries: List<Pair<Int, PlaylistEntryEntity>>) {
    val count: Int get() = entries.size
}

/** Stage 9.2: what restoring one playlist did. */
data class RestoredPlaylist(val id: Long, val created: Boolean, val added: Int)

/**
 * Playlists: create, edit, delete, add and remove tracks, manual order. Removing a track from a
 * playlist never touches the file. Positions are kept dense (0..n-1) inside transactions, so
 * the order survives any crash in one piece.
 */
class PlaylistRepository(
    private val resolver: ContentResolver,
    private val database: PlaylyDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.playlistDao()

    /** Called after a playlist is deleted (its banner goes too). */
    var onDeleted: (suspend (Long) -> Unit)? = null

    /** Every playlist, recently changed first, with its automatic cover. */
    val cards: Flow<List<PlaylistCard>> = combine(dao.observeSummaries(), dao.observeCoverTracks()) { summaries, covers ->
        val byPlaylist = covers.groupBy({ it.playlistId }, { it.track })
        summaries.map { summary ->
            val tracks = byPlaylist[summary.playlist.id].orEmpty()
            PlaylistCard(summary, PlaylistRules.coverArtworks(tracks))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun playlist(id: Long): Flow<PlaylistEntity?> = dao.observe(id)

    fun tracks(playlistId: Long): Flow<List<PlaylistTrackRow>> = dao.observeTracks(playlistId)

    /** Ids of the playlists that already contain [trackId]. */
    fun containing(trackId: Long): Flow<Set<Long>> = dao.observeContaining(trackId).map { it.toSet() }.distinctUntilChanged()

    /** Playable tracks in the order the playlist page shows them (its saved sort). */
    suspend fun playableTrackIds(id: Long): List<Long> = withContext(io) {
        val playlist = dao.get(id) ?: return@withContext emptyList()
        PlaylistRules.sorted(dao.observeTracks(id).first(), PlaylistSort.fromCode(playlist.sortOrder))
            .filter { it.isAvailable }
            .map { it.track.id }
    }

    /** Stage 9.2: every playlist (oldest first) with its tracks in the user's order, unavailable ones too. */
    suspend fun allWithTracks(): List<Pair<PlaylistEntity, List<Long>>> = withContext(io) {
        dao.observeSummaries().first().map { it.playlist }.sortedBy { it.createdAt }
            .map { it to entryTrackIds(it.id) }
    }

    /** Stage 9.2: the playlist's tracks in the user's order (M3U export), unavailable ones too. */
    suspend fun entryTrackIds(id: Long): List<Long> = withContext(io) { dao.observeTracks(id).first().map { it.track.id } }

    /**
     * Stage 9.2: a playlist from a backup or a playlist file. With [merge], a playlist of the same
     * name (any case) gets the tracks it lacks; otherwise a new one is made, a taken name getting
     * " (2)", " (3)"… Null when the name is blank.
     */
    suspend fun restore(
        name: String,
        description: String?,
        sort: PlaylistSort,
        trackIds: List<Long>,
        merge: Boolean,
    ): RestoredPlaylist? = withContext(io) {
        val clean = PlaylistRules.cleanName(name) ?: return@withContext null
        val existing = dao.observeSummaries().first().map { it.playlist }
        val same = existing.firstOrNull { it.name.equals(clean, ignoreCase = true) }
        if (merge && same != null) {
            return@withContext RestoredPlaylist(same.id, created = false, added = add(same.id, trackIds).addedEntryIds.size)
        }
        val taken = existing.mapTo(HashSet()) { it.name.lowercase() }
        val unique = PlaylistRules.uniqueName(clean, taken)
        val now = clock()
        val id = dao.insert(
            PlaylistEntity(
                name = unique,
                description = PlaylistRules.cleanDescription(description),
                createdAt = now,
                updatedAt = now,
                sortOrder = sort.code,
                position = dao.topPlaylistPosition(),
            ),
        )
        // The file's own order and repeats are kept.
        RestoredPlaylist(id, created = true, added = add(id, trackIds, allowDuplicates = true).addedEntryIds.size)
    }

    /** Returns the new id, or null when the name is blank. */
    suspend fun create(name: String, description: String? = null): Long? = withContext(io) {
        val clean = PlaylistRules.cleanName(name) ?: return@withContext null
        val now = clock()
        dao.insert(
            PlaylistEntity(
                name = clean,
                description = PlaylistRules.cleanDescription(description),
                createdAt = now,
                updatedAt = now,
                position = dao.topPlaylistPosition(),
            ),
        )
    }

    /** False when the name is blank (nothing is saved then). */
    suspend fun updateDetails(id: Long, name: String, description: String?): Boolean = withContext(io) {
        val clean = PlaylistRules.cleanName(name) ?: return@withContext false
        dao.updateDetails(id, clean, PlaylistRules.cleanDescription(description), clock())
        true
    }

    /**
     * Uses the picture at [uri] (from the system picker) as the cover, or the automatic cover when
     * null. The read grant is persisted for the new picture and given back for the old one.
     * False when the provider refuses a lasting grant.
     */
    suspend fun setCover(id: Long, uri: Uri?): Boolean = withContext(io) {
        val old = dao.get(id)?.coverUri
        val new = uri?.toString()
        if (old == new) return@withContext true
        if (uri != null) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                return@withContext false
            }
        }
        dao.updateCover(id, new, clock())
        if (old != null) releaseCover(old)
        true
    }

    /** Uses a picture the app copied itself ([com.playly.player.data.artwork.CoverStore]): no grant to take. */
    suspend fun setOwnedCover(id: Long, fileUri: String) = withContext(io) {
        val old = dao.get(id)?.coverUri
        dao.updateCover(id, fileUri, clock())
        if (old != null && old != fileUri) releaseCover(old)
    }

    /** Deletes the playlist and its entries. Tracks and files stay. */
    suspend fun delete(id: Long) = withContext(io) {
        val cover = dao.get(id)?.coverUri
        dao.delete(id)
        cover?.let(::releaseCover)
        onDeleted?.invoke(id)
    }

    suspend fun setSort(id: Long, sort: PlaylistSort) = withContext(io) { dao.updateSort(id, sort.code) }

    /**
     * Appends [trackIds] in order. Tracks already in the playlist are left out unless
     * [allowDuplicates] (the user confirmed "add again"); the result says how many were skipped.
     */
    suspend fun add(playlistId: Long, trackIds: List<Long>, allowDuplicates: Boolean = false): AddToPlaylistResult = withContext(io) {
        database.withTransaction {
            if (dao.get(playlistId) == null) return@withTransaction AddToPlaylistResult(playlistId, emptyList(), 0)
            val wanted = if (allowDuplicates) {
                trackIds
            } else {
                val present = dao.trackIds(playlistId).toHashSet()
                trackIds.filter { present.add(it) }
            }
            val start = dao.maxPosition(playlistId) + 1
            val now = clock()
            val ids = dao.insertEntries(
                wanted.mapIndexed { i, trackId -> PlaylistEntryEntity(playlistId = playlistId, trackId = trackId, position = start + i, addedAt = now) },
            )
            if (ids.isNotEmpty()) dao.touch(playlistId, now)
            AddToPlaylistResult(playlistId, ids, trackIds.size - wanted.size)
        }
    }

    /** Takes entries out of the playlist (never off the device). */
    suspend fun remove(playlistId: Long, entryIds: Collection<Long>): RemovedEntries = withContext(io) {
        database.withTransaction {
            val order = dao.positions(playlistId).map { it.id }
            val wanted = entryIds.toHashSet()
            val entities = entryIds.chunked(SQLITE_MAX_ARGS).flatMap { dao.entries(it) }
                .filter { it.playlistId == playlistId }
                .associateBy { it.id }
            val removed = order.withIndex().mapNotNull { (index, id) -> entities[id]?.let { index to it } }
            if (removed.isEmpty()) return@withTransaction RemovedEntries(playlistId, emptyList())
            removed.map { it.second.id }.chunked(SQLITE_MAX_ARGS).forEach { dao.deleteEntries(it) }
            renumber(playlistId, order.filter { it !in wanted })
            dao.touch(playlistId, clock())
            RemovedEntries(playlistId, removed)
        }
    }

    /** "Undo" for [remove] or [add]: puts removed entries back at their former places. */
    suspend fun restore(removed: RemovedEntries) = withContext(io) {
        if (removed.entries.isEmpty()) return@withContext
        database.withTransaction {
            if (dao.get(removed.playlistId) == null) return@withTransaction
            val order = dao.positions(removed.playlistId).map { it.id }.toMutableList()
            // A track that left the library meanwhile has nothing to put back. Filtered first, not
            // caught: a foreign-key failure inside Room's insert rolls back this whole transaction.
            val alive = removed.entries.map { it.second.trackId }.distinct()
                .chunked(SQLITE_MAX_ARGS).flatMap { dao.existingTrackIds(it) }.toHashSet()
            removed.entries.filter { it.second.trackId in alive }.sortedBy { it.first }.forEach { (index, entry) ->
                if (dao.insertEntries(listOf(entry)).isNotEmpty()) order.add(index.coerceIn(0, order.size), entry.id)
            }
            renumber(removed.playlistId, order)
            dao.touch(removed.playlistId, clock())
        }
    }

    /** "Undo" for [add]. */
    suspend fun undoAdd(result: AddToPlaylistResult) {
        if (result.addedEntryIds.isNotEmpty()) remove(result.playlistId, result.addedEntryIds)
    }

    /** Moves an entry to [toIndex] of the manual order. */
    suspend fun move(playlistId: Long, entryId: Long, toIndex: Int) = withContext(io) {
        database.withTransaction {
            val order = dao.positions(playlistId).map { it.id }
            val from = order.indexOf(entryId)
            if (from < 0 || from == toIndex) return@withTransaction
            renumber(playlistId, PlaylistRules.moved(order, from, toIndex))
            dao.touch(playlistId, clock())
        }
    }

    /** Moves a playlist to [toIndex] of the Playlists tab's own order (positions become 0..n-1). */
    suspend fun movePlaylist(id: Long, toIndex: Int) = withContext(io) {
        database.withTransaction {
            val current = dao.playlistPositions()
            val order = current.map { it.id }
            val from = order.indexOf(id)
            if (from < 0) return@withTransaction
            val was = current.associate { it.id to it.position }
            PlaylistRules.moved(order, from, toIndex.coerceIn(0, order.lastIndex)).forEachIndexed { index, playlistId ->
                if (was[playlistId] != index) dao.setPlaylistPosition(playlistId, index)
            }
        }
    }

    /** After a restore: puts the backup's playlists in their saved order (see PlaylistRules.restoredOrder). */
    suspend fun restoreOrder(restored: List<Pair<Long, Int>>) = withContext(io) {
        database.withTransaction {
            val current = dao.playlistPositions()
            val order = PlaylistRules.restoredOrder(current.map { it.id }, restored) ?: return@withTransaction
            val was = current.associate { it.id to it.position }
            order.forEachIndexed { index, playlistId ->
                if (was[playlistId] != index) dao.setPlaylistPosition(playlistId, index)
            }
        }
    }

    /** Writes positions 0..n-1 for [order], touching only rows whose position changes. */
    private suspend fun renumber(playlistId: Long, order: List<Long>) {
        val current = dao.positions(playlistId).associate { it.id to it.position }
        order.forEachIndexed { index, id -> if (current[id] != index) dao.setPosition(id, index) }
    }

    private fun releaseCover(uri: String) {
        if (CoverStore.isOwned(uri)) {
            uri.toUri().path?.let { File(it).delete() }
            return
        }
        try {
            resolver.releasePersistableUriPermission(uri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Already gone; nothing to give back.
        }
    }
}
