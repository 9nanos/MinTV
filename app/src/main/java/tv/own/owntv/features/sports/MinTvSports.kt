package tv.own.owntv.features.sports

import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.GuideSportItem
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.features.home.ShlTeams
import tv.own.owntv.features.home.hockeyChannelNumber
import tv.own.owntv.features.home.isSportkanalen
import tv.own.owntv.features.home.teamTokens
import tv.own.owntv.features.live.SwedishChannels

/** The owner's sports, the Sport tab's chips in Min TV. Football is deliberately not one of them. */
internal enum class MinTvSport { HOCKEY, GOLF, DARTS, CROSS_COUNTRY }

/**
 * Min TV's Sport tab: what is on now is read from the guide of the owner's own channels (the
 * channels of TV › Hockey & sport), so an SHL game counts although ESPN does not cover SHL. The
 * guide's own sport label is only a hint: a word in the title decides first, so a film such as
 * "DC League of Super-Pets" or American football never counts as one of these sports.
 */
internal object MinTvSports {
    private val darts = Regex("(?i)\\bdart|\\bpdc\\b")
    private val golf = Regex("(?i)golf|\\bpga\\b|\\blpga\\b|\\btgl\\b|dp world tour")
    private val crossCountry = Regex("(?i)längd|langd|cross-country|tour de ski|ski classics|vasalopp|skiathlon|langlauf")
    private val hockey = Regex("(?i)hockey|\\bshl\\b|\\bjvm\\b|\\bu20\\b|junior-?vm|world juniors?")

    fun of(match: Match): MinTvSport? = when (match.sport) {
        Sport.HOCKEY -> MinTvSport.HOCKEY
        Sport.GOLF -> MinTvSport.GOLF
        else -> null
    }

    fun of(item: GuideSportItem): MinTvSport? {
        val title = item.title
        return when {
            darts.containsMatchIn(title) -> MinTvSport.DARTS
            golf.containsMatchIn(title) -> MinTvSport.GOLF
            crossCountry.containsMatchIn(title) -> MinTvSport.CROSS_COUNTRY
            hockey.containsMatchIn(title) -> MinTvSport.HOCKEY
            item.sport == GuideSport.DARTS -> MinTvSport.DARTS
            item.sport == GuideSport.GOLF -> MinTvSport.GOLF
            item.sport == GuideSport.ICE_HOCKEY -> MinTvSport.HOCKEY
            // A bare fixture ("Skellefteå – Luleå") is hockey when it names an SHL club or airs on a hockey channel.
            item.sport == GuideSport.OTHER && (ShlTeams.identities(teamTokens(title)).isNotEmpty() ||
                item.channels.any { hockeyChannelNumber(it.name) != null || isSportkanalen(it.name) }) -> MinTvSport.HOCKEY
            else -> null
        }
    }

    /** [item] limited to the owner's channels, or null when it is on none of them or is not one of the owner's sports. */
    fun onOwnChannels(item: GuideSportItem): Pair<MinTvSport, GuideSportItem>? {
        val own = item.channels.filter { ch -> SwedishChannels.recognize(ch.name)?.let(SwedishChannels::inSport) == true }
        if (own.isEmpty()) return null
        val sport = of(item.copy(channels = own)) ?: return null
        return sport to item.copy(channels = own)
    }

    fun passes(sport: MinTvSport?, chosen: Set<MinTvSport>): Boolean = sport != null && (chosen.isEmpty() || sport in chosen)
}
