package tv.own.owntv.features.series

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bevaka en saknad säsong (C13b). The series page offers it when TMDB has a season the provider lacks;
 * Serier says so in "Nu i ditt bibliotek" once the provider adds it. Per profile, at most [MAX] shows.
 */
data class SeasonWatchItem(
    val seriesId: Long,
    val season: Int,
    val title: String,
    val addedAt: Long,
    val checkedAt: Long = 0L,
    val foundAt: Long? = null,
)

object SeasonWatchCodec {
    const val MAX = 30
    /** An arrival stays in "Nu i ditt bibliotek" for two weeks, or until the show is opened. */
    const val FOUND_FOR_MS = 14L * 24 * 60 * 60_000
    /** The provider's episode list is fetched for a watched show at most this often. */
    const val CHECK_EVERY_MS = 6L * 60 * 60_000

    fun decode(raw: String?): List<SeasonWatchItem> = runCatching {
        val array = JSONArray(raw ?: return emptyList())
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optLong(KEY_SERIES, -1L).takeIf { it > 0 } ?: return@mapNotNull null
            val season = o.optInt(KEY_SEASON, -1).takeIf { it > 0 } ?: return@mapNotNull null
            SeasonWatchItem(id, season, o.optString(KEY_TITLE), o.optLong(KEY_ADDED), o.optLong(KEY_CHECKED),
                o.optLong(KEY_FOUND, 0L).takeIf { it > 0 })
        }.distinctBy { it.seriesId to it.season }.take(MAX)
    }.getOrDefault(emptyList())

    fun encode(items: List<SeasonWatchItem>): String = JSONArray().apply {
        items.take(MAX).forEach { item ->
            put(JSONObject().apply {
                put(KEY_SERIES, item.seriesId); put(KEY_SEASON, item.season); put(KEY_TITLE, item.title)
                put(KEY_ADDED, item.addedAt); put(KEY_CHECKED, item.checkedAt)
                item.foundAt?.let { put(KEY_FOUND, it) }
            })
        }
    }.toString()

    fun watching(items: List<SeasonWatchItem>, seriesId: Long, season: Int): Boolean =
        items.any { it.seriesId == seriesId && it.season == season && it.foundAt == null }

    /** On or off; the newest watch first, the oldest dropped past [MAX]. */
    fun toggle(items: List<SeasonWatchItem>, seriesId: Long, season: Int, title: String, now: Long): List<SeasonWatchItem> =
        if (items.any { it.seriesId == seriesId && it.season == season }) items.filterNot { it.seriesId == seriesId && it.season == season }
        else (listOf(SeasonWatchItem(seriesId, season, title, now)) + items).take(MAX)

    /** Watches due a look at the provider's episode list. */
    fun due(items: List<SeasonWatchItem>, now: Long): List<SeasonWatchItem> =
        items.filter { it.foundAt == null && now - it.checkedAt !in 0 until CHECK_EVERY_MS }

    /** Stamp a check; [arrived] seasons become found. */
    fun checked(items: List<SeasonWatchItem>, seriesId: Long, arrived: Set<Int>, now: Long): List<SeasonWatchItem> =
        items.map { item ->
            if (item.seriesId != seriesId || item.foundAt != null) item
            else item.copy(checkedAt = now, foundAt = if (item.season in arrived) now else null)
        }

    /** Arrivals still worth showing, by show: the newest season that came. Older ones are dropped. */
    fun arrivals(items: List<SeasonWatchItem>, now: Long): Map<Long, Int> =
        items.filter { it.foundAt != null && now - it.foundAt in 0 until FOUND_FOR_MS }
            .groupBy { it.seriesId }.mapValues { (_, list) -> list.maxOf { it.season } }

    /** Opening the show is the acknowledgement: its arrivals leave, and expired ones go too. */
    fun acknowledge(items: List<SeasonWatchItem>, seriesId: Long, now: Long): List<SeasonWatchItem> =
        items.filterNot { it.foundAt != null && (it.seriesId == seriesId || now - it.foundAt !in 0 until FOUND_FOR_MS) }

    private const val KEY_SERIES = "series"
    private const val KEY_SEASON = "season"
    private const val KEY_TITLE = "title"
    private const val KEY_ADDED = "at"
    private const val KEY_CHECKED = "checked"
    private const val KEY_FOUND = "found"
}

class SeasonWatchStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()

    fun read(profile: Long): List<SeasonWatchItem> = SeasonWatchCodec.decode(prefs.getString(key(profile), null))

    fun update(profile: Long, change: (List<SeasonWatchItem>) -> List<SeasonWatchItem>): List<SeasonWatchItem> = synchronized(lock) {
        val next = change(read(profile))
        prefs.edit().putString(key(profile), SeasonWatchCodec.encode(next)).apply()
        next
    }

    private fun key(profile: Long) = KEY_PREFIX + profile

    private companion object {
        const val PREFS = "mintv_season_watch"
        const val KEY_PREFIX = "profile_"
    }
}

/**
 * Looks at the provider's episode list for each watched show that is due ([SeasonWatchCodec.CHECK_EVERY_MS]),
 * through the same cached loader the series page uses, so a fresh list costs no request. Bounded: at most
 * [PER_RUN] shows a run, each with its own time limit.
 */
class SeasonWatchChecker(
    private val seriesDao: tv.own.owntv.core.database.dao.SeriesDao,
    private val seriesRepository: tv.own.owntv.core.repository.SeriesRepository,
    private val store: SeasonWatchStore,
) {
    /** True when a watched season arrived on this run. */
    suspend fun check(profile: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (profile < 0) return false
        var arrived = false
        for (seriesId in SeasonWatchCodec.due(store.read(profile), now).map { it.seriesId }.distinct().take(PER_RUN)) {
            val series = quietly { seriesDao.getSeriesById(seriesId) }
            val seasons = if (series == null) emptySet() else {
                quietly { kotlinx.coroutines.withTimeoutOrNull(PER_SHOW_MS) { seriesRepository.loadEpisodes(series) } }
                quietly { seriesDao.episodesBySeriesOnce(seriesId).mapTo(HashSet()) { it.seasonNumber } }.orEmpty()
            }
            val next = store.update(profile) { SeasonWatchCodec.checked(it, seriesId, seasons, now) }
            if (next.any { it.seriesId == seriesId && it.foundAt == now }) arrived = true
        }
        return arrived
    }

    /** A failed read is no arrival; leaving the screen still cancels the run. */
    private suspend fun <T> quietly(block: suspend () -> T): T? =
        try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }

    private companion object {
        const val PER_RUN = 5
        const val PER_SHOW_MS = 8_000L
    }
}
