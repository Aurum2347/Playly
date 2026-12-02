package com.playly.player

import com.playly.player.data.db.ListeningDayTotal
import com.playly.player.playback.ListeningTracker
import com.playly.player.ui.screens.stats.StatsPeriod
import com.playly.player.ui.screens.stats.StatsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StatsAndListeningTest {
    private var now = 0L
    private val tracker = ListeningTracker { now }

    @Test
    fun playCountsOnceAfterThirtySeconds() {
        tracker.newTrack(1L, isPlaying = true, duration = 200_000)
        now = 20_000
        val first = tracker.flush()!!
        assertEquals(20_000, first.millis)
        assertFalse(first.play)
        now = 31_000
        assertTrue(tracker.flush()!!.play)
        now = 60_000
        assertFalse(tracker.flush()!!.play)
    }

    @Test
    fun shortTrackCountsAtHalfItsLength() {
        tracker.newTrack(1L, isPlaying = true, duration = 40_000)
        now = 20_000
        assertTrue(tracker.flush()!!.play)
    }

    @Test
    fun pausedTimeIsNotCounted() {
        tracker.newTrack(1L, isPlaying = true, duration = 200_000)
        now = 10_000
        tracker.setPlaying(false)
        now = 500_000
        assertNull(tracker.flush())
        tracker.setPlaying(true)
        now = 505_000
        assertEquals(5_000, tracker.flush()!!.millis)
    }

    @Test
    fun doubleSpeedReachesThresholdInHalfTheRealTime() {
        tracker.newTrack(1L, isPlaying = true, duration = 40_000)
        tracker.setSpeed(2f)
        now = 10_000
        val chunk = tracker.flush()!!
        // Real time is stored, the threshold (20 s of track) is met in 10 s.
        assertEquals(10_000, chunk.millis)
        assertTrue(chunk.play)
    }

    @Test
    fun trackChangeBooksTheOldTrackAndStartsOver() {
        tracker.newTrack(1L, isPlaying = true, duration = 200_000)
        now = 35_000
        val old = tracker.newTrack(2L, isPlaying = true, duration = 200_000)!!
        assertEquals(1L, old.trackId)
        assertTrue(old.play)
        now = 40_000
        val next = tracker.flush()!!
        assertEquals(2L, next.trackId)
        assertFalse(next.play)
    }

    @Test
    fun durationLearnedLaterLowersThreshold() {
        tracker.newTrack(1L, isPlaying = true, duration = 0)
        now = 12_000
        assertFalse(tracker.flush()!!.play)
        tracker.setDuration(20_000)
        now = 13_000
        assertTrue(tracker.flush()!!.play)
    }

    @Test
    fun weekHasSevenDaysEndingToday() {
        val today = LocalDate.of(2026, 11, 30).toEpochDay()
        val bars = StatsViewModel.bars(StatsPeriod.Week, today - 6, today, listOf(ListeningDayTotal(today - 1, 5_000)))
        assertEquals(7, bars.size)
        assertEquals(5_000, bars[5].millis)
        assertTrue(bars.last().isLast)
        assertEquals(0, bars.last().millis)
    }

    @Test
    fun yearIsGroupedByMonth() {
        val today = LocalDate.of(2026, 11, 30).toEpochDay()
        val since = today - 364
        val days = listOf(
            ListeningDayTotal(LocalDate.of(2026, 11, 2).toEpochDay(), 1_000),
            ListeningDayTotal(LocalDate.of(2026, 11, 20).toEpochDay(), 2_000),
        )
        val bars = StatsViewModel.bars(StatsPeriod.Year, since, today, days)
        assertEquals(12, bars.size) // Dec 2025 .. Nov 2026
        assertEquals(3_000, bars.last().millis)
    }

    @Test
    fun longHistoryIsGroupedByYear() {
        val today = LocalDate.of(2026, 11, 30).toEpochDay()
        val since = LocalDate.of(2022, 3, 1).toEpochDay()
        val bars = StatsViewModel.bars(StatsPeriod.All, since, today, listOf(ListeningDayTotal(since, 7_000)))
        assertEquals(listOf("2022", "2023", "2024", "2025", "2026"), bars.map { it.label })
        assertEquals(7_000, bars.first().millis)
    }
}
