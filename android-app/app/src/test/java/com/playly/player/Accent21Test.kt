package com.playly.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.playly.player.data.settings.AccentChoice
import com.playly.player.data.settings.AccentColors
import com.playly.player.data.settings.AccentGradient
import com.playly.player.designsystem.components.AngleDialRules
import com.playly.player.designsystem.components.WheelGeometry
import com.playly.player.designsystem.gradientLine
import com.playly.player.ui.screens.settings.AccentSheetRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playly Android 2.1, stage 6: accent colour maths, the gradient, the picker and the angle dial. */
class Accent21Test {
    private fun argb(rgb: Int) = (0xFF shl 24) or rgb

    @Test
    fun hexParsesSixAndThreeDigitsWithOrWithoutHash() {
        assertEquals(argb(0x8AB8FF), AccentColors.parseHex("#8AB8FF"))
        assertEquals(argb(0x8AB8FF), AccentColors.parseHex("8ab8ff"))
        assertEquals(argb(0xAABBCC), AccentColors.parseHex("#abc"))
        assertEquals(argb(0x000000), AccentColors.parseHex(" #000000 "))
    }

    @Test
    fun hexRejectsWhatIsNotAColour() {
        assertNull(AccentColors.parseHex(""))
        assertNull(AccentColors.parseHex("#12345"))
        assertNull(AccentColors.parseHex("#GGGGGG"))
        assertNull(AccentColors.parseHex("#1234567"))
    }

    @Test
    fun hexFormatsUpperCaseAndDropsAlpha() {
        assertEquals("#8AB8FF", AccentColors.toHex(argb(0x8AB8FF)))
        assertEquals("#000000", AccentColors.toHex(0x00000000))
        val c = argb(0x12AB34)
        assertEquals(c, AccentColors.parseHex(AccentColors.toHex(c)))
    }

    @Test
    fun hsvRoundTripsEveryChannelStep() {
        for (r in 0..255 step 17) for (g in 0..255 step 51) for (b in 0..255 step 85) {
            val c = argb((r shl 16) or (g shl 8) or b)
            val hsv = AccentColors.toHsv(c)
            assertEquals(AccentColors.toHex(c), AccentColors.toHex(AccentColors.fromHsv(hsv[0], hsv[1], hsv[2])))
        }
    }

    @Test
    fun hsvOfPrimariesAndGreys() {
        assertEquals(0f, AccentColors.toHsv(argb(0xFF0000))[0], 0.01f)
        assertEquals(120f, AccentColors.toHsv(argb(0x00FF00))[0], 0.01f)
        assertEquals(240f, AccentColors.toHsv(argb(0x0000FF))[0], 0.01f)
        val grey = AccentColors.toHsv(argb(0x808080))
        assertEquals(0f, grey[1], 0.0001f)
        assertEquals(128 / 255f, grey[2], 0.001f)
        // Hue wraps around the circle.
        assertEquals(AccentColors.fromHsv(10f, 1f, 1f), AccentColors.fromHsv(370f, 1f, 1f))
        assertEquals(AccentColors.fromHsv(350f, 1f, 1f), AccentColors.fromHsv(-10f, 1f, 1f))
    }

    @Test
    fun contrastFollowsWcag() {
        assertEquals(21.0, AccentColors.contrast(argb(0xFFFFFF), argb(0x000000)), 0.01)
        assertEquals(1.0, AccentColors.contrast(argb(0x777777), argb(0x777777)), 0.0001)
        val a = argb(0x336699)
        val b = argb(0xEEDDCC)
        assertEquals(AccentColors.contrast(a, b), AccentColors.contrast(b, a), 0.0001)
    }

    @Test
    fun textOnAccentIsDarkOnLightAndLightOnDark() {
        assertEquals(AccentColors.BLACK, AccentColors.textOn(listOf(AccentChoice.Neutral.argb.toInt())))
        assertEquals(AccentColors.BLACK, AccentColors.textOn(listOf(argb(0xFFB57A))))
        assertEquals(AccentColors.WHITE, AccentColors.textOn(listOf(argb(0x1A237E))))
        // Every classic accent reads well with its text colour.
        for (choice in AccentChoice.entries) assertFalse(choice.name, AccentColors.lowContrast(listOf(choice.argb.toInt())))
    }

    @Test
    fun gradientTextIsChosenForItsWorstColourAndWarnsWhenNothingReads() {
        val lightAndDark = listOf(argb(0xFFFFFF), argb(0x000000))
        val text = AccentColors.textOn(lightAndDark)
        assertEquals(AccentColors.worstContrast(lightAndDark, text), maxOf(
            AccentColors.worstContrast(lightAndDark, AccentColors.BLACK),
            AccentColors.worstContrast(lightAndDark, AccentColors.WHITE),
        ), 0.0001)
        assertTrue(AccentColors.lowContrast(lightAndDark))
        assertTrue(AccentColors.lowContrast(listOf(argb(0x777777))))
        assertFalse(AccentColors.lowContrast(listOf(argb(0x8AB8FF), argb(0xBBA6FF))))
    }

    @Test
    fun gradientEncodesAndDecodes() {
        val g = AccentGradient(listOf(argb(0x8AB8FF), argb(0xBBA6FF), argb(0xFF9EC4)), -45f)
        assertEquals(g, AccentGradient.decode(g.encode()))
        assertNull(AccentGradient.decode(null))
        assertNull(AccentGradient.decode("8AB8FF;45"))
        assertNull(AccentGradient.decode("8AB8FF,BBA6FF,FF9EC4,000000;45"))
        assertNull(AccentGradient.decode("8AB8FF,nothex;45"))
        assertNull(AccentGradient.decode("8AB8FF,BBA6FF;abc"))
        assertEquals(-90f, AccentGradient.decode("8AB8FF,BBA6FF;270")!!.angle, 0.001f)
    }

    @Test
    fun anglesNormalizeIntoHalfOpenCircle() {
        assertEquals(180f, AccentColors.normalizeAngle(180f), 0.001f)
        assertEquals(180f, AccentColors.normalizeAngle(-180f), 0.001f)
        assertEquals(-90f, AccentColors.normalizeAngle(270f), 0.001f)
        assertEquals(10f, AccentColors.normalizeAngle(730f), 0.001f)
        assertEquals(-10f, AccentColors.normalizeAngle(-370f), 0.001f)
    }

    @Test
    fun presetTurnTakesTheShortWayRound() {
        // From +90 to -90 is half a turn either way; from +170 to -170 is 20 degrees forward.
        assertEquals(20f, AccentColors.shortestTurn(170f, -170f), 0.001f)
        assertEquals(-20f, AccentColors.shortestTurn(-170f, 170f), 0.001f)
        assertEquals(-60f, AccentColors.shortestTurn(15f, -45f), 0.001f)
        assertEquals(105f, AccentColors.shortestTurn(-15f, 90f), 0.001f)
        for (from in listOf(-180f, -90f, 0f, 45f, 179f)) for (to in AngleDialRules.PRESETS) {
            val turn = AccentColors.shortestTurn(from, to)
            assertTrue(turn > -180.001f && turn <= 180.001f)
            assertEquals(AccentColors.normalizeAngle(to), AccentColors.normalizeAngle(from + turn), 0.01f)
        }
    }

    @Test
    fun dialCatchesOnNearbyPresetsOnly() {
        val presets = AngleDialRules.PRESETS
        assertEquals(listOf(-90f, -45f, -15f, 15f, 45f, 90f), presets)
        assertEquals(45f, AngleDialRules.snap(47f, presets))
        assertEquals(-90f, AngleDialRules.snap(-87.5f, presets))
        assertEquals(-90f, AngleDialRules.snap(268f, presets))
        assertNull(AngleDialRules.snap(0f, presets))
        assertNull(AngleDialRules.snap(30f, presets))
        assertEquals("+45°", AngleDialRules.label(45f))
        assertEquals("-15°", AngleDialRules.label(-15f))
        assertEquals("0°", AngleDialRules.label(0f))
    }

    @Test
    fun dialReadsTheAngleUnderTheFinger() {
        val geo = AngleDialRules.Geometry(200f)
        assertEquals(0f, geo.angleAt(Offset(190f, 100f)), 0.01f)
        assertEquals(90f, geo.angleAt(Offset(100f, 190f)), 0.01f)
        assertEquals(-90f, geo.angleAt(Offset(100f, 10f)), 0.01f)
        assertEquals(180f, geo.angleAt(Offset(10f, 100f)), 0.01f)
        assertTrue(geo.hitsLabel(geo.labelCenter(45f), 45f))
        assertFalse(geo.hitsLabel(geo.labelCenter(-45f), 45f))
    }

    @Test
    fun wheelSplitsRingAndSquare() {
        val geo = WheelGeometry(300f)
        val ringPoint = Offset(150f + geo.ringRadius, 150f)
        assertTrue(geo.onRing(ringPoint))
        assertFalse(geo.inSquare(ringPoint))
        assertTrue(geo.inSquare(Offset(150f, 150f)))
        assertFalse(geo.onRing(Offset(150f, 150f)))
        assertEquals(0f, geo.hueAt(ringPoint), 0.01f)
        assertEquals(90f, geo.hueAt(Offset(150f, 150f + geo.ringRadius)), 0.01f)
        val half = geo.squareSide / 2f
        val (s0, v1) = geo.svAt(Offset(150f - half, 150f - half))
        assertEquals(0f, s0, 0.001f)
        assertEquals(1f, v1, 0.001f)
        val (s1, v0) = geo.svAt(Offset(1000f, 1000f))
        assertEquals(1f, s1, 0.001f)
        assertEquals(0f, v0, 0.001f)
    }

    @Test
    fun gradientLineReachesTheCorners() {
        val (start, end) = gradientLine(0f, Size(200f, 100f))
        assertEquals(Offset(0f, 50f), start)
        assertEquals(Offset(200f, 50f), end)
        val (s90, e90) = gradientLine(90f, Size(200f, 100f))
        assertEquals(0f, s90.y, 0.01f)
        assertEquals(100f, e90.y, 0.01f)
    }

    @Test
    fun companionColourDiffersAndGivesGreyAHue() {
        val mono = AccentColors.MONOCHROME
        val companion = AccentSheetRules.companion(mono)
        assertNotEquals(mono, companion)
        assertTrue(AccentColors.toHsv(companion)[1] > 0.3f)
        assertNotEquals(AccentColors.toHsv(argb(0x8AB8FF))[0], AccentColors.toHsv(AccentSheetRules.companion(argb(0x8AB8FF)))[0])
    }
}
