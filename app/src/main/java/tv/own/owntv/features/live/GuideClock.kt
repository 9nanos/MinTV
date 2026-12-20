package tv.own.owntv.features.live

import kotlin.math.abs

/**
 * F11, guidens klocka (idérunda 3): a guide that runs an hour or half an hour wrong is a common
 * complaint, and today the user has to guess the offset. Many providers also have their own short
 * guide for each channel. When the stored (XMLTV) guide and the provider's guide show the same
 * programmes, consistently a whole or half hour apart, the time-offset dialog suggests the difference.
 *
 * Only a suggestion: it preselects the value in the dialog the user opened, and nothing is changed
 * until they press Done. Pure: both guides are passed in, already on the user's clock.
 */
internal object GuideClock {
    data class Slot(val title: String, val startMs: Long)

    /** Fewer agreeing programmes than this is no evidence. */
    const val MIN_PAIRS = 3
    /** Differences beyond this are a different programme with the same name, not a clock. */
    const val MAX_MINUTES = 14 * 60
    const val STEP_MINUTES = 30

    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    fun key(title: String): String = title.lowercase().replace(nonWord, " ").trim()

    /**
     * Minutes to add to the stored guide so it agrees with [provider], 0 when they already agree, or
     * null when there is no clear answer: too few shared titles, disagreeing differences, or a
     * difference that is not a whole half hour (that is a schedule change, not a clock).
     */
    fun residualMinutes(stored: List<Slot>, provider: List<Slot>): Int? {
        val byTitle = stored.groupBy { key(it.title) }
        // Per provider programme, the closest stored one of the same name: repeats (the news) vote once each.
        val votes = provider.distinct().mapNotNull { p ->
            val k = key(p.title).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            byTitle[k]?.map { ((p.startMs - it.startMs) / 60_000L).toInt() }
                ?.filter { abs(it) <= MAX_MINUTES }
                ?.minByOrNull { abs(it) }
        }
        if (votes.size < MIN_PAIRS) return null
        // Feeds round their times differently: a few minutes either way is the same answer.
        val (delta, count) = votes.groupingBy { Math.floorDiv(it + 2, 5) * 5 }.eachCount().maxByOrNull { it.value } ?: return null
        if (count < MIN_PAIRS || count * 10 < votes.size * 7) return null
        if (delta == 0) return 0
        return delta.takeIf { it % STEP_MINUTES == 0 }
    }

    /** The shift to propose for a channel now shifted by [currentShift], kept in the dialog's own range. */
    fun suggestion(currentShift: Int, residual: Int?): Int? =
        residual?.takeIf { it != 0 }?.let { (currentShift + it).takeIf { s -> s in -12 * 60..14 * 60 } }
}
