package tv.own.owntv.features.home

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.sports.SportOnChannels
import tv.own.owntv.core.sports.TeamNames

/**
 * A followed team to look for in the guide: Min TV's Swedish clubs (with their known aliases and a
 * hockey check) or a team followed in the upstream Sports settings (any sport, sports channels only).
 */
internal data class GuideTeam(val id: String, val name: String, val aliases: List<String>, val swedishHockey: Boolean) {
    companion object {
        fun swedish(team: Team) = GuideTeam(team.id, team.name,
            tv.own.owntv.features.sports.SwedishHockeySource.swedishTeamAliases(team), swedishHockey = true)
    }
}

/** A followed team's game in the stored guide: the programme and every visible channel carrying it. */
internal data class TeamBroadcast(val teamId: String, val title: String, val startMs: Long, val stopMs: Long,
    val channels: List<ChannelEntity>) {
    fun live(now: Long) = now in startMs until stopMs
}

/**
 * "Where does Färjestad play?" answered from the stored TV guide only: no match API, no scraping. A
 * programme counts when its title names the team in any known spelling (Färjestad, Färjestads BK, FBK,
 * Farjestad: Core's [TeamNames] with Min TV's aliases) and reads like a fixture ("A – B", "A vs B").
 * The guide is searched with a few ASCII title stems (SQLite LIKE folds ASCII only), then checked
 * exactly; channels are the profile's visible ones carrying that guide.
 */
internal class TeamOnChannels(
    private val search: suspend (query: String, from: Long, to: Long) -> List<EpgProgrammeEntity>,
    private val channels: suspend (epgKeys: Set<String>) -> Map<String, List<ChannelEntity>>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun read(teams: List<GuideTeam>, days: Int = DAYS): List<TeamBroadcast> {
        if (teams.isEmpty()) return emptyList()
        val t = now()
        // Searched from a week back: an earlier airing of the same game marks later ones as replays.
        val from = t - REPLAY_LOOKBACK_MS
        val to = t + days * DAY_MS
        val found = teams.distinctBy { it.id }.flatMap { team ->
            val key = TeamNames.keyOf(tv.own.owntv.core.sports.model.Team(team.id, team.name, aliases = team.aliases))
            val games = searchStems(listOf(team.name) + team.aliases)
                .flatMap { stem -> search(stem, from, to) }
                .distinctBy { it.id }
                .filter { p ->
                    val tokens = TeamNames.tokens(p.title).toSet()
                    SportOnChannels.isFixture(p.title) && key.foundIn(tokens) && tokens.none { it in NOT_LIVE } &&
                        (!team.swedishHockey || isHockeyGame(team.id, tokens))
                }
            withoutReplays(games, t).map { team to it }
        }
        if (found.isEmpty()) return emptyList()
        val byKey = channels(found.map { it.second.epgChannelId }.toSet())
        return found
            .mapNotNull { (team, p) ->
                byKey[p.epgChannelId].orEmpty()
                    // A team from the upstream settings (any sport) counts on sports channels only.
                    .filter { team.swedishHockey || SportOnChannels.isSportsChannel(it.name) || SportOnChannels.isSportsChannel(p.epgChannelId) }
                    .takeIf { it.isNotEmpty() }?.let { Triple(team.id, p, it) }
            }
            // One game on several feeds or playlists: one entry with every channel carrying it.
            .groupBy { (teamId, p, _) -> Triple(teamId, p.startMs, TeamNames.tokens(p.title).toSet()) }
            .map { (_, same) ->
                val (teamId, p, _) = same.first()
                TeamBroadcast(teamId, p.title.trim(), p.startMs, p.stopMs,
                    same.flatMap { it.third }.distinctBy { it.id }.sortedByDescending { SportOnChannels.isSportsChannel(it.name) })
            }
            .sortedBy { it.startMs }
            .take(MAX)
    }

    companion object {
        const val REFRESH_MS = 5 * 60_000L
        private const val DAYS = 7
        private const val DAY_MS = 24 * 60 * 60_000L
        /** A game that started up to three hours ago may still be on. */
        private const val LOOKBACK_MS = 3 * 60 * 60_000L
        private const val REPLAY_LOOKBACK_MS = 7 * DAY_MS
        /** Later airings this long after the first one of the same game are replays. */
        private const val REPLAY_GAP_MS = 60 * 60_000L

        /** Title words of a programme that is not the game live: replays, highlights, studio shows. */
        private val NOT_LIVE = setOf("repris", "r", "rerun", "replay", "hojdpunkter", "highlights", "sammandrag",
            "studio", "magasin", "efterspel", "forsnack")

        /** Words that say nothing about which game a title is: left out of the game's identity. */
        private val FRAME = setOf("hockey", "ishockey", "shl", "hockeyallsvenskan", "allsvenskan", "live", "direkt", "match")

        /**
         * Only the first airing of each game, and only when it is still on or to come: the same pair of
         * teams again an hour or more later is a replay ("Färjestad – Skellefteå" re-run the next day).
         */
        internal fun withoutReplays(games: List<EpgProgrammeEntity>, now: Long): List<EpgProgrammeEntity> =
            games.sortedBy { it.startMs }
                .fold(mutableListOf<Pair<List<String>, MutableList<EpgProgrammeEntity>>>()) { groups, p ->
                    val id = gameIdentity(TeamNames.tokens(p.title))
                    // Same game: the same clubs in the same order (home first), or the same words.
                    // "Färjestad – Skellefteå" and "Skellefteå – Färjestad" are two different games.
                    val same = groups.firstOrNull { (other, _) -> other == id }
                    if (same != null) same.second += p else groups += id to mutableListOf(p)
                    groups
                }
                .flatMap { (_, airings) ->
                    val first = airings.first().startMs
                    airings.filter { it.startMs - first < REPLAY_GAP_MS }
                }
                .filter { it.stopMs > now && it.startMs > now - LOOKBACK_MS }
        private const val MAX = 12
        private val ASCII_RUN = Regex("[a-z0-9]{3,}")

        /**
         * LIKE stems for [names]: per word, the longest ASCII run of 3+ characters, lower case
         * ("Färjestads" → "rjestads", "FBK" → "fbk"). Shorter stems are subsumed by longer ones' rows
         * only when they are substrings, so keep the shortest distinct set.
         */
        private val HOCKEY_WORDS = setOf("hockey", "ishockey", "shl", "hockeyallsvenskan", "allsvenskan")

        /** The title is a game, not a documentary: another known club, or a hockey word, is named too. */
        private val swedishKeys by lazy {
            SportsCatalog.teams.filter { it.sport == Sport.ICE_HOCKEY }.map { team ->
                team.id to TeamNames.keyOf(tv.own.owntv.core.sports.model.Team(team.id, team.name,
                    aliases = tv.own.owntv.features.sports.SwedishHockeySource.swedishTeamAliases(team)))
            }
        }

        private fun isHockeyGame(teamId: String, tokens: Set<String>): Boolean =
            tokens.any { it in HOCKEY_WORDS } || swedishKeys.any { (id, key) -> id != teamId && key.foundIn(tokens) }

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
            return ordered.filter { it !in FRAME && it !in NOT_LIVE }
        }

        internal fun searchStems(names: List<String>): List<String> {
            val stems = names.flatMap { name ->
                name.lowercase().split(' ', '\t').mapNotNull { word -> ASCII_RUN.findAll(word).maxByOrNull { it.value.length }?.value }
            }.distinct()
            return stems.filter { s -> stems.none { other -> other != s && other.length < s.length && s.contains(other) } }
        }
    }
}
