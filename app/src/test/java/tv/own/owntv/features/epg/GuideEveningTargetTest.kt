package tv.own.owntv.features.epg

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The guide's Evening tool. Chosen rule: before 20:00 local it lands on today's 20:00; from 20:00 on
 * (tonight is then what Now already shows) it lands on tomorrow's 20:00.
 */
class GuideEveningTargetTest {
    private val stockholm = ZoneId.of("Europe/Stockholm")
    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()
    private fun target(iso: String, zone: ZoneId = stockholm) = Instant.ofEpochMilli(guideEveningTarget(at(iso), zone))

    @Test fun afternoonLandsOnTodaysEvening() {
        assertEquals(Instant.parse("2026-12-17T19:00:00Z"), target("2026-12-17T13:15:00Z")) // 14:15 CET
    }

    @Test fun justAfterMidnightLandsOnTheSameCalendarDaysEvening() {
        // 00:05 CET on the 18th is still the 17th in UTC; the local date decides.
        assertEquals(Instant.parse("2026-12-18T19:00:00Z"), target("2026-12-17T23:05:00Z"))
    }

    @Test fun justBeforeMidnightLandsOnTomorrowsEvening() {
        assertEquals(Instant.parse("2026-12-18T19:00:00Z"), target("2026-12-17T22:59:00Z")) // 23:59 CET
    }

    @Test fun atAndAfterEightLandsOnTomorrowsEvening() {
        assertEquals(Instant.parse("2026-12-18T19:00:00Z"), target("2026-12-17T19:00:00Z")) // exactly 20:00
        assertEquals(Instant.parse("2026-12-18T19:00:00Z"), target("2026-12-17T20:30:00Z")) // 21:30
    }

    @Test fun oneMinuteBeforeEightStaysToday() {
        assertEquals(Instant.parse("2026-12-17T19:00:00Z"), target("2026-12-17T18:59:00Z"))
    }

    @Test fun usesTheViewersZoneNotUtc() {
        assertEquals(Instant.parse("2026-12-17T20:00:00Z"), target("2026-12-17T13:00:00Z", ZoneId.of("UTC")))
        // 06:00 in Tokyo on the 18th → 20:00 JST on the 18th.
        assertEquals(Instant.parse("2026-12-18T11:00:00Z"), target("2026-12-17T21:00:00Z", ZoneId.of("Asia/Tokyo")))
        // 15:00 in New York on the 17th → 20:00 EST, already the 18th in UTC.
        assertEquals(Instant.parse("2026-12-18T01:00:00Z"), target("2026-12-17T20:00:00Z", ZoneId.of("America/New_York")))
    }

    @Test fun dstChangeDaysStillLandOnLocalEight() {
        // Spring forward (29 March 2026, CET→CEST): 20:00 CEST = 18:00Z.
        assertEquals(Instant.parse("2026-03-29T18:00:00Z"), target("2026-03-29T10:00:00Z"))
        // Evening before the autumn change, past 20:00: next evening is 25 Oct 20:00 CET = 19:00Z.
        assertEquals(Instant.parse("2026-10-25T19:00:00Z"), target("2026-10-24T20:00:00Z"))
    }
}
