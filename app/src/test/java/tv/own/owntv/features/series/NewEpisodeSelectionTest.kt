package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewEpisodeSelectionTest {
    private val now = 1_000_000L
    private val watched = 500L
    private fun ep(id: Long, s: Int, e: Int, aired: Long? = null) = EpisodeRef(id, s, e, aired)
    private val season1 = listOf(ep(1, 1, 1, 100), ep(2, 1, 2, 200), ep(3, 1, 3, 300))

    @Test fun nothingNewGivesNoPick() {
        assertNull(NewEpisodeSelection.pick(9, season1, setOf(1, 2, 3), watched, now))
    }

    @Test fun newEpisodeInSameSeason() {
        val pick = NewEpisodeSelection.pick(9, season1 + ep(4, 1, 4, aired = 800), setOf(1, 2, 3), watched, now)!!
        assertEquals(4L, pick.episode.id)
        assertEquals(1, pick.newCount)
    }

    @Test fun newSeasonFollowsTheLastSeenEpisode() {
        val pick = NewEpisodeSelection.pick(9, season1 + ep(10, 2, 1, aired = 900) + ep(11, 2, 2, aired = 950), setOf(1, 2, 3), watched, now)!!
        assertEquals(10L, pick.episode.id)
        assertEquals(2, pick.newCount)
    }

    @Test fun showNeverSeenGivesNoPick() {
        val eps = season1 + ep(4, 1, 4, aired = 800)
        assertNull(NewEpisodeSelection.pick(9, eps, emptySet(), null, now))
        assertNull(NewEpisodeSelection.pick(9, eps, emptySet(), watched, now))
        assertNull(NewEpisodeSelection.pick(9, eps, setOf(99), watched, now))
    }

    @Test fun severalNewOnesPointAtTheNextUnseen() {
        // Stopped after 1×02; 1×03 is old, 1×04, 1×05 and 2×01 aired since: the card opens on 1×03.
        val eps = season1 + ep(4, 1, 4, 700) + ep(5, 1, 5, 800) + ep(10, 2, 1, 900)
        val pick = NewEpisodeSelection.pick(9, eps.shuffled(java.util.Random(1)), setOf(1, 2), watched, now)!!
        assertEquals(3L, pick.episode.id)
        assertEquals(3, pick.newCount)
    }

    @Test fun unsafeDataIsNotCalledNew() {
        // No air date, aired before the last watch, not aired yet, or no watch time: left out.
        assertNull(NewEpisodeSelection.pick(9, season1 + ep(4, 1, 4), setOf(1, 2, 3), watched, now))
        assertNull(NewEpisodeSelection.pick(9, season1 + ep(4, 1, 4, 400), setOf(3), watched, now))
        assertNull(NewEpisodeSelection.pick(9, season1 + ep(4, 1, 4, now + 1), setOf(3), watched, now))
        assertNull(NewEpisodeSelection.pick(9, season1 + ep(4, 1, 4, 800), setOf(3), null, now))
    }

    @Test fun earlierGapsAndSpecialsAreIgnored() {
        // Skipped episode 2 lies before the last seen; a new special is never suggested.
        assertNull(NewEpisodeSelection.pick(9, season1 + ep(50, 0, 1, 900), setOf(1, 3), watched, now))
    }

    @Test fun showsAlreadyInContinueWatchingAreSkipped() {
        assertTrue(NewEpisodeSelection.inContinuation(listOf(1L, 2L, 3L), setOf(3L, 77L)))
        assertFalse(NewEpisodeSelection.inContinuation(listOf(1L, 2L, 3L), setOf(77L)))
    }
}
