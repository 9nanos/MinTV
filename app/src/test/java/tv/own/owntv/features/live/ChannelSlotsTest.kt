package tv.own.owntv.features.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelSlotsTest {
    @Test fun emptyPayPerViewSlotsAndHeadingsAreNoChannels() {
        listOf("PPV 12: NO EVENT STREAMING", "Event 3 | No Event Streaming", "▬▬ SWEDEN ▬▬", "####### SPORT #######")
            .forEach { assertTrue(it, ChannelSlots.isPlaceholder(it)) }
    }

    @Test fun realAndBookedChannelsStay() {
        listOf("SVT1 HD", "LIVE | Team A VS Team B | Mon 21 Dec 21:25 CET | PPV 10", "Sport 1 FHD SE", "Kanal 5")
            .forEach { assertFalse(it, ChannelSlots.isPlaceholder(it)) }
    }
}
