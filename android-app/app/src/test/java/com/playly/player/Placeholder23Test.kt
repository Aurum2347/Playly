package com.playly.player

import com.playly.player.designsystem.AccentTone
import com.playly.player.widget.WidgetPlaceholder
import com.playly.player.widget.WidgetRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2.3 S4 (one-path note) and S6 (widget accent placeholder). */
class Placeholder23Test {
    private fun res(name: String): File? =
        listOf("src/main/res/drawable", "app/src/main/res/drawable").map { File(it, "$name.xml") }.firstOrNull { it.exists() }

    @Test
    fun noteIconsAreOnePath() {
        for (name in listOf("ic_music_note", "widget_note", "ic_playlists")) {
            val f = res(name)
            assertNotNull(name, f)
            f!!
            assertEquals(name, 1, Regex("<path\\b").findAll(f.readText()).count())
        }
    }

    @Test
    fun noteSizeFollowsTheApp() {
        assertEquals(24f, WidgetPlaceholder.noteDp(WidgetPlaceholder.STRIP_COVER_DP), 0f)
        assertEquals(28f, WidgetPlaceholder.noteDp(WidgetRules.LARGE_COVER_DP), 0f)
        assertEquals(48f, WidgetPlaceholder.noteDp(400), 0f)
    }

    @Test
    fun geometryIsExactAndCentred() {
        for (density in listOf(1f, 1.5f, 2.625f, 2.75f, 3f, 3.5f)) {
            for (dp in listOf(48, 112)) {
                val g = WidgetPlaceholder.geometry(dp, density, radiusPx = 12 * density)
                assertEquals(Math.ceil(dp * density.toDouble()).toInt(), g.sizePx)
                assertEquals(0, (g.sizePx - g.notePx) % 2)
                assertEquals(g.sizePx, g.noteInsetPx * 2 + g.notePx)
                assertTrue(g.radiusPx <= g.sizePx / 2f)
                assertTrue(g.borderPx >= 1f)
            }
        }
    }

    @Test
    fun geometryCapsAndScalesTogether() {
        val g = WidgetPlaceholder.geometry(112, 8f, radiusPx = 96f, maxPx = 448)
        assertEquals(448, g.sizePx)
        assertEquals(48f, g.radiusPx, 0.01f)
        assertEquals(g.sizePx, g.noteInsetPx * 2 + g.notePx)
        assertEquals(5, WidgetPlaceholder.evenWith(5, 5))
        assertEquals(5, WidgetPlaceholder.evenWith(9, 4))
        assertEquals(4, WidgetPlaceholder.evenWith(4, 3).let { WidgetPlaceholder.evenWith(4, it) })
    }

    @Test
    fun coloursAreTheInAppToneOfTheAccent() {
        val red = 0xFFE5484D.toInt()
        val c = WidgetPlaceholder.colors(red)
        assertEquals(0xFF, c.background ushr 24)
        assertEquals(0xFF, c.note ushr 24)
        assertEquals(AccentTone.tone(0xFF6A6A72.toInt(), red, AccentTone.TEXT * AccentTone.weight(red)) or (0xFF shl 24), c.note)
        // A saturated accent moves both away from the stock grey; a grey accent leaves them stock.
        val grey = WidgetPlaceholder.colors(0xFF808080.toInt())
        assertEquals(0xFF1C1C20.toInt(), grey.background)
        assertEquals(0xFF6A6A72.toInt(), grey.note)
        assertNotEquals(grey.background, c.background)
        assertNotEquals(grey.note, c.note)
        assertTrue((c.note shr 16 and 0xFF) > (c.note and 0xFF))
        // Translucent accents are drawn opaque, and the cache key follows the accent.
        assertEquals(c, WidgetPlaceholder.colors(red and 0x80FFFFFF.toInt()))
        assertNotEquals(WidgetPlaceholder.key(48, red, 3f, 36f), WidgetPlaceholder.key(48, grey.note, 3f, 36f))
    }
}
