package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryOverlayTest {
    @Test
    fun closedOrStillReadingShowsNothing() {
        assertEquals(HistoryOverlay.NONE, historyOverlay(open = false, read = 5))
        assertEquals(HistoryOverlay.NONE, historyOverlay(open = true, read = null))
    }

    @Test
    fun aFailedReadSaysSoInsteadOfAnInvisibleList() {
        assertEquals(HistoryOverlay.READ_FAILED, historyOverlay(open = true, read = -1))
    }

    @Test
    fun noChannelsYetSaysSo() {
        assertEquals(HistoryOverlay.EMPTY, historyOverlay(open = true, read = 0))
    }

    @Test
    fun channelsShowTheList() {
        assertEquals(HistoryOverlay.LIST, historyOverlay(open = true, read = 3))
    }
}
