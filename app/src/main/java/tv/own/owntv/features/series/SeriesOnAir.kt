package tv.own.owntv.features.series

import kotlinx.coroutines.flow.first
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.features.metadata.VodTitles

/**
 * F10, serien i tablån (idérunda 3): live TV and the library live in separate worlds, so a show you
 * follow can be on a channel you already have tonight without you ever knowing. The series page looks
 * in the guide for the show's own title and offers "21:00 on SVT1" (or "On now on SVT1"), which goes
 * to the channel. Pure matching here; [SeriesOnAirReader] does the one guide read.
 *
 * Deliberately strict: only the same title, or the same title before a ':' or ' - ' (an episode
 * name), counts. "Vänner" must never surface "Vänner och fiender".
 */
internal object SeriesOnAir {
    /** Wait this long on the series page before reading the guide, so flicking past shows costs nothing. */
    const val DWELL_MS = 1_500L

    private val year = Regex("\\s*\\((?:19|20)\\d\\d\\)\\s*$")
    private val apostrophe = Regex("['’]")
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")
    private val episodeSplit = Regex(":|\\s[-–]\\s")

    /** The show's name as the guide would print it: provider tags and a trailing year taken off. */
    fun queryOf(seriesName: String): String? =
        VodTitles.display(seriesName).replace(year, "").trim().takeIf { key(it).length >= MIN_KEY }

    fun key(title: String): String = title.lowercase().replace(apostrophe, "").replace(nonWord, " ").trim()

    fun matches(seriesName: String, programmeTitle: String): Boolean {
        val want = key(queryOf(seriesName) ?: return false)
        val raw = VodTitles.display(programmeTitle)
        return key(raw) == want || key(raw.split(episodeSplit, limit = 2).first()) == want
    }

    /** The airing to offer: one on now first, else the soonest start. [items] can be in any order. */
    fun <T> next(seriesName: String, items: List<T>, title: (T) -> String, start: (T) -> Long, stop: (T) -> Long, now: Long): T? =
        items.filter { stop(it) > now && matches(seriesName, title(it)) }
            .minWithOrNull(compareBy<T>({ start(it) > now }, { start(it) }))

    private const val MIN_KEY = 2
}

/** One guide read for the open show, through Search's programme lookup (hidden channels, shifts, kids). */
internal class SeriesOnAirReader(
    private val search: SearchReader,
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
) {
    suspend fun find(series: SeriesEntity, now: Long = System.currentTimeMillis()): ProgrammeSearchResult? = find(series.name, now)

    suspend fun find(seriesName: String, now: Long = System.currentTimeMillis()): ProgrammeSearchResult? {
        val query = SeriesOnAir.queryOf(seriesName) ?: return null
        val sources = activeProfileSources(settings, sourceDao).first()
        val found = search.search(sources.profileId, sources, query).programmes
        return SeriesOnAir.next(seriesName, found, { it.programme.title }, { it.programme.startMs }, { it.programme.stopMs }, now)
    }

    /**
     * F10 del 3: the next airing of each of [names] (the profile's favourite and recently watched shows),
     * at most [MAX_SHOWS], soonest first. One guide read per show, run with the Series tab's shelf.
     */
    suspend fun tonight(names: List<Pair<Long, String>>, now: Long = System.currentTimeMillis()): List<Pair<Long, ProgrammeSearchResult>> =
        names.distinctBy { SeriesOnAir.queryOf(it.second)?.let(SeriesOnAir::key) }.take(MAX_SHOWS)
            .mapNotNull { (id, name) -> runCatching { find(name, now) }.getOrNull()?.let { id to it } }
            .sortedBy { it.second.programme.startMs }

    private companion object { const val MAX_SHOWS = 8 }
}
