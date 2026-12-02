package com.playly.player.data.library

import com.playly.player.core.SearchText
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.db.TrackOverrideEntity

/** The six facts the in-app tag editor (stage 8 batch C) can change. */
data class TrackInfo(
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
) {
    /** Blank text becomes null, numbers outside a sane range are dropped. */
    fun cleaned(): TrackInfo = TrackInfo(
        title = title.trim().take(MAX_LENGTH),
        artist = artist.clean(),
        album = album.clean(),
        genre = genre.clean(),
        year = year?.takeIf { it in 1..9999 },
        trackNumber = trackNumber?.takeIf { it in 1..9999 },
    )

    val isValid: Boolean get() = title.isNotBlank()

    companion object {
        const val MAX_LENGTH = 200

        fun of(track: TrackEntity) =
            TrackInfo(track.title, track.artist, track.album, track.genre, track.year, track.trackNumber)

        private fun String?.clean(): String? = this?.trim()?.take(MAX_LENGTH)?.takeIf { it.isNotEmpty() }
    }
}

/**
 * Tags the user changed inside the app; the audio file is never touched. The tracks table holds
 * the effective values (so lists, sorting and search see them with no extra joins), and an
 * override row remembers which fields differ and what the file says, for "reset" and rescans.
 * A text override of "" and a number override of 0 mean "cleared".
 */
object TagOverrides {
    /** What the file says, as remembered by [override]. */
    fun fileInfo(override: TrackOverrideEntity) = TrackInfo(
        override.fileTitle, override.fileArtist, override.fileAlbum, override.fileGenre, override.fileYear, override.fileTrackNumber,
    )

    /** The values shown when [override] is on top of the file's [file] tags. */
    fun effective(file: TrackInfo, override: TrackOverrideEntity?): TrackInfo {
        if (override == null) return file
        return TrackInfo(
            title = override.title?.takeIf { it.isNotBlank() } ?: file.title,
            artist = text(override.artist, file.artist),
            album = text(override.album, file.album),
            genre = text(override.genre, file.genre),
            year = number(override.year, file.year),
            trackNumber = number(override.trackNumber, file.trackNumber),
        )
    }

    /**
     * The override that turns [file] into [edited]: only fields that differ are kept. Null when
     * nothing differs, so the row can be deleted.
     */
    fun build(trackId: Long, file: TrackInfo, edited: TrackInfo, now: Long): TrackOverrideEntity? {
        val e = edited.cleaned()
        if (!e.isValid) return null
        val o = TrackOverrideEntity(
            trackId = trackId,
            title = e.title.takeIf { it != file.title },
            artist = if (e.artist != file.artist) e.artist.orEmpty() else null,
            album = if (e.album != file.album) e.album.orEmpty() else null,
            genre = if (e.genre != file.genre) e.genre.orEmpty() else null,
            year = if (e.year != file.year) e.year ?: 0 else null,
            trackNumber = if (e.trackNumber != file.trackNumber) e.trackNumber ?: 0 else null,
            fileTitle = file.title,
            fileArtist = file.artist,
            fileAlbum = file.album,
            fileGenre = file.genre,
            fileYear = file.year,
            fileTrackNumber = file.trackNumber,
            updatedAt = now,
        )
        return o.takeIf { it.hasChanges }
    }

    /** [track] showing [info]; the search key follows. */
    fun withInfo(track: TrackEntity, info: TrackInfo): TrackEntity = track.copy(
        title = info.title,
        artist = info.artist,
        album = info.album,
        genre = info.genre,
        year = info.year,
        trackNumber = info.trackNumber,
        searchKey = SearchText.key(info.title, info.artist, info.album),
    )

    /** [track] as stored (already effective) with [override] applied again; a no-op when in sync. */
    fun apply(track: TrackEntity, override: TrackOverrideEntity): TrackEntity {
        val shown = withInfo(track, effective(fileInfo(override), override))
        return if (shown == track) track else shown
    }

    /**
     * A scan read the file again and found [fresh] tags: the override remembers them, and the
     * row shows the user's fields on top of them. Fields the user never changed follow the file.
     */
    fun onFileRead(fresh: TrackEntity, override: TrackOverrideEntity): Pair<TrackEntity, TrackOverrideEntity> {
        val file = TrackInfo.of(fresh)
        val remembered = override.copy(
            fileTitle = file.title,
            fileArtist = file.artist,
            fileAlbum = file.album,
            fileGenre = file.genre,
            fileYear = file.year,
            fileTrackNumber = file.trackNumber,
        )
        return withInfo(fresh, effective(file, remembered)) to remembered
    }

    /**
     * A backup's [incoming] fields on top of the track (restore only adds: fields the backup
     * leaves alone keep the [existing] override). The row to store and the override, or null
     * for the override when nothing differs from the file any more.
     */
    fun restored(
        track: TrackEntity,
        existing: TrackOverrideEntity?,
        incoming: TrackOverrideEntity,
        now: Long,
    ): Pair<TrackEntity, TrackOverrideEntity?> {
        val file = existing?.let(::fileInfo) ?: TrackInfo.of(track)
        val combined = incoming.copy(
            title = incoming.title ?: existing?.title,
            artist = incoming.artist ?: existing?.artist,
            album = incoming.album ?: existing?.album,
            genre = incoming.genre ?: existing?.genre,
            year = incoming.year ?: existing?.year,
            trackNumber = incoming.trackNumber ?: existing?.trackNumber,
        )
        val next = build(track.id, file, effective(file, combined), now)
        return (if (next == null) withInfo(track, file) else apply(track, next)) to next
    }

    /** [track] back to the file's tags. */
    fun reset(track: TrackEntity, override: TrackOverrideEntity): TrackEntity = withInfo(track, fileInfo(override))

    /** True when a scanned row came from reading the file, not from reusing the stored row. */
    fun isFreshRead(stored: TrackEntity, scanned: TrackEntity): Boolean =
        stored.uri != scanned.uri || stored.dateModified != scanned.dateModified || stored.sizeBytes != scanned.sizeBytes

    private fun text(override: String?, file: String?): String? = when (override) {
        null -> file
        "" -> null
        else -> override
    }

    private fun number(override: Int?, file: Int?): Int? = when (override) {
        null -> file
        0 -> null
        else -> override
    }
}
