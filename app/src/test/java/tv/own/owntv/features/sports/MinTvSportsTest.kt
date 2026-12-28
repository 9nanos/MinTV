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
}
