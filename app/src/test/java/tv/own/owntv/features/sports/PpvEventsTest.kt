package tv.own.owntv.features.sports

import java.time.ZonedDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PpvEventsTest {
    private val now = ZonedDateTime.of(2026, 12, 21, 20, 0, 0, 0, ZoneId.of("Europe/Stockholm")).toInstant().toEpochMilli()

    @Test fun aBookedSlotBecomesAMatch() {
        val e = PpvEvents.parse("LIVE | Team Alpha VS Team Beta | Mon 21 Dec 21:25 CET | Example League | PPV 10", now)!!
        assertEquals(PpvEvent.Status.LIVE, e.status)
        assertEquals("Team Alpha", e.home)
        assertEquals("Team Beta", e.away)
        assertEquals(ZonedDateTime.of(2026, 12, 21, 21, 25, 0, 0, ZoneId.of("Europe/Paris")).toInstant().toEpochMilli(), e.startMs)
        assertEquals("PPV 10", e.slot)
    }

    @Test fun aDateAcrossNewYearLandsInTheNearestYear() {
        val e = PpvEvents.parse("NEXT | A vs B | Fri 2 Jan 18:00 GMT | PPV 3", now)!!
        assertEquals(ZonedDateTime.of(2027, 1, 2, 18, 0, 0, 0, ZoneId.of("Europe/London")).toInstant().toEpochMilli(), e.startMs)
    }

    @Test fun ordinaryChannelsEmptySlotsAndUnknownZonesGiveNoEventOrNoTime() {
        assertNull(PpvEvents.parse("SVT1 HD", now))
        assertNull(PpvEvents.parse("PPV 12: NO EVENT STREAMING", now))
        assertNull(PpvEvents.parse("LIVE | Studio show | Mon 21 Dec 21:25 CET", now))
        assertNull(PpvEvents.parse("ENDED | A VS B | Mon 21 Dec 21:25 XYZ | PPV 2", now)!!.startMs)
    }
}
