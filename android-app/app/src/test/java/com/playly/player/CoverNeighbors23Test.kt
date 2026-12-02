package com.playly.player

import com.playly.player.playback.QueueNeighborRules
import com.playly.player.playback.QueueNeighborRules.Neighborhood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2.3 S5: the cover pager's neighbours and the covers it decodes ahead. */
class CoverNeighbors23Test {
    private fun around(current: Int, order: List<Int>, wrap: Boolean, depth: Int = QueueNeighborRules.PRELOAD_DEPTH): Neighborhood =
        QueueNeighborRules.around(current, QueueNeighborRules.orderStep(order, wrap), depth)

    @Test
    fun middleOfQueueShowsBothAndPreloadsNearestFirst() {
        val n = around(3, (0..6).toList(), wrap = false)
        assertEquals(2, n.previous)
        assertEquals(4, n.next)
        assertEquals(listOf(4, 2, 5, 1), n.preload)
    }

    @Test
    fun queueEdgesWithoutRepeatHaveNoNeighbour() {
        val first = around(0, listOf(0, 1, 2), wrap = false)
        assertNull(first.previous)
        assertEquals(1, first.next)
        assertEquals(listOf(1, 2), first.preload)
        val last = around(2, listOf(0, 1, 2), wrap = false)
        assertEquals(1, last.previous)
        assertNull(last.next)
        assertEquals(listOf(1, 0), last.preload)
    }

    @Test
    fun repeatAllWrapsAtTheEdges() {
        val last = around(2, listOf(0, 1, 2), wrap = true)
        assertEquals(1, last.previous)
        assertEquals(0, last.next)
        // Wrapped both ways in a short queue: each window once.
        assertEquals(listOf(0, 1), last.preload)
    }

    @Test
    fun shuffleFollowsThePlayOrderNotTheIndices() {
        val order = listOf(4, 0, 3, 1, 2)
        val n = around(3, order, wrap = false)
        assertEquals(0, n.previous)
        assertEquals(1, n.next)
        assertEquals(listOf(1, 0, 2, 4), n.preload)
        val end = around(2, order, wrap = false)
        assertNull(end.next)
        assertEquals(1, end.previous)
    }

    @Test
    fun singleTrackHasNoNeighboursEvenWithRepeatAll() {
        val n = around(0, listOf(0), wrap = true)
        assertNull(n.previous)
        assertNull(n.next)
        assertEquals(emptyList<Int>(), n.preload)
    }

    @Test
    fun twoTracksWithRepeatAllShowTheOtherOnBothSides() {
        val n = around(0, listOf(0, 1), wrap = true)
        assertEquals(1, n.previous)
        assertEquals(1, n.next)
        assertEquals(listOf(1), n.preload)
    }

    @Test
    fun unknownCurrentOrEmptyOrderGivesNothing() {
        assertEquals(Neighborhood(null, null, emptyList()), around(9, listOf(0, 1, 2), wrap = true))
        assertEquals(Neighborhood(null, null, emptyList()), around(0, emptyList(), wrap = true))
    }

    @Test
    fun depthOneOnlyPreloadsTheNeighbours() {
        assertEquals(listOf(4, 2), around(3, (0..6).toList(), wrap = false, depth = 1).preload)
    }
}
