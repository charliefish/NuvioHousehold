package com.nuvio.tv.household

import com.nuvio.tv.livetv.ondemand.VodGroupNames
import com.nuvio.tv.livetv.ondemand.VodSort
import org.junit.Assert.*
import org.junit.Test

class HouseholdVodSettingsTest {
    private val defaults = HouseholdDefaults.liveTv

    @Test fun directPlayIsDistinctFromAutomaticSourceSelection() {
        assertTrue(defaults.onDemandPlayDirect)
        assertFalse(defaults.onDemandAutoPlay)
        assertTrue(defaults.onDemandAddonPosters)
        assertTrue(defaults.vodMergeDuplicates)
        assertFalse(defaults.vodHideNonEnglish)
        assertEquals(VodSort.RECENTLY_ADDED, VodSort.parse(defaults.vodDefaultSort)?.first)
    }

    @Test fun tidyIsOnUnlessExplicitlyTurnedOff() {
        assertTrue(HouseholdDefaults.tidyOnDemand(null))
        assertTrue(HouseholdDefaults.tidyOnDemand("1"))
        assertFalse(HouseholdDefaults.tidyOnDemand("0"))
    }

    @Test fun onlyPreviousUnmarkedPresetUpgrades() {
        fun previous(clean: Boolean? = null, direct: Boolean = false, sort: String = "DEFAULT",
                     merge: Boolean = true, art: Boolean = true, auto: Boolean = false) =
            HouseholdDefaults.oldOnDemandPreset(clean, direct, sort, merge, art, auto)
        assertTrue(previous())
        assertFalse(previous(clean = true))
        assertFalse(previous(clean = false))
        assertFalse(previous(direct = true))
        assertFalse(previous(sort = "RATING"))
        assertFalse(previous(merge = false))
        assertFalse(previous(art = false))
        assertFalse(previous(auto = true))
        assertFalse(HouseholdDefaults.oldOnDemandPreset(null, null, null, null, null, null))
    }

    @Test fun redundantPrefixesDropWithoutHidingQualityLanguageOrManualNames() {
        val labels = VodGroupNames.from(defaults)
        assertEquals("UK | Action [4K]", labels.display("[VOD] Movies | UK | Action [4K]"))
        assertEquals("Ελληνικά", labels.display("TV Series – Ελληνικά"))
        assertEquals("Movies for Kids", labels.display("Movies for Kids"))
        assertEquals("Action Movies", labels.display("Action Movies"))
        assertEquals("[VOD]", labels.display("[VOD]"))
        assertEquals("VOD: Mine", labels.display("VOD: Action", "VOD: Mine"))
        assertEquals("VOD: Action", VodGroupNames(false, "").display("VOD: Action"))
        assertFalse(defaults.cleanGroupNames)
        assertEquals("", defaults.nameRemovals)
    }
}
