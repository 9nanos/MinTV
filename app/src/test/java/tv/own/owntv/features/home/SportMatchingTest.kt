package tv.own.owntv.features.home

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import java.time.Instant
import java.time.LocalDateTime
import java.util.Locale

/**
 * Matching a followed team's game to the stored guide and the profile's channels (Min TV's "Mina lag
 * på TV"): spellings of the clubs, the channel's guide id, Stockholm time and games over midnight.
 * The search fake behaves as the DAO's `title LIKE '%q%'` in SQLite: case-folded for ASCII only.
 */
class SportMatchingTest {
    private fun local(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(Stockholm).toInstant().toEpochMilli()
    private fun utc(iso: String) = Instant.parse(iso).toEpochMilli()
    private val hour = 60 * 60_000L
    private val now = local(2026, 11, 29, 12)
    private var nextId = 1L
    private fun programme(title: String, start: Long, epg: String = "tv4hockey.se", stop: Long = start + 3 * hour) =
        EpgProgrammeEntity(id = nextId++, sourceId = 1, epgChannelId = epg, startMs = start, stopMs = stop, title = title)

    private val tv4Hockey = ChannelEntity(id = 4, sourceId = 1, name = "TV4 Hockey HD", streamUrl = "h")
    private val sportLive1 = ChannelEntity(id = 3, sourceId = 1, name = "TV4 Sport Live 1 HD", streamUrl = "l")
    private val library = mapOf("tv4hockey.se" to listOf(tv4Hockey), "tv4sportlive1.se" to listOf(sportLive1))

    /** SQLite's default LIKE: only A–Z fold to lower case; "Ä" never matches "a". */
    private fun sqliteLike(title: String, query: String) =
        title.map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString("").contains(query)

    private fun reader(guide: List<EpgProgrammeEntity>, at: Long = now, channels: Map<String, List<ChannelEntity>> = library) =
        TeamOnChannels({ q, from, to ->
            guide.filter { sqliteLike(it.title, q) && it.startMs > from - 24 * hour && it.startMs < to && it.stopMs > from }.sortedBy { it.startMs }
        }, { keys -> channels.filterKeys { it in keys } }, { at })

    private fun club(name: String) = GuideTeam.swedish(SportsCatalog.identity(name, Sport.ICE_HOCKEY)!!)
    private fun titlesFor(team: GuideTeam, vararg titles: String, at: Long = now) = runBlocking {
        reader(titles.mapIndexed { i, t -> programme(t, at + (i + 1) * 4 * hour) }, at).read(listOf(team)).map { it.title }
    }

    // --- Spellings: diacritics, club words, abbreviations ---

    @Test fun `guide titles without Swedish letters still find the club through the ASCII search`() {
        assertEquals(listOf("SHL: Orebro HK - Rogle BK"), titlesFor(club("Örebro HK"), "SHL: Orebro HK - Rogle BK"))
        assertEquals(listOf("SHL: Orebro HK - Rogle BK"), titlesFor(club("Rögle BK"), "SHL: Orebro HK - Rogle BK"))
        assertEquals(listOf("Hockey: Lulea - Brynas"), titlesFor(club("Brynäs IF"), "Hockey: Lulea - Brynas"))
        assertEquals(listOf("SHL: Skelleftea AIK - Timra IK"), titlesFor(club("Timrå IK"), "SHL: Skelleftea AIK - Timra IK"))
    }

    @Test fun `with Swedish letters and without the club word, the same clubs are found`() {
        assertEquals(listOf("SHL: Örebro - Rögle"), titlesFor(club("Örebro HK"), "SHL: Örebro - Rögle"))
        assertEquals(listOf("SHL: Örebro - Rögle"), titlesFor(club("Rögle BK"), "SHL: Örebro - Rögle"))
        assertEquals(listOf("Hockey: Luleå - Brynäs"), titlesFor(club("Luleå HF"), "Hockey: Luleå - Brynäs"))
        assertEquals(listOf("SHL: Björklöven - Linköping"), titlesFor(club("IF Björklöven"), "SHL: Björklöven - Linköping"))
    }

    @Test fun `a club's guide abbreviation alone finds its game`() {
        assertEquals(listOf("SHL: LHF - SAIK"), titlesFor(club("Luleå HF"), "SHL: LHF - SAIK"))
        assertEquals(listOf("SHL: LHF - SAIK"), titlesFor(club("Skellefteå AIK"), "SHL: LHF - SAIK"))
        assertEquals(listOf("SHL: HV71 - FHC"), titlesFor(club("HV 71"), "SHL: HV71 - FHC"))
    }

    @Test fun `AIK's own game is found`() {
        assertEquals(listOf("Hockeyallsvenskan: AIK - Mora IK"), titlesFor(club("AIK"), "Hockeyallsvenskan: AIK - Mora IK"))
    }

    @Ignore("bugg: följer man AIK hittas Skellefteå AIK:s matcher, aliaset 'aik' ingår i 'Skellefteå AIK' (clubsIn/gameIdentity skiljer dem, read gör det inte)")
    @Test fun `AIK is not found in Skellefteå AIK's game`() {
        assertTrue(titlesFor(club("AIK"), "SHL: Skellefteå AIK - Luleå HF").isEmpty())
    }

    @Ignore("bugg: 'Växjö' ger ingen ASCII-söksträng (bara 'lakers'/'vaxjo'), så SQLite-LIKE missar 'SHL: Växjö - Rögle'")
    @Test fun `Växjö written with its Swedish letters is found`() {
        assertEquals(listOf("SHL: Växjö - Rögle"), titlesFor(club("Växjö Lakers HC"), "SHL: Växjö - Rögle"))
    }

    @Ignore("bugg: 'HV 71' med mellanslag ger bara söksträngen 'hv71', så SQLite-LIKE missar 'SHL: HV 71 - Frölunda'")
    @Test fun `HV 71 written with a space, as the club writes it, is found`() {
        assertEquals(listOf("SHL: HV 71 - Frölunda"), titlesFor(club("HV 71"), "SHL: HV 71 - Frölunda"))
    }

    @Test fun `an upstream football team is found without its FC, on sports channels`() {
        val barca = GuideTeam("soccer/83", "FC Barcelona", listOf("BAR"), swedishHockey = false)
        val r = reader(listOf(programme("LaLiga: Barcelona - Real Madrid", now + 4 * hour, epg = "tv4sportlive1.se")))
        val found = runBlocking { r.read(listOf(barca)) }
        assertEquals(listOf("LaLiga: Barcelona - Real Madrid"), found.map { it.title })
        assertEquals(listOf(sportLive1.id), found.single().channels.map { it.id })
    }

    // --- The channel's guide id ---

    @Test fun `a channel's guide id is read as the guide stores it - trimmed and lower case`() {
        val ch = ChannelEntity(id = 7, sourceId = 1, name = "TV4 Hockey", streamUrl = "x", epgChannelId = " TV4Hockey.SE ")
        assertEquals("tv4hockey.se", guideKeyOf(ch, null))
        assertNull(guideKeyOf(ch.copy(epgChannelId = "   "), null))
        assertNull(guideKeyOf(ch.copy(epgChannelId = null), null))
    }

    @Test fun `a guide match overrides the playlist's own guide id`() {
        val ch = ChannelEntity(id = 8, sourceId = 1, name = "Sport Live 1", streamUrl = "x", epgChannelId = "wrong.id")
        val custom = SectionCustomizations(epgMatches = mapOf(CustomizeKeys.channel(ch) to " TV4SportLive1.se"))
        assertEquals("tv4sportlive1.se", guideKeyOf(ch, custom))
        // Another channel without a match keeps its own id.
        val other = ch.copy(id = 9, name = "SVT1", epgChannelId = "SVT1.se")
        assertEquals("svt1.se", guideKeyOf(other, custom))
    }

    @Test fun `a game is shown on every live channel reading its guide, whatever the playlist's casing`() = runBlocking {
        val hd = ChannelEntity(id = 41, sourceId = 1, name = "TV4 Hockey HD", streamUrl = "a", epgChannelId = "TV4Hockey.se")
        val sd = ChannelEntity(id = 42, sourceId = 2, name = "TV4 Hockey", streamUrl = "b", epgChannelId = "tv4hockey.se ")
        val noGuide = ChannelEntity(id = 43, sourceId = 2, name = "TV4 Hockey Backup", streamUrl = "c", epgChannelId = null)
        val game = programme("SHL: Färjestad - Frölunda", now + 6 * hour)
        val r = TeamOnChannels({ q, _, _ -> listOf(game).filter { sqliteLike(it.title, q) } },
            { keys -> liveChannelsByGuideKey(listOf(hd, sd, noGuide), keys) { guideKeyOf(it, null) } }, { now })
        val found = r.read(listOf(club("Färjestad BK")))
        assertEquals(listOf(41L, 42L), found.single().channels.map { it.id })
    }

    @Test fun `a game on a guide no channel of the profile reads is left out`() = runBlocking {
        val game = programme("SHL: Färjestad - Frölunda", now + 6 * hour, epg = "cmore.hockey.se")
        assertTrue(reader(listOf(game)).read(listOf(club("Färjestad BK"))).isEmpty())
    }

    // --- Stockholm time, daylight saving and midnight ---

    @Test fun `today and tomorrow follow the Stockholm calendar, not UTC`() {
        // 23:15 UTC on 1 Dec is 00:15 on 2 Dec in Stockholm: tomorrow, seen at 20:00 on 1 Dec.
        assertEquals(BroadcastDay.TOMORROW, broadcastDay(utc("2026-12-01T23:15:00Z"), utc("2026-12-01T19:00:00Z")))
        // Summer: 22:30 UTC is already 00:30 the next day.
        assertEquals(BroadcastDay.TOMORROW, broadcastDay(utc("2026-06-30T22:30:00Z"), utc("2026-06-30T18:00:00Z")))
        // 23:30 in Stockholm is still today, in winter and summer alike.
        assertEquals(BroadcastDay.TODAY, broadcastDay(local(2026, 12, 1, 23, 30), local(2026, 12, 1, 8)))
        assertEquals(BroadcastDay.TODAY, broadcastDay(local(2026, 7, 1, 23, 30), local(2026, 7, 1, 8)))
        // Just after midnight, yesterday evening's game is no longer "today".
        assertEquals(BroadcastDay.OTHER, broadcastDay(local(2026, 12, 1, 23, 30), local(2026, 12, 2, 0, 5)))
        assertEquals(BroadcastDay.OTHER, broadcastDay(local(2026, 12, 3, 0, 5), local(2026, 12, 1, 23, 59)))
    }

    @Test fun `tomorrow is the next Stockholm day across both daylight-saving changes`() {
        // Autumn: 20:00 to 19:00 the next day is 24 hours, not 23, as the night of 25 Oct 2026 has an hour more.
        val autumnNow = local(2026, 10, 24, 20)
        val autumnGame = local(2026, 10, 25, 19)
        assertEquals(24 * hour, autumnGame - autumnNow)
        assertEquals(BroadcastDay.TOMORROW, broadcastDay(autumnGame, autumnNow))
        assertEquals("19:00", stockholmTime(autumnGame))
        // Spring: the same evenings are 22 hours apart, as the night of 29 Mar 2026 has an hour less.
        val springNow = local(2026, 3, 28, 20)
        val springGame = local(2026, 3, 29, 19)
        assertEquals(22 * hour, springGame - springNow)
        assertEquals(BroadcastDay.TOMORROW, broadcastDay(springGame, springNow))
        assertEquals("19:00", stockholmTime(springGame))
    }

    @Test fun `the hour repeated when clocks go back shows the same wall time, the skipped hour never appears`() {
        assertEquals("02:30", stockholmTime(utc("2026-10-25T00:30:00Z")))
        assertEquals("02:30", stockholmTime(utc("2026-10-25T01:30:00Z")))
        assertEquals("01:59", stockholmTime(utc("2026-03-29T00:59:00Z")))
        assertEquals("03:00", stockholmTime(utc("2026-03-29T01:00:00Z")))
    }

    @Test fun `a past game's label carries its date once it is another Stockholm day`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("23:30", updateLabel(local(2026, 12, 1, 23, 30), local(2026, 12, 1, 23, 50)))
            assertEquals("Tue 1 Dec 23:30", updateLabel(local(2026, 12, 1, 23, 30), local(2026, 12, 2, 0, 10)))
        } finally { Locale.setDefault(previous) }
    }

    @Test fun `a game over midnight is live after midnight and still found`() = runBlocking {
        val game = programme("NHL: Färjestad - Frölunda", local(2026, 12, 1, 23, 30), stop = local(2026, 12, 2, 1, 45))
        val afterMidnight = local(2026, 12, 2, 0, 30)
        val found = reader(listOf(game), afterMidnight).read(listOf(club("Färjestad BK")))
        assertEquals(listOf(game.startMs), found.map { it.startMs })
        assertTrue(found.single().live(afterMidnight))
        assertTrue(!found.single().live(local(2026, 12, 2, 1, 45)))
    }

    @Test fun `the night's rerun after midnight is a replay of the evening's game`() = runBlocking {
        val evening = programme("SHL: Färjestad - Luleå", local(2026, 12, 1, 19), stop = local(2026, 12, 1, 21, 45))
        val rerun = programme("SHL: Färjestad - Luleå", local(2026, 12, 2, 0, 30), stop = local(2026, 12, 2, 3))
        val guide = listOf(evening, rerun)
        // Seen in the evening: the game first, then its rerun.
        val before = reader(guide, local(2026, 12, 1, 18)).read(listOf(club("Färjestad BK")))
        assertEquals(listOf(false, true), before.map { it.replay })
        // Seen after midnight, with the game over: only the rerun, still marked as one.
        val after = reader(guide, local(2026, 12, 2, 0, 15)).read(listOf(club("Färjestad BK")))
        assertEquals(listOf(rerun.startMs to true), after.map { it.startMs to it.replay })
    }

    @Test fun `the same game in UTC and in Stockholm time is one game`() = runBlocking {
        // One guide gives 19:00+01:00, another 18:00Z: the same instant, one entry with both channels.
        val a = programme("SHL: Färjestad - Frölunda", local(2026, 12, 1, 19))
        val b = programme("SHL: Färjestad - Frölunda", utc("2026-12-01T18:00:00Z"), epg = "tv4sportlive1.se")
        val found = reader(listOf(a, b)).read(listOf(club("Färjestad BK")))
        assertEquals(listOf(listOf(tv4Hockey.id, sportLive1.id).sorted()), found.map { it.channels.map { c -> c.id }.sorted() })
    }

    @Test fun `a game that started under three hours ago and is still on is found`() = runBlocking {
        val at = local(2026, 12, 1, 21, 55)
        val game = programme("SHL: Färjestad - Frölunda", local(2026, 12, 1, 19), stop = local(2026, 12, 1, 22, 30))
        assertEquals(1, reader(listOf(game), at).read(listOf(club("Färjestad BK"))).size)
    }

    @Ignore("bugg: en match som fortfarande sänds men började för över 3 h sedan (LOOKBACK_MS) försvinner helt, även som 'senaste match'")
    @Test fun `a long broadcast still on air after three hours is still found`() = runBlocking {
        val at = local(2026, 12, 1, 22, 5)
        val game = programme("SHL: Färjestad - Frölunda", local(2026, 12, 1, 19), stop = local(2026, 12, 1, 22, 30))
        assertEquals(1, reader(listOf(game), at).read(listOf(club("Färjestad BK"))).size)
    }
}
