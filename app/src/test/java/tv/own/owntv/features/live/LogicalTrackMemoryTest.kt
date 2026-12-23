package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class LogicalTrackMemoryTest {
    private fun v(id: Long, source: Long, raw: String) =
        SwedishVariant(id, source, "$source:$id", raw, SwedishChannels.recognize(raw)!!, null)

    private val svt1 = SwedishGroup("svt1", "SVT1", listOf(v(1, 101, "SVT1 HD"), v(2, 101, "SVT1 FHD"), v(3, 102, "SE: SVT1 HD")))
    private val tv4 = SwedishGroup("tv4", "TV4", listOf(v(4, 101, "TV4 HD")))

    @Test fun `a choice on one stream reaches the channel's other streams`() {
        assertEquals(listOf(2L, 3L), LogicalTrackMemory.siblingIds(listOf(tv4, svt1), 1))
    }

    @Test fun `a channel with one stream, or one outside the collection, shares with nobody`() {
        assertEquals(emptyList<Long>(), LogicalTrackMemory.siblingIds(listOf(tv4, svt1), 4))
        assertEquals(emptyList<Long>(), LogicalTrackMemory.siblingIds(listOf(tv4, svt1), 99))
    }
}
