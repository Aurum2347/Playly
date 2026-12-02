package com.playly.player

import android.view.KeyEvent
import com.playly.player.widget.WidgetCommand
import com.playly.player.widget.WidgetProgress
import com.playly.player.widget.WidgetRules
import com.playly.player.widget.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fix round stage 6: widget cover size, shown state after a restart, commands, progress, colours. */
class Widgets6Test {
    private val song = WidgetState(title = "Song", artist = "Band", playing = true, artworkKey = "playly-artwork://track?u=x")

    @Test
    fun coverTargetFollowsDensityWithinLimits() {
        assertEquals(112, WidgetRules.coverTargetPx(density = 1f))
        assertEquals(308, WidgetRules.coverTargetPx(density = 2.75f))
        // 4 bytes per pixel within the budget: sqrt(640 KiB / 4) = 404.
        assertEquals(404, WidgetRules.coverTargetPx(density = 4f))
        assertEquals(WidgetRules.MAX_COVER_PX, WidgetRules.coverTargetPx(density = 8f, budgetBytes = Int.MAX_VALUE))
        assertTrue(WidgetRules.coverTargetPx(density = 0f) >= 64)
        val px = WidgetRules.coverTargetPx(density = 3.5f)
        assertTrue(px.toLong() * px * 4 <= WidgetRules.COVER_BUDGET_BYTES)
    }

    @Test
    fun scaledSizeKeepsAspectAndNeverUpscales() {
        assertEquals(300 to 150, WidgetRules.scaledSize(1200, 600, 300))
        assertEquals(150 to 300, WidgetRules.scaledSize(600, 1200, 300))
        assertEquals(200 to 100, WidgetRules.scaledSize(200, 100, 300))
        assertEquals(300 to 1, WidgetRules.scaledSize(3000, 2, 300))
        assertEquals(0 to 0, WidgetRules.scaledSize(0, 10, 300))
    }

    @Test
    fun emptyPlayerKeepsLastTrackUntilSettled() {
        val live = WidgetState()
        assertEquals(song.copy(playing = false), WidgetRules.shown(live, song, hasItem = false, settled = false))
        assertEquals(WidgetState(), WidgetRules.shown(live, song, hasItem = false, settled = true))
        assertEquals(WidgetState(), WidgetRules.shown(live, null, hasItem = false, settled = false))
        assertEquals(WidgetState(), WidgetRules.shown(live, WidgetState(title = " "), hasItem = false, settled = false))
        val other = WidgetState(title = "Other", playing = true)
        assertEquals(other, WidgetRules.shown(other, song, hasItem = true, settled = false))
    }

    @Test
    fun commandsMapToMediaKeysAndBack() {
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, WidgetCommand.PLAY.keyCode)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PAUSE, WidgetCommand.PAUSE.keyCode)
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, WidgetCommand.NEXT.keyCode)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PREVIOUS, WidgetCommand.PREVIOUS.keyCode)
        WidgetCommand.entries.forEach { assertEquals(it, WidgetCommand.fromAction(it.action)) }
        assertNull(WidgetCommand.fromAction(null))
        assertNull(WidgetCommand.fromAction("android.intent.action.MEDIA_BUTTON"))
        assertEquals(WidgetCommand.PAUSE, WidgetCommand.toggle(playing = true))
        assertEquals(WidgetCommand.PLAY, WidgetCommand.toggle(playing = false))
        assertEquals(WidgetCommand.entries.size, WidgetCommand.entries.map { it.requestCode }.toSet().size)
        assertEquals(WidgetCommand.entries.size, WidgetCommand.entries.map { it.action }.toSet().size)
    }

    @Test
    fun onlyPlayStartsPlaybackAndOnlySkipsWaitForTheQueue() {
        assertTrue(WidgetCommand.PLAY.startsPlayback)
        assertFalse(WidgetCommand.PAUSE.startsPlayback)
        assertFalse(WidgetCommand.NEXT.startsPlayback)
        assertTrue(WidgetCommand.NEXT.isSkip)
        assertTrue(WidgetCommand.PREVIOUS.isSkip)
        assertFalse(WidgetCommand.PLAY.isSkip)
        assertEquals("com.playly.player.playback.PlaybackService", WidgetCommand.SERVICE_CLASS)
    }

    @Test
    fun progressPermilleAndTicks() {
        assertEquals(0, WidgetProgress(5_000, 0).permille)
        assertEquals(500, WidgetProgress(60_000, 120_000).permille)
        assertEquals(1000, WidgetProgress(200_000, 120_000).permille)
        assertEquals(0, WidgetProgress(-5, 120_000).permille)
        assertTrue(WidgetRules.shouldTick(playing = true, hasLargeWidget = true, interactive = true))
        assertFalse(WidgetRules.shouldTick(playing = false, hasLargeWidget = true, interactive = true))
        assertFalse(WidgetRules.shouldTick(playing = true, hasLargeWidget = false, interactive = true))
        assertFalse(WidgetRules.shouldTick(playing = true, hasLargeWidget = true, interactive = false))
    }

    @Test
    fun durationMatchesChronometerFormat() {
        assertEquals("00:00", WidgetRules.duration(0))
        assertEquals("03:07", WidgetRules.duration(187_400))
        assertEquals("1:02:03", WidgetRules.duration(3_723_000))
        assertEquals("", WidgetRules.duration(-1))
    }

    @Test
    fun backgroundIsDarkPanelTouchedByAccent() {
        val neutral = WidgetRules.background(0xFFF0F0F0.toInt())
        val red = WidgetRules.background(0xFFFF0000.toInt())
        assertEquals(0xFF, neutral ushr 24)
        assertTrue((red shr 16 and 0xFF) > (red and 0xFF))
        // Still a dark panel: light text stays readable.
        assertEquals(0xFFFFFFFF.toInt(), WidgetRules.onAccent(red))
        assertEquals(0xFFFFFFFF.toInt(), WidgetRules.onAccent(neutral))
        assertEquals(0xFF808080.toInt(), WidgetRules.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.5025))
    }
}
