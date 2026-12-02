package com.playly.player

import com.playly.player.data.db.PlaylistEntity
import com.playly.player.data.db.PlaylistSummary
import com.playly.player.data.playlists.PlaylistCard
import com.playly.player.data.playlists.PlaylistsOrder
import com.playly.player.designsystem.components.HeaderActionRules
import com.playly.player.designsystem.components.PullRefreshRules
import com.playly.player.designsystem.components.ReorderRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playly Android 2.1, stage 1: the header action row (row swipes were removed in the 2.1 fixes). */
class Release21Test {
    @Test
    fun headerKeepsLabelsWhenTheyFit() {
        assertTrue(HeaderActionRules.fits(listOf(120, 110), 140, 4, 400))
    }

    @Test
    fun headerDropsLabelsBeforeCuttingTheSort() {
        assertFalse(HeaderActionRules.fits(listOf(120, 110), 140, 4, 300))
    }

    private fun card(id: Long, name: String, position: Int) =
        PlaylistCard(PlaylistSummary(PlaylistEntity(id = id, name = name, createdAt = 0, updatedAt = 0, position = position), 0, 0), emptyList())

    @Test
    fun playlistsOwnOrderFollowsPositions() {
        val cards = listOf(card(1, "b", 2), card(2, "a", 0), card(3, "c", 1))
        assertEquals(listOf(2L, 3L, 1L), PlaylistsOrder.apply(cards, PlaylistsOrder.Manual).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), PlaylistsOrder.apply(cards, PlaylistsOrder.Name).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), PlaylistsOrder.apply(cards, PlaylistsOrder.Recent).map { it.id })
    }

    @Test
    fun newPlaylistsWithEqualPositionShowNewestFirst() {
        val cards = listOf(card(1, "a", -1), card(5, "b", -1))
        assertEquals(listOf(5L, 1L), PlaylistsOrder.apply(cards, PlaylistsOrder.Manual).map { it.id })
    }

    @Test
    fun autoScrollOnlyNearTheEdgeInTheDragDirection() {
        // Row 100 px in a 0..1000 viewport: the band is 60 px.
        assertEquals(0f, ReorderRules.edgeSpeed(400f, 100, 0, 1000, 10f), 0f)
        assertTrue(ReorderRules.edgeSpeed(880f, 100, 0, 1000, 10f) > 0f)
        assertEquals(0f, ReorderRules.edgeSpeed(880f, 100, 0, 1000, -10f), 0f)
        assertTrue(ReorderRules.edgeSpeed(10f, 100, 0, 1000, -10f) < 0f)
        assertEquals(ReorderRules.MAX_SCROLL_PX, ReorderRules.edgeSpeed(2000f, 100, 0, 1000, 5f), 0f)
    }

    @Test
    fun pullNeverPassesItsLimitAndResistsMoreAndMore() {
        val max = 200f
        var last = 0f
        var lastStep = Float.MAX_VALUE
        for (raw in 50..2000 step 50) {
            val shown = PullRefreshRules.shown(raw.toFloat(), max)
            assertTrue(shown < max && shown > last)
            assertTrue(shown - last <= lastStep + 0.001f)
            lastStep = shown - last
            last = shown
        }
        assertEquals(0f, PullRefreshRules.shown(-30f, max), 0f)
    }

    @Test
    fun pullThresholdIsReachable() {
        val raw = PullRefreshRules.rawFor(200f * PullRefreshRules.THRESHOLD, 200f)
        assertEquals(200f * PullRefreshRules.THRESHOLD, PullRefreshRules.shown(raw, 200f), 0.01f)
        assertTrue(PullRefreshRules.sweep(1f) > PullRefreshRules.sweep(0f))
    }
}
