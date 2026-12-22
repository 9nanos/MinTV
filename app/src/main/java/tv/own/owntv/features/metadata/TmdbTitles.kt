package tv.own.owntv.features.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.catalog.readCatalog

/**
 * The right Swedish title for the films or series on screen, from the TMDB title already cached for a
 * safe match (confidence 0.92 and up, the same bar as the shelves). Only a title the provider broke is
 * replaced: [VodTitles.withAccents] keeps the provider's name unless the two differ in lost accented
 * letters alone, so a translated or different TMDB title never shows. Cache only, no network; one
 * primary-key query for what is on screen.
 */
class TmdbTitles(private val db: OwnTVDatabase, private val settings: SettingsRepository) {
    /** One catalog row: its id, playlist, the provider's remote id (or null) and its name. */
    data class Row(val id: Long, val sourceId: Long, val remoteId: String?, val name: String)

    /** The provider's [name] a fix was made for, so a row id a later sync gave another title never shows it. */
    data class Fix(val name: String, val title: String)

    private val movies = kotlinx.coroutines.flow.MutableStateFlow<Map<Long, Fix>>(emptyMap())
    private val series = kotlinx.coroutines.flow.MutableStateFlow<Map<Long, Fix>>(emptyMap())

    /**
     * Every title fixed so far this session, kept here and not in a screen's view model: a grid opened
     * again draws the right title in its first frame instead of swapping it in a moment later.
     */
    fun known(tv: Boolean): kotlinx.coroutines.flow.StateFlow<Map<Long, Fix>> = if (tv) series else movies

    /** Looks up [rows] and adds the titles that change to [known]. */
    suspend fun check(rows: List<Row>, tv: Boolean) {
        val found = fixed(rows, tv)
        if (found.isEmpty()) return
        val into = if (tv) series else movies
        into.update { (if (it.size > MAX_KNOWN) emptyMap() else it) + found }
    }

    /** Row id → the title to show, for the rows whose name changes; empty when TMDB is off. */
    suspend fun fixed(rows: List<Row>, tv: Boolean): Map<Long, Fix> = withContext(Dispatchers.IO) {
        if (rows.isEmpty()) return@withContext emptyMap()
        val config = settings.metadataConfig()
        if (!config.enabled) return@withContext emptyMap()
        val kids = db.profileDao().getById(settings.activeProfileIdNow())?.isKids == true
        val type = if (tv) "tv" else "movie"
        val lang = config.resolvedLanguage
        val cachePrefix = if (lang.isBlank()) "$type:" else "$type:$lang:"
        val byKey = rows.take(MAX_ROWS).groupBy { "$type:${it.sourceId}:${it.remoteId ?: it.name}${if (kids) ":kids" else ""}" }
        val marks = byKey.keys.joinToString(",") { "?" }
        val titles = HashMap<String, String>()
        db.readCatalog(
            "SELECT m.localKey,mc.title FROM metadata_match m JOIN metadata_cache mc ON mc.key = (? || m.tmdbId) " +
                "WHERE m.localKey IN ($marks) AND m.type = ? AND m.confidence >= 0.92 AND mc.title IS NOT NULL",
            (listOf<Any>(cachePrefix) + byKey.keys + type).toTypedArray(),
        ) { cursor -> while (cursor.moveToNext()) titles[cursor.getString(0)] = cursor.getString(1) }
        buildMap {
            for ((key, title) in titles) for (row in byKey[key].orEmpty()) {
                val shown = VodTitles.withAccents(row.name, title)
                if (shown != row.name) put(row.id, Fix(row.name, VodTitles.display(shown)))
            }
        }
    }

    private companion object {
        // A screen of posters is under 40; the bound keeps the query's argument list small.
        const val MAX_ROWS = 120
        const val MAX_KNOWN = 2000
    }
}

/** The fixed title of row [id] when it still carries the provider's [name], else null. */
fun Map<Long, TmdbTitles.Fix>.titleOf(id: Long, name: String): String? = get(id)?.takeIf { it.name == name }?.title
