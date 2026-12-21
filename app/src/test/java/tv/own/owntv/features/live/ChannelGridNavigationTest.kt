package tv.own.owntv.features.live

import org.junit.Assert.*
import org.junit.Test

/** Six columns (redesign 2026-12-21): 14 channels are rows of 6, 6 and 2. */
class ChannelGridNavigationTest {
    @Test fun gridHasSixColumns() = assertEquals(6, CHANNEL_GRID_COLUMNS)
    @Test fun verticalMovementKeepsColumnAcrossPartialRow() {
        assertEquals(11, channelGridTarget(5, 14, 5, ChannelGridDirection.DOWN))
        assertEquals(13, channelGridTarget(11, 14, 5, ChannelGridDirection.DOWN))
        assertEquals(11, channelGridTarget(13, 14, 5, ChannelGridDirection.UP))
    }
    @Test fun boundariesNeverWrapOrInventUnavailableItems() {
        assertNull(channelGridTarget(5, 24, 5, ChannelGridDirection.RIGHT))
        assertNull(channelGridTarget(6, 24, 0, ChannelGridDirection.LEFT))
        assertNull(channelGridTarget(23, 24, 5, ChannelGridDirection.DOWN))
        assertNull(channelGridTarget(0, 0, 0, ChannelGridDirection.DOWN))
        assertNull(channelGridTarget(0, 24, 0, ChannelGridDirection.UP))
    }
    @Test fun allTwentyFiveChannelsAreReachableByRowsAndColumns() {
        val seen = mutableSetOf<Int>()
        for (column in 0 until CHANNEL_GRID_COLUMNS) {
            var index: Int? = column
            while (index != null) { seen += index; index = channelGridTarget(index, 25, column, ChannelGridDirection.DOWN) }
        }
        assertEquals((0..24).toSet(), seen)
    }
}

class SwedishRegionTest {
    @Test fun regionalServiceNamesItsRegion() = assertEquals("Värmland", swedishRegion("SVT1 Värmland"))
    @Test fun nationalChannelHasNoRegion() = assertNull(swedishRegion("SVT1"))
    @Test fun otherSuffixesAreNotRegions() = assertNull(swedishRegion("TV4 Sport Live 1"))
}
