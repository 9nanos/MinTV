package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.ui.components.StateKind

class ChannelsPanelTest {

    @Test
    fun channelsShowWithoutAPanel() {
        assertNull(channelsPanel(failed = false, hasChannels = true))
        // A failed re-read keeps the channels it already had.
        assertNull(channelsPanel(failed = true, hasChannels = true))
    }

    @Test
    fun anUnreadableLibraryShowsTheErrorPanelNotTheEmptyOne() {
        assertEquals(StateKind.ERROR, channelsPanel(failed = true, hasChannels = false))
    }

    @Test
    fun aGenuinelyEmptyCollectionShowsTheEmptyPanel() {
        assertEquals(StateKind.EMPTY, channelsPanel(failed = false, hasChannels = false))
    }
}
