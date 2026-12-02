package com.playly.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.playly.player.data.settings.AccentColors
import com.playly.player.data.settings.AccentLibrary
import com.playly.player.designsystem.AccentTone
import com.playly.player.designsystem.PlaylyColors
import com.playly.player.designsystem.withAccent
import com.playly.player.designsystem.withSurfaceAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playly Android 2.1, stage 4.2: the accent tones the palette, text keeps its contrast. */
class AccentTone4Test {
    private val stock = PlaylyColors()

    /** Every preset (solid and gradient, incl. monochrome) plus a few harsh custom colours. */
    private val accents: List<List<Color>> =
        AccentLibrary.solid.map { listOf(Color(it.color)) } +
            AccentLibrary.gradients.map { p -> p.gradient!!.colors.map { Color(it) } } +
            listOf(0xFF0000FF, 0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF000000, 0xFFFFFFFF, 0xFF7F00FF)
                .map { listOf(Color(it.toInt())) }

    private fun surfaces(c: PlaylyColors) = listOf(c.background, c.elevated, c.surface, c.surfaceRaised, c.surfaceOverlay)

    @Test
    fun textOnTonedSurfacesKeepsAaContrastForEveryAccent() {
        accents.forEach { stops ->
            val c = stock.withAccent(stops, 45f)
            surfaces(c).forEach { s ->
                listOf(c.textPrimary, c.textSecondary, c.textMuted).forEach { t ->
                    val ratio = AccentColors.contrast(t.toArgb(), s.toArgb())
                    assertTrue("${stops.map { Integer.toHexString(it.toArgb()) }}: $ratio", ratio >= AccentColors.MIN_CONTRAST)
                }
            }
        }
    }

    @Test
    fun toningKeepsTheContrastOfTheStockPalette() {
        accents.forEach { stops ->
            val c = stock.withAccent(stops, 0f)
            surfaces(c).zip(surfaces(stock)).forEach { (toned, plain) ->
                val before = AccentColors.contrast(stock.textMuted.toArgb(), plain.toArgb())
                val after = AccentColors.contrast(c.textMuted.toArgb(), toned.toArgb())
                assertEquals(before, after, 0.15)
            }
        }
    }

    @Test
    fun monochromeAccentLeavesThePaletteAsItIs() {
        val c = stock.withAccent(listOf(Color(AccentColors.MONOCHROME)), 0f)
        assertEquals(stock.surface, c.surface)
        assertEquals(stock.surfaceRaised, c.surfaceRaised)
        assertEquals(stock.track, c.track)
        assertEquals(stock.border, c.border)
        assertEquals(stock.textMuted, c.textMuted)
        assertEquals(0f, AccentTone.weight(AccentColors.MONOCHROME))
    }

    @Test
    fun colourfulAccentTonesSurfacesTracksChipsAndIcons() {
        val blue = Color(0xFF8AB8FF.toInt())
        val c = stock.withAccent(listOf(blue), 0f)
        assertNotEquals(stock.surface, c.surface)
        assertNotEquals(stock.track, c.track)
        assertNotEquals(stock.element, c.element)
        assertNotEquals(stock.border, c.border)
        assertNotEquals(stock.textMuted, c.textMuted)
        // Toned toward blue: the blue channel gains on red.
        val s = c.track.toArgb()
        assertTrue((s and 0xFF) > ((s shr 16) and 0xFF))
        // Overlays keep their opacity, text on the accent is untouched.
        assertEquals(stock.border.alpha, c.border.alpha, 0.001f)
        assertEquals(stock.textPrimary, c.textPrimary)
    }

    @Test
    fun toneKeepsLuminance() {
        val base = 0xFF2A2A2D.toInt()
        listOf(0xFF0000FF, 0xFFFFFF00, 0xFFFF8FA3).forEach { a ->
            val toned = AccentTone.tone(base, a.toInt(), 1f)
            assertEquals(AccentColors.luminance(base), AccentColors.luminance(toned), 0.002)
        }
    }

    @Test
    fun toningDoesNotStackAndKeepsPanelOpacity() {
        val blue = listOf(Color(0xFF8AB8FF.toInt()))
        val translucent = stock.withSurfaceAlpha(0.5f)
        val once = translucent.withAccent(blue, 0f)
        val twice = once.withAccent(blue, 0f)
        assertEquals(once, twice)
        assertEquals(0.5f, once.surface.alpha, 0.01f)
    }

    @Test
    fun gradientAndPlainAccentAreTellApart() {
        val a = Color(0xFFFFB57A.toInt())
        val b = Color(0xFFFF8FA3.toInt())
        assertTrue(stock.withAccent(listOf(a, b), 30f).accentStops.size == 2)
        // Three equal stops (an animation that settled on a plain colour) are a plain accent.
        assertTrue(stock.withAccent(listOf(a, a, a), 30f).accentStops.isEmpty())
    }

    @Test
    fun stopsComeInThreesSoAnyAccentAnimatesIntoAnyOther() {
        val a = 0xFF000000.toInt()
        val b = 0xFFFEFEFE.toInt()
        assertEquals(listOf(a, a, a), AccentTone.threeStops(listOf(a)))
        assertEquals(listOf(a, 0xFF7F7F7F.toInt(), b), AccentTone.threeStops(listOf(a, b)))
        assertEquals(3, AccentTone.threeStops(listOf(a, b, a)).size)
    }

    @Test
    fun angleTurnsTheShortWayRound() {
        assertEquals(190f, AccentTone.nearestAngle(170f, -170f), 0.001f)
        assertEquals(-30f, AccentTone.nearestAngle(10f, -30f), 0.001f)
        assertEquals(350f, AccentTone.nearestAngle(400f, -10f), 0.001f)
    }
}
