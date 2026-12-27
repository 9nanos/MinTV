package tv.own.owntv.core.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The guide sync's window and retention rule (D11 del 3): what a sync stores and what the prune keeps. */
class GuideWindowTest {

    private val now = 1_800_000_000_000L
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    @Test
    fun windowRunsFromTheArchiveToTheUsersHorizon() {
        val window = GuideWindow(now, guideDays = 7, catchupIds = emptySet())
        assertEquals(now - 7 * day, window.from)
        assertEquals(now + 7 * day, window.to)
        assertEquals(now - 6 * hour, window.recentFrom)
    }

    @Test
    fun horizonFollowsGuideDaysToKeep() {
        assertEquals(now + day, GuideWindow(now, 1, emptySet()).to)
        assertEquals(now + 14 * day, GuideWindow(now, 14, emptySet()).to)
        assertEquals(2 * day, GuideWindow.aheadMs(2))
    }

    @Test
    fun catchupChannelKeepsTheArchiveOthersOnlyTheRecentPast() {
        val window = GuideWindow(now, 7, setOf("svt1.se"))
        val yesterday = now - day
        // A programme that ended yesterday: replayable on the catch-up channel, history nobody can watch elsewhere.
        assertTrue(window.accepts("svt1.se", yesterday - hour, yesterday))
        assertFalse(window.accepts("tv4.se", yesterday - hour, yesterday))
        // The player overlay's "Before" slot: an hour ago is kept everywhere.
        assertTrue(window.accepts("tv4.se", now - 2 * hour, now - hour))
    }

    @Test
    fun unknownCatchupSetKeepsTheWholeArchiveForEveryChannel() {
        val window = GuideWindow(now, 7, catchupIds = null)
        assertEquals(window.from, window.pastCutoff("tv4.se"))
        assertTrue(window.accepts("tv4.se", now - 3 * day - hour, now - 3 * day))
        assertEquals(GuideWindow.Prune.KeepArchive, window.prune)
    }

    @Test
    fun noCatchupAnywherePrunesEveryChannelToTheRecentPast() {
        val window = GuideWindow(now, 7, emptySet())
        assertEquals(window.recentFrom, window.pastCutoff("svt1.se"))
        assertEquals(GuideWindow.Prune.RecentOnly, window.prune)
    }

    @Test
    fun pruneKeepsExactlyTheCatchupIds() {
        val ids = setOf("svt1.se", "matched.custom")
        assertEquals(GuideWindow.Prune.RecentExcept(ids), GuideWindow(now, 7, ids).prune)
    }

    @Test
    fun nothingOlderThanTheArchiveIsStoredEvenOnACatchupChannel() {
        val window = GuideWindow(now, 7, setOf("svt1.se"))
        assertFalse(window.accepts("svt1.se", now - 8 * day, now - 7 * day - 1))
        // Ends exactly at the cutoff: not stored (the sync wants a stop strictly after it).
        assertFalse(window.accepts("svt1.se", now - 7 * day - hour, window.from))
        assertTrue(window.accepts("svt1.se", now - 7 * day - hour, window.from + 1))
    }

    @Test
    fun programmeStartingAtTheHorizonIsNotStored() {
        val window = GuideWindow(now, 2, emptySet())
        assertTrue(window.accepts("tv4.se", window.to - 1, window.to + hour))
        assertFalse(window.accepts("tv4.se", window.to, window.to + hour))
    }

    @Test
    fun programmeRunningAcrossTheRecentCutoffIsKept() {
        // Began eight hours ago and is still on: its stop is in the future, so every channel keeps it.
        val window = GuideWindow(now, 7, emptySet())
        assertTrue(window.accepts("tv4.se", now - 8 * hour, now + hour))
    }

    @Test
    fun whatTheSyncAcceptsThePruneKeeps() {
        // The two must agree, or rows are re-inserted and deleted on every sync. For each channel kind,
        // a programme the sync accepts must stop at or after the cutoff the prune deletes below.
        listOf(null, emptySet(), setOf("svt1.se")).forEach { catchup ->
            val window = GuideWindow(now, 7, catchup)
            listOf("svt1.se", "tv4.se").forEach { key ->
                val pruneCutoff = when (val prune = window.prune) {
                    GuideWindow.Prune.KeepArchive -> window.from
                    GuideWindow.Prune.RecentOnly -> window.recentFrom
                    is GuideWindow.Prune.RecentExcept -> if (key in prune.catchupIds) window.from else window.recentFrom
                }
                assertEquals("catchup=$catchup key=$key", pruneCutoff, window.pastCutoff(key))
            }
        }
    }
}
