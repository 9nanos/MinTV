package tv.own.owntv.features.sports

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.sports.Feed
import tv.own.owntv.core.sports.SportsBoard

class SportsEmptyStatesTest {
    private val failed = SportsBoard(failing = setOf(Feed.Scoreboard("hockey/swe.1")))

    @Test
    fun rowsHideTheNote() {
        assertEquals(ScoresEmpty.NONE, scoresEmpty(failed, nothing = false, rebuilding = false))
    }

    @Test
    fun failedFeedWithNothingSavedIsUnreachable() {
        assertEquals(ScoresEmpty.UNREACHABLE, scoresEmpty(failed, nothing = true, rebuilding = false))
    }

    @Test
    fun unreachableStaysWhileRetrying() {
        assertEquals(ScoresEmpty.UNREACHABLE, scoresEmpty(failed, nothing = true, rebuilding = true))
    }

    @Test
    fun savedTodayIsNotAnError() {
        val board = failed.copy(today = mapOf("hockey/swe.1" to emptyList()))
        assertEquals(ScoresEmpty.NOTHING, scoresEmpty(board, nothing = true, rebuilding = false))
    }

    @Test
    fun emptyDayIsNothing() {
        assertEquals(ScoresEmpty.NOTHING, scoresEmpty(SportsBoard(), nothing = true, rebuilding = false))
    }

    @Test
    fun rebuildingHidesTheEmptyNote() {
        assertEquals(ScoresEmpty.NONE, scoresEmpty(SportsBoard(), nothing = true, rebuilding = true))
    }
}
