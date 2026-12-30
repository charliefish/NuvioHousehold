package com.nuvio.tv.household

import com.nuvio.tv.livetv.model.LiveTvSettings

/** Defaults chosen for the household build. Read stored preferences over these values. */
object HouseholdDefaults {
    const val showSettingsCog = false
    const val showCurio = false
    // Open the existing Nuvio home layout without running a second onboarding wizard.
    const val useExistingLayout = true
    const val sportsInSidebar = true

    // Older builds stored all the settings together, even after an unrelated guide edit.
    // They never stored the VOD name switch. Its presence marks an explicit new snapshot.
    internal fun oldOnDemandPreset(
        cleanNames: Boolean?, direct: Boolean?, sort: String?, merge: Boolean?,
        artwork: Boolean?, autoSelect: Boolean?
    ) = cleanNames == null && direct == false && sort == "DEFAULT" &&
        merge == true && artwork == true && autoSelect == false

    // Tidy belongs to the profile. Earlier versions represented off by removing its key.
    internal fun tidyOnDemand(saved: String?) = saved != "0"

    // The order is shared, but a profile may have its own set of hidden pages.
    // Upgrade the original 1.0.3 values independently to preserve customised menus.
    internal fun menuOrderV2(saved: String): String = when (saved) {
        "home,livetv,sports,ondemand,recordings,search,library,discover,calendar,curio,youtube,music" ->
            liveTv.sideMenuOrder
        else -> saved
    }

    internal fun menuHiddenV2(saved: String): String =
        if (saved == "youtube,music") liveTv.sideMenuHidden else saved

    val liveTv by lazy {
        LiveTvSettings(
            openOn = "HOME",
            sideMenuOrder = "home,livetv,sports,ondemand,recordings,search,library,youtube,discover,calendar,curio,music",
            sideMenuHidden = "music",
            onDemandInSidebar = true,
            onDemandEnabled = true,
            onDemandPlayDirect = true,
            onDemandAutoPlay = false,
            onDemandAddonPosters = true,
            cleanVodGroupNames = true,
            vodMergeDuplicates = true,
            vodHideNonEnglish = false,
            vodDefaultSort = "RECENTLY_ADDED",
            openFullscreenOnSelect = true,
            showProgramTimes = true,
            use24HourClock = true,
            rememberLastGroup = true,
            openOnFavorites = false,
            autoPlayLastChannel = false,
            resumeLastInPreview = false
        )
    }
}
