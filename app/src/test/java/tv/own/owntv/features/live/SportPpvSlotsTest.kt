package tv.own.owntv.features.live

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneId

class SportPpvSlotsTest {
    private val now = ZonedDateTime.of(2026, 12, 21, 20, 0, 0, 0, ZoneId.of("Europe/Stockholm")).toInstant().toEpochMilli()
    private fun slot(raw: String, category: String? = null) = SportPpvSlots.recognize(raw, category, "1:$raw", now)

    @Test fun shlAndJuniorWorldChampionshipSlotsAreMatchCards() {
        val name = slot("NEXT | Färjestad VS Frölunda | Mon 21 Dec 21:00 CET | PPV 3", "VIAPLAY PPV")!!
        assertEquals("Färjestad – Frölunda", name.label)
        assertEquals(SwedishCollection.SPORT, name.collection)
        assertEquals(SwedishCollection.SPORT, SwedishChannels.tab(name))
        assertTrue(SportPpvSlots.isSlot(name))
        assertEquals(1, SportPpvSlots.rank(name))
        // Expressen's form with " - " and a country after the zone.
        assertNotNull(slot("NEXT | Sverige U20 - Kanada U20 | Mon 21 Dec 21:00 CET (SE) | SE: EXPRESSEN PPV 1"))
    }
    @Test fun golfDartsAndSkiingSlotsAreMatchCards() {
        assertNotNull(slot("LIVE | Team One VS Team Two | Mon 21 Dec 19:30 CET | Darts | PPV 2"))
        assertNotNull(slot("NEXT | Club A VS Club B | Mon 21 Dec 22:00 CET | PPV 4", "GOLF PPV"))
        assertNotNull(slot("LIVE | Herrar VS Damer | Mon 21 Dec 19:30 CET | Ski Classics | PPV 5"))
    }
    @Test fun lowerHockeyLeaguesUnknownAndOtherSportsStayOut() {
        assertNull(slot("LIVE | Alpha Hockey VS Beta IK | Mon 21 Dec 19:00 CET | Svensk hockey | PPV 10", "SVENSK HOCKEY PPV"))
        assertNull(slot("LIVE | Alpha VS Beta | Mon 21 Dec 19:00 CET | Hockeyettan | PPV 4", "HOCKEY ETTAN PPV"))
        // One SHL club against a lower-league club is not an SHL game.
        assertNull(slot("NEXT | Färjestad VS Alpha IK | Mon 21 Dec 21:00 CET | PPV 3", "SVENSK HOCKEY PPV"))
        assertNull(slot("LIVE | Red City VS Blue Town | Mon 21 Dec 19:30 CET | PPV 7", "PLAY+ PPV"))
        assertNull(slot("LIVE | Club A - Club B | Mon 21 Dec 19:30 CET | Handbollsligan | PPV 1"))
    }
    @Test fun endedAndEmptySlotsNeverBecomeCards() {
        assertNull(slot("ENDED | Alpha Hockey VS Beta IK | Mon 21 Dec 15:00 CET | Svensk hockey | PPV 10"))
        assertNull(slot("NO EVENT STREAMING | PPV 10", "SVENSK HOCKEY PPV"))
        assertNull(slot("TV4 Hockey HD"))
    }
    @Test fun sportOrderIsSportChannelsThenMatchSlotsThenGeneralChannels() {
        assertEquals(0, SportPpvSlots.rank(SwedishChannels.recognize("TV4 Hockey")!!))
        assertEquals(2, SportPpvSlots.rank(SwedishChannels.recognize("SVT1")!!))
    }
}
