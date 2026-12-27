package tv.own.owntv.features.eveningchannel

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.features.catalog.readCatalog
import tv.own.owntv.features.home.WatchNextRules
import java.time.ZoneId

/**
 * Reads the films for Kvällens kanal from the local catalog only: no network, no metadata fetch.
 * The profile's permissions are applied exactly as browsing applies them: only sources that sync
 * movies for this profile, no hidden, locked or adult categories, no hidden titles.
 * Created by the QA-only section itself, never by Koin, so a standard build never constructs it.
 *
 * "Ikväll för dig" is personal (part 7): picked from the profile's favorites, watch history and resume
 * positions ([EveningTonight]) and frozen per evening-day in [TonightMemory], so its tablå holds still
 * all evening. A frozen film that has left the library (or been hidden) is dropped when read, which
 * moves the rest of that day's tablå; a re-sync that gives films new local ids reorders it too.
 */
internal class EveningChannelStore(
    private val db: OwnTVDatabase,
    private val customize: CustomizationStore,
    private val memory: TonightMemory,
    private val seen: EveningSeenStore? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(db: OwnTVDatabase, customize: CustomizationStore, context: Context) : this(db, customize, TonightMemory(context), EveningSeenStore(context))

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
                (ids + (EveningChannels.MAX_FILMS * 2).toLong()).toTypedArray(), forbidden, hiddenItems).map { it.film }
        }
        // Part 9: a film seen to the end on a channel stays off that channel for a week, counted up to
        // the start of today's evening-day so tonight's tablå holds still.
        val seenEntries = seen?.read(profile).orEmpty()
        val dayStart = EveningSeen.dayStartMs(EveningTonight.dayOf(clock(), ZoneId.systemDefault()), ZoneId.systemDefault())
        fun fresh(key: String, list: List<EveningFilm>) = EveningSeen.withoutSeen(list, EveningSeen.hiddenOn(seenEntries, key, dayStart))
        films.replaceAll { kind, list -> fresh(kind.keyFor(0), list) }
        films[EveningChannelKind.TONIGHT] = tonight(profile, scoped, categories, forbidden, hiddenItems,
            EveningSeen.hiddenOn(seenEntries, EveningChannelKind.TONIGHT.keyFor(0), dayStart))
        val decades = decades(scoped, forbidden, hiddenItems).mapValues { (decade, list) -> fresh(EveningChannelKind.DECADE.keyFor(decade), list) }
        EveningChannels.assemble(films, decades)
    }

    /**
     * "Ikväll för dig": the frozen pick for this profile and evening-day when there is one with enough
     * films still in the library, else a new pick that is then frozen until the next day.
     */
    private suspend fun tonight(
        profile: Long, scoped: List<Long>, categories: List<tv.own.owntv.core.database.entity.CategoryEntity>,
        forbidden: Set<Long>, hidden: Set<String>, seenHere: Set<Long>,
    ): List<EveningFilm> {
        val allowed = categories.mapTo(HashSet()) { it.id } - forbidden
        val names = categories.associate { it.id to it.name }
        val day = EveningTonight.dayOf(clock(), ZoneId.systemDefault())
        val stored = memory.read(profile)
        EveningTonight.frozenFor(stored, day)?.let { keys ->
            val films = resolve(keys, scoped, forbidden, hidden)
            if (films.size >= EveningChannels.MIN_FILMS) return EveningTonight.withReasons(films, stored?.reasons.orEmpty(), names)
        }
        currentCoroutineContext().ensureActive()
        val seed = EveningTonight.seedFor(profile, day)
        val type = MediaType.MOVIE.name
        // The profile's movies: favorites, then watch history, then resume positions; few rows, all indexed by profile.
        val signals = ArrayList<TasteSignal>()
        val excluded = HashSet<Long>(seenHere)
        db.readCatalog("SELECT f.itemId,m.categoryId FROM favorites f JOIN movies m ON m.id=f.itemId WHERE f.profileId=? AND f.mediaType=? ORDER BY f.addedAt DESC LIMIT ?",
            arrayOf<Any>(profile, type, SIGNAL_ROWS)) { cursor ->
            while (cursor.moveToNext()) signals += TasteSignal(cursor.getLong(0), if (cursor.isNull(1)) null else cursor.getLong(1), EveningTonight.FAVORITE)
        }
        db.readCatalog("SELECT h.itemId,m.categoryId FROM watch_history h JOIN movies m ON m.id=h.itemId WHERE h.profileId=? AND h.mediaType=? ORDER BY h.watchedAt DESC LIMIT ?",
            arrayOf<Any>(profile, type, SIGNAL_ROWS)) { cursor ->
            while (cursor.moveToNext()) {
                excluded += cursor.getLong(0)
                signals += TasteSignal(cursor.getLong(0), if (cursor.isNull(1)) null else cursor.getLong(1), EveningTonight.WATCHED)
            }
        }
        db.readCatalog("SELECT p.itemId,m.categoryId,p.positionMs,p.durationMs FROM playback_progress p JOIN movies m ON m.id=p.itemId WHERE p.profileId=? AND p.mediaType=? ORDER BY p.updatedAt DESC LIMIT ?",
            arrayOf<Any>(profile, type, SIGNAL_ROWS)) { cursor ->
            while (cursor.moveToNext()) {
                excluded += cursor.getLong(0)
                val weight = if (WatchNextRules.isFinished(cursor.getLong(2), cursor.getLong(3))) EveningTonight.FINISHED else EveningTonight.WATCHED
                signals += TasteSignal(cursor.getLong(0), if (cursor.isNull(1)) null else cursor.getLong(1), weight)
            }
        }
        val personal = EveningTonight.enoughHistory(signals)
        val taste = EveningTonight.taste(signals, forbidden).filterKeys { it in allowed }
        val candidates = HashMap<Long, List<EveningFilm>>()
        if (personal) for (category in EveningTonight.topCategories(taste)) {
            currentCoroutineContext().ensureActive()
            // Unseen and not started: the same indexed lookups the history and resume rows are keyed by.
            candidates[category] = read("SELECT id,sourceId,remoteId,name,durationSecs,categoryId FROM movies WHERE categoryId=? AND length(trim(streamUrl))>0 " +
                "AND NOT EXISTS (SELECT 1 FROM watch_history h WHERE h.profileId=? AND h.mediaType=? AND h.itemId=movies.id) " +
                "AND NOT EXISTS (SELECT 1 FROM playback_progress p WHERE p.profileId=? AND p.mediaType=? AND p.itemId=movies.id) ORDER BY addedAt DESC, id DESC LIMIT ?",
                arrayOf<Any>(category, profile, type, profile, type, EveningTonight.PER_CATEGORY), forbidden, hidden).map { it.film }
        }
        currentCoroutineContext().ensureActive()
        val marks = scoped.joinToString(",") { "?" }
        val recent = read("SELECT id,sourceId,remoteId,name,durationSecs,categoryId FROM movies WHERE sourceId IN ($marks) AND length(trim(streamUrl))>0 ORDER BY addedAt DESC, id DESC LIMIT ?",
            (scoped + (EveningTonight.FILMS * 4).toLong()).toTypedArray(), forbidden, hidden)
        val keys = HashMap<Long, String>()
        recent.forEach { keys[it.film.id] = it.key }
        val picked = EveningTonight.pick(taste, candidates, recent.map { it.film }, excluded, personal, seed)
        // Candidates carry no key yet: read them back by id along with nothing else (one small query).
        val missing = picked.filter { it.id !in keys }.map { it.id }
        if (missing.isNotEmpty()) {
            val idMarks = missing.joinToString(",") { "?" }
            db.readCatalog("SELECT id,sourceId,remoteId,name FROM movies WHERE id IN ($idMarks)", missing.toTypedArray()) { cursor ->
                while (cursor.moveToNext()) keys[cursor.getLong(0)] = EveningTonight.keyOf(cursor.getLong(1), if (cursor.isNull(2)) null else cursor.getString(2), cursor.getString(3))
            }
        }
        // Part 9: the categories the pick drew on, frozen with it, give each film its "because you like" line.
        val reasons = if (personal) EveningTonight.topCategories(taste) else emptyList()
        memory.write(profile, TonightPick(day, seed, picked.mapNotNull { keys[it.id] }, reasons))
        return EveningTonight.withReasons(picked, reasons, names)
    }

    /** The frozen films still in the library, in their frozen order; one indexed query per source. */
    private suspend fun resolve(keys: List<String>, scoped: List<Long>, forbidden: Set<Long>, hidden: Set<String>): List<EveningFilm> {
        val bySource = keys.mapNotNull { EveningTonight.splitKey(it) }.filter { it.first in scoped }.groupBy({ it.first }, { it.second })
        val found = HashMap<String, EveningFilm>()
        for ((source, ids) in bySource) {
            currentCoroutineContext().ensureActive()
            val marks = ids.joinToString(",") { "?" }
            read("SELECT id,sourceId,remoteId,name,durationSecs,categoryId FROM movies WHERE sourceId=? AND (remoteId IN ($marks) OR (remoteId IS NULL AND name IN ($marks))) AND length(trim(streamUrl))>0",
                (listOf<Any>(source) + ids + ids).toTypedArray(), forbidden, hidden).forEach { found.putIfAbsent(it.key, it.film) }
        }
        return keys.mapNotNull { found[it] }.distinctBy { it.id }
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
                (scoped + decade.toLong() + (decade + 9).toLong() + (EveningChannels.MAX_FILMS * 2).toLong()).toTypedArray(), forbidden, hidden).map { it.film }
        }
        return out
    }

    private class Keyed(val film: EveningFilm, val key: String)

    private suspend fun read(sql: String, arguments: Array<out Any?>, forbidden: Set<Long>, hidden: Set<String>): List<Keyed> =
        db.readCatalog(sql, arguments) { cursor ->
            val out = ArrayList<Keyed>()
            while (cursor.moveToNext()) {
                val name = cursor.getString(3)
                val key = EveningTonight.keyOf(cursor.getLong(1), if (cursor.isNull(2)) null else cursor.getString(2), name)
                if (key in hidden || !cursor.isNull(5) && cursor.getLong(5) in forbidden) continue
                // The tile, guide and player show the cleaned title ("Hotel Transylvania", not "… [2012] [SE]").
                out += Keyed(EveningFilm(cursor.getLong(0), tv.own.owntv.features.metadata.VodTitles.display(name), if (cursor.isNull(4)) null else cursor.getInt(4), if (cursor.isNull(5)) null else cursor.getLong(5)), key)
            }
            out
        }

    private companion object {
        /** At most this many favorite, history and resume rows each feed the taste. */
        const val SIGNAL_ROWS = 200L
        /** A film's release year: the provider's when set, else the one parsed from the title. */
        const val YEAR = "COALESCE(NULLIF(year,0),parsedYear)"
    }
}

/**
 * The frozen "Ikväll för dig" per profile: one entry each, overwritten when a new evening-day is
 * picked, so it never grows. Read and written on IO by [EveningChannelStore] only.
 */
internal class TonightMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mintv_evening_tonight", Context.MODE_PRIVATE)
    private fun key(profile: Long) = "tonight_$profile"

    fun read(profile: Long): TonightPick? = EveningTonight.decode(prefs.getString(key(profile), null))

    fun write(profile: Long, pick: TonightPick) {
        prefs.edit().putString(key(profile), EveningTonight.encode(pick)).apply()
    }
}
