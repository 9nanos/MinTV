package tv.own.owntv.features.eveningchannel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.features.catalog.readCatalog

/**
 * Reads the films for Kvällens kanal from the local catalog only: no network, no metadata fetch.
 * The profile's permissions are applied exactly as browsing applies them: only sources that sync
 * movies for this profile, no hidden, locked or adult categories, no hidden titles.
 * Created by the QA-only section itself, never by Koin, so a standard build never constructs it.
 */
internal class EveningChannelStore(private val db: OwnTVDatabase, private val customize: CustomizationStore) {

    suspend fun channels(profile: Long, sources: List<Long>): List<EveningChannel> = withContext(Dispatchers.IO) {
        if (profile < 0) return@withContext emptyList()
        val owner = db.profileDao().getById(profile) ?: return@withContext emptyList()
        val permitted = db.sourceDao().observeForProfile(profile).first().filter { it.syncMovies }.map { it.id }.toSet()
        val scoped = sources.filter { it in permitted }
        if (scoped.isEmpty()) return@withContext emptyList()
        val cust = customize.observeVisible(profile, MediaType.MOVIE).first()
        val categories = db.categoryDao().observe(scoped, MediaType.MOVIE).first()
        val forbidden = tv.own.owntv.core.content.AdultCategoryClassifier.hiddenCategoryIds(categories, cust.hiddenCategories, owner.isKids)
        val hiddenItems = cust.hiddenItems.keys
        val byKind = HashMap<EveningChannelKind, MutableList<Long>>()
        for (category in categories) {
            if (category.id in forbidden) continue
            val kind = EveningChannels.kindOf(category.name) ?: continue
            byKind.getOrPut(kind) { ArrayList() } += category.id
        }
        val films = HashMap<EveningChannelKind, List<EveningFilm>>()
        for ((kind, ids) in byKind) {
            currentCoroutineContext().ensureActive()
            val marks = ids.joinToString(",") { "?" }
            films[kind] = read("SELECT id,sourceId,remoteId,name,durationSecs,categoryId FROM movies WHERE categoryId IN ($marks) AND length(trim(streamUrl))>0 ORDER BY id LIMIT ?",
                (ids + (EveningChannels.MAX_FILMS * 2).toLong()).toTypedArray(), forbidden, hiddenItems)
        }
        currentCoroutineContext().ensureActive()
        val marks = scoped.joinToString(",") { "?" }
        films[EveningChannelKind.TONIGHT] = read("SELECT id,sourceId,remoteId,name,durationSecs,categoryId FROM movies WHERE sourceId IN ($marks) AND length(trim(streamUrl))>0 ORDER BY addedAt DESC, id DESC LIMIT ?",
            (scoped + (TONIGHT_FILMS * 4).toLong()).toTypedArray(), forbidden, hiddenItems).take(TONIGHT_FILMS)
        EveningChannels.assemble(films, decades(scoped, forbidden, hiddenItems))
    }

    /**
     * Films per decade of release year (the provider's year, else the year parsed from the title). The
     * decades are counted in SQL first; only the likeliest few are read, and [EveningChannels.assemble]
     * picks the final ones once hidden titles and categories are left out.
     */
    private suspend fun decades(scoped: List<Long>, forbidden: Set<Long>, hidden: Set<String>): Map<Int, List<EveningFilm>> {
        currentCoroutineContext().ensureActive()
        val marks = scoped.joinToString(",") { "?" }
        val counts = db.readCatalog("SELECT ($YEAR/10)*10 AS d, COUNT(*) FROM movies WHERE sourceId IN ($marks) AND $YEAR BETWEEN 1900 AND 2099 AND length(trim(streamUrl))>0 GROUP BY d",
            scoped.toTypedArray()) { cursor ->
            val out = HashMap<Int, Int>()
            while (cursor.moveToNext()) if (!cursor.isNull(0)) out[cursor.getInt(0)] = cursor.getInt(1)
            out
        }
        val out = HashMap<Int, List<EveningFilm>>()
        for (decade in EveningChannels.pickDecades(counts, EveningChannels.MAX_DECADES + 1)) {
            currentCoroutineContext().ensureActive()
            out[decade] = read("SELECT id,sourceId,remoteId,name,durationSecs,categoryId FROM movies WHERE sourceId IN ($marks) AND $YEAR BETWEEN ? AND ? AND length(trim(streamUrl))>0 ORDER BY id LIMIT ?",
                (scoped + decade.toLong() + (decade + 9).toLong() + (EveningChannels.MAX_FILMS * 2).toLong()).toTypedArray(), forbidden, hidden)
        }
        return out
    }

    private suspend fun read(sql: String, arguments: Array<out Any?>, forbidden: Set<Long>, hidden: Set<String>): List<EveningFilm> =
        db.readCatalog(sql, arguments) { cursor ->
            val out = ArrayList<EveningFilm>()
            while (cursor.moveToNext()) {
                val name = cursor.getString(3)
                val key = "${cursor.getLong(1)}:${if (cursor.isNull(2)) name else cursor.getString(2)}"
                if (key in hidden || !cursor.isNull(5) && cursor.getLong(5) in forbidden) continue
                out += EveningFilm(cursor.getLong(0), name, if (cursor.isNull(4)) null else cursor.getInt(4))
            }
            out
        }

    private companion object {
        /** "Ikväll för dig" loops the newest additions: about two evenings of films. */
        const val TONIGHT_FILMS = 30
        /** A film's release year: the provider's when set, else the one parsed from the title. */
        const val YEAR = "COALESCE(NULLIF(year,0),parsedYear)"
    }
}
