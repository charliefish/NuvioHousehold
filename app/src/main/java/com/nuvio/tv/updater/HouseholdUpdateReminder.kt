package com.nuvio.tv.updater

/** In-memory so Later never hides a version after a cold start, even with Settings hidden. */
internal class HouseholdUpdateReminder {
    private var nextCheckAtMs = 0L

    fun due(nowMs: Long, debug: Boolean, enabled: Boolean, busy: Boolean): Boolean =
        !debug && enabled && !busy && nowMs >= nextCheckAtMs

    fun checked(nowMs: Long, successful: Boolean) {
        nextCheckAtMs = nowMs + if (successful) SIX_HOURS else RETRY_INTERVAL
    }

    fun later(nowMs: Long) {
        nextCheckAtMs = nowMs + SIX_HOURS
    }

    private companion object {
        const val SIX_HOURS = 6 * 60 * 60_000L
        const val RETRY_INTERVAL = 15 * 60_000L
    }
}
