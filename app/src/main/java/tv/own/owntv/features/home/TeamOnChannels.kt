package tv.own.owntv.features.home

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.ReminderEntity
import tv.own.owntv.core.reminder.ReminderSchedule
import tv.own.owntv.core.sports.SportOnChannels
import tv.own.owntv.core.sports.TeamNames

/**
 * A followed team to look for in the guide: Min TV's Swedish clubs (with their known aliases and a
 * hockey check) or a team followed in the upstream Sports settings (any sport, sports channels only).
 */
internal data class GuideTeam(val id: String, val name: String, val aliases: List<String>, val swedishHockey: Boolean,
    /** A Swedish football club followed in Min TV: on sports channels, never a hockey game ("AIK", "Malmö"). */
    val swedishFootball: Boolean = false) {
    companion object {
        fun swedish(team: Team) = GuideTeam(team.id, team.name, swedishTeamAliases(team), swedishHockey = true)
        fun swedishFootball(team: Team) = GuideTeam(team.id, team.name, swedishTeamAliases(team), swedishHockey = false, swedishFootball = true)

        private val ClubWords = setOf("if", "bk", "hc", "ik", "hk", "sk", "is", "ff")

        /**
         * The spellings a TV guide uses for a Swedish club, for Core's [TeamNames]: Min TV's known guide
         * aliases (FBK, SAIK, LHF ...), the name without club words ("Leksand"), and with or without a
         * genitive s ("Färjestad" / "Färjestads", "Leksands" / "Leksand"). Accents are folded by Core.
         */
        internal fun swedishTeamAliases(team: Team): List<String> {
            val known = SportsCatalog.epgAliases(team).map { it.joinToString(" ") }
            val base = teamTokens(team.name).filter { it.isNotEmpty() && it !in ClubWords }
            val core = base.joinToString(" ")
            val genitive = base.singleOrNull()?.let { word ->
                if (word.endsWith("s") && word.length > 5 && word[word.length - 2] !in "aeiouyåäö") listOf(word.dropLast(1))
                else if (!word.endsWith("s")) listOf(word + "s") else emptyList()
            }.orEmpty()
            return (known + core + genitive).filter { it.isNotBlank() && it != team.name.lowercase() }.distinct()
        }
    }
}

/** A followed team's game in the stored guide: the programme and every visible channel carrying it. */
internal data class TeamBroadcast(val teamId: String, val title: String, val startMs: Long, val stopMs: Long,
    val channels: List<ChannelEntity>, val replay: Boolean = false,
    /** Only the time is known (from another country's guide): the channel is the likely one, not confirmed. */
    val probable: Boolean = false) {
    fun live(now: Long) = now in startMs until stopMs

    /**
     * What OK on the game's card does: play a game that has started (live, or a replay on air), and
     * remind of one still to come. Playing a future game's channel only showed whatever was on it now.
     */
    fun okReminds(now: Long) = ReminderSchedule.canRemind(startMs, now)

    /** The profile's reminder for this game, set on any of its channels for its start; null when none. */
    fun reminderIn(reminders: List<ReminderEntity>): ReminderEntity? =
        reminders.firstOrNull { r -> r.startMs == startMs && channels.any { it.id == r.channelId } }

    /** The game's key among the automatic reminders the profile took away. */
    val reminderKey: String get() = "$teamId|$startMs"
}

/**
 * "Bevaka laget": the games that get a reminder by themselves. Real games still to come that have none,
 * not replays, and not a game whose reminder the profile took away ([skipped]). A game found for two
 * followed teams (Färjestad – Frölunda) is reminded once.
 */
internal fun gamesToRemind(games: List<TeamBroadcast>, reminders: List<ReminderEntity>, skipped: Set<String>, now: Long): List<TeamBroadcast> {
    val due = games.filter { !it.replay && it.okReminds(now) && it.reminderIn(reminders) == null && it.reminderKey !in skipped }
    return due.filter { g -> games.none { o -> o.startMs == g.startMs && o.reminderKey in skipped && o.channels.any { c -> g.channels.any { it.id == c.id } } } }
        .distinctBy { g -> g.startMs to g.channels.first().id }
}

/**
 * "Where does Färjestad play?" answered from the stored TV guide only: no match API, no scraping. A
 * programme counts when its title names the team in any known spelling (Färjestad, Färjestads BK, FBK,
 * Farjestad: Core's [TeamNames] with Min TV's aliases) and reads like a fixture ("A – B", "A vs B").
 * The guide is searched with a few ASCII title stems (SQLite LIKE folds ASCII only), then checked
 * exactly; channels are the profile's visible ones carrying that guide.
 *
 * Replays are shown, marked as replays and after the real games: a game on air that is a replay
 * ("Skellefteå – Färjestad" again at 21:30) is still where the team is on TV, never silently hidden.
 */
internal class TeamOnChannels(
    private val search: suspend (query: String, from: Long, to: Long) -> List<EpgProgrammeEntity>,
    private val channels: suspend (epgKeys: Set<String>) -> Map<String, List<ChannelEntity>>,
    private val now: () -> Long = System::currentTimeMillis,
    /**
     * The sports channels' programmes between two instants, with their descriptions. Some guides title
     * a game only by its show ("Hockeylördag") and name the clubs in the description; a Swedish club's
     * game is looked for there when no title names it.
     */
    private val sportsGuide: suspend (from: Long, to: Long) -> List<EpgProgrammeEntity> = { _, _ -> emptyList() },
) {
    /**
     * When the last [read] found no game to come: the latest game of a followed team in the past two
     * days, for the row's empty line ("Senaste match"); null otherwise.
     */
    @Volatile internal var lastGame: EpgProgrammeEntity? = null
        private set

    suspend fun read(teams: List<GuideTeam>, days: Int = DAYS): List<TeamBroadcast> {
        if (teams.isEmpty()) return emptyList()
        val t = now()
        val past = mutableListOf<EpgProgrammeEntity>()
        val described by lazy { DescribedGames(t, days) }
        val found = teams.distinctBy { it.id }.flatMap { team ->
            val key = TeamNames.keyOf(tv.own.owntv.core.sports.model.Team(team.id, team.name, aliases = team.aliases))
            val stems = searchStems(listOf(team.name) + team.aliases)
            val known = team.swedishHockey && swedishKeys.any { it.first == team.id }
            fun List<EpgProgrammeEntity>.games() = distinctBy { it.id }.filter { p ->
                val ordered = TeamNames.tokens(p.title)
                val tokens = ordered.toSet()
                // "AIK" inside "Skellefteå AIK" is Skellefteå, not AIK.
                if (known && team.id !in clubsIn(ordered)) return@filter false
                // A Swedish club's title naming another club is a game even without a spaced dash
                // ("Färjestad-Luleå", "Färjestad–Luleå"), as some guides write it.
                (SportOnChannels.isFixture(p.title) || team.swedishHockey && namesAnotherClub(team.id, tokens)) &&
                    key.foundIn(tokens) && tokens.none { it in NOT_A_GAME } &&
                    (!team.swedishHockey || isHockeyGame(team.id, tokens) || "hockey" in p.epgChannelId.lowercase()) &&
                    (!team.swedishFootball || !isHockeyForFootball(key, tokens, p.epgChannelId))
            }
            // Two windows, each with its own row limit: what is on now or to come, and the airings
            // before it (only to tell replays). One week-long window filled its limit with the past.
            val window = stems.flatMap { search(it, t - LOOKBACK_MS, t + days * DAY_MS) }
                .distinctBy { it.id }.filter { it.stopMs > t && it.stopMs - it.startMs <= MAX_GAME_MS }
            // A Swedish club's games named only in the description ("Hockeylördag") count alongside the
            // titled ones: a titled game or replay must not hide Saturday's game (roadmap C10).
            val coming = window.games() + if (team.swedishHockey) described.of(team.id) else emptyList()
            if (coming.isEmpty()) {
                past += stems.flatMap { search(it, t - REPLAY_LOOKBACK_MS, t) }.games().filter { it.stopMs <= t }
                if (team.swedishHockey) past += described.pastOf(team.id)
                return@flatMap emptyList()
            }
            val earlier = stems.flatMap { search(it, t - REPLAY_LOOKBACK_MS, t) }.games()
            withReplays(coming, earlier).map { (p, replay) -> Triple(team, p, replay) }
        }
        if (found.isEmpty()) {
            lastGame = past.maxByOrNull { it.startMs }
            return emptyList()
        }
        val byKey = channels(found.map { it.second.epgChannelId }.toSet())
        val all = found
            .mapNotNull { (team, p, replay) ->
                byKey[p.epgChannelId].orEmpty()
                    // A team from the upstream settings (any sport) counts on sports channels only.
                    .filter { team.swedishHockey || SportOnChannels.isSportsChannel(it.name) || SportOnChannels.isSportsChannel(p.epgChannelId) }
                    .takeIf { it.isNotEmpty() }?.let { Broadcast(team.id, p, it, replay) }
            }
            // One game on several feeds or playlists, under other titles or a little earlier on one of them,
            // or the game of two followed teams: one entry with every channel carrying it.
            .let(::sameGames)
            .map { same ->
                val b = same.minWith(compareBy<Broadcast> { it.replay }.thenBy { it.p.startMs })
                TeamBroadcast(same.first().teamId, b.p.title.trim(), b.p.startMs, same.maxOf { it.p.stopMs },
                    same.flatMap { it.channels }.distinctBy { it.id }.sortedByDescending { SportOnChannels.isSportsChannel(it.name) },
                    replay = same.all { it.replay })
            }
        lastGame = null
        // The real games first, in time order; then a few replays.
        val (replays, real) = all.partition { it.replay }
        return (real.sortedBy { it.startMs } + replays.sortedBy { it.startMs }.take(MAX_REPLAYS)).take(MAX)
    }

    /**
     * The sports channels' programmes whose description names exactly two clubs, read and parsed once per
     * [read] for every followed team: what is on or to come, and (only when no team has a game to come,
     * for "Senaste match") the past two days. Tokenizing each description once keeps the cost to one pass
     * over at most 12 channels × 600 rows, however many clubs are followed.
     */
    private inner class DescribedGames(private val t: Long, private val days: Int) {
        private var coming: List<Pair<String, EpgProgrammeEntity>>? = null
        private var past: List<Pair<String, EpgProgrammeEntity>>? = null
        suspend fun of(teamId: String): List<EpgProgrammeEntity> {
            val all = coming ?: parse(t - LOOKBACK_MS, t + days * DAY_MS).filter { it.second.stopMs > t }.also { coming = it }
            return all.filter { it.first == teamId }.map { it.second }
        }
        suspend fun pastOf(teamId: String): List<EpgProgrammeEntity> {
            val all = past ?: parse(t - REPLAY_LOOKBACK_MS, t).filter { it.second.stopMs <= t }.also { past = it }
            return all.filter { it.first == teamId }.map { it.second }
        }
        private suspend fun parse(from: Long, to: Long): List<Pair<String, EpgProgrammeEntity>> =
            runCatching { sportsGuide(from, to) }.getOrDefault(emptyList()).distinctBy { it.id }
                .filter { it.stopMs - it.startMs <= MAX_GAME_MS }
                .flatMap { p -> describedSides(p).let { sides -> titledGame(p, sides)?.let { g -> sides.map { it to g } }.orEmpty() } }
    }

    private class Broadcast(val teamId: String, val p: EpgProgrammeEntity, val channels: List<ChannelEntity>, val replay: Boolean)

    /**
     * [all] grouped by game: the same clubs in the same order (or, for a title naming no known club, the
     * same words), a replay apart from the live airing, starting less than an hour after the group's first.
     * Followed teams come in the order they are followed, so the group keeps the first team's id.
     */
    private fun sameGames(all: List<Broadcast>): List<List<Broadcast>> {
        val groups = mutableListOf<MutableList<Broadcast>>()
        all.sortedBy { it.p.startMs }.forEach { b ->
            val identity = gameIdentity(TeamNames.tokens(b.p.title))
            groups.firstOrNull { g -> g.first().let { f -> f.replay == b.replay && b.p.startMs - f.p.startMs < REPLAY_GAP_MS &&
                gameIdentity(TeamNames.tokens(f.p.title)) == identity } }?.add(b) ?: groups.add(mutableListOf(b))
        }
        val order = all.map { it.teamId }.distinct()
        return groups.map { g -> g.sortedBy { order.indexOf(it.teamId) } }
    }

    companion object {
        const val REFRESH_MS = 5 * 60_000L
        private const val DAYS = 7
        private const val DAY_MS = 24 * 60 * 60_000L
        /** A game that started up to three hours ago may still be on. */
        private const val LOOKBACK_MS = 3 * 60 * 60_000L
        /** Longer than this, a programme naming the team is a channel's day-long block, not a game. */
        private const val MAX_GAME_MS = 6 * 60 * 60_000L
        /** Earlier airings looked at to tell a replay: a replay follows its game within days. */
        private const val REPLAY_LOOKBACK_MS = 2 * DAY_MS
        /** Later airings this long after the first one of the same game are replays. */
        private const val REPLAY_GAP_MS = 60 * 60_000L

        /** Title words of a replay of the game. */
        private val REPLAY_WORDS = words("repris", "r", "rerun", "replay")
        /** Title words of a programme about a game that is not the game: highlights, studio shows. */
        private val NOT_A_GAME = words("höjdpunkter", "highlights", "sammandrag", "studio", "magasin", "efterspel", "försnack",
            "förmatch", "eftermatch", "j20", "j18", "u20", "u18")
        private const val MAX_REPLAYS = 3

        /** Words that say nothing about which game a title is: left out of the game's identity. */
        private val FRAME = words("hockey", "ishockey", "shl", "hockeyallsvenskan", "allsvenskan", "chl", "live", "direkt", "match")

        /**
         * Each coming airing with whether it is a replay: its title says so, or the same game (the same
         * clubs in the same order, home first) aired an hour or more before it. "Färjestad – Skellefteå"
         * and "Skellefteå – Färjestad" are two different games.
         */
        internal fun withReplays(coming: List<EpgProgrammeEntity>, earlier: List<EpgProgrammeEntity>): List<Pair<EpgProgrammeEntity, Boolean>> {
            // A programme titled as a replay never makes a later airing a replay of it.
            val firstAiring = (earlier + coming).map { it to TeamNames.tokens(it.title) }
                .filter { (_, tokens) -> tokens.none { it in REPLAY_WORDS } }
                .groupBy({ (_, tokens) -> gameIdentity(tokens) }, { (p, _) -> p.startMs })
                .mapValues { (_, starts) -> starts.min() }
            return coming.sortedBy { it.startMs }.map { p ->
                val tokens = TeamNames.tokens(p.title)
                val first = firstAiring[gameIdentity(tokens)]
                p to (tokens.any { it in REPLAY_WORDS } || (first != null && p.startMs - first >= REPLAY_GAP_MS))
            }
        }
        private const val MAX = 12

        /** [text] for SQLite LIKE: every character but a–z and 0–9 matches any one character. */
        private fun wildcarded(text: String) = text.map { if (it in 'a'..'z' || it in '0'..'9') it else '_' }.joinToString("")
        private val ASCII_RUN = Regex("[a-z0-9]{3,}")

        /**
         * LIKE stems for [names]: per word, the longest ASCII run of 3+ characters, lower case
         * ("Färjestads" → "rjestads", "FBK" → "fbk"). Shorter stems are subsumed by longer ones' rows
         * only when they are substrings, so keep the shortest distinct set.
         */
        private val HOCKEY_WORDS = words("hockey", "ishockey", "shl", "hockeyallsvenskan", "allsvenskan", "chl", "spengler")

        /** [list] as [TeamNames.tokens] writes a title's words: accents and doubled letters folded. */
        private fun words(vararg list: String): Set<String> = list.flatMap { TeamNames.tokens(it) }.toSet()

        /** The title is a game, not a documentary: another known club, or a hockey word, is named too. */
        private val swedishKeys by lazy {
            SportsCatalog.teams.filter { it.sport == Sport.ICE_HOCKEY }.map { team ->
                team.id to TeamNames.keyOf(tv.own.owntv.core.sports.model.Team(team.id, team.name,
                    aliases = GuideTeam.swedishTeamAliases(team)))
            }
        }

        private fun namesAnotherClub(teamId: String, tokens: Set<String>): Boolean =
            swedishKeys.any { (id, key) -> id != teamId && key.foundIn(tokens) }

        /** Hockey clubs that are not also a football club's name ("Frölunda", "Malmö Redhawks"; not "AIK"). */
        private val hockeyOnlyKeys by lazy {
            val football = SportsCatalog.teams.filter { it.sport == Sport.FOOTBALL }.map { it.name }.toSet()
            swedishKeys.filter { (id, _) -> SportsCatalog.team(id)?.name !in football }.map { it.second }
        }

        /** Football's league is "Allsvenskan" too; only these words say hockey. */
        private val HOCKEY_ONLY_WORDS = words("hockey", "ishockey", "shl", "hockeyallsvenskan", "chl")

        /**
         * A football club's name ([football]) in a hockey game: a hockey word, a hockey channel, or a club
         * only hockey has, named by words that are not the football club's own ("Redhawks", not "Malmö").
         */
        private fun isHockeyForFootball(football: TeamNames.Key, tokens: Set<String>, epgChannelId: String): Boolean =
            tokens.any { it in HOCKEY_ONLY_WORDS } || "hockey" in epgChannelId.lowercase() ||
                hockeyOnlyKeys.any { key -> key.variants.any { v -> tokens.containsAll(v) && v !in football.variants } }

        private fun isHockeyGame(teamId: String, tokens: Set<String>): Boolean =
            tokens.any { it in HOCKEY_WORDS } || namesAnotherClub(teamId, tokens)

        /** Which game a title is: the known clubs it names ("Färjestads BK – Skellefteå AIK" = "Färjestad – Skellefteå"), else its words. */
        private fun gameIdentity(ordered: List<String>): List<String> {
            val tokens = ordered.toSet()
            // Each club found, with the title tokens its matching spelling uses.
            val found = swedishKeys.mapNotNull { (id, key) ->
                key.variants.filter { tokens.containsAll(it) }.maxByOrNull { it.size }?.let { id to it }
            }
            // "Skellefteå AIK" also contains "AIK": a club whose words all belong to another found club is not a side.
            val sides = found.filter { (id, words) -> found.none { (other, otherWords) -> other != id && otherWords.size > words.size && otherWords.containsAll(words) } }
            if (sides.size >= 2) return sides.sortedBy { (_, words) -> words.minOf { w -> ordered.indexOf(w).takeIf { it >= 0 } ?: Int.MAX_VALUE } }.map { it.first }
            return ordered.filter { it !in FRAME && it !in REPLAY_WORDS }
        }

        /**
         * [p] as [teamId]'s game when its title names no club, its description names exactly two (one of
         * them [teamId]) and it is not a studio show or highlights: titled "Show: Home – Away" for the row.
         */
        internal fun describedGame(teamId: String, p: EpgProgrammeEntity, now: Long): EpgProgrammeEntity? {
            if (p.stopMs <= now) return null
            val sides = describedSides(p)
            return if (teamId in sides) titledGame(p, sides) else null
        }

        /** [p] titled "Show: Home – Away" with the clubs [sides]; null for a club not in the catalog. */
        private fun titledGame(p: EpgProgrammeEntity, sides: List<String>): EpgProgrammeEntity? {
            val names = sides.map { id -> SportsCatalog.teams.firstOrNull { it.id == id }?.name ?: return null }
            // The show's own "ᴸᶦᵛᵉ" mark (modifier letters) belongs after the whole title, not before the clubs.
            val show = p.title.trimEnd { it.isWhitespace() || Character.getType(it) == Character.MODIFIER_LETTER.toInt() }
            return p.copy(title = show + ": " + names.joinToString(" – "))
        }

        /** The two clubs [p]'s description names when its title names none and is no studio show; else none. */
        private fun describedSides(p: EpgProgrammeEntity): List<String> {
            val description = p.description ?: return emptyList()
            val titleTokens = TeamNames.tokens(p.title)
            if (titleTokens.any { it in NOT_A_GAME } || clubsIn(titleTokens).isNotEmpty()) return emptyList()
            return clubsIn(TeamNames.tokens(description)).takeIf { it.size == 2 }.orEmpty()
        }

        /** The known clubs [ordered] names, in the order it names them; a club inside another's name is not one. */
        private fun clubsIn(ordered: List<String>): List<String> {
            val tokens = ordered.toSet()
            val found = swedishKeys.mapNotNull { (id, key) ->
                key.variants.filter { tokens.containsAll(it) }.maxByOrNull { it.size }?.let { id to it }
            }
            return found.filter { (id, words) -> found.none { (other, otherWords) -> other != id && otherWords.size > words.size && otherWords.containsAll(words) } }
                .sortedBy { (_, words) -> words.minOf { w -> ordered.indexOf(w).takeIf { it >= 0 } ?: Int.MAX_VALUE } }.map { it.first }
        }

        internal fun searchStems(names: List<String>): List<String> {
            val stems = names.flatMap { name ->
                val words = name.lowercase().split(' ', '\t').filter { it.isNotEmpty() }
                // A word with no ASCII run of 3 ("Växjö") is searched with LIKE's one-character wildcard for
                // its Swedish letters ("v_xj_"); a name of short words ("HV 71") as a whole ("hv_71").
                words.mapNotNull { word -> ASCII_RUN.findAll(word).maxByOrNull { it.value.length }?.value ?: word.takeIf { it.length >= 3 }?.let(::wildcarded) }
                    .ifEmpty { listOfNotNull(words.joinToString(" ").takeIf { it.length >= 4 }?.let(::wildcarded)) }
            }.distinct()
            return stems.filter { s -> stems.none { other -> other != s && other.length < s.length && s.contains(other) } }
        }
    }
}
