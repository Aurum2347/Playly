package com.playly.player

import com.playly.player.data.library.DetailUnits
import com.playly.player.data.library.FormatInfo
import com.playly.player.data.library.TrackDetailsFormat
import com.playly.player.ui.actions.TrackCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** 2.1 stage 5: the pure text of the track details card. */
class TrackDetails5Test {
    private val en = DetailUnits()
    private val ru = Locale.forLanguageTag("ru")
    private val ruUnits = DetailUnits(kbps = "%1\$d кбит/с", khz = "%1\$s кГц", bits = "%1\$d бит", megabytes = "%1\$s МБ")

    @Test
    fun bitrateText() {
        assertEquals("320 kbps", TrackDetailsFormat.bitrate(320_000, en, Locale.US))
        assertEquals("129 kbps", TrackDetailsFormat.bitrate(128_500, en, Locale.US))
        assertEquals("256 кбит/с", TrackDetailsFormat.bitrate(256_000, ruUnits, ru))
        assertNull(TrackDetailsFormat.bitrate(null, en, Locale.US))
        assertNull(TrackDetailsFormat.bitrate(0, en, Locale.US))
    }

    @Test
    fun sampleRateAndBitDepth() {
        assertEquals("44.1 kHz · 16-bit", TrackDetailsFormat.quality(44_100, 16, en, Locale.US))
        assertEquals("44,1 кГц · 24 бит", TrackDetailsFormat.quality(44_100, 24, ruUnits, ru))
        assertEquals("48 kHz", TrackDetailsFormat.quality(48_000, null, en, Locale.US))
        assertEquals("24-bit", TrackDetailsFormat.quality(null, 24, en, Locale.US))
        assertNull(TrackDetailsFormat.quality(null, 0, en, Locale.US))
    }

    @Test
    fun fileSize() {
        assertNull(TrackDetailsFormat.size(0, en, Locale.US))
        assertEquals("512 B", TrackDetailsFormat.size(512, en, Locale.US))
        assertEquals("1.5 kB", TrackDetailsFormat.size(1_500, en, Locale.US))
        assertEquals("8.4 MB", TrackDetailsFormat.size(8_400_000, en, Locale.US))
        assertEquals("8,4 МБ", TrackDetailsFormat.size(8_400_000, ruUnits, ru))
        assertEquals("124 MB", TrackDetailsFormat.size(123_800_000, en, Locale.US))
        assertEquals("1 MB", TrackDetailsFormat.size(999_990, en, Locale.US))
        assertEquals("1.2 GB", TrackDetailsFormat.size(1_230_000_000, en, Locale.US))
    }

    @Test
    fun listeningTime() {
        assertNull(TrackDetailsFormat.listened(0, en, Locale.US))
        assertNull(TrackDetailsFormat.listened(999, en, Locale.US))
        assertEquals("45 s", TrackDetailsFormat.listened(45_400, en, Locale.US))
        assertEquals("12 min", TrackDetailsFormat.listened(12 * 60_000L + 30_000, en, Locale.US))
        assertEquals("2 h", TrackDetailsFormat.listened(2 * 3_600_000L + 20_000, en, Locale.US))
        assertEquals("1 h 5 min", TrackDetailsFormat.listened((3600 + 5 * 60 + 12) * 1000L, en, Locale.US))
    }

    @Test
    fun lastPlayed() {
        val today = 20_000L
        val date: (java.time.LocalDate) -> String = { it.toString() }
        assertNull(TrackDetailsFormat.lastPlayed(null, today, en, date))
        assertEquals("Today", TrackDetailsFormat.lastPlayed(today, today, en, date))
        assertEquals("Yesterday", TrackDetailsFormat.lastPlayed(today - 1, today, en, date))
        assertEquals(java.time.LocalDate.ofEpochDay(today - 2).toString(), TrackDetailsFormat.lastPlayed(today - 2, today, en, date))
        // A day after "today" (the clock moved back) still shows a date, not "Today".
        assertEquals(java.time.LocalDate.ofEpochDay(today + 1).toString(), TrackDetailsFormat.lastPlayed(today + 1, today, en, date))
    }

    @Test
    fun formatPathAndDash() {
        assertEquals(FormatInfo("FLAC", null), TrackDetailsFormat.format("a.flac", "audio/flac", "audio/flac"))
        assertEquals(FormatInfo("M4A", "AAC"), TrackDetailsFormat.format("a.m4a", "audio/mp4", "audio/mp4a-latm"))
        assertEquals(FormatInfo("MPEG", null), TrackDetailsFormat.format("noext", "audio/mpeg", null))
        assertEquals(FormatInfo("MP3", null), TrackDetailsFormat.format("noext", null, "audio/mpeg"))
        assertEquals(FormatInfo(null, null), TrackDetailsFormat.format("noext", null, null))
        assertEquals("Music/Album/Song.flac", TrackDetailsFormat.path("Music/Album/", "Song.flac"))
        assertEquals("Song.flac", TrackDetailsFormat.path(" ", "Song.flac"))
        assertEquals(TrackDetailsFormat.DASH, TrackDetailsFormat.orDash(null))
        assertEquals(TrackDetailsFormat.DASH, TrackDetailsFormat.orDash(" "))
        assertEquals("x", TrackDetailsFormat.orDash("x"))
    }

    @Test
    fun copyToastOnlyBelowAndroid13() {
        assertTrue(TrackCopy.ownToast(32, copied = true))
        assertFalse(TrackCopy.ownToast(33, copied = true))
        assertTrue(TrackCopy.ownToast(34, copied = false))
    }
}
