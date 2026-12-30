package com.nuvio.tv.household

import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Sport
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsSettings
import org.junit.Assert.*
import org.junit.Test

class HouseholdPolicyTest {
    private val policy = HouseholdPolicy
    private val now = 1_800_000_000L
    private fun account(status: String = "Active", expiry: String = "0", auth: Int = 1, code: Int = 200) =
        policy.status(code, """{"user_info":{"status":"$status","auth":$auth,"exp_date":"$expiry"}}""", now)

    @Test fun onlyTwoFieldsInLogin() {
        assertNull(policy.inputError("demo", "demo"))
        assertNull(policy.inputError("user+name", "a &?#%+"))
        for (invalid in listOf("", " ", "name ", "a\nb", "a\tb", "x".repeat(257))) {
            assertNotNull(policy.inputError("demo", invalid))
            assertNotNull(policy.inputError(invalid, "demo"))
        }
    }

    @Test fun previewIsIsolated() {
        assertEquals(policy.DEMO, policy.origin("https://demo.invalid/"))
        assertNull(policy.origin("https://other.invalid"))
        assertNull(policy.origin("https://demo.invalid:1234"))
        assertNull(policy.origin("https://demo.invalid."))
        assertNull(policy.preview("demo", "demo", now).error)
        assertEquals(policy.DECLINED, policy.preview("demo", "incorrect", now).error)
    }

    @Test fun requireHttpsOriginOnly() {
        assertEquals("https://tv.example.org:8443", policy.origin("https://tv.example.org:8443/"))
        for (value in listOf("", "http://tv.example.org", "https://u:p@tv.example.org",
                "https://tv.example.org/?q=test", "https://tv.example.org#user", "https://tv.example.org/path",
                "https://tv.example.org:0", "https://tv.example.org:65536"))
            assertNull(value, policy.origin(value))
    }

    @Test fun expiryHasPriorityOverGenericDenial() {
        assertEquals(policy.EXPIRED, account("Expired", auth = 0, code = 401).error)
        assertEquals(policy.EXPIRED, account("EXPIRED", auth = 0, code = 403).error)
        assertEquals(policy.EXPIRED, account(expiry = (now - 1).toString()).error)
        assertEquals(policy.EXPIRED, account(expiry = now.toString(), auth = 0).error)
    }

    @Test fun distinguishDisabledFromInvalidLogin() {
        for (status in listOf("Banned", "Suspended", "Disabled"))
            assertEquals(policy.DISABLED, account(status, auth = 0).error)
        assertEquals(policy.DECLINED, account(auth = 0).error)
        assertEquals(policy.DECLINED, policy.status(401, "", now).error)
    }

    @Test fun outageIsNotExpiry() {
        for (response in listOf("", "{}", "bad gateway", """{"user_info":{}}"""))
            assertEquals(policy.UNAVAILABLE, policy.status(200, response, now).error)
        for (code in listOf(302, 429, 500, 503))
            assertEquals(policy.UNAVAILABLE, account("Expired", code = code).error)
        assertEquals(policy.UNAVAILABLE, account(expiry = "bad date").error)
    }

    @Test fun acceptsActiveAndNoExpiry() {
        assertNull(account().error)
        assertNull(policy.status(200, """{"user_info":{"auth":"1","exp_date":null}}""", now).error)
        assertNull(policy.status(200, """{"user_info":{"auth":1}}""", now).error)
        assertEquals(now + 50L, account(expiry = (now + 50L).toString()).expires)
    }

    @Test fun earlyDeadlineWinsOverPeriodicRecheck() {
        assertEquals(900L, account().nextCheck(now))
        assertEquals(900L, account(expiry = (now + 901L).toString()).nextCheck(now))
        assertEquals(3L, account(expiry = (now + 3L).toString()).nextCheck(now))
    }

    @Test fun renewalCanExtendOrRemoveExpiry() {
        val renewed = account(expiry = (now + 6000L).toString())
        assertEquals(renewed, policy.refresh(now, renewed, now))
        assertEquals(0L, policy.refresh(now, account(), now).expires)
    }

    @Test fun outagePreservesOnlyRemainingTime() {
        val timeout = policy.status(504, "", now)
        val active = policy.refresh(now + 85L, timeout, now)
        assertEquals(now + 85L, active.expires)
        assertEquals(60L, active.nextCheck(now))
        assertEquals(25L, active.nextCheck(now + 60L))
        assertEquals(policy.EXPIRED, policy.refresh(now, timeout, now).error)
        assertEquals(policy.UNAVAILABLE, policy.refresh(0, timeout, now).error)
    }

    @Test fun missingExpiryCannotEraseDeadline() {
        val missing = policy.status(200, """{"user_info":{"auth":1}}""", now)
        assertEquals(now + 3, policy.refresh(now + 3, missing, now).expires)
        assertEquals(policy.EXPIRED, policy.refresh(now, missing, now).error)
        assertEquals(policy.EXPIRED, policy.refresh(now, policy.status(401, "", now), now).error)
        assertEquals(policy.DISABLED, policy.refresh(now, account("Disabled"), now).error)
        assertEquals(policy.DECLINED, policy.refresh(now + 1, policy.status(401, "", now), now).error)
    }

    @Test fun demoSupportsRunningAndColdExpiry() {
        val quick = policy.preview("short", "demo", now)
        assertFalse(quick.expired(now + 59))
        assertTrue(quick.expired(now + 60))
        assertEquals(policy.EXPIRED, policy.preview("expired", "demo", now).error)
    }

    @Test fun onlyRequestedMenuOverrides() {
        assertFalse(HouseholdDefaults.showSettingsCog)
        assertFalse(HouseholdDefaults.showCurio)
        assertTrue(HouseholdDefaults.useExistingLayout)
    }

    @Test fun householdSidebarAndStart() {
        val defaults = HouseholdDefaults.liveTv
        assertEquals("HOME", defaults.openOn)
        assertTrue(HouseholdDefaults.sportsInSidebar && defaults.onDemandEnabled && defaults.onDemandInSidebar)
        val pages = com.nuvio.tv.livetv.calendar.SideMenuPages
        val hidden = pages.hidden(defaults.sideMenuHidden)
        assertEquals(setOf(pages.MUSIC), hidden)
        val visible = listOf(pages.HOME, pages.LIVE_TV, pages.SPORTS, pages.ON_DEMAND, pages.SEARCH, pages.LIBRARY, pages.YOUTUBE)
        val order = pages.order(defaults.sideMenuOrder)
        assertEquals(visible, order.filter { it in visible && it !in hidden })
        assertEquals(pages.YOUTUBE, order[order.indexOf(pages.LIBRARY) + 1])
    }

    @Test fun oneTubeRestoredForOriginalHouseholdMenu() {
        val oldOrder = "home,livetv,sports,ondemand,recordings,search,library,discover,calendar,curio,youtube,music"
        val migrated = HouseholdDefaults.menuOrderV2(oldOrder)
        assertEquals(HouseholdDefaults.liveTv.sideMenuOrder, migrated)
        assertEquals(migrated, HouseholdDefaults.menuOrderV2(migrated))
        assertEquals("music", HouseholdDefaults.menuHiddenV2("youtube,music"))
        assertEquals("music", HouseholdDefaults.menuHiddenV2("music"))
    }

    @Test fun oneTubeUpgradePreservesCustomOrderAndProfileChoices() {
        val saved = "home,library,search,sports,youtube,music"
        assertEquals(saved, HouseholdDefaults.menuOrderV2(saved))
        for (hidden in listOf("", "youtube", "youtube,music,calendar", "calendar,music")) {
            assertEquals(hidden, HouseholdDefaults.menuHiddenV2(hidden))
        }
    }

    @Test fun householdGuideOnFirstUse() {
        val defaults = HouseholdDefaults.liveTv
        assertTrue(defaults.openFullscreenOnSelect && defaults.showProgramTimes && defaults.use24HourClock)
        assertTrue(defaults.rememberLastGroup)
        assertFalse(defaults.openOnFavorites || defaults.autoPlayLastChannel || defaults.resumeLastInPreview)
    }

    @Test fun sportsFiltersStartWithTheHouseholdOrder() {
        for (region in listOf("UK", "OTHER", "US", "AU", "CA", "IE")) {
            val settings = SportsSettings(region = region)
            assertEquals(listOf(Sport.FOOTBALL, Sport.RUGBY, Sport.DARTS, Sport.GOLF, Sport.FIGHTING),
                SportsCatalog.sportsOrder(settings).take(5))
            val ordered = SportsCatalog.ordered(settings)
            assertEquals(listOf("soccer/eng.1", "soccer/uefa.champions"), ordered.take(2).map { it.id })
            assertEquals("mma/ufc", ordered.first { it.sport == Sport.FIGHTING }.id)
        }
    }

    @Test fun priorityBeatsEarlierKickoffsAndKeepsOtherEvents() {
        val expected = listOf("soccer/eng.1", "soccer/uefa.champions", "soccer/esp.1", "rugby/180659",
            "guide/darts", "golf/pga", "mma/ufc", "football/nfl", "extra/unknown")
        for (state in listOf(GameState.PRE, GameState.LIVE, GameState.POST)) {
            val events = expected.reversed().mapIndexed { index, league ->
                SportsEvent(league, league, now + index, true, state, league, null, null, null, null)
            }
            val sorted = HouseholdSports.orderSection(events)
            assertEquals(expected.dropLast(2), sorted.dropLast(2).map { it.id })
            assertEquals(events.take(2), sorted.takeLast(2))
            assertEquals(events.toSet(), sorted.toSet())
        }
    }

    @Test fun sameCompetitionKeepsTheOriginalSectionOrder() {
        val first = SportsEvent("A", "soccer/eng.1", now, true, GameState.PRE, "A", null, null, null, null)
        val second = first.copy(id = "B", startMs = now + 60_000)
        val other = first.copy(id = "C", leagueId = "soccer/uefa.champions")
        assertEquals(listOf(first, second, other), HouseholdSports.orderSection(listOf(first, other, second)))
        assertEquals(listOf(second, first, other), HouseholdSports.orderSection(listOf(other, second, first)))
    }

    @Test fun rugbyDartsAndGolfRespectExplicitChoices() {
        val auto = SportsSettings()
        for (id in listOf("rugby/267979", "rugby/270557", "guide/rugby-union", "guide/rugby-league",
                "guide/darts", "golf/pga", "golf/eur")) {
            val league = requireNotNull(SportsCatalog.league(id))
            assertTrue(id, SportsCatalog.shown(league, auto))
            val hidden = SportsCatalog.toggleShown(league, auto)
            assertFalse(id, SportsCatalog.shown(league, hidden))
            assertTrue(id, SportsCatalog.shown(league, SportsCatalog.toggleShown(league, hidden)))
        }
        val darts = requireNotNull(SportsCatalog.league("guide/darts"))
        val explicit = SportsSettings(region = "US")
        assertFalse(SportsCatalog.shown(darts, explicit))
        assertTrue(SportsCatalog.shown(darts, SportsCatalog.toggleShown(darts, explicit)))
        assertFalse(auto.onlyOnMyChannels)
    }
}
