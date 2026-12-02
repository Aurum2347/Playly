package com.playly.player.playback

import com.playly.player.core.AppIcons
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IconArtworkTest {
    @After
    fun reset() {
        IconArtwork.select(AppIcons.DEFAULT)
    }

    @Test
    fun selectReportsOnlyRealChanges() {
        IconArtwork.select(AppIcons.DEFAULT)
        assertFalse(IconArtwork.select(AppIcons.DEFAULT))
        assertTrue(IconArtwork.select("spotly"))
        assertEquals("spotly", IconArtwork.current)
        assertFalse(IconArtwork.select("spotly"))
    }

    @Test
    fun unknownOrMissingIdFallsBackToStandard() {
        IconArtwork.select("spotly")
        assertTrue(IconArtwork.select("gone-icon"))
        assertEquals(AppIcons.DEFAULT, IconArtwork.current)
        IconArtwork.select("maxify")
        IconArtwork.select(null)
        assertEquals(AppIcons.DEFAULT, IconArtwork.current)
    }

    @Test
    fun ownCoverWinsElseIcon() {
        assertEquals(ArtSource.Cover, IconArtwork.sourceFor(coverLoaded = true, iconKey = "spotly"))
        assertEquals(ArtSource.Icon("spotly"), IconArtwork.sourceFor(coverLoaded = false, iconKey = "spotly"))
        assertEquals(ArtSource.Icon(AppIcons.DEFAULT), IconArtwork.sourceFor(coverLoaded = false, iconKey = "nope"))
    }

    @Test
    fun sourceDefaultsToCurrentIcon() {
        IconArtwork.select("teleplay")
        assertEquals(ArtSource.Icon("teleplay"), IconArtwork.sourceFor(coverLoaded = false))
    }

    @Test
    fun staleWhenUriIconDiffers() {
        assertTrue(IconArtwork.isStale(null, "spotly"))
        assertTrue(IconArtwork.isStale("maxify", "spotly"))
        assertFalse(IconArtwork.isStale("spotly", "spotly"))
    }

    @Test
    fun layerOverflowsTheBitmapEvenly() {
        val b = IconArtwork.layerBounds(512)
        // 108 / 84 * 512 = 658.3 -> 658; (658 - 512) / 2 = 73 off each side.
        assertEquals(658, b.size)
        assertEquals(-73, b.offset)
    }

    @Test
    fun fullCanvasFillsExactly() {
        val b = IconArtwork.layerBounds(512, visibleDp = IconArtwork.CANVAS_DP)
        assertEquals(512, b.size)
        assertEquals(0, b.offset)
    }

    @Test
    fun visibleAreaIsClampedToTheCanvas() {
        assertEquals(IconArtwork.layerBounds(256, 108f), IconArtwork.layerBounds(256, 500f))
        assertEquals(256 * 108, IconArtwork.layerBounds(256, 0f).size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun edgeMustBePositive() {
        IconArtwork.layerBounds(0)
    }

    @Test
    fun visibleCentreStaysInsideTheBitmap() {
        for (edge in listOf(96, 128, 255, 512)) {
            val b = IconArtwork.layerBounds(edge)
            assertTrue(b.offset <= 0)
            assertTrue(b.offset + b.size >= edge)
            // Even margins (up to a pixel of rounding).
            val right = b.offset + b.size - edge
            assertTrue(kotlin.math.abs(right + b.offset) <= 1)
        }
    }
}
