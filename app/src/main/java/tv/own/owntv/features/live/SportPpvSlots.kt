package tv.own.owntv.features.live

import tv.own.owntv.features.home.ShlTeams
import tv.own.owntv.features.sports.PpvEvent
import tv.own.owntv.features.sports.PpvEvents

/**
 * Booked pay-per-view slots in Hockey & sport. The match in the slot's name decides, never the
 * provider's guide: a slot shows while its event is live or next, and only when it clearly carries
 * the owner's sports: an SHL game (both clubs SHL), the junior world championship, golf, darts or
 * cross-country skiing. Lower hockey leagues (Hockeyettan …) and slots whose sport cannot be told stay
 * out. Empty slots never parse, so they never become cards.
 */
internal object SportPpvSlots {
    private val ownSport = Regex(
        "(?i)\\bshl\\b|\\bu20\\b|\\bjvm\\b|\\bwjc\\b|junior-?vm|world junior|golf|\\bpga\\b|\\btgl\\b|\\bdart|\\bpdc\\b|längd|langd|cross-country|ski classics|tour de ski|vasalopp",
    )
    private const val ORDER = 2000

    fun fits(category: String?, raw: String, event: PpvEvent): Boolean =
        ownSport.containsMatchIn(category.orEmpty() + " " + raw) ||
            ShlTeams.identity(event.home) != null && ShlTeams.identity(event.away) != null

    /** A card for [raw], or null when it is not a booked slot with a live or upcoming match in a fitting sport. */
    fun recognize(raw: String, category: String?, stableKey: String, now: Long): SwedishName? {
        if (ChannelSlots.isPlaceholder(raw)) return null
        val event = PpvEvents.parseAny(raw, now) ?: return null
        if (event.status == PpvEvent.Status.ENDED) return null
        if (!fits(category, raw, event)) return null
        return SwedishName("ppv:$stableKey", if (event.away.isEmpty()) event.home else "${event.home} – ${event.away}",
            ChannelQuality.UNKNOWN, SwedishCollection.SPORT, ORDER)
    }

    fun isSlot(name: SwedishName): Boolean = name.identity.startsWith("ppv:")

    /** Hockey & sport order: sport channels, match slots, then general channels that carry sport. */
    fun rank(name: SwedishName): Int = when {
        isSlot(name) -> 1
        SwedishChannels.isBroadcaster(name) -> 2
        else -> 0
    }
}
