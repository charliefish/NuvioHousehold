package com.nuvio.tv.household

import com.nuvio.tv.livetv.ondemand.HouseholdVodTitle
import com.nuvio.tv.livetv.ondemand.VodHomeIds
import com.nuvio.tv.livetv.ondemand.VodItem
import com.nuvio.tv.livetv.ondemand.VodKind
import org.junit.Assert.*
import org.junit.Test

class HouseholdVodTitleTest {
    @Test fun onlyStandaloneResolutionTokensCount() {
        for (raw in listOf("[4k] Title", "Title_2160P", "Title.UhD", "Title (4K)")) {
            assertTrue(raw, HouseholdVodTitle.is4k(raw))
        }
        for (raw in listOf("4Kids", "14K", "UHDTV", "2160p50", "FHD", "HDR", "1080p", "Δ4Κ")) {
            assertFalse(raw, HouseholdVodTitle.is4k(raw))
        }
    }

    @Test fun stackedMarksCollapseToOneSuffix() {
        for (raw in listOf(
            "MULTI - Copper Tide (2026) [4K]", "[MULTI] UHD | Copper Tide 2160p HDR",
            "4K - MULTI - Copper Tide UHD", "Copper Tide – 4K", "Copper Tide (UHD)",
            "Copper Tide_2160P", "Copper Tide.UhD", "4K-Copper Tide"
        )) assertEquals(raw, "Copper Tide – 4K", HouseholdVodTitle.label(raw))
        assertEquals("Copper Tide", HouseholdVodTitle.label("MULTI - Copper Tide [1080p]"))
        assertEquals("Copper Tide", HouseholdVodTitle.label("MULTI - Copper Tide", " "))
    }

    @Test fun preserveMeaningfulTitleWordsAndFormatting() {
        for (name in listOf("Multi Story", "Multi-Verse", "The Multi Tool", "4Kids", "2001: A Space Odyssey",
            "WALL-E", "The 100", "Mission: Impossible", "Σειρά", "IT: Chapter Two")) {
            assertEquals(name, HouseholdVodTitle.label(name))
        }
    }

    @Test fun preferredMetadataUsesQualityFromTheProviderOrAnAvailableCopy() {
        assertEquals("Official Name – 4K", HouseholdVodTitle.label("MULTI - Raw [2160P]", "Official Name"))
        assertEquals("Official Name – 4K", HouseholdVodTitle.label("Raw", "Official Name", available4k = true))
        assertEquals("Official Name", HouseholdVodTitle.label("Raw", "Official Name"))
    }

    @Test fun nativeCardsKeepTheProviderIdAndArtworkWithoutChangingRawNames() {
        for (kind in listOf(VodKind.MOVIE, VodKind.SERIES)) {
            val item = VodItem("test", kind, "5", "MULTI - Raw", null, "group", null, null, 2026, null, 1L,
                has4kCopy = true)
            val plain = VodHomeIds.toMeta(item, null, null, item.name)
            assertEquals("Raw – 4K", plain.name)
            val match = plain.copy(id = "matched", name = "Official Name", poster = "local")
            val card = VodHomeIds.toMeta(item, match, null, item.name)
            assertEquals("Official Name – 4K", card.name)
            assertEquals(item.uid, VodHomeIds.uidOf(card.id))
            assertEquals("local", card.poster)
            assertEquals("MULTI - Raw", item.name)
            assertEquals("Official Name", match.name)
        }
    }
}
