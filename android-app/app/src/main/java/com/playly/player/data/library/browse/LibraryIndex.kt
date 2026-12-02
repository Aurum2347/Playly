package com.playly.player.data.library.browse

import com.playly.player.core.SearchText
import com.playly.player.data.db.BrowseTrack
import com.playly.player.data.db.TrackListItem

/**
 * The library's tracks with their search keys, and its albums (for "Cover from tracks").
 * Built off the main thread from one query; pure Kotlin, so the rules are unit-tested.
 * [tracks] keep the database (title) order.
 */
class LibraryIndex private constructor(
    val tracks: List<TrackListItem>,
    private val searchKeys: Map<Long, String>,
    /** By title, then artist. */
    val albums: List<AlbumGroup>,
) {
    /** Tracks whose title, artist or album contains [query]; keeps the order of [list]. */
    fun filterTracks(list: List<TrackListItem>, query: String): List<TrackListItem> {
        val key = SearchText.normalize(query)
        if (key.isEmpty()) return list
        return list.filter { searchKeys[it.id]?.contains(key) == true }
    }

    companion object {
        fun build(rows: List<BrowseTrack>): LibraryIndex {
            val albumRows = LinkedHashMap<String, MutableList<BrowseTrack>>()
            for (row in rows) {
                albumKey(row.track.album, row.albumArtist, row.folderPath)?.let { albumRows.getOrPut(it, ::ArrayList) += row }
            }
            return LibraryIndex(
                tracks = rows.map { it.track },
                searchKeys = rows.associate { it.track.id to it.searchKey },
                albums = albumRows.map { (key, list) -> album(key, list) }.sortedWith(albumOrder),
            )
        }

        private fun album(key: String, rows: List<BrowseTrack>): AlbumGroup {
            val albumArtist = rows.firstNotNullOfOrNull { it.albumArtist?.takeIf(String::isNotBlank) }
            val artists = rows.mapNotNull { it.track.artist?.takeIf(String::isNotBlank) }.distinctBy { SearchText.normalize(it) }
            return AlbumGroup(
                key = key,
                name = rows.first().track.album,
                tracks = rows.sortedWith(inAlbumOrder).map { it.track },
                artist = albumArtist ?: artists.singleOrNull(),
            )
        }

        /** Disc, then track number; unnumbered tracks keep their (title) order after numbered ones. */
        private val inAlbumOrder: Comparator<BrowseTrack> =
            compareBy<BrowseTrack, Int?>(nullsLast()) { it.track.discNumber ?: if (it.track.trackNumber != null) 1 else null }
                .thenBy(nullsLast()) { it.track.trackNumber }
    }
}
