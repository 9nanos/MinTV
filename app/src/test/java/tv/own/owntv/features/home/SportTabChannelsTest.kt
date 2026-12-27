package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.SwedishChoices

class SportTabChannelsTest {
    private fun ch(id: Long, name: String) = ChannelEntity(id = id, sourceId = 10, remoteId = "r$id", name = name, streamUrl = "https://example.invalid/$id")

    @Test fun viaplayAndOtherSportChannelsFollowTv4Hockey() {
        val rows = listOf(ch(1, "Viaplay Vinter HD"), ch(2, "TV4 Sport Live 1"), ch(3, "SVT1 HD"), ch(4, "TV4 Hockey"),
            ch(5, "Viaplay Sport 1 HD"), ch(6, "Eurosport 1"))
        val names = logicalSportChannels(rows, SwedishChoices()).map { it.name }
        assertEquals(listOf("TV4 Hockey", "TV4 Sport Live 1"), names.take(2))
        // Only the owner's sport channels: V Sport 1 and Eurosport 1 are listed under Other instead.
        assertEquals(setOf("Viaplay Vinter HD"), names.drop(2).toSet())
    }
    // "Viaplay Vinter" and "V Sport Vinter" are one channel with the identity vsportvinter.
    @Test fun hiddenSportChannelsStayHidden() {
        val rows = listOf(ch(4, "TV4 Hockey"), ch(1, "Viaplay Vinter HD"))
        assertEquals(listOf("TV4 Hockey"), logicalSportChannels(rows, SwedishChoices(hidden = setOf("vsportvinter"))).map { it.name })
    }
}
