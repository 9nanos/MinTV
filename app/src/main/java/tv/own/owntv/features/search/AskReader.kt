package tv.own.owntv.features.search

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.catalog.readCatalog

/**
 * Runs an [AskQuery] as one bounded query per section over the local catalogue and its TMDB cache, with
 * the same rules every list keeps: only this profile's active playlists, no hidden title, no hidden,
 * locked or (for a kids profile) adult category. Best rated first.
 */
internal class AskReader(
    private val db: OwnTVDatabase,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
) {
    data class Answer(val movies: List<MovieEntity> = emptyList(), val series: List<SeriesEntity> = emptyList())

    suspend fun ask(profileId: Long, sources: ActiveProfileSources, query: AskQuery): Answer = withContext(Dispatchers.IO) {
        if (profileId < 0 || sources.profileId != profileId) return@withContext Answer()
        val isKids = db.profileDao().getById(profileId)?.isKids == true
        val lang = settings.metadataConfig().resolvedLanguage
        val movies = if (query.kind == AskQuery.Kind.SERIES || sources.movieSourceIds.isEmpty()) emptyList() else {
            val ids = ids(Section.MOVIES, sources.movieSourceIds, query, lang, isKids)
            visible(profileId, MediaType.MOVIE, sources.movieSourceIds, isKids, db.movieDao().getByIds(ids), ids,
                { it.id }, { it.categoryId }, { CustomizeKeys.movie(it) })
        }
        val series = if (query.kind == AskQuery.Kind.MOVIE || sources.seriesSourceIds.isEmpty()) emptyList() else {
            val ids = ids(Section.SERIES, sources.seriesSourceIds, query.copy(short = false), lang, isKids)
            visible(profileId, MediaType.SERIES, sources.seriesSourceIds, isKids, db.seriesDao().getSeriesByIds(ids), ids,
                { it.id }, { it.categoryId }, { CustomizeKeys.series(it) })
        }
        Answer(movies, series)
    }

    private enum class Section(val table: String, val metadataType: String) { MOVIES("movies", "movie"), SERIES("series", "tv") }

    private suspend fun ids(section: Section, sourceIds: List<Long>, query: AskQuery, lang: String, isKids: Boolean): List<Long> {
        if (sourceIds.isEmpty()) return emptyList()
        val args = mutableListOf<Any>(section.metadataType, if (lang.isBlank()) "${section.metadataType}:" else "${section.metadataType}:$lang:")
        val where = mutableListOf("c.sourceId IN (${sourceIds.joinToString(",") { "?" }})")
        args.addAll(sourceIds)
        if (query.genres.isNotEmpty()) {
            where += query.genres.joinToString(" OR ", "(", ")") { "mc.genresJson LIKE ?" }
            query.genres.forEach { args += "%\"$it\"%" }
        }
        if (query.yearFrom != null && query.yearTo != null) {
            where += "COALESCE(c.year, c.parsedYear, mc.year) BETWEEN ? AND ?"
            args += query.yearFrom; args += query.yearTo
        }
        query.minRating?.let { where += "COALESCE(mc.rating, c.rating, 0) * 10 >= ?"; args += (it * 10).toInt() }
        query.language?.let { code ->
            val prefixes = listOf(code) + (SWEDISH_EXTRA.takeIf { code == SWEDISH } ?: emptyList())
            where += (listOf("UPPER(COALESCE(c.providerLanguage, '')) = ?") + prefixes.map { "c.name LIKE ?" }).joinToString(" OR ", "(", ")")
            args += code.uppercase(); prefixes.forEach { args += "$it|%" }
        }
        if (query.short && section == Section.MOVIES) { where += "c.durationSecs > 0 AND c.durationSecs <= ?"; args += AskMinTv.SHORT_MAX_SECS }
        query.person?.let { where += "mc.castJson LIKE ?"; args += "%$it%" }
        val tail = if (isKids) KIDS_TAIL else ""
        val sql = "SELECT c.id FROM ${section.table} c" +
            " LEFT JOIN metadata_match m ON m.localKey = ('${section.metadataType}:' || c.sourceId || ':' || COALESCE(c.remoteId,c.name) || '$tail') AND m.type = ? AND m.confidence >= 0.92" +
            " LEFT JOIN metadata_cache mc ON mc.key = (? || m.tmdbId)" +
            " WHERE " + where.joinToString(" AND ") +
            " ORDER BY COALESCE(mc.rating, c.rating, 0) DESC, c.id DESC LIMIT $SCAN_LIMIT"
        return db.readCatalog(sql, args.toTypedArray()) { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }
    }

    private suspend fun <T> visible(profileId: Long, media: MediaType, sourceIds: List<Long>, isKids: Boolean, rows: List<T>,
        order: List<Long>, id: (T) -> Long, category: (T) -> Long?, key: (T) -> String): List<T> {
        if (rows.isEmpty()) return emptyList()
        val cust = customize.observeVisible(profileId, media).first()
        val cats = db.categoryDao().observe(sourceIds, media).first()
        val hidden = AdultCategoryClassifier.hiddenCategoryIds(cats, cust.hiddenCategories, isKids)
        val byId = rows.associateBy(id)
        return order.mapNotNull { byId[it] }
            .filter { key(it) !in cust.hiddenItems && category(it).let { c -> c == null || c !in hidden } }
            .take(RESULT_LIMIT)
    }

    private companion object {
        const val SCAN_LIMIT = 80
        const val RESULT_LIMIT = 30
        const val SWEDISH = "sv"
        val SWEDISH_EXTRA = listOf("se", "swe")
        const val KIDS_TAIL = ":kids"
    }
}
