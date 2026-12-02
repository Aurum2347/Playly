package com.playly.player.data.lyrics

import java.util.Locale

/** One line in the lyrics editor; [timeMs] null until it is stamped. */
data class DraftLine(val timeMs: Long?, val text: String)

/**
 * The lyrics editor's model and its LRC text (desktop parity: "Отметить строку" stamps the
 * current line with the playback position and moves on). Pure, so it is unit-tested.
 */
object LyricsDraft {
    private val LEADING_TAGS = Regex("""^((?:\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?])+)""")
    private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val META_TAG = Regex("""^\[[a-z]+:.*]$""", RegexOption.IGNORE_CASE)

    fun from(lyrics: Lyrics?): List<DraftLine> = when (lyrics) {
        is Lyrics.Synced -> lyrics.lines.map { DraftLine(it.timeMs, it.text) }
        is Lyrics.Plain -> lyrics.lines.map { DraftLine(null, it) }
        null -> emptyList()
    }

    /** The raw editor text back to lines: a leading time tag stamps a line, metadata tags go. */
    fun parse(raw: String): List<DraftLine> {
        val lines = raw.replace("\r\n", "\n").split('\n').map { it.trim() }.filterNot { META_TAG.matches(it) }
        val first = lines.indexOfFirst { it.isNotEmpty() }
        if (first < 0) return emptyList()
        val last = lines.indexOfLast { it.isNotEmpty() }
        return lines.subList(first, last + 1).map { line ->
            val tags = LEADING_TAGS.find(line)
            if (tags == null) {
                DraftLine(null, line)
            } else {
                val m = TIME_TAG.find(tags.value)!!
                DraftLine(timeOf(m), line.substring(tags.value.length).trim())
            }
        }
    }

    /** What the raw editor shows: "[01:02.34]text" for stamped lines, the text alone otherwise. */
    fun text(lines: List<DraftLine>): String = lines.joinToString("\n") { line ->
        line.timeMs?.let { stamp(it) + line.text } ?: line.text
    }

    /**
     * What is saved. Without any stamp: plain text. With stamps, an unstamped line keeps the
     * time of the line before it (so a half-done draft loses no text), and unstamped blank
     * lines, which only split verses, are left out.
     */
    fun lrc(lines: List<DraftLine>): String {
        if (lines.none { it.timeMs != null }) return lines.joinToString("\n") { it.text }.trim()
        var previous = 0L
        val out = ArrayList<String>(lines.size)
        for (line in lines) {
            val time = line.timeMs
            if (time != null) {
                previous = time
                out += stamp(time) + line.text
            } else if (line.text.isNotEmpty()) {
                out += stamp(previous) + line.text
            }
        }
        return out.joinToString("\n")
    }

    /** Lines with words still waiting for a stamp (blank lines do not count). */
    fun unstamped(lines: List<DraftLine>): Int = lines.count { it.timeMs == null && it.text.isNotEmpty() }

    /** Stamps line [index] at [timeMs]; returns the new lines and where the cursor goes next. */
    fun stampAt(lines: List<DraftLine>, index: Int, timeMs: Long): Pair<List<DraftLine>, Int> {
        if (index !in lines.indices) return lines to index
        val updated = lines.toMutableList().also { it[index] = it[index].copy(timeMs = timeMs.coerceAtLeast(0)) }
        return updated to (index + 1).coerceAtMost(lines.lastIndex)
    }

    fun clearAt(lines: List<DraftLine>, index: Int): List<DraftLine> {
        if (index !in lines.indices) return lines
        return lines.toMutableList().also { it[index] = it[index].copy(timeMs = null) }
    }

    /** "[mm:ss.xx]" as the desktop writes it. */
    fun stamp(ms: Long): String = String.format(Locale.ROOT, "[%02d:%02d.%02d]", ms / 60_000, ms / 1000 % 60, ms / 10 % 100)

    /** "1:02.3" for the editor's time column. */
    fun label(ms: Long): String = String.format(Locale.ROOT, "%d:%02d.%d", ms / 60_000, ms / 1000 % 60, ms / 100 % 10)

    private fun timeOf(m: MatchResult): Long {
        val frac = m.groupValues[3]
        val fracMs = when (frac.length) {
            0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return (m.groupValues[1].toLong() * 60 + m.groupValues[2].toLong()) * 1000 + fracMs
    }
}
