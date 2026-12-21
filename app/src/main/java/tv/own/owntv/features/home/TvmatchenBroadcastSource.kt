package tv.own.owntv.features.home

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Shared Core HTTP dispatcher/pool; separate bounded cache, no background job and no stream access. */
internal class TvmatchenBroadcastSource(context: Context, client: OkHttpClient) : BroadcastMetadataSource {
    private val preferences = context.getSharedPreferences("mintv-companion", Context.MODE_PRIVATE)
    private val cache = AtomicFile(File(context.cacheDir, "mintv-broadcast.json"))
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private var reader: ExperimentalBroadcastReader? = null
    private val initialize = Mutex()
    private val lookupStatus = MutableStateFlow(BroadcastLookupStatus())
    val diagnostics = lookupStatus.asStateFlow()
    val blocked get() = preferences.getBoolean("broadcast-blocked", false)

    override suspend fun assignment(fixture: BroadcastFixture): BroadcastAssignment? = lookup(fixture, false)
    suspend fun cachedAssignment(fixture: BroadcastFixture): BroadcastAssignment? = lookup(fixture, true)
    private suspend fun lookup(fixture: BroadcastFixture, cachedOnly: Boolean): BroadcastAssignment? = withContext(Dispatchers.IO) {
        if (!enabled()) { lookupStatus.value = BroadcastLookupStatus(BroadcastLookupOutcome.DISABLED, System.currentTimeMillis()); return@withContext null }
        try {
            val current = initialize.withLock { reader ?: createReader().also { reader = it } }
            if (cachedOnly) current.cachedAssignment(fixture) else current.assignment(fixture)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            lookupStatus.value = BroadcastLookupStatus(BroadcastLookupOutcome.CACHE_ERROR, System.currentTimeMillis(), BroadcastLookupStage.CACHE)
            null
        } // A failed cache/journal write must not crash Home or playback.
    }
    private fun enabled() = preferences.getBoolean("shl-enabled", false) && preferences.getBoolean("broadcast-enabled", false)
    private fun createReader(): ExperimentalBroadcastReader {
        val state = BroadcastReadState(blocked = blocked, windowAt = preferences.getLong("broadcast-window", 0),
            requests = preferences.getInt("broadcast-requests", 0).coerceIn(0, 6),
            fixtureRequests = preferences.getInt("broadcast-fixtures", 0).coerceIn(0, 3),
            retryAt = preferences.getLong("broadcast-retry", 0), failures = preferences.getInt("broadcast-failures", 0).coerceIn(0, 4))
        runCatching {
            require(cache.baseFile.length() in 1..100_000)
            readBroadcastCache(cache.openRead().bufferedReader().use { it.readText() }, state)
        }
        return ExperimentalBroadcastReader(BroadcastPageReader { path, limit ->
            client.companionRequest(Request.Builder().url("https://www.tvmatchen.nu$path")
                .header("User-Agent", "MinTV-ExperimentalBroadcast/0.2 (personal non-commercial test)").build(), limit)
        }, ::enabled, state, {
            // Small synchronous journal ensures cancellation/process death cannot reset rate limits.
            check(preferences.edit().putBoolean("broadcast-blocked", state.blocked).putLong("broadcast-window", state.windowAt)
                .putInt("broadcast-requests", state.requests).putInt("broadcast-fixtures", state.fixtureRequests)
                .putLong("broadcast-retry", state.retryAt).putInt("broadcast-failures", state.failures).commit())
            val root = JSONObject().put("termsHash", TvmatchenHtml.reviewedTermsHash).put("robots", state.robots).put("robotsAt", state.robotsAt)
                .put("termsAt", state.termsAt).put("listingAt", state.listingAt).put("index", JSONObject(state.index as Map<*, *>))
                .put("attempted", JSONObject(state.attempted as Map<*, *>)).put("assignments", JSONArray().apply {
                    state.assignments.forEach { v -> put(JSONObject().put("home", v.fixture.home).put("away", v.fixture.away)
                        .put("date", v.fixture.date).put("faceoff", v.fixture.faceoff.toEpochMilli()).put("at", v.checkedAt.toEpochMilli())
                        .put("expires", v.expiresAt.toEpochMilli()).put("channels", JSONArray().apply {
                            v.channels.forEach { put(JSONObject().put("name", it.name).put("linear", it.linear)) }
                        })) }
                })
            val bytes = root.toString().toByteArray(); require(bytes.size <= 100_000)
            val stream = cache.startWrite()
            try { stream.write(bytes); cache.finishWrite(stream) } catch (e: Exception) { cache.failWrite(stream); throw e }
        }, report = { lookupStatus.value = it })
    }
}

private val broadcastPathPattern = Regex("/match/[a-z0-9-]{1,140}-[0-9]{1,10}")

/**
 * Fills [state] from the cached JSON. The header (reviewed terms, robots.txt and the timestamps that
 * pace requests) is all-or-nothing: if it cannot be read, nothing from the cache is used. Index
 * entries, assignments and attempts are read one by one, so one broken row is dropped on its own and
 * does not make the next read fetch robots.txt and the terms again (B26b).
 */
internal fun readBroadcastCache(raw: String, state: BroadcastReadState) {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return
    val header = runCatching {
        require(root.getString("termsHash") == TvmatchenHtml.reviewedTermsHash)
        val robots = root.getString("robots").also { require(it.length <= 32_768) }
        listOf(root.getLong("robotsAt"), root.getLong("termsAt"), root.getLong("listingAt")) to robots
    }.getOrNull() ?: return
    val index = root.optJSONObject("index")?.takeIf { it.length() <= 32 }
    val paths = index?.keys()?.asSequence()?.mapNotNull { key -> runCatching {
        val list = index.getJSONArray(key); require(list.length() <= 3)
        key to (0 until list.length()).map { list.getString(it).also { path -> require(path.matches(broadcastPathPattern)) } }
    }.getOrNull() }?.toMap().orEmpty()
    val values = root.optJSONArray("assignments")?.takeIf { it.length() <= 16 }
    val assignments = (0 until (values?.length() ?: 0)).mapNotNull { i -> runCatching {
        val v = values!!.getJSONObject(i); val items = v.getJSONArray("channels"); require(items.length() in 1..8)
        BroadcastAssignment(BroadcastFixture("SHL", v.getString("home"), v.getString("away"),
            LocalDate.parse(v.getString("date")), Instant.ofEpochMilli(v.getLong("faceoff"))),
            (0 until items.length()).map { j -> items.getJSONObject(j).let { BroadcastChannel(it.getString("name"), it.getBoolean("linear")) } },
            Instant.ofEpochMilli(v.getLong("at")), Instant.ofEpochMilli(v.getLong("expires")), "TVmatchen")
    }.getOrNull() }
    val attempted = root.optJSONObject("attempted")?.takeIf { it.length() <= 16 }
    val attempts = attempted?.keys()?.asSequence()?.mapNotNull { key ->
        attempted.opt(key).let { it as? Number }?.toLong()?.let { key to it }
    }?.toMap().orEmpty()
    val (stamps, robots) = header
    state.robots = robots; state.robotsAt = stamps[0]; state.termsAt = stamps[1]; state.listingAt = stamps[2]
    state.index = paths; state.assignments += assignments; state.attempted += attempts
}
