package com.playly.player.playback

/**
 * Which queue windows the full player's cover pager shows and preloads, kept apart for unit tests.
 * The steps come from the player's own order (the timeline's next / previous window for the
 * current shuffle and repeat mode), so the pager always matches what a skip would play.
 */
internal object QueueNeighborRules {
    /** Covers decoded ahead on each side: the neighbours plus one more, so quick swipes find them ready. */
    const val PRELOAD_DEPTH = 2

    /** [previous] / [next]: the neighbours shown beside the cover; [preload]: every window to decode, nearest first. */
    data class Neighborhood(val previous: Int?, val next: Int?, val preload: List<Int>)

    /**
     * [step] gives the window after (forward) or before a window in play order, null at the
     * queue's edge. The current window is never its own neighbour (a one-track repeat-all queue);
     * a short wrapped queue lists each window once in [preload].
     */
    fun around(current: Int, step: (index: Int, forward: Boolean) -> Int?, depth: Int = PRELOAD_DEPTH): Neighborhood {
        fun walk(forward: Boolean): List<Int> {
            val out = ArrayList<Int>(depth)
            var at = current
            repeat(depth) {
                val n = step(at, forward) ?: return out
                if (n == current) return out
                out += n
                at = n
            }
            return out
        }
        val ahead = walk(true)
        val behind = walk(false)
        val preload = LinkedHashSet<Int>()
        for (i in 0 until maxOf(ahead.size, behind.size)) {
            ahead.getOrNull(i)?.let(preload::add)
            behind.getOrNull(i)?.let(preload::add)
        }
        return Neighborhood(previous = behind.firstOrNull(), next = ahead.firstOrNull(), preload = preload.toList())
    }

    /**
     * A step over an explicit play [order] (window indices; the shuffle order when shuffle is on),
     * wrapping when [wrap] (repeat-all). Repeat-one steps like off, as seekToNext/PreviousMediaItem do.
     */
    fun orderStep(order: List<Int>, wrap: Boolean): (Int, Boolean) -> Int? = { index, forward ->
        val pos = order.indexOf(index)
        if (pos < 0 || order.isEmpty()) {
            null
        } else {
            val to = pos + if (forward) 1 else -1
            when {
                to in order.indices -> order[to]
                !wrap -> null
                else -> order[(to + order.size) % order.size]
            }
        }
    }
}
