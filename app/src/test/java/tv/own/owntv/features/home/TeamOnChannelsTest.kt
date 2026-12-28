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

    @Test fun `a described game is shown next to games titled with the team, reading the sports guide once`() = runBlocking {
        // Roadmap C10: a titled game or replay used to hide Saturday's "Hockeylördag" altogether.
        var reads = 0
        val saturday = programme("Hockeylördag", "tv4hockey.se", at(29, 15)).copy(id = 999, description = "Rögle BK – Färjestad BK.")
        val withGuide = TeamOnChannels({ q, _, _ -> guide.filter { it.title.lowercase().contains(q) } },
            { keys -> channels.filterKeys { it in keys } }, { now },
            sportsGuide = { _, _ -> reads++; listOf(saturday) })
        val found = withGuide.read(listOf(GuideTeam.swedish(fbk), GuideTeam.swedish(SportsCatalog.teams.first { it.name == "Rögle BK" })))
        assertEquals(3, found.size)
        assertEquals(1, found.count { it.title == "Hockeylördag: Rögle BK – Färjestad BK" })
        assertEquals(1, reads)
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

    // --- Trippelkoll av Mina lag på TV (Färjestad) ---------------------------------------------------

    private fun later(title: String, epg: String, hours: Double, length: Double = 3.0) = programme(title, epg, now + (hours * 3_600_000).toLong())
        .let { it.copy(stopMs = it.startMs + (length * 3_600_000).toLong()) }
    private fun readerOf(vararg guide: EpgProgrammeEntity) = TeamOnChannels(
        { q, from, to -> guide.filter { it.title.lowercase().contains(q) && it.startMs < to && it.stopMs > from } },
        { keys -> keys.associateWith { listOf(ChannelEntity(id = it.hashCode().toLong(), sourceId = 1, name = it, streamUrl = it)) } }, { now })
    private fun titlesFor(vararg guide: EpgProgrammeEntity) = runBlocking { readerOf(*guide).read(listOf(GuideTeam.swedish(fbk))).map { it.title } }

    @Test fun `a game between two followed teams is one card, under the team followed first`() = runBlocking {
        val fhc = SportsCatalog.identity("Frölunda HC", Sport.ICE_HOCKEY)!!
        val found = readerOf(later("SHL: Färjestad - Frölunda", "tv4hockey.se", 7.0)).read(listOf(GuideTeam.swedish(fbk), GuideTeam.swedish(fhc)))
        assertEquals(listOf(SportsCatalog.farjestadId), found.map { it.teamId })
    }

    @Test fun `one game under other titles or a little earlier on another feed is one card with both channels`() = runBlocking {
        val found = readerOf(
            later("SHL: Färjestad - Frölunda", "tv4sportlive2.se", 7.0),
            later("Hockey: Färjestad BK - Frölunda HC", "tv4hockey.se", 6.5, 3.5),
            // The replay three hours later stays its own card.
            later("SHL: Färjestad - Frölunda", "tv4hockey.se", 10.0),
        ).read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf(false, true), found.map { it.replay })
        assertEquals(setOf("tv4sportlive2.se", "tv4hockey.se"), found[0].channels.map { it.name }.toSet())
        // The card says when the first feed starts.
        assertEquals(now + (6.5 * 3_600_000).toLong(), found[0].startMs)
    }

    @Test fun `a long game still on is shown, a day-long block naming the team is not`() {
        assertEquals(listOf("SHL: Färjestad - Frölunda"), titlesFor(later("SHL: Färjestad - Frölunda", "tv4hockey.se", -3.5, 4.0)))
        assertEquals(emptyList<String>(), titlesFor(later("SHL: Färjestad - Frölunda", "tv4hockey.se", -10.0, 24.0)))
    }

    @Test fun `pre-game shows, summaries and junior games are not the team's game`() {
        for (title in listOf("SHL: Förmatch Färjestad - Frölunda", "Sammandrag: Färjestad - Frölunda", "J20 Nationell: Färjestad - Frölunda",
                "SHL Highlights: Färjestad - Frölunda", "SHL Studio: Färjestad - Frölunda"))
            assertEquals(title, emptyList<String>(), titlesFor(later(title, "tv4hockey.se", 7.0)))
    }

    @Test fun `Champions Hockey League and Hockeyallsvenskan games against unknown clubs are found`() {
        for (title in listOf("CHL: Färjestad BK - Tappara", "CHL: Tappara - Färjestad", "Spengler Cup: Färjestad - Davos",
                "Hockeyallsvenskan: Färjestad - Okänt lag"))
            assertEquals(title, listOf(title), titlesFor(later(title, "sportkanalen.se", 7.0)))
        // On a hockey channel the game needs no hockey word.
        assertEquals(listOf("Färjestad - Davos"), titlesFor(later("Färjestad - Davos", "tv4hockey.se", 7.0)))
        assertEquals(emptyList<String>(), titlesFor(later("Färjestad - Davos", "svt1.se", 7.0)))
    }

    @Test fun `realistic guide titles for Färjestad are all found`() {
        for (title in listOf("SHL: Färjestad BK - Frölunda HC", "Ishockey: SHL: Färjestad - Frölunda", "FÄRJESTAD - FRÖLUNDA",
                "Färjestad mot Frölunda", "Färjestad/Frölunda", "SHL: Farjestad BK - Frolunda HC", "SHL: Faerjestad - Froelunda",
                "Hockey: Färjestads BK - Luleå Hockey", "SHL: Färjestad - Örebro Hockey", "SM-final: Färjestad - Skellefteå",
                "Frölunda HC vs Färjestad BK", "SHL: Färjestad - IF Malmö Redhawks", "Hockeyallsvenskan: BIK Karlskoga - Färjestad"))
            assertEquals(title, listOf(title), titlesFor(later(title, "tv4sportlive1.se", 7.0)))
        assertEquals(emptyList<String>(), titlesFor(later("Färjestads BK", "tv4hockey.se", 7.0)))
    }

    @Test fun `a game that has ended leaves the row before the next read`() {
        val ch = listOf(ChannelEntity(id = 1, sourceId = 1, name = "TV4 Hockey", streamUrl = "x"))
        val ended = TeamBroadcast("t", "SHL: Färjestad - Frölunda", now - 10_000, now - 1, ch)
        val coming = TeamBroadcast("t", "SHL: Brynäs - Färjestad", now + 10_000, now + 20_000, ch)
        assertEquals(listOf(coming), gamesOnAt(listOf(ended, coming), now))
        val both = listOf(coming)
        assertTrue(gamesOnAt(both, now) === both)
    }

    /** SQLite's LIKE: A–Z fold to lower case, "_" matches any one character. */
    private fun like(title: String, q: String) = Regex(q.split('_').joinToString(".") { Regex.escape(it) })
        .containsMatchIn(title.map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString(""))
    private fun likeTitles(name: String, vararg titles: String) = runBlocking {
        val guide = titles.map { later(it, "tv4hockey.se", 7.0) }
        TeamOnChannels({ q, _, _ -> guide.filter { like(it.title, q) } },
            { keys -> keys.associateWith { listOf(ChannelEntity(id = 1, sourceId = 1, name = it, streamUrl = it)) } }, { now })
            .read(listOf(GuideTeam.swedish(SportsCatalog.identity(name, Sport.ICE_HOCKEY)!!))).map { it.title }
    }

    @Test fun `AIK is not found in Skellefteå AIK's game, and AIK's own game still is`() {
        assertEquals(emptyList<String>(), likeTitles("AIK", "SHL: Skellefteå AIK - Luleå HF"))
        assertEquals(listOf("Hockeyallsvenskan: AIK - Mora IK"), likeTitles("AIK", "Hockeyallsvenskan: AIK - Mora IK"))
        assertEquals(listOf("SHL: Skellefteå AIK - Luleå HF"), likeTitles("Skellefteå AIK", "SHL: Skellefteå AIK - Luleå HF"))
    }

    @Test fun `Växjö and HV 71 written as the clubs write them are found by the guide search`() {
        assertEquals(listOf("SHL: Växjö - Rögle"), likeTitles("Växjö Lakers HC", "SHL: Växjö - Rögle"))
        assertEquals(listOf("SHL: VÄXJÖ - RÖGLE"), likeTitles("Växjö Lakers HC", "SHL: VÄXJÖ - RÖGLE"))
        assertEquals(listOf("SHL: HV 71 - Frölunda"), likeTitles("HV 71", "SHL: HV 71 - Frölunda"))
        assertEquals(listOf("SHL: HV71 - Frölunda"), likeTitles("HV 71", "SHL: HV71 - Frölunda"))
    }

    @Test fun `a football club followed in Min TV is found on sports channels, never in a hockey game`() = runBlocking {
        val mff = GuideTeam.swedishFootball(SportsCatalog.teams.first { it.sport == Sport.FOOTBALL && it.name == "Malmö FF" })
        val aik = GuideTeam.swedishFootball(SportsCatalog.teams.first { it.sport == Sport.FOOTBALL && it.name == "AIK" })
        fun found(team: GuideTeam, title: String, epg: String = "tv4sportlive1.se") = runBlocking {
            readerOf(later(title, epg, 7.0)).read(listOf(team)).map { it.title } }
        assertEquals(listOf("Allsvenskan: Malmö FF - IFK Göteborg"), found(mff, "Allsvenskan: Malmö FF - IFK Göteborg"))
        assertEquals(listOf("Fotboll: AIK - Djurgården"), found(aik, "Fotboll: AIK - Djurgården"))
        assertEquals(emptyList<String>(), found(mff, "Malmö Redhawks - Frölunda"))
        assertEquals(emptyList<String>(), found(aik, "Hockeyallsvenskan: AIK - Mora IK"))
        assertEquals(emptyList<String>(), found(aik, "AIK - Mora IK", epg = "tv4hockey.se"))
        // Not on a channel that is not a sports channel.
        assertEquals(emptyList<String>(), found(mff, "Malmö FF - IFK Göteborg", epg = "svt1.se"))
    }
    @Test fun `the provider's SHL title with a superscript Live mark is found`() = runBlocking {
        // As the provider writes them (fabricated times): "SHL : Rögle - Färjestad ᴸᶦᵛᵉ".
        val game = programme("SHL : Rögle - Färjestad ᴸᶦᵛᵉ", "tv4hockey.se", at(30, 19))
        val other = programme("SHL : Djurgården - HV71 SHL ᴸᶦᵛᵉ", "tv4sportlive1.se", at(30, 19))
        val r = TeamOnChannels({ q, _, _ -> listOf(game, other).filter { it.title.lowercase().contains(q) } },
            { keys -> channels.filterKeys { it in keys } }, { now })
        val found = r.read(listOf(GuideTeam.swedish(fbk)))
        assertEquals(listOf("SHL : Rögle - Färjestad ᴸᶦᵛᵉ"), found.map { it.title })
        assertEquals(listOf("TV4 Hockey HD"), found[0].channels.map { it.name })
    }
}
