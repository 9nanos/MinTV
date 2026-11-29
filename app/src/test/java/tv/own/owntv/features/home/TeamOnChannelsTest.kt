package tv.own.owntv.features.home

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import java.time.LocalDateTime

class TeamOnChannelsTest {
    private val now = LocalDateTime.of(2026, 11, 29, 12, 0).atZone(Stockholm).toInstant().toEpochMilli()
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 11, day, hour, 0).atZone(Stockholm).toInstant().toEpochMilli()
    private val fbk = SportsCatalog.team(SportsCatalog.farjestadId)!!
    private var nextId = 1L
    private fun programme(title: String, epg: String, start: Long) =
        EpgProgrammeEntity(id = nextId++, sourceId = 1, epgChannelId = epg, startMs = start, stopMs = start + 3 * 60 * 60_000L, title = title)

    private val guide = listOf(
        programme("Hockey: Färjestad - Brynäs", "tv4sportlive2.se", at(30, 19)),
        programme("Färjestads BK – Frölunda HC", "tv4hockey.se", at(29, 19)),
        programme("Hockey: Färjestad - Brynäs", "tv4sportlive2.backup", at(30, 19)),
        programme("Färjestad – en dokumentär", "svt1.se", at(29, 21)),
        programme("Leksand - AIK", "tv4sportlive1.se", at(29, 19)),
        programme("FBK - LHF", "nothere.se", at(29, 19)),
    )
    private val channels = mapOf(
        "tv4sportlive2.se" to listOf(ChannelEntity(id = 2, sourceId = 1, name = "TV4 Sport Live 2 HD", streamUrl = "x")),
        "tv4sportlive2.backup" to listOf(ChannelEntity(id = 22, sourceId = 2, name = "TV4 Sport Live 2", streamUrl = "y")),
        "tv4hockey.se" to listOf(ChannelEntity(id = 4, sourceId = 1, name = "TV4 Hockey HD", streamUrl = "z")),
        "svt1.se" to listOf(ChannelEntity(id = 1, sourceId = 1, name = "SVT1", streamUrl = "s")),
        "tv4sportlive1.se" to listOf(ChannelEntity(id = 3, sourceId = 1, name = "TV4 Sport Live 1 HD", streamUrl = "w")),
    )
    private val queries = mutableListOf<String>()
    private val reader = TeamOnChannels({ q, _, _ -> queries += q; guide.filter { it.title.lowercase().contains(q) } },
        { keys -> channels.filterKeys { it in keys } }, { now })

    @Test fun `Färjestad's games are found in every spelling, with their channels`() = runBlocking {
        val found = reader.read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf("Färjestads BK – Frölunda HC", "Hockey: Färjestad - Brynäs"), found.map { it.title })
        assertEquals(listOf("TV4 Hockey HD"), found[0].channels.map { it.name })
        // One game on two playlists: one entry with both channels.
        assertEquals(setOf(2L, 22L), found[1].channels.map { it.id }.toSet())
    }

    @Test fun `a documentary, another club's game and a channel you do not have are left out`() = runBlocking {
        val titles = reader.read(listOf(GuideTeam.swedish(fbk))).map { it.title }
        assertTrue(titles.none { "dokument" in it || "Leksand" in it || "LHF" in it })
    }

    @Test fun `the guide is searched with a few ASCII stems`() = runBlocking {
        reader.read(listOf(GuideTeam.swedish(fbk)))
        assertTrue(queries.toString(), queries.size <= 4 && queries.all { q -> q.all { it in 'a'..'z' || it in '0'..'9' } })
        assertTrue(TeamOnChannels.searchStems(listOf("Färjestads BK", "FBK")).containsAll(listOf("rjestads", "fbk")))
    }

    @Test fun `a replay of a game already shown is left out, also under another spelling`() = runBlocking {
        val shown = programme("Hockey: Färjestad - Skellefteå", "tv4hockey.se", at(28, 19))
        val replay = programme("Färjestads BK – Skellefteå AIK", "tv4hockey.se", at(29, 23))
        val marked = programme("Färjestad - Luleå (R)", "tv4hockey.se", at(30, 10))
        val live = programme("Färjestad - Luleå", "tv4hockey.se", at(30, 19))
        val r = TeamOnChannels({ q, _, _ -> listOf(shown, replay, marked, live).filter { it.title.lowercase().contains(q) } },
            { keys -> channels.filterKeys { it in keys } }, { now })
        assertEquals(listOf("Färjestad - Luleå"), r.read(listOf(GuideTeam.swedish(fbk))).map { it.title })
    }

    @Test fun `a team followed upstream is found on sports channels only`() = runBlocking {
        val nhl = GuideTeam("hockey/1", "Toronto Maple Leafs", listOf("TOR"), swedishHockey = false)
        val onSport = programme("NHL: Toronto Maple Leafs - Boston Bruins", "tv4sportlive1.se", at(30, 1))
        val onSvt = programme("Toronto Maple Leafs - Boston Bruins", "svt1.se", at(30, 2))
        val r = TeamOnChannels({ q, _, _ -> listOf(onSport, onSvt).filter { it.title.lowercase().contains(q) } },
            { keys -> channels.filterKeys { it in keys } }, { now })
        assertEquals(listOf("TV4 Sport Live 1 HD"), r.read(listOf(nhl)).flatMap { b -> b.channels.map { it.name } })
    }

    @Test fun `the return game with home and away swapped is a new game, not a replay`() = runBlocking {
        val first = programme("Hockey: Färjestad - Skellefteå", "tv4hockey.se", at(27, 19))
        val returnGame = programme("SHL: Skellefteå - Färjestad", "tv4hockey.se", at(30, 19))
        val r = TeamOnChannels({ q, _, _ -> listOf(first, returnGame).filter { it.title.lowercase().contains(q) } },
            { keys -> channels.filterKeys { it in keys } }, { now })
        assertEquals(listOf("SHL: Skellefteå - Färjestad"), r.read(listOf(GuideTeam.swedish(fbk))).map { it.title })
    }
}
