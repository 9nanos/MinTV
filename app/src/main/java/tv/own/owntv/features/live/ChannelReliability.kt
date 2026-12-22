package tv.own.owntv.features.live

import android.content.Context
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity

/** What happened to one channel version once: it held, it kept buffering, or its stream failed. */
internal enum class ReliabilityEvent(val code: Char) { HELD('h'), STALL('s'), FAIL('f') }

/** One remembered event and when it happened (wall clock, so it survives a restart). */
internal data class ReliabilityMark(val atMs: Long, val event: ReliabilityEvent)

/**
 * F9, kanalens pålitlighetsminne (idérunda 3): the same channel often comes in three or four versions,
 * and the one that broke up last night tends to break up again. MinTV remembers, per version, when it
 * held and when it failed or kept buffering, and lets that order "Sources" and the reserve stream, so
 * the steady version is tried first and the troubled one last.
 *
 * Kept small and forgiving: [WINDOW_MS] of history, at most [MAX_EVENTS] marks per version, a held
 * stream counts at most once per [HELD_GAP_MS] and at most [MAX_HELD_COUNTED] times, so a version
 * that once had a bad evening recovers within days. Pure: the clock is passed in.
 */
internal object ChannelReliability {
    const val WINDOW_MS = 14L * 24 * 60 * 60 * 1000
    const val HELD_GAP_MS = 6L * 60 * 60 * 1000
    const val MAX_EVENTS = 12
    const val MAX_HELD_COUNTED = 3
    const val MAX_CHANNELS = 300

    enum class Verdict { HOLDS, TROUBLED }

    fun record(marks: List<ReliabilityMark>, now: Long, event: ReliabilityEvent): List<ReliabilityMark> {
        val recent = marks.filter { now - it.atMs in 0..WINDOW_MS }
        val last = recent.lastOrNull()
        // A version that keeps playing would otherwise write a "held" every tune; once per gap is plenty.
        if (event == ReliabilityEvent.HELD && last?.event == ReliabilityEvent.HELD && now - last.atMs < HELD_GAP_MS) return recent
        return (recent + ReliabilityMark(now, event)).takeLast(MAX_EVENTS)
    }

    /** Higher is steadier: held streams up, a failure twice as heavy as a stall. 0 when nothing is known. */
    fun score(marks: List<ReliabilityMark>, now: Long): Int {
        val recent = marks.filter { now - it.atMs in 0..WINDOW_MS }
        val held = recent.count { it.event == ReliabilityEvent.HELD }.coerceAtMost(MAX_HELD_COUNTED)
        return held - 2 * recent.count { it.event == ReliabilityEvent.FAIL } - recent.count { it.event == ReliabilityEvent.STALL }
    }

    /** A word for the Sources list, only when the history says something clear. */
    fun verdict(marks: List<ReliabilityMark>, now: Long): Verdict? {
        val recent = marks.filter { now - it.atMs in 0..WINDOW_MS }
        val trouble = recent.count { it.event != ReliabilityEvent.HELD }
        val held = recent.count { it.event == ReliabilityEvent.HELD }
        return when {
            trouble >= 2 && score(recent, now) <= -2 -> Verdict.TROUBLED
            trouble == 0 && held >= 2 -> Verdict.HOLDS
            else -> null
        }
    }

    /** [items] steadiest first; equal scores keep their order (best picture first, as Sources lists them). */
    fun <T> order(items: List<T>, score: (T) -> Int): List<T> = items.sortedByDescending(score)

    fun encode(marks: List<ReliabilityMark>): String = marks.joinToString(",") { "${it.event.code}${it.atMs}" }

    fun decode(raw: String?): List<ReliabilityMark> = raw.orEmpty().split(',').mapNotNull { part ->
        val event = ReliabilityEvent.entries.firstOrNull { it.code == part.firstOrNull() } ?: return@mapNotNull null
        part.drop(1).toLongOrNull()?.let { ReliabilityMark(it, event) }
    }

    /** Which stored versions to forget so at most [MAX_CHANNELS] remain: those heard from longest ago. */
    fun overflow(lastSeen: Map<String, Long>): List<String> =
        if (lastSeen.size <= MAX_CHANNELS) emptyList()
        else lastSeen.entries.sortedBy { it.value }.take(lastSeen.size - MAX_CHANNELS).map { it.key }
}

/**
 * Where [ChannelReliability] keeps its marks: one SharedPreferences entry per channel version, keyed by
 * the provider's own id ([CustomizeKeys.channel]) so a reshuffled channel list keeps its history.
 * Opened lazily and read off the main thread by its callers.
 */
internal class ChannelReliabilityStore(context: Context) {
    private val app = context.applicationContext
    private val prefs by lazy { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private fun key(ch: ChannelEntity) = KEY_PREFIX + CustomizeKeys.channel(ch)

    fun marks(ch: ChannelEntity): List<ReliabilityMark> = ChannelReliability.decode(prefs.getString(key(ch), null))

    fun score(ch: ChannelEntity, now: Long = System.currentTimeMillis()): Int = ChannelReliability.score(marks(ch), now)

    fun verdict(ch: ChannelEntity, now: Long = System.currentTimeMillis()) = ChannelReliability.verdict(marks(ch), now)

    @Synchronized
    fun record(ch: ChannelEntity, event: ReliabilityEvent, now: Long = System.currentTimeMillis()) {
        val before = marks(ch)
        val after = ChannelReliability.record(before, now, event)
        if (after == before) return
        val edit = prefs.edit().putString(key(ch), ChannelReliability.encode(after))
        val lastSeen = prefs.all.mapNotNull { (k, v) ->
            if (!k.startsWith(KEY_PREFIX)) null else ChannelReliability.decode(v as? String).lastOrNull()?.let { k to it.atMs }
        }.toMap() + (key(ch) to now)
        ChannelReliability.overflow(lastSeen).forEach { edit.remove(it) }
        edit.apply()
    }

    private companion object {
        const val PREFS = "mintv_channel_reliability"
        const val KEY_PREFIX = "c|"
    }
}

/**
 * F9 in "Sources": the versions steadiest first and a word on those with a clear history. Only in the
 * build where the reserve stream runs ([ReserveStream.enabledByDefault]); elsewhere [sources] unchanged.
 */
internal fun reliableSources(
    sources: tv.own.owntv.player.HudSources,
    store: ChannelReliabilityStore,
    enabled: Boolean = ReserveStream.enabledByDefault(tv.own.owntv.BuildConfig.FLAVOR),
): tv.own.owntv.player.HudSources {
    if (!enabled) return sources
    return tv.own.owntv.player.HudSources(
        load = {
            val now = System.currentTimeMillis()
            ChannelReliability.order(sources.load()) { store.score(it.channel, now) }
        },
        playingId = sources.playingId,
        onPick = sources.onPick,
        noteFor = { ch ->
            when (store.verdict(ch)) {
                ChannelReliability.Verdict.HOLDS -> tv.own.owntv.player.HudSourceNote(tv.own.owntv.R.string.mintv_source_holds, steady = true)
                ChannelReliability.Verdict.TROUBLED -> tv.own.owntv.player.HudSourceNote(tv.own.owntv.R.string.mintv_source_troubled, steady = false)
                null -> null
            }
        },
    )
}
