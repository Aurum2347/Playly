package com.playly.player

import com.playly.player.designsystem.ListEntrance
import com.playly.player.ui.SnackbarRules
import com.playly.player.ui.player.CoverPagerRules
import com.playly.player.ui.player.MiniPlayerRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-11-30 round: mini-player height, dismissable toasts, cover pager, list entrance. */
class GesturesMotionTest {
    @Test
    fun miniPlayerFitsTwoLinesAtTheLargestAllowedFont() {
        // Title line 20sp + artist line 18sp, scaled, must fit the fixed card height.
        val needed = (20f + 18f) * MiniPlayerRules.MAX_FONT_SCALE
        assertTrue(needed <= MiniPlayerRules.HEIGHT.value)
    }

    @Test
    fun snackbarStaysOnAShortDrag() {
        assertEquals(SnackbarRules.Exit.Stay, SnackbarRules.onRelease(40f, 10f, 0f, 0f, 400f, 60f, 2000f))
    }

    @Test
    fun snackbarLeavesSidewaysPastAThirdOrOnAFling() {
        assertEquals(SnackbarRules.Exit.Left, SnackbarRules.onRelease(-130f, 0f, 0f, 0f, 400f, 60f, 2000f))
        assertEquals(SnackbarRules.Exit.Right, SnackbarRules.onRelease(20f, 0f, 2500f, 0f, 400f, 60f, 2000f))
        // A fling against the finger's direction does not count.
        assertEquals(SnackbarRules.Exit.Stay, SnackbarRules.onRelease(20f, 0f, -2500f, 0f, 400f, 60f, 2000f))
    }

    @Test
    fun snackbarLeavesDownButNeverUp() {
        assertEquals(SnackbarRules.Exit.Down, SnackbarRules.onRelease(0f, 35f, 0f, 0f, 400f, 60f, 2000f))
        assertEquals(SnackbarRules.Exit.Down, SnackbarRules.onRelease(0f, 5f, 0f, 2500f, 400f, 60f, 2000f))
        assertEquals(SnackbarRules.Exit.Stay, SnackbarRules.onRelease(0f, -50f, 0f, -3000f, 400f, 60f, 2000f))
    }

    @Test
    fun coverPagerCommitsPastTheThresholdOnlyWhereThereIsATrack() {
        assertTrue(CoverPagerRules.commits(-120f, 0f, 400f, allowed = true))
        assertFalse(CoverPagerRules.commits(-120f, 0f, 400f, allowed = false))
        assertFalse(CoverPagerRules.commits(-60f, 0f, 400f, allowed = true))
        assertTrue(CoverPagerRules.commits(-60f, -2000f, 400f, allowed = true))
        assertFalse(CoverPagerRules.commits(-60f, 2000f, 400f, allowed = true))
        assertFalse(CoverPagerRules.commits(0f, 5000f, 400f, allowed = true))
    }

    @Test
    fun coverPagerProgressIsClamped() {
        assertEquals(0.5f, CoverPagerRules.progress(-212f, 424f), 0.0001f)
        assertEquals(1f, CoverPagerRules.progress(900f, 424f), 0f)
        assertEquals(0f, CoverPagerRules.progress(0f, 0f), 0f)
    }

    @Test
    fun entranceStaggersTheFirstRowsOnly() {
        val entrance = ListEntrance()
        assertEquals(0, entrance.claim(1_000))
        assertEquals(ListEntrance.STEP_MS, entrance.claim(1_010))
        assertEquals(2 * ListEntrance.STEP_MS, entrance.claim(1_020))
        // Rows composed later (scrolling, late data) just appear.
        assertEquals(-1, entrance.claim(1_000 + ListEntrance.WINDOW_MS + 1))
        assertTrue(entrance.started)
    }

    @Test
    fun entranceStopsAfterTheMaximumRows() {
        val entrance = ListEntrance()
        repeat(ListEntrance.MAX_ROWS) { assertTrue(entrance.claim(0) >= 0) }
        assertEquals(-1, entrance.claim(0))
    }

    @Test
    fun aRestoredEntranceNeverReplays() {
        val restored = ListEntrance(started = true)
        assertEquals(-1, restored.claim(0))
    }
}
