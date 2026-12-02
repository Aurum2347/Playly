package com.playly.player

import com.playly.player.data.lyrics.DraftLine
import com.playly.player.data.lyrics.LrcParser
import com.playly.player.data.lyrics.Lyrics
import com.playly.player.data.lyrics.LyricsDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsDraftTest {
    @Test
    fun stampMovesCursorToNextLine() {
        val lines = LyricsDraft.parse("one\ntwo\nthree")
        val (stamped, next) = LyricsDraft.stampAt(lines, 0, 12_340)
        assertEquals(1, next)
        assertEquals(12_340L, stamped[0].timeMs)
        assertEquals("[00:12.34]one\ntwo\nthree", LyricsDraft.text(stamped))
    }

    @Test
    fun lastLineKeepsCursor() {
        val (_, next) = LyricsDraft.stampAt(LyricsDraft.parse("a\nb"), 1, 1_000)
        assertEquals(1, next)
    }

    @Test
    fun rawTextRoundTrips() {
        val raw = "[00:01.00]first\n\n[01:02.50]second\nunstamped"
        val lines = LyricsDraft.parse(raw)
        assertEquals(listOf(DraftLine(1_000, "first"), DraftLine(null, ""), DraftLine(62_500, "second"), DraftLine(null, "unstamped")), lines)
        assertEquals("[00:01.00]first\n\n[01:02.50]second\nunstamped", LyricsDraft.text(lines))
    }

    @Test
    fun savedLrcKeepsUnstampedWordsAndDropsBlankSeparators() {
        val lines = LyricsDraft.parse("[00:05.00]a\n\nb\n[00:20.00]c")
        val lrc = LyricsDraft.lrc(lines)
        assertEquals("[00:05.00]a\n[00:05.00]b\n[00:20.00]c", lrc)
        val parsed = LrcParser.parse(lrc) as Lyrics.Synced
        assertEquals(listOf("a", "b", "c"), parsed.lines.map { it.text })
    }

    @Test
    fun withoutStampsItSavesPlainText() {
        assertEquals("a\n\nb", LyricsDraft.lrc(LyricsDraft.parse("\na\n\nb\n\n")))
    }

    @Test
    fun metadataTagsAreDropped() {
        assertTrue(LyricsDraft.parse("[ar:Someone]\n[ti:Song]\nword").single().text == "word")
    }

    @Test
    fun syncedLyricsOpenStamped() {
        val draft = LyricsDraft.from(Lyrics.Synced(listOf(com.playly.player.data.lyrics.LyricLine(3_000, "x"))))
        assertEquals(listOf(DraftLine(3_000, "x")), draft)
        assertEquals(0, LyricsDraft.unstamped(draft))
    }
}
