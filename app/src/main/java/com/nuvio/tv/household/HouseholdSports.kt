package com.nuvio.tv.household

import com.nuvio.tv.livetv.sports.League
import com.nuvio.tv.livetv.sports.Sport
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEvent

/** Household presentation defaults. Never create follows or remove events to prioritise them. */
internal object HouseholdSports {
    const val DRAWER_VISIT = "household.sports.drawerVisit"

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
