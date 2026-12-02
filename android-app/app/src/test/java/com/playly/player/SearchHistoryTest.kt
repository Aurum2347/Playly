package com.playly.player

import com.playly.player.data.search.SearchHistoryRules
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {
    @Test
    fun newestFirstWithoutRepeatsIgnoringCase() {
        var history = emptyList<String>()
        history = SearchHistoryRules.add(history, "  queen ")
        history = SearchHistoryRules.add(history, "muse")
        history = SearchHistoryRules.add(history, "Queen")
        assertEquals(listOf("Queen", "muse"), history)
    }

    @Test
    fun blankQueriesAreNotKeptAndSpacesCollapse() {
        assertEquals(emptyList<String>(), SearchHistoryRules.add(emptyList(), "   "))
        assertEquals(listOf("pink floyd"), SearchHistoryRules.add(emptyList(), "pink   floyd"))
    }

    @Test
    fun oldestFallsOffPastTheLimit() {
        var history = emptyList<String>()
        repeat(SearchHistoryRules.LIMIT + 5) { history = SearchHistoryRules.add(history, "q$it") }
        assertEquals(SearchHistoryRules.LIMIT, history.size)
        assertEquals("q${SearchHistoryRules.LIMIT + 4}", history.first())
    }

    @Test
    fun removeTakesOnlyThatQueryAndStorageRoundTrips() {
        val history = listOf("a", "b", "c")
        assertEquals(listOf("a", "c"), SearchHistoryRules.remove(history, "b"))
        assertEquals(history, SearchHistoryRules.decode(SearchHistoryRules.encode(history)))
        assertEquals(emptyList<String>(), SearchHistoryRules.decode(null))
    }
}
