package tv.own.owntv.features.search

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.dao.ChannelSearchResult
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity

/** Roadmap D7: the order, headings and channel cap of the search results column. */
class SearchEntryRowsTest {
    private val labels = SearchHeadings(live = "Live TV", onTv = "På TV", movies = "Filmer", series = "Serier", separator = " · ")
    private val sv = Locale.forLanguageTag("sv-SE")

    private fun channel(id: Long) = ChannelSearchResult(ChannelEntity(id = id, sourceId = 1, name = "Kanal $id", streamUrl = "http://127.0.0.1/$id"), null)
    private fun programme(id: Long, channelId: Long) = ProgrammeSearchResult(
        EpgProgrammeEntity(id = id, sourceId = 1, epgChannelId = "k$channelId", startMs = 0, stopMs = 1, title = "Program $id"),
        ChannelEntity(id = channelId, sourceId = 1, name = "Kanal $channelId", streamUrl = "http://127.0.0.1/$channelId"))
    private fun movie(id: Long) = MovieEntity(id = id, sourceId = 1, name = "Film $id", streamUrl = "http://127.0.0.1/m$id")
    private fun series(id: Long) = SeriesEntity(id = id, sourceId = 1, name = "Serie $id")

    private fun rows(results: SearchResults, grouped: Boolean = true, cap: Boolean = true) =
        searchEntryRows(results, grouped, cap, labels, sv)

    @Test fun emptyResultsGiveNoRowsGroupedOrFlat() {
        assertTrue(rows(SearchResults()).isEmpty())
        assertTrue(rows(SearchResults(), grouped = false).isEmpty())
    }

    @Test fun flatListKeepsKindOrderWithoutHeadings() {
        val keys = rows(SearchResults(channels = listOf(channel(1)), movies = listOf(movie(2)), series = listOf(series(3)),
            programmes = listOf(programme(4, 1))), grouped = false).map { it.key }
        assertEquals(listOf("c1", "p4-1", "m2", "s3"), keys)
    }

    @Test fun groupedAddsUppercaseHeadingWithCountPerKind() {
        val entries = rows(SearchResults(channels = listOf(channel(1), channel(2)), programmes = listOf(programme(9, 1)),
            movies = listOf(movie(5)), series = listOf(series(6))))
        assertEquals(listOf("h-live", "c1", "c2", "h-ontv", "p9-1", "h-movies", "m5", "h-series", "s6"), entries.map { it.key })
        val headings = entries.filterIsInstance<Entry.Heading>().map { it.text }
        assertEquals(listOf("LIVE TV · 2", "PÅ TV · 1", "FILMER · 1", "SERIER · 1"), headings)
    }

    @Test fun groupedSkipsHeadingsForEmptyKinds() {
        val keys = rows(SearchResults(series = listOf(series(1)))).map { it.key }
        assertEquals(listOf("h-series", "s1"), keys)
    }

    @Test fun capKeepsFirstChannelsAndAddsAllChannelsRowWithTotal() {
        val many = (1L..7L).map(::channel)
        val entries = rows(SearchResults(channels = many, movies = listOf(movie(1))))
        assertEquals(listOf("h-live", "c1", "c2", "c3", "c4", "all-channels", "h-movies", "m1"), entries.map { it.key })
        assertEquals(7, entries.filterIsInstance<Entry.AllChannels>().single().count)
        // The heading counts every channel found, not only the visible ones.
        assertEquals("LIVE TV · 7", (entries.first() as Entry.Heading).text)
    }

    @Test fun capDoesNothingAtExactlyTheLimit() {
        val entries = rows(SearchResults(channels = (1L..ALL_TAB_CHANNELS.toLong()).map(::channel)))
        assertTrue(entries.none { it is Entry.AllChannels })
        assertEquals(ALL_TAB_CHANNELS, entries.count { it is Entry.Channel })
    }

    @Test fun withoutCapEveryChannelIsListed() {
        val entries = rows(SearchResults(channels = (1L..9L).map(::channel)), cap = false)
        assertEquals(9, entries.count { it is Entry.Channel })
        assertTrue(entries.none { it is Entry.AllChannels })
    }

    @Test fun programmeKeyIncludesChannelSoTheSameShowOnTwoChannelsStaysDistinct() {
        val keys = rows(SearchResults(programmes = listOf(programme(3, 1), programme(3, 2)))).map { it.key }
        assertEquals(listOf("h-ontv", "p3-1", "p3-2"), keys)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test fun answersToAWishLeadUnderTheirOwnHeading() {
        val withAsk = labels.copy(ask = "Fråga MinTV")
        val results = SearchResults(movies = listOf(movie(1), movie(2), movie(3)), series = listOf(series(4), series(5)))
        val keys = searchEntryRows(results, true, true, withAsk, sv, AskedIds(setOf(1L, 3L), setOf(5L))).map { it.key }
        assertEquals(listOf("h-ask", "m1", "m3", "s5", "h-movies", "m2", "h-series", "s4"), keys)
        // Without a wish the list is as before.
        assertEquals(listOf("h-movies", "m1", "m2", "m3", "h-series", "s4", "s5"),
            searchEntryRows(results, true, true, withAsk, sv, null).map { it.key })
    }

    @Test fun aFilmSeriesLeadsInReleaseOrderAndEachFilmShowsOnce() {
        val withAsk = labels.copy(ask = "Fråga MinTV")
        val results = SearchResults(movies = listOf(movie(1), movie(2), movie(3), movie(4)))
        val entries = searchEntryRows(results, true, true, withAsk, sv, AskedIds(setOf(3L, 4L), emptySet()),
            SeriesHits("Example Collection", listOf(3L, 1L), missing = 2))
        assertEquals(listOf("h-film-series", "m3", "m1", "h-ask", "m4", "h-movies", "m2"), entries.map { it.key })
        assertEquals("EXAMPLE COLLECTION · 2", (entries.first() as Entry.Heading).text)
    }
}
