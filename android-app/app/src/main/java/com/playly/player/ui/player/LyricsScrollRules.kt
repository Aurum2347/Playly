package com.playly.player.ui.player

import kotlin.math.abs

/**
 * Pure rules for following the playing line in synced lyrics (2.3 S1: no jitter at the end).
 *
 * Offsets are LazyList layout coordinates: 0 is the reading height (the end of the top content
 * padding), positive is further down the text.
 */
internal object LyricsScrollRules {
    /** Closer than this many pixels the line is already in place: no new animation. */
    const val SETTLE_PX = 2

    /** Room for a direction whose end is off screen: as far as any line can be. */
    const val UNBOUNDED = Int.MAX_VALUE

    /**
     * How far to scroll so a line [lineOffset] px from the reading height reaches it, clamped
     * to what the list can still move ([roomBack] up, [roomForward] down). 0 means stay: the
     * line is already there, or the list is pinned at the end the target lies beyond, so no
     * animation is started against the clamp.
     */
    fun followDelta(lineOffset: Int, roomBack: Int, roomForward: Int, settlePx: Int = SETTLE_PX): Int {
        val clamped = lineOffset.coerceIn(-roomBack.coerceAtLeast(0), roomForward.coerceAtLeast(0))
        return if (abs(clamped) < settlePx) 0 else clamped
    }

    /**
     * Pixels the list can still scroll down: [UNBOUNDED] while the last line is off screen,
     * else how far the content end (last line + bottom padding) lies past the viewport end.
     */
    fun roomForward(
        itemCount: Int,
        lastVisibleIndex: Int,
        lastVisibleEnd: Int,
        afterContentPadding: Int,
        viewportEndOffset: Int,
    ): Int {
        if (itemCount == 0) return 0
        if (lastVisibleIndex < itemCount - 1) return UNBOUNDED
        return (lastVisibleEnd + afterContentPadding - viewportEndOffset).coerceAtLeast(0)
    }

    /** Pixels the list can still scroll up: exact only once the first line is the top one. */
    fun roomBack(firstVisibleIndex: Int, firstVisibleScrollOffset: Int): Int =
        if (firstVisibleIndex == 0) firstVisibleScrollOffset.coerceAtLeast(0) else UNBOUNDED

    /**
     * Auto-scroll runs only while following and never under a finger: a drag (and the fling
     * after it) belongs to the reader, and a new scroll would fight it frame by frame.
     */
    fun shouldFollow(following: Boolean, userDragging: Boolean): Boolean = following && !userDragging

    /**
     * What the leftover of a scroll at the list's edge is handed on: a push up past the end
     * stops at the text (0 left), a pull down at the top still reaches the sheet's
     * swipe-to-close. Returns the part the text keeps.
     */
    fun keepAtEnd(availableY: Float): Float = if (availableY < 0f) availableY else 0f
}
