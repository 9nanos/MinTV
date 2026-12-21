package tv.own.owntv.features.live

import org.junit.Assert.*
import org.junit.Test

/** Five columns (owner 2026-12-21: room for the title): 14 channels are rows of 5, 5 and 4. */
class ChannelGridNavigationTest {
    @Test fun gridHasFiveColumns() = assertEquals(5, CHANNEL_GRID_COLUMNS)
    @Test fun verticalMovementKeepsColumnAcrossPartialRow() {
        assertEquals(9, channelGridTarget(4, 14, 4, ChannelGridDirection.DOWN))
        assertEquals(13, channelGridTarget(9, 14, 4, ChannelGridDirection.DOWN))
        assertEquals(9, channelGridTarget(13, 14, 4, ChannelGridDirection.UP))
    }
    @Test fun boundariesNeverWrapOrInventUnavailableItems() {
        assertNull(channelGridTarget(4, 25, 4, ChannelGridDirection.RIGHT))
        assertNull(channelGridTarget(5, 25, 0, ChannelGridDirection.LEFT))
        assertNull(channelGridTarget(24, 25, 4, ChannelGridDirection.DOWN))
        assertNull(channelGridTarget(0, 0, 0, ChannelGridDirection.DOWN))
        assertNull(channelGridTarget(0, 25, 0, ChannelGridDirection.UP))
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
