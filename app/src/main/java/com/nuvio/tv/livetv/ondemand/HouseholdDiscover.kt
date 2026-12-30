package com.nuvio.tv.livetv.ondemand

import android.content.Context
import com.nuvio.tv.data.local.BadStreamLinks
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Only a detail opened from Discover carries this marker. An empty year is still a marker. */
object HouseholdDiscover {
    const val YEAR_KEY = "household_discover_release"
    private val yearPattern = Regex("""\b(?:19|20)\d{2}\b""")
    private val imdbPattern = Regex("""tt\d+""")
    private val tmdbPattern = Regex("""(?i)tmdb:(\d+)(?::.*)?""")

    internal fun releaseYear(text: String?): Int? = yearPattern.find(text.orEmpty())?.value?.toIntOrNull()

    private fun titleKey(name: String): String =
        OnDemandDatabase.normalize(HouseholdVodTitle.label(name).removeSuffix(" – 4K"))

    // The full streams picker permits near matches. Never silently choose one of those.
    // Prefer a stable catalogue id. An untagged copy also needs the same title and year.
    internal fun exact(
        candidates: List<VodItem>, tmdbId: String?, title: String, year: Int?
    ): List<VodItem> {
        val key = titleKey(title)
        val wanted = tmdbId?.toLongOrNull()?.takeIf { it > 0 }
        fun id(item: VodItem) = item.tmdbId?.toLongOrNull()?.takeIf { it > 0 }
        val matches = candidates.filter { item ->
            val known = id(item)
            if (wanted != null && known != null) wanted == known
            else year != null && year == item.year && key.isNotEmpty() && titleKey(item.name) == key
        }
        // Identical titles can also refer to two different works in the same year.
        if (wanted == null && matches.mapNotNull(::id).distinct().size > 1) return emptyList()
        return matches
    }

    internal fun sameEpisode(kind: VodKind, season: Int?, episode: Int?, source: OnDemandRepository.OnDemandSource): Boolean =
        if (kind == VodKind.MOVIE) season == null && episode == null
        else season != null && episode != null && season == source.season && episode == source.episode

    /** Resolve at Play time, using the current profile, selected episode and visible provider copies. */
    suspend fun find(
        context: Context, type: String, contentId: String, title: String, release: String?,
        season: Int?, episode: Int?
    ): OnDemandRepository.OnDemandSource? = try {
        withTimeoutOrNull(8_000L) {
            val entry = EntryPointAccessors.fromApplication(context.applicationContext, OnDemandEntryPoint::class.java)
            val settings = entry.liveTvPreferences().settings.first()
            if (!settings.onDemandEnabled || !settings.onDemandInStreams || !settings.onDemandPlayDirect) {
                return@withTimeoutOrNull null
            }
            val repo = entry.onDemandRepository()
            repo.start()
            if (!repo.contentReady()) return@withTimeoutOrNull null
            val base = contentId.substringBefore(':')
            val tmdb = tmdbPattern.matchEntire(contentId)?.groupValues?.get(1)
                ?: if (imdbPattern.matches(base)) withTimeoutOrNull(2_500L) {
                    entry.tmdbService().imdbToTmdb(base, if (type.equals("movie", true)) "movie" else "tv")?.toString()
                } else null
            repo.sourcesFor(type, tmdb, title, releaseYear(release), season, episode, discover = true)
                .firstOrNull { it.url.isNotBlank() && !BadStreamLinks.isBad(OnDemandStreams.providerStream(it)) }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A provider lookup failure must not prevent a manual selection.
        null
    }
}
