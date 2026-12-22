package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    private fun films(from: Int, count: Int) = (from until from + count).map { EveningFilm(it.toLong(), "f$it", null) }

    @Test fun decadesFromReleaseYears() {
        assertEquals(1980, EveningChannels.decadeOf(1987))
        assertEquals(2000, EveningChannels.decadeOf(2000))
        assertEquals(2010, EveningChannels.decadeOf(2019))
        assertNull(EveningChannels.decadeOf(null))
        assertNull(EveningChannels.decadeOf(0))
        assertNull(EveningChannels.decadeOf(9999))
        assertEquals(80, EveningChannels.decadeLabel(1980))
        assertEquals(50, EveningChannels.decadeLabel(1950))
        assertEquals(2000, EveningChannels.decadeLabel(2000))
        assertEquals(2010, EveningChannels.decadeLabel(2010))
    }

    @Test fun atMostTwoDecadesWithEnoughFilmsMostFirst() {
        val counts = mapOf(1980 to 8, 1990 to 30, 2000 to 7, 2010 to 12, 1985 to 50, 0 to 99)
        assertEquals(listOf(1990, 2010), EveningChannels.pickDecades(counts))
        assertEquals(listOf(1990, 2010, 1980), EveningChannels.pickDecades(counts, 3))
        // A tie goes to the later decade.
        assertEquals(listOf(2000, 1990), EveningChannels.pickDecades(mapOf(1990 to 9, 2000 to 9)))
        assertEquals(emptyList<Int>(), EveningChannels.pickDecades(mapOf(1970 to 7)))
    }

    @Test fun decadeChannelsComeLastAndAreCountedAfterFiltering() {
        val channels = EveningChannels.assemble(
            mapOf(EveningChannelKind.HORROR to films(1, 3)),
            mapOf(1980 to films(100, 8), 1990 to films(200, 20), 2000 to films(300, 7), 2010 to films(400, 9) + films(400, 9)),
        )
        assertEquals(listOf("HORROR", "DECADE_1990", "DECADE_2010"), channels.map { it.tag })
        assertEquals(9, channels.last().films.size)
        assertEquals(2010, channels.last().decade)
        // Decade channels have their own key and tablå.
        assertNotEquals(channels[1].key, channels[2].key)
        assertNotEquals(channels[1].seed, channels[2].seed)
        assertEquals(EveningChannelKind.HORROR.seed, channels[0].seed)
    }

    private val lineup = listOf(
        EveningChannel(EveningChannelKind.TONIGHT, films(1, 2)),
        EveningChannel(EveningChannelKind.HORROR, films(3, 2)),
        EveningChannel(EveningChannelKind.DECADE, films(5, 8), 1990),
    )

    @Test fun zapGoesToTheNeighbourAndWrapsAround() {
        assertEquals("HORROR", EveningChannels.neighbour(lineup, lineup[0].key, 1)!!.tag)
        assertEquals("DECADE_1990", EveningChannels.neighbour(lineup, lineup[1].key, 1)!!.tag)
        assertEquals("TONIGHT", EveningChannels.neighbour(lineup, lineup[2].key, 1)!!.tag)
        assertEquals("DECADE_1990", EveningChannels.neighbour(lineup, lineup[0].key, -1)!!.tag)
        assertEquals("TONIGHT", EveningChannels.neighbour(lineup, lineup[1].key, -1)!!.tag)
        assertNull(EveningChannels.neighbour(lineup.take(1), lineup[0].key, 1))
        assertNull(EveningChannels.neighbour(lineup, "mintv-evening:decade:1950", 1))
        assertNull(EveningChannels.neighbour(emptyList(), lineup[0].key, 1))
    }

    @Test fun entryIsTheChannelPlayedLastElseTheFirst() {
        assertEquals(lineup[2].key, EveningChannels.entryKey(lineup, lineup[2].key))
        assertEquals(lineup[0].key, EveningChannels.entryKey(lineup, null))
        assertEquals(lineup[0].key, EveningChannels.entryKey(lineup, "gone"))
        assertNull(EveningChannels.entryKey(emptyList(), lineup[2].key))
    }
}
