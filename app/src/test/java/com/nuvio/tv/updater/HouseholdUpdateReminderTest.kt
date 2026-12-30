package com.nuvio.tv.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HouseholdUpdateReminderTest {
    private val prompt = HouseholdUpdateReminder()
    private fun due(at: Long) = prompt.due(at, debug = false, enabled = true, busy = false)

    @Test fun noAutomaticChecksDuringDebugOrWhenDisabledOrBusy() {
        assertFalse(prompt.due(0, debug = true, enabled = true, busy = false))
        assertFalse(prompt.due(0, debug = false, enabled = false, busy = false))
        assertFalse(prompt.due(0, debug = false, enabled = true, busy = true))
        assertTrue(due(0))
    }

    @Test fun goingHomeRepeatedlyDoesNotFloodTheFeed() {
        prompt.checked(1, successful = true)
        assertFalse(due(21_600_000))
        assertTrue(due(21_600_001))
    }

    @Test fun offlineCheckRetriesAfterFifteenMinutes() {
        prompt.checked(1, successful = false)
        assertFalse(due(900_000))
        assertTrue(due(900_001))
    }

    @Test fun laterSnoozesFromDismissalOrUntilNextColdStart() {
        prompt.checked(0, successful = true)
        prompt.later(60_000)
        assertFalse(due(21_600_000))
        assertTrue(due(21_660_000))
        assertTrue(HouseholdUpdateReminder().due(60_001, debug = false, enabled = true, busy = false))
    }
}
