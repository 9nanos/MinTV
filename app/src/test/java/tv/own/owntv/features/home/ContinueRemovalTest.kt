package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.launcher.LauncherContinuationKind

class ContinueRemovalTest {
    private fun resume(key: String, kind: SmartResumeKind = SmartResumeKind.MOVIE, id: Long = 1, series: Long? = null) =
        SmartResume(key, kind, id, series, title = key, playedAt = 0, position = 10, duration = 100)

    @Test fun movieCardRemovesTheMovie() {
        assertEquals(ContinueRemovalTarget.Movie(5), ContinueRemoval.target(LauncherContinuationKind.MOVIE, 5))
        assertEquals(ContinueRemovalTarget.Movie(5), ContinueRemoval.target(resume("m", id = 5)))
    }

    @Test fun episodeCardRemovesTheShowLookingUpItsIdWhenUnknown() {
        assertEquals(ContinueRemovalTarget.Series(9, null), ContinueRemoval.target(LauncherContinuationKind.EPISODE, 9))
        assertEquals(ContinueRemovalTarget.Series(9, 3), ContinueRemoval.target(resume("e", SmartResumeKind.EPISODE, 9, 3)))
    }

    @Test fun liveAndInvalidIdsOfferNoRemoval() {
        assertNull(ContinueRemoval.target(LauncherContinuationKind.LIVE, 4))
        assertNull(ContinueRemoval.target(LauncherContinuationKind.MOVIE, 0))
        assertNull(ContinueRemoval.target(ContinueTarget(ContinueKind.LIVE, "SVT1", ContinueAction.LAST_CHANNEL, channelId = 2)))
    }

    @Test fun chipTargetsMovieOrShow() {
        assertEquals(ContinueRemovalTarget.Movie(7),
            ContinueRemoval.target(ContinueTarget(ContinueKind.MOVIE, "M", ContinueAction.RESUME, movieId = 7)))
        assertEquals(ContinueRemovalTarget.Series(11, 4),
            ContinueRemoval.target(ContinueTarget(ContinueKind.EPISODE, "S", ContinueAction.NEXT_UP, seriesId = 4, episodeId = 11)))
    }

    @Test fun focusMovesToNextCardThenPreviousThenLeavesTheRow() {
        assertEquals("c", ContinueRemoval.focusAfter("b", listOf("a", "b", "c")))
        assertEquals("b", ContinueRemoval.focusAfter("c", listOf("a", "b", "c")))
        assertNull(ContinueRemoval.focusAfter("a", listOf("a")))
    }

    @Test fun snapshotDropsTheCardAndAPromotedHeroWithTheSameKey() {
        val snap = SmartHomeSnapshot(1, true, emptyList(), null, null, resume("a"), listOf(resume("b"), resume("c")))
        val row = ContinueRemoval.without(snap, "b")
        assertEquals(listOf("c"), row.resumes.map { it.key })
        assertEquals("a", row.heroResume?.key)
        assertNull(ContinueRemoval.without(snap, "a").heroResume)
    }

    @Test fun uiStateWithoutKeepsOtherRows() {
        val state = HomeUiState(profileId = 1)
        assertEquals(state, ContinueRemoval.without(state, "x"))
    }
}
