package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EveningChannelsTest {
    @Test fun categoryNamesPickTheChannel() {
        assertEquals(EveningChannelKind.HORROR, EveningChannels.kindOf("Skräck"))
        assertEquals(EveningChannelKind.HORROR, EveningChannels.kindOf("VOD | Horror 4K"))
        assertEquals(EveningChannelKind.SWEDISH, EveningChannels.kindOf("Svenska filmer"))
        assertEquals(EveningChannelKind.SWEDISH, EveningChannels.kindOf("Nordic Movies"))
        assertEquals(EveningChannelKind.SWEDISH, EveningChannels.kindOf("SE | Drama"))
        assertEquals(EveningChannelKind.SWEDISH, EveningChannels.kindOf("[SE] Komedi"))
        assertNull(EveningChannels.kindOf("Action"))
        assertNull(EveningChannels.kindOf("Series 2024"))
    }

    @Test fun channelsNeedEnoughFilmsAndKeepOrder() {
        val one = listOf(EveningFilm(1, "a", null))
        val two = listOf(EveningFilm(1, "a", null), EveningFilm(2, "b", null), EveningFilm(2, "b", null))
        val channels = EveningChannels.assemble(mapOf(
            EveningChannelKind.SWEDISH to two,
            EveningChannelKind.HORROR to one,
            EveningChannelKind.TONIGHT to two,
        ))
        assertEquals(listOf(EveningChannelKind.TONIGHT, EveningChannelKind.SWEDISH), channels.map { it.kind })
        assertEquals(2, channels.last().films.size)
    }
}
