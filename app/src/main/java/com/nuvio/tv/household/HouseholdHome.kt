package com.nuvio.tv.household

import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.sports.DaySections
import com.nuvio.tv.livetv.sports.Sport
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsWatchGame

/** Row definitions only. Nuvio still owns the cards, progress, sources and actions. */
internal object HouseholdHome {
    const val LIVE = "house_live_now"
    const val FOOTBALL = "house_football_today"

    // Stable keys for the lifetime of a profile. Nuvio already has a Continue Watching row
    // with resume and Next Up, so the two Sports rows go ahead of that one in Modern Home.
    private val defaults by lazy {
        val wide = HomeLiveRow.SHAPE_LANDSCAPE
        listOf(
            HomeLiveRow(LIVE, HomeLiveRow.KIND_SPORTS, "", "Live Sports Now", startingSoon = false, shape = wide),
            HomeLiveRow(FOOTBALL, HomeLiveRow.KIND_SPORTS, "sport:FOOTBALL", "Today's Football", shape = wide),
            HomeLiveRow("house_recent", HomeLiveRow.KIND_CHANNELS, ChannelGroup.RECENT, "Recently Watched Channels", shape = wide),
            HomeLiveRow("house_favourites", HomeLiveRow.KIND_CHANNELS, ChannelGroup.FAVORITES, "Favourite Channels", shape = wide),
            HomeLiveRow("house_movies", HomeLiveRow.KIND_VOD, HomeLiveRow.VOD_RECENT_MOVIES, "Recently Added Movies"),
            HomeLiveRow("house_series", HomeLiveRow.KIND_VOD, HomeLiveRow.VOD_RECENT_SERIES, "Recently Added Series")
        )
    }

    /** Empty profiles and upgrades with just the upstream Road Maps row get the defaults.
     * Leave an existing custom or synced layout intact, including unknown future row kinds. */
    fun forProfile(saved: List<HomeLiveRow>): List<HomeLiveRow> {
        if (saved.any { it.kind != HomeLiveRow.KIND_FRANCHISES }) return saved
        val roadMaps = saved.firstOrNull() ?: HomeLiveRow.FRANCHISES
        val rows = defaults + roadMaps
        return rows.mapIndexed { i, row -> row.copy(after = rows.getOrNull(i - 1)?.key.orEmpty()) }
    }

    /** The old profile may already have the Road Maps key at the top. */
    fun managedOrder(order: List<String>, saved: List<String>): List<String>? {
        val keys = defaults.map { it.key }
        if (keys.none { it in order }) return null
        if (keys.any { it in saved }) return order
        val first = (keys + HomeLiveRow.FRANCHISES.key).filter { it in order }
        return first + order.filterNot { it in first }
    }

    fun topRank(key: String) = when (key) {
        HomeLiveRow.KEY_PREFIX + LIVE -> 0
        HomeLiveRow.KEY_PREFIX + FOOTBALL -> 1
        else -> 2
    }

    fun isSports(id: String) = id == LIVE || id == FOOTBALL

    // Reuse All Events' local-day boundaries, score delay, visibility and competition order.
    fun today(sections: DaySections): Map<String, List<SportsEvent>> = mapOf(
        LIVE to sections.live.distinctBy { it.id },
        FOOTBALL to (sections.live + sections.upcoming + sections.finished)
            .filter { SportsCatalog.league(it.leagueId)?.sport == Sport.FOOTBALL }
            .distinctBy { it.id }
    )

    // Keep every fixture when only some have TV matches. The player still resolves the
    // current profile's permitted channel again before playing anything.
    fun cards(events: List<SportsEvent>, available: List<SportsWatchGame>): List<SportsWatchGame> {
        val channels = available.associate { it.event.id to it.channels }
        return events.map { SportsWatchGame(it, channels[it.id].orEmpty()) }
    }
}
