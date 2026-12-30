package com.nuvio.tv.livetv.ondemand

import android.app.Instrumentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.google.gson.Gson
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.poster.CustomPosterScreen
import com.nuvio.tv.data.local.AddonPreferences
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.repository.CatalogRepositoryImpl
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.player.SeriesPlayerEntryPoint
import com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sin
import kotlin.random.Random

/**
 * Standalone test APK for a disposable offline Android TV emulator.
 * Run local on a fresh demo profile, inspect the real UI, then run rich on the same profile.
 * Optional -e playback true uses a generated household-test.mp4 in the test APK's assets.
 * Run with the flag in both modes to exercise series playback in the UI after seeding.
 *
 * Separate Discover run: sign in as demo/demo on a fresh disposable profile, then use
 * -e mode local -e discover true (implies playback). At READY, launch the app without
 * force-stopping it. Details live in this process only. -e discoverSeconds 0 skips the
 * manual window, otherwise it lasts up to 720 seconds. Reset the demo between runs.
 */
class HouseholdCatalogueRunner : Instrumentation() {
    private var mode = ""
    private var playback = false
    private var discover = false
    private var discoverSeconds = 720
    private val sourceId = "household-drawings"
    private val demoUrl = "https://demo.invalid/drawings.m3u"
    private val kinds = listOf(VodKind.MOVIE, VodKind.SERIES)

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        mode = arguments?.getString("mode").orEmpty()
        discover = arguments?.getString("discover") == "true"
        playback = discover || arguments?.getString("playback") == "true"
        if (discover) discoverSeconds = arguments?.getString("discoverSeconds")?.toIntOrNull() ?: 720
        start()
    }

    override fun onStart() {
        var stage = "environment"
        val report = Bundle()
        val success = try {
            val app = targetContext.applicationContext
            check(app.packageName == "tv.nuvio.household.debug" && BuildConfig.HOUSEHOLD_SERVER == "https://demo.invalid")
            check(Build.FINGERPRINT.contains("generic") || Build.MODEL.startsWith("sdk_") || Build.HARDWARE.startsWith("ranchu"))
            check(Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON) == 1)
            check(mode == "local" || mode == "rich")
            val entry = EntryPointAccessors.fromApplication(app, LiveTvStartupEntryPoint::class.java)
            val prefs = entry.liveTvPreferences()
            val now = System.currentTimeMillis()
            val cache = File(app.filesDir, "tidy_view.json")
            runBlocking {
                stage = "checking synthetic profile"
                val previous = prefs.allProfilePlaylists()
                if (mode == "local") {
                    check(previous.isEmpty())
                    OnDemandDatabase(app).use { check(!it.hasAny()) }
                } else {
                    check(previous.single().let { it.id == sourceId && it.url == demoUrl })
                }
                check(!cache.exists() || emptyLists(JSONObject(cache.readText())))
                if (discover) {
                    stage = "Discover demo profile"
                    check(discoverSeconds in 0..720)
                    val session = app.getSharedPreferences("household_session", Context.MODE_PRIVATE)
                    check(session.getBoolean("demo", false) && session.getLong("expires", -1L) == 0L)
                    val profiles = entry.profileManager()
                    withTimeout(10_000L) { profiles.activeProfileReady.first { it } }
                    check(profiles.activeProfileId.value == 1 && profiles.knownProfileIds() == listOf(1))
                }
                stage = "private episode asset"
                val clip = if (playback) {
                    val file = File(app.filesDir, "household-episodes/household-test.mp4")
                    file.parentFile!!.mkdirs()
                    context.assets.open(file.name).use { input ->
                        file.outputStream().use { output -> check(input.copyTo(output) > 0) }
                    }
                    file
                } else null
                val source = PlaylistSource(sourceId, "Illustrated catalogue", demoUrl, importLive = false, importVod = true,
                    useEmbeddedEpg = false, vodInPlaylist = true, vodSwitchSet = true, lastUpdatedMs = now)
                prefs.setOnDemandImportTime(sourceId, now)
                if (mode == "local") prefs.updatePlaylists { check(it.isEmpty()); it + source }
                check(prefs.currentPlaylists().single().id == sourceId)
                stage = "original poster illustrations"
                val all = kinds.associateWith { kind ->
                    val items = titles(app, kind, now)
                    if (discover && kind == VodKind.MOVIE) withMovieClips(items, checkNotNull(clip)) else items
                }
                stage = "catalogue import"
                OnDemandDatabase(app).use { db ->
                    all.forEach { (kind, items) ->
                        val groups = shelves.mapIndexed { i, shelf -> i.toString() to shelf.collection }
                        db.replace(sourceId, kind, groups, items.asSequence())
                        check(db.count(kind) == items.size)
                        report.putInt(kind.key, items.size)
                    }
                    val episodes = all.getValue(VodKind.SERIES).flatMap { item ->
                        (1..4).map { ep ->
                            val show = item.id.substringAfter("show")
                            val url = if (clip == null) "series/$show/$ep.ts" else {
                                // The M3U provider uses the numeric filename as the episode ID.
                                // Android TV can deny hard links even within the app’s own files.
                                val file = File(clip.parentFile, "${show}0$ep.mp4")
                                clip.copyTo(file, overwrite = true)
                                Uri.fromFile(file).toString()
                            }
                            val label = if (discover && ep != 4) "S01E0$ep Chapter $ep" else "Chapter $ep"
                            M3uEpisodeRow(item.id, 1, ep, label, url, null)
                        }
                    }
                    check(db.replaceM3uEpisodes(sourceId, episodes.asSequence()) == episodes.size)
                    db.tagTidyGenres()
                }
                stage = "ranking cache"
                if (mode == "rich") {
                    val json = JSONObject().put("genresSettled", true).put("genreCheckedAt", now)
                    rankings.forEachIndexed { index, key ->
                        val groups = JSONObject()
                        all.forEach { (kind, items) ->
                            val entries = JSONArray()
                            items.filter { it.tmdbId != null && it.icon != null }.drop(20 + 15 * index).take(12).forEach {
                                entries.put(JSONObject().put("id", it.tmdbId!!.toInt())
                                    .put("t", it.name.substringAfter("MULTI - ").substringBefore(" ["))
                                    .put("y", it.year).put("b", "").put("g", TidyGenres.fromText(it.genre)))
                            }
                            check(entries.length() == 12)
                            groups.put(kind.key, entries)
                        }
                        json.put(key, groups).put(key + "At", now)
                    }
                    cache.writeText(json.toString())
                }
                check((!cache.exists() || emptyLists(JSONObject(cache.readText()))) == (mode == "local"))
                stage = "readback"
                OnDemandDatabase(app).use { db ->
                    all.forEach { (kind, items) ->
                        val stored = db.items(kind, null, emptySet(), false, items.size, 0, merge = false)
                        check(stored.size == items.size)
                        check(stored.mapNotNull { it.icon }.distinct().count { File(it.removePrefix("file://")).isFile } > 60)
                        check(stored.count { it.name.endsWith("[4K]") } >= 8)
                        check(stored.any { it.icon.isNullOrEmpty() } && stored.any { it.icon?.endsWith("missing.jpg") == true })
                        check(stored.any { it.providerPlot?.isNotEmpty() == true })
                        check(stored.any { it.tidyGenres != null })
                    }
                }
                if (clip != null) {
                    val repo = entry.onDemandRepository()
                    val ids = mutableSetOf<String>()
                    var direct = 0
                    for (item in all.getValue(VodKind.SERIES)) {
                        for (ep in 1..4) {
                            stage = "resolve ${item.id} chapter $ep"
                            val sources = repo.sourcesFor("series", item.tmdbId, item.name, item.year, 1, ep)
                            val resolved = sources.single { it.uid == item.uid }
                            val id = "${item.id.substringAfter("show")}0$ep"
                            val file = File(clip.parentFile, "$id.mp4")
                            if (ep == 3) {
                                check(OnDemandPlay.resolve(app, item.uid, 1, ep)?.url == Uri.fromFile(file).toString())
                                direct++
                            }
                            check(resolved.episodeId == id && ids.add(id))
                            check(resolved.season == 1 && resolved.episode == ep && resolved.ext == "mp4")
                            check(resolved.url == Uri.fromFile(file).toString() && file.canRead() && file.length() == clip.length())
                        }
                    }
                    report.putInt("resolvedEpisodes", ids.size)
                    report.putInt("directEpisodes", direct)
                    if (discover) {
                        stage = "Discover provider copies"
                        checkDiscoverMatches(app, repo, clip, report)
                        stage = "Discover metadata and catalogue"
                        runDiscover(app, report)
                    }
                }
            }
            report.putString("result", "PASS $mode")
            true
        } catch (e: Throwable) {
            report.putString("result", "FAIL $mode $stage ${e.javaClass.name} ${e.stackTrace.firstOrNull()}")
            false
        }
        finish(if (success) -1 else 0, report)
    }

    // Both Orbit copies contain the same generated clip. Different URIs test the choice
    // between provider quality labels, not the decoder's ability to play UHD video.
    private fun withMovieClips(items: List<VodItem>, clip: File): List<VodItem> = items.map { item ->
        when (item.id) {
            "m3u:movie/100.ts", "m3u:movie/101.ts", "m3u:movie/999.ts" -> {
                val number = item.id.substringAfter('/').substringBefore('.')
                val copy = clip.copyTo(File(clip.parentFile, "$number.mp4"), overwrite = true)
                check(copy.canRead() && copy.length() == clip.length())
                item.copy(id = "m3u:" + Uri.fromFile(copy), ext = "mp4")
            }
            else -> item
        }
    }

    private suspend fun checkDiscoverMatches(app: Context, repo: OnDemandRepository, clip: File, report: Bundle) {
        fun url(number: Int) = Uri.fromFile(File(clip.parentFile, "$number.mp4")).toString()
        val harbour = repo.sourcesFor("movie", null, "Amber Harbour", 2025, null, null)
        val orbit = repo.sourcesFor("movie", null, "Amber Orbit", 2026, null, null)
        check(harbour.single().url == url(101))
        check(orbit.map { it.url } == listOf(url(100), url(999)))
        check(HouseholdDiscover.find(app, "movie", "fixture101", "Amber Harbour", "2025", null, null)?.url == url(101))
        check(HouseholdDiscover.find(app, "movie", "fixture100", "Amber Orbit", "2026", null, null)?.url == url(100))
        val marks = com.nuvio.tv.data.local.BadStreamLinks
        val top = OnDemandStreams.providerStream(orbit.first())
        check(!marks.isBad(top))
        try {
            marks.markKey(marks.keyForUrl(top.addonName, url(100)))
            check(HouseholdDiscover.find(app, "movie", "fixture100", "Amber Orbit", "2026", null, null)?.url == url(999))
        } finally {
            marks.unmark(listOf(top))
        }
        check(!marks.isBad(top))
        check(HouseholdDiscover.find(app, "movie", "fixture901", "Emerald Station", "2024", null, null) == null)
        check(HouseholdDiscover.find(app, "series", "fixture301", "Frost Harbour", "2025", 1, 3)?.url == url(30103))
        check(HouseholdDiscover.find(app, "series", "fixture301", "Frost Harbour", "2025", 2, 3) == null)
        check(HouseholdDiscover.find(app, "series", "fixture301", "Frost Harbour", "2025", 1, 4) == null)
        report.putString("discoverMatches", "PASS single, 4K first, skip marked 4K for HD, absent movie, S1E3, absent S2E3, inferred S1E4")
    }

    private fun discoverTitles(app: Context): List<Meta> {
        val art = File(app.filesDir, "drawn-posters")
        drawPoster(File(art, "901.jpg"), 901, 3, "Emerald", "Station")
        fun title(number: Int, name: String, year: Int, shelf: Shelf, series: Boolean = false): Meta {
            val id = "fixture$number"
            val poster = File(art, "$number.jpg")
            check(poster.canRead())
            val episodes = if (!series) emptyList() else (1..4).map { ep ->
                Video(id = "$id:1:$ep", title = "Chapter $ep", released = null, thumbnail = null,
                    season = 1, episode = ep, overview = null, available = true)
            }
            return Meta(
                id = id, type = if (series) ContentType.SERIES else ContentType.MOVIE,
                name = name, poster = Uri.fromFile(poster).toString(), posterShape = PosterShape.POSTER,
                background = null, logo = null, description = shelf.plot, releaseInfo = year.toString(),
                imdbRating = null, genres = listOf(shelf.genre), runtime = null, director = emptyList(),
                cast = emptyList(), videos = episodes, country = null, awards = null, language = "en",
                links = emptyList()
            )
        }
        return listOf(
            title(101, "Amber Harbour", 2025, shelves[1]),
            title(100, "Amber Orbit", 2026, shelves[0]),
            title(901, "Emerald Station", 2024, shelves[3]),
            title(301, "Frost Harbour", 2025, shelves[1], series = true)
        )
    }

    // No production fixture hooks. Only this unminified test process can supply the
    // synthetic manifest and short-lived detail entries. Verify every cache via its reader.
    @Suppress("UNCHECKED_CAST")
    private fun <T> Any.fixtureField(name: String): T =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this) as T

    private suspend fun seedDetails(repo: MetaRepository, url: String, titles: List<Meta>) {
        val cached = repo.javaClass.declaredClasses.single { it.simpleName == "CachedMeta" }
            .getDeclaredConstructor(Meta::class.java, Long::class.javaPrimitiveType!!)
            .apply { isAccessible = true }
        val expires = System.currentTimeMillis() + 900_000L
        for (meta in titles) {
            val key = "${meta.apiType}:${meta.id}"
            val value = cached.newInstance(meta, expires)
            repo.fixtureField<MutableMap<String, Any>>("metaCache")["$url|$key"] = value
            repo.fixtureField<MutableMap<String, Any>>("addonMetaCache")[key] = value
            repo.fixtureField<MutableMap<String, Any>>("primaryAddonMetaCache")[key] = value
            check(repo.getCachedMeta(meta.apiType, meta.id) == meta)
            check(repo.getMeta(url, meta.apiType, meta.id).first() == NetworkResult.Success(meta))
            check(repo.getMetaFromAllAddons(meta.apiType, meta.id).first() == NetworkResult.Success(meta))
            check(repo.getMetaFromPrimaryAddon(meta.apiType, meta.id).first() == NetworkResult.Success(meta))
        }
    }

    private suspend fun seedPages(
        app: Context, layout: LayoutPreferenceDataStore, repo: MetaRepository, addon: Addon, titles: List<Meta>
    ) {
        val pages = CatalogRepositoryImpl(app, repo.fixtureField<AddonApi>("api"), layout,
            repo.fixtureField<ServerCatalog>("serverCatalog"))
        val dir = File(app.cacheDir, "catalog_cache").apply { mkdirs() }
        val pattern = layout.customPosterUrlPattern.first()
        val screens = layout.customPosterEnabledScreens.first().joinToString(",")
        val screen = CustomPosterScreen.SEARCH
        for (catalog in addon.catalogs) {
            val previews = titles.filter { it.type == catalog.type }.map { meta ->
                MetaPreview(
                    id = meta.id, type = meta.type, name = meta.name, poster = meta.poster,
                    posterShape = meta.posterShape, background = meta.background, logo = meta.logo,
                    description = meta.description, releaseInfo = meta.releaseInfo, imdbRating = null,
                    genres = meta.genres, sourceAddonBaseUrl = addon.baseUrl
                )
            }
            val row = CatalogRow(addonId = addon.id, addonName = addon.name, addonBaseUrl = addon.baseUrl,
                catalogId = catalog.id, catalogName = catalog.name, type = catalog.type, items = previews, hasMore = false)
            // CatalogRepositoryImpl page schema v2, page zero with no filter extras.
            val raw = "${addon.baseUrl}|${row.apiType}|${catalog.id}|0||$pattern|$screens|${screen.name}"
            val key = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
                .take(20).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
            val page = mapOf<String, Any>("atMs" to System.currentTimeMillis(), "row" to row, "v" to 2)
            File(dir, "$key.json").writeText(Gson().toJson(page))
            val result = pages.getCatalog(addon.baseUrl, addon.id, addon.name, catalog.id, catalog.name,
                catalog.apiType, posterScreen = screen).first { it !is NetworkResult.Loading }
            check(result == NetworkResult.Success(row))
        }
    }

    private suspend fun runDiscover(app: Context, report: Bundle) {
        val repo = EntryPointAccessors.fromApplication(app, SeriesPlayerEntryPoint::class.java).metaRepository()
        val layout = EntryPointAccessors.fromApplication(app, CalendarEntryPoint::class.java).layoutPreferences()
        val addons = repo.fixtureField<AddonRepository>("addonRepository")
        val prefs = addons.fixtureField<AddonPreferences>("preferences")
        val previous = prefs.installedAddonUrls.first()
        // Only a disposable profile with the original defaults (or none) may be used.
        check(previous.isEmpty() || previous == listOf("https://v3-cinemeta.strem.io", "https://opensubtitles-v3.strem.io"))
        val oldLocation = layout.discoverLocation.first()
        val types = listOf(ContentType.MOVIE, ContentType.SERIES)
        val addon = Addon(
            id = "household.draw", name = "Illustrated catalogue", version = "1.0.0",
            description = null, logo = null, baseUrl = "https://demo.invalid/draw",
            catalogs = types.map { CatalogDescriptor(type = it, id = "draw", name = "Illustrated catalogue") },
            types = types, resources = listOf("catalog", "meta").map { AddonResource(it, listOf("movie", "series"), null) }
        )
        val titles = discoverTitles(app)
        seedDetails(repo, addon.baseUrl, titles)
        seedPages(app, layout, repo, addon, titles)
        addons.javaClass.getDeclaredMethod("putCachedManifestIfChanged", String::class.java, Addon::class.java)
            .apply { isAccessible = true }.invoke(addons, addon.baseUrl, addon)
        try {
            // Write via the isolated preferences, bypassing add-on sync.
            check(prefs.setAddonOrder(listOf(addon.baseUrl)))
            withTimeout(10_000L) {
                addons.getInstalledAddons().first { it.singleOrNull() == addon }
            }
            layout.setDiscoverLocation(DiscoverLocation.IN_SIDEBAR)
            check(layout.discoverLocation.first() == DiscoverLocation.IN_SIDEBAR)
            report.putInt("discoverTitles", titles.size)
            report.putInt("discoverSeconds", discoverSeconds)
            sendStatus(1, Bundle(report).apply {
                putString("stream", "\nREADY Discover for $discoverSeconds seconds. Launch without force-stop.\n")
            })
            repeat(discoverSeconds) {
                delay(1_000L)
                check(Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON) == 1)
            }
        } finally {
            layout.setDiscoverLocation(oldLocation)
            prefs.setAddonOrder(previous)
        }
    }

    private val rankings = listOf("trending", "list_popular", "list_top")
    private fun emptyLists(json: JSONObject): Boolean = rankings.all { key ->
        kinds.all { (json.optJSONObject(key)?.optJSONArray(it.key)?.length() ?: 0) == 0 }
    } && (json.optJSONArray("directors")?.length() ?: 0) == 0

    private data class Shelf(val collection: String, val genre: String, val noun: String, val plot: String)
    private val shelves = listOf(
        Shelf("Beyond Earth", "Science Fiction", "Orbit", "A stranded engineer receives a distress call from a moon that vanished thirty years ago."),
        Shelf("City After Dark", "Crime", "Harbour", "A harbour patrol finds an empty fishing boat. Its deck holds the only clue to a missing witness."),
        Shelf("Wild Horizons", "Adventure", "Ridge", "Two rival climbers must share one rope to reach a mountain shelter before the snow closes in."),
        Shelf("The Night Shift", "Thriller", "Signal", "One signal tower still answers in the middle of a blackout. A technician races to reach it before dawn."),
        Shelf("Field Notes", "Documentary", "Tide", "Underwater recordists follow a pod of whales for a year, recording changing patterns in their songs."),
        Shelf("Paper Planes", "Animation", "Valley", "When their village floats into the clouds, a young inventor and her fox take flight in a paper plane."),
        Shelf("Independent Stories", "Drama", "Crossing", "A reluctant ferryman returns home and takes the last crossing with his estranged sister."),
        Shelf("Letters from Home", "Romance", "Summer", "A handwritten postcard connects two strangers restoring neighbouring cinemas on a coastal road."),
        Shelf("The Hidden Trail", "Mystery", "Forest", "A ranger recognises her own handwriting on a map recovered from a sealed cabin."),
        Shelf("After the Storm", "Action", "Frontier", "A rescue team has six hours to clear a mountain pass before a second storm reaches the valley.")
    )

    private fun titles(app: Context, kind: VodKind, now: Long): List<VodItem> {
        val movie = kind == VodKind.MOVIE
        val adjectives = if (movie) listOf("Amber", "Last", "Midnight", "Copper", "Western", "Silent", "Northern", "Distant", "Silver", "Hidden")
            else listOf("Frost", "Ivory", "Golden", "Glass", "Eastern", "Lunar", "Scarlet", "Broken", "Deep", "Wild")
        val dir = File(app.filesDir, "drawn-posters").apply { mkdirs() }
        val items = ArrayList<VodItem>()
        for ((round, adjective) in adjectives.withIndex()) {
            for ((idx, shelf) in shelves.withIndex()) {
                val n = round * shelves.size + idx
                val number = (if (movie) 100 else 300) + n
                val name = "$adjective ${shelf.noun}"
                val canonical = if (movie) "m3u:movie/$number.ts" else "m3u:show$number"
                val icon = when (idx) {
                    8 -> null
                    9 -> "file://${dir.absolutePath}/missing.jpg"
                    else -> {
                        val art = File(dir, "$number.jpg")
                        if (!art.isFile) drawPoster(art, number, idx, adjective, shelf.noun)
                        "file://${art.absolutePath}"
                    }
                }
                val format = when (n % 8) {
                    0 -> "MULTI - $name [4K]"
                    3 -> "$name [UHD]"
                    6 -> "$name [2160p]"
                    else -> name
                }
                val item = VodItem(sourceId, kind, canonical, format, icon, idx.toString(),
                    if (movie) "ts" else null, if (mode == "rich") (960900000 + number).toString() else null,
                    2026 - n % 15, "${6 + n % 4}.${(number * 3) % 10}", now / 1000L - 3600L * (n + 1),
                    genre = shelf.genre, providerPlot = shelf.plot,
                    providerDurationSeconds = if (movie) 5280L + n * 60L else null)
                items.add(item)
                if (n == 0) {
                    items.add(item.copy(id = if (movie) "m3u:movie/999.ts" else "m3u:show999",
                        name = "$name [HD]", addedSec = item.addedSec - 30))
                }
            }
        }
        return items
    }

    // Each shelf gets distinct scenery. A fixed seed makes regression screenshots repeatable.
    private val colours = listOf(
        listOf("#09142C", "#6752A7", "#FFAA73"), listOf("#071A2C", "#216581", "#FC926B"),
        listOf("#0C2043", "#5779A9", "#F8C0AE"), listOf("#230C22", "#AC3A48", "#FFB369"),
        listOf("#04313F", "#11818F", "#DAF1CE"), listOf("#32174B", "#BD5586", "#FBE191"),
        listOf("#16252B", "#597470", "#E1CEA4"), listOf("#541C37", "#D26148", "#F8D298")
    )

    private fun drawPoster(file: File, number: Int, idx: Int, adjective: String, noun: String) {
        val bitmap = Bitmap.createBitmap(360, 540, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val random = Random(number * 437)
        val palette = colours[(idx + number / 10 * 3) % colours.size].map { Color.parseColor(it) }
        val ink = Color.rgb(9, 15, 26)
        val warm = Color.rgb(255, 241, 199)
        val sx = 70f + 222f * random.nextFloat()
        val sy = 192f + random.nextFloat() * 105
        fun dot(x: Float, y: Float, radius: Float, colour: Int) {
            p.color = colour
            c.drawCircle(x, y, radius, p)
        }
        fun fade(top: Float, bottom: Float, start: Int, end: Int) {
            p.shader = LinearGradient(0f, top, 0f, bottom, start, end, Shader.TileMode.CLAMP)
            c.drawRect(0f, top, 360f, bottom, p)
            p.shader = null
        }
        fade(0f, 230f, palette[0], palette[1])
        fade(230f, 384f, palette[1], palette[2])
        fade(384f, 540f, palette[2], ink)
        repeat(210) {
            dot(random.nextFloat() * 360, random.nextFloat() * 310, random.nextFloat() * 1.25f,
                Color.argb(random.nextInt(45, 196), 234, 239, 248))
        }
        p.shader = RadialGradient(sx, sy, 170f, 0x9AFFD9AB.toInt(), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawCircle(sx, sy, 170f, p)
        p.shader = null
        if (idx == 0) {
            val radius = 77f + random.nextFloat() * 45f
            p.shader = RadialGradient(sx + radius * .4f, sy + radius * .4f, radius * 1.48f,
                intArrayOf(ink, palette[0], palette[1], warm), floatArrayOf(0f, .73f, .94f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(sx, sy, radius, p)
            p.shader = null
            c.save()
            c.rotate(-28f, sx, sy)
            p.style = Paint.Style.STROKE
            for (i in 0..10) {
                p.color = Color.argb(148 - i * 10, 255, 220, 193)
                p.strokeWidth = 1.4f
                val dx = radius * 1.5f + i * 5
                c.drawArc(sx - dx, sy - 20 - i, sx + dx, sy + 20 + i, -33f, 246f, false, p)
            }
            p.style = Paint.Style.FILL
            c.restore()
        } else {
            dot(sx, sy, random.nextFloat() * 57f + 18f, warm)
        }
        for (layer in 0..3) {
            val phase = random.nextDouble() * 6
            val top = 334 + 32 * layer
            val ridge = Path().apply {
                moveTo(-4f, 544f)
                for (x in -4..365 step 5) {
                    val y = top + sin(x / 56.0 + phase) * 40 + sin(x / 22.0 + phase) * 12 + random.nextInt(-6, 6)
                    lineTo(x.toFloat(), y.toFloat())
                }
                lineTo(365f, 544f)
                close()
            }
            p.color = Color.argb(82 + layer * 50, 9, 15, 26)
            c.drawPath(ridge, p)
        }
        if (idx == 1 || idx == 3) {
            repeat(27) {
                val x = random.nextInt(-18, 360)
                val width = random.nextInt(9, 31)
                val y = random.nextInt(226, 414)
                p.color = Color.rgb(10, 13 + random.nextInt(16), 27 + random.nextInt(15))
                c.drawRect(x.toFloat(), y.toFloat(), (x + width).toFloat(), 543f, p)
                for (tx in x + 3 until x + width - 2 step 5) {
                    for (ty in y + 6 until 467 step 7) {
                        if (random.nextInt(6) == 0) {
                            p.color = Color.argb(random.nextInt(55, 206), 255, 213, 122)
                            c.drawRect(tx.toFloat(), ty.toFloat(), tx + 2f, ty + 3f, p)
                        }
                    }
                }
            }
        } else if (idx == 4 || idx == 7) {
            fade(361f, 540f, palette[1], ink)
            repeat(360) {
                val y = random.nextFloat() * 161 + 361
                val x = sx + (random.nextFloat() - .5f) * (y - 285)
                p.color = Color.argb(random.nextInt(20, 136), 255, 204, 139)
                c.drawLine(x, y, x + random.nextFloat() * 27, y, p)
            }
        } else {
            for (i in 0..55) {
                val x = random.nextFloat() * 370 - 5
                val y = 473f + random.nextFloat() * 65
                val h = random.nextFloat() * 100 + 43
                p.color = ink
                c.drawPath(Path().apply {
                    moveTo(x, y - h)
                    lineTo(x - h / 5, y)
                    lineTo(x + h / 5, y)
                    close()
                }, p)
            }
        }
        fade(398f, 540f, Color.TRANSPARENT, ink)
        fade(0f, 177f, 0x68000000, Color.TRANSPARENT)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create(if (idx % 2 == 0) "sans-serif" else "serif", Typeface.BOLD)
        p.letterSpacing = .12f
        p.setShadowLayer(5f, 0f, 1f, 0xaa000000.toInt())
        for ((i, word) in listOf(adjective, noun).withIndex()) {
            p.textSize = if (i == 0) 28f else 42f
            val text = word.uppercase()
            p.textSize *= minOf(1f, 313f / p.measureText(text))
            c.drawText(text, 180f, 75f + i * 51, p)
        }
        file.outputStream().buffered().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
        bitmap.recycle()
    }
}
