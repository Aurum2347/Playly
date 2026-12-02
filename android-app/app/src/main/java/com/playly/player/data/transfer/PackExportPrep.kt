package com.playly.player.data.transfer

import android.content.ContentResolver
import androidx.core.net.toUri
import com.playly.player.data.artwork.TrackCovers
import com.playly.player.data.db.TrackDao
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.lyrics.LyricsDraft
import com.playly.player.data.lyrics.LyricsOrigin
import com.playly.player.data.lyrics.LyricsRepository
import java.io.File

/** Looks up library tracks for a pack and what travels with each (text, Playly cover). */
internal class PackExportPrep(
    private val resolver: ContentResolver,
    private val tracks: TrackDao,
    private val lyrics: LyricsRepository,
) {
    /** The tracks still in the library, in the order of [ids]. */
    suspend fun load(ids: List<Long>): List<TrackEntity> {
        val byId = ids.chunked(CHUNK).flatMap { tracks.byIds(it) }.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    /** Opens now: an unreadable file would fail the whole pack later, so it is left out. */
    fun readable(t: TrackEntity) = try {
        resolver.openInputStream(t.uri.toUri())?.use { true } == true
    } catch (_: Exception) {
        false
    }

    fun source(t: TrackEntity, text: String?, onOpen: (TrackEntity) -> Unit): PackSource =
        TrackPackSource(resolver, t, text, coverOf(t), onOpen)

    /** Edited texts and .lrc files next to the track; a tag's text travels inside the file. */
    suspend fun lyricsOf(t: TrackEntity): String? = try {
        lyrics.load(t.id)?.takeIf { it.origin != LyricsOrigin.Tag }?.let { LyricsDraft.lrc(LyricsDraft.from(it.lyrics)) }
    } catch (_: Exception) {
        null
    }

    /** Only a cover picked in Playly; embedded art travels inside the file. */
    private fun coverOf(t: TrackEntity): File? = TrackCovers.pathFor(t.uri)?.let(::File)?.takeIf { it.isFile }

    private companion object {
        /** Below SQLite's bound-variable limit. */
        const val CHUNK = 500
    }
}
