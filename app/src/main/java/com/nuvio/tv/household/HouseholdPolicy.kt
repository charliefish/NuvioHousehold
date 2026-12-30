package com.nuvio.tv.household

import java.net.URI
import org.json.JSONObject

/** All times here are absolute UTC seconds, independent of the TV's time zone. */
object HouseholdPolicy {
    const val DEMO = "https://demo.invalid"
    const val EXPIRED = "Your subscription has expired. Renew it, then sign in again."
    const val UNAVAILABLE = "The service could not be reached. Check your connection and try again."
    const val DECLINED = "Sign-in failed. Check your username and password."
    const val DISABLED = "Your account is disabled. Contact your service provider."

    data class Result(val expires: Long = 0, val error: String? = null, val hasExpiry: Boolean = true) {
        fun expired(now: Long) = expires > 0 && expires <= now
        fun nextCheck(now: Long): Long {
            val interval = if (error == UNAVAILABLE) 60L else 15L * 60L
            return if (expires > 0) (expires - now).coerceIn(1, interval) else interval
        }
    }

    fun origin(value: String): String? = runCatching {
        val uri = URI(value)
        val host = uri.host ?: return null
        if (uri.scheme != "https" || uri.rawUserInfo != null || uri.rawQuery != null ||
            uri.rawFragment != null || uri.rawPath !in listOf("", "/") ||
            uri.port != -1 && uri.port !in 1..65535 || host.endsWith('.') ||
            uri.rawAuthority.endsWith(':') || !host.contains('.') ||
            !host.matches(Regex("[A-Za-z0-9.-]+"))) return null
        val normalized = value.removeSuffix("/")
        if (host.endsWith(".invalid", ignoreCase = true) && normalized != DEMO) null else normalized
    }.getOrNull()

    fun inputError(username: String, password: String): String? = when {
        username.isBlank() || password.isBlank() -> "Enter both your username and password."
        username.length > 128 || password.length > 256 -> "Check the length of your login details."
        username.trim() != username || password.trim() != password -> "Remove spaces at the start or end."
        username.any { it.isISOControl() } || password.any { it.isISOControl() } -> DECLINED
        else -> null
    }

    fun preview(user: String, pass: String, now: Long): Result = when {
        pass != "demo" -> Result(error = DECLINED)
        user == "demo" -> Result()
        user == "expired" -> Result(error = EXPIRED)
        user == "short" -> Result(expires = now + 60L)
        else -> Result(error = DECLINED)
    }

    fun status(code: Int, body: String, now: Long): Result {
        if (code !in listOf(200, 401, 403)) return Result(error = UNAVAILABLE)
        val denied = if (code == 200) UNAVAILABLE else DECLINED
        val info = runCatching { JSONObject(body).getJSONObject("user_info") }.getOrNull()
            ?: return Result(error = denied)
        val status = info.optString("status", "").trim().lowercase()
        val raw = info.optString("exp_date", "").trim()
        val expiry = when (raw) {
            "", "0", "null" -> 0L
            else -> raw.toLongOrNull()?.takeIf { it > 0 }
        }
        return when {
            status == "expired" || (expiry != null && expiry in 1..now) -> Result(error = EXPIRED)
            status in listOf("disabled", "banned", "suspended") -> Result(error = DISABLED)
            code != 200 || info.opt("auth")?.toString() == "0" -> Result(error = DECLINED)
            expiry == null || info.opt("auth")?.toString() != "1" -> Result(error = UNAVAILABLE)
            status !in listOf("", "active") -> Result(error = DECLINED)
            else -> Result(expires = expiry, hasExpiry = raw != "" && raw != "null")
        }
    }

    // A failed refresh must neither erase a known expiry nor invalidate a good login prematurely.
    fun refresh(savedUntil: Long, checked: Result, now: Long): Result {
        if (checked.error == null && checked.hasExpiry) return checked
        if (checked.error == DISABLED || checked.error == EXPIRED) return checked
        if (savedUntil in 1..now) return Result(error = EXPIRED)
        return checked.copy(expires = savedUntil)
    }
}
