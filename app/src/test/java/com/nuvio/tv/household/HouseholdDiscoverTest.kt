package com.nuvio.tv.household

import com.nuvio.tv.livetv.ondemand.HouseholdDiscover
import com.nuvio.tv.livetv.ondemand.OnDemandRepository
import com.nuvio.tv.livetv.ondemand.VodEpisode
import com.nuvio.tv.livetv.ondemand.selectSourceEpisode
import com.nuvio.tv.livetv.ondemand.VodItem
import com.nuvio.tv.livetv.ondemand.VodKind
import org.junit.Assert.*
import org.junit.Test

class HouseholdDiscoverTest {
    private val regular = VodItem("sample", VodKind.MOVIE, "1", "Harbour [HD]", null, "group",
        "mp4", "101", 2025, null, 0L)
    private val uhd = regular.copy(id = "2", name = "MULTI - Harbour [2160P]", tmdbId = null)

    @Test fun matchingCopiesRemainEligibleUntilQualityAndEpisodeChecks() {
        val wrong = regular.copy(id = "3", name = "Harbour [4K]", tmdbId = "102")
        assertEquals(listOf(regular, uhd),
            HouseholdDiscover.exact(listOf(wrong, regular, uhd), "101", "Harbour", 2025))
    }

    @Test fun stableIdAllowsTranslatedTitlesButNeverConflictingIds() {
        assertEquals(listOf(regular),
            HouseholdDiscover.exact(listOf(regular, uhd), "101", "A different name", null))
        assertTrue(HouseholdDiscover.exact(listOf(regular), "102", "Harbour", 2025).isEmpty())
    }

    @Test fun noSilentRemakeOrSimilarTitleMatches() {
        val noYear = uhd.copy(year = null)
        val later = uhd.copy(year = 2026)
        val sequel = uhd.copy(name = "Harbour II [4K]")
        assertTrue(HouseholdDiscover.exact(listOf(noYear, later, sequel), null, "Harbour", 2025).isEmpty())
        assertTrue(HouseholdDiscover.exact(listOf(uhd), null, "Harbour", null).isEmpty())
        assertTrue(HouseholdDiscover.exact(listOf(regular, uhd), "0", "Harbour", null).isEmpty())
    }

    @Test fun conflictingWorksWithIdenticalTitleAndYearStayManual() {
        val namesake = regular.copy(id = "3", tmdbId = "303")
        assertTrue(HouseholdDiscover.exact(listOf(regular, namesake, uhd), null, "Harbour", 2025).isEmpty())
    }

    @Test fun seriesYearUsesTheFirstReleaseAndNotTheLatestSeason() {
        assertEquals(2018, HouseholdDiscover.releaseYear("2018–2026"))
        assertEquals(2025, HouseholdDiscover.releaseYear("2025-11-09"))
        assertNull(HouseholdDiscover.releaseYear("Unknown"))
        assertNull(HouseholdDiscover.releaseYear(null))
    }

    @Test fun neverGuessMissingEpisodeNumbersOrSubstituteASeason() {
        val inferred = VodEpisode(1, 3, "one", "mp4", "Chapter", null, null, "file:///test.mp4")
        val numbered = inferred.copy(id = "two", explicitNumbering = true)
        val episodes = listOf(inferred, numbered)
        assertSame(numbered, selectSourceEpisode(episodes, 1, 3, discover = true))
        assertNull(selectSourceEpisode(episodes, 2, 3, discover = true))
        assertNull(selectSourceEpisode(listOf(inferred), 1, 3, discover = true))
        assertSame(inferred, selectSourceEpisode(episodes, 1, 3, discover = false))
        assertSame(inferred, selectSourceEpisode(episodes, 2, 3, discover = false))
    }

    @Test fun differentSeasonOrEpisodeNeverStartsByItself() {
        val source = OnDemandRepository.OnDemandSource("sample", "file:///test.mp4", emptyMap(), season = 1, episode = 3)
        assertTrue(HouseholdDiscover.sameEpisode(VodKind.SERIES, 1, 3, source))
        assertFalse(HouseholdDiscover.sameEpisode(VodKind.SERIES, 2, 3, source))
        assertFalse(HouseholdDiscover.sameEpisode(VodKind.SERIES, 1, 4, source))
        assertFalse(HouseholdDiscover.sameEpisode(VodKind.SERIES, null, null, source))
        assertFalse(HouseholdDiscover.sameEpisode(VodKind.MOVIE, 1, 3, source))
    }
}
