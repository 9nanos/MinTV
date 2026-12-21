package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.home.smartHomeSectionIndices

class EveningHomeRowTest {
    private fun films(vararg ids: Long) = ids.map { EveningFilm(it, "film $it", 90 * 60) }

    @Test fun homeShowsChannelsInTheirOrderAtMostThree() {
        val channels = listOf(
            EveningChannel(EveningChannelKind.TONIGHT, films(1, 2, 3)),
            EveningChannel(EveningChannelKind.HORROR, films(4, 5)),
            EveningChannel(EveningChannelKind.SWEDISH, films(6, 7)),
            EveningChannel(EveningChannelKind.TONIGHT, films(8, 9)),
        )
        val tiles = eveningHomeTiles(channels, atMs = 1_766_000_000_000L)
        assertEquals(EVENING_HOME_SLOTS, tiles.size)
        assertEquals(listOf(EveningChannelKind.TONIGHT, EveningChannelKind.HORROR, EveningChannelKind.SWEDISH), tiles.map { it.first.kind })
        tiles.forEach { (channel, on) -> assertTrue(on.current.film in channel.films) }
    }

    @Test fun channelsWithNothingOnAreLeftOut() {
        val tiles = eveningHomeTiles(listOf(EveningChannel(EveningChannelKind.HORROR, emptyList()),
            EveningChannel(EveningChannelKind.SWEDISH, films(1, 2))), atMs = 0L)
        assertEquals(listOf(EveningChannelKind.SWEDISH), tiles.map { it.first.kind })
        assertTrue(eveningHomeTiles(emptyList(), 0L).isEmpty())
    }

    @Test fun rowIsTheLastHomeSectionAndAbsentWhenEmpty() {
        for (channels in listOf(false, true)) for (favorites in listOf(false, true)) for (resumes in listOf(false, true)) for (apps in listOf(false, true)) {
            val others = smartHomeSectionIndices(channels, favorites, resumes, apps)
            val index = eveningHomeSectionIndex(others, shown = true)
            assertEquals(1 + listOf(channels, favorites, resumes, apps).count { it }, index)
            assertEquals(-1, eveningHomeSectionIndex(others, shown = false))
        }
    }
}
