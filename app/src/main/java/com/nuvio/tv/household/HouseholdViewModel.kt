package com.nuvio.tv.household

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.ondemand.OnDemandRepository
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class HouseholdState(
    val loading: Boolean = false,
    val busy: Boolean = false,
    val ready: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class HouseholdViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val preferences: Lazy<LiveTvPreferences>,
    private val live: Lazy<LiveTvRepository>,
    private val vod: Lazy<OnDemandRepository>
) : ViewModel() {
    private val server = HouseholdPolicy.origin(BuildConfig.HOUSEHOLD_SERVER)
    val demo = server == HouseholdPolicy.DEMO
    private val session = context.getSharedPreferences("household_session", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(HouseholdState(loading = true))
    val state = current.asStateFlow()
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(12, TimeUnit.SECONDS).build()
    }

    private fun now() = System.currentTimeMillis() / 1000L

    private fun checkAccount(source: PlaylistSource): HouseholdPolicy.Result {
        check(!demo && server != null && source.xtreamBase() == server)
        return try {
            val request = Request.Builder().url(source.xtreamApiUrl()).build()
            client.newCall(request).execute().use {
                HouseholdPolicy.status(it.code, it.peekBody(65536L).string(), now())
            }
        } catch (_: java.io.IOException) {
            // HTTP errors may contain credentials. Never display or log exception details.
            HouseholdPolicy.Result(error = HouseholdPolicy.UNAVAILABLE)
        }
    }

    private suspend fun recheck(): HouseholdPolicy.Result {
        val deadline = session.getLong("expires", 0L)
        if (demo) {
            if (!session.getBoolean("demo", false)) return HouseholdPolicy.Result(error = "")
            return if (deadline in 1..now()) HouseholdPolicy.Result(error = HouseholdPolicy.EXPIRED)
                else HouseholdPolicy.Result(expires = deadline)
        }
        val id = session.getString("source", null) ?: return HouseholdPolicy.Result(error = "")
        val source = preferences.get().allProfilePlaylists().firstOrNull {
            it.id == id && it.enabled && it.isXtream && it.xtreamBase() == server
        } ?: return HouseholdPolicy.Result(error = HouseholdPolicy.DECLINED)
        return HouseholdPolicy.refresh(deadline, checkAccount(source), now())
    }

    private suspend fun removeManagedSources() {
        val prefs = preferences.get()
        val ids = prefs.allProfilePlaylists().map { it.id }.filter { it.startsWith("household-") }.distinct()
        for (id in ids) {
            prefs.forgetHouseholdSource(id)
            live.get().removePlaylist(id)
        }
        if (ids.isNotEmpty()) vod.get().refreshSoon()
    }

    /** Called once per foreground visit. Cold starts validate before the navigation tree exists. */
    suspend fun watch() = withContext(Dispatchers.IO) {
        while (true) {
            if (!current.value.loading) state.first { it.ready }
            // Hide the previous screen immediately while checking for a renewal.
            if (session.getLong("expires", 0L) in 1..now()) current.value = HouseholdState(loading = true)
            val result = try {
                recheck()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                HouseholdPolicy.refresh(session.getLong("expires", 0L),
                    HouseholdPolicy.Result(error = HouseholdPolicy.UNAVAILABLE), now())
            }
            currentCoroutineContext().ensureActive()
            when (val reason = result.error) {
                null -> {
                    if (result.expires != session.getLong("expires", 0L))
                        session.edit().putLong("expires", result.expires).apply()
                    current.value = HouseholdState(ready = true)
                }
                HouseholdPolicy.UNAVAILABLE -> {
                    // A running session can retry a short outage until its saved expiry.
                    if (!current.value.ready) current.value = HouseholdState(error = reason)
                }
                else -> {
                    if (reason.isNotEmpty()) {
                        session.edit().clear().putString("reason", reason).apply()
                        if (!demo) {
                            try {
                                removeManagedSources()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // Stay signed out. A successful next login repeats cleanup.
                            }
                        }
                    }
                    current.value = HouseholdState(error = reason.ifEmpty { session.getString("reason", null) })
                    continue
                }
            }
            if (current.value.ready) delay(result.nextCheck(now()) * 1000L)
        }
    }

    fun signIn(username: String, password: String) {
        val before = current.value
        if (before.loading || before.ready || before.busy) return
        val error = HouseholdPolicy.inputError(username, password)
        if (error != null || server == null) {
            current.value = HouseholdState(error = error ?: "The service address needs updating.")
            return
        }
        current.value = HouseholdState(busy = true)
        viewModelScope.launch(Dispatchers.IO) {
            current.value = try {
                if (demo) {
                    val result = HouseholdPolicy.preview(username, password, now())
                    if (result.error != null) HouseholdState(error = result.error)
                    else {
                        check(session.edit().clear().putBoolean("demo", true)
                            .putLong("expires", result.expires).commit())
                        HouseholdState(ready = true)
                    }
                } else importAccount(server, username, password)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                HouseholdState(error = HouseholdPolicy.UNAVAILABLE)
            }
        }
    }

    private suspend fun importAccount(origin: String, user: String, pass: String): HouseholdState {
        val id = "household-" + UUID.randomUUID()
        val source = PlaylistSource(id = id, name = "TV", url = "", xtreamServer = origin,
            xtreamUsername = user, xtreamPassword = pass)
        val result = checkAccount(source)
        if (result.error != null) return HouseholdState(error = result.error)
        val repository = live.get()
        // Only replace an entry owned by this login. Keep ordinary Nuvio playlists intact.
        removeManagedSources()
        var saved = false
        try {
            repository.addXtream(source.name, origin, user, pass, importVod = true, importLive = true, id = id)
            val channels = withTimeoutOrNull(90_000L) {
                repository.channels.first { list -> list.any { it.sourceId == id } }
            }
            if (result.expired(now())) return HouseholdState(error = HouseholdPolicy.EXPIRED)
            if (channels == null) return HouseholdState(error = "No channels loaded. Please try again.")
            vod.get().refreshSoon()
            check(session.edit().clear().putString("source", id).putLong("expires", result.expires).commit())
            saved = true
            return HouseholdState(ready = true)
        } finally {
            if (!saved) repository.removePlaylist(id)
        }
    }
}
