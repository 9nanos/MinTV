package tv.own.owntv.features.eveningchannel

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/** A film the profile saw to the end on one evening channel ([channelKey] is [EveningChannel.key]), and when. */
internal data class SeenFilm(val channelKey: String, val filmId: Long, val atMs: Long)

/**
 * The week memory (part 9, QA): a film seen to the end on an evening channel stays off that channel
 * for [WEEK_MS]. Pure: no Android, no clock, so the window, the fallback and the stored form are unit
 * tested. Evening plays write no watch history (part 3), so this is the only record of them.
 *
 * The window ends where today's evening-day starts ([dayStartMs]), not now: a film seen tonight leaves
 * its channel tomorrow, so the tablå never moves while the evening runs.
 */
internal object EveningSeen {
    const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
    /** The film counts as seen only when the viewer was there from at most this far into it. */
    const val SEEN_FROM_FRACTION = 0.5
    /** At most this many entries per profile: a week of evenings with room to spare. */
    const val MAX_ENTRIES = 300

    /** When the evening-day [day] ([EveningTonight.dayOf]) starts, in epoch ms. */
    fun dayStartMs(day: Long, zone: ZoneId): Long =
        LocalDate.ofEpochDay(day).atTime(EveningTonight.DAY_BREAK_HOUR, 0).atZone(zone).toInstant().toEpochMilli()

    /** Whether a film that played to its end counts as seen: the viewer joined it at [firstPositionMs] or earlier in it. */
    fun countsAsSeen(firstPositionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && firstPositionMs >= 0 && firstPositionMs <= durationMs * SEEN_FROM_FRACTION

    /** [entries] with [entry] added; entries older than a week and a day before [nowMs] are dropped, newest kept. */
    fun record(entries: List<SeenFilm>, entry: SeenFilm, nowMs: Long): List<SeenFilm> =
        (entries.filter { it.atMs >= nowMs - WEEK_MS - DAY_MS && !(it.channelKey == entry.channelKey && it.filmId == entry.filmId) } + entry)
            .sortedBy { it.atMs }.takeLast(MAX_ENTRIES)

    /** The films kept off [channelKey] on the evening-day that starts at [dayStartMs]: seen in the week before it. */
    fun hiddenOn(entries: List<SeenFilm>, channelKey: String, dayStartMs: Long): Set<Long> =
        entries.filter { it.channelKey == channelKey && it.atMs < dayStartMs && it.atMs >= dayStartMs - WEEK_MS }.mapTo(HashSet()) { it.filmId }

    /**
     * [films] without the [hidden] ones. When that leaves fewer than [min], the hidden films come back
     * in their order until there are [min]: a small channel keeps going rather than going dark.
     */
    fun withoutSeen(films: List<EveningFilm>, hidden: Set<Long>, min: Int = EveningChannels.MIN_FILMS): List<EveningFilm> {
        if (hidden.isEmpty()) return films
        val fresh = films.filter { it.id !in hidden }
        if (fresh.size >= min) return fresh
        val back = films.filter { it.id in hidden }.take(min - fresh.size).mapTo(HashSet()) { it.id }
        return films.filter { it.id !in hidden || it.id in back }
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val FIELD = '\u001F'
    private const val ITEM = '\u001E'

    /** The entries as one stored string. Channel keys hold no control characters. */
    fun encode(entries: List<SeenFilm>): String =
        entries.joinToString(ITEM.toString()) { "${it.channelKey}$FIELD${it.filmId}$FIELD${it.atMs}" }

    /** The stored entries; an unreadable entry is skipped, never the whole list. */
    fun decode(raw: String?): List<SeenFilm> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split(ITEM).mapNotNull { item ->
            val parts = item.split(FIELD)
            if (parts.size != 3 || parts[0].isEmpty()) return@mapNotNull null
            val id = parts[1].toLongOrNull() ?: return@mapNotNull null
            val at = parts[2].toLongOrNull() ?: return@mapNotNull null
            SeenFilm(parts[0], id, at)
        }
    }
}

/**
 * Where [EveningSeen] entries are kept, per profile. The preferences are opened on first use, so a
 * standard build (no evening channels) that constructs this never touches them.
 */
internal class EveningSeenStore(context: Context) {
    private val app = context.applicationContext
    private val prefs by lazy { app.getSharedPreferences("mintv_evening_seen", Context.MODE_PRIVATE) }
    private fun key(profile: Long) = "seen_$profile"

    fun read(profile: Long): List<SeenFilm> = EveningSeen.decode(prefs.getString(key(profile), null))

    @Synchronized
    fun record(profile: Long, entry: SeenFilm, nowMs: Long) {
        prefs.edit().putString(key(profile), EveningSeen.encode(EveningSeen.record(read(profile), entry, nowMs))).apply()
    }
}
