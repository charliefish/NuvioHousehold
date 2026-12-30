package com.nuvio.tv.household

import com.nuvio.tv.livetv.ondemand.*
import org.junit.Assert.*
import org.junit.Test

class HouseholdDemandTest {
    @Test fun tabsHaveIndependentRowsAndProviderGroupsStayOutOfTheRoot() {
        for (kind in VodKind.entries) {
            for (id in listOf(HouseholdDemand.RECENT, HouseholdDemand.RESUME, HouseholdDemand.NEW, HouseholdDemand.UHD)) {
                val row = HouseholdDemand.row(kind, id, "Shown")
                assertTrue(HouseholdDemand.isRoot(row.uid))
                assertTrue(row.uid.startsWith(kind.key + ":"))
                assertFalse(HouseholdDemand.isRoot(row.copy(playlistId = "test").uid))
            }
            for (list in TidyList.entries) assertTrue(HouseholdDemand.isRoot(TidyIds.list(list, kind, "ranked").uid))
            assertFalse(HouseholdDemand.isRoot(TidyIds.genre(kind, "drama", "Drama").uid))
        }
        assertNotEquals(HouseholdDemand.collection(VodKind.MOVIE), HouseholdDemand.collection(VodKind.SERIES))
    }

    @Test fun onlyOrdinaryGenresCanBecomePosterShelves() {
        for (kind in VodKind.entries) {
            val ordered = HouseholdDemand.genreOrder(kind)
            assertEquals(TidyGenres.ALL.size, ordered.distinct().size)
            assertTrue(ordered.all { it.startsWith(kind.key + ":tidy:genre:") })
            assertFalse(ordered.contains(TidyIds.adult(kind, "Adult").uid))
            assertFalse(ordered.contains(TidyIds.other(kind, "Other").uid))
        }
    }

    @Test fun skipNearlyIdenticalShelvesAndKeepPagingFromChangingTheOrder() {
        val existing = listOf(setOf("a", "b", "c", "d", "e"))
        assertFalse(HouseholdDemand.distinctShelf(listOf("b", "a", "e", "c", "x"), existing))
        assertTrue(HouseholdDemand.distinctShelf(listOf("a", "e", "x", "y"), existing))
        assertFalse(HouseholdDemand.distinctShelf(listOf("x", "x", "y"), existing))
        val firstPage = (1..12).map { it.toString() }
        assertFalse(HouseholdDemand.distinctShelf(firstPage + "next", listOf(firstPage.toSet())))
    }

    @Test fun tinyAndRepeatedGenresDoNotDisplaceUsefulCollections() {
        for (kind in VodKind.entries) {
            fun row(uid: String, ids: IntRange) = VodHomeIds.row(uid, uid, kind, ids.map { number ->
                val item = VodItem("source", kind, "$number", "Title $number", null, "c", null, null, null, null, 2)
                VodHomeIds.toMeta(item, null, null, item.name)
            }, false, 1)
            val recent = row(HouseholdDemand.row(kind, HouseholdDemand.RECENT, "").uid, 1..12)
            val genres = HouseholdDemand.genreOrder(kind).take(HouseholdDemand.MAX_SHELVES)
            val sparse = listOf(recent) + genres.mapIndexed { i, id -> row(id, if (i % 2 == 0) 1..12 else 13..14) }
            assertTrue(HouseholdBrowse.needsFallback(sparse, kind))
            val provider = row("${kind.key}:source:festival", 15..24)
            val state = VodHomeState(rows = sparse + provider, extraShelves = setOf(provider.catalogId))
            assertEquals(listOf(recent, provider), HouseholdBrowse.shelves(state, kind, recent.type))
            val full = genres.mapIndexed { i, id -> row(id, (20 + 10 * i)..(29 + 10 * i)) }
            assertFalse(HouseholdBrowse.needsFallback(full, kind))
        }
    }

    @Test fun episodesNeedAnExplicitProviderGroup() {
        assertTrue(HouseholdDemand.isNewGroup(VodKind.SERIES, "UK | NEW EPISODES"))
        assertTrue(HouseholdDemand.isNewGroup(VodKind.MOVIE, "Movies - New Releases"))
        assertFalse(HouseholdDemand.isNewGroup(VodKind.SERIES, "Recently Added"))
        assertFalse(HouseholdDemand.isNewGroup(VodKind.SERIES, "New Series"))
        assertFalse(HouseholdDemand.isNewGroup(VodKind.MOVIE, "Latest Episodes"))
    }

    @Test fun resumePreservesPlaylistAndNonEpisodeIdentifiers() {
        val uid = "series:test_source:12"
        assertEquals(uid, HouseholdDemand.resumeUid(VodHomeIds.metaId(uid) + "_s1e2"))
        assertEquals(uid, HouseholdDemand.resumeUid(VodHomeIds.metaId(uid)))
        assertNull(HouseholdDemand.resumeUid("something:else"))
    }

    @Test fun mixedCopiesDoNotConfuseRemakesOrSeries() {
        val hd = VodItem("test", VodKind.MOVIE, "1", "Silver Ridge [HD]", null, "c", null, "77", 2024, null, 2)
        val uhd = hd.copy(id = "2", name = "Silver Ridge [4K]")
        assertTrue(HouseholdDemand.matchesCopy(hd, uhd))
        assertFalse(HouseholdDemand.matchesCopy(hd, uhd.copy(kind = VodKind.SERIES)))
        assertFalse(HouseholdDemand.matchesCopy(hd, uhd.copy(tmdbId = "99")))
        assertFalse(HouseholdDemand.matchesCopy(hd, uhd.copy(tmdbId = null, year = 1985)))
    }

    @Test fun providerLabelsSurviveTheNativeTitleCleaningPipeline() {
        fun label(name: String) = VodItem("test", VodKind.MOVIE, "1", name, null, "c", null, null, null, null, 2).displayLabel()
        assertEquals("Stone Pier – 4K", label("MULTI - Stone Pier [4K]"))
        assertEquals("Port Haven – 4K", label("MULTI - Port Haven [UHD]"))
        assertEquals("Port Haven", label("MULTI - Port Haven"))
        assertEquals("Stone Pier – 4K", HouseholdVodTitle.label("|MULTI| Stone Pier [2160P]"))
    }
}
