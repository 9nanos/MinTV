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

    @Test fun `the diagnosis says how far the guide got - named, games, on your channels, and what fell out`() = runBlocking {
        reader.read(listOf(GuideTeam.swedish(fbk)))
        // Coming: two Brynäs feeds, Frölunda, the documentary, FBK - LHF (no channel).
        val d = reader.diagnosis!!
        assertEquals(5, d.named); assertEquals(4, d.games); assertEquals(2, d.onChannels)
        assertEquals("FBK - LHF", d.example)
        // Nothing naming the team at all: zero, and no example.
        val empty = TeamOnChannels({ _, _, _ -> emptyList() }, { emptyMap() }, { now })
        assertTrue(empty.read(listOf(GuideTeam.swedish(fbk))).isEmpty())
        assertEquals(TeamOnChannels.Diagnosis(0, 0, 0, null), empty.diagnosis)
        // Named, but never as a game: that title is the example.
        val doc = programme("Färjestad – en dokumentär", "svt1.se", at(29, 21))
        val docs = TeamOnChannels({ _, _, _ -> listOf(doc) }, { emptyMap() }, { now })
        docs.read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(TeamOnChannels.Diagnosis(1, 0, 0, "Färjestad – en dokumentär", hits = 1), docs.diagnosis)
        // Nothing to come, but tonight's game is in the past two days: the search works, the guide ends.
        val tonight = programme("SHL: Färjestad - Luleå", "sportkanalen.se", now - 5 * 60 * 60_000L)
        val ended = TeamOnChannels({ _, from, to -> listOf(tonight).filter { it.startMs in from until to } }, { emptyMap() }, { now })
        assertTrue(ended.read(listOf(GuideTeam.swedish(fbk))).isEmpty())
        assertEquals(TeamOnChannels.Diagnosis(0, 0, 0, null, hits = 0, last = tonight), ended.diagnosis)
    }

    @Test fun `a game written without spaces around the dash is found on Sportkanalen`() = runBlocking {
        val tight = programme("SHL: Färjestad-Luleå", "sportkanalen.se", at(29, 19))
        val dash = programme("Färjestad BK–Leksands IF", "sportkanalen.se", at(30, 19))
        val doc = programme("Färjestad-dokumentären", "sportkanalen.se", at(30, 22))
        val sk = listOf(ChannelEntity(id = 9, sourceId = 1, name = "Sportkanalen HD SE", streamUrl = "k"))
        val r = TeamOnChannels({ q, _, _ -> listOf(tight, dash, doc).filter { it.title.lowercase().contains(q) } },
            { keys -> if ("sportkanalen.se" in keys) mapOf("sportkanalen.se" to sk) else emptyMap() }, { now })
        val found = r.read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf("SHL: Färjestad-Luleå", "Färjestad BK–Leksands IF"), found.map { it.title })
        assertEquals(listOf("Sportkanalen HD SE"), found[0].channels.map { it.name })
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
        val found = r.read(listOf(GuideTeam.swedish(fbk)))
        // The real game first; replays after it, marked, never silently hidden.
        assertEquals(listOf("Färjestad - Luleå", "Färjestads BK – Skellefteå AIK", "Färjestad - Luleå (R)"), found.map { it.title })
        assertEquals(listOf(false, true, true), found.map { it.replay })
    }

    @Test fun `the guide's own SHL title on TV4 Hockey tonight is found, as a replay of the evening game`() = runBlocking {
        val tonight = LocalDateTime.of(2026, 11, 29, 22, 0).atZone(Stockholm).toInstant().toEpochMilli()
        fun on(h: Int, m: Int) = LocalDateTime.of(2026, 11, 29, h, m).atZone(Stockholm).toInstant().toEpochMilli()
        val title = "SHL : SHL: Skelleftea - Färjestad Karlstad (M)"
        val game = programme(title, "tv4hockey.se", on(19, 0)).copy(stopMs = on(21, 30))
        val again = programme(title, "tv4hockey.se", on(21, 30)).copy(stopMs = on(23, 59))
        val next = programme("SHL : SHL: Luleaa - Roegle", "tv4hockey.se", on(23, 59))
        val guide = listOf(game, again, next)
        val r = TeamOnChannels({ q, from, to -> guide.filter { it.title.lowercase().contains(q) && it.startMs < to && it.stopMs > from } },
            { keys -> channels.filterKeys { it in keys } }, { tonight })
        val found = r.read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf(title.trim()), found.map { it.title })
        assertTrue(found.single().replay && found.single().live(tonight))
        assertEquals(listOf("TV4 Hockey HD"), found.single().channels.map { it.name })
        // Without the 19:00 airing in the guide, the same programme is the game itself, on now.
        val alone = TeamOnChannels({ q, from, to -> listOf(again).filter { it.title.lowercase().contains(q) && it.startMs < to && it.stopMs > from } },
            { keys -> channels.filterKeys { it in keys } }, { tonight }).read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf(false), alone.map { it.replay })
    }

    @Test fun `a week of past airings does not crowd out tonight's game`() = runBlocking {
        val tonight = at(29, 12)
        // 300 past airings in the guide: a single week-long window with a row limit used to miss the game.
        val past = (1..300).map { programme("Hockey: Färjestad - Brynäs", "tv4hockey.se", tonight - it * 60 * 60_000L) }
        val game = programme("Hockey: Färjestad - Frölunda", "tv4hockey.se", at(29, 19))
        val all = past + game
        val r = TeamOnChannels({ q, from, to -> all.filter { it.title.lowercase().contains(q) && it.startMs < to && it.stopMs > from }
            .sortedBy { it.startMs }.take(200) }, { keys -> channels.filterKeys { it in keys } }, { tonight })
        assertEquals("Hockey: Färjestad - Frölunda", r.read(listOf(GuideTeam.swedish(fbk))).first().title)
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

    private fun foundIn(teamName: String, title: String): Boolean {
        val team = SportsCatalog.identity(teamName, Sport.ICE_HOCKEY)!!
        val core = tv.own.owntv.core.sports.model.Team(team.id, team.name, aliases = GuideTeam.swedishTeamAliases(team))
        return tv.own.owntv.core.sports.TeamNames.keyOf(core).foundIn(tv.own.owntv.core.sports.TeamNames.tokens(title).toSet())
    }

    @Test fun `guide spellings of a Swedish club all find the same team`() {
        for (title in listOf("Hockey: Färjestad - Skellefteå", "SHL: Färjestads BK – Frölunda HC", "FBK - LHF", "Farjestad vs Brynas",
                "Färjestad BK", "SHL : SHL: Skelleftea - Färjestad Karlstad (M)"))
            assertTrue(title, foundIn("Färjestad BK", title))
        assertTrue(foundIn("Leksands IF", "Hockeyallsvenskan: Leksand - AIK"))
        assertTrue(foundIn("Leksands IF", "Leksands IF - Modo"))
        assertTrue(foundIn("Frölunda HC", "Frolunda - Lulea"))
        assertTrue(foundIn("Skellefteå AIK", "SAIK - Rögle"))
        assertTrue(!foundIn("Färjestad BK", "Frölunda HC - Luleå HF"))
        assertTrue(foundIn("HV 71", "HV71 - Frölunda"))
    }

    @Test fun `a game titled only by its show is found from its description`() = runBlocking {
        fun shown(title: String, description: String, start: Long) =
            programme(title, "tv4hockey.se", start).copy(description = description)
        val sports = listOf(
            shown("Hockeylördag", "SHL. Färjestad BK tar emot HV71 i Löfbergs Arena.", at(29, 18)),
            // A studio show naming every game, and highlights, are not a game.
            shown("Hockeylördag: Studio", "Färjestad – HV71 och Rögle – Brynäs.", at(29, 17)),
            shown("Hockeylördag", "Färjestad – HV71, Rögle – Brynäs och Växjö – Linköping.", at(29, 21)),
            shown("Höjdpunkter", "Färjestad mot HV71.", at(29, 22)),
            // Already over.
            shown("Hockeyfredag", "Färjestad BK mot Luleå.", at(28, 18)),
        )
        val described = TeamOnChannels({ _, _, _ -> emptyList() }, { keys -> channels.filterKeys { it in keys } }, { now },
            sportsGuide = { _, _ -> sports })
        val found = described.read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf("Hockeylördag: Färjestad BK – HV 71"), found.map { it.title })
        assertEquals(listOf("TV4 Hockey HD"), found.single().channels.map { it.name })
    }

    @Test fun `a title naming the team wins over descriptions`() = runBlocking {
        val withGuide = TeamOnChannels({ q, _, _ -> guide.filter { it.title.lowercase().contains(q) } },
            { keys -> channels.filterKeys { it in keys } }, { now },
            sportsGuide = { _, _ -> error("not read when a title names the team") })
        assertEquals(2, withGuide.read(listOf(GuideTeam.swedish(fbk))).size)
    }

    @Test fun `the show's Live mark does not split the described title`() {
        val p = programme("SHL: Swedish Hockey League \u1D38\u1DA6\u1D5B\u1D49", "tv4hockey.se", now - 60_000)
            .copy(description = "Färjestad BK möter HV71.")
        assertEquals("SHL: Swedish Hockey League: Färjestad BK – HV 71",
            TeamOnChannels.describedGame(SportsCatalog.farjestadId, p, now)?.title)
    }
}
