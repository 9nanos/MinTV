package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EpgLoadFailureTest {

    @Test
    fun `a failed first load stops the spinner`() {
        val failed = EpgUiState().afterLoadFailure()
        assertFalse(failed.loading)
        assertFalse(failed.refreshing)
        assertEquals(emptyList<Any>(), failed.channels)
    }

    @Test
    fun `a failed reload keeps the guide on screen`() {
        val shown = EpgUiState(windowStart = 10, windowEnd = 20, now = 15, loading = false, refreshing = true)
        assertEquals(shown.copy(refreshing = false), shown.afterLoadFailure())
    }
}
