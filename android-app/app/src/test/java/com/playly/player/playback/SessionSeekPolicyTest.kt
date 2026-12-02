package com.playly.player.playback

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.3 S2 regression: the system controls must not lose the length / seek of a local track. */
class SessionSeekPolicyTest {
    @Test
    fun playerDurationWinsOnceKnown() {
        assertEquals(149_999L, SessionSeekPolicy.duration(149_999, 150_024))
        assertEquals(49_497L, SessionSeekPolicy.duration(49_497, null))
    }

    @Test
    fun libraryDurationStandsInWhileThePlayerDoesNotKnow() {
        assertEquals(150_000L, SessionSeekPolicy.duration(C.TIME_UNSET, 150_000))
        assertEquals(150_000L, SessionSeekPolicy.duration(0, 150_000))
    }

    @Test
    fun unknownStaysUnknownWithoutALibraryLength() {
        assertEquals(C.TIME_UNSET, SessionSeekPolicy.duration(C.TIME_UNSET, null))
        assertEquals(C.TIME_UNSET, SessionSeekPolicy.duration(C.TIME_UNSET, 0))
        assertEquals(C.TIME_UNSET, SessionSeekPolicy.duration(C.TIME_UNSET, 500))
    }

    @Test
    fun seekIsBridgedForAnActiveItemWithAKnownLength() {
        assertTrue(SessionSeekPolicy.seekable(playerSeekable = true, hasCurrentItem = true, active = true, libraryDurationMs = null))
        assertTrue(SessionSeekPolicy.seekable(playerSeekable = false, hasCurrentItem = true, active = true, libraryDurationMs = 150_000))
    }

    @Test
    fun seekIsNotInventedWithoutItemLengthOrActivity() {
        assertFalse(SessionSeekPolicy.seekable(playerSeekable = false, hasCurrentItem = false, active = true, libraryDurationMs = 150_000))
        assertFalse(SessionSeekPolicy.seekable(playerSeekable = false, hasCurrentItem = true, active = false, libraryDurationMs = 150_000))
        assertFalse(SessionSeekPolicy.seekable(playerSeekable = false, hasCurrentItem = true, active = true, libraryDurationMs = null))
        assertFalse(SessionSeekPolicy.seekable(playerSeekable = false, hasCurrentItem = true, active = true, libraryDurationMs = 0))
    }
}
