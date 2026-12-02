package com.playly.player

import com.playly.player.data.library.TrackDetailsRules
import com.playly.player.playback.LevelTags
import com.playly.player.playback.SleepTimerRules
import com.playly.player.playback.audio.LoudnessMeter
import com.playly.player.playback.audio.LoudnessRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** Playly Android 2.1, stage 8 batch B: sleep timer, track details, levelling. */
class Stage8bTest {
    // --- Sleep timer ---

    @Test
    fun sleepPresetsAndLongFade() {
        assertEquals(listOf(15, 30, 45, 60), SleepTimerRules.PRESET_MINUTES)
        assertEquals(30_000L, SleepTimerRules.fadeMs(60 * 60_000L))
        // Half-way through the fade the volume is a quarter (squared curve), silent at the deadline.
        assertEquals(0.25f, SleepTimerRules.volumeAt(15_000, 30_000), 1e-6f)
        assertEquals(1f, SleepTimerRules.volumeAt(31_000, 30_000), 0f)
        assertEquals(0f, SleepTimerRules.volumeAt(0, 30_000), 0f)
    }

    @Test
    fun customPickerSnapsToTheGrid() {
        assertEquals(25, SleepTimerRules.stepCustom(20, 1))
        assertEquals(15, SleepTimerRules.stepCustom(20, -1))
        assertEquals(10, SleepTimerRules.stepCustom(7, 1))
        assertEquals(5, SleepTimerRules.stepCustom(7, -1))
        assertEquals(1, SleepTimerRules.stepCustom(5, -1))
        assertEquals(1, SleepTimerRules.stepCustom(1, -1))
        assertEquals(5, SleepTimerRules.stepCustom(1, 1))
        assertEquals(SleepTimerRules.CUSTOM_MAX, SleepTimerRules.stepCustom(SleepTimerRules.CUSTOM_MAX, 1))
        assertEquals(SleepTimerRules.CUSTOM_MAX * 60_000L, SleepTimerRules.start(0, SleepTimerRules.CUSTOM_MAX).totalMs)
    }

    @Test
    fun endOfTrackRemainingFollowsSpeed() {
        assertEquals(60_000L, SleepTimerRules.trackRemainingMs(120_000, 180_000, 1f))
        assertEquals(30_000L, SleepTimerRules.trackRemainingMs(120_000, 180_000, 2f))
        assertEquals(0L, SleepTimerRules.trackRemainingMs(200_000, 180_000, 1f))
        assertNull(SleepTimerRules.trackRemainingMs(0, -1, 1f))
        assertEquals(60_000L, SleepTimerRules.trackRemainingMs(120_000, 180_000, Float.NaN))
        assertEquals(30_000L, SleepTimerRules.trackFadeMs(180_000))
        assertEquals(10_000L, SleepTimerRules.trackFadeMs(20_000))
        assertEquals(0L, SleepTimerRules.trackFadeMs(-1))
    }

    // --- Track details ---

    @Test
    fun codecNames() {
        assertEquals("FLAC", TrackDetailsRules.codecName("audio/flac"))
        assertEquals("AAC", TrackDetailsRules.codecName("audio/mp4a-latm"))
        assertEquals("MP3", TrackDetailsRules.codecName(" AUDIO/MPEG "))
        assertEquals("Opus", TrackDetailsRules.codecName("audio/opus"))
        assertEquals("WAV", TrackDetailsRules.codecName("audio/x-wav"))
        assertNull(TrackDetailsRules.codecName(null))
        assertNull(TrackDetailsRules.codecName(" "))
    }

    @Test
    fun bitrateReadOrEstimated() {
        assertEquals(320_000 to false, TrackDetailsRules.bitrate(320_000, 1, 1))
        // 4 MB over 100 s = 320 kbit/s.
        assertEquals(320_000 to true, TrackDetailsRules.bitrate(null, 4_000_000, 100_000))
        assertEquals(320_000 to true, TrackDetailsRules.bitrate(-5, 4_000_000, 100_000))
        assertNull(TrackDetailsRules.bitrate(null, 0, 100_000))
        assertEquals(320, TrackDetailsRules.kbps(320_000))
        assertEquals(129, TrackDetailsRules.kbps(128_500))
    }

    @Test
    fun sampleRate() {
        assertEquals("44.1", TrackDetailsRules.khz(44_100, Locale.US))
        assertEquals("44,1", TrackDetailsRules.khz(44_100, Locale.forLanguageTag("ru")))
        assertEquals("48", TrackDetailsRules.khz(48_000, Locale.US))
    }

    // --- Volume levelling ---

    @Test
    fun replayGainParsing() {
        assertEquals(-6.54, LoudnessRules.parseReplayGain("-6.54 dB")!!, 1e-9)
        assertEquals(2.1, LoudnessRules.parseReplayGain("+2.1dB")!!, 1e-9)
        assertEquals(-6.54, LoudnessRules.parseReplayGain("-6,54")!!, 1e-9)
        assertNull(LoudnessRules.parseReplayGain("loud"))
        assertNull(LoudnessRules.parseReplayGain("-999 dB"))
        assertEquals(-6.0, LoudnessRules.parseR128("-1536")!!, 1e-9)
        assertNull(LoudnessRules.parseR128("-6 dB"))
    }

    @Test
    fun gainOnlyCutsAndIsClamped() {
        // A -8 LUFS master is cut by 8 dB to reach -16.
        assertEquals(-8.0, LoudnessRules.gainDb(-8.0), 1e-9)
        // Quieter than the target: played as it is, never boosted (no clipping possible).
        assertEquals(0.0, LoudnessRules.gainDb(-22.0), 1e-9)
        assertEquals(LoudnessRules.MAX_CUT_DB, LoudnessRules.gainDb(5.0), 1e-9)
        assertEquals(0.0, LoudnessRules.gainDb(null), 1e-9)
        assertEquals(0.0, LoudnessRules.gainDb(Double.NaN), 1e-9)
        assertEquals(0.5012f, LoudnessRules.volumeFor(-10.0), 1e-3f)
        assertEquals(1f, LoudnessRules.volumeFor(-30.0), 0f)
    }

    @Test
    fun tagsPreferTrackGain() {
        val rg = listOf("replaygain_album_gain" to "-3 dB", "REPLAYGAIN_TRACK_GAIN" to "-6.00 dB")
        // RG reference -18: a -6 dB gain means the track is at -12 LUFS.
        assertEquals(-12.0, LevelTags.loudness(rg)!!, 1e-9)
        assertEquals(-17.0, LevelTags.loudness(listOf("R128_TRACK_GAIN" to "-1536"))!!, 1e-9)
        assertEquals(-15.0, LevelTags.loudness(listOf("REPLAYGAIN_ALBUM_GAIN" to "-3 dB"))!!, 1e-9)
        assertNull(LevelTags.loudness(listOf("TITLE" to "x", "REPLAYGAIN_TRACK_GAIN" to null)))
    }

    @Test
    fun gatingDropsSilence() {
        val loud = List(10) { 0.1 }
        val withSilence = loud + List(10) { 0.0 } + List(5) { 1e-9 }
        assertEquals(LoudnessRules.lufs(0.1), LoudnessRules.gatedLoudness(withSilence)!!, 1e-9)
        assertNull(LoudnessRules.gatedLoudness(List(5) { 0.0 }))
    }

    @Test
    fun meterReadsAFullScaleSineAsAboutMinusThreeLufs() {
        val rate = 48_000
        val meter = LoudnessMeter(rate, 1)
        val buf = FloatArray(rate * 3)
        for (i in buf.indices) buf[i] = sin(2 * PI * 997.0 * i / rate).toFloat()
        meter.feed(buf, buf.size)
        val lufs = meter.result()
        assertNotNull(lufs)
        // BS.1770: a 0 dBFS 997 Hz sine in one channel reads -3.01 LUFS.
        assertEquals(-3.01, lufs!!, 0.15)
        assertTrue(meter.blockCount > 20)
    }
}
