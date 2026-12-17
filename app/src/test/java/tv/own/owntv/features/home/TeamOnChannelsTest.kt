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

    @Test fun `with nothing to come, the latest game of the past two days is kept, never a documentary`() = runBlocking {
        val tonight = programme("SHL: Färjestad - Luleå", "sportkanalen.se", now - 5 * 60 * 60_000L)
        val doc = programme("Färjestad – en dokumentär", "svt1.se", now - 4 * 60 * 60_000L)
        val ended = TeamOnChannels({ _, from, to -> listOf(tonight, doc).filter { it.startMs in from until to } }, { emptyMap() }, { now })
        assertTrue(ended.read(listOf(GuideTeam.swedish(fbk))).isEmpty())
        assertEquals(tonight, ended.lastGame)
        // A game to come clears it.
        assertTrue(reader.read(listOf(GuideTeam.swedish(fbk))).isNotEmpty())
        assertEquals(null, reader.lastGame)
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

    @Test fun `a game on a channel whose guide comes from a guide match is shown with that channel`() = runBlocking {
        // As on the owner's Chromecast: TV4 Sport Live 1 has no guide id of its own in the playlist; its guide
        // comes from a match. The game was found in the guide and then lost for want of a channel.
        val game = programme("SHL : Färjestad - Örebro SK", "tv4sportlive1.se", at(29, 19))
        val matched = ChannelEntity(id = 31, sourceId = 1, name = "TV4 Sport Live 1 HD SE", streamUrl = "m", epgChannelId = null)
        val guideMatch = mapOf(31L to "TV4SportLive1.se")
        fun keyOf(ch: ChannelEntity) = (guideMatch[ch.id] ?: ch.epgChannelId)?.trim()?.lowercase()
        val library = TeamOnChannels({ q, _, _ -> listOf(game).filter { it.title.lowercase().contains(q) } },
            { keys -> emptyMap() }, { now })
        assertTrue("the playlist-id lookup alone finds no channel", library.read(listOf(GuideTeam.swedish(fbk))).isEmpty())
        val withLive = TeamOnChannels({ q, _, _ -> listOf(game).filter { it.title.lowercase().contains(q) } },
            { keys -> mergeGuideChannels(emptyMap(), liveChannelsByGuideKey(listOf(matched), keys, ::keyOf)) }, { now })
        val found = withLive.read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf("SHL : Färjestad - Örebro SK"), found.map { it.title })
        assertEquals(listOf(31L), found.single().channels.map { it.id })
    }

    @Test fun `both channel lookups are merged, each channel once`() {
        val a = ChannelEntity(id = 1, sourceId = 1, name = "A", streamUrl = "a")
        val b = ChannelEntity(id = 2, sourceId = 1, name = "B", streamUrl = "b")
        val merged = mergeGuideChannels(mapOf("k" to listOf(a)), mapOf("k" to listOf(a, b), "j" to listOf(b)))
        assertEquals(listOf(1L, 2L), merged.getValue("k").map { it.id })
        assertEquals(listOf(2L), merged.getValue("j").map { it.id })
    }

    private fun game(start: Long, vararg ids: Long) = TeamBroadcast(SportsCatalog.farjestadId, "Färjestad – Brynäs", start, start + 3 * 60 * 60_000L,
        ids.map { ChannelEntity(id = it, sourceId = 1, name = "Kanal $it", streamUrl = "u$it") })
    private fun reminder(channel: Long, start: Long) = tv.own.owntv.core.database.entity.ReminderEntity(id = channel * 10, profileId = 1,
        channelId = channel, channelName = "Kanal $channel", title = "x", startMs = start, stopMs = start + 1, leadMinutes = 5, createdAt = 0)

    @Test fun `OK reminds of a game to come and plays one that has started`() {
        val g = game(at(29, 19), 4)
        assertTrue(g.okReminds(at(29, 18)))
        assertEquals(false, g.okReminds(at(29, 19)))
        assertEquals(false, g.okReminds(at(29, 20)))
    }

    @Test fun `a game's reminder is the one at its start on any of its channels`() {
        val g = game(at(30, 19), 2, 22)
        assertEquals(220L, g.reminderIn(listOf(reminder(4, at(30, 19)), reminder(22, at(30, 19))))?.id)
        assertEquals(null, g.reminderIn(listOf(reminder(2, at(29, 19)), reminder(4, at(30, 19)))))
    }

    private fun replay(start: Long, id: Long) = game(start, id).copy(replay = true)

    @Test fun `watching the team reminds of real games to come once, not replays, started or skipped games`() {
        val now = at(29, 12)
        val coming = game(at(29, 19), 4)
        val twice = game(at(30, 19), 2).copy(teamId = "other")
        val games = listOf(game(at(29, 11), 3), coming, game(at(30, 19), 2), twice, replay(at(29, 22), 5), game(at(30, 21), 6))
        assertEquals(listOf(at(29, 19), at(30, 19), at(30, 21)), gamesToRemind(games, emptyList(), emptySet(), now).map { it.startMs })
        assertEquals(listOf(at(30, 19), at(30, 21)), gamesToRemind(games, listOf(reminder(4, at(29, 19))), emptySet(), now).map { it.startMs })
        // Taken away for one followed team: not set again for the other team in the same game.
        assertEquals(listOf(at(29, 19)), gamesToRemind(games, emptyList(), setOf(games[2].reminderKey, games[5].reminderKey), now).map { it.startMs })
    }

    @Test fun `skipped reminders keep only games to come`() {
        val keys = setOf("a|${at(29, 11)}", "a|${at(29, 19)}", "broken")
        assertEquals(setOf("a|${at(29, 19)}"), pruneSkippedReminders(keys, at(29, 12)))
    }
}
