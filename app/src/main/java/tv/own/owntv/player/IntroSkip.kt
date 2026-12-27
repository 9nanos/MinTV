package tv.own.owntv.player

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lärd introhoppning (F8). MinTV watches the viewer's own jumps at the start of a series' episodes; once
 * two episodes were skipped forward to the same place, the third skips its intro by itself. Seeking back
 * right after an automatic skip forgets the series. Pure rules here; the player overlay feeds them.
 */
internal data class IntroJump(val episodeKey: String, val fromMs: Long, val toMs: Long)

internal data class IntroWindow(val fromMs: Long, val toMs: Long)

internal object IntroRules {
    /** A jump counts only from inside the first minutes, after the episode has really started. */
    const val LATEST_FROM_MS = 6 * 60_000L
    const val EARLIEST_FROM_MS = 3_000L
    const val MIN_JUMP_MS = 20_000L
    const val MAX_JUMP_MS = 150_000L
    /** Two landings this close are the same end of the intro. */
    const val SAME_END_MS = 12_000L
    /** Back within this long after an automatic skip = the viewer did not want it. */
    const val REGRET_MS = 10_000L
    /** An automatic skip starts a little before the earliest learned start. */
    const val LEAD_MS = 3_000L
    const val MAX_JUMPS = 6

    /** A position change of [fromMs] → [toMs] in one sample that looks like skipping an intro. */
    fun isIntroJump(fromMs: Long, toMs: Long): Boolean {
        val jump = toMs - fromMs
        return fromMs in EARLIEST_FROM_MS..LATEST_FROM_MS && jump in MIN_JUMP_MS..MAX_JUMP_MS
    }

    /** Keeps one jump per episode (the latest) and the newest [MAX_JUMPS]. */
    fun record(jumps: List<IntroJump>, jump: IntroJump): List<IntroJump> =
        (jumps.filterNot { it.episodeKey == jump.episodeKey } + jump).takeLast(MAX_JUMPS)

    /**
     * The learned intro: the latest two or more episodes whose jumps land within [SAME_END_MS] of each
     * other. Null until then.
     */
    fun learned(jumps: List<IntroJump>): IntroWindow? {
        if (jumps.size < 2) return null
        val latest = jumps.last()
        val agreeing = jumps.filter { kotlin.math.abs(it.toMs - latest.toMs) <= SAME_END_MS }
        if (agreeing.map { it.episodeKey }.distinct().size < 2) return null
        val ends = agreeing.map { it.toMs }.sorted()
        return IntroWindow((agreeing.minOf { it.fromMs } - LEAD_MS).coerceAtLeast(0L), ends[ends.size / 2])
    }

    /** Whether to skip now, at [positionMs] of an episode whose intro is [window]. */
    fun shouldSkip(window: IntroWindow, positionMs: Long): Boolean =
        positionMs >= window.fromMs && positionMs < window.toMs - MIN_JUMP_MS / 2
}

/**
 * Adds up a burst of seek presses into one jump. With the default 10 s seek step a single press never
 * reaches [IntroRules.MIN_JUMP_MS], so presses less than [BURST_MS] apart count as one jump from where the
 * burst started to where it landed. Normal playback (a sample less than [SEEK_MIN_MS] ahead) is not a seek.
 */
internal class SeekBurst {
    private var startMs = -1L
    private var landedMs = -1L
    private var lastSeekAt = 0L

    /**
     * Feeds one position sample. Returns the finished burst (from → to) once it has been quiet for
     * [BURST_MS], otherwise null. A seek backwards ends the burst without a result.
     */
    fun onSample(prevMs: Long, posMs: Long, nowMs: Long): Pair<Long, Long>? {
        val delta = posMs - prevMs
        when {
            delta >= SEEK_MIN_MS -> {
                if (startMs < 0 || nowMs - lastSeekAt >= BURST_MS) startMs = prevMs
                landedMs = posMs; lastSeekAt = nowMs
                return null
            }
            delta <= -SEEK_MIN_MS -> { reset(); return null }
        }
        if (startMs >= 0 && nowMs - lastSeekAt >= BURST_MS) {
            val jump = startMs to landedMs
            reset()
            return jump
        }
        return null
    }

    fun pending(): Boolean = startMs >= 0

    private fun reset() { startMs = -1L; landedMs = -1L }

    companion object {
        const val BURST_MS = 2_500L
        const val SEEK_MIN_MS = 2_500L
    }
}

/**
 * Watches the moments after an automatic skip to [targetMs] for the viewer seeking back, which means they
 * wanted the intro. The player seeks asynchronously (mpv in particular keeps reporting the old position for
 * a sample or two), so nothing counts until the position has landed near the target; before that a sample
 * behind the target is the old position, not the viewer. From landing, a seek back (one press of the 10 s
 * step is enough) within [IntroRules.REGRET_MS] that ends before the target is regret.
 */
internal class SkipRegret(private val targetMs: Long) {
    private var landedAt = -1L

    /** Feeds one position sample; true once the viewer seeked back after the skip landed. */
    fun onSample(prevMs: Long, posMs: Long, nowMs: Long): Boolean {
        if (landedAt < 0) {
            if (posMs >= targetMs - LAND_MS) landedAt = nowMs
            return false
        }
        return nowMs - landedAt < IntroRules.REGRET_MS &&
            posMs - prevMs <= -SeekBurst.SEEK_MIN_MS &&
            posMs < targetMs
    }

    private companion object {
        /** mpv seeks in whole seconds, so the landing can fall short of the target by under a second. */
        const val LAND_MS = 2_500L
    }
}

/** Learned jumps per series, shared by the household (an intro is the show's, not the viewer's). */
internal class IntroStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun jumps(seriesKey: String): List<IntroJump> = runCatching {
        val array = JSONArray(prefs.getString(KEY_PREFIX + seriesKey, null) ?: return emptyList())
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            IntroJump(o.optString(KEY_EPISODE), o.optLong(KEY_FROM), o.optLong(KEY_TO)).takeIf { it.episodeKey.isNotEmpty() }
        }
    }.getOrDefault(emptyList())

    fun save(seriesKey: String, jumps: List<IntroJump>) {
        val array = JSONArray()
        jumps.forEach { array.put(JSONObject().put(KEY_EPISODE, it.episodeKey).put(KEY_FROM, it.fromMs).put(KEY_TO, it.toMs)) }
        prefs.edit().putString(KEY_PREFIX + seriesKey, array.toString()).apply()
    }

    fun forget(seriesKey: String) { prefs.edit().remove(KEY_PREFIX + seriesKey).apply() }

    private companion object {
        const val PREFS = "mintv_intro_skip"
        const val KEY_PREFIX = "series_"
        const val KEY_EPISODE = "ep"
        const val KEY_FROM = "from"
        const val KEY_TO = "to"
    }
}
