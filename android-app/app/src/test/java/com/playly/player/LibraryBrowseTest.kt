package com.playly.player

import com.playly.player.data.db.BrowseTrack
import com.playly.player.data.db.TrackListItem
import com.playly.player.data.library.browse.LibraryIndex
import com.playly.player.data.library.browse.albumKey
import com.playly.player.playback.PlaybackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The library index: albums (for "Cover from tracks") and the track filter. */
class LibraryBrowseTest {
    private fun row(
        id: Long,
        title: String,
        artist: String? = null,
        album: String? = null,
        albumArtist: String? = null,
        genre: String? = null,
        year: Int? = null,
        folder: String? = null,
        track: Int? = null,
        disc: Int? = null,
        added: Long = 0,
    ) = BrowseTrack(
        track = TrackListItem(
            id = id, uri = "content://doc/$id", mediaStoreId = null, albumId = null, title = title, artist = artist, album = album,
            durationMs = 1_000, sizeBytes = 0, dateModified = 0, dateAdded = added, trackNumber = track, discNumber = disc,
        ),
        albumArtist = albumArtist,
        genre = genre,
        year = year,
        folderPath = folder,
        searchKey = listOfNotNull(title, artist, album).joinToString(" ").lowercase(),
    )

    @Test
    fun albumsGroupByTitleAndAlbumArtistIgnoringCase() {
        val index = LibraryIndex.build(
            listOf(
                row(1, "b", artist = "A", album = "Night", albumArtist = "A", track = 2),
                row(2, "a", artist = "A", album = "night", albumArtist = "a", track = 1),
                row(3, "c", artist = "B", album = "Night", albumArtist = "B"),
                row(4, "d", artist = "C"),
            ),
        )
        assertEquals(2, index.albums.size)
        val first = index.albums.first { it.artist == "A" }
        // Track number order inside the album, not title order.
        assertEquals(listOf(2L, 1L), first.tracks.map { it.id })
        assertFalse(index.albums.any { album -> album.tracks.any { it.id == 4L } })
    }

    @Test
    fun withoutAlbumArtistTheFolderDecidesAndDiscFoldersMerge() {
        val index = LibraryIndex.build(
            listOf(
                row(1, "a", artist = "X", album = "Greatest Hits", folder = "Music/X"),
                row(2, "b", artist = "Y", album = "Greatest Hits", folder = "Music/Y"),
                row(3, "c", artist = "P", album = "Mix", folder = "Music/Mix/CD1", disc = 1),
                row(4, "d", artist = "Q", album = "Mix", folder = "Music/Mix/CD 2", disc = 2),
            ),
        )
        assertEquals(2, index.albums.count { it.name == "Greatest Hits" })
        val mix = index.albums.single { it.name == "Mix" }
        assertEquals(listOf(3L, 4L), mix.tracks.map { it.id })
        // Several artists and no album artist: no single artist to show.
        assertNull(mix.artist)
        // The key ignores case and the disc sub-folder.
        assertEquals(mix.key, albumKey("MIX", null, "Music/Mix/CD 2"))
    }

    @Test
    fun albumsAreInTitleThenArtistOrder() {
        val index = LibraryIndex.build(
            listOf(
                row(1, "a", artist = "B", album = "Old", albumArtist = "B"),
                row(2, "b", artist = "A", album = "New", albumArtist = "A"),
                row(3, "c", artist = "C", album = "Undated", albumArtist = "C"),
                row(4, "d", artist = "A", album = "old", albumArtist = "A"),
            ),
        )
        assertEquals(listOf("New", "old", "Old", "Undated"), index.albums.map { it.name })
        assertEquals(listOf("A", "A", "B", "C"), index.albums.map { it.artist })
    }

    @Test
    fun trackFilterKeepsTheShownOrder() {
        val index = LibraryIndex.build(listOf(row(1, "Alpha", artist = "Echo"), row(2, "Beta", artist = "x"), row(3, "Gamma echo")))
        val reversed = index.tracks.reversed()
        assertEquals(listOf(3L, 1L), index.filterTracks(reversed, " ECHO ").map { it.id })
        assertEquals(reversed, index.filterTracks(reversed, "  "))
    }

    @Test
    fun newPlaybackSourcesRoundTrip() {
        val source = PlaybackSource(PlaybackSource.Kind.Album, "Night")
        assertEquals(source, PlaybackSource.parse(source.kind.name, source.label))
        assertEquals(PlaybackSource.Kind.Folder, PlaybackSource.parse("Folder", null)?.kind)
    }
}
