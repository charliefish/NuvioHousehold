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
import android.system.Os
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sin
import kotlin.random.Random

/**
 * Standalone test APK for a disposable offline Android TV emulator.
 * Run local on a fresh demo profile, inspect the real UI, then run rich on the same profile.
 * Optional -e playback true uses a generated household-test.mp4 in the test APK's assets.
 * Run with the flag in both modes to exercise series playback in the UI after seeding.
 */
class HouseholdCatalogueRunner : Instrumentation() {
    private var mode = ""
    private var playback = false
    private val sourceId = "household-drawings"
    private val demoUrl = "https://demo.invalid/drawings.m3u"
    private val kinds = listOf(VodKind.MOVIE, VodKind.SERIES)

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        mode = arguments?.getString("mode").orEmpty()
        playback = arguments?.getString("playback") == "true"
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
                val all = kinds.associateWith { titles(app, it, now) }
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
                                // Hard links give each copy and chapter an ID while sharing one clip.
                                val file = File(clip.parentFile, "${show}0$ep.mp4")
                                if (!file.exists()) Os.link(clip.path, file.path)
                                Uri.fromFile(file).toString()
                            }
                            M3uEpisodeRow(item.id, 1, ep, "Chapter $ep", url, null)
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
