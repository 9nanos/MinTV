package tv.own.owntv.home

import androidx.room.execSQL
import androidx.room.useWriterConnection
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.GlobalContext
import tv.own.owntv.MainActivity
import tv.own.owntv.R
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.*
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.StartupMode
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.features.home.SportsPreferences
import tv.own.owntv.features.home.SportPreferences
import tv.own.owntv.features.home.SportsCatalog
import java.io.File

/** Production Application/Koin/database/Activity/shell/Home. Never supplies setContent or fake VMs. */
class ProductionStartupTest {
    // Queued test frames prevent reentrant measure/layout during real Activity recreation.
    @get:Rule val compose = createEmptyComposeRule()
    /** Both production-shell journeys run at 1080p/720p; assert the actual composed hierarchy. */
    private fun assertNavigationLevels(contextual: Boolean) {
        compose.onAllNodesWithTag("navigation-global").assertCountEquals(1)
        compose.onAllNodesWithTag("navigation-context").assertCountEquals(if (contextual) 1 else 0)
        for (tag in listOf("header-all-channels", "header-collection", "header-library-history", "header-downloads", "nav-context-search", "sub-LIVE_TV", "sub-EPG"))
            compose.onNodeWithTag(tag).assertDoesNotExist()
        val bar = compose.onNodeWithTag("navigation-global").fetchSemanticsNode().boundsInRoot
        for (tag in listOf("header-epg-refresh", "header-guide", "header-search")) {
            compose.onNodeWithTag(tag).assertIsDisplayed().assert(hasAnyAncestor(hasTestTag("navigation-global")))
            val action = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("Utility must remain inside the existing top bar: $tag", action.top >= bar.top && action.bottom <= bar.bottom)
        }
    }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val vodContentFocused = androidx.compose.ui.test.SemanticsMatcher("focused Film/Serier content") {
        it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("vod-") == true &&
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Focused) == true
    }
    private val app get() = instrumentation.targetContext
    private val db get() = GlobalContext.get().get<OwnTVDatabase>()
    private val settings get() = GlobalContext.get().get<SettingsRepository>()
    private val profileName = "Persisted QA profile"

    @Before fun disposableQaOnly() {
        assertEquals("true", InstrumentationRegistry.getArguments().getString("disposableEmulator"))
        val process = Runtime.getRuntime().exec(arrayOf("/system/bin/getprop", "ro.kernel.qemu"))
        assertEquals("1", process.inputStream.bufferedReader().use { it.readText().trim() })
        assertEquals(0, process.waitFor())
        assertEquals("tv.mintv.app.qa", app.packageName)
        instrumentation.setInTouchMode(false)
    }

    @Test fun seedPersistedQaData(): Unit = runBlocking {
        assertTrue("Fresh disposable emulator required", db.profileDao().getAllOnce().isEmpty())
        db.profileDao().insert(ProfileEntity(id = 7, name = profileName, avatarColor = 1, createdAt = 777))
        db.profileDao().insert(ProfileEntity(id = 8, name = "Other persisted profile", avatarColor = 2, createdAt = 888))
        for (source in listOf(101L, 102L)) {
            db.sourceDao().insert(SourceEntity(id = source, name = "Synthetic source $source", type = SourceType.M3U,
                url = "http://127.0.0.1:9/synthetic.m3u", lastSyncAt = System.currentTimeMillis(), syncMovies = false, syncSeries = false))
            db.sourceDao().link(ProfileSourceCrossRef(7, source))
            settings.setPlaylistAutoRefresh(source, PlaylistRefresh(PlaylistAutoRefresh.OFF))
            db.channelDao().insertAll((1L..300L).map { index -> ChannelEntity(id = source * 1000 + index,
                sourceId = source, name = listOf("SVT1 HD", "SVT2 SD", "TV4 FHD", "TV4 HD")[index.toInt() % 4],
                remoteId = "synthetic-$index", streamUrl = "http://127.0.0.1:9/channel/$index", epgChannelId = "missing-guide-$index") })
        }
        db.sourceDao().link(ProfileSourceCrossRef(8, 102))
        db.favoriteDao().add(FavoriteEntity(profileId = 7, mediaType = MediaType.LIVE, itemId = 101001))
        db.historyDao().record(WatchHistoryEntity(profileId = 7, mediaType = MediaType.LIVE, itemId = 101001))
        db.historyDao().record(WatchHistoryEntity(profileId = 8, mediaType = MediaType.LIVE, itemId = 102001))
        GlobalContext.get().get<SportsPreferences>().save(7, SportPreferences(listOf("hockey:karlskoga", "football:degerfors-if"), hideScores = true))
        settings.setActiveProfile(7)
        settings.setStartupMode(7, StartupMode.HOME)
        settings.setUpdateCheckOnStart(false)
        settings.setHeroPreviewEnabled(false)
        settings.setLivePreviewEnabled(false)
        settings.setEpgOffsetMinutes(60)
        assertTrue(app.getSharedPreferences("mintv-home-sections", Context.MODE_PRIVATE).edit()
            .putString("profile:7", """{"owner":777,"hidden":["MOVIES"]}""").commit())
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).edit().putBoolean("seeded", true).commit())
    }

    /** Additional fixture, after the original cold-start regression. All records stay local. */
    @Test fun populatePremiumHomeFixture(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val now = System.currentTimeMillis()
        val names = listOf("SVT1 HD", "SVT2 SD", "TV3 HD", "TV4 HD", "Kanal 5 HD", "TV6 HD", "Sjuan HD", "TV8 HD", "Kanal 9 HD", "TV10 HD")
        val pictures = File(app.filesDir, "synthetic-logos").apply { mkdirs() }
        for ((index, name) in names.withIndex()) {
            val file = File(pictures, "$index.png")
            val bitmap = android.graphics.Bitmap.createBitmap(160, 100, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE; textSize = 35f
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            }
            canvas.drawText(name.substringBefore(" HD").substringBefore(" SD").substringBefore(" FHD").take(6), 8f, 65f, paint)
            file.outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            for (source in listOf(101L, 102L)) {
                val id = source * 1000 + index + 1
                val original = db.channelDao().getById(id)!!
                db.channelDao().updateAll(listOf(original.copy(name = name,
                    logoUrl = if (index == 5) null else android.net.Uri.fromFile(file).toString())))
                if (source == 101L) db.favoriteDao().add(FavoriteEntity(profileId = 7, mediaType = MediaType.LIVE, itemId = id))
            }
            // The persisted global +60 minute offset is deliberately retained and exercised.
            if (index != 5) db.epgDao().upsertProgrammes(listOf(
                EpgProgrammeEntity(sourceId = 101, epgChannelId = "missing-guide-${index + 1}",
                    startMs = now - 75 * 60_000, stopMs = now - 15 * 60_000,
                    title = if (index == 0) "Syntetiska Nyheterna – fördjupning och intervjuer från hela Sverige" else "Syntetiskt program ${index + 1}"),
                EpgProgrammeEntity(sourceId = 101, epgChannelId = "missing-guide-${index + 1}",
                    startMs = now - 15 * 60_000, stopMs = now + 45 * 60_000, title = "Syntetiskt nästa program ${index + 1}")))
        }
        val tv3 = db.channelDao().getById(101003)!!
        db.channelDao().insertAll(listOf(
            tv3.copy(id = 7001, remoteId = "synthetic-m3-fhd", name = "TV3 FHD"),
            tv3.copy(id = 7002, remoteId = "synthetic-m3-uhd", name = "TV3 UHD")))
        val source = db.sourceDao().getById(101)!!
        db.sourceDao().update(source.copy(syncMovies = true, syncSeries = true))
        db.movieDao().insertAll(listOf(
            MovieEntity(id = 5001, sourceId = 101, name = "Syntetisk film — sparad position", streamUrl = "http://127.0.0.1:9/movie/1"),
            MovieEntity(id = 5002, sourceId = 101, name = "Syntetisk andra film", streamUrl = "http://127.0.0.1:9/movie/2")))
        db.seriesDao().insertSeries(listOf(SeriesEntity(id = 6001, sourceId = 101, name = "Syntetisk serie")))
        db.seriesDao().upsertEpisodes(listOf(EpisodeEntity(id = 6002, seriesId = 6001, seasonNumber = 1, episodeNumber = 3,
            name = "Syntetiskt sparat avsnitt", streamUrl = "http://127.0.0.1:9/episode/3")))
        for ((index, item) in listOf(MediaType.EPISODE to 6002L, MediaType.MOVIE to 5001L, MediaType.MOVIE to 5002L).withIndex())
            db.progressDao().save(PlaybackProgressEntity(profileId = 7, mediaType = item.first, itemId = item.second,
                positionMs = (18 + index) * 60_000L, durationMs = 48 * 60_000L, updatedAt = now - 3_600_000 - index))
        // Keep the fixture's recent-TV baseline even when refreshed hours after initial seeding.
        db.historyDao().record(WatchHistoryEntity(profileId = 7, mediaType = MediaType.LIVE, itemId = 101001))
    }

    /** Filmserier end to end with TMDB refusing every call: misspelled search, series place, Next, and the Film row. */
    @Test fun remoteOnlyFilmSeriesJourneyWithoutTmdb(): Unit = runBlocking { filmSeriesJourney(tmdb = false) }

    /** The same journey with a TMDB stand-in that knows the series (its own collection, an unreleased film too). */
    @Test fun remoteOnlyFilmSeriesJourneyWithTmdb(): Unit = runBlocking { filmSeriesJourney(tmdb = true) }

    /**
     * By remote only: "bnod" is searched as "bond" (the title says so) and still lists the series; OK on Octopussy
     * opens its page at "Part 13 of 25" with "Next: A View to a Kill" beside Play, which opens that film. With
     * one Bond film finished, Film's own row for the series leads with the next film not seen. [tmdb] false
     * refuses every metadata call (403, as the signed beta); true answers search/collection and collection/645
     * like TMDB, with an undated "Untitled" part that must never show as missing. Screenshots: series-<mode>-N.
     */
    private suspend fun filmSeriesJourney(tmdb: Boolean) {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val mode = if (tmdb) "tmdb" else "utan-tmdb"
        val films = listOf(
            MovieEntity(id = 5201, sourceId = 101, remoteId = "series-5201", name = "James Bond A View To A Kill [Multi-Subs] [1985]", year = 1985, streamUrl = "http://127.0.0.1:9/movie/5201"),
            MovieEntity(id = 5202, sourceId = 101, remoteId = "series-5202", name = "James Bond Octopussy [Multi-Subs]", streamUrl = "http://127.0.0.1:9/movie/5202"),
            MovieEntity(id = 5203, sourceId = 101, remoteId = "series-5203", name = "James Bond Diamonds Are Forever [Multi-Subs] [1971]", year = 1971, streamUrl = "http://127.0.0.1:9/movie/5203"),
            MovieEntity(id = 5204, sourceId = 101, remoteId = "series-5204", name = "James Bond The Spy Who Loved Me [Multi-Subs] [1977]", year = 1977, streamUrl = "http://127.0.0.1:9/movie/5204"),
            MovieEntity(id = 5205, sourceId = 101, remoteId = "series-5205", name = "Tomorrow Never Dies [1997]", year = 1997, streamUrl = "http://127.0.0.1:9/movie/5205"))
        db.movieDao().insertAll(films)
        val now = System.currentTimeMillis()
        // Diamonds Are Forever is finished: the series row must lead with The Spy Who Loved Me.
        db.progressDao().save(PlaybackProgressEntity(profileId = 7, mediaType = MediaType.MOVIE, itemId = 5203,
            positionMs = 120 * 60_000L, durationMs = 120 * 60_000L, updatedAt = now - 60_000))
        db.historyDao().record(WatchHistoryEntity(profileId = 7, mediaType = MediaType.MOVIE, itemId = 5203))
        val bond = tv.own.owntv.features.search.KnownFilmSeries.all.first { it.id == 645 }
        val collectionJson = org.json.JSONObject().put("id", 645).put("name", "James Bond Collection").put("parts",
            org.json.JSONArray(bond.parts.map { p -> org.json.JSONObject().put("id", p.tmdbId).put("title", p.title).put("release_date", "${p.year}-06-01") } +
                org.json.JSONObject().put("id", 999001).put("title", "Untitled Bond Film").put("release_date", ""))).toString()
        val searchJson = """{"page":1,"results":[{"id":645,"name":"James Bond Collection"}],"total_pages":1,"total_results":1}"""
        val asked = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val server = java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
        val serving = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    socket.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        val path = reader.readLine()?.split(' ')?.getOrNull(1).orEmpty()
                        while (reader.readLine()?.isNotEmpty() == true) Unit
                        asked += path.substringBefore('?')
                        val (status, body) = when {
                            !tmdb -> "403 Forbidden" to """{"error":"forbidden"}"""
                            path.startsWith("/3/search/collection") -> "200 OK" to searchJson
                            path.startsWith("/3/collection/645") -> "200 OK" to collectionJson
                            path.startsWith("/3/search/") -> "200 OK" to """{"page":1,"results":[],"total_pages":0,"total_results":0}"""
                            else -> "404 Not Found" to """{"success":false}"""
                        }
                        val bytes = body.toByteArray()
                        s.getOutputStream().write(("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray() + bytes)
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        settings.setMetadataMode(tv.own.owntv.core.metadata.MetadataMode.PROVIDER_PLUS_TMDB)
        settings.setMetadataServerUrl("http://127.0.0.1:${server.localPort}")
        val shots = File(app.getExternalFilesDir(null), "startup-screenshots").apply { mkdirs() }
        fun shot(name: String) {
            compose.waitForIdle()
            val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
            File(shots, "series-$mode-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        val trace = StringBuilder()
        fun focused() = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
        fun focusedTags(): List<String> = focused().flatMap { n ->
            generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }.toList()
        }
        fun focusedTag(): String = focusedTags().firstOrNull() ?: "?"
        fun has(text: String) = compose.onAllNodes(hasText(text, substring = true, ignoreCase = true))
            .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        fun fail(message: String): Nothing {
            shot("failed")
            throw AssertionError("$message\nLÄGE: $mode\nFOKUS NU: ${focusedTags().take(4)}\nANROP: ${asked.toList().take(20)}\nSPÅR:\n$trace")
        }
        fun press(code: Int) {
            compose.waitForIdle()
            instrumentation.sendKeyDownUpSync(code)
            compose.waitForIdle()
            runCatching { compose.waitUntil(3_000) { focused().isNotEmpty() } }
            trace.append("${KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")} → ${focusedTag()}\n")
            if (focused().isEmpty()) fail("Fokus tappades")
        }
        // The app's own language (Swedish here), as the Activity resolves it, not the test context's.
        var res: android.content.res.Resources? = null
        fun string(id: Int, vararg args: Any): String = res!!.getString(id, *args)
        try {
            val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                scenario.onActivity { res = it.resources }
                compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }

                // 1. "bnod" is searched as "bond", and says so.
                repeat(10) { if (focusedTag() != "header-search") press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                if (focusedTag() != "header-search") fail("Sökknappen i toppraden nås inte med ▶")
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                if (focusedTag() != "search-field") fail("▼ från Sök når inte sökfältet")
                val field = compose.onNode(hasSetTextAction() and (hasTestTag("search-field") or hasAnyAncestor(hasTestTag("search-field"))))
                field.performTextInput("bnod")
                runCatching { compose.waitUntil(15_000) { exists("search-row-m5205") && exists("search-row-m5202") } }
                    .onFailure { fail("\"bnod\" hittar inte Bond-filmerna (stavfelet rättas inte)") }
                val corrected = string(R.string.search_query_corrected, "bond")
                if (!has(corrected)) fail("Rubriken säger inte \"$corrected\"")
                shot("1-stavfel")

                // 2. Octopussy's page: its place in the series, and Next beside Play.
                field.performImeAction()
                runCatching { compose.waitUntil(3_000) { focusedTag().startsWith("search-row-m") } }
                repeat(12) { if (focusedTag() != "search-row-m5202") press(KeyEvent.KEYCODE_DPAD_DOWN) }
                if (focusedTag() != "search-row-m5202") fail("Octopussy nås inte med ▼ bland svaren")
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                runCatching { compose.waitUntil(15_000) { exists("details-play") } }.onFailure { fail("OK på filmen i Sök öppnade inte filmsidan") }
                val place = string(R.string.mintv_details_series_place, "13", "25")
                runCatching { compose.waitUntil(15_000) { has(place) } }.onFailure { fail("Filmsidan visar inte \"$place\"") }
                if (has("Untitled Bond Film")) fail("En film som inte har kommit ut visas i serieraden")
                val next = string(R.string.mintv_details_series_next, "A View to a Kill")
                if (!exists("details-series-next") || !has(next)) fail("Knappen \"$next\" saknas bredvid Spela upp")
                shot("2-filmsida")
                runCatching { compose.waitUntil(5_000) { "details-play" in focusedTags() } }
                repeat(3) { if ("details-series-next" !in focusedTags()) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                if ("details-series-next" !in focusedTags()) fail("▶ från Spela upp når inte \"Nästa\"")
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                val nextPlace = string(R.string.mintv_details_series_place, "14", "25")
                runCatching { compose.waitUntil(10_000) { has(nextPlace) } }.onFailure { fail("\"Nästa\" öppnade inte A View to a Kill (\"$nextPlace\")") }
                shot("3-nasta")
            }

            // 3. Film's row for the series leads with the next film not seen (Diamonds Are Forever is finished).
            ActivityScenario.launch<MainActivity>(intent).use { _ ->
                compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
                repeat(6) { if (focusedTag() != "top-MOVIES") press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                if (focusedTag() != "top-MOVIES") fail("Toppraden når inte Film")
                val prefix = "vod-collection:645-"
                fun rowCards() = compose.onAllNodes(SemanticsMatcher("series row card") {
                    it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith(prefix) == true
                }).fetchSemanticsNodes(atLeastOneRootRequired = false)
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                repeat(14) { if (rowCards().isEmpty()) press(KeyEvent.KEYCODE_DPAD_DOWN) }
                runCatching { compose.waitUntil(10_000) { rowCards().isNotEmpty() } }.onFailure { fail("Film har ingen rad för filmserien James Bond") }
                val first = rowCards().minByOrNull { it.boundsInRoot.left }!!
                    .config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)
                // The whole series in release order, the seen film where it belongs (beta 8): Diamonds Are Forever (1971) first.
                if (first != "${prefix}101:series-5203") fail("Seriens rad börjar inte med den första filmen i utgivningsordning (Diamonds Are Forever) utan $first")
                shot("4-fortsatt-filmserien")
            }
            instrumentation.sendStatus(0, android.os.Bundle().apply {
                putString("stream", "\nFJÄRRKONTROLLSPÅR (filmserier, $mode, ${asked.size} anrop)\n$trace")
            })
        } finally {
            settings.setMetadataServerUrl("")
            server.close()
            serving.join(2_000)
            db.movieDao().deleteByRemoteIds(101, films.mapNotNull { it.remoteId })
            db.progressDao().clear(7, MediaType.MOVIE, 5203)
            db.useWriterConnection { it.execSQL("DELETE FROM watch_history WHERE profileId = 7 AND itemId = 5203") }
            app.getSharedPreferences("mintv_film_series", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    /**
     * Filmserier with TMDB refusing every call (beta 5: HTTP 403), by remote only. A local stand-in answers
     * 403 to all metadata calls. "bond" must still find the series: the films named "James Bond <title>"
     * and the films whose names never say Bond, by title and year. OK on a film opens its page with Play
     * focused and the series row listing the other films. Each step leaves a screenshot (bond-N-*.png).
     */
    @Test fun remoteOnlyBondSearchWithoutTmdbOpensFilmAndSeries(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val films = listOf(
            MovieEntity(id = 5101, sourceId = 101, name = "James Bond A View To A Kill [Multi-Subs] [1985]", year = 1985, rating = 6.2, streamUrl = "http://127.0.0.1:9/movie/5101"),
            MovieEntity(id = 5102, sourceId = 101, name = "James Bond Octopussy [Multi-Subs]", rating = 6.3, streamUrl = "http://127.0.0.1:9/movie/5102"),
            MovieEntity(id = 5103, sourceId = 101, name = "James Bond Diamonds Are Forever [Multi-Subs] [1971]", year = 1971, streamUrl = "http://127.0.0.1:9/movie/5103"),
            MovieEntity(id = 5104, sourceId = 101, name = "James Bond The Spy Who Loved Me [Multi-Subs] [1977]", year = 1977, streamUrl = "http://127.0.0.1:9/movie/5104"),
            MovieEntity(id = 5105, sourceId = 101, name = "Tomorrow Never Dies [1997]", year = 1997, streamUrl = "http://127.0.0.1:9/movie/5105"),
            MovieEntity(id = 5106, sourceId = 101, name = "Skyfall [EN]", year = 2012, streamUrl = "http://127.0.0.1:9/movie/5106"),
            MovieEntity(id = 5107, sourceId = 101, name = "Skyfall Kitchen [2019]", year = 2019, streamUrl = "http://127.0.0.1:9/movie/5107"))
        db.movieDao().insertAll(films)
        // Every metadata call is refused, as the signed beta's service refuses it.
        val refused = java.util.concurrent.atomic.AtomicInteger()
        val server = java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
        val serving = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    socket.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        while (reader.readLine()?.isNotEmpty() == true) Unit
                        val body = """{"error":"forbidden"}"""
                        s.getOutputStream().write(("HTTP/1.1 403 Forbidden\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n" +
                            "Connection: close\r\n\r\n$body").toByteArray())
                        refused.incrementAndGet()
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        settings.setMetadataMode(tv.own.owntv.core.metadata.MetadataMode.PROVIDER_PLUS_TMDB)
        settings.setMetadataServerUrl("http://127.0.0.1:${server.localPort}")
        val shots = File(app.getExternalFilesDir(null), "startup-screenshots").apply { mkdirs() }
        fun shot(name: String) {
            compose.waitForIdle()
            val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
            File(shots, "bond-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        try {
            val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
                val trace = StringBuilder()
                fun focused() = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
                // The film page is a window of its own: every focused node's tags, nearest first.
                fun focusedTags(): List<String> = focused().flatMap { n ->
                    generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }.toList()
                }
                fun focusedTag(): String = focusedTags().firstOrNull() ?: "?"
                fun has(text: String) = compose.onAllNodes(hasText(text, substring = true, ignoreCase = true))
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
                fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
                fun fail(message: String): Nothing {
                    shot("failed")
                    throw AssertionError("$message\nFOKUS NU: ${focusedTags().take(4)}\nNEKADE ANROP: ${refused.get()}\nSPÅR:\n$trace")
                }
                fun press(code: Int) {
                    compose.waitForIdle()
                    instrumentation.sendKeyDownUpSync(code)
                    compose.waitForIdle()
                    runCatching { compose.waitUntil(3_000) { focused().isNotEmpty() } }
                    trace.append("${KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")} → ${focusedTag()}\n")
                    if (focused().isEmpty()) fail("Fokus tappades")
                }

                // 1. Search from the top row, "bond" typed as on the TV keyboard.
                repeat(10) { if (focusedTag() != "header-search") press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                if (focusedTag() != "header-search") fail("Sökknappen i toppraden nås inte med ▶")
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                if (focusedTag() != "search-field") fail("▼ från Sök når inte sökfältet")
                val field = compose.onNode(hasSetTextAction() and (hasTestTag("search-field") or hasAnyAncestor(hasTestTag("search-field"))))
                field.performTextInput("bond")

                // 2. The series: the four "James Bond …" films and the two that never say Bond, not the namesake.
                runCatching { compose.waitUntil(15_000) { exists("search-row-m5105") && exists("search-row-m5106") } }
                    .onFailure { fail("Sök på \"bond\" visar inte filmerna utan Bond i namnet (Tomorrow Never Dies, Skyfall)") }
                for (id in listOf(5101, 5102, 5103, 5104)) if (!exists("search-row-m$id")) fail("Sök på \"bond\" saknar film $id")
                if (exists("search-row-m5107")) fail("Sök på \"bond\" tog med en annan film som heter nästan likadant (Skyfall Kitchen 2019)")
                if (!has("James Bond")) fail("Sök visar inte filmseriens namn")
                shot("1-sok")
                field.performImeAction()
                runCatching { compose.waitUntil(3_000) { focusedTag().startsWith("search-row-m") } }
                if (!focusedTag().startsWith("search-row-m")) fail("Sök på tangentbordet flyttar inte fokus till svaren")
                repeat(12) { if (focusedTag() != "search-row-m5101") press(KeyEvent.KEYCODE_DPAD_DOWN) }
                if (focusedTag() != "search-row-m5101") fail("A View To A Kill nås inte med ▼ bland svaren")
                shot("2-vald-film")

                // 3. OK opens the film's page, Play focused, the series row with the other films.
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                runCatching { compose.waitUntil(15_000) { exists("details-play") } }.onFailure { fail("OK på filmen i Sök öppnade inte filmsidan") }
                runCatching { compose.waitUntil(5_000) { "details-play" in focusedTags() } }
                if ("details-play" !in focusedTags()) fail("Filmsidan öppnar inte med Spela upp markerad")
                var seriesLabel = ""
                scenario.onActivity { seriesLabel = it.getString(R.string.mintv_details_series, "James Bond") }
                runCatching { compose.waitUntil(15_000) { has(seriesLabel) } }.onFailure { fail("Filmsidan visar ingen rad \"$seriesLabel\"") }
                for (title in listOf("Octopussy", "Tomorrow Never Dies", "Skyfall", "Diamonds Are Forever"))
                    if (!has(title)) fail("Serieraden saknar $title")
                shot("3-filmsida")
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                shot("4-serierad")

                // 4. Back closes the page; the film is still where Search put it.
                var backs = 0
                while (exists("details-play") && backs < 2) { press(KeyEvent.KEYCODE_BACK); backs++ }
                if (exists("details-play")) fail("Tillbaka stänger inte filmsidan")
                shot("5-tillbaka")
                instrumentation.sendStatus(0, android.os.Bundle().apply {
                    putString("stream", "\nFJÄRRKONTROLLSPÅR (Bond utan TMDB, ${refused.get()} nekade anrop)\n$trace")
                })
            }
        } finally {
            settings.setMetadataServerUrl("")
            server.close()
            serving.join(2_000)
            db.useWriterConnection { it.execSQL("DELETE FROM movies WHERE id IN (${films.joinToString(",") { film -> film.id.toString() }})") }
        }
    }

    @Test fun liveEntryMatrixKeepsRealDecoderAliveAcrossFullscreenDisposal(): Unit = runBlocking {
        fun pressRemote(code: Int) {
            compose.waitForIdle()
            // A physical press has one downTime for both events. The logical short/long-OK
            // controller intentionally rejects an unrelated KeyUp (unlike a generic Button).
            val down = android.os.SystemClock.uptimeMillis()
            instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
            instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
            compose.waitForIdle()
        }
        val store = GlobalContext.get().get<tv.own.owntv.features.live.SwedishChannelStore>()
        val choices = store.choices(7)
        val video = LoopbackVideoFixture(instrumentation.context.assets.open("live-entry-bars.mp4").use { it.readBytes() })
        val source = SourceEntity(id = 99014, name = "Synthetic decoder fixture", type = SourceType.M3U,
            url = "http://127.0.0.1:9/unavailable.m3u", lastSyncAt = System.currentTimeMillis(),
            syncMovies = false, syncSeries = false, liveEnginePreference = "EXO_FIRST")
        db.sourceDao().insert(source); db.sourceDao().link(ProfileSourceCrossRef(7, source.id))
        settings.setPlaylistAutoRefresh(source.id, PlaylistRefresh(PlaylistAutoRefresh.OFF))
        // No portal or credentials: null MAC resolves the loopback command through Core's real
        // asynchronous Stalker path, protecting acceptance from an early false rejection.
        val portal = source.copy(id = 99015, name = "Synthetic asynchronous fixture", type = SourceType.STALKER)
        db.sourceDao().insert(portal); db.sourceDao().link(ProfileSourceCrossRef(7, portal.id))
        settings.setPlaylistAutoRefresh(portal.id, PlaylistRefresh(PlaylistAutoRefresh.OFF))
        val channels = listOf("SVT1 HD", "SVT2 FHD", "TV4 HD", "SVT1 Värmland HD", "SVT1 Värmland FHD").mapIndexed { index, name ->
            ChannelEntity(id = 9901401L + index, sourceId = if (index == 1) portal.id else source.id, remoteId = "v014-$index", name = name, streamUrl = video.url(index))
        }
        db.channelDao().insertAll(channels)
        store.save(7, choices.copy(preferred = choices.preferred + mapOf(
            "svt1" to tv.own.owntv.core.customize.CustomizeKeys.channel(channels[0]),
            "svt1varmland" to tv.own.owntv.core.customize.CustomizeKeys.channel(channels[4]))))
        val fixtureChoices = store.choices(7)
        assertEquals(channels[0].id, store.library(7, listOf(101, 102, source.id, portal.id), fixtureChoices)
            .groups.single { it.identity == "svt1" }.preferred(fixtureChoices.preferred["svt1"], fixtureChoices.showUhd)?.id)
        assertEquals(channels[4].id, store.library(7, listOf(101, 102, source.id, portal.id), fixtureChoices)
            .groups.single { it.identity == "svt1varmland" }.preferred(fixtureChoices.preferred["svt1varmland"], fixtureChoices.showUhd)?.id)
        settings.setActiveProfile(7)
        try {
            ActivityScenario.launch<MainActivity>(app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!).use { scenario ->
                compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
                pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                lateinit var vm: tv.own.owntv.features.live.LiveViewModel
                scenario.onActivity { activity ->
                    vm = androidx.lifecycle.ViewModelProvider(activity, object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST") override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                            GlobalContext.get().get<tv.own.owntv.features.live.LiveViewModel>() as T
                    })[tv.own.owntv.features.live.LiveViewModel::class.java]
                }
                compose.waitUntil(20_000) { vm.homeLibraryContext.value.first == 7L && listOf(source.id, portal.id).all { it in vm.homeLibraryContext.value.second } }
                // Complete the shell's normal-entry reset and open its real video surface. Home
                // intentionally has no preview surface: VM dispatch there is not a fullscreen test.
                compose.waitUntil(30_000) { compose.onAllNodesWithTag("smart-hero-play").fetchSemanticsNodes().isNotEmpty() }
                fun entryEvidence(label: String) {
                    val data = "$label: channel=${vm.previewChannel.value?.id}; state=${vm.previewEngine.state.value}; onExo=${vm.liveOnExo.value}; notice=${vm.liveEntryNotice.value}; context=${vm.homeLibraryContext.value}; metadata=${vm.swedishRowContext.value?.profileId}\n" + tv.own.owntv.player.LiveEntryDiagnostics.trace.report()
                    // println goes to Android logcat, not the instrument -w result. Retain the
                    // bounded, synthetic-only context in the actual CI case output.
                    instrumentation.sendStatus(2, android.os.Bundle().apply { putString("stream", data) })
                }
                fun awaitPlaying(label: String) {
                    try {
                        compose.waitUntil(10_000) { vm.previewEngine.state.value == tv.own.owntv.player.LivePreviewEngine.State.PLAYING }
                    } catch (failure: Throwable) {
                        entryEvidence("Decoder fixture $label")
                        throw failure
                    }
                }
                compose.onNodeWithTag("top-TV").performClick()
                compose.waitUntil(15_000) { compose.onAllNodesWithTag("swedish-channel-svt1").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("swedish-channel-svt1varmland").assertExists()
                compose.onNodeWithTag("swedish-channel-svt1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                compose.onNodeWithTag("swedish-channel-svt1").assertIsFocused()
                val beforeEntry = vm.swedishRowContext.value
                instrumentation.sendStatus(2, android.os.Bundle().apply { putString("stream",
                    "Entry preflight: authorized=${vm.homeChannel(channels[0].id, 7) != null}; metadataCurrent=${beforeEntry != null && vm.swedishContextCurrent(beforeEntry)}; activity=${scenario.state}") })
                pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                try {
                    compose.waitUntil(15_000) { compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isEmpty() }
                } catch (failure: Throwable) {
                    entryEvidence("TV entry fixture")
                    val failed = instrumentation.uiAutomation.takeScreenshot()
                    val directory = File(app.getExternalFilesDir(null), "startup-screenshots").apply { mkdirs() }
                    File(directory, "v014-entry-failed.png").outputStream().use { failed.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; failed.recycle()
                    throw failure
                }
                awaitPlaying("TV grid disposal")
                assertEquals(channels[0].id, vm.previewChannel.value?.id)
                // Wait real frames past disposal, not just synchronous engine-command acknowledgement.
                // Sample the coloured video outside the central pause button and HUD scrims;
                // a visible control over a black surface is not decoded-picture evidence.
                fun colouredVideo(shot: android.graphics.Bitmap) = listOf(shot.width / 4, shot.width * 3 / 4).all { x ->
                    val pixel = shot.getPixel(x, shot.height / 2)
                    val rgb = listOf(android.graphics.Color.red(pixel), android.graphics.Color.green(pixel), android.graphics.Color.blue(pixel))
                    rgb.max() - rgb.min() > 24
                }
                // PLAYING is the engine's word; the picture is the full-screen surface's. On the emulator the
                // decoder restarts on the new surface after the TV grid is disposed, which sometimes took longer
                // than a fixed 700 ms (the 720p case on CI): wait for the first coloured frame on screen, bounded,
                // and fail as before if the picture stays black. Each sample also checks the engine stays PLAYING.
                Thread.sleep(700)
                val firstLook = android.os.SystemClock.elapsedRealtime()
                var bitmap = instrumentation.uiAutomation.takeScreenshot()
                while (!colouredVideo(bitmap) && android.os.SystemClock.elapsedRealtime() - firstLook < FIRST_PICTURE_WAIT_MS) {
                    assertEquals(tv.own.owntv.player.LivePreviewEngine.State.PLAYING, vm.previewEngine.state.value)
                    bitmap.recycle()
                    Thread.sleep(250)
                    bitmap = instrumentation.uiAutomation.takeScreenshot()
                }
                assertEquals(tv.own.owntv.player.LivePreviewEngine.State.PLAYING, vm.previewEngine.state.value)
                instrumentation.sendStatus(2, android.os.Bundle().apply { putString("stream",
                    "First coloured frame after ${android.os.SystemClock.elapsedRealtime() - firstLook} ms: ${colouredVideo(bitmap)}") })
                if (!colouredVideo(bitmap)) {
                    // Still black after the whole wait: a picture that never came (black surface, sound only).
                    val sampled = listOf(bitmap.width / 4, bitmap.width * 3 / 4).joinToString { x ->
                        Integer.toHexString(bitmap.getPixel(x, bitmap.height / 2))
                    }
                    val directory = File(app.getExternalFilesDir(null), "startup-screenshots").apply { mkdirs() }
                    File(directory, "v014-black-${bitmap.width}x${bitmap.height}.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    entryEvidence("Black picture ${FIRST_PICTURE_WAIT_MS} ms after entry (pixels $sampled; state ${vm.previewEngine.state.value})")
                    instrumentation.sendStatus(2, android.os.Bundle().apply { putString("stream",
                        "Engine log (last 40):\n" + tv.own.owntv.player.LiveDiagnosticsLog.snapshot().lines().takeLast(40).joinToString("\n")) })
                }
                assertTrue("Synthetic moving video must render after real TV grid disposal", colouredVideo(bitmap))
                val images = File(app.getExternalFilesDir(null), "startup-screenshots").apply { mkdirs() }
                File(images, "v014-svt1-entry-${bitmap.width}x${bitmap.height}.png").outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }; bitmap.recycle()
                for (origin in tv.own.owntv.player.LiveEntryOrigin.entries) for (channel in channels) {
                    val result = kotlinx.coroutines.withContext(Dispatchers.Main) {
                        vm.requestLivePlayback(channel.id, channels, origin, channel)
                    }
                    assertEquals(origin.name, tv.own.owntv.features.live.LiveViewModel.HomePlayback.IN_APP, result)
                    kotlinx.coroutines.withContext(Dispatchers.Main) { vm.stopBrowsePreview() }
                    awaitPlaying("${origin.name}/${channel.id}")
                    assertEquals(channel.id, vm.previewChannel.value?.id)
                    assertEquals(channel.streamUrl, vm.previewEngine.currentUrl)
                }
                assertTrue(tv.own.owntv.player.LiveEntryDiagnostics.trace.report().contains("logical=SVT1_VARMLAND"))
                pressRemote(KeyEvent.KEYCODE_BACK)
                // Back first dismisses visible HUD controls; only the next Back exits. If the
                // normal HUD timer already hid them, the first Back correctly exits directly.
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithTag("player-hud-controls").fetchSemanticsNodes().isEmpty() ||
                        compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isNotEmpty()
                }
                if (compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isEmpty()) {
                    compose.onNodeWithTag("player-hud-controls").assertDoesNotExist()
                    assertEquals(tv.own.owntv.player.LivePreviewEngine.State.PLAYING, vm.previewEngine.state.value)
                    pressRemote(KeyEvent.KEYCODE_BACK)
                }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("top-HOME").performClick()
                val replay = kotlinx.coroutines.withContext(Dispatchers.Main) { vm.playHomeChannel(channels[1].id, channels, channels[1]) }
                assertEquals(tv.own.owntv.features.live.LiveViewModel.HomePlayback.IN_APP, replay)
                // A direct Home VM call tests acceptance; there is deliberately no video surface
                // until its UI receives IN_APP and navigates. The fullscreen matrix above tests frames.
                kotlinx.coroutines.withContext(Dispatchers.Main) { vm.stopPreview() }
            }
        } finally { video.close(); store.save(7, choices); db.sourceDao().delete(source); db.sourceDao().delete(portal) }
    }

    @Test fun selectSwedishLocale(): Unit = runBlocking {
        assertTrue(LocaleStore.from(app).set("sv"))
        // Only this guarded disposable fixture: do not publish IP-derived weather locations.
        settings.setWeatherEnabled(false)
    }

    @Test fun productionHomeSurvivesPersistedColdStartAndActivityRecreation(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val selectedProfile = InstrumentationRegistry.getArguments().getString("startupProfile", "7")!!.toLong()
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            // Choose the actual first profile through the production remote-driven gate.
            compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
            if (selectedProfile == 8L) instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            // Instrumentation's target Context keeps the device locale; production Activity wraps
            // its own resources with the persisted app locale. Assert against the latter.
            var homeLabel = ""
            scenario.onActivity { activity ->
                homeLabel = activity.getString(R.string.mintv_smart_back_channel)
                if (LocaleStore.from(activity).readBlocking() == "sv") {
                    assertEquals("sv", activity.resources.configuration.locales[0].language)
                }
                println("Startup assertion locale=${activity.resources.configuration.locales[0].language}; instrumentation locale=${app.resources.configuration.locales[0].language}")
            }
            compose.waitUntil(30_000) { compose.onAllNodesWithText(homeLabel).fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(8_000) // Real elapsed survival beyond the reported one-second fatal window.
            compose.onNodeWithText(homeLabel).assertIsDisplayed()
            compose.onNodeWithTag("smart-hero-play").assertIsDisplayed()
            // Launch rests on the Home tab in the top bar, not on the first control inside Home.
            compose.onNodeWithTag("top-HOME").assertIsFocused()
            val premium = InstrumentationRegistry.getArguments().getString("premiumHome") == "true"
            if (premium) {
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithText("Syntetiska Nyheterna", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
            }
            compose.waitForIdle()
            if (premium && app.resources.displayMetrics.heightPixels == 1080) {
                // The owner: everything on Home fits one 1080p screen, no scrolling down. Every row's bottom
                // lies inside the list, and the list has nothing further to scroll to.
                val home = compose.onNodeWithTag("smart-home-list").fetchSemanticsNode()
                val bottom = home.boundsInRoot.bottom
                home.children.forEach { row ->
                    assertTrue("Hem går att bläddra nedåt: en rad slutar på ${row.boundsInRoot.bottom} under listans kant $bottom",
                        row.boundsInRoot.bottom <= bottom + 1f)
                }
                val range = home.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)
                assertTrue("Hem går att bläddra nedåt (${range?.value?.invoke()} av ${range?.maxValue?.invoke()})",
                    range == null || range.maxValue() <= 0f)
            }
            val drawn = java.util.concurrent.CountDownLatch(1)
            scenario.onActivity { activity ->
                activity.window.decorView.postOnAnimation {
                    activity.window.decorView.postOnAnimation { drawn.countDown() }
                }
            }
            assertTrue("Wait for actual production screenshot frames", drawn.await(3, java.util.concurrent.TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            val pictures = File(app.getExternalFilesDir(null), "startup-screenshots").apply { mkdirs() }
            File(pictures, "${if (premium) "premium" else "home"}-${bitmap.width}x${bitmap.height}-${java.util.Locale.getDefault().language}-profile-$selectedProfile.png")
                .outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            fun nativeCapture(name: String) {
                compose.waitForIdle(); instrumentation.waitForIdleSync()
                val frames = java.util.concurrent.CountDownLatch(1)
                scenario.onActivity { activity ->
                    activity.window.decorView.postOnAnimation {
                        activity.window.decorView.postOnAnimation { frames.countDown() }
                    }
                }
                assertTrue("Native capture waits for rendered frames", frames.await(3, java.util.concurrent.TimeUnit.SECONDS))
                instrumentation.waitForIdleSync()
                val native = instrumentation.uiAutomation.takeScreenshot()
                File(pictures, "v010-$name-${native.width}x${native.height}.png").outputStream().use {
                    assertTrue(native.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
                native.recycle()
            }
            if (premium) nativeCapture("home")

            if (premium) {
                fun press(code: Int) {
                    compose.waitForIdle()
                    val down = android.os.SystemClock.uptimeMillis()
                    instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
                    instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
                    compose.waitForIdle()
                }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("smart-channel-svt1").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("smart-hero-play").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                compose.onNodeWithTag("smart-hero-play").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("smart-apps"))).assertCountEquals(1)
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.onNodeWithTag("smart-channel-svt1").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_RIGHT)
                compose.onNodeWithTag("smart-channel-tv3").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_UP)
                compose.onNodeWithTag("top-HOME").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.onNodeWithTag("smart-channel-tv3").assertIsFocused()
            }
            if (premium) {
                // Real application owners and persisted data, not a replacement setContent fixture.
                fun press(code: Int) {
                    compose.waitForIdle()
                    val down = android.os.SystemClock.uptimeMillis()
                    instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
                    instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
                    compose.waitForIdle()
                }
                compose.onNodeWithTag("top-HOME").assertExists()
                // Home overrides Compose density; compare raw root pixels, never unrelated dp units.
                val viewport = compose.onRoot().fetchSemanticsNode().boundsInRoot
                for (key in listOf("movie:101:5001", "movie:101:5002", "episode:101:6001:6002")) {
                    val node = compose.onNodeWithTag("smart-resume-$key").fetchSemanticsNode()
                    val top = node.positionInRoot.y
                    val bottom = top + node.size.height
                    assertTrue("All three full resume cards fit above the fold: $top..$bottom in $viewport",
                        top >= viewport.top && bottom <= viewport.bottom)
                }
                // The apps row: Twitch, SVT Play and Telenor Stream side by side, ▼ to the channels and back.
                compose.onNodeWithTag("twitch-app-entry").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("external-se.svt.android.svtplay").assertIsFocused(); true }.getOrDefault(false) }
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                compose.onNodeWithTag("external-se.telenor.stream").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.onNodeWithTag("smart-channel-tv3").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_UP)
                compose.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("smart-apps"))).assertCountEquals(1)
                assertNavigationLevels(contextual = false)
                nativeCapture("home-restored")
                val sourceStore = GlobalContext.get().get<tv.own.owntv.features.live.SwedishChannelStore>()
                val originalChoices = sourceStore.choices(7)
                // Hold OK opens the source picker on Home; on the TV grid it opens the quick menu,
                // whose "Choose source" row leads to the same picker.
                fun openSources(tag: String, viaQuickMenu: Boolean = false) {
                    compose.onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                    compose.onNodeWithTag(tag).assertIsFocused()
                    val down = android.os.SystemClock.uptimeMillis()
                    instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
                    Thread.sleep(650)
                    val opened = if (viaQuickMenu) "channel-quick-menu" else "source-picker"
                    compose.waitUntil(10_000) { compose.onAllNodesWithTag(opened).fetchSemanticsNodes().isNotEmpty() }
                    instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 3))
                    instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
                    compose.waitForIdle()
                    if (viaQuickMenu) {
                        compose.onNodeWithTag("channel-quick-menu").assertIsDisplayed() // its own release pressed nothing
                        compose.onNodeWithTag("quick-sources").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                        press(KeyEvent.KEYCODE_DPAD_CENTER)
                        compose.waitUntil(10_000) { compose.onAllNodesWithTag("source-picker").fetchSemanticsNodes().isNotEmpty() }
                    }
                }
                openSources("smart-channel-tv3")
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("source-variant-7002").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(originalChoices, sourceStore.choices(7)) // held OK/release never save/play
                nativeCapture("source-picker")
                compose.onNodeWithTag("source-variant-7002").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                compose.onNodeWithTag("source-save-only").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("source-picker").fetchSemanticsNodes().isEmpty() }
                assertEquals("101:synthetic-m3-uhd", sourceStore.choices(7).preferred["tv3"])
                compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("smart-channel-tv3").assertIsFocused(); true }.getOrDefault(false) }
                openSources("smart-channel-tv3")
                compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("source-variant-7002").assertIsFocused(); true }.getOrDefault(false) }
                press(KeyEvent.KEYCODE_BACK)
                compose.onNodeWithTag("top-TV").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("swedish-channel-tv3").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("swedish-channel-tv3").assert(hasText("UHD", substring = true))
                openSources("swedish-channel-tv3", viaQuickMenu = true)
                compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("source-variant-7002").assertIsFocused(); true }.getOrDefault(false) }
                nativeCapture("source-picker-tv-saved")
                press(KeyEvent.KEYCODE_BACK)
                compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("swedish-channel-tv3").assertIsFocused(); true }.getOrDefault(false) }
                sourceStore.save(7, originalChoices) // Restore only this disposable fixture's preferences.
                compose.onNodeWithTag("top-HOME").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithText(homeLabel).fetchSemanticsNodes().isNotEmpty() }

                val originalProgress = db.progressDao().get(7, MediaType.EPISODE, 6002)!!
                compose.onNodeWithTag("top-TV").performClick()
                db.progressDao().save(originalProgress.copy(updatedAt = System.currentTimeMillis()))
                compose.onNodeWithTag("top-HOME").performClick()
                val episodeHero = hasText("Syntetiskt sparat avsnitt") and hasAnyAncestor(hasTestTag("smart-hero"))
                compose.waitUntil(10_000) { compose.onAllNodes(episodeHero).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("smart-hero").assert(hasAnyDescendant(hasText("Syntetiskt sparat avsnitt")))
                val storedGuide = hasText("Syntetiska Nyheterna", substring = true) and hasTestTag("smart-channel-svt1")
                compose.waitUntil(10_000) { compose.onAllNodes(storedGuide).fetchSemanticsNodes().isNotEmpty() }
                nativeCapture("smart-active-series")
                openSources("smart-last-live")
                press(KeyEvent.KEYCODE_BACK)
                compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("smart-last-live").assertIsFocused(); true }.getOrDefault(false) }
                assertEquals(originalChoices, sourceStore.choices(7))
                db.progressDao().save(originalProgress)
                compose.onNodeWithTag("top-TV").performClick()
                compose.onNodeWithTag("top-HOME").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithText(homeLabel).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("top-TV").performClick()
                compose.onNodeWithTag("top-TV").assertIsSelected()
                compose.onNodeWithTag("sub-LIVE_TV").assertDoesNotExist()
                compose.onNodeWithTag("sub-EPG").assertDoesNotExist()
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("swedish-channel-svt1").fetchSemanticsNodes().isNotEmpty() }
                assertNavigationLevels(contextual = true)
                compose.onNodeWithTag("tv-category-GENERAL").assertExists()
                compose.onNodeWithTag("tv-category-SPORT").assertExists()
                compose.onNodeWithTag("tv-category-OTHER").assertExists()
                // Explicit bookmark: earlier source tests may have restored TV3.
                compose.onNodeWithTag("swedish-channel-svt1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                compose.onNodeWithTag("swedish-channel-svt1").assertIsFocused()
                compose.onNodeWithTag("top-TV").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                // ▼ from the TV tab goes straight to the bookmarked channel; the selector is one ▲ above.
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("swedish-channel-svt1").assertIsFocused(); true }.getOrDefault(false) }
                press(KeyEvent.KEYCODE_DPAD_UP)
                compose.onNodeWithTag("tv-category-GENERAL").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_UP)
                compose.onNodeWithTag("top-TV").assertIsFocused()
                // A focused different destination activates directly into its channels.
                compose.onNodeWithTag("top-HOME").performClick()
                compose.onNodeWithTag("top-HOME").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                compose.onNodeWithTag("top-HOME").assertIsSelected()
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                // Fresh entry uses available collection order; the exact in-page bookmark is tested above.
                val channelCard = SemanticsMatcher("logical channel card") {
                    it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("swedish-channel-") == true
                }
                try {
                    compose.waitUntil(5_000) { compose.onAllNodes(isFocused() and channelCard).fetchSemanticsNodes().size == 1 }
                } catch (error: Throwable) {
                    // The runner prints the end of the message: the focused node goes last.
                    val focused = runCatching { compose.onNode(isFocused()).printToString() }.getOrDefault("no focused node")
                    val cards = compose.onAllNodes(channelCard).fetchSemanticsNodes(atLeastOneRootRequired = false).size
                    throw AssertionError("Fresh TV entry did not reach a channel; channel cards=$cards\nFOCUSED: $focused", error)
                }
                compose.onNodeWithTag("top-TV").assertIsSelected()
                // Back from a channel is one press to the tab, like every other page.
                press(KeyEvent.KEYCODE_BACK)
                compose.onNodeWithTag("top-TV").assertIsFocused()
                // The selector itself still returns to the tab with Back.
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.waitUntil(5_000) { compose.onAllNodes(isFocused() and channelCard).fetchSemanticsNodes().size == 1 }
                press(KeyEvent.KEYCODE_DPAD_UP)
                compose.onNodeWithTag("tv-category-GENERAL").assertIsFocused()
                press(KeyEvent.KEYCODE_BACK)
                compose.onNodeWithTag("top-TV").assertIsFocused()
                nativeCapture("tv")
                compose.onNodeWithTag("top-PROFILE").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("header-epg-refresh").assertIsFocused(); true }.getOrDefault(false) }
                compose.onNodeWithTag("header-guide").performClick()
                compose.waitForIdle()
                compose.onNodeWithTag("top-TV").assertIsSelected()
                nativeCapture("guide")
                val livePreference = settings.liveView.first()
                settings.setLiveView(SettingsRepository.LiveView.GUIDE)
                compose.onNodeWithTag("top-HOME").performClick()
                compose.onNodeWithTag("top-TV").performClick()
                // The explicit EPG subview is remembered; LIVE's guide-first preference is also retained.
                compose.onNodeWithTag("header-guide").performClick()
                var nowLabel = ""
                scenario.onActivity { nowLabel = it.getString(R.string.content_epg_now_short) }
                compose.waitUntil(5_000) { compose.onAllNodesWithText(nowLabel).fetchSemanticsNodes().isNotEmpty() }
                assertEquals(SettingsRepository.LiveView.GUIDE, settings.liveView.first())
                settings.setLiveView(livePreference)
                compose.onNodeWithTag("top-TV").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                compose.waitForIdle()
                compose.onNodeWithTag("top-TV").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                compose.onNodeWithTag("top-SPORT").assertIsFocused()
                compose.onNodeWithTag("top-TV").assertIsSelected()
                // 0.24 one Sport: the tab is OwnTV's Sports page (Min TV's rows on top when there is data).
                // Down enters the page's content, Up returns to the tab; no network provider is enabled.
                // The tab is only focused here (TV is still selected): Down opens Sport and enters it.
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.waitUntil(5_000) { compose.onAllNodesWithTag("sport-scores").fetchSemanticsNodes().size == 1 }
                try {
                    compose.waitUntil(5_000) { compose.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("sport-scores"))).fetchSemanticsNodes().isNotEmpty() }
                } catch (error: Throwable) {
                    // The runner prints only the end of the message: the focused node goes last.
                    val focused = runCatching { compose.onNode(isFocused()).printToString() }.getOrDefault("no focused node")
                    throw AssertionError("Sport content not entered\nPAGE:\n" +
                        runCatching { compose.onNodeWithTag("sport-scores").printToString(maxDepth = 5) }.getOrDefault("").take(3_000) +
                        "\nFOCUSED: $focused", error)
                }
                compose.onNodeWithTag("top-SPORT").assertIsSelected()
                assertNavigationLevels(contextual = false)
                nativeCapture("sport-scores")
                compose.onAllNodesWithTag("sport-hub").assertCountEquals(0)
                compose.onAllNodesWithTag("sport-hero-explore").assertCountEquals(0)
                // Up passes the page's tabs (Resultat, Kalender …) and then reaches the top tab.
                fun sportTabFocused() = runCatching { compose.onNodeWithTag("top-SPORT").assertIsFocused(); true }.getOrDefault(false)
                repeat(4) { if (!sportTabFocused()) { press(KeyEvent.KEYCODE_DPAD_UP); compose.waitForIdle() } }
                compose.onNodeWithTag("top-SPORT").assertIsFocused()
                nativeCapture("sport")
                // Min TV 0.21: Film and Serier are top tabs of their own; no Film/Serier sub-navigation.
                compose.onNodeWithTag("top-MOVIES").performClick()
                compose.onNodeWithTag("sub-MOVIES").assertDoesNotExist()
                // The owner reviews every tab from these captures: Film with its scene and shelves too.
                nativeCapture("movies")
                compose.onNodeWithTag("top-SERIES").performClick()
                compose.onNodeWithTag("top-SERIES").assertIsSelected()
                compose.onNodeWithTag("sub-SERIES").assertDoesNotExist()
                compose.onNodeWithTag("top-HOME").performClick()
                compose.onNodeWithTag("top-HOME").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                compose.waitForIdle()
                compose.onNodeWithTag("top-HOME").assertIsFocused()
                for (destination in listOf("TV", "SPORT", "MOVIES", "SERIES")) {
                    press(KeyEvent.KEYCODE_DPAD_RIGHT)
                    compose.onNodeWithTag("top-$destination").assertIsFocused()
                    compose.onNodeWithTag("top-HOME").assertIsSelected()
                }
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.waitForIdle()
                compose.onNodeWithTag("top-SERIES").assertIsSelected()
                compose.onNodeWithTag("top-SERIES").assertIsNotFocused()
                // ▼ enters the tab's own rows directly (a title, Continue watching, or Search when empty).
                compose.waitUntil(5_000) { compose.onAllNodes(vodContentFocused).fetchSemanticsNodes().size == 1 }
                assertNavigationLevels(contextual = false)
                nativeCapture("series")
                press(KeyEvent.KEYCODE_DPAD_UP)
                compose.onNodeWithTag("top-SERIES").assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                compose.waitUntil(5_000) { compose.onAllNodes(vodContentFocused).fetchSemanticsNodes().size == 1 }
                press(KeyEvent.KEYCODE_BACK)
                compose.onNodeWithTag("top-SERIES").assertIsFocused()
                // OK on any top tab opens it and leaves focus on that tab, the same for every tab.
                for (destination in listOf("TV", "HOME", "SPORT", "MOVIES", "SERIES", "TV")) {
                    compose.onNodeWithTag("top-$destination").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                    press(KeyEvent.KEYCODE_DPAD_CENTER)
                    compose.waitForIdle()
                    compose.onNodeWithTag("top-$destination").assertIsSelected()
                    compose.onNodeWithTag("top-$destination").assertIsFocused()
                }
                compose.onNodeWithTag("top-PROFILE").performClick()
                compose.onNodeWithTag("sub-MORE").assertDoesNotExist()
                compose.onNodeWithTag("settings-section-PROFILE").assertIsDisplayed()
                assertNavigationLevels(contextual = true)
                compose.onNodeWithTag("settings-section-PROFILE").performClick()
                // Min TV 0.21: Update is Profil's first row; the Library & history page is gone (Favourites and
                // Recently watched are Film/Serier rows) and its system pages are ordinary rows in Sport & system.
                compose.onNodeWithTag("settings-row-check_updates").assertIsDisplayed()
                compose.onNodeWithTag("settings-library-history").assertDoesNotExist()
                nativeCapture("profile")
                compose.onNodeWithTag("settings-section-SYSTEM").performClick()
                for (page in listOf("BACKUP", "LOCAL_SYNC", "ERROR_LOG", "ABOUT")) {
                    compose.onNodeWithTag("settings-row-tab_$page").performScrollTo().assertIsDisplayed()
                }
                compose.onNodeWithTag("settings-row-tab_ABOUT").performScrollTo().performClick()
                compose.onNodeWithTag("settings-categories").assertDoesNotExist()
                press(KeyEvent.KEYCODE_BACK)
                compose.waitUntil(5_000) { compose.onAllNodesWithTag("settings-categories").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("top-PROFILE").performClick()
                compose.onNodeWithTag("settings-section-PROFILE").performClick()
                compose.onNodeWithTag("settings-downloads").performScrollTo().performClick()
                compose.onNodeWithTag("top-PROFILE").assertIsSelected()
                nativeCapture("downloads")
                var recordingsLabel = ""
                scenario.onActivity { recordingsLabel = it.getString(R.string.recording_title) }
                compose.onNode(hasText(recordingsLabel) and hasClickAction()).performClick()
                nativeCapture("recordings")
                compose.onNodeWithTag("top-PROFILE").performClick()
                compose.onNodeWithTag("settings-section-PROFILE").assertIsDisplayed()
                assertNavigationLevels(contextual = true)
                nativeCapture("settings")
                // Management replaces the settings selector, never stacks another menu on it.
                compose.onNodeWithTag("settings-section-SOURCES").performClick()
                var collectionLabel = ""
                var libraryLabel = ""
                scenario.onActivity {
                    collectionLabel = it.getString(R.string.mintv_collection_settings)
                    libraryLabel = it.getString(R.string.mintv_full_library)
                }
                compose.onNode(hasText(collectionLabel) and hasClickAction()).performScrollTo().performClick()
                compose.onNodeWithTag("settings-categories").assertDoesNotExist()
                assertNavigationLevels(contextual = true)
                compose.onNodeWithTag("tv-category-GENERAL").assertExists()
                // Return from the editor to the same settings group without modifying choices.
                compose.onNodeWithTag("tv-category-GENERAL").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                press(KeyEvent.KEYCODE_BACK)
                compose.onNodeWithTag("settings-categories").assertExists()
                compose.onNode(hasText(libraryLabel) and hasClickAction()).performScrollTo().performClick()
                compose.onNodeWithTag("settings-categories").assertDoesNotExist()
                compose.onNodeWithTag("tv-category-GENERAL").assertDoesNotExist()
                press(KeyEvent.KEYCODE_BACK)
                compose.onNodeWithTag("settings-categories").assertExists()
                assertEquals(originalChoices, sourceStore.choices(7))
                compose.onNodeWithTag("top-PROFILE").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                press(KeyEvent.KEYCODE_BACK)
                compose.onNodeWithTag("top-HOME").assertIsSelected()
                compose.onNodeWithTag("top-HOME").assertIsFocused()
                compose.onNodeWithTag("top-HOME").performClick()
            }
            // The populated journey intentionally leaves Home on TV3. Recreation must restore
            // that card/scroll, rather than force the hero heading back onto the screen.
            if (premium) {
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("smart-channel-tv3").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("smart-channel-tv3").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("smart-channel-tv3").assertIsFocused().assertIsDisplayed(); true }.getOrDefault(false) }
            }
            val anchorBefore = if (premium) compose.onNodeWithTag("smart-channel-tv3").fetchSemanticsNode().positionInRoot else null
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.recreate()
            compose.waitUntil(15_000) {
                runCatching {
                    if (premium) compose.onNodeWithTag("smart-channel-tv3").assertIsFocused().assertIsDisplayed()
                    else compose.onNodeWithText(homeLabel).assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            compose.onNodeWithTag("top-HOME").assertIsSelected()
            if (premium) {
                val anchorAfter = compose.onNodeWithTag("smart-channel-tv3").fetchSemanticsNode().positionInRoot
                assertEquals(anchorBefore!!.x, anchorAfter.x, 2f)
                assertEquals(anchorBefore.y, anchorAfter.y, 2f)
            } else compose.onNodeWithText(homeLabel).assertIsDisplayed()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            // B5: a recreated activity still carries the launcher intent, but stays on the tab it had.
            if (premium) {
                compose.onNodeWithTag("top-TV").performClick()
                compose.onNodeWithTag("top-TV").assertIsSelected()
                scenario.recreate()
                compose.waitUntil(15_000) { runCatching { compose.onNodeWithTag("top-TV").assertIsSelected(); true }.getOrDefault(false) }
                compose.onNodeWithTag("top-HOME").assertIsNotSelected()
            }
        }
        assertEquals(profileName, db.profileDao().getById(7)!!.name)
        assertEquals(2, db.profileDao().getAllOnce().size)
        assertEquals(3, db.sourceDao().allLinks().size)
        assertNotNull(db.channelDao().getById(101300))
        assertNotNull(db.channelDao().getById(102300))
        assertTrue(db.favoriteDao().exists(7, MediaType.LIVE, 101001))
        assertTrue(db.historyDao().exists(8, MediaType.LIVE, 102001))
        assertEquals(SportPreferences(listOf("hockey:karlskoga", "football:degerfors-if"), hideScores = true), GlobalContext.get().get<SportsPreferences>().read(7))
        assertEquals(60, settings.epgOffsetMinutes.first())
        assertEquals(selectedProfile, settings.activeProfileId.first())
        assertTrue(app.getSharedPreferences("mintv-home-sections", Context.MODE_PRIVATE).getString("profile:7", "")!!.contains("MOVIES"))
    }

    /**
     * Remote only: no performClick and no RequestFocus. Every main tab is entered with ▼, browsed a few
     * steps, and left again with ▲ and Back. After every key exactly one control must hold focus, and the
     * selected tab may only change where the key is meant to change it. The trace (key → focused control)
     * is printed to the instrumentation output, so a failure says where focus went.
     */
    @Test fun remoteOnlyJourneyKeepsFocusOnEveryMainTab(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
            val trace = StringBuilder()
            val tabs = listOf("HOME", "TV", "SPORT", "MOVIES", "SERIES", "PROFILE")
            fun tagOf(node: androidx.compose.ui.semantics.SemanticsNode?): String {
                var current = node
                while (current != null) {
                    current.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.let { return it }
                    current = current.parent
                }
                return "?"
            }
            fun focused(): List<androidx.compose.ui.semantics.SemanticsNode> =
                compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
            fun describe(): String = focused().joinToString { node ->
                // The merged node carries the control's visible label for untagged rows.
                val merged = compose.onAllNodes(isFocused()).fetchSemanticsNodes(atLeastOneRootRequired = false)
                    .firstOrNull { it.boundsInRoot == node.boundsInRoot }
                val text = (merged ?: node).config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString()?.take(30)
                "${tagOf(node)}${text?.let { " '$it'" }.orEmpty()}"
            }.ifEmpty { "INGEN FOKUS" }
            fun selectedTab(): String? = tabs.firstOrNull { tab ->
                compose.onAllNodes(hasTestTag("top-$tab") and isSelected()).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            fun fail(message: String): Nothing {
                // The runner prints the end of the message: the trace goes last.
                throw AssertionError("$message\nFOKUS NU: ${describe()}\nSPÅR:\n$trace")
            }
            fun inHeader(tab: String) = runCatching { compose.onNodeWithTag("top-$tab").assertIsFocused(); true }.getOrDefault(false)
            fun press(code: Int, expectTab: String?) {
                compose.waitForIdle()
                instrumentation.sendKeyDownUpSync(code)
                compose.waitForIdle()
                // Asynchronous page entry has a bounded number of frames to attach focus.
                runCatching { compose.waitUntil(3_000) { focused().size == 1 } }
                val name = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
                trace.append("$name → ${describe()} [vald: ${selectedTab()}]\n")
                if (focused().size != 1) fail("Fokus tappades efter $name")
                if (expectTab != null && selectedTab() != expectTab) fail("Fel flik vald efter $name: ${selectedTab()}, väntade $expectTab")
            }
            fun headerTo(tab: String, selected: String) {
                val from = tabs.indexOfFirst { inHeader(it) }
                if (from < 0) fail("Inte i toppraden före $tab")
                val to = tabs.indexOf(tab)
                repeat(kotlin.math.abs(to - from)) { press(if (to > from) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT, selected) }
                if (!inHeader(tab)) fail("Kom inte till fliken $tab med ◀/▶")
            }

            // 1. The top row: ▶ reaches every tab and the utilities without opening a page; Back returns.
            headerTo("PROFILE", "HOME")
            press(KeyEvent.KEYCODE_DPAD_RIGHT, "HOME")
            if (inHeader("PROFILE")) fail("▶ från Profil når inte verktygsknapparna")
            press(KeyEvent.KEYCODE_BACK, "HOME")
            if (!inHeader("HOME")) fail("Back från verktygsknapparna landar inte på den valda fliken")

            // 2. Each tab: ▼ enters, a few steps browse, ▲ climbs back to the same tab, Back is one level.
            for (tab in tabs) {
                trace.append("— $tab —\n")
                headerTo(tab, "HOME")
                press(KeyEvent.KEYCODE_DPAD_DOWN, tab)
                compose.waitUntil(5_000) { focused().singleOrNull()?.let { node ->
                    generateSequence(node) { it.parent }.none { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) == "navigation-global" }
                } == true }
                trace.append("in: ${describe()}\n")
                fun inMenu() = focused().singleOrNull()?.let { node -> generateSequence(node) { it.parent }
                    .any { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) == "settings-categories" } } == true
                if (tab == "PROFILE" && !inMenu()) fail("▼ in i Profil landar inte i kategorimenyn")
                // Before the channels have loaded, ▼ holds the selector and moves on to them when they arrive.
                if (tab == "TV" && runCatching { compose.waitUntil(5_000) { describe().startsWith("swedish-channel-") } }.isFailure)
                    fail("▼ från TV-fliken landar inte på en kanal")
                repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN, tab) }
                repeat(2) { press(KeyEvent.KEYCODE_DPAD_RIGHT, tab) }
                var ups = 0
                while (!inHeader(tab) && ups < 12) {
                    press(KeyEvent.KEYCODE_DPAD_UP, tab); ups++
                    if (tabs.any { it != tab && inHeader(it) }) fail("▲ från $tab landade på fel flik")
                }
                if (!inHeader(tab)) fail("▲ når aldrig tillbaka till fliken $tab")
                trace.append("$tab: ▲ ×$ups till fliken\n")
                press(KeyEvent.KEYCODE_DPAD_DOWN, tab)
                if (tab == "PROFILE" && !inMenu()) fail("▼ in i Profil igen landar inte i kategorimenyn")
                repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN, tab) }
                var backs = 0
                while (!inHeader(tab) && backs < 3) { press(KeyEvent.KEYCODE_BACK, tab); backs++ }
                if (!inHeader(tab)) fail("Back når inte fliken $tab på tre tryck")
                trace.append("$tab: Back ×$backs till fliken\n")
                if (backs > 1) fail("Tillbaka från $tab kräver $backs tryck till fliken, ska vara ett")
                if (tab != "HOME") {
                    press(KeyEvent.KEYCODE_BACK, "HOME")
                    if (!inHeader("HOME")) fail("Back från fliken $tab går inte till Hem")
                }
            }

            fun inside(tag: String) = focused().singleOrNull()?.let { node -> generateSequence(node) { it.parent }
                .any { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) == tag } } == true
            fun await(what: String, condition: () -> Boolean) {
                if (runCatching { compose.waitUntil(5_000, condition) }.isFailure) fail("Väntade förgäves: $what")
            }
            fun focusedTag() = focused().singleOrNull()?.let { node -> generateSequence(node) { it.parent }
                .firstNotNullOfOrNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) } }

            // 2a. Kvällens kanal in the TV selector (QA): OK opens it, ▼ enters it, Back is one press to the
            // tab, and ▼ from the tab goes back into it rather than the hidden channel grid.
            trace.append("— KVÄLLENS KANAL —\n")
            headerTo("TV", "HOME")
            press(KeyEvent.KEYCODE_DPAD_DOWN, "TV")
            await("▼ från TV-fliken till en kanal") { describe().startsWith("swedish-channel-") }
            press(KeyEvent.KEYCODE_DPAD_UP, "TV")
            var hops = 0
            while (focusedTag() != "tv-category-EVENING" && hops < 4) { press(KeyEvent.KEYCODE_DPAD_RIGHT, "TV"); hops++ }
            if (focusedTag() == "tv-category-EVENING") {
                press(KeyEvent.KEYCODE_DPAD_CENTER, "TV")
                await("Kvällens kanal visas") { compose.onAllNodesWithTag("evening-channels").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
                val tiles = SemanticsMatcher("evening tile") {
                    it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("evening-channel-") == true
                }
                val hasTiles = compose.onAllNodes(tiles).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
                trace.append("Kvällens kanal: ${if (hasTiles) "kanaler" else "tom"}\n")
                press(KeyEvent.KEYCODE_DPAD_DOWN, "TV")
                // An empty evening has nothing to enter: focus stays on its selector.
                if (hasTiles) await("▼ in i Kvällens kanal") { inside("evening-channels") }
                else await("tom Kvällens kanal behåller väljaren") { focusedTag() == "tv-category-EVENING" }
                if (hasTiles) {
                    press(KeyEvent.KEYCODE_DPAD_RIGHT, "TV")
                    press(KeyEvent.KEYCODE_BACK, "TV")
                    if (!inHeader("TV")) fail("Tillbaka från Kvällens kanal landar inte på TV-fliken")
                    press(KeyEvent.KEYCODE_DPAD_DOWN, "TV")
                    await("▼ från TV-fliken tillbaka in i Kvällens kanal") { inside("evening-channels") }
                    // Leave the selector on Svenska kanaler again for the rest of the journey.
                    press(KeyEvent.KEYCODE_DPAD_UP, "TV")
                }
                hops = 0
                while (focusedTag() != "tv-category-GENERAL" && hops < 4) { press(KeyEvent.KEYCODE_DPAD_LEFT, "TV"); hops++ }
                press(KeyEvent.KEYCODE_DPAD_CENTER, "TV")
            } else trace.append("Kvällens kanal saknas i väljaren (inte QA-bygge)\n")
            repeat(2) { if (!inHeader("TV")) press(KeyEvent.KEYCODE_BACK, "TV") }
            if (!inHeader("TV")) fail("Tillbaka från väljaren landar inte på TV-fliken")
            press(KeyEvent.KEYCODE_BACK, "HOME")
            if (!inHeader("HOME")) fail("Tillbaka från TV-fliken går inte till Hem")

            // 2b. The guide from the top row's utility: OK opens it, ▼ enters it, Back is one press to the tab.
            trace.append("— GUIDE —\n")
            headerTo("PROFILE", "HOME")
            repeat(2) { press(KeyEvent.KEYCODE_DPAD_RIGHT, "HOME") }
            if (focusedTag() != "header-guide") fail("▶▶ från Profil når inte Guide-knappen")
            press(KeyEvent.KEYCODE_DPAD_CENTER, "TV")
            press(KeyEvent.KEYCODE_DPAD_DOWN, "TV")
            await("▼ in i guiden") { focused().singleOrNull() != null && !inside("navigation-global") }
            trace.append("in: ${describe()}\n")
            press(KeyEvent.KEYCODE_DPAD_DOWN, "TV")
            press(KeyEvent.KEYCODE_DPAD_RIGHT, "TV")
            press(KeyEvent.KEYCODE_DPAD_LEFT, "TV")
            // ▶ in the guide enters the programme cells; the first Back leaves them for the channel column
            // (the guide's own level, kept), the next one reaches the tab.
            var guideBacks = 0
            while (!inHeader("TV") && guideBacks < 2) { press(KeyEvent.KEYCODE_BACK, "TV"); guideBacks++ }
            if (!inHeader("TV")) fail("Tillbaka från guiden landar inte på TV-fliken på två tryck")
            trace.append("GUIDE: Back ×$guideBacks till fliken\n")
            press(KeyEvent.KEYCODE_BACK, "HOME")
            if (!inHeader("HOME")) fail("Tillbaka från TV-fliken går inte till Hem")

            // 2b'. Search from the top row: OK opens it without taking focus, ▼ enters the field, Back leaves.
            trace.append("— SÖK —\n")
            headerTo("PROFILE", "HOME")
            repeat(3) { press(KeyEvent.KEYCODE_DPAD_RIGHT, "HOME") }
            if (focusedTag() != "header-search") fail("▶▶▶ från Profil når inte Sök-knappen")
            press(KeyEvent.KEYCODE_DPAD_CENTER, null)
            if (focusedTag() != "header-search") fail("OK på Sök tog fokus från knappen")
            press(KeyEvent.KEYCODE_DPAD_DOWN, null)
            await("▼ in i Sök landar i sökfältet") { focusedTag() == "search-field" }
            press(KeyEvent.KEYCODE_DPAD_DOWN, null)
            var searchBacks = 0
            while (tabs.none { inHeader(it) } && searchBacks < 2) { press(KeyEvent.KEYCODE_BACK, null); searchBacks++ }
            if (tabs.none { inHeader(it) }) fail("Tillbaka från Sök når inte toppraden på två tryck")
            trace.append("SÖK: Back ×$searchBacks till toppraden\n")
            repeat(2) { if (!inHeader("HOME")) press(KeyEvent.KEYCODE_BACK, null) }
            if (!inHeader("HOME")) fail("Tillbaka från Sök går inte till Hem")

            // 2c. A settings page: OK opens it from its row, Back returns to that row, then the menu, the tab.
            trace.append("— INSTÄLLNINGSSIDA —\n")
            headerTo("PROFILE", "HOME")
            press(KeyEvent.KEYCODE_DPAD_DOWN, "PROFILE")
            await("▼ in i Profil-menyn") { inside("settings-categories") }
            var steps = 0
            while (focusedTag() != "settings-section-SYSTEM" && steps < 8) { press(KeyEvent.KEYCODE_DPAD_DOWN, "PROFILE"); steps++ }
            if (focusedTag() != "settings-section-SYSTEM") fail("Når inte kategorin Sport & system med ▼")
            press(KeyEvent.KEYCODE_DPAD_RIGHT, "PROFILE")
            if (inside("settings-categories")) fail("▶ från kategorin går inte till raderna")
            steps = 0
            while (focusedTag() != "settings-row-tab_ABOUT" && steps < 30) { press(KeyEvent.KEYCODE_DPAD_DOWN, "PROFILE"); steps++ }
            if (focusedTag() != "settings-row-tab_ABOUT") fail("Når inte raden Om appen med ▼")
            press(KeyEvent.KEYCODE_DPAD_CENTER, "PROFILE")
            await("sidan Om appen öppnas") { compose.onAllNodesWithTag("settings-categories").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
            trace.append("sida: ${describe()}\n")
            press(KeyEvent.KEYCODE_DPAD_DOWN, "PROFILE")
            press(KeyEvent.KEYCODE_BACK, "PROFILE")
            await("Tillbaka landar på raden Om appen") { focusedTag() == "settings-row-tab_ABOUT" }
            press(KeyEvent.KEYCODE_BACK, "PROFILE")
            if (focusedTag() != "settings-section-SYSTEM") fail("Tillbaka från raderna landar inte på kategorin")
            press(KeyEvent.KEYCODE_BACK, "PROFILE")
            if (!inHeader("PROFILE")) fail("Tillbaka från kategorin landar inte på Profil-fliken")
            press(KeyEvent.KEYCODE_BACK, "HOME")
            if (!inHeader("HOME")) fail("Tillbaka från Profil går inte till Hem")

            // 3. Back on Home asks before leaving; Back again closes the question and keeps the Home tab.
            var exitLabel = ""
            scenario.onActivity { exitLabel = it.getString(R.string.content_exit_owntv) }
            // The question is its own window, which holds focus beside the shell's: raw keys, no invariant.
            compose.waitForIdle(); instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitUntil(5_000) { compose.onAllNodesWithText(exitLabel).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            compose.waitForIdle(); instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitUntil(5_000) { compose.onAllNodesWithText(exitLabel).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
            if (!inHeader("HOME")) fail("Efter att avslutafrågan stängts står fokus inte på Hem")
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            val status = android.os.Bundle().apply { putString("stream", "\nFJÄRRKONTROLLSPÅR\n$trace") }
            instrumentation.sendStatus(0, status)
        }
    }

    /**
     * Roadmap E8b: TV Guide → a programme that is not the one the guide opened on → Info opens its page →
     * Back lands on the same cell: the same channel row, the same programme under the cursor, and live
     * remote focus. Premium fixture (two synthetic programmes per channel, +60 min offset), real shell.
     */
    /**
     * E8b part 2: Sport → a match → Back lands on the same match card, with live focus. The sports feed is
     * a local stand-in (no network): one followed league with three matches tonight.
     */
    @Test fun sportMatchBackLandsOnTheSameCard(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        // Min TV's Sport tab shows only the owner's sports (hockey, golf, darts, cross-country skiing), so the
        // followed league has to be one of them; football is left out there since beta 9.
        val league = tv.own.owntv.core.sports.SportsCatalog.leagues.first { it.sport == tv.own.owntv.core.sports.model.Sport.HOCKEY }
        val start = System.currentTimeMillis() + 3 * 60 * 60 * 1000L
        fun match(n: Int) = tv.own.owntv.core.sports.model.Match(id = "e8b-$n", sport = league.sport, feed = league.slug,
            leagueSlug = league.slug, leagueName = league.name, startMs = start + n * 60 * 60 * 1000L,
            state = tv.own.owntv.core.sports.model.MatchState.PRE, statusText = "", title = "Lag $n – Lag ${n + 10}")
        val matches = (1..3).map(::match)
        val feed = object : tv.own.owntv.core.sports.SportsSource {
            override suspend fun scoreboard(league: tv.own.owntv.core.sports.model.League, day: java.time.LocalDate?) =
                matches.filter { it.leagueSlug == league.slug }
            override suspend fun summary(match: tv.own.owntv.core.sports.model.Match) =
                tv.own.owntv.core.sports.model.MatchSummary(match, emptyList(), emptyList(), emptyList())
            override suspend fun standings(league: tv.own.owntv.core.sports.model.League) =
                tv.own.owntv.core.sports.model.StandingsTable(league.key, emptyList())
            override suspend fun teams(league: tv.own.owntv.core.sports.model.League) = emptyList<tv.own.owntv.core.sports.model.Team>()
            override suspend fun month(league: tv.own.owntv.core.sports.model.League, month: java.time.YearMonth) =
                tv.own.owntv.core.sports.MonthBoard(matches.filter { it.leagueSlug == league.slug }, null)
            override suspend fun rankings(league: tv.own.owntv.core.sports.model.League) =
                tv.own.owntv.core.sports.model.Ranking(league.key, emptyList())
            override suspend fun teamSchedule(league: tv.own.owntv.core.sports.model.League, teamId: String, fixtures: Boolean) =
                emptyList<tv.own.owntv.core.sports.model.Match>()
        }
        // Lazy in Core (nothing builds it before a sports screen asks), so the stand-in is in place in time.
        GlobalContext.get().loadModules(listOf(org.koin.dsl.module { single<tv.own.owntv.core.sports.SportsSource> { feed } }), allowOverride = true)
        GlobalContext.get().get<tv.own.owntv.core.settings.SettingsRepository>().updateSportsConfig(7) { it.copy(leagues = listOf(league.key), allSports = false) }
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use {
            compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
            val tagKey = androidx.compose.ui.semantics.SemanticsProperties.TestTag
            fun tagOf(node: androidx.compose.ui.semantics.SemanticsNode): String? =
                generateSequence(node) { it.parent }.firstNotNullOfOrNull { it.config.getOrNull(tagKey) }
            fun focusedTags(): List<String> = compose.onAllNodes(isFocused(), useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).mapNotNull(::tagOf)
            fun focusedCard(): String? = focusedTags().firstOrNull { it.startsWith("sport-match-") && it != "sport-match-page" }
            fun press(code: Int) { compose.waitForIdle(); instrumentation.sendKeyDownUpSync(code); compose.waitForIdle() }
            fun fail(message: String): Nothing = throw AssertionError(message)
            fun page(): String = runCatching { compose.onNodeWithTag("sport-scores").printToString(maxDepth = 6) }.getOrDefault("").take(3_000)
            // ▶ along the top row to Sport (a focused tab is only focused; ▼ opens and enters it), as the remote does.
            var hops = 0
            while ("top-SPORT" !in focusedTags() && hops < 10) { press(KeyEvent.KEYCODE_DPAD_RIGHT); hops++ }
            if ("top-SPORT" !in focusedTags()) fail("▶ från Hem når inte Sport-fliken\nFOCUS: ${focusedTags()}")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            compose.waitUntil(20_000) { compose.onAllNodes(hasTestTag("sport-match-${matches[0].key}") or hasTestTag("sport-match-${matches[1].key}"))
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            // Down into the page until a match card has focus (the Min TV rows and the tabs come first).
            repeat(8) { if (focusedCard() == null) { press(KeyEvent.KEYCODE_DPAD_DOWN); runCatching { compose.waitUntil(1_000) { focusedCard() != null } } } }
            val first = focusedCard() ?: fail("No match card took focus\nFOCUS: ${focusedTags()}\nPAGE:\n${page()}")
            // Another card than the one focus entered on, so landing back on the first would not pass.
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            if (focusedCard() == null) press(KeyEvent.KEYCODE_DPAD_LEFT) // the row ended: back to the card
            val chosen = focusedCard() ?: fail("Fokus lämnade matchkorten\nFOCUS: ${focusedTags()}\nPAGE:\n${page()}")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            if (runCatching { compose.waitUntil(10_000) { compose.onAllNodesWithTag("sport-match-page").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() } }.isFailure)
                fail("OK på $chosen öppnar ingen matchsida\nFOCUS: ${focusedTags()}\nPAGE:\n${page()}")
            press(KeyEvent.KEYCODE_BACK)
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("sport-match-page").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
            runCatching { compose.waitUntil(5_000) { focusedCard() == chosen } }
            assertEquals("Tillbaka från matchen landar på samma kort\nFOCUS: ${focusedTags()}\nPAGE:\n${page()}", chosen, focusedCard())
            // Focus is alive: it moves, and comes back.
            press(KeyEvent.KEYCODE_DPAD_UP); compose.waitForIdle()
            assertTrue("▲ efter Tillbaka gör ingenting", focusedCard() != chosen)
        }
    }

    @Test fun guideProgrammeBackLandsOnTheSameCell(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use {
            compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
            val trace = StringBuilder()
            val tagKey = androidx.compose.ui.semantics.SemanticsProperties.TestTag
            fun tagOf(node: androidx.compose.ui.semantics.SemanticsNode): String? =
                generateSequence(node) { it.parent }.firstNotNullOfOrNull { it.config.getOrNull(tagKey) }
            // While the programme page (its own dialog window) is open, both windows report a focused node.
            fun focusedTags(): List<String> = compose.onAllNodes(isFocused(), useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).mapNotNull(::tagOf)
            fun focusedRow(): String? = focusedTags().firstOrNull { it.startsWith("guide-row-") }
            // The title in the block above the grid: the programme under the focused row's cursor.
            fun shownTitle(): String? = compose.onAllNodes(hasAnyAncestor(hasTestTag("guide-programme")), useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { t -> t.text } }
                .firstOrNull { it.startsWith("Syntet") }
            fun pageOpen() = compose.onAllNodesWithTag("guide-programme-page").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            fun fail(message: String): Nothing =
                throw AssertionError("$message\nFOKUS NU: ${focusedTags()} · titel: ${shownTitle()}\nSPÅR:\n$trace")
            fun press(code: Int) {
                compose.waitForIdle()
                instrumentation.sendKeyDownUpSync(code)
                compose.waitForIdle()
                trace.append("${KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")} → ${focusedTags()} · ${shownTitle()}\n")
            }
            fun await(what: String, timeout: Long = 5_000, condition: () -> Boolean) {
                if (runCatching { compose.waitUntil(timeout, condition) }.isFailure) fail("Väntade förgäves: $what")
            }
            fun within(timeout: Long, condition: () -> Boolean) = runCatching { compose.waitUntil(timeout, condition) }.isSuccess

            // The top row's Guide button, as in remoteOnlyJourneyKeepsFocusOnEveryMainTab: ▶ past the tabs.
            var hops = 0
            while (focusedTags().singleOrNull() != "header-guide" && hops < 10) { press(KeyEvent.KEYCODE_DPAD_RIGHT); hops++ }
            if (focusedTags().singleOrNull() != "header-guide") fail("▶ från Hem når inte Guide-knappen")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            await("guidens rader", 15_000) {
                compose.onAllNodes(SemanticsMatcher("guide row") { it.config.getOrNull(tagKey)?.startsWith("guide-row-") == true })
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            var downs = 0
            while (focusedRow() == null && downs < 4) { press(KeyEvent.KEYCODE_DPAD_DOWN); downs++; within(2_000) { focusedRow() != null } }
            if (focusedRow() == null) fail("▼ från Guide-knappen når inte guidens rader")

            // The first row with the synthetic programmes, from the row the guide opened on (it may restore
            // focus to the channel played last, which can be the list's last row; rows step asynchronously).
            var steps = 0
            while (!within(3_000) { shownTitle() != null } && steps < 15) {
                val from = focusedRow()
                press(KeyEvent.KEYCODE_DPAD_DOWN); steps++
                await("▼ flyttar till nästa kanalrad") { focusedRow().let { it != null && it != from } }
            }
            val row = focusedRow() ?: fail("Ingen rad i fokus")
            val opening = shownTitle() ?: fail("Ingen kanal med syntetiska program bland de ${steps + 1} första raderna")

            // ▶ enters the programme cells at the guide's own time; one more step reaches another programme,
            // the next one, or the previous one when the one on now is the row's last.
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            if (!within(2_000) { shownTitle().let { it != null && it != opening } }) {
                repeat(2) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
                await("en annan programcell än den guiden öppnade på") { shownTitle().let { it != null && it != opening } }
            }
            val title = shownTitle()!!
            if (focusedRow() != row) fail("◀/▶ i programcellerna bytte kanalrad")
            trace.append("cell: $row · $title (öppnade på $opening)\n")

            // Info opens the programme's page, on that programme.
            press(KeyEvent.KEYCODE_INFO)
            await("programsidan öppnas") { pageOpen() }
            await("programsidan tar fjärrkontrollen") { "guide-programme-page" in focusedTags() }
            // The day's programmes are read after the page opens (placeholders first).
            await("programsidan visar $title") {
                compose.onAllNodes(hasAnyAncestor(hasTestTag("guide-programme-page")) and hasText(title), useUnmergedTree = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }

            // Back closes it and lands on the same cell: same channel row, same programme under the cursor.
            press(KeyEvent.KEYCODE_BACK)
            await("programsidan stängs") { !pageOpen() }
            await("Tillbaka landar på samma kanalrad $row") { focusedTags() == listOf(row) }
            await("Tillbaka behåller programmet $title") { shownTitle() == title }
            trace.append("tillbaka: ${focusedTags()} · ${shownTitle()}\n")

            // The restored focus is live remote focus: ▼ leaves the row and ▲ comes back to it (on the list's
            // last row, ▲ leaves and ▼ comes back).
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            if (within(2_000) { focusedRow().let { it != null && it != row } }) {
                press(KeyEvent.KEYCODE_DPAD_UP)
                await("▲ tillbaka till $row") { focusedRow() == row }
            } else {
                press(KeyEvent.KEYCODE_DPAD_UP)
                await("▲ efter Tillbaka flyttar till raden ovanför") { focusedRow().let { it != null && it != row } }
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                await("▼ tillbaka till $row") { focusedRow() == row }
            }
            val status = android.os.Bundle().apply { putString("stream", "\nGUIDE TILLBAKA\n$trace") }
            instrumentation.sendStatus(0, status)
        }
    }

    /**
     * F10 by remote only: a followed show that is in tonight's guide gets "21:00 på SVT2" and "Påminn mig" on
     * its page. Both are reached with ◀▶ from wherever the page puts focus, OK on the reminder keeps focus
     * there, Back returns to the card that opened the page, and the airing button leads to the TV tab.
     * Buttons are found by their tags and focus by stepping, never by position, so a new layout keeps the test.
     * Runs last in the production script: it adds a favourite and a guide row the other cases do not expect.
     */
    @Test fun remoteOnlySeriesPageReachesTonightsAiring(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val now = System.currentTimeMillis()
        db.favoriteDao().add(FavoriteEntity(profileId = 7, mediaType = MediaType.SERIES, itemId = 6001))
        // Only a favourite: a started show is left out of "On TV tonight" and Mine, so its only card would be
        // Continue watching.
        db.progressDao().clear(7, MediaType.EPISODE, 6002)
        // After "Syntetiskt nästa program 2" on the same channel; the fixture's +60 min offset makes it later still.
        db.epgDao().upsertProgrammes(listOf(EpgProgrammeEntity(sourceId = 101, epgChannelId = "missing-guide-2",
            startMs = now + 45 * 60_000, stopMs = now + 105 * 60_000, title = "Syntetisk serie")))
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use { _ ->
            compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
            val trace = StringBuilder()
            val tabs = listOf("HOME", "TV", "SPORT", "MOVIES", "SERIES", "PROFILE")
            fun focused() = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
            fun focusedTag(): String {
                var node = focused().singleOrNull()
                while (node != null) {
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.let { return it }
                    node = node.parent
                }
                return "?"
            }
            fun focusedText(): String = compose.onAllNodes(isFocused()).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .joinToString { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString().orEmpty() }
            fun selectedTab(): String? = tabs.firstOrNull { tab ->
                compose.onAllNodes(hasTestTag("top-$tab") and isSelected()).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            fun fail(message: String): Nothing =
                throw AssertionError("$message\nFOKUS NU: ${focusedTag()} '${focusedText().take(40)}'\nSPÅR:\n$trace")
            fun press(code: Int) {
                compose.waitForIdle()
                instrumentation.sendKeyDownUpSync(code)
                compose.waitForIdle()
                runCatching { compose.waitUntil(3_000) { focused().size == 1 } }
                val name = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
                trace.append("$name → ${focusedTag()} '${focusedText().take(40)}' [vald: ${selectedTab()}]\n")
                if (focused().size != 1) fail("Fokus tappades efter $name")
            }
            fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            fun showCard() = focusedTag().startsWith("vod-") && !focusedTag().startsWith("vod-resume") && "Syntetisk serie" in focusedText()
            /**
             * Steps ▶ and then ◀ along the focused row until [tag] has focus; if it is not there, ▲ to the row
             * above and again. The page may open on an episode, under its buttons.
             */
            fun stepTo(tag: String) {
                repeat(4) {
                    repeat(6) { if (focusedTag() == tag) return; press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                    repeat(10) { if (focusedTag() == tag) return; press(KeyEvent.KEYCODE_DPAD_LEFT) }
                    if (focusedTag() == tag) return
                    press(KeyEvent.KEYCODE_DPAD_UP)
                    if (selectedTab() != "SERIES" || focusedTag().startsWith("top-")) fail("▲ lämnade seriesidan innan $tag nåddes")
                }
                if (focusedTag() != tag) fail("$tag går inte att nå med ◀▶▲ från sidans första fokus")
            }
            fun openShow() {
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                runCatching { compose.waitUntil(10_000) { exists("series-onair") } }
                    .onFailure { fail("Seriesidan visar ingen tablåknapp fast serien går ikväll") }
                compose.waitForIdle()
                trace.append("seriesidan: ${focusedTag()} '${focusedText().take(40)}'\n")
            }

            // 1. Header to Serier, ▼ in, and ▼ until the show's own card (not Continue watching) has focus.
            repeat(tabs.indexOf("SERIES")) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
            if (focusedTag() != "top-SERIES") fail("Toppraden nådde inte Serier")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            if (selectedTab() != "SERIES") fail("▼ öppnade inte Serier")
            runCatching { compose.waitUntil(15_000) { compose.onAllNodes(hasText("Syntetisk serie", substring = true))
                .fetchSemanticsNodes(atLeastOneRootRequired = false).size >= 2 } }
            repeat(5) { if (!showCard()) press(KeyEvent.KEYCODE_DPAD_DOWN) }
            if (!showCard()) fail("Seriens kort i Serier nås inte med ▼")
            val card = focusedTag()

            // 2. The airing and its reminder are buttons on the page; OK on the reminder toggles it in place.
            openShow()
            stepTo("series-onair")
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            if (focusedTag() != "series-onair-remind") fail("▶ från tablåknappen når inte Påminn mig")
            val before = focusedText()
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            runCatching { compose.waitUntil(5_000) { focusedText() != before } }
            if (focusedTag() != "series-onair-remind" || focusedText() == before) fail("OK på Påminn mig ändrade inget eller tappade fokus")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            runCatching { compose.waitUntil(5_000) { focusedText() == before } }
            if (focusedTag() != "series-onair-remind") fail("Andra OK på Påminn mig tappade fokus")

            // 3. Back closes the page in one press, onto the card that opened it.
            press(KeyEvent.KEYCODE_BACK)
            runCatching { compose.waitUntil(3_000) { focusedTag() == card } }
            if (focusedTag() != card || selectedTab() != "SERIES") fail("Tillbaka från seriesidan landar inte på kortet $card")

            // 4. The airing button goes to the TV tab; Back from there reaches the tab row.
            openShow()
            stepTo("series-onair")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            runCatching { compose.waitUntil(5_000) { selectedTab() == "TV" && focused().size == 1 } }
            trace.append("efter tablåknappen: ${focusedTag()} '${focusedText().take(40)}' [vald: ${selectedTab()}]\n")
            if (selectedTab() != "TV") fail("Tablåknappen öppnade inte TV-fliken")
            runCatching { compose.waitUntil(5_000) { focusedTag().startsWith("swedish-channel-") } }
            if (!focusedTag().startsWith("swedish-channel-")) fail("Tablåknappen lämnade inte fokus på kanalen i TV-fliken")
            var backs = 0
            while (focusedTag() != "top-TV" && backs < 2) { press(KeyEvent.KEYCODE_BACK); backs++ }
            if (focusedTag() != "top-TV") fail("Tillbaka från kanalen når inte TV-fliken")
            val status = android.os.Bundle().apply { putString("stream", "\nFJÄRRKONTROLLSPÅR (serie i tablån)\n$trace") }
            instrumentation.sendStatus(0, status)
        }
    }

    /**
     * Fråga MinTV (F7b) by remote: a wish typed in Search ("bra filmer från 90-talet") puts its answer first,
     * under its own heading. Keyboard Search moves focus onto that answer, OK opens it in Film, and Back
     * returns to the same row in Search, then to the field, then out to the top row. Only the query itself is
     * typed (as on the TV keyboard); every other step is a key. Runs last: it adds a title to the catalogue.
     */
    @Test fun remoteOnlyAskMinTvAnswerOpensAndReturns(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        // No TMDB: the year and rating on the playlist row are enough for "good films from the 90s".
        db.movieDao().insertAll(listOf(MovieEntity(id = 5003, sourceId = 101, name = "Syntetisk nittiotalsfilm",
            streamUrl = "http://127.0.0.1:9/movie/3", year = 1994, rating = 8.2)))
        val answer = "search-row-m5003"
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
            val trace = StringBuilder()
            fun focused() = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
            // The film page is a dialog, its own window: the list behind it keeps its focused node, so two are
            // focused then. The dialog's comes last.
            fun focusedTag(): String {
                var node = focused().lastOrNull()
                while (node != null) {
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.let { return it }
                    node = node.parent
                }
                return "?"
            }
            fun selected(tab: String) = compose.onAllNodes(hasTestTag("top-$tab") and isSelected())
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            fun fail(message: String): Nothing = throw AssertionError("$message\nFOKUS NU: ${focusedTag()}\nSPÅR:\n$trace")
            fun press(code: Int) {
                compose.waitForIdle()
                instrumentation.sendKeyDownUpSync(code)
                compose.waitForIdle()
                runCatching { compose.waitUntil(3_000) { focused().isNotEmpty() } }
                trace.append("${KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")} → ${focusedTag()}\n")
                if (focused().isEmpty()) fail("Fokus tappades")
            }

            // 1. The top row's Search button, then ▼ to the field.
            repeat(10) { if (focusedTag() != "header-search") press(KeyEvent.KEYCODE_DPAD_RIGHT) }
            if (focusedTag() != "header-search") fail("Sökknappen i toppraden nås inte med ▶")
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            if (focusedTag() != "search-field") fail("▼ från Sök når inte sökfältet")

            // 2. The wish is typed; its answer leads under the Fråga MinTV heading.
            val field = compose.onNode(hasSetTextAction() and (hasTestTag("search-field") or hasAnyAncestor(hasTestTag("search-field"))))
            field.performTextInput("bra filmer från 90-talet")
            runCatching { compose.waitUntil(10_000) { compose.onAllNodesWithTag(answer).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() } }
                .onFailure { fail("Fråga MinTV gav inget svar på \"bra filmer från 90-talet\"") }
            var heading = ""
            scenario.onActivity { heading = it.getString(R.string.mintv_ask_heading) }
            // Drawn as "FRÅGA MINTV · 1": the group headings are capitals with their count.
            if (compose.onAllNodesWithText(heading, substring = true, ignoreCase = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty())
                fail("Svaret står inte under rubriken $heading")
            field.performImeAction()
            runCatching { compose.waitUntil(3_000) { focusedTag() == answer } }
            trace.append("Sök på tangentbordet → ${focusedTag()}\n")
            if (focusedTag() != answer) fail("Sök på tangentbordet flyttar inte fokus till första svaret")

            // 3. OK opens the film in Film; Back comes back to the same answer.
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            runCatching { compose.waitUntil(5_000) { selected("MOVIES") } }
            if (!selected("MOVIES")) fail("OK på svaret öppnade inte Film")
            // The film's list takes focus (on the film, or its first title while it is looked for), never the top row.
            runCatching { compose.waitUntil(10_000) { focusedTag().let { it != "?" && !it.startsWith("top-") && !it.startsWith("header-") } || focused().singleOrNull()?.let { n -> generateSequence(n) { it.parent }.none { p -> p.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("top-") == true } } == true } }
            trace.append("Film öppnad → ${focusedTag()}\n")
            if (focusedTag().startsWith("top-") || focusedTag().startsWith("header-")) fail("Svaret öppnade Film men fokus ligger i toppraden")
            // The film may open on its page over the list (Back closes the page onto the film, then Back to
            // Search) or straight in the list: at most two presses either way.
            var filmBacks = 0
            while (focusedTag() != answer && filmBacks < 2) {
                press(KeyEvent.KEYCODE_BACK); filmBacks++
                runCatching { compose.waitUntil(5_000) { focusedTag() == answer } }
            }
            if (focusedTag() != answer) fail("Tillbaka från filmen landar inte på svaret i Sök")

            // 4. Back clears the wish onto the field. The wish is now a recent search: picking it with ▼ and OK
            //    lands on its answer again, never on the top row (beta 3: focus fell to Hem, ▼ scrolled Home).
            press(KeyEvent.KEYCODE_BACK)
            if (focusedTag() != "search-field") fail("Tillbaka från svaren landar inte i sökfältet")
            // Earlier cases (the Bond search) leave recents of their own: go down to this wish's row.
            val wishTerm = "bra filmer från 90-talet"
            fun onWishRecent() = compose.onAllNodes(hasTestTag("search-recent") and isFocused() and hasText(wishTerm, substring = true, ignoreCase = true))
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            repeat(14) { if (!onWishRecent()) press(KeyEvent.KEYCODE_DPAD_DOWN) }
            if (!onWishRecent()) {
                val recents = compose.onAllNodesWithTag("search-recent").fetchSemanticsNodes(atLeastOneRootRequired = false)
                    .map { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString() ?: "?" }
                fail("Önskan står inte bland senaste sökningar, eller nås inte med ▼: $recents")
            }
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            runCatching { compose.waitUntil(10_000) { focusedTag() == answer } }
            trace.append("senaste sökning → ${focusedTag()}\n")
            if (focusedTag() != answer) {
                val drawn = compose.onAllNodesWithTag(answer).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
                val rows = compose.onAllNodes(hasSetTextAction())
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText)?.text }
                fail("En vald senaste sökning landar inte på sitt första svar (svaret ritat: $drawn, sökfältet: $rows)")
            }
            press(KeyEvent.KEYCODE_BACK)
            if (focusedTag() != "search-field") fail("Tillbaka från den senaste sökningens svar landar inte i sökfältet")
            var backs = 0
            while (!focusedTag().startsWith("top-") && !focusedTag().startsWith("header-") && backs < 2) { press(KeyEvent.KEYCODE_BACK); backs++ }
            if (!focusedTag().startsWith("top-") && !focusedTag().startsWith("header-")) fail("Tillbaka från sökfältet når inte toppraden")
            val status = android.os.Bundle().apply { putString("stream", "\nFJÄRRKONTROLLSPÅR (Fråga MinTV)\n$trace") }
            instrumentation.sendStatus(0, status)
        }
    }

    /**
     * The player with the remote alone: Back right after a channel starts leaves the player, Back after the
     * viewer touched the controls hides them first, and the channel list (◀) and the history list (▶) hand
     * focus back to the picture when Back closes them.
     */
    @Test fun remoteOnlyPlayerBackAndListsReturnFocus(): Unit = runBlocking {
        fun pressRemote(code: Int) {
            compose.waitForIdle()
            // One downTime for both events, as a physical press (the player's OK controller checks it).
            val down = android.os.SystemClock.uptimeMillis()
            instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
            instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
            compose.waitForIdle()
        }
        val store = GlobalContext.get().get<tv.own.owntv.features.live.SwedishChannelStore>()
        val choices = store.choices(7)
        val video = LoopbackVideoFixture(instrumentation.context.assets.open("live-entry-bars.mp4").use { it.readBytes() })
        val source = SourceEntity(id = 99023, name = "Synthetic player-back fixture", type = SourceType.M3U,
            url = "http://127.0.0.1:9/unavailable.m3u", lastSyncAt = System.currentTimeMillis(),
            syncMovies = false, syncSeries = false, liveEnginePreference = "EXO_FIRST")
        db.sourceDao().insert(source); db.sourceDao().link(ProfileSourceCrossRef(7, source.id))
        settings.setPlaylistAutoRefresh(source.id, PlaylistRefresh(PlaylistAutoRefresh.OFF))
        // Ids outside the fixture's 101001–102300, which insertAll would silently keep.
        val channels = listOf("SVT1 HD", "SVT2 HD", "TV4 HD").mapIndexed { index, name ->
            ChannelEntity(id = 9902301L + index, sourceId = source.id, remoteId = "back-$index", name = name, streamUrl = video.url(index))
        }
        db.channelDao().insertAll(channels)
        store.save(7, choices.copy(preferred = choices.preferred + mapOf(
            "svt1" to tv.own.owntv.core.customize.CustomizeKeys.channel(channels[0]),
            "svt2" to tv.own.owntv.core.customize.CustomizeKeys.channel(channels[1]))))
        settings.setActiveProfile(7)
        try {
            ActivityScenario.launch<MainActivity>(app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!).use {
                compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
                pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                compose.waitUntil(30_000) { compose.onAllNodesWithTag("top-TV").fetchSemanticsNodes().isNotEmpty() }
                fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
                fun inPlayer() = !exists("navigation-global")
                fun focusedTag(): String {
                    var node = compose.onAllNodes(isFocused(), useUnmergedTree = true)
                        .fetchSemanticsNodes(atLeastOneRootRequired = false).singleOrNull()
                    while (node != null) {
                        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.let { return it }
                        node = node.parent
                    }
                    return "?"
                }
                fun waitFor(what: String, millis: Long = 5_000, condition: () -> Boolean) {
                    try { compose.waitUntil(millis) { condition() } }
                    catch (failure: Throwable) { throw AssertionError("$what (fokus: ${focusedTag()}, i spelaren: ${inPlayer()})", failure) }
                }
                fun startSvt1() {
                    if (!exists("swedish-channel-svt1")) compose.onNodeWithTag("top-TV").performClick()
                    waitFor("SVT1 syns i TV-rutnätet", 15_000) { exists("swedish-channel-svt1") }
                    compose.onNodeWithTag("swedish-channel-svt1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
                    pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                    waitFor("OK på SVT1 öppnar spelaren", 15_000) { inPlayer() && exists("player-hud-controls") }
                }

                // 1. The controls came up by themselves: the first Back leaves.
                startSvt1()
                pressRemote(KeyEvent.KEYCODE_BACK)
                waitFor("Första Tillbaka direkt efter start lämnar spelaren") { !inPlayer() }

                // 2. The viewer touched the controls: Back hides them first and stays in the player.
                startSvt1()
                pressRemote(KeyEvent.KEYCODE_DPAD_RIGHT)
                assertTrue("▶ med kontrollerna uppe stannar i spelaren", inPlayer())
                pressRemote(KeyEvent.KEYCODE_BACK)
                waitFor("Tillbaka efter ett tryck döljer kontrollerna först") { !exists("player-hud-controls") }
                assertTrue("Tillbaka efter ett tryck stannar i spelaren", inPlayer())
                waitFor("Bilden tar fokus när kontrollerna döljs") { focusedTag() == "player-picture" }

                // 3. ◀ opens the channel list; Back closes it and focus is back on the picture.
                pressRemote(KeyEvent.KEYCODE_DPAD_LEFT)
                waitFor("◀ öppnar kanallistan") { exists("player-channel-list") }
                pressRemote(KeyEvent.KEYCODE_BACK)
                waitFor("Tillbaka stänger kanallistan") { !exists("player-channel-list") }
                assertTrue("Kanallistan stängs utan att lämna spelaren", inPlayer())
                waitFor("Bilden får fokus efter kanallistan") { focusedTag() == "player-picture" }

                // 4. ▶ opens the recently watched list; the same goes for it.
                pressRemote(KeyEvent.KEYCODE_DPAD_RIGHT)
                waitFor("▶ öppnar historiklistan") { exists("player-history-list") }
                pressRemote(KeyEvent.KEYCODE_BACK)
                waitFor("Tillbaka stänger historiklistan") { !exists("player-history-list") }
                assertTrue("Historiklistan stängs utan att lämna spelaren", inPlayer())
                waitFor("Bilden får fokus efter historiklistan") { focusedTag() == "player-picture" }

                // With the controls hidden, Back leaves.
                pressRemote(KeyEvent.KEYCODE_BACK)
                waitFor("Tillbaka med dolda kontroller lämnar spelaren") { !inPlayer() }
            }
        } finally { video.close(); store.save(7, choices); db.sourceDao().delete(source) }
    }

    /**
     * A PIN-locked profile with the remote alone: Back on the PIN box returns to the same profile, the
     * number keys type the PIN and move on to OK, a wrong PIN leaves an empty box, and the right one enters.
     */
    @Test fun remoteOnlyProtectedProfileOpensWithNumberKeys(): Unit = runBlocking {
        fun pressRemote(code: Int) {
            compose.waitForIdle()
            val down = android.os.SystemClock.uptimeMillis()
            instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
            instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
            compose.waitForIdle()
        }
        val locked = db.profileDao().getById(8)!!
        db.profileDao().setPin(8, tv.own.owntv.core.util.Pin.hash("2580"))
        settings.setActiveProfile(7)
        try {
            ActivityScenario.launch<MainActivity>(app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!).use { scenario ->
                compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
                fun focusedTags(): List<String> = compose.onAllNodes(isFocused(), useUnmergedTree = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).map { node ->
                        generateSequence(node) { it.parent }
                            .firstNotNullOfOrNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) } ?: "?"
                    }
                fun waitFor(what: String, millis: Long = 5_000, condition: () -> Boolean) {
                    try { compose.waitUntil(millis) { condition() } }
                    catch (failure: Throwable) { throw AssertionError("$what (fokus: ${focusedTags()})", failure) }
                }
                var askTitle = ""; var wrongTitle = ""
                scenario.onActivity {
                    askTitle = it.getString(R.string.profiles_enter_pin, locked.name)
                    wrongTitle = it.getString(R.string.profiles_wrong_pin)
                }
                fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
                waitFor("Första profilen har fokus") { "profile-tile-7" in focusedTags() }
                pressRemote(KeyEvent.KEYCODE_DPAD_RIGHT)
                waitFor("▶ når den låsta profilen") { "profile-tile-8" in focusedTags() }

                // Back on the PIN box: back on the same profile.
                pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                waitFor("OK på en låst profil frågar efter PIN") { shown(askTitle) }
                pressRemote(KeyEvent.KEYCODE_BACK)
                waitFor("Tillbaka stänger PIN-rutan") { !shown(askTitle) }
                waitFor("Fokus är kvar på den låsta profilen") { "profile-tile-8" in focusedTags() }

                // A wrong PIN from the number keys: OK takes the focus at four digits, the box asks again.
                pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                waitFor("PIN-rutan öppnas igen") { shown(askTitle) }
                repeat(4) { pressRemote(KeyEvent.KEYCODE_1) }
                pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                waitFor("Fel PIN säger det") { shown(wrongTitle) }

                // The right PIN, typed into the emptied box: one OK enters the profile.
                listOf(KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_0).forEach { pressRemote(it) }
                pressRemote(KeyEvent.KEYCODE_DPAD_CENTER)
                waitFor("Rätt PIN öppnar profilen", 20_000) { compose.onAllNodesWithTag("top-HOME").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(8L, settings.activeProfileId.first())
            }
        } finally {
            db.profileDao().setPin(8, locked.pinHash)
            settings.setActiveProfile(7)
        }
    }

    /**
     * Lagsidan by remote (release checklist, "D-pad"): a Färjestad game on air now puts its channel first in
     * Sport › Live nu, reached with ▼ from the tab. OK plays its channel and Back from the player lands on the same card;
     * ▲ goes to the sport chips and ▼ back to the game. Runs last: it adds a sports channel, a game and
     * Färjestad to the followed teams.
     */
    @Test fun remoteOnlyTeamGamePlaysAndReturnsToItsCard(): Unit = runBlocking {
        assertTrue(app.getSharedPreferences("startup-fixture", Context.MODE_PRIVATE).getBoolean("seeded", false))
        val now = System.currentTimeMillis()
        val template = db.channelDao().getById(101001)!!
        // Past the fixture's 101001–101300: insertAll ignores an id that exists, so 101099 kept the old channel.
        db.channelDao().insertAll(listOf(template.copy(id = 101901, remoteId = "synthetic-tv4-hockey", name = "TV4 Hockey HD",
            epgChannelId = "synthetic-tv4hockey", streamUrl = "http://127.0.0.1:9/channel/hockey", logoUrl = null)))
        // On air whether or not the fixture's +60 min guide offset is applied to it.
        db.epgDao().upsertProgrammes(listOf(EpgProgrammeEntity(sourceId = 101, epgChannelId = "synthetic-tv4hockey",
            startMs = now - 90 * 60_000, stopMs = now + 90 * 60_000, title = "SHL: Färjestad BK – Frölunda HC")))
        val teams = GlobalContext.get().get<SportsPreferences>()
        teams.save(7, teams.read(7).let { it.copy(teamIds = (it.teamIds + SportsCatalog.farjestadId).distinct()) })
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use { _ ->
            compose.waitUntil(20_000) { compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitUntil(30_000) { runCatching { compose.onNodeWithTag("top-HOME").assertIsFocused(); true }.getOrDefault(false) }
            val trace = StringBuilder()
            fun focused() = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
            fun focusedTag(): String {
                var node = focused().singleOrNull()
                while (node != null) {
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.let { return it }
                    node = node.parent
                }
                return "?"
            }
            fun focusedText(): String = compose.onAllNodes(isFocused()).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .joinToString { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString().orEmpty() }
            fun fail(message: String): Nothing =
                throw AssertionError("$message\nFOKUS NU: ${focusedTag()} '${focusedText().take(40)}'\nSPÅR:\n$trace")
            fun press(code: Int, strict: Boolean = true) {
                compose.waitForIdle()
                instrumentation.sendKeyDownUpSync(code)
                compose.waitForIdle()
                runCatching { compose.waitUntil(3_000) { focused().size == 1 } }
                trace.append("${KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")} → ${focusedTag()} '${focusedText().take(40)}'\n")
                if (strict && focused().size != 1) fail("Fokus tappades")
            }
            fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            // A followed team's game on air now puts its channel first in Live nu (2026-12-28: no separate
            // "Mina lag på TV" row): the card is TV4 Hockey's, showing Färjestad's game.
            val game = "sport-live-101901"

            // 1. Sport, ▼ in, ◀ until the game's channel card (first in the row) has focus.
            repeat(2) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
            if (focusedTag() != "top-SPORT") fail("Toppraden nådde inte Sport")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            runCatching { compose.waitUntil(15_000) { exists(game) } }.onFailure { fail("Färjestads kanal blev inget kort i Live nu") }
            // The rows read the guide after the page opens: if ▼ came first, focus took the chips above them.
            // Back to the tab and ▼ again enters at the top rows, as for a viewer who waits a moment.
            if (!focusedTag().startsWith("sport-live-")) {
                press(KeyEvent.KEYCODE_BACK)
                if (focusedTag() != "top-SPORT") fail("Tillbaka från Sport-sidan når inte Sport-fliken")
                press(KeyEvent.KEYCODE_DPAD_DOWN)
            }
            // The team's game is read from the guide a moment after the channels: then its card moves first.
            val until = android.os.SystemClock.uptimeMillis() + 15_000
            while (focusedTag() != game && android.os.SystemClock.uptimeMillis() < until) {
                if (focusedTag().startsWith("sport-live-")) press(KeyEvent.KEYCODE_DPAD_LEFT) else press(KeyEvent.KEYCODE_DPAD_DOWN)
                Thread.sleep(200)
            }
            if (focusedTag() != game) fail("Färjestads kanal ligger inte först i Live nu")
            if (compose.onAllNodes(hasTestTag(game) and hasText("Färjestad", substring = true)).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty())
                fail("Kanalkortet visar inte Färjestads match")

            // 2. OK plays the channel; Back from the player lands on the same card.
            press(KeyEvent.KEYCODE_DPAD_CENTER, strict = false)
            runCatching { compose.waitUntil(5_000) { !exists("sport-scores") } }
            trace.append("spelaren öppen: ${!exists("sport-scores")}\n")
            if (exists("sport-scores")) fail("OK på matchkortet startade ingen uppspelning")
            var backs = 0
            while (focusedTag() != game && backs < 2) {
                press(KeyEvent.KEYCODE_BACK, strict = false); backs++
                // Where focus goes in the first seconds after the player closes (a move after landing shows here).
                var seen = focusedTag()
                trace.append("  matchkortet finns: ${exists(game)}, kanalkortet: ${exists("sport-live-101901")}\n")
                val until = android.os.SystemClock.uptimeMillis() + 3_000
                while (android.os.SystemClock.uptimeMillis() < until) {
                    compose.waitForIdle()
                    val tag = focusedTag()
                    if (tag != seen) { trace.append("  … → $tag (kort finns: ${exists(game)})\n"); seen = tag }
                    Thread.sleep(50)
                }
                runCatching { compose.waitUntil(5_000) { focusedTag() == game } }
            }
            if (focusedTag() != game) fail("Tillbaka från spelaren landar inte på matchkortet\nRADERNAS FOKUS:\n" +
                tv.own.owntv.features.home.MinTvSportRows.trail.joinToString("\n"))

            // 3. ▲ to the sport chips and ▼ back onto the game; Back reaches the tab.
            press(KeyEvent.KEYCODE_DPAD_UP)
            if (compose.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("mintv-sport-chips"))).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty())
                fail("▲ från matchen når inte sportvalen ovanför")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            if (focusedTag() != game) fail("▼ tillbaka landar inte på matchkortet")
            press(KeyEvent.KEYCODE_BACK)
            if (focusedTag() != "top-SPORT") fail("Tillbaka från Lagsidan når inte Sport-fliken på ett tryck")
            val status = android.os.Bundle().apply { putString("stream", "\nFJÄRRKONTROLLSPÅR (Lagsidan)\n$trace") }
            instrumentation.sendStatus(0, status)
        }
    }
}

/** How long the live entry check waits for the full-screen surface's first coloured frame after PLAYING. */
private const val FIRST_PICTURE_WAIT_MS = 5_000L
