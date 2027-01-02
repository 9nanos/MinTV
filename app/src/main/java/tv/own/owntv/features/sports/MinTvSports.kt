package tv.own.owntv.features.sports

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.GuideSportItem
import tv.own.owntv.core.sports.SportOnChannels
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.features.home.ShlTeams
import tv.own.owntv.features.home.Stockholm
import tv.own.owntv.features.home.TeamBroadcast
import tv.own.owntv.features.home.hockeyChannelNumber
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
        return titleSport(title) ?: when {
            item.sport == GuideSport.DARTS -> MinTvSport.DARTS
            item.sport == GuideSport.GOLF -> MinTvSport.GOLF
            item.sport == GuideSport.ICE_HOCKEY -> MinTvSport.HOCKEY
            // A bare fixture ("Skellefteå – Luleå") is hockey when it names an SHL club or airs on TV4 Hockey. TV4
            // Sport Live and Sportkanalen also carry football, so a fixture there needs an SHL club.
            item.sport == GuideSport.OTHER && (ShlTeams.identities(teamTokens(title)).isNotEmpty() ||
                item.channels.any { hockeyChannelNumber(it.name) == 0 }) -> MinTvSport.HOCKEY
            else -> null
        }
    }

    /** The sport a title names in words, whatever channel it is on. */
    private fun titleSport(title: String): MinTvSport? = when {
        darts.containsMatchIn(title) -> MinTvSport.DARTS
        golf.containsMatchIn(title) -> MinTvSport.GOLF
        crossCountry.containsMatchIn(title) -> MinTvSport.CROSS_COUNTRY
        hockey.containsMatchIn(title) -> MinTvSport.HOCKEY
        else -> null
    }

    /** The owner's sport a programme title names, for the chips: words first, else a fixture with an SHL club. */
    fun sportOfTitle(title: String): MinTvSport? = titleSport(title)
        ?: if (SportOnChannels.isFixture(title) && ShlTeams.identities(teamTokens(title)).isNotEmpty()) MinTvSport.HOCKEY else null

    /** [item] limited to the owner's channels, or null when it is on none of them or is not one of the owner's sports. */
    fun onOwnChannels(item: GuideSportItem): Pair<MinTvSport, GuideSportItem>? {
        val own = item.channels.filter { ch -> SwedishChannels.recognize(ch.name)?.let(SwedishChannels::inSport) == true }
        if (own.isEmpty()) return null
        val sport = of(item.copy(channels = own)) ?: return null
        return sport to item.copy(channels = own)
    }

    private val replay = Regex("(?i)\\brepris\\b|\\(r\\)|\\breplay\\b|\\bhöjdpunkter\\b|\\bhighlights\\b")

    /** Where "Kommande på dina kanaler" reads to: the end of tomorrow, Stockholm time. */
    fun upcomingUntil(now: Long): Long = java.time.Instant.ofEpochMilli(now).atZone(Stockholm).toLocalDate()
        .plusDays(2).atStartOfDay(Stockholm).toInstant().toEpochMilli()

    /**
     * The owner's sports still to come on their own channels, from the stored guide: an SHL game tomorrow
     * on TV4 Hockey, tonight's darts on V Sport Extra. Beta 9 showed only what was on, so a game had no
     * card until it began. [programmes] are the guide rows of [channelsByKey]'s guide keys; one card per
     * programme, with every channel carrying it, earliest first. Replays and highlights stay out.
     */
    fun upcoming(programmes: List<EpgProgrammeEntity>, channelsByKey: Map<String, List<ChannelEntity>>,
        now: Long, until: Long = upcomingUntil(now), max: Int = MAX_UPCOMING, requireMark: Boolean = false): List<TeamBroadcast> =
        programmes.asSequence()
            .filter { it.startMs > now && it.startMs < until && it.stopMs > it.startMs && it.title.isNotBlank() && !replay.containsMatchIn(it.title) }
            // Where the guide marks live broadcasts ("ᴸᶦᵛᵉ"), an unmarked game is a replay: TV4 Hockey repeats SHL
            // all day, and those came first in Kommande (owner's TV, 2027-01-01).
            .filter { !requireMark || liveMarked(it.title) }
            .mapNotNull { p ->
                val on = channelsByKey[p.epgChannelId.trim().lowercase(java.util.Locale.ROOT)].orEmpty()
                    .filter { ch -> SwedishChannels.recognize(ch.name)?.let(SwedishChannels::inSport) == true }
                if (on.isEmpty()) return@mapNotNull null
                val guideSport = SportOnChannels.sportOf(p.title, null)
                    ?: if (SportOnChannels.isFixture(p.title)) GuideSport.OTHER else null
                // Neither a sport word nor a fixture ("Nyheterna" on TV4 Hockey): only a title naming the sport counts.
                val sport = (if (guideSport == null) titleSport(p.title)
                    else of(GuideSportItem(guideSport, p.title.trim(), p.startMs, p.stopMs, on))) ?: return@mapNotNull null
                Triple(p, sport, on)
            }
            .groupBy { (p, _, _) -> p.title.trim().lowercase() to p.startMs }
            .map { (_, same) ->
                val (p, sport, _) = same.first()
                TeamBroadcast("sport:${sport.name}", p.title.trim(), p.startMs, p.stopMs, same.flatMap { it.third }.distinctBy { it.id })
            }
            .sortedWith(comingOrder)
            .take(max)

    const val MAX_UPCOMING = 12

    /**
     * Kommande's order: what the owner follows (SHL, the junior world championship, golf, darts, cross-country
     * skiing) before other hockey such as NHL, each earliest first (owner's TV, 2027-01-02: SHL should rank
     * above NHL). Live nu ranks its channels the same way.
     */
    val comingOrder: Comparator<TeamBroadcast> = compareBy<TeamBroadcast>({ if (isOwnersPick(it.title)) 0 else 1 }, { it.startMs })

    private val juniors = Regex("(?i)\\bjvm\\b|\\bu20\\b|junior-?vm|world juniors?|junior championship|\\bwjc\\b")
    private val shl = Regex("(?i)\\bshl\\b")
    private val otherHockey = Regex("(?i)allsvenskan|hockeyettan|\\bnhl\\b|\\bkhl\\b|\\bdel\\b|\\bahl\\b|\\bchl\\b|liiga")

    /**
     * What the owner chose to follow: SHL, the junior world championship, golf, darts and cross-country
     * skiing. HockeyAllsvenskan and NHL are hockey too, but come after these in the Sport tab.
     */
    fun isOwnersPick(title: String): Boolean = when {
        darts.containsMatchIn(title) || golf.containsMatchIn(title) || crossCountry.containsMatchIn(title) -> true
        juniors.containsMatchIn(title) || shl.containsMatchIn(title) -> true
        otherHockey.containsMatchIn(title) -> false
        else -> ShlTeams.identities(teamTokens(title)).size >= 2
    }

    /**
     * Whether a guide programme can still be on: the provider's guide often files a game as one block to
     * 05:00 ("HockeyAllsvenskan 20:30–05:00"), so a hockey game counts as live for at most 3.5 hours from
     * its start, and other sports (a golf round, a darts session) for at most 8.
     */
    fun plausiblyLive(sport: MinTvSport, startMs: Long, stopMs: Long, now: Long): Boolean =
        startMs <= now && now < stopMs && now - startMs < if (sport == MinTvSport.HOCKEY) HOCKEY_LIVE_MS else OTHER_LIVE_MS

    private val languageTag = Regex("\\s*\\((?:SVE|SWE|ENG|SE|EN|NOR|DAN|FIN)\\)\\s*$", RegexOption.IGNORE_CASE)

    /**
     * The owner's sports in booked pay-per-view slots, read from the slot's name ("LIVE | TOUR DE SKI:
     * SPRINT … | Fri 01 Jan 10:45 CET (SE) | … | SE: PLAY+ PPV 3"): Tour de Ski and the darts sessions
     * have no guide on any Swedish channel, but the provider names the slot that carries them. A slot's
     * start decides live or to come (its LIVE/NEXT word can be hours old); one with no time counts only
     * while it says LIVE. The same session in two languages is one card, the Swedish one first.
     */
    fun ppvSessions(slots: List<ChannelEntity>, now: Long, until: Long = upcomingUntil(now)): List<TeamBroadcast> =
        slots.mapNotNull { ch ->
            val event = PpvEvents.parseAny(ch.name, now) ?: return@mapNotNull null
            if (event.status == PpvEvent.Status.ENDED || !tv.own.owntv.features.live.SportPpvSlots.fits(null, ch.name, event)) return@mapNotNull null
            val title = if (event.away.isEmpty()) event.home.replace(languageTag, "").trim() else "${event.home} – ${event.away}"
            val sport = sportOfTitle(title) ?: sportOfTitle(ch.name) ?: MinTvSport.HOCKEY
            val window = if (sport == MinTvSport.HOCKEY) HOCKEY_LIVE_MS else OTHER_LIVE_MS
            val start = event.startMs ?: if (event.status == PpvEvent.Status.LIVE) now else return@mapNotNull null
            val stop = start + window
            if (stop <= now || start >= until) return@mapNotNull null
            // The event's own language tag, not the "(SE)" after the time.
            val swedish = Regex("(?i)\\((?:SVE|SWE|SE)\\)").containsMatchIn(event.home)
            Triple(TeamBroadcast("ppv:${sport.name}", title, start, stop, listOf(ch)), title.lowercase(), swedish)
        }
            .groupBy { (b, key, _) -> key to b.startMs }
            .map { (_, same) ->
                val ordered = same.sortedByDescending { it.third }
                ordered.first().first.copy(channels = ordered.flatMap { it.first.channels }.distinctBy { it.id })
            }
            .sortedBy { it.startMs }

    /** Whether the provider marked [title] as a live broadcast ("SHL : Rögle - Färjestad ᴸᶦᵛᵉ"). */
    fun liveMarked(title: String): Boolean = liveMark.containsMatchIn(title)

    /**
     * Whether a programme on now is one of the owner's sports, live: it names the sport (or is an SHL
     * fixture), is no replay or highlights, and is plausibly still on. With [requireMark] (the guide marks
     * live broadcasts), an unmarked one is a replay: last night's SHL game at 09:00, an NHL game at 10:00.
     */
    fun liveNow(title: String, startMs: Long, stopMs: Long, now: Long, requireMark: Boolean): Boolean {
        val sport = sportOfTitle(title) ?: return false
        if (replay.containsMatchIn(title)) return false
        if (requireMark && !liveMarked(title)) return false
        return plausiblyLive(sport, startMs, stopMs, now)
    }

    const val HOCKEY_LIVE_MS = 210 * 60_000L
    const val OTHER_LIVE_MS = 8 * 60 * 60_000L

    /**
     * Guide ids of foreign channels that list the PDC's darts live, kept by the guide sync although the
     * owner has none of them as a channel ([tv.own.owntv.core.repository.GuideExtraIds]): their times are
     * the only listing of the sessions Viaplay Sport shows in Sweden.
     */
    val DARTS_GUIDE_IDS = setOf("skysportsmainevent.uk", "skysportsplus.uk", "skysportsf1.uk", "dazn2.de", "viasport1.no")

    /** A guide's own "live" mark: the provider writes ᴸᶦᵛᵉ after a live broadcast's title. */
    private val liveMark = Regex("ᴸᶦᵛᵉ|(?i)\\blive\\b")

    private val worldChampionship = Regex("(?i)world|\\bwm\\b|\\bvm\\b|championship|weltmeister|mondial")

    /** The owner's channels that carry darts in Sweden, likeliest first. Viaplay Sport has no guide of its own. */
    private val carrierIds = listOf("viaplaysport")

    fun dartsCarriers(channels: List<ChannelEntity>): List<ChannelEntity> = carrierIds.flatMap { id ->
        channels.filter { ch -> SwedishChannels.recognize(ch.name)?.identity?.substringBefore(':') == id }.take(1)
    }

    /**
     * Darts when no Swedish channel's guide lists it: Viaplay Sport, which carries the PDC, has no guide in
     * the owner's playlist. The sessions' times come from the guide of other countries' channels that list
     * darts (those channels never become cards themselves); overlapping programmes are one session. Each
     * card plays [carriers] and says the channel is the likely one. Sessions on the owner's own channels
     * ([ownKeys]) are left to [upcoming], and nothing is shown without a carrier.
     */
    fun dartsSessions(programmes: List<EpgProgrammeEntity>, ownKeys: Set<String>, carriers: List<ChannelEntity>,
        now: Long, until: Long = upcomingUntil(now), max: Int = 6): List<TeamBroadcast> {
        if (carriers.isEmpty()) return emptyList()
        val found = programmes.filter { p ->
            darts.containsMatchIn(p.title) && !replay.containsMatchIn(p.title) && p.stopMs > now && p.startMs < until &&
                p.stopMs > p.startMs && p.epgChannelId.trim().lowercase(java.util.Locale.ROOT) !in ownKeys
        }.sortedBy { it.startMs }
        // Where the guide marks live broadcasts, the unmarked ones are replays.
        val live = found.filter { liveMark.containsMatchIn(it.title) }.ifEmpty { found }
        val sessions = ArrayList<MutableList<EpgProgrammeEntity>>()
        for (p in live) {
            val last = sessions.lastOrNull()
            if (last != null && p.startMs < last.maxOf { it.stopMs }) last += p else sessions += mutableListOf(p)
        }
        return sessions.take(max).map { same ->
            val world = same.any { worldChampionship.containsMatchIn(it.title) }
            TeamBroadcast(if (world) DARTS_WORLD else DARTS_OTHER, "", same.minOf { it.startMs }, same.maxOf { it.stopMs }, carriers, probable = true)
        }
    }

    const val DARTS_WORLD = "darts:world"
    const val DARTS_OTHER = "darts:other"

    fun passes(sport: MinTvSport?, chosen: Set<MinTvSport>): Boolean = sport != null && (chosen.isEmpty() || sport in chosen)
}
