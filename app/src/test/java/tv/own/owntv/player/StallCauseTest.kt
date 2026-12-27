package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StallCauseTest {
    private val strongWifi = LinkReading(ethernet = false, wifiRssiDbm = -55)
    private val weakWifi = LinkReading(ethernet = false, wifiRssiDbm = -80)
    private val middlingWifi = LinkReading(ethernet = false, wifiRssiDbm = -70)
    private val cable = LinkReading(ethernet = true, wifiRssiDbm = null)

    private fun reading(recent: Long, before: Long? = null, declared: Long? = null) =
        DeliveryReading(recentBps = recent, beforeBps = before, declaredBps = declared)

    @Test fun starvedMeansArrivingWellBelowWhatTheStreamNeeds() {
        assertTrue(StallCauses.starved(reading(2_000_000L, declared = 8_000_000L)))
        assertFalse("uneven, not starved", StallCauses.starved(reading(7_000_000L, declared = 8_000_000L)))
        assertFalse("nothing to compare with", StallCauses.starved(reading(2_000_000L)))
        assertFalse(StallCauses.starved(null))
    }

    @Test fun slowDeliveryOverAStrongLinkIsTheProvider() {
        assertEquals(
            StallCause.ProviderSlow(deliveredBps = 2_000_000L, neededBps = 8_000_000L),
            StallCauses.cause(reading(2_000_000L, before = 8_000_000L), strongWifi, droppingFrames = false),
        )
        assertEquals(
            StallCause.ProviderSlow(2_000_000L, 6_000_000L),
            StallCauses.cause(reading(2_000_000L, before = 8_000_000L, declared = 6_000_000L), cable, false),
        )
    }

    @Test fun slowDeliveryOverWeakWifiIsTheWifi() {
        assertEquals(StallCause.WeakWifi, StallCauses.cause(reading(2_000_000L, before = 8_000_000L), weakWifi, false))
    }

    @Test fun middlingWifiBacksNeitherVerdict() {
        assertEquals(StallCause.Unknown, StallCauses.cause(reading(2_000_000L, before = 8_000_000L), middlingWifi, false))
    }

    @Test fun weakWifiAloneIsNotBlamedWhenTheStreamStillArrivesInFull() {
        assertEquals(StallCause.Unknown, StallCauses.cause(reading(8_000_000L, before = 8_000_000L), weakWifi, false))
    }

    @Test fun droppedFramesWithFullDeliveryIsTheBox() {
        assertEquals(StallCause.Device, StallCauses.cause(reading(7_900_000L, before = 8_000_000L), strongWifi, droppingFrames = true))
    }

    @Test fun droppedFramesDuringSlowDeliveryAreNotBlamedOnTheBox() {
        assertEquals(
            StallCause.ProviderSlow(1_000_000L, 8_000_000L),
            StallCauses.cause(reading(1_000_000L, before = 8_000_000L), strongWifi, droppingFrames = true),
        )
    }

    @Test fun withoutMeasurementsTheCauseIsUnknown() {
        assertEquals(StallCause.Unknown, StallCauses.cause(null, strongWifi, false))
        // Not on long enough to know what the stream needs.
        assertEquals(StallCause.Unknown, StallCauses.cause(reading(1_000_000L), strongWifi, false))
        // Barely played before: its "before" says nothing about its needs.
        assertEquals(StallCause.Unknown, StallCauses.cause(reading(100_000L, before = 300_000L), strongWifi, false))
        // Android does not say what the link is.
        assertEquals(StallCause.Unknown, StallCauses.cause(reading(2_000_000L, before = 8_000_000L), null, false))
        assertEquals(StallCause.Unknown, StallCauses.cause(reading(2_000_000L, before = 8_000_000L), LinkReading(false, null), false))
    }

    @Test fun aCauseOnlyOnTheSecondStallWithinFiveMinutes() {
        assertFalse(StallCauses.repeated(listOf(1_000L), 1_000L))
        assertTrue(StallCauses.repeated(listOf(1_000L, 200_000L), 200_000L))
        assertFalse(StallCauses.repeated(listOf(1_000L, 1_000L + StallCauses.STALL_WINDOW_MS + 1), 1_000L + StallCauses.STALL_WINDOW_MS + 1))
    }
}
