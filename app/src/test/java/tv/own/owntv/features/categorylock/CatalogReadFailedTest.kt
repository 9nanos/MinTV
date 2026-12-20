package tv.own.owntv.features.categorylock

import androidx.paging.LoadState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B24b: Film and Series show the error panel only when the list is empty because it could not be read. */
class CatalogReadFailedTest {
    private val error = LoadState.Error(IllegalStateException("database closed"))

    @Test
    fun emptyListWhoseFirstPageFailedIsAReadFailure() {
        assertTrue(catalogReadFailed(error, itemCount = 0))
    }

    @Test
    fun emptyCategoryThatLoadedIsJustEmpty() {
        assertFalse(catalogReadFailed(LoadState.NotLoading(endOfPaginationReached = true), itemCount = 0))
    }

    @Test
    fun listStillLoadingIsNotAFailure() {
        assertFalse(catalogReadFailed(LoadState.Loading, itemCount = 0))
    }

    @Test
    fun failedRefreshKeepsTitlesThatAreAlreadyShown() {
        assertFalse(catalogReadFailed(error, itemCount = 12))
    }
}
