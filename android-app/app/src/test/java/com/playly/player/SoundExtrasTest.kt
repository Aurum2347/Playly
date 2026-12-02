package com.playly.player

import com.playly.player.core.ArtworkTint
import com.playly.player.playback.CrossfadeRules
import com.playly.player.playback.audio.SpectrumAnalyzer
import com.playly.player.ui.screens.settings.responseCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** Stage 10: equaliser picture (spectrum, response curve) and the crossfade rules. */
class SoundExtrasTest {
    @Test
    fun spectrumPeaksAtTheBarOfAPureTone() {
        val analyzer = SpectrumAnalyzer(bars = 48, size = 2048)
        val rate = 48_000
        val samples = FloatArray(2048) { i -> (0.8 * sin(2 * PI * 1000.0 * i / rate)).toFloat() }
        repeat(5) { analyzer.update(samples, rate, 1 / 60f) }
        val levels = analyzer.output
        val loudest = levels.indices.maxBy { levels[it] }
        // 1 kHz on a 20 Hz - 20 kHz log axis sits at log(50) / log(1000) = 0.566 of the width.
        assertEquals(27, loudest)
        assertTrue(levels[loudest] > 0.9f)
        assertTrue(levels[5] < 0.3f)
        repeat(120) { analyzer.decay(1 / 60f) }
        assertTrue(analyzer.isSilent)
    }

    @Test
    fun responseCurveFollowsTheBands() {
        val flat = responseCurve(List(15) { 0f })
        assertTrue(flat.all { kotlin.math.abs(it) < 0.01f })
        val bass = responseCurve(List(15) { if (it == 0) 12f else 0f })
        // Band 0 is a low shelf at 25 Hz: past its corner (half gain), not yet the full 12 dB at 20 Hz.
        assertTrue(bass.first() > 6f)
        assertTrue(bass.first() > bass[bass.size / 4])
        assertTrue(kotlin.math.abs(bass.last()) < 0.5f)
        // A peaking band reaches about its full gain at its centre and stays local.
        val mid = responseCurve(List(15) { if (it == 8) 12f else 0f })
        assertTrue(mid.max() > 11f)
        assertTrue(kotlin.math.abs(mid.first()) < 0.5f && kotlin.math.abs(mid.last()) < 0.5f)
    }

    @Test
    fun crossfadeKeepsEqualPowerAndSkipsShortTracks() {
        for (p in listOf(0f, 0.25f, 0.5f, 0.9f, 1f)) {
            val a = CrossfadeRules.incoming(p)
            val b = CrossfadeRules.outgoing(p)
            assertEquals(1f, a * a + b * b, 1e-4f)
        }
        assertEquals(0f, CrossfadeRules.incoming(0f), 1e-6f)
        assertEquals(1f, CrossfadeRules.incoming(1f), 1e-6f)
        assertTrue(CrossfadeRules.fits(durationMs = 180_000, fadeMs = 6_000))
        assertFalse(CrossfadeRules.fits(durationMs = 12_000, fadeMs = 6_000))
        assertFalse(CrossfadeRules.fits(durationMs = 180_000, fadeMs = 0))
    }

    @Test
    fun coverAccentKeepsTheHueAndSkipsGreyCovers() {
        val red = ArtworkTint.hsvToArgb(0f, 0.5f, 0.6f)
        val dark = ArtworkTint.accentFrom(red, darkTheme = true)!!
        val hsv = ArtworkTint.rgbToHsv(((dark shr 16) and 0xFF).toFloat(), ((dark shr 8) and 0xFF).toFloat(), (dark and 0xFF).toFloat())
        assertEquals(0f, hsv[0], 2f)
        assertTrue(hsv[2] > 0.9f)
        val light = ArtworkTint.accentFrom(red, darkTheme = false)!!
        assertTrue((light and 0xFF) < (dark and 0xFF))
        assertEquals(null, ArtworkTint.accentFrom(ArtworkTint.hsvToArgb(200f, 0.05f, 0.6f), darkTheme = true))
    }
}
