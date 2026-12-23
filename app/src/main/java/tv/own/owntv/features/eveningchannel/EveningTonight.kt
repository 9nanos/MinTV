package tv.own.owntv.features.eveningchannel

import java.time.Instant
import java.time.ZoneId

/** One thing the profile did with a film, and how much it says about taste ([EveningTonight.FAVORITE] and so on). */
internal data class TasteSignal(val filmId: Long, val categoryId: Long?, val weight: Int)

/**
 * A frozen "Ikväll för dig": the evening-day it was picked for, its seed, its films' stable keys in order
 * and (part 9) the categories the pick drew on, strongest first, for the "because you like" line.
 */
internal data class TonightPick(val day: Long, val seed: Long, val keys: List<String>, val reasons: List<Long> = emptyList())

/**
 * "Ikväll för dig" (part 7, QA): the films picked for one profile and one evening-day. Pure: no Android,
 * no clock, no I/O, so the taste, the pick, the fallback and the day boundary are unit tested.
 *
 * Taste is the profile's movie categories weighted by favorites, finished films and other watched
 * films. The pick takes films the profile has not seen from the strongest categories, in shares by
 * weight, and fills up with the newest additions. With too little history it is the newest additions,
 * as before. The pick is frozen per evening-day ([dayOf], from [DAY_BREAK_HOUR] to the same hour the
 * next day) so the tablå never moves while a film runs, whatever the profile watches meanwhile.
 */
internal object EveningTonight {
    /** About two evenings of films. */
    const val FILMS = 30
    /** Fewer distinct watched or favorite films than this is no taste: the channel is the newest additions. */
    const val MIN_SIGNALS = 3
    /** The evening-day starts at this local hour, so a late film after midnight still belongs to the evening. */
    const val DAY_BREAK_HOUR = 5
    const val FAVORITE = 3
    const val FINISHED = 2
    const val WATCHED = 1
    /** At most this many categories feed the pick: the profile's strongest. */
    const val MAX_CATEGORIES = 6
    /** Films read per category, newest first, before the day's seed picks among them. */
    const val PER_CATEGORY = 60

    /** The evening-day of [atMs] in [zone] (an epoch day): it changes at [DAY_BREAK_HOUR] local time, not at midnight. */
    fun dayOf(atMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(atMs).atZone(zone).minusHours(DAY_BREAK_HOUR.toLong()).toLocalDate().toEpochDay()

    /** The pick's seed: one per profile and evening-day. */
    fun seedFor(profile: Long, day: Long): Long = EveningSchedule.seedOf("${EveningChannelKind.TONIGHT.seedKey}:$profile:$day")

    /**
     * Category weights: each film counts once, with its strongest signal (a favorite that was also
     * finished counts as a favorite). Films with no category and [forbidden] categories are left out.
     */
    fun taste(signals: List<TasteSignal>, forbidden: Set<Long> = emptySet()): Map<Long, Int> {
        val perFilm = HashMap<Long, TasteSignal>()
        for (signal in signals) {
            val known = perFilm[signal.filmId]
            if (known == null || signal.weight > known.weight || known.categoryId == null) perFilm[signal.filmId] = signal
        }
        val out = HashMap<Long, Int>()
        for (signal in perFilm.values) {
            val category = signal.categoryId ?: continue
            if (category in forbidden) continue
            out[category] = (out[category] ?: 0) + signal.weight
        }
        return out
    }

    /** Whether there is enough to go on: at least [MIN_SIGNALS] distinct films watched or made favorites. */
    fun enoughHistory(signals: List<TasteSignal>): Boolean = signals.mapTo(HashSet()) { it.filmId }.size >= MIN_SIGNALS

    /** The strongest categories, heaviest first (ties: the lower id, so the answer is stable). */
    fun topCategories(taste: Map<Long, Int>, limit: Int = MAX_CATEGORIES): List<Long> =
        taste.entries.filter { it.value > 0 }
            .sortedWith(compareByDescending<Map.Entry<Long, Int>> { it.value }.thenBy { it.key })
            .take(limit).map { it.key }

    /**
     * The day's films. [candidates] are unseen films per category (any order), [recent] the newest
     * additions newest first, [excluded] the films the profile has seen or is watching. With
     * [personal] each of the strongest categories gets a share of [count] by weight, drawn with
     * [seed] among its candidates; whatever is left is filled with the newest unseen additions, then
     * with more of the categories' films. Without it the pick is the newest unseen additions. If that
     * still leaves fewer than [min], seen additions are let back in, so a small library keeps its channel.
     */
    fun pick(
        taste: Map<Long, Int>,
        candidates: Map<Long, List<EveningFilm>>,
        recent: List<EveningFilm>,
        excluded: Set<Long>,
        personal: Boolean,
        seed: Long,
        count: Int = FILMS,
        min: Int = EveningChannels.MIN_FILMS,
    ): List<EveningFilm> {
        val out = LinkedHashMap<Long, EveningFilm>()
        fun add(film: EveningFilm) { if (out.size < count && film.id !in out) out[film.id] = film }
        val leftovers = ArrayList<EveningFilm>()
        if (personal) {
            val top = topCategories(taste)
            val total = top.sumOf { taste.getValue(it) }.coerceAtLeast(1)
            for (category in top) {
                val pool = EveningSchedule.order(candidates[category].orEmpty().filter { it.id !in excluded }, seed xor category)
                val share = Math.round(count.toDouble() * taste.getValue(category) / total).toInt().coerceAtLeast(1)
                var taken = 0
                for (film in pool) {
                    if (taken < share && out.size < count && film.id !in out) { add(film); taken++ } else leftovers += film
                }
            }
        }
        recent.filter { it.id !in excluded }.forEach(::add)
        leftovers.forEach(::add)
        if (out.size < min) recent.forEach(::add)
        return out.values.toList()
    }

    private const val FIELD = '\u001F'
    private const val ITEM = '\u001E'

    /** The pick as one stored string. Keys hold no control characters (they are provider ids and titles). */
    fun encode(pick: TonightPick): String =
        "${pick.day}$FIELD${pick.seed}$FIELD${pick.keys.joinToString(ITEM.toString())}$FIELD${pick.reasons.joinToString(ITEM.toString())}"

    /** The stored pick, or null for nothing stored or anything unreadable (it is then picked again). */
    fun decode(raw: String?): TonightPick? {
        if (raw.isNullOrEmpty()) return null
        val parts = raw.split(FIELD)
        // Three fields before part 9 (no reasons), four since.
        if (parts.size != 3 && parts.size != 4) return null
        val day = parts[0].toLongOrNull() ?: return null
        val seed = parts[1].toLongOrNull() ?: return null
        val keys = if (parts[2].isEmpty()) emptyList() else parts[2].split(ITEM)
        val reasons = parts.getOrNull(3)?.takeIf { it.isNotEmpty() }?.split(ITEM)?.mapNotNull { it.toLongOrNull() }.orEmpty()
        return TonightPick(day, seed, keys, reasons)
    }

    /**
     * [films] with their "because you like" line (part 9): a film whose category is one of the pick's
     * [reasons] gets that category's shown name ([names] are the provider's, cleaned like titles); any
     * other film, such as one filled in from the newest additions, gets none.
     */
    fun withReasons(films: List<EveningFilm>, reasons: List<Long>, names: Map<Long, String>): List<EveningFilm> {
        if (reasons.isEmpty()) return films
        val wanted = reasons.toHashSet()
        return films.map { film ->
            val category = film.categoryId?.takeIf { it in wanted } ?: return@map film
            val name = names[category]?.let(tv.own.owntv.features.metadata.VodTitles::display)?.takeIf { it.isNotBlank() } ?: return@map film
            film.copy(reason = name)
        }
    }

    /** The stored keys to use on [day], or null when the stored pick is from another day (or there is none). */
    fun frozenFor(stored: TonightPick?, day: Long): List<String>? = stored?.takeIf { it.day == day && it.keys.isNotEmpty() }?.keys

    /** A film's stable key, the same as hidden titles use: "sourceId:remoteId", or the name when there is no remote id. */
    fun keyOf(sourceId: Long, remoteId: String?, name: String): String = "$sourceId:${remoteId ?: name}"

    /** The source and the remote id (or name) of a stable key; null for a malformed key. */
    fun splitKey(key: String): Pair<Long, String>? {
        val at = key.indexOf(':')
        if (at <= 0) return null
        val source = key.substring(0, at).toLongOrNull() ?: return null
        return source to key.substring(at + 1)
    }
}
