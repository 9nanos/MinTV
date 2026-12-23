package tv.own.owntv.player

import android.content.Context

/**
 * Smart buffer for live TV: a channel that keeps stalling gets a reserve of its own, and keeps it.
 *
 * Why a pre-roll and not a deeper buffer: a raw live stream arrives at its own pace, so a deeper
 * `minBuffer` alone never fills — playback started one second behind the live edge stays one second
 * behind it. The only way to hold a reserve is to start later, which is exactly the "Pre-buffer" a user
 * can already set per playlist. This picks it per channel instead, from what the channel has done:
 *
 * - **Healthy channels** (no entry): no pre-roll, so zapping is exactly as fast as before.
 * - **Grow** one level ([LEVELS_SECS]: 5 s, then 10 s) after [STALLS_TO_GROW] stalls within
 *   [STALL_WINDOW_MS] of one tune. It takes effect on the next tune of that channel.
 * - **Not when starved:** if the stream arrived well below its declared bitrate ([starved]), a reserve
 *   cannot help (it would drain as fast as it fills); the reserve stream or a lower quality is the fix.
 * - **Shrink** one level once the channel has played without a stall for [SHRINK_AFTER_MS].
 * - **A user's choice wins:** the engine only asks when neither the playlist nor Settings set a pre-roll.
 *
 * Memory stays bounded: the pre-roll is time, but the engine's byte cap
 * ([LiveBuffer.targetBufferBytes], 2× on low-RAM devices) still binds a 4K channel, and the existing
 * re-buffer-flap detector drops a pre-roll a stream cannot reach.
 *
 * **The box, not the provider (the other 10 %):** when ExoPlayer on this box drops frames faster than it
 * shows them on a channel, the engine already hands that tune to mpv. [onExoCannotKeepUp] remembers it,
 * so the channel's next tunes start on mpv directly for [ENGINE_LESSON_MS] instead of stuttering first.
 * A pin or an "only" setting the user chose still wins ([LiveRouting]).
 *
 * The rule is pure ([Rule]); [SteadyBuffer] keeps it per channel in SharedPreferences, at most
 * [MAX_CHANNELS] channels.
 */
class SteadyBuffer(context: Context) {
    private val prefs by lazy { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    /** Stall times of the channel being watched, this process only: a new tune starts the count again. */
    private val recentStalls = HashMap<String, ArrayDeque<Long>>()

    /** Load the file off the main thread, so the first tune's [prerollSecs] does not read the disk. */
    fun warm() { prefs.all }

    /** The pre-roll [channelKey] has earned, in seconds; 0 for a channel with no history. */
    @Synchronized
    fun prerollSecs(channelKey: String?): Int = channelKey?.let { Rule.secs(read(it).level) } ?: 0

    /** A played channel stalled at [nowMs] (wall clock). [starved]: it arrived well below its bitrate. */
    @Synchronized
    fun onStall(channelKey: String?, nowMs: Long, starved: Boolean): Int? {
        val key = channelKey ?: return null
        val stalls = recentStalls.getOrPut(key) { ArrayDeque() }
        stalls.addLast(nowMs)
        while (stalls.isNotEmpty() && nowMs - stalls.first() > STALL_WINDOW_MS) stalls.removeFirst()
        val before = read(key)
        val after = Rule.afterStall(before, stalls.size, nowMs, starved)
        if (after.level > before.level) stalls.clear()
        if (after != before) write(key, after)
        return if (after.level != before.level) Rule.secs(after.level) else null
    }

    /** The channel has played steadily for a while (the engine's healthy mark), at [nowMs]. */
    @Synchronized
    fun onHealthy(channelKey: String?, nowMs: Long): Int? {
        val key = channelKey ?: return null
        val before = read(key)
        val after = Rule.afterHealthy(before, nowMs)
        if (after == before) return null
        if (after.level == 0 && !Rule.startsOnMpv(after, nowMs)) prefs.edit().remove(key).apply() else write(key, after)
        return Rule.secs(after.level)
    }

    /** Whether [channelKey]'s next tune should start on mpv: ExoPlayer could not keep up with it lately. */
    @Synchronized
    fun startsOnMpv(channelKey: String?, nowMs: Long): Boolean =
        channelKey != null && Rule.startsOnMpv(read(channelKey), nowMs)

    /** ExoPlayer on this box could not keep up with [channelKey]'s picture at [nowMs] (wall clock). */
    @Synchronized
    fun onExoCannotKeepUp(channelKey: String?, nowMs: Long): Boolean {
        val key = channelKey ?: return false
        val before = read(key)
        val known = Rule.startsOnMpv(before, nowMs)
        write(key, before.copy(exoStruggledAtMs = nowMs))
        return !known
    }

    @Synchronized
    fun forgetStalls(channelKey: String?) { channelKey?.let { recentStalls.remove(it) } }

    private fun read(key: String): Entry = Entry.decode(prefs.getString(key, null))

    private fun write(key: String, entry: Entry) {
        val edit = prefs.edit().putString(key, entry.encode())
        val all = prefs.all
        if (all.size >= MAX_CHANNELS && !all.containsKey(key)) {
            // Forget the channel whose last stall is oldest: it is the one least likely to need it.
            all.entries.minByOrNull { Entry.decode(it.value as? String).lastStallAtMs }?.let { edit.remove(it.key) }
        }
        edit.apply()
    }

    /** One channel's memory: its level, and when it last stalled and last changed (wall clock). */
    data class Entry(
        val level: Int = 0,
        val lastStallAtMs: Long = 0L,
        val changedAtMs: Long = 0L,
        /** When ExoPlayer last could not keep up with this channel's picture (0 = never). */
        val exoStruggledAtMs: Long = 0L,
    ) {
        fun encode() = "$level|$lastStallAtMs|$changedAtMs|$exoStruggledAtMs"

        companion object {
            fun decode(raw: String?): Entry {
                val parts = raw?.split('|') ?: return Entry()
                return Entry(
                    level = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, LEVELS_SECS.lastIndex) ?: 0,
                    lastStallAtMs = parts.getOrNull(1)?.toLongOrNull() ?: 0L,
                    changedAtMs = parts.getOrNull(2)?.toLongOrNull() ?: 0L,
                    exoStruggledAtMs = parts.getOrNull(3)?.toLongOrNull() ?: 0L,
                )
            }
        }
    }

    object Rule {
        fun secs(level: Int): Int = LEVELS_SECS[level.coerceIn(0, LEVELS_SECS.lastIndex)]

        fun afterStall(e: Entry, stallsInWindow: Int, nowMs: Long, starved: Boolean): Entry {
            val stalled = e.copy(lastStallAtMs = nowMs)
            if (starved || stallsInWindow < STALLS_TO_GROW || e.level >= LEVELS_SECS.lastIndex) return stalled
            return stalled.copy(level = e.level + 1, changedAtMs = nowMs)
        }

        /** mpv's `paused-for-cache` turning on counts as a stall only for a live channel past its opening that had played. */
        fun mpvRebuffer(pausedNow: Boolean, wasPaused: Boolean, live: Boolean, opening: Boolean, positionMs: Long): Boolean =
            pausedNow && !wasPaused && live && !opening && positionMs > 0

        fun startsOnMpv(e: Entry, nowMs: Long): Boolean =
            e.exoStruggledAtMs > 0L && nowMs - e.exoStruggledAtMs in 0 until ENGINE_LESSON_MS

        fun afterHealthy(e: Entry, nowMs: Long): Entry {
            if (e.level == 0) return e
            if (nowMs - e.lastStallAtMs < SHRINK_AFTER_MS || nowMs - e.changedAtMs < SHRINK_AFTER_MS) return e
            return e.copy(level = e.level - 1, changedAtMs = nowMs)
        }
    }

    companion object {
        /** Pre-roll per level, from the "Pre-buffer" choices users already know. */
        val LEVELS_SECS = intArrayOf(0, 5, 10)
        const val STALLS_TO_GROW = 2
        const val STALL_WINDOW_MS = 5 * 60_000L
        const val SHRINK_AFTER_MS = 6 * 60 * 60_000L
        /** Arriving below this share of the declared bitrate is starvation, not unevenness. */
        const val STARVED_SHARE = 0.75
        const val MAX_CHANNELS = 200
        /** How long a channel ExoPlayer could not keep up with starts on mpv; then ExoPlayer gets a new try. */
        const val ENGINE_LESSON_MS = 7 * 24 * 60 * 60_000L
        private const val PREFS = "owntv_steady_buffer"

        @Volatile private var instance: SteadyBuffer? = null
        fun of(context: Context): SteadyBuffer =
            instance ?: synchronized(this) { instance ?: SteadyBuffer(context).also { instance = it } }
    }
}
