package tv.own.owntv.features.epg

import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity

/** Days as the viewer lives them: local midnights, the day page's span and the day labels, DST included. */
class GuideDaysTest {
    private lateinit var saved: TimeZone
    private val stockholm = ZoneId.of("Europe/Stockholm")

    @Before fun saveZone() { saved = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone(stockholm)) }
    @After fun restoreZone() { TimeZone.setDefault(saved) }

    private fun midnight(date: String, zone: ZoneId = stockholm) =
        LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun noon(date: String) = midnight(date) + 12 * 3_600_000L
    private fun channel(catchup: Boolean, days: Int = 0) =
        ChannelEntity(id = 1, sourceId = 1, name = "SVT1", streamUrl = "", catchup = catchup, catchupDays = days)

    @Test fun `local midnight follows the default zone across both DST changes`() {
        assertEquals(midnight("2026-03-29"), localMidnight(noon("2026-03-29")))
        assertEquals(midnight("2026-10-25"), localMidnight(noon("2026-10-25")))
        assertEquals(midnight("2026-10-25"), localMidnight(midnight("2026-10-26") - 1))
    }

    @Test fun `local midnight is the start of the same local date in awkward zones`() {
        for (id in listOf("America/Santiago", "Asia/Kathmandu", "Pacific/Chatham", "Australia/Lord_Howe", "America/St_Johns")) {
            val zone = ZoneId.of(id)
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            var t = midnight("2026-01-01", zone)
            val end = midnight("2027-01-01", zone)
            while (t < end) {
                val m = localMidnight(t)
                assertTrue("$id $t", t - m in 0 until 25 * 3_600_000L)
                assertEquals("$id $t", m, localMidnight(m))
                assertEquals("$id $t", java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalDate(),
                    java.time.Instant.ofEpochMilli(m).atZone(zone).toLocalDate())
                t += 3_600_000L
            }
        }
    }

    @Test fun `day offsets on ordinary days and over the autumn change`() {
        assertEquals(0, guideDayOffset(midnight("2026-06-10"), midnight("2026-06-10")))
        assertEquals(1, guideDayOffset(midnight("2026-06-11"), midnight("2026-06-10")))
        assertEquals(-1, guideDayOffset(midnight("2026-06-09"), midnight("2026-06-10")))
        assertEquals(1, guideDayOffset(midnight("2026-10-26"), midnight("2026-10-25")))
        assertEquals(-1, guideDayOffset(midnight("2026-10-25"), midnight("2026-10-26")))
    }

    @Test fun `day offsets over the spring change`() {
        assertEquals(1, guideDayOffset(midnight("2026-03-30"), midnight("2026-03-29")))
        assertEquals(2, guideDayOffset(midnight("2026-03-31"), midnight("2026-03-29")))
        assertEquals(-1, guideDayOffset(midnight("2026-03-29"), midnight("2026-03-30")))
        assertEquals(-2, guideDayOffset(midnight("2026-03-29"), midnight("2026-03-31")))
        assertEquals(7, guideDayOffset(midnight("2026-04-02"), midnight("2026-03-26")))
    }

    @Test fun `oldest day follows the archive depth, default and cap`() {
        assertEquals(-1, oldestDay(channel(catchup = false, days = 5)))
        assertEquals(-3, oldestDay(channel(catchup = true, days = 3)))
        assertEquals(-7, oldestDay(channel(catchup = true, days = 0)))
        assertEquals(-31, oldestDay(channel(catchup = true, days = 365)))
    }

    @Test fun `the day panel lists tomorrow first, then today and back`() {
        assertEquals(listOf(1, 0, -1, -2), dayPanelOrder(-2))
        assertEquals(listOf(1, 0), dayPanelOrder(0))
    }

    @Test fun `the page span runs from the oldest local midnight to the end of tomorrow`() {
        assertEquals(midnight("2026-06-09") until midnight("2026-06-12"), archivePageSpan(channel(catchup = false), noon("2026-06-10")))
        assertEquals(midnight("2026-06-07") until midnight("2026-06-12"), archivePageSpan(channel(catchup = true, days = 3), noon("2026-06-10")))
    }

    @Test fun `the page span keeps whole local days over both DST changes`() {
        assertEquals(midnight("2026-03-28") until midnight("2026-03-31"), archivePageSpan(channel(catchup = false), noon("2026-03-29")))
        assertEquals(midnight("2026-10-24") until midnight("2026-10-27"), archivePageSpan(channel(catchup = false), noon("2026-10-25")))
        assertEquals(midnight("2026-03-23") until midnight("2026-04-01"), archivePageSpan(channel(catchup = true, days = 7), midnight("2026-03-30") + 1))
    }
}
