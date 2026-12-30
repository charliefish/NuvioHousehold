package com.nuvio.tv.household

import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.sports.DaySections
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.SportsEvent
import org.junit.Assert.*
import org.junit.Test

class HouseholdHomeTest {
    private val rows = HouseholdHome.forProfile(emptyList())
    private val road = HomeLiveRow.FRANCHISES
    private val order = rows.map { it.key }

    @Test fun stableRowsKeepRoadMapsAndDoNotDuplicateProgress() {
        assertEquals(listOf("Live Sports Now", "Today's Football", "Recently Watched Channels", "Favourite Channels",
            "Recently Added Movies", "Recently Added Series", ""), rows.map { it.title })
        assertEquals(listOf("", "sport:FOOTBALL", ChannelGroup.RECENT, ChannelGroup.FAVORITES,
            HomeLiveRow.VOD_RECENT_MOVIES, HomeLiveRow.VOD_RECENT_SERIES, ""), rows.map { it.source })
        assertEquals(road.key, rows.last().key)
        assertFalse(rows.any { it.source == HomeLiveRow.VOD_CONTINUE })
        assertEquals(order.size, order.distinct().size)
        assertEquals(rows, HouseholdHome.forProfile(rows))
        assertEquals(rows, HouseholdHome.forProfile(listOf(road)))
        assertEquals(rows, HomeLiveRow.decode(HomeLiveRow.encode(rows)))
    }

    @Test fun defaultsStayInOrderOnUpgradeAndRestart() {
        assertEquals(order, HomeLiveRow.placeFranchises(order, emptyList()))
        val old = listOf(road.key, "other")
        val merged = old + order.dropLast(1)
        assertEquals(order + "other", HomeLiveRow.placeFranchises(merged, old))
        val next = old.toMutableList()
        rows.filter { it.key !in old }.forEach { r -> next.add(next.indexOf(r.after) + 1, r.key) }
        assertEquals(order + "other", next)
        assertEquals(next, HomeLiveRow.placeFranchises(next, next))
    }

    @Test fun nativeContinueWatchingFollowsOnlyTheAvailableSportsRows() {
        for (included in listOf(order.take(2), order.take(1), order.drop(1).take(1), emptyList())) {
            val rest = listOf("on_demand_continue_watching") + order.drop(2)
            val actual = (rest + included.reversed()).sortedBy(HouseholdHome::topRank)
            assertEquals(included + rest, actual)
        }
    }

    @Test fun customAndUnknownRowsSurvive() {
        val existing = listOf(HomeLiveRow("custom", HomeLiveRow.KIND_CHANNELS, "group:local"), road)
        assertEquals(existing, HouseholdHome.forProfile(existing))
        val future = listOf(HomeLiveRow("newer", "future", "v2"))
        assertEquals(future, HouseholdHome.forProfile(future))
        assertEquals(order.reversed(), HouseholdHome.managedOrder(order.reversed(), order.reversed()))
    }

    private fun event(id: String, league: String, state: GameState) =
        SportsEvent(id, league, 1_800_000_000_000L, true, state, id, null, null, null, null)

    @Test fun todayReusesTheSportsSectionsWithoutAWeekAheadFallback() {
        val premier = event("a", "soccer/eng.1", GameState.LIVE)
        val ucl = event("b", "soccer/uefa.champions", GameState.PRE)
        val result = event("c", "soccer/esp.1", GameState.POST)
        val rugby = event("d", "rugby/180659", GameState.LIVE)
        val golf = event("e", "golf/pga", GameState.LIVE).copy(hasTime = false)
        val rows = HouseholdHome.today(DaySections(listOf(golf), listOf(premier, rugby), listOf(ucl, ucl), listOf(result), 2))
        assertEquals(listOf(premier, rugby), rows[HouseholdHome.LIVE])
        val football = rows.getValue(HouseholdHome.FOOTBALL)
        assertEquals(listOf(premier, ucl, result), football)
        assertEquals(football, HouseholdHome.cards(football, emptyList()).map { it.event })
        assertTrue(HouseholdHome.cards(football, emptyList()).all { it.channels.isEmpty() })
    }

    @Test fun emptySportsAndNoFootballStayEmpty() {
        val soon = event("a", "mma/ufc", GameState.PRE)
        val rows = HouseholdHome.today(DaySections(emptyList(), emptyList(), listOf(soon), emptyList(), 0))
        assertTrue(rows.getValue(HouseholdHome.LIVE).isEmpty())
        assertTrue(rows.getValue(HouseholdHome.FOOTBALL).isEmpty())
    }
}
