package com.nuvio.tv.household

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseholdSportsDaysTest {
    // Sample button widths for a fortnight, including the longer relative labels.
    private val widths = intArrayOf(66, 67, 61, 55, 59, 57, 79, 57, 80, 61, 48, 53, 55, 57, 53)
    private val today = 7
    private val gap = 4

    @Test fun wholeDatesFillTheHubAndPreviewFromTheFirstFrame() {
        // 960dp hub less outer padding and the two 4dp insets, or a 470dp preview column.
        assertEquals(2..14, HouseholdSports.dayWindow(widths, 860, gap, today, today))
        assertEquals(6..12, HouseholdSports.dayWindow(widths, 462, gap, today, today))
        assertEquals(widths.indices, HouseholdSports.dayWindow(widths, 1200, gap, today, today))
    }

    @Test fun theNextDateAppearsOnlyWhenTheWholeLabelAndGapFit() {
        val threeDays = widths[today - 1] + widths[today] + widths[today + 1] + 2 * gap
        assertEquals(6..8, HouseholdSports.dayWindow(widths, threeDays, gap, today, today))
        assertEquals(5..7, HouseholdSports.dayWindow(widths, threeDays - 1, gap, today, today))
    }

    @Test fun everyFocusPositionFitsAndTheSelectedDayStaysVisibleWhenPossible() {
        for (available in listOf(80, 101, 231, 462, 860, 1100)) {
            for (selected in widths.indices) for (focused in widths.indices) {
                val visible = HouseholdSports.dayWindow(widths, available, gap, selected, focused)
                assertTrue(focused in visible)
                val used = visible.sumOf { widths[it] + gap } - gap
                assertTrue(used <= available)
                val span = minOf(selected, focused)..maxOf(selected, focused)
                if (span.sumOf { widths[it] + gap } - gap <= available) assertTrue(selected in visible)
            }
        }
    }
}
