package tv.own.owntv.features.home

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.sports.SportOnChannels
import tv.own.owntv.core.sports.TeamNames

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
    suspend fun read(teams: List<Team>, days: Int = DAYS): List<TeamBroadcast> {
        if (teams.isEmpty()) return emptyList()
        val t = now()
        val from = t - LOOKBACK_MS
        val to = t + days * DAY_MS
        val found = teams.flatMap { team ->
            val aliases = tv.own.owntv.features.sports.SwedishHockeySource.swedishTeamAliases(team)
            val key = TeamNames.keyOf(tv.own.owntv.core.sports.model.Team(team.id, team.name, aliases = aliases))
            searchStems(listOf(team.name) + aliases)
                .flatMap { stem -> search(stem, from, to) }
                .distinctBy { it.id }
                .filter { p ->
                    val tokens = TeamNames.tokens(p.title).toSet()
                    p.stopMs > t && SportOnChannels.isFixture(p.title) && key.foundIn(tokens) && isHockeyGame(team, tokens)
                }
                .map { team.id to it }
        }
        if (found.isEmpty()) return emptyList()
        val byKey = channels(found.map { it.second.epgChannelId }.toSet())
        return found
            .mapNotNull { (teamId, p) -> byKey[p.epgChannelId].orEmpty().takeIf { it.isNotEmpty() }?.let { Triple(teamId, p, it) } }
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
        private const val MAX = 12
        private val ASCII_RUN = Regex("[a-z0-9]{3,}")

        /**
         * LIKE stems for [names]: per word, the longest ASCII run of 3+ characters, lower case
         * ("Färjestads" → "rjestads", "FBK" → "fbk"). Shorter stems are subsumed by longer ones' rows
         * only when they are substrings, so keep the shortest distinct set.
         */
        private val HOCKEY_WORDS = setOf("hockey", "ishockey", "shl", "hockeyallsvenskan", "allsvenskan")

        /** The title is a game, not a documentary: another known club, or a hockey word, is named too. */
        private fun isHockeyGame(team: Team, tokens: Set<String>): Boolean =
            tokens.any { it in HOCKEY_WORDS } || SportsCatalog.teams.any { other ->
                other.id != team.id && other.sport == team.sport && TeamNames.keyOf(tv.own.owntv.core.sports.model.Team(other.id, other.name,
                    aliases = tv.own.owntv.features.sports.SwedishHockeySource.swedishTeamAliases(other))).foundIn(tokens)
            }

        internal fun searchStems(names: List<String>): List<String> {
            val stems = names.flatMap { name ->
                name.lowercase().split(' ', '\t').mapNotNull { word -> ASCII_RUN.findAll(word).maxByOrNull { it.value.length }?.value }
            }.distinct()
            return stems.filter { s -> stems.none { other -> other != s && other.length < s.length && s.contains(other) } }
        }
    }
}
