package com.playly.player

import com.playly.player.ui.actions.CopyPart
import com.playly.player.ui.actions.TrackCopy
import org.junit.Assert.assertEquals
import org.junit.Test

/** Playly Android 2.1, stage 8 batch A: copy text (profile and dice were removed in the 2.1 fixes). */
class Stage8aTest {
    @Test
    fun copyTextForEachPart() {
        assertEquals("Song", TrackCopy.text(CopyPart.Title, " Song ", "Band"))
        assertEquals("Band", TrackCopy.text(CopyPart.Artist, "Song", " Band"))
        assertEquals("Band — Song", TrackCopy.text(CopyPart.Both, "Song", "Band"))
    }

    @Test
    fun copyWithoutArtistFallsBackToTheTitle() {
        assertEquals("Song", TrackCopy.text(CopyPart.Both, "Song", null))
        assertEquals("Song", TrackCopy.text(CopyPart.Both, "Song", "  "))
        assertEquals("Song", TrackCopy.text(CopyPart.Artist, "Song", null))
        assertEquals(listOf(CopyPart.Title), TrackCopy.parts(null))
        assertEquals(listOf(CopyPart.Title), TrackCopy.parts(" "))
        assertEquals(CopyPart.entries.toList(), TrackCopy.parts("Band"))
    }
}
