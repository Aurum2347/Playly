package com.playly.player

import com.playly.player.designsystem.components.ReorderRules
import com.playly.player.designsystem.components.ReorderRules.HoldMove
import com.playly.player.ui.actions.SelectionRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.1 fix stage 3: selection in lists and playlists, hold to reorder or select. */
class Selection21Test {
    @Test
    fun toggleAddsAndRemoves() {
        assertEquals(setOf(1L, 2L), SelectionRules.toggle(setOf(1L), 2L))
        assertEquals(setOf(1L), SelectionRules.toggle(setOf(1L, 2L), 2L))
    }

    @Test
    fun holdStartsSelectingOrToggles() {
        assertEquals(setOf(5L), SelectionRules.hold(null, 5L))
        assertEquals(setOf(5L, 6L), SelectionRules.hold(setOf(5L), 6L))
        assertEquals(emptySet<Long>(), SelectionRules.hold(setOf(5L), 5L))
    }

    @Test
    fun pickFollowsScreenOrder() {
        assertEquals(listOf(3L, 1L), SelectionRules.pick(setOf(1L, 3L), listOf(3L, 2L, 1L)))
        assertEquals(listOf(1L), SelectionRules.pick(setOf(1L, 9L), listOf(1L, 1L, 2L)))
        assertEquals(emptyList<Long>(), SelectionRules.pick(emptySet(), listOf(1L)))
    }

    @Test
    fun selectAllThenClear() {
        val order = listOf(1L, 2L, 3L)
        assertFalse(SelectionRules.allSelected(setOf(1L, 2L), order))
        val all = SelectionRules.toggleAll(setOf(1L), order)
        assertEquals(order.toSet(), all)
        assertTrue(SelectionRules.allSelected(all, order))
        assertEquals(emptySet<Long>(), SelectionRules.toggleAll(all, order))
        assertFalse(SelectionRules.allSelected(emptySet(), emptyList()))
    }

    @Test
    fun retainDropsMissing() {
        val current = setOf(1L, 2L)
        assertTrue(SelectionRules.retain(current, setOf(1L, 2L, 3L)) === current)
        assertEquals(setOf(2L), SelectionRules.retain(current, setOf(2L)))
    }

    @Test
    fun selectionEndsOnlyWhenTheAppStaysResumed() {
        assertTrue(SelectionRules.endsOnPause(hostResumed = true))
        assertFalse(SelectionRules.endsOnPause(hostResumed = false))
    }

    @Test
    fun failedLiftInOwnOrderDoesNotOfferSwitching() {
        assertEquals(HoldMove.Drag, ReorderRules.holdMove(canMove = true, lifted = true))
        assertEquals(HoldMove.Ignore, ReorderRules.holdMove(canMove = true, lifted = false))
        assertEquals(HoldMove.Blocked, ReorderRules.holdMove(canMove = false, lifted = false))
    }
}
