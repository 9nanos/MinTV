package tv.own.owntv.features.home

import androidx.compose.runtime.mutableLongStateOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lagsidan: a followed team with no game in the guide still gets its row, with the "no game" line. */
class MinTvSportRowsEmptyTest {
    private val guide = HomeGuideState(mutableLongStateOf(0L), emptyMap())
    private fun rows(teams: List<String>?) = MinTvSportRows(emptyList(), guide, emptyList(), teams, 0L) { _, _ -> }

    @Test fun followedTeamWithoutGameOrSportsChannelsKeepsTheRow() = assertTrue(rows(listOf("Färjestad BK")).hasRows)

    @Test fun nothingFollowedAndNothingOnShowsNoRows() {
        assertFalse(rows(null).hasRows)
        assertFalse(rows(emptyList()).hasRows)
    }
}
