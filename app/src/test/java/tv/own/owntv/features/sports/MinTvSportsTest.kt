package tv.own.owntv.features.sports

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.GuideSportItem

class MinTvSportsTest {
    private fun ch(id: Long, name: String) = ChannelEntity(id = id, sourceId = 10, remoteId = "r$id", name = name, streamUrl = "https://example.invalid/$id")
    private fun item(title: String, sport: GuideSport, vararg channels: String) =
        GuideSportItem(sport, title, 0, 1, channels.mapIndexed { i, n -> ch(i.toLong() + 1, n) })

    @Test fun shlFixtureOnAHockeyChannelCountsAsHockey() {
        val (sport, own) = MinTvSports.onOwnChannels(item("SHL: Skellefteå – Luleå", GuideSport.OTHER, "TV4 Hockey FHD SE"))!!
        assertEquals(MinTvSport.HOCKEY, sport)
        assertEquals(listOf("TV4 Hockey FHD SE"), own.channels.map { it.name })
        assertEquals(MinTvSport.HOCKEY, MinTvSports.of(item("Färjestad – Frölunda", GuideSport.OTHER, "Expressen TV HD SE")))
        assertEquals(MinTvSport.HOCKEY, MinTvSports.of(item("Ishockey: JVM Sverige – Finland", GuideSport.ICE_HOCKEY, "SVT1 HD")))
    }
    @Test fun golfDartsAndCrossCountryComeFromTheTitle() {
        assertEquals(MinTvSport.GOLF, MinTvSports.of(item("Golf: PGA-touren", GuideSport.GOLF, "Eurosport 2 HD SE")))
        assertEquals(MinTvSport.DARTS, MinTvSports.of(item("Dart: VM", GuideSport.DARTS, "Viaplay Sport HD SE")))
        assertEquals(MinTvSport.CROSS_COUNTRY, MinTvSports.of(item("Längdskidor: Tour de Ski", GuideSport.WINTER, "V Sport Vinter HD SE")))
        assertEquals(MinTvSport.CROSS_COUNTRY, MinTvSports.of(item("Ski Classics: Bad Gastein", GuideSport.OTHER, "Kanal 5 HD SE")))
    }
    @Test fun filmsFootballAndOtherChannelsNeverCount() {
        // The guide filed this film as football because of "League".
        assertNull(MinTvSports.onOwnChannels(item("DC League of Super-Pets", GuideSport.FOOTBALL, "Kanal 5 HD SE")))
        assertNull(MinTvSports.onOwnChannels(item("College Football: Hawaii Bowl", GuideSport.AMERICAN_FOOTBALL, "ESPN HD US")))
        assertNull(MinTvSports.onOwnChannels(item("Serie A: Milan – Inter", GuideSport.FOOTBALL, "TV4 Fotboll HD SE")))
        // One of the owner's sports, but only on a channel outside Hockey & sport.
        assertNull(MinTvSports.onOwnChannels(item("NHL: Florida – St. Louis", GuideSport.ICE_HOCKEY, "ESPN HD US")))
    }
    @Test fun chipsFilterAndNoneChosenMeansAll() {
        assertTrue(MinTvSports.passes(MinTvSport.GOLF, emptySet()))
        assertTrue(MinTvSports.passes(MinTvSport.GOLF, setOf(MinTvSport.GOLF, MinTvSport.DARTS)))
        assertFalse(MinTvSports.passes(MinTvSport.HOCKEY, setOf(MinTvSport.GOLF)))
        assertFalse(MinTvSports.passes(null, emptySet()))
    }
    // 2026-12-27 23:30 Stockholm (a fabricated evening): tomorrow's games are read, the day after is not.
    private val now = java.time.ZonedDateTime.of(2026, 12, 27, 23, 30, 0, 0, java.time.ZoneId.of("Europe/Stockholm")).toInstant().toEpochMilli()
    private val hour = 3_600_000L
    private fun p(id: Long, key: String, title: String, start: Long) =
        EpgProgrammeEntity(id = id, sourceId = 1, epgChannelId = key, startMs = start, stopMs = start + 2 * hour, title = title)

    @Test fun upcomingShowsTomorrowsShlAndTonightsDartsOnTheOwnersChannels() {
        val hockey = ch(1, "TV4 Hockey FHD SE"); val extra = ch(2, "V Sport Extra HD SE"); val tv10 = ch(3, "TV10 HD SE")
        val live1 = ch(4, "TV4 Sport Live 1 HD SE"); val other = ch(5, "Hockeyettan TV HD SE")
        val byKey = mapOf("tv4hockey.se" to listOf(hockey), "vsportextra.se" to listOf(extra), "tv10.se" to listOf(tv10),
            "live1.se" to listOf(live1), "other.se" to listOf(other))
        val rows = listOf(
            p(1, "tv4hockey.se", "Skellefteå – Luleå", now + 19 * hour),
            p(2, "tv4hockey.se", "Nyheterna", now + 2 * hour),
            p(3, "vsportextra.se", "Dart: VM", now + 14 * hour),
            p(4, "tv10.se", "Dart: VM", now + 14 * hour),
            p(5, "live1.se", "Arsenal – Chelsea", now + 15 * hour),
            p(6, "other.se", "Hockeyettan: Kalix – Piteå", now + 18 * hour),
            p(7, "tv4hockey.se", "Repris: Frölunda – Rögle", now + 3 * hour),
            p(8, "tv4hockey.se", "Färjestad – Brynäs", now + 43 * hour),
            p(9, "tv4hockey.se", "Leksand – HV71", now - hour),
            p(10, "tv10.se", "DC League of Super-Pets", now + 16 * hour),
            // The provider's own spelling, with a superscript Live mark; SHL counts on Sport Live too.
            p(11, "tv4hockey.se", "SHL : Rögle - Färjestad ᴸᶦᵛᵉ", now + 19 * hour + 15 * 60_000L),
            p(12, "live1.se", "SHL : Djurgården - HV71 SHL ᴸᶦᵛᵉ", now + 19 * hour + 15 * 60_000L),
        )
        val found = MinTvSports.upcoming(rows, byKey, now)
        assertEquals(listOf("Dart: VM", "Skellefteå – Luleå", "SHL : Rögle - Färjestad ᴸᶦᵛᵉ", "SHL : Djurgården - HV71 SHL ᴸᶦᵛᵉ"),
            found.map { it.title })
        assertEquals(listOf("V Sport Extra HD SE", "TV10 HD SE"), found[0].channels.map { it.name })
        assertEquals("sport:DARTS", found[0].teamId)
    }
    @Test fun theOwnersSportsComeBeforeOtherHockey() {
        assertTrue(MinTvSports.isOwnersPick("Sport · 2027 IIHF World Junior Championship : Kanada – Lettland"))
        assertTrue(MinTvSports.isOwnersPick("SHL: Skellefteå – Luleå"))
        assertTrue(MinTvSports.isOwnersPick("Skellefteå – Luleå"))
        assertTrue(MinTvSports.isOwnersPick("Golf · Tomorrows Golf Men : TGL – Match 1"))
        assertTrue(MinTvSports.isOwnersPick("Dart: VM"))
        assertFalse(MinTvSports.isOwnersPick("HockeyAllsvenskan : Nybro – Visby Roma"))
        assertFalse(MinTvSports.isOwnersPick("Ishockey · NHL : Calgary Flames – Vancouver Canucks"))
    }
    @Test fun aGuideBlockToFiveInTheMorningIsNotLiveAllNight() {
        val start = now - 4 * hour
        assertFalse(MinTvSports.plausiblyLive(MinTvSport.HOCKEY, start, now + 4 * hour, now))
        assertTrue(MinTvSports.plausiblyLive(MinTvSport.HOCKEY, now - 2 * hour, now + 6 * hour, now))
        assertTrue(MinTvSports.plausiblyLive(MinTvSport.DARTS, start, now + hour, now))
        assertFalse(MinTvSports.plausiblyLive(MinTvSport.GOLF, now + hour, now + 3 * hour, now))
        assertFalse(MinTvSports.plausiblyLive(MinTvSport.GOLF, now - 3 * hour, now - hour, now))
    }
    @Test fun theChipsReadTheSportFromATitle() {
        assertEquals(MinTvSport.HOCKEY, MinTvSports.sportOfTitle("SHL : Rögle - Färjestad ᴸᶦᵛᵉ"))
        assertEquals(MinTvSport.HOCKEY, MinTvSports.sportOfTitle("Skellefteå – Luleå"))
        assertEquals(MinTvSport.DARTS, MinTvSports.sportOfTitle("PDC World Darts Championship : Day 15 ᴸᶦᵛᵉ"))
        assertEquals(MinTvSport.GOLF, MinTvSports.sportOfTitle("Golf · Tomorrows Golf Men : TGL – Match 2"))
        assertNull(MinTvSports.sportOfTitle("Arsenal – Chelsea"))
        assertNull(MinTvSports.sportOfTitle("Nyheterna"))
    }
    @Test fun dartsTimedFromAnotherCountrysGuidePlaysTheLikelySwedishChannel() {
        val viaplay = ch(7, "Viaplay Sport HD SE"); val extra = ch(8, "V Sport Extra HD SE"); val hockey = ch(1, "TV4 Hockey FHD SE")
        assertEquals(listOf("Viaplay Sport HD SE"), MinTvSports.dartsCarriers(listOf(hockey, extra, viaplay)).map { it.name })
        // Fabricated foreign guide rows: two channels with the same afternoon session, an evening session, a replay.
        val rows = listOf(
            // As the provider writes them: "ᴸᶦᵛᵉ" marks a live broadcast; an unmarked one is a replay.
            p(20, "skysportsmainevent.uk", "PDC World Darts Championship : Day 15 ᴸᶦᵛᵉ", now + 13 * hour),
            p(21, "dazn2.de", "World Darts Championship 26/27 : Tag 15 - Session 1 ᴸᶦᵛᵉ", now + 13 * hour + 30 * 60_000L),
            p(22, "skysportsmainevent.uk", "PDC World Darts Championship : Day 15 ᴸᶦᵛᵉ", now + 19 * hour),
            p(23, "skysportsplus.uk", "PDC World Darts Championship : Day 14", now + 16 * hour),
            p(24, "skysportsmainevent.uk", "Football", now + 14 * hour),
        )
        val found = MinTvSports.dartsSessions(rows, setOf("tv4hockey.se"), MinTvSports.dartsCarriers(listOf(viaplay, extra)), now)
        assertEquals(listOf(now + 13 * hour, now + 19 * hour), found.map { it.startMs })
        assertTrue(found.all { it.probable && it.teamId == MinTvSports.DARTS_WORLD })
        assertEquals("Viaplay Sport HD SE", found[0].channels.first().name)
        assertEquals(now + 15 * hour + 30 * 60_000L, found[0].stopMs)
        // No likely channel among the owner's: no card at all.
        assertTrue(MinTvSports.dartsSessions(rows, emptySet(), emptyList(), now).isEmpty())
    }

    @Test fun liveNowKeepsOnlyTheOwnersSportsOnAirAndDropsReplays() {
        val start = now - hour
        // What the owner's TV showed on New Year's morning (2027-01-01): only the real live broadcast stays.
        assertTrue(MinTvSports.liveNow("SHL : Rögle - Färjestad ᴸᶦᵛᵉ", start, now + hour, now, requireMark = true))
        assertFalse(MinTvSports.liveNow("SHL : Björklöven - Skellefteå", start, now + hour, now, requireMark = true))
        assertFalse(MinTvSports.liveNow("Premier League Stories", start, now + hour, now, requireMark = false))
        assertFalse(MinTvSports.liveNow("Höjdpunkter", start, now + hour, now, requireMark = false))
        assertFalse(MinTvSports.liveNow("Längdskidor: Tour de Ski – repris", start, now + hour, now, requireMark = false))
        assertTrue(MinTvSports.liveNow("Längdskidor: Tour de Ski, sprint", start, now + hour, now, requireMark = false))
        assertTrue(MinTvSports.liveMarked("PDC World Darts Championship : Day 15 ᴸᶦᵛᵉ"))
        assertFalse(MinTvSports.liveMarked("PDC World Darts Championship : Day 14"))
    }

    @Test fun bookedSlotsCarryTourDeSkiAndDartsLiveAndToCome() {
        // Fabricated slot names in the provider's pattern (times Swedish, as on New Year's Day).
        val at = java.time.ZonedDateTime.of(2027, 1, 1, 11, 0, 0, 0, java.time.ZoneId.of("Europe/Stockholm")).toInstant().toEpochMilli()
        val ski = ch(31, "LIVE | TOUR DE SKI: SPRINT, KLASSISK STIL (D/H) | Fri 01 Jan 10:45 CET (SE) | Example | SE: EXAMPLE PPV 3")
        val dartSv = ch(32, "NEXT | PDC DART WORLD DARTS CHAMPIONSHIP (SVE) | Fri 01 Jan 13:30 CET (SE) | Example | SE: EXAMPLE PPV 5")
        val dartEn = ch(33, "NEXT | PDC DART WORLD DARTS CHAMPIONSHIP (ENG) | Fri 01 Jan 13:30 CET (SE) | Example | SE: EXAMPLE PPV 6")
        val football = ch(34, "NEXT | Arsenal - Chelsea | Fri 01 Jan 18:30 CET (SE) | Example | SE: EXAMPLE PPV 7")
        val ended = ch(35, "ENDED | TOUR DE SKI: PROLOG | Thu 31 Dec 12:00 CET (SE) | Example | SE: EXAMPLE PPV 8")
        val empty = ch(36, "SE: EXAMPLE PPV 9")
        val found = MinTvSports.ppvSessions(listOf(ski, dartEn, dartSv, football, ended, empty), at)
        assertEquals(listOf("TOUR DE SKI: SPRINT, KLASSISK STIL (D/H)", "PDC DART WORLD DARTS CHAMPIONSHIP"), found.map { it.title })
        assertTrue(found[0].live(at))
        assertEquals("ppv:CROSS_COUNTRY", found[0].teamId)
        // One darts card, the Swedish commentary first.
        assertEquals(listOf(32L, 33L), found[1].channels.map { it.id })
        assertEquals("ppv:DARTS", found[1].teamId)
        assertFalse(found[1].live(at))
    }

    @Test fun whereTheGuideMarksLiveAnUnmarkedGameToComeIsAReplay() {
        val tv4 = ch(1, "TV4 Hockey FHD SE")
        val rows = listOf(p(40, "tv4hockey.se", "SHL : HV71 - Örebro", now + 2 * hour), p(41, "tv4hockey.se", "SHL : Luleå - Frölunda ᴸᶦᵛᵉ", now + 20 * hour))
        val byKey = mapOf("tv4hockey.se" to listOf(tv4))
        assertEquals(2, MinTvSports.upcoming(rows, byKey, now).size)
        assertEquals(listOf("SHL : Luleå - Frölunda ᴸᶦᵛᵉ"), MinTvSports.upcoming(rows, byKey, now, requireMark = true).map { it.title })
    }

    /** SHL ranks above NHL in Kommande, also when the NHL game starts first (owner's TV, 2027-01-02). */
    @Test fun theOwnersSportsComeBeforeOtherHockeyInComingUp() {
        val vinter = ch(2, "V Sport Vinter HD SE")
        val live1 = ch(3, "TV4 Sport Live 1 HD SE")
        val rows = listOf(p(50, "vsportvinter.se", "NHL : Pittsburgh Penguins - Minnesota Wild ᴸᶦᵛᵉ", now + hour),
            p(51, "tv4sportlive1.se", "SHL : Luleå - Björklöven ᴸᶦᵛᵉ", now + 2 * hour),
            p(52, "vsportvinter.se", "NHL : Chicago Blackhawks - Boston Bruins ᴸᶦᵛᵉ", now + 3 * hour),
            p(53, "tv4sportlive1.se", "SHL : Färjestad - Timrå ᴸᶦᵛᵉ", now + 20 * hour))
        val byKey = mapOf("vsportvinter.se" to listOf(vinter), "tv4sportlive1.se" to listOf(live1))
        assertEquals(listOf("SHL : Luleå - Björklöven ᴸᶦᵛᵉ", "SHL : Färjestad - Timrå ᴸᶦᵛᵉ",
            "NHL : Pittsburgh Penguins - Minnesota Wild ᴸᶦᵛᵉ", "NHL : Chicago Blackhawks - Boston Bruins ᴸᶦᵛᵉ"),
            MinTvSports.upcoming(rows, byKey, now).map { it.title })
        // Twelve NHL games first in time do not crowd out a later SHL game.
        val many = (0 until 12).map { i -> p(60L + i, "vsportvinter.se", "NHL : Game $i ᴸᶦᵛᵉ", now + hour + i * 60_000L) } + rows[3]
        assertEquals("SHL : Färjestad - Timrå ᴸᶦᵛᵉ", MinTvSports.upcoming(many, byKey, now).first().title)
    }

    /** The provider's guide for TV4 Sport Live 1 and 2 on 2 January, as read that evening (titles and times). */
    @Test fun saturdaysShlOnSportLiveOneAndTwoAreBothComingUp() {
        val day = java.time.ZonedDateTime.of(2027, 1, 2, 14, 28, 0, 0, java.time.ZoneId.of("Europe/Stockholm")).toInstant().toEpochMilli()
        fun at(h: Int, m: Int) = java.time.ZonedDateTime.of(2027, 1, 2, h, m, 0, 0, java.time.ZoneId.of("Europe/Stockholm")).toInstant().toEpochMilli()
        fun row(id: Long, key: String, title: String, start: Long, stop: Long) = p(id, key, title, start).copy(stopMs = stop)
        val rows = listOf(row(70, "tv4sportlive2.se", "Höjdpunkter", at(5, 0), at(15, 0)),
            row(71, "tv4sportlive2.se", "SHL : Färjestad - Timrå ᴸᶦᵛᵉ", at(15, 0), at(17, 45)),
            row(72, "tv4sportlive2.se", "SHL : Rögle - Brynäs ᴸᶦᵛᵉ", at(17, 45), at(20, 30)),
            row(73, "tv4sportlive2.se", "SHL : Färjestad - Timrå", at(20, 30), at(23, 0)),
            row(74, "tv4sportlive1.se", "Höjdpunkter", at(5, 0), at(15, 0)),
            row(75, "tv4sportlive1.se", "SHL : Luleå - Björklöven ᴸᶦᵛᵉ", at(15, 0), at(18, 0)),
            // Golf and NHL without the live mark are replays; the junior world championship has no team names.
            row(76, "vsportgolf.se", "DP World Tour : The Open Championship - Final Round", at(14, 30), at(23, 59)),
            row(77, "vsportvinter.se", "NHL : Pittsburgh Penguins - Minnesota Wild", at(15, 0), at(17, 0)),
            row(78, "svt2.se", "Ishockey: Junior-VM : Kvartsfinal ᴸᶦᵛᵉ", at(18, 30), at(22, 10)))
        val byKey = mapOf("tv4sportlive2.se" to listOf(ch(4, "TV4 Sport Live 2 HD SE")), "tv4sportlive1.se" to listOf(ch(3, "TV4 Sport Live 1 HD SE")),
            "vsportgolf.se" to listOf(ch(5, "V Sport Golf HD SE")), "vsportvinter.se" to listOf(ch(6, "V Sport Vinter HD SE")), "svt2.se" to listOf(ch(7, "SVT2 HD SE")))
        assertEquals(listOf("SHL : Färjestad - Timrå ᴸᶦᵛᵉ", "SHL : Luleå - Björklöven ᴸᶦᵛᵉ", "SHL : Rögle - Brynäs ᴸᶦᵛᵉ", "Ishockey: Junior-VM : Kvartsfinal ᴸᶦᵛᵉ"),
            MinTvSports.upcoming(rows, byKey, day, requireMark = true).map { it.title })
    }
}
