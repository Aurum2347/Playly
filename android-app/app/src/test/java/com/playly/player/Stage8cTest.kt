package com.playly.player

import androidx.compose.ui.geometry.Rect
import com.playly.player.core.SearchText
import com.playly.player.data.backup.BackupFile
import com.playly.player.data.backup.BackupTagOverride
import com.playly.player.data.backup.BackupTrack
import com.playly.player.data.db.TrackEntity
import com.playly.player.data.db.TrackOverrideEntity
import com.playly.player.data.library.TagOverrides
import com.playly.player.data.library.TrackInfo
import com.playly.player.data.lyrics.LrcParser
import com.playly.player.data.lyrics.LyricLine
import com.playly.player.data.settings.AccentColors
import com.playly.player.data.settings.AccentGradient
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.ThemePreset
import com.playly.player.data.settings.ThemePresets
import com.playly.player.ui.player.FlightMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playly Android 2.1, stage 8 batch C: in-app tags, lyrics line lookup, themes, cover flight. */
class Stage8cTest {
    private fun track(
        title: String = "Song",
        artist: String? = "Band",
        album: String? = "LP",
        year: Int? = 2001,
        number: Int? = 3,
        modified: Long = 10,
    ) = TrackEntity(
        id = 7, uri = "content://doc/7", title = title, artist = artist, album = album, genre = "Rock", year = year,
        trackNumber = number, fileName = "song.mp3", dateAdded = 1, dateModified = modified, sizeBytes = 100,
        searchKey = SearchText.key(title, artist, album),
    )

    @Test
    fun overrideKeepsOnlyChangedFields() {
        val file = TrackInfo.of(track())
        val o = TagOverrides.build(7, file, file.copy(title = "Mine", year = 1999), now = 5)!!
        assertEquals("Mine", o.title)
        assertEquals(1999, o.year)
        assertNull(o.artist)
        assertNull(o.album)
        assertNull(o.genre)
        assertNull(o.trackNumber)
        assertEquals("Song", o.fileTitle)
        assertNull(TagOverrides.build(7, file, file.copy(title = "  Song "), now = 5))
        assertNull(TagOverrides.build(7, file, file.copy(title = " "), now = 5))
    }

    @Test
    fun clearedFieldsAreStoredAndShownAsEmpty() {
        val file = TrackInfo.of(track())
        val o = TagOverrides.build(7, file, file.copy(artist = " ", year = null), now = 5)!!
        assertEquals("", o.artist)
        assertEquals(0, o.year)
        val shown = TagOverrides.effective(file, o)
        assertNull(shown.artist)
        assertNull(shown.year)
        assertEquals("LP", shown.album)
    }

    @Test
    fun applyUpdatesSearchKeyAndIsIdempotent() {
        val row = track()
        val o = TagOverrides.build(7, TrackInfo.of(row), TrackInfo.of(row).copy(title = "Ёлка", artist = "Другие"), now = 5)!!
        val shown = TagOverrides.apply(row, o)
        assertEquals("Ёлка", shown.title)
        assertEquals(SearchText.key("Ёлка", "Другие", "LP"), shown.searchKey)
        assertEquals(shown, TagOverrides.apply(shown, o))
        assertEquals(row.copy(searchKey = row.searchKey), TagOverrides.reset(shown, o))
    }

    @Test
    fun rescanKeepsOverridesAndFollowsTheFileElsewhere() {
        val row = track()
        val o = TagOverrides.build(7, TrackInfo.of(row), TrackInfo.of(row).copy(title = "Mine"), now = 5)!!
        val fresh = track(title = "Song (Remaster)", album = "LP 2", modified = 20)
        assertTrue(TagOverrides.isFreshRead(TagOverrides.apply(row, o), fresh))
        assertFalse(TagOverrides.isFreshRead(row, row.copy(title = "Mine")))
        val (shown, remembered) = TagOverrides.onFileRead(fresh, o)
        assertEquals("Mine", shown.title)
        assertEquals("LP 2", shown.album)
        assertEquals("Song (Remaster)", remembered.fileTitle)
        assertEquals("LP 2", remembered.fileAlbum)
        assertEquals("Song (Remaster)", TagOverrides.reset(shown, remembered).title)
    }

    @Test
    fun backupRestoreAddsToTheExistingOverride() {
        val row = track()
        val existing = TagOverrides.build(7, TrackInfo.of(row), TrackInfo.of(row).copy(genre = "Jazz"), now = 5)!!
        val current = TagOverrides.apply(row, existing)
        val incoming = TrackOverrideEntity(trackId = 7, title = "From backup", fileTitle = "ignored", updatedAt = 0)
        val (shown, next) = TagOverrides.restored(current, existing, incoming, now = 9)
        assertEquals("From backup", shown.title)
        assertEquals("Jazz", shown.genre)
        assertEquals("Song", next!!.fileTitle)
        // A backup that only repeats the file's own tags leaves no override.
        val same = TrackOverrideEntity(trackId = 7, title = "Song", fileTitle = "x", updatedAt = 0)
        assertNull(TagOverrides.restored(row, null, same, now = 9).second)
    }

    @Test
    fun backupFileCarriesTagOverrides() {
        val file = BackupFile(
            format = BackupFile.FORMAT,
            tagOverrides = listOf(BackupTagOverride(BackupTrack(path = "a/b.mp3", title = "Song"), title = "Mine", year = 0)),
        )
        val text = BackupFile.json.encodeToString(BackupFile.serializer(), file)
        val back = BackupFile.json.decodeFromString(BackupFile.serializer(), text)
        assertEquals(file.tagOverrides, back.tagOverrides)
        // Older backups have none.
        val old = BackupFile.json.decodeFromString(BackupFile.serializer(), "{\"format\":\"${BackupFile.FORMAT}\"}")
        assertTrue(old.tagOverrides.isEmpty())
    }

    @Test
    fun lrcCurrentLineLookup() {
        val lines = listOf(LyricLine(1_000, "a"), LyricLine(2_000, "b"), LyricLine(4_000, "c"))
        assertEquals(-1, LrcParser.activeLine(lines, 999))
        assertEquals(0, LrcParser.activeLine(lines, 1_000))
        assertEquals(1, LrcParser.activeLine(lines, 3_999))
        assertEquals(2, LrcParser.activeLine(lines, 60_000))
        assertEquals(-1, LrcParser.activeLine(emptyList(), 5))
        assertEquals(1_000L, LrcParser.msUntilNext(lines, 1_000))
        assertNull(LrcParser.msUntilNext(lines, 4_000))
    }

    @Test
    fun builtInThemesHaveGoodContrast() {
        assertTrue(ThemePresets.builtIn.size in 10..12)
        assertEquals(ThemePresets.builtIn.size, ThemePresets.builtIn.map { it.id }.toSet().size)
        for (theme in ThemePresets.builtIn) {
            assertTrue(theme.isBuiltIn)
            val fills = theme.gradientValue?.colors ?: listOf(theme.accent)
            assertFalse(theme.id, AccentColors.lowContrast(fills))
            val back = ThemePresets.backdropColors(theme) ?: listOf(0xFF0B0B0F.toInt())
            for (b in back) for (f in fills) {
                assertTrue("${theme.id} accent vs background", AccentColors.contrast(f, b) >= ThemePresets.MIN_ACCENT_CONTRAST)
            }
        }
    }

    @Test
    fun userThemesSurviveEncodingAndDropJunk() {
        val backdrop = BackdropStyle(kind = BackdropKind.Solid, dim = 0f, solidColor = 0xFF102030.toInt())
        val gradient = AccentGradient(listOf(0xFF8AB8FF.toInt(), 0xFFBBA6FF.toInt()), 45f)
        val mine = ThemePresets.fromCurrent("user:1", "  Night ", 0xFF8AB8FF.toInt(), gradient, backdrop)
        assertEquals("Night", mine.name)
        val text = ThemePresets.encode(listOf(mine, ThemePreset(id = "builtin:fake", name = "X", accent = 0)))
        val back = ThemePresets.decode(text)
        assertEquals(listOf(mine), back)
        assertTrue(ThemePresets.matches(back[0], 0xFF8AB8FF.toInt(), gradient, backdrop))
        assertFalse(ThemePresets.matches(back[0], 0xFF8AB8FF.toInt(), null, backdrop))
        assertTrue(ThemePresets.decode("not json").isEmpty())
        assertTrue(ThemePresets.decode(null).isEmpty())
    }

    @Test
    fun savingAThemeOfTheSameNameReplacesIt() {
        val a = ThemePreset(id = "user:1", name = "Night", accent = 1)
        val b = ThemePreset(id = "user:2", name = "Day", accent = 2)
        val c = ThemePreset(id = "user:3", name = "night", accent = 3)
        val list = ThemePresets.add(ThemePresets.add(listOf(a), b), c)
        assertEquals(listOf("user:3", "user:2"), list.map { it.id })
        assertEquals(listOf("user:2"), ThemePresets.remove(list, "user:3").map { it.id })
        val many = (1..20).fold(emptyList<ThemePreset>()) { acc, i -> ThemePresets.add(acc, ThemePreset(id = "u$i", name = "T$i", accent = i)) }
        assertEquals(ThemePresets.MAX_USER, many.size)
        assertNotNull(many.firstOrNull { it.id == "u20" })
    }

    @Test
    fun coverFlightInterpolatesBounds() {
        val mini = Rect(10f, 900f, 58f, 948f)
        val player = Rect(40f, 200f, 680f, 840f)
        assertEquals(mini, FlightMath.lerp(mini, player, 0f))
        assertEquals(player, FlightMath.lerp(mini, player, 1f))
        val mid = FlightMath.lerp(mini, player, 0.5f)
        assertEquals(25f, mid.left, 0.001f)
        assertEquals(550f, mid.top, 0.001f)
        assertEquals(344f, mid.width, 0.001f)
    }
}
