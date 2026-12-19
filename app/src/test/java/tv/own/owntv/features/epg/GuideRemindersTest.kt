package tv.own.owntv.features.epg

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.ReminderEntity

/** The guide's "Remind me" (D9): which reminder a programme has, and what OK on it does. */
class GuideRemindersTest {
    private val svt = ChannelEntity(id = 1, sourceId = 1, name = "SVT1", streamUrl = "a")
    private val tv4 = ChannelEntity(id = 2, sourceId = 1, name = "TV4", streamUrl = "b")
    private val news = EpgProgrammeEntity(id = 10, sourceId = 1, epgChannelId = "svt1.se", startMs = 1_000_000, stopMs = 2_000_000, title = "Rapport")
    private fun reminder(id: Long, channel: Long, start: Long) = ReminderEntity(id = id, profileId = 7, channelId = channel, channelName = "x",
        title = "Rapport", startMs = start, stopMs = start + 1, leadMinutes = 5, createdAt = 0)

    @Test fun `a programme's reminder is the one on its channel at its start`() {
        val rows = listOf(reminder(1, channel = 2, start = news.startMs), reminder(2, channel = 1, start = news.startMs + 60_000), reminder(3, channel = 1, start = news.startMs))
        assertEquals(3L, GuideReminders.find(rows, svt, news)?.id)
        assertNull(GuideReminders.find(rows.take(2), svt, news))
        assertEquals(1L, GuideReminders.find(rows, tv4, news)?.id)
    }

    @Test fun `OK on a programme with a reminder takes it away and adds none`() = runBlocking {
        val dismissed = mutableListOf<Long>()
        val result = GuideReminders.toggle(reminder(4, 1, news.startMs), { 7L }, 5, add = { _, _ -> error("not added") }, dismiss = { dismissed += it })
        assertEquals(GuideReminders.Toggle.REMOVED, result)
        assertEquals(listOf(4L), dismissed)
    }

    @Test fun `OK on a programme without one adds it for the active profile with the lead time`() = runBlocking {
        val added = mutableListOf<Pair<Long, Int>>()
        val result = GuideReminders.toggle(null, { 7L }, 10, add = { pid, lead -> added += pid to lead; true }, dismiss = { error("nothing to dismiss") })
        assertEquals(GuideReminders.Toggle.ADDED, result)
        assertEquals(listOf(7L to 10), added)
    }

    @Test fun `without a profile, or when the reminder is refused, nothing is set`() = runBlocking {
        var calls = 0
        assertEquals(GuideReminders.Toggle.NONE, GuideReminders.toggle(null, { null }, 5, add = { _, _ -> calls++; true }, dismiss = {}))
        assertEquals(0, calls)
        // ReminderManager refuses a programme that has already started.
        assertEquals(GuideReminders.Toggle.NONE, GuideReminders.toggle(null, { 7L }, 5, add = { _, _ -> false }, dismiss = {}))
    }
}
