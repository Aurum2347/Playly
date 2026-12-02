package com.playly.player

import com.playly.player.data.playlists.BannerRules
import com.playly.player.data.playlists.PlaylistBanner
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.ParticleField
import com.playly.player.data.settings.ParticleKind
import com.playly.player.data.settings.ParticleRules
import com.playly.player.data.settings.VisualizerStyle
import com.playly.player.playback.audio.SpectrumAnalyzer
import com.playly.player.ui.player.VisualizerRules
import com.playly.player.widget.WidgetRules
import com.playly.player.widget.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** 2.1 stage 8, batch D: particles, player visualizer, playlist banner, widget. */
class Stage8dTest {
    // --- particles ---

    @Test
    fun particleWrapKeepsPositionsInsideTheMargin() {
        val m = ParticleRules.MARGIN
        assertEquals(0.5f, ParticleRules.wrap(0.5f), 1e-6f)
        assertEquals(1f + m - 0.01f, ParticleRules.wrap(-m - 0.01f + 0f), 1e-4f)
        assertEquals(-m + 0.02f, ParticleRules.wrap(1f + m + 0.02f), 1e-4f)
        assertEquals(0.3f, ParticleRules.wrap(0.3f + 3 * (1f + 2 * m)), 1e-3f)
    }

    @Test
    fun particleCountSpeedAndSizeFollowTheSliders() {
        assertEquals(ParticleRules.MIN_COUNT, ParticleRules.count(0f))
        assertEquals(ParticleRules.CAPACITY, ParticleRules.count(1f))
        assertEquals(ParticleRules.CAPACITY, ParticleRules.count(7f))
        assertTrue(ParticleRules.speedFactor(0f) < ParticleRules.speedFactor(1f))
        assertEquals(0.5f, ParticleRules.sizeFactor(-1f), 1e-6f)
        assertEquals(2f, ParticleRules.sizeFactor(1f), 1e-6f)
    }

    @Test
    fun snowFallsAndEveryParticleStaysOnScreen() {
        val field = ParticleField()
        field.reset(ParticleKind.Snow, 50)
        assertEquals(50, field.count)
        val before = field.y[0]
        field.step(0.1f, 1f)
        assertTrue(field.y[0] > before || field.y[0] < before - 0.5f) // fell, or wrapped to the top
        repeat(2_000) { field.step(0.05f, 2f) }
        for (i in 0 until field.count) {
            assertTrue(field.y[i] >= -ParticleRules.MARGIN && field.y[i] <= 1f + ParticleRules.MARGIN)
            assertTrue(field.x[i] >= -ParticleRules.MARGIN && field.x[i] <= 1f + ParticleRules.MARGIN)
            val a = field.alpha(i)
            assertTrue(a in 0f..1f)
        }
    }

    @Test
    fun noParticlesForNoneAndStepIsDeterministic() {
        val field = ParticleField()
        field.reset(ParticleKind.None, 80)
        assertEquals(0, field.count)
        val a = ParticleField().apply { reset(ParticleKind.Bubbles, 30, seed = 3); step(0.5f, 1f) }
        val b = ParticleField().apply { reset(ParticleKind.Bubbles, 30, seed = 3); step(0.5f, 1f) }
        assertEquals(a.y[5], b.y[5], 0f)
    }

    @Test
    fun particleSettingsRoundTripAndClamp() {
        val style = BackdropStyle(particles = ParticleKind.Stars, particleDensity = 0.8f, particleSpeed = 0.1f, particleSize = 0.9f)
        assertEquals(style, BackdropRules.decode(style.encode()))
        val wild = BackdropStyle(particleDensity = 4f, particleSpeed = -2f, particleSize = Float.NaN).normalized()
        assertEquals(1f, wild.particleDensity, 0f)
        assertEquals(0f, wild.particleSpeed, 0f)
        assertEquals(ParticleRules.DEFAULT_AMOUNT, wild.particleSize, 0f)
        // Old saved backgrounds have no particle fields: none.
        assertEquals(ParticleKind.None, BackdropRules.decode("""{"kind":"Gradient"}""")!!.particles)
    }

    // --- visualizer ---

    @Test
    fun spectrumBandsPutASineInItsBand() {
        val analyzer = SpectrumAnalyzer(bars = VisualizerRules.BANDS, size = VisualizerRules.FFT_SIZE)
        val rate = 44_100
        val samples = FloatArray(analyzer.size) { i -> (0.8 * sin(2 * PI * 1_000.0 * i / rate)).toFloat() }
        repeat(5) { analyzer.update(samples, rate, 0.016f) }
        val levels = analyzer.output
        val loudest = levels.indices.maxBy { levels[it] }
        // 1 kHz on a 20 Hz..20 kHz log axis sits at log(50)/log(1000) of the bands.
        val expected = (kotlin.math.ln(50.0) / kotlin.math.ln(1000.0) * VisualizerRules.BANDS).toInt()
        assertTrue("band $loudest, expected about $expected", kotlin.math.abs(loudest - expected) <= 1)
        assertTrue(levels[0] < levels[loudest])
    }

    @Test
    fun spectrumSinksWhenSilent() {
        val analyzer = SpectrumAnalyzer(bars = VisualizerRules.BANDS, size = VisualizerRules.FFT_SIZE)
        val samples = FloatArray(analyzer.size) { i -> sin(i * 0.3f) }
        analyzer.update(samples, 48_000, 0.016f)
        assertFalse(analyzer.isSilent)
        repeat(200) { analyzer.decay(0.05f) }
        assertTrue(analyzer.isSilent)
    }

    @Test
    fun visualizerBarLayout() {
        assertEquals(VisualizerStyle.Off, VisualizerStyle.fromName(null))
        assertEquals(VisualizerStyle.Wave, VisualizerStyle.fromName("Wave"))
        assertEquals(VisualizerStyle.Off, VisualizerStyle.fromName("Spiral"))
    }

    // --- banner ---

    @Test
    fun bannerPanAndZoomClampLikeTheBackground() {
        val b = PlaylistBanner("banner-1.jpg")
        // A wide picture in a wide box: only horizontal overflow after zoom.
        val zoomed = BannerRules.zoom(b, 10f)
        assertEquals(BackdropRules.MAX_SCALE, zoomed.scale, 0f)
        val panned = BannerRules.pan(zoomed, -100_000f, 50f, 2000f, 1000f, 400f, 200f)
        assertEquals(1f, panned.offsetX, 0f)
        assertTrue(panned.offsetY < 0f)
        assertEquals(1f, BannerRules.zoom(b, 0.01f).scale, 0f)
        assertEquals(-1f, BannerRules.nudge(b, -5f, 0f).offsetX, 0f)
        assertEquals("banner-1.jpg", panned.file)
    }

    @Test
    fun bannerIndexRoundTripsAndDropsBadEntries() {
        val all = mapOf(3L to PlaylistBanner("banner-a.jpg", 0.5f, -0.25f, 2f), 9L to PlaylistBanner("banner-b.jpg"))
        assertEquals(all, BannerRules.decode(BannerRules.encode(all)))
        val bad = """{"x":{"file":"banner-c.jpg"},"4":{"file":"../evil.jpg"},"5":{"file":"banner-d.jpg","scale":99}}"""
        val decoded = BannerRules.decode(bad)
        assertEquals(setOf(5L), decoded.keys)
        assertEquals(BackdropRules.MAX_SCALE, decoded.getValue(5L).scale, 0f)
        assertTrue(BannerRules.decode("not json").isEmpty())
        assertEquals(BannerRules.MAX_HEIGHT_DP, BannerRules.heightFor(2000f), 0f)
        assertEquals(BannerRules.MIN_HEIGHT_DP, BannerRules.heightFor(100f), 0f)
    }

    // --- widget ---

    @Test
    fun widgetStateFromThePlayer() {
        assertEquals(WidgetState(), WidgetRules.state("Song", "Band", showPlayButton = false, artworkUri = "u", hasItem = false))
        val s = WidgetRules.state("  Song ", "", showPlayButton = false, artworkUri = "playly-artwork:x", hasItem = true)
        assertEquals("Song", s.title)
        assertNull(s.artist)
        assertTrue(s.playing)
        assertTrue(s.hasTrack)
        assertFalse(WidgetRules.state("Song", "Band", showPlayButton = true, artworkUri = null, hasItem = true).playing)
        assertFalse(WidgetState().hasTrack)
    }

    @Test
    fun widgetColoursAndSize() {
        assertEquals(0xFF000000.toInt(), WidgetRules.onAccent(0xFFF0F0F0.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), WidgetRules.onAccent(0xFF1B2A41.toInt()))
        assertEquals(0xFF112233.toInt(), WidgetRules.accent(0x00112233, 0xFFF0F0F0))
        assertEquals(0xFFF0F0F0.toInt(), WidgetRules.accent(null, 0xFFF0F0F0))
        assertFalse(WidgetRules.full(110))
        assertTrue(WidgetRules.full(250))
        assertTrue(WidgetRules.full(0))
    }
}
