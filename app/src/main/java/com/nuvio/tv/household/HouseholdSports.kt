package com.nuvio.tv.household

import com.nuvio.tv.livetv.sports.League
import com.nuvio.tv.livetv.sports.Sport
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEvent

/** Household presentation defaults. Never create follows or remove events to prioritise them. */
internal object HouseholdSports {
    const val DRAWER_VISIT = "household.sports.drawerVisit"

    /**
     * Indices of complete day buttons, measured in pixels. Start one before the selected day,
     * slide only as far as focus requires, then fill spare space with whole earlier dates.
     */
    fun dayWindow(widths: IntArray, available: Int, gap: Int, selected: Int, focused: Int): IntRange {
        var first = minOf(focused, (selected - 1).coerceAtLeast(0))
        var last = focused
        var used = (first..last).sumOf { widths[it] + gap } - gap
        while (used > available && first < last) {
            used -= widths[first] + gap
            first++
        }
        while (last < widths.lastIndex && used + gap + widths[last + 1] <= available) {
            last++
            used += gap + widths[last]
        }
        while (first > 0 && used + gap + widths[first - 1] <= available) {
            first--
            used += gap + widths[first]
        }
        return first..last
    }

    // TVs outside the UK can otherwise omit Premiership Rugby, the URC or even the darts
    // listings. Supplement automatic region selection only. Explicit league choices still win.
    fun includeByDefault(league: League): Boolean =
        "UK" in league.regions && when (league.sport) {
            Sport.RUGBY, Sport.DARTS, Sport.GOLF -> true
            else -> false
        }

    fun priority(league: League?): Int = when (league?.id) {
        "soccer/eng.1" -> 0
        "soccer/uefa.champions" -> 1
        "mma/ufc" -> 6
        else -> when (league?.sport) {
            Sport.FOOTBALL -> 2
            Sport.RUGBY -> 3
            Sport.DARTS -> 4
            Sport.GOLF -> 5
            else -> 7
        }
    }

    // Kotlin's stable sort preserves the original section's kickoff, channel and follow
    // tie-breaks within a priority. The caller keeps each time section separate.
    fun orderSection(events: List<SportsEvent>): List<SportsEvent> =
        events.sortedBy { priority(SportsCatalog.league(it.leagueId)) }
}
