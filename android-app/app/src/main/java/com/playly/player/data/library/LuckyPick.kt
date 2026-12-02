package com.playly.player.data.library

import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** What the dice knows of one track: counted plays and when it last started (epoch ms), if ever. */
data class LuckyStats(val plays: Int = 0, val lastPlayedAt: Long? = null)

/**
 * 2.3 S3, the dice ("Feeling lucky"): a weighted random track. Pure and unit-tested.
 *
 * - Just played tracks are rare: the weight climbs back from [RECENT_FLOOR] towards 1 as the
 *   hours since the last start pass ([RECENCY_HOURS] is the time constant).
 * - Rarely played tracks are boosted: never played = 1, then it falls like 1 / (1 + ln(1 + plays)).
 * - Every weight stays above [MIN_WEIGHT], so any track can still come up.
 */
object LuckyPick {
    const val RECENCY_HOURS = 72.0
    const val RECENT_FLOOR = 0.05
    const val MIN_WEIGHT = 0.01
    private const val HOUR_MS = 3_600_000.0

    fun weight(stats: LuckyStats?, now: Long): Double {
        if (stats == null) return 1.0
        val recency = stats.lastPlayedAt?.let { at ->
            val hours = ((now - at).coerceAtLeast(0L)) / HOUR_MS
            1.0 - (1.0 - RECENT_FLOOR) * exp(-hours / RECENCY_HOURS)
        } ?: 1.0
        val rarity = 1.0 / (1.0 + ln(1.0 + stats.plays.coerceAtLeast(0)))
        return (recency * rarity).coerceAtLeast(MIN_WEIGHT)
    }

    /** One of [ids] at random by [weight]; null when [ids] is empty. */
    fun pick(ids: List<Long>, stats: Map<Long, LuckyStats>, now: Long, random: Random): Long? {
        if (ids.isEmpty()) return null
        val weights = DoubleArray(ids.size) { weight(stats[ids[it]], now) }
        var roll = random.nextDouble() * weights.sum()
        for (i in ids.indices) {
            roll -= weights[i]
            if (roll < 0) return ids[i]
        }
        return ids.last()
    }
}

/**
 * The dice of one app session: a track it picked does not come up again until every track has
 * had its turn; then the memory starts over. Never the track that is on now while others are left.
 */
class LuckySession(private val random: Random = Random.Default) {
    private val picked = mutableSetOf<Long>()

    /** The ids already picked this session (for tests). */
    val pickedIds: Set<Long> get() = synchronized(this) { picked.toSet() }

    fun next(ids: List<Long>, stats: Map<Long, LuckyStats>, currentId: Long?, now: Long): Long? = synchronized(this) {
        val distinct = ids.distinct()
        if (distinct.isEmpty()) return null
        picked.retainAll(distinct.toSet())
        var pool = distinct.filter { it !in picked && it != currentId }
        if (pool.isEmpty()) {
            picked.clear()
            pool = distinct.filter { it != currentId }.ifEmpty { distinct }
        }
        val id = LuckyPick.pick(pool, stats, now, random) ?: return null
        picked += id
        id
    }
}
