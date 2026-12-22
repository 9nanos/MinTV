package tv.own.owntv.features.live

import tv.own.owntv.features.home.ShlTeams
import tv.own.owntv.features.sports.PpvEvent
import tv.own.owntv.features.sports.PpvEvents

/**
 * Booked pay-per-view slots in Hockey & sport. The match in the slot's name decides, never the
 * provider's guide: a slot shows while its event is live or next. Slots that clearly carry the
 * owner's sports (hockey, junior world championship, golf, darts, cross-country skiing) come right
 * after the sport channels; slots whose sport cannot be told come last rather than being hidden.
 * Empty slots never parse, so they never become cards.
 */
internal object SportPpvSlots {
    enum class Fit { SURE, UNSURE }

    private val ownSport = Regex(
        "(?i)hockey|\\bshl\\b|\\bu20\\b|\\bjvm\\b|\\bwjc\\b|junior|golf|\\bpga\\b|\\btgl\\b|\\bdart|\\bpdc\\b|längd|langd|\\bski|tour de ski|vasalopp",
    )
    private val otherSport = Regex(
        "(?i)handboll|handball|fotboll|football|soccer|\\bmff\\b|\\bnfl\\b|\\bnba\\b|basket|\\bufc\\b|boxing|\\bmma\\b|tennis|padel|innebandy|bandy|\\bf1\\b|rugby|cricket",
    )
    private const val ORDER_SURE = 2000
    private const val ORDER_UNSURE = 3000

    fun fit(category: String?, raw: String, event: PpvEvent): Fit? {
        val text = category.orEmpty() + " " + raw
        if (ownSport.containsMatchIn(text)) return Fit.SURE
        if (ShlTeams.identity(event.home) != null || ShlTeams.identity(event.away) != null) return Fit.SURE
        if (otherSport.containsMatchIn(text)) return null
        return Fit.UNSURE
    }

    /** A card for [raw], or null when it is not a booked slot with a live or upcoming match in a fitting sport. */
    fun recognize(raw: String, category: String?, stableKey: String, now: Long): SwedishName? {
        if (ChannelSlots.isPlaceholder(raw)) return null
        val event = PpvEvents.parse(raw, now) ?: return null
        if (event.status == PpvEvent.Status.ENDED) return null
        val fit = fit(category, raw, event) ?: return null
        return SwedishName("ppv:$stableKey", "${event.home} – ${event.away}", ChannelQuality.UNKNOWN, SwedishCollection.SPORT,
            if (fit == Fit.SURE) ORDER_SURE else ORDER_UNSURE)
    }

    fun isSlot(name: SwedishName): Boolean = name.identity.startsWith("ppv:")

    /** Hockey & sport order: sport channels, sure match slots, general channels that carry sport, then unsure slots. */
    fun rank(name: SwedishName): Int = when {
        isSlot(name) -> if (name.order >= ORDER_UNSURE) 3 else 1
        name.collection == SwedishCollection.SPORT -> 0
        else -> 2
    }
}
