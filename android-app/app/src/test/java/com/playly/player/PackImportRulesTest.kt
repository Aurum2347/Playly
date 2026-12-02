package com.playly.player

import com.playly.player.data.transfer.LastImport
import com.playly.player.data.transfer.PackImportRules
import com.playly.player.data.transfer.PackManifest
import com.playly.player.data.transfer.PackPreview
import com.playly.player.data.transfer.PackTrack
import com.playly.player.data.transfer.PlaylyPack
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.2 S2c: pure rules of the `.playly` import. */
class PackImportRulesTest {
    private fun t(path: String, fileName: String? = null, lyrics: String? = null) =
        PackTrack(path = path, title = path, fileName = fileName, lyricsPath = lyrics)

    private fun manifest(title: String? = null, playlist: String? = null, tracks: List<PackTrack> = emptyList()) =
        PackManifest(PlaylyPack.FORMAT, PlaylyPack.VERSION, title = title, playlist = playlist, tracks = tracks)

    @Test fun packNameCheck() {
        assertTrue(PackImportRules.isPackName("Mix.playly"))
        assertTrue(PackImportRules.isPackName(" Party 2026.PLAYLY "))
        assertFalse(PackImportRules.isPackName(".playly"))
        assertFalse(PackImportRules.isPackName("Mix.playly.zip"))
        assertFalse(PackImportRules.isPackName("song.mp3"))
        assertFalse(PackImportRules.isPackName(null))
    }

    @Test fun packTypeOrName() {
        assertTrue(PackImportRules.looksLikePack(PlaylyPack.MIME, null))
        assertTrue(PackImportRules.looksLikePack("APPLICATION/X-PLAYLY-PACK", "x.bin"))
        assertTrue(PackImportRules.looksLikePack("application/octet-stream", "Mix.playly"))
        assertFalse(PackImportRules.looksLikePack("application/zip", "photos.zip"))
        assertFalse(PackImportRules.looksLikePack(null, null))
    }

    @Test fun playlistDefaultName() {
        val day = LocalDate.of(2026, 12, 2)
        assertEquals("Road", PackImportRules.defaultPlaylistName(manifest("Mix", " Road "), "Импорт", day))
        assertEquals("Mix", PackImportRules.defaultPlaylistName(manifest("Mix", "  "), "Импорт", day))
        assertEquals("Импорт 2026-12-02", PackImportRules.defaultPlaylistName(manifest(), "Импорт", day))
    }

    @Test fun fileNamePrefersOriginal() {
        assertEquals("My Song.flac", PackImportRules.fileNameOf(t("tracks/001 - A - My Song.flac", "My Song.flac")))
        assertEquals("My Song.flac", PackImportRules.fileNameOf(t("tracks/001.flac", "My Song")))
        assertEquals("x.mp3", PackImportRules.fileNameOf(t("tracks/001.mp3", "dir\\x.mp3")))
        assertEquals("001.mp3", PackImportRules.fileNameOf(t("tracks/001.mp3", "  ")))
        assertEquals("001.mp3", PackImportRules.fileNameOf(t("tracks/001.mp3", "..")))
    }

    @Test fun nameCollisions() {
        val taken = setOf("song.mp3", "song (2).mp3", "other.lrc")
        assertEquals("Song (3).mp3", PackImportRules.targetName("Song.mp3", false, taken))
        assertEquals("New.mp3", PackImportRules.targetName("New.mp3", true, taken))
        // The audio name is free, its lyrics name is not: both move on together.
        assertEquals("Other (2).mp3", PackImportRules.targetName("Other.mp3", true, taken))
        assertEquals("Other.mp3", PackImportRules.targetName("Other.mp3", false, taken))
        assertEquals("Song (2).lrc", PackImportRules.lyricsName("Song (2).mp3"))
        assertEquals("README.lrc", PackImportRules.lyricsName("README"))
    }

    @Test fun playlistInManifestOrder() {
        val m = manifest(tracks = listOf(t("b"), t("a"), t("c"), t("b")))
        assertEquals(listOf(2L, 1L), PackImportRules.playlistOrder(m, mapOf("a" to 1L, "b" to 2L)))
    }

    @Test fun includedSkipsPresentOnRequest() {
        val a = t("a"); val b = t("b"); val c = t("c")
        val p = PackPreview("content://x", manifest(tracks = listOf(a, b, c, a)), new = listOf(a, c), present = listOf(b))
        assertEquals(listOf("a", "c"), p.included(skipPresent = true).map { it.path })
        assertEquals(listOf("a", "b", "c"), p.included(skipPresent = false).map { it.path })
    }

    @Test fun undoRecordRoundTrip() {
        val r = LastImport(
            time = 1_764_000_000_000, files = listOf("content://t/document/a.mp3", "content://t/document/b (2).flac"),
            lyrics = listOf("content://t/document/a.lrc"), trackIds = listOf(5, 9), playlistId = 3,
            playlistName = "Road «trip»", folderName = "Music",
        )
        assertEquals(r, LastImport.decode(LastImport.encode(r)))
        assertEquals(2, r.count)
        val bare = LastImport(1, listOf("u"))
        assertEquals(bare, LastImport.decode(LastImport.encode(bare)))
        assertNull(LastImport.decode(LastImport.encode(LastImport(1, emptyList()))))
        assertNull(LastImport.decode("{broken"))
        assertEquals(listOf("u"), LastImport.decode("""{"time":1,"files":["u"],"future":true}""")?.files)
    }
}
