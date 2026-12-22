package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.eveningchannel.EveningChannel
import tv.own.owntv.features.eveningchannel.EveningChannelKind
import tv.own.owntv.features.eveningchannel.EveningFilm
import tv.own.owntv.features.eveningchannel.EveningSchedule

class GuideEveningRowsTest {
    private val channel = EveningChannel(EveningChannelKind.SWEDISH, listOf(EveningFilm(1, "Ett", 80 * 60), EveningFilm(2, "Två", 110 * 60), EveningFilm(3, "Tre", null)))
    private val t = 1_766_250_000_000L
    private val hour = 3_600_000L

    @Test fun cellsAreTheTablaOverTheWindow() {
        val cells = eveningGuideProgrammes(channel, t, t + 8 * hour)
        val slots = EveningSchedule.between(channel.films, channel.seed, t, t + 8 * hour)
        assertEquals(slots.map { Triple(it.startMs, it.endMs, it.film.title) }, cells.map { Triple(it.startMs, it.stopMs, it.title) })
        // No stored programme behind a cell: no description read, no catch-up.
        assertTrue(cells.all { it.id == 0L && it.epgChannelId == channel.key })
    }

    @Test fun emptyChannelHasNoCells() {
        assertTrue(eveningGuideProgrammes(EveningChannel(EveningChannelKind.HORROR, emptyList()), t, t + hour).isEmpty())
    }

    @Test fun okTunesInOnlyOnTheFilmOnNow() {
        val cells = eveningGuideProgrammes(channel, t, t + 8 * hour)
        assertTrue(eveningGuideTunes(cells.first(), t))
        assertFalse(eveningGuideTunes(cells[1], t))
        assertFalse(eveningGuideTunes(cells.first(), cells.first().stopMs))
        assertFalse(eveningGuideTunes(null, t))
    }

    @Test fun eveningRowsAreReachedByIndexAfterTheChannels() {
        val channels = listOf(ChannelEntity(id = 7, sourceId = 1, name = "a", streamUrl = "u"), ChannelEntity(id = 8, sourceId = 1, name = "b", streamUrl = "u"))
        assertEquals(3, guideRowIndex(channels, null, 3, extraRows = 2))
        assertEquals(1, guideRowIndex(channels, null, 3))
        assertEquals(0, guideRowIndex(channels, 7L, 3, extraRows = 2))
        assertEquals(3, guideRowIndex(channels, null, 9, extraRows = 2))
    }
}
