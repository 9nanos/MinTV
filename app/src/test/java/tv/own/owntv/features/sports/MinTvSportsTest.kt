package tv.own.owntv.features.sports

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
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
}
