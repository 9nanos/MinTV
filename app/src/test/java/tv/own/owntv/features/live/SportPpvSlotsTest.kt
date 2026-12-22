package tv.own.owntv.features.live

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneId

class SportPpvSlotsTest {
    private val now = ZonedDateTime.of(2026, 12, 21, 20, 0, 0, 0, ZoneId.of("Europe/Stockholm")).toInstant().toEpochMilli()
    private fun slot(raw: String, category: String? = null) = SportPpvSlots.recognize(raw, category, "1:$raw", now)

    @Test fun hockeySlotsAreSureMatchCards() {
        val name = slot("LIVE | Alpha Hockey VS Beta IK | Mon 21 Dec 19:00 CET | Svensk hockey | PPV 10", "SVENSK HOCKEY PPV")!!
        assertEquals("Alpha Hockey – Beta IK", name.label)
        assertEquals(SwedishCollection.SPORT, name.collection)
        assertTrue(SportPpvSlots.isSlot(name))
        assertEquals(1, SportPpvSlots.rank(name))
        // A known SHL club makes a slot sure even in a mixed family.
        assertEquals(1, SportPpvSlots.rank(slot("NEXT | Färjestad VS Frölunda | Mon 21 Dec 21:00 CET | PPV 3", "VIAPLAY PPV")!!))
        // Expressen's form with " - " and a country after the zone.
        assertEquals(1, SportPpvSlots.rank(slot("NEXT | Sverige U20 - Kanada U20 | Mon 21 Dec 21:00 CET (SE) | SE: EXPRESSEN PPV 1")!!))
    }
    @Test fun ownSportsBeyondHockeyAreSure() {
        assertEquals(1, SportPpvSlots.rank(slot("LIVE | Team One VS Team Two | Mon 21 Dec 19:30 CET | Darts | PPV 2")!!))
        assertEquals(1, SportPpvSlots.rank(slot("NEXT | Club A VS Club B | Mon 21 Dec 22:00 CET | PPV 4", "GOLF PPV")!!))
    }
    @Test fun unknownSportsComeLastAndOtherSportsAreLeftOut() {
        assertEquals(3, SportPpvSlots.rank(slot("LIVE | Red City VS Blue Town | Mon 21 Dec 19:30 CET | PPV 7", "PLAY+ PPV")!!))
        assertNull(slot("LIVE | Club A - Club B | Mon 21 Dec 19:30 CET | Handbollsligan | PPV 1"))
        assertNull(slot("NEXT | Red City VS Blue Town | Mon 21 Dec 21:00 CET | PPV 1", "MFF PLAY PPV"))
    }
    @Test fun endedAndEmptySlotsNeverBecomeCards() {
        assertNull(slot("ENDED | Alpha Hockey VS Beta IK | Mon 21 Dec 15:00 CET | Svensk hockey | PPV 10"))
        assertNull(slot("NO EVENT STREAMING | PPV 10", "SVENSK HOCKEY PPV"))
        assertNull(slot("TV4 Hockey HD"))
    }
    @Test fun sportOrderPutsSportChannelsFirstAndGeneralChannelsBeforeUnsureSlots() {
        val sport = SwedishChannels.recognize("TV4 Hockey")!!
        val general = SwedishChannels.recognize("SVT1")!!
        assertEquals(0, SportPpvSlots.rank(sport))
        assertEquals(2, SportPpvSlots.rank(general))
    }
}
