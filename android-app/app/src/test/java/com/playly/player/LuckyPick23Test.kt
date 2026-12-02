package com.playly.player

import com.playly.player.data.library.LuckyPick
import com.playly.player.data.library.LuckySession
import com.playly.player.data.library.LuckyStats
import com.playly.player.ui.screens.library.DiceFaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 2.3 S3: the dice's weighted random track. */
class LuckyPick23Test {
    private val now = 1_000_000_000_000L
    private val hour = 3_600_000L

    @Test fun unknownTrackHasFullWeight() {
        assertEquals(1.0, LuckyPick.weight(null, now), 1e-9)
        assertEquals(1.0, LuckyPick.weight(LuckyStats(), now), 1e-9)
    }

    @Test fun justPlayedIsRareAndRecovers() {
        val justNow = LuckyPick.weight(LuckyStats(plays = 0, lastPlayedAt = now), now)
        val dayAgo = LuckyPick.weight(LuckyStats(plays = 0, lastPlayedAt = now - 24 * hour), now)
        val monthAgo = LuckyPick.weight(LuckyStats(plays = 0, lastPlayedAt = now - 720 * hour), now)
        assertEquals(LuckyPick.RECENT_FLOOR, justNow, 1e-9)
        assertTrue(justNow < dayAgo && dayAgo < monthAgo)
        assertTrue(monthAgo > 0.99)
    }

    @Test fun manyPlaysWeighLess() {
        val never = LuckyPick.weight(LuckyStats(plays = 0), now)
        val once = LuckyPick.weight(LuckyStats(plays = 1), now)
        val often = LuckyPick.weight(LuckyStats(plays = 50), now)
        assertTrue(never > once && once > often)
    }

    @Test fun weightNeverBelowFloorAndFutureTimeIsSafe() {
        val w = LuckyPick.weight(LuckyStats(plays = Int.MAX_VALUE, lastPlayedAt = now + 10 * hour), now)
        assertTrue(w >= LuckyPick.MIN_WEIGHT)
    }

    @Test fun pickEmptyIsNull() {
        assertNull(LuckyPick.pick(emptyList(), emptyMap(), now, Random(1)))
        assertNull(LuckySession(Random(1)).next(emptyList(), emptyMap(), null, now))
    }

    @Test fun pickFavoursFreshTracks() {
        val stats = mapOf(1L to LuckyStats(plays = 30, lastPlayedAt = now - hour))
        val random = Random(42)
        val counts = IntArray(3)
        repeat(3000) { counts[LuckyPick.pick(listOf(1L, 2L), stats, now, random)!!.toInt()]++ }
        assertTrue("stale ${counts[1]} vs fresh ${counts[2]}", counts[2] > counts[1] * 10)
    }

    @Test fun pickIsDeterministicForSeed() {
        val ids = (1L..50L).toList()
        val a = List(20) { LuckyPick.pick(ids, emptyMap(), now, Random(7)) }
        val b = List(20) { LuckyPick.pick(ids, emptyMap(), now, Random(7)) }
        assertEquals(a, b)
    }

    @Test fun sessionNeverRepeatsUntilExhausted() {
        val ids = (1L..20L).toList()
        val session = LuckySession(Random(3))
        val seen = List(20) { session.next(ids, emptyMap(), null, now)!! }
        assertEquals(20, seen.toSet().size)
        // All had a turn: the memory starts over and picks again.
        val again = session.next(ids, emptyMap(), null, now)
        assertTrue(again in ids)
        assertEquals(setOf(again), session.pickedIds)
    }

    @Test fun sessionSkipsCurrentWhileOthersLeft() {
        val session = LuckySession(Random(5))
        repeat(50) { assertNotEquals(2L, session.next(listOf(1L, 2L, 3L), emptyMap(), 2L, now)) }
    }

    @Test fun singleTrackStillComesBack() {
        val session = LuckySession(Random(5))
        assertEquals(9L, session.next(listOf(9L), emptyMap(), 9L, now))
        assertEquals(9L, session.next(listOf(9L), emptyMap(), 9L, now))
    }

    @Test fun removedTracksLeaveTheMemory() {
        val session = LuckySession(Random(11))
        session.next(listOf(1L, 2L, 3L), emptyMap(), null, now)
        session.next(listOf(4L, 5L), emptyMap(), null, now)
        assertTrue(session.pickedIds.all { it == 4L || it == 5L })
    }

    @Test fun diceRestsOnFiveAndLandsOnTarget() {
        val spin = intArrayOf(1, 2, 3, 4)
        assertEquals(DiceFaces.REST, DiceFaces.faceAt(0f, spin, 3))
        assertEquals(1, DiceFaces.faceAt(0.05f, spin, 3))
        assertEquals(3, DiceFaces.faceAt(0.95f, spin, 3))
        assertEquals(3, DiceFaces.faceAt(1.2f, spin, 3))
        assertEquals(DiceFaces.REST, DiceFaces.faceAt(1.6f, spin, 3))
        assertEquals(DiceFaces.REST, DiceFaces.faceAt(2f, spin, 3))
        assertEquals(3, DiceFaces.faceAt(0.3f, IntArray(0), 3))
    }

    @Test fun diceFacesHaveTheirPips() {
        (1..6).forEach { assertEquals(it, DiceFaces.pips(it).size) }
    }
}
