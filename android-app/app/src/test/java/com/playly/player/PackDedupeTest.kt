package com.playly.player

import com.playly.player.data.db.TrackEntity
import com.playly.player.data.transfer.LibraryKey
import com.playly.player.data.transfer.PackDedupe
import com.playly.player.data.transfer.PackTrack
import com.playly.player.data.transfer.PlaylyPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackDedupeTest {
    private fun t(title: String, artist: String? = "A", fileName: String? = null, size: Long = 100, dur: Long = 200_000, sha: String? = null) =
        PackTrack(path = "tracks/$title", title = title, artist = artist, durationMs = dur, size = size, sha256 = sha, fileName = fileName)

    private fun lib(title: String, artist: String? = "A", fileName: String? = "x.mp3", size: Long = 1, dur: Long = 200_000, sha: String? = null) =
        LibraryKey(fileName, size, dur, title, artist, sha)

    private fun presentTitles(tracks: List<PackTrack>, library: List<LibraryKey>) =
        PackDedupe.split(tracks, library).present.map { it.title }

    @Test fun shaDecidesWhenBothKnown() {
        val library = listOf(lib("Song", sha = "ABC", fileName = "song.mp3", size = 100))
        assertEquals(listOf("Song"), presentTitles(listOf(t("Song", sha = "abc")), library))
        // Same name, size and title but a different hash: a different file.
        assertEquals(emptyList<String>(), presentTitles(listOf(t("Song", fileName = "song.mp3", sha = "def")), library))
    }

    @Test fun fileNameAndSize() {
        val library = listOf(lib("Other", fileName = "Song.MP3", size = 100))
        assertEquals(listOf("X"), presentTitles(listOf(t("X", artist = "B", fileName = "song.mp3", size = 100)), library))
        assertEquals(emptyList<String>(), presentTitles(listOf(t("X", artist = "B", fileName = "song.mp3", size = 101)), library))
        // A pack hash against a library track without one falls back to the other rules.
        assertEquals(listOf("X"), presentTitles(listOf(t("X", artist = "B", fileName = "song.mp3", sha = "f")), library))
    }

    @Test fun titleArtistDurationWithinTwoSeconds() {
        val library = listOf(lib("My  Song ", artist = "the band"))
        assertEquals(listOf("my song"), presentTitles(listOf(t("my song", artist = "The Band", dur = 201_900)), library))
        assertEquals(emptyList<String>(), presentTitles(listOf(t("my song", artist = "The Band", dur = 203_000)), library))
        assertEquals(emptyList<String>(), presentTitles(listOf(t("my song", artist = "Other")), library))
        assertEquals(emptyList<String>(), presentTitles(listOf(t("my song", artist = "the band", dur = 0)), library))
    }

    @Test fun duplicateInsidePackCountsOnce() {
        val r = PackDedupe.split(listOf(t("Song"), t("Song")), emptyList())
        assertEquals(1, r.new.size)
        assertEquals(1, r.present.size)
    }

    @Test fun keyFromEntity() {
        val e = TrackEntity(uri = "u", title = "T", artist = "A", durationMs = 5, sizeBytes = 9, fileName = "f.mp3",
            dateAdded = 0, dateModified = 0, searchKey = "t")
        assertEquals(LibraryKey("f.mp3", 9, 5, "T", "A"), LibraryKey.of(e))
    }

    @Test fun entryNamesAreSanitised() {
        val used = HashSet<String>()
        assertEquals("001 - AC_DC - Back_ In _Black_", PlaylyPack.baseName(0, 5, "AC/DC", "Back: In \"Black\"", used))
        assertEquals("002", PlaylyPack.baseName(1, 5, " ", null, used))
        assertEquals("0042 - A - B", PlaylyPack.baseName(41, 1200, "A", "B", HashSet()))
        val long = PlaylyPack.baseName(2, 5, "A".repeat(300), "B", used)
        assertTrue(long.length <= PlaylyPack.MAX_NAME)
        assertEquals("_", PlaylyPack.sanitize("..."))
        assertEquals("a b", PlaylyPack.sanitize(" a\t\nb. "))
        assertEquals("mp3", PlaylyPack.extension("x.Song.MP3"))
        assertEquals(null, PlaylyPack.extension("noext"))
        assertEquals("flac", PlaylyPack.entry("", "x", PlaylyPack.extension("a.flac")).substringAfter('.'))
    }

    @Test fun entryNamesAreUnique() {
        val used = HashSet<String>()
        val first = PlaylyPack.baseName(0, 1, "A", "B", used)
        // Same index twice (e.g. a caller reusing numbers): case-insensitive clash gets a suffix.
        val second = PlaylyPack.baseName(0, 1, "a", "b", used)
        assertEquals("001 - A - B", first)
        assertEquals("001 - a - b (2)", second)
    }
}
