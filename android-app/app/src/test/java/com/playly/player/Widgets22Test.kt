package com.playly.player

import com.playly.player.widget.WidgetRules
import com.playly.player.widget.WidgetVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.2 stage S5: the 5x2 large widget and the new 2x2 square. */
class Widgets22Test {
    @Test
    fun variantsIncludeSquareAndOnlyLargeTicks() {
        assertEquals(
            listOf(WidgetVariant.SMALL, WidgetVariant.STRIP, WidgetVariant.LARGE, WidgetVariant.SQUARE),
            WidgetVariant.entries.toList(),
        )
        assertEquals(setOf(WidgetVariant.LARGE), WidgetVariant.TICKING)
        assertEquals(4, WidgetVariant.entries.map { it.provider }.toSet().size)
        assertEquals(4, WidgetVariant.entries.map { it.layout }.toSet().size)
    }

    @Test
    fun largeTitleGetsTwoLinesWhenTall() {
        assertEquals(1, WidgetRules.largeTitleLines(110))
        assertEquals(1, WidgetRules.largeTitleLines(WidgetRules.LARGE_TALL_DP - 1))
        assertEquals(2, WidgetRules.largeTitleLines(WidgetRules.LARGE_TALL_DP))
        assertEquals(2, WidgetRules.largeTitleLines(220))
        // Size unknown (older launcher without options): the roomy layout.
        assertEquals(2, WidgetRules.largeTitleLines(0))
    }

    @Test
    fun squareCoverIsTheLargestAndStaysInBudget() {
        assertTrue(WidgetRules.SQUARE_COVER_DP >= WidgetRules.LARGE_COVER_DP)
        assertEquals(160, WidgetRules.coverTargetPx(WidgetRules.SQUARE_COVER_DP, density = 1f))
        val px = WidgetRules.coverTargetPx(WidgetRules.SQUARE_COVER_DP, density = 3f)
        assertTrue(px.toLong() * px * 4 <= WidgetRules.COVER_BUDGET_BYTES)
    }
}
