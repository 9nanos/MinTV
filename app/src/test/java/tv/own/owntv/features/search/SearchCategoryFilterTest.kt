package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ChannelSearchResult
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType

/** Roadmap C14: Search never shows an item from a category the profile has hidden or locked. */
class SearchCategoryFilterTest {
    private fun cat(id: Long, name: String, type: MediaType) = CategoryEntity(id = id, sourceId = 1, mediaType = type, name = name)
    private fun ch(id: Long, cat: Long?) = ChannelEntity(id = id, sourceId = 1, name = "Kanal $id", streamUrl = "http://127.0.0.1/$id", categoryId = cat)
    private fun channel(id: Long, cat: Long?) = ChannelSearchResult(ch(id, cat), null)
    private fun programme(id: Long, channelId: Long, cat: Long?) = ProgrammeSearchResult(
        EpgProgrammeEntity(id = id, sourceId = 1, epgChannelId = "k$channelId", startMs = 0, stopMs = 1, title = "Program $id"),
        ch(channelId, cat),
    )
    private fun movie(id: Long, cat: Long?) = MovieEntity(id = id, sourceId = 1, name = "Film $id", streamUrl = "http://127.0.0.1/m$id", categoryId = cat)
    private fun series(id: Long, cat: Long?) = SeriesEntity(id = id, sourceId = 1, name = "Serie $id", categoryId = cat)

    private val all = SearchResults(
        channels = listOf(channel(1, 10), channel(2, 11), channel(3, null)),
        movies = listOf(movie(1, 20), movie(2, 21), movie(3, null)),
        series = listOf(series(1, 30), series(2, 31)),
        programmes = listOf(programme(1, 1, 10), programme(2, 2, 11)),
    )

    private val news = cat(10, "Nyheter", MediaType.LIVE)
    private val sport = cat(11, "Sport", MediaType.LIVE)
    private val action = cat(20, "Action", MediaType.MOVIE)
    private val adultMovies = cat(21, "XXX Adult", MediaType.MOVIE)
    private val drama = cat(30, "Drama", MediaType.SERIES)
    private val kidsSeries = cat(31, "Barn", MediaType.SERIES)

    private fun hidden(
        isKids: Boolean = false,
        live: SectionCustomizations = SectionCustomizations(),
        movie: SectionCustomizations = SectionCustomizations(),
        series: SectionCustomizations = SectionCustomizations(),
    ) = HiddenSearchCategories.of(
        isKids,
        listOf(news, sport), live,
        listOf(action, adultMovies), movie,
        listOf(drama, kidsSeries), series,
    )

    @Test fun hiddenChannelCategoryDropsItsChannelsAndProgrammes() {
        val out = SearchCategoryFilter.apply(all, hidden(live = SectionCustomizations(hiddenCategories = setOf("1:Sport"))))
        assertEquals(listOf(1L, 3L), out.channels.map { it.channel.id })
        assertEquals(listOf(1L), out.programmes.map { it.programme.id })
        assertEquals(all.movies, out.movies)
        assertEquals(all.series, out.series)
    }

    @Test fun hiddenMovieCategoryDropsItsFilmsOnly() {
        val out = SearchCategoryFilter.apply(all, hidden(movie = SectionCustomizations(hiddenCategories = setOf("1:Action"))))
        assertEquals(listOf(2L, 3L), out.movies.map { it.id })
        assertEquals(all.channels, out.channels)
        assertEquals(all.programmes, out.programmes)
    }

    @Test fun adultCategoryIsHiddenOnKidsProfileOnly() {
        assertEquals(listOf(1L, 3L), SearchCategoryFilter.apply(all, hidden(isKids = true)).movies.map { it.id })
        assertSame(all, SearchCategoryFilter.apply(all, hidden(isKids = false)))
    }

    @Test fun lockedCategoryIsHiddenById() {
        val out = SearchCategoryFilter.apply(all, hidden(series = SectionCustomizations(sealedCategoryIds = setOf(31L))))
        assertEquals(listOf(1L), out.series.map { it.id })
    }

    @Test fun nothingHiddenLeavesResultsUnchanged() {
        assertTrue(hidden().isEmpty)
        assertSame(all, SearchCategoryFilter.apply(all, hidden()))
        assertSame(all, SearchCategoryFilter.apply(all, HiddenSearchCategories.NONE))
    }

    @Test fun emptyResultsStayEmpty() {
        val out = SearchCategoryFilter.apply(SearchResults(), hidden(isKids = true, live = SectionCustomizations(hiddenCategories = setOf("1:Sport"))))
        assertTrue(out.isEmpty)
    }

    @Test fun itemWithoutCategoryIsNeverHiddenByOne() {
        assertTrue(SearchCategoryFilter.visible(null, setOf(10L)))
        assertTrue(!SearchCategoryFilter.visible(10L, setOf(10L)))
    }
}
