package tv.own.owntv.features.epg

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** The grid's time window and what a programme can still do against the clock. */
class GuideWindowTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = Instant.parse("2026-10-14T17:42:13Z").toEpochMilli()
    private val aligned = Instant.parse("2026-10-14T17:30:00Z").toEpochMilli()

    private fun channel(catchup: Boolean, days: Int = 0) =
        ChannelEntity(id = 1, sourceId = 1, name = "SVT1", streamUrl = "", catchup = catchup, catchupDays = days)
    private fun prog(start: Long, stop: Long) =
        EpgProgrammeEntity(id = 1, sourceId = 1, epgChannelId = "svt1.se", startMs = start, stopMs = stop, title = "Rapport")

    @Test fun `without catch-up the window keeps two hours back from the half hour and the stored days ahead`() {
        assertEquals((aligned - 2 * hour) to (aligned + 7 * day), EpgViewModel.guideWindow(now, 0, 7))
        assertEquals((aligned - 2 * hour) to (aligned + 2 * day), EpgViewModel.guideWindow(now, -5, 2))
    }

    @Test fun `catch-up extends the window back to the archive, capped at a week`() {
        assertEquals(aligned - 3 * day, EpgViewModel.guideWindow(now, 3, 7).first)
        assertEquals(aligned - 7 * day, EpgViewModel.guideWindow(now, 30, 7).first)
    }

    @Test fun `a time already on the half hour is its own start and the window never inverts`() {
        val (start, end) = EpgViewModel.guideWindow(aligned, 0, 0)
        assertEquals(aligned - 2 * hour, start)
        assertEquals(aligned, end)
        for (minute in 0 until 24 * 60 step 7) {
            val (s, e) = EpgViewModel.guideWindow(now + minute * 60_000L, 1, 1)
            assertEquals(0L, s % (30 * 60_000L))
            assertTrue(s < e)
        }
    }

    @Test fun `catch-up only for a started programme on a catch-up channel inside its archive`() {
        val ch = channel(catchup = true, days = 2)
        assertTrue(programmeInArchive(ch, prog(now - hour, now + hour), now))
        assertTrue(programmeInArchive(ch, prog(now - 2 * day, now - 2 * day + hour), now))
        assertFalse(programmeInArchive(ch, prog(now - 2 * day - 1, now - 2 * day + hour), now))
        assertFalse(programmeInArchive(ch, prog(now + 1, now + hour), now))
        assertFalse(programmeInArchive(channel(catchup = false, days = 7), prog(now - hour, now), now))
    }

    @Test fun `record is offered for what is still to come or still in the archive`() {
        val plain = channel(catchup = false)
        assertTrue(programmeRecordable(plain, prog(now + hour, now + 2 * hour), now))
        assertTrue(programmeRecordable(plain, prog(now - hour, now + 1), now))
        assertFalse(programmeRecordable(plain, prog(now - hour, now), now))
        assertTrue(programmeRecordable(channel(catchup = true, days = 1), prog(now - 2 * hour, now - hour), now))
    }

    @Test fun `an unknown archive depth means the same default as the day page and Live TV`() {
        val ch = channel(catchup = true, days = 0)
        assertEquals(-7, oldestDay(ch))
        assertTrue(programmeInArchive(ch, prog(now - 3 * day, now - 3 * day + hour), now))
        assertFalse(programmeInArchive(ch, prog(now - 8 * day, now - 8 * day + hour), now))
        assertEquals(7, archiveDays(ch))
        assertEquals(31, archiveDays(channel(catchup = true, days = 365)))
    }
}
