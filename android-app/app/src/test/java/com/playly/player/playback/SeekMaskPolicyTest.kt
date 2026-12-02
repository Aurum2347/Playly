package com.playly.player.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.3 phone round: a shade seek must not show the system controls a buffering blip (HyperOS seek bar). */
class SeekMaskPolicyTest {
    private val until = 10_000L

    @Test
    fun seekOnReadyTrackStartsMask() {
        assertTrue(SeekMaskPolicy.starts(Player.STATE_READY, sameItem = true))
        assertFalse(SeekMaskPolicy.starts(Player.STATE_READY, sameItem = false))
        assertFalse(SeekMaskPolicy.starts(Player.STATE_BUFFERING, sameItem = true))
        assertFalse(SeekMaskPolicy.starts(Player.STATE_ENDED, sameItem = true))
        assertFalse(SeekMaskPolicy.starts(Player.STATE_IDLE, sameItem = true))
    }

    @Test
    fun bufferingBlipOfSeekIsReportedAsReady() {
        val masking = SeekMaskPolicy.masking(Player.STATE_BUFFERING, 2, 2, until, 9_000L)
        assertTrue(masking)
        assertEquals(Player.STATE_READY, SeekMaskPolicy.state(Player.STATE_BUFFERING, masking))
    }

    @Test
    fun maskEndsWithWindowTrackChangeOrRealState() {
        assertFalse(SeekMaskPolicy.masking(Player.STATE_BUFFERING, 2, 2, until, until))
        assertFalse(SeekMaskPolicy.masking(Player.STATE_BUFFERING, 2, 3, until, 0L))
        assertFalse(SeekMaskPolicy.masking(Player.STATE_BUFFERING, -1, -1, until, 0L))
        assertFalse(SeekMaskPolicy.masking(Player.STATE_ENDED, 2, 2, until, 0L))
        assertEquals(Player.STATE_ENDED, SeekMaskPolicy.state(Player.STATE_ENDED, false))
        assertEquals(Player.STATE_BUFFERING, SeekMaskPolicy.state(Player.STATE_BUFFERING, false))
    }

    @Test
    fun maskedPlayingFollowsPlayWhenReady() {
        val none = Player.PLAYBACK_SUPPRESSION_REASON_NONE
        assertTrue(SeekMaskPolicy.isPlaying(false, masking = true, playWhenReady = true, suppression = none))
        assertFalse(SeekMaskPolicy.isPlaying(false, masking = true, playWhenReady = false, suppression = none))
        assertFalse(
            SeekMaskPolicy.isPlaying(
                false, masking = true, playWhenReady = true,
                suppression = Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS,
            ),
        )
        assertTrue(SeekMaskPolicy.isPlaying(true, masking = false, playWhenReady = false, suppression = none))
    }
}
