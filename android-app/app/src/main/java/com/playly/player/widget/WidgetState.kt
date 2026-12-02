package com.playly.player.widget

/** What the home-screen widgets show (2.1, stage 8; fix round stage 6). */
data class WidgetState(
    val title: String? = null,
    val artist: String? = null,
    val playing: Boolean = false,
    /** The cover's uri, so the same cover is not decoded again for a play / pause. */
    val artworkKey: String? = null,
) {
    val hasTrack: Boolean get() = !title.isNullOrBlank()
}

/** Where the large widget's progress stands; [atElapsedMs] is the elapsedRealtime of [positionMs]. */
data class WidgetProgress(val positionMs: Long = 0, val durationMs: Long = 0, val atElapsedMs: Long = 0) {
    /** 0..1000 for the ProgressBar; 0 while the length is unknown. */
    val permille: Int
        get() = if (durationMs <= 0) 0 else (positionMs.coerceIn(0, durationMs) * 1000 / durationMs).toInt()
}

object WidgetRules {
    /** Below this width (dp) the strip widget leaves the cover out. */
    const val FULL_MIN_WIDTH_DP = 180

    /** Largest cover edge the widget asks for: big enough for the large widget, small for binder. */
    const val MAX_COVER_PX = 512

    /** Bytes one ARGB cover may take; every placed widget gets its own copy over binder. */
    const val COVER_BUDGET_BYTES = 640 * 1024

    /** The large widget's cover edge (dp); every variant draws a copy of the one bitmap ([SQUARE_COVER_DP]). */
    const val LARGE_COVER_DP = 112

    /** The 2x2 square's cover fills the tile: the largest cover, so the one the shared bitmap is loaded at. */
    const val SQUARE_COVER_DP = 160

    /** The 5x2 large widget shows a two-line title once it is at least this tall (dp). */
    const val LARGE_TALL_DP = 150

    /** The large widget's progress refresh while playing; the elapsed time runs on its own (Chronometer). */
    const val PROGRESS_TICK_MS = 15_000L

    fun state(title: CharSequence?, artist: CharSequence?, showPlayButton: Boolean, artworkUri: String?, hasItem: Boolean): WidgetState =
        if (!hasItem) WidgetState() else WidgetState(
            title = title?.toString()?.trim()?.takeIf { it.isNotEmpty() },
            artist = artist?.toString()?.trim()?.takeIf { it.isNotEmpty() },
            playing = !showPlayButton,
            artworkKey = artworkUri,
        )

    /**
     * The player has no item: before the saved queue is back (process just started) the widget
     * keeps the last track, paused, instead of "nothing playing". Once settled, empty is empty.
     */
    fun shown(live: WidgetState, saved: WidgetState?, hasItem: Boolean, settled: Boolean): WidgetState = when {
        hasItem -> live
        !settled && saved != null && saved.hasTrack -> saved.copy(playing = false)
        else -> WidgetState()
    }

    /** Cover edge in px: the large widget's cover at [density], within [MAX_COVER_PX] and the byte budget. */
    fun coverTargetPx(coverDp: Int = LARGE_COVER_DP, density: Float, maxPx: Int = MAX_COVER_PX, budgetBytes: Int = COVER_BUDGET_BYTES): Int {
        val wanted = Math.ceil(coverDp * density.coerceAtLeast(0.5f).toDouble()).toInt()
        val byBudget = Math.sqrt(budgetBytes / 4.0).toInt()
        return wanted.coerceAtMost(maxPx).coerceAtMost(byBudget).coerceAtLeast(MIN_COVER_PX)
    }

    /** Scaled size for a [width] x [height] source whose longer edge must fit [target] (never upscales). */
    fun scaledSize(width: Int, height: Int, target: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val longest = maxOf(width, height)
        if (longest <= target) return width to height
        val scale = target.toDouble() / longest
        return maxOf(1, Math.round(width * scale).toInt()) to maxOf(1, Math.round(height * scale).toInt())
    }

    /** Periodic progress refresh only while playing, with a progress widget (large) placed and the screen on. */
    fun shouldTick(playing: Boolean, hasLargeWidget: Boolean, interactive: Boolean): Boolean =
        playing && hasLargeWidget && interactive

    /** Black or white, whichever reads better on [argb] (the accent behind the play icon). */
    fun onAccent(argb: Int): Int = if (luminance(argb) > 0.4) BLACK else WHITE

    /** The panel: Playly's raised dark surface with a little of the accent mixed in. */
    fun background(accent: Int): Int = mix(PANEL, accent or (0xFF shl 24), PANEL_ACCENT_SHARE)

    /** Opaque version of the app accent. */
    fun accent(accentColor: Int?, choiceArgb: Long): Int = (accentColor ?: choiceArgb.toInt()) or (0xFF shl 24)

    /** Title lines on the large widget: two when it is tall enough, else one so the buttons stay in. */
    fun largeTitleLines(heightDp: Int): Int = if (heightDp <= 0 || heightDp >= LARGE_TALL_DP) 2 else 1

    fun full(minWidthDp: Int): Boolean = minWidthDp <= 0 || minWidthDp >= FULL_MIN_WIDTH_DP

    /** "03:07" / "1:02:03", the way the Chronometer beside it counts (DateUtils.formatElapsedTime). */
    fun duration(ms: Long): String {
        if (ms < 0) return ""
        val total = ms / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(java.util.Locale.ROOT, "%02d:%02d", m, s)
    }

    internal fun mix(a: Int, b: Int, share: Double): Int {
        fun ch(c: Int, shift: Int) = c shr shift and 0xFF
        fun blend(shift: Int) = Math.round(ch(a, shift) * (1 - share) + ch(b, shift) * share).toInt()
        return (0xFF shl 24) or (blend(16) shl 16) or (blend(8) shl 8) or blend(0)
    }

    private fun luminance(argb: Int): Double {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(argb shr 16 and 0xFF) + 0.7152 * lin(argb shr 8 and 0xFF) + 0.0722 * lin(argb and 0xFF)
    }

    private const val MIN_COVER_PX = 64
    private const val PANEL = 0xFF141417.toInt()
    private const val PANEL_ACCENT_SHARE = 0.14
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
}
