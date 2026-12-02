package com.playly.player.ui.player

import com.playly.player.ui.player.LyricsScrollRules.UNBOUNDED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.3 S1: following the playing line never fights the end of the text. */
class LyricsScrollRulesTest {

    @Test
    fun reachableLineScrollsTheWholeWay() {
        assertEquals(120, LyricsScrollRules.followDelta(lineOffset = 120, roomBack = 0, roomForward = 500))
        assertEquals(-80, LyricsScrollRules.followDelta(lineOffset = -80, roomBack = 300, roomForward = 0))
    }

    @Test
    fun targetPastTheEndIsClampedToTheRoomLeft() {
        assertEquals(40, LyricsScrollRules.followDelta(lineOffset = 300, roomBack = 0, roomForward = 40))
        assertEquals(-25, LyricsScrollRules.followDelta(lineOffset = -300, roomBack = 25, roomForward = UNBOUNDED))
    }

    @Test
    fun pinnedAtTheEndStartsNoAnimation() {
        // The bug: at the very bottom every new line asked for a scroll the list could not make.
        assertEquals(0, LyricsScrollRules.followDelta(lineOffset = 300, roomBack = 900, roomForward = 0))
        assertEquals(0, LyricsScrollRules.followDelta(lineOffset = -300, roomBack = 0, roomForward = 900))
    }

    @Test
    fun alreadyInPlaceIsLeftAlone() {
        assertEquals(0, LyricsScrollRules.followDelta(lineOffset = 1, roomBack = 500, roomForward = 500))
        assertEquals(0, LyricsScrollRules.followDelta(lineOffset = -1, roomBack = 500, roomForward = 500))
        assertEquals(0, LyricsScrollRules.followDelta(lineOffset = 0, roomBack = 500, roomForward = 500))
        // A sliver of room left is not worth an animation either.
        assertEquals(0, LyricsScrollRules.followDelta(lineOffset = 300, roomBack = 0, roomForward = 1))
        assertEquals(2, LyricsScrollRules.followDelta(lineOffset = 2, roomBack = 500, roomForward = 500))
    }

    @Test
    fun negativeRoomCountsAsNone() {
        assertEquals(0, LyricsScrollRules.followDelta(lineOffset = 50, roomBack = -10, roomForward = -10))
    }

    @Test
    fun roomForwardIsUnboundedUntilTheLastLineShows() {
        assertEquals(UNBOUNDED, LyricsScrollRules.roomForward(30, lastVisibleIndex = 20, lastVisibleEnd = 900, afterContentPadding = 700, viewportEndOffset = 1000))
        assertEquals(0, LyricsScrollRules.roomForward(0, lastVisibleIndex = -1, lastVisibleEnd = 0, afterContentPadding = 700, viewportEndOffset = 1000))
    }

    @Test
    fun roomForwardCountsTheBottomPadding() {
        // Last line ends at 600, the padding under it reaches 1300, the viewport ends at 1000.
        assertEquals(300, LyricsScrollRules.roomForward(30, lastVisibleIndex = 29, lastVisibleEnd = 600, afterContentPadding = 700, viewportEndOffset = 1000))
        // At the very bottom the padding ends with the viewport: no room, never below zero.
        assertEquals(0, LyricsScrollRules.roomForward(30, lastVisibleIndex = 29, lastVisibleEnd = 300, afterContentPadding = 700, viewportEndOffset = 1000))
        assertEquals(0, LyricsScrollRules.roomForward(30, lastVisibleIndex = 29, lastVisibleEnd = 250, afterContentPadding = 700, viewportEndOffset = 1000))
    }

    @Test
    fun roomBackIsExactOnlyAtTheFirstLine() {
        assertEquals(140, LyricsScrollRules.roomBack(firstVisibleIndex = 0, firstVisibleScrollOffset = 140))
        assertEquals(0, LyricsScrollRules.roomBack(firstVisibleIndex = 0, firstVisibleScrollOffset = 0))
        assertEquals(UNBOUNDED, LyricsScrollRules.roomBack(firstVisibleIndex = 3, firstVisibleScrollOffset = 10))
    }

    @Test
    fun followsOnlyWhenAskedAndNoFingerIsDown() {
        assertTrue(LyricsScrollRules.shouldFollow(following = true, userDragging = false))
        assertFalse(LyricsScrollRules.shouldFollow(following = true, userDragging = true))
        assertFalse(LyricsScrollRules.shouldFollow(following = false, userDragging = false))
        assertFalse(LyricsScrollRules.shouldFollow(following = false, userDragging = true))
    }

    @Test
    fun pushUpPastTheEndStaysWithTheTextPullDownGoesOn() {
        assertEquals(-35f, LyricsScrollRules.keepAtEnd(-35f), 0f)
        assertEquals(0f, LyricsScrollRules.keepAtEnd(35f), 0f)
        assertEquals(0f, LyricsScrollRules.keepAtEnd(0f), 0f)
    }
}
