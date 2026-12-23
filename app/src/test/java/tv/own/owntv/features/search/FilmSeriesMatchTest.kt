package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.metadata.CollectionPart

class FilmSeriesMatchTest {
    private val parts = listOf(
        CollectionPart(1, "First Mission", null, 1962, null),
        CollectionPart(2, "Tomorrow Comes", null, 1997, null),
        CollectionPart(3, "Döden väntar", "Death Waits", 2021, null),
        CollectionPart(4, "Remade", null, 1983, null),
    )

    @Test fun aQueryNamesTheCollectionByAnyWordStart() {
        assertTrue(FilmSeriesMatch.queryNames("bond", "James Bond Collection"))
        assertTrue(FilmSeriesMatch.queryNames("james bond filmerna", "James Bond Collection"))
        assertFalse(FilmSeriesMatch.queryNames("bo", "James Bond Collection"))
        assertFalse(FilmSeriesMatch.queryNames("bourne", "James Bond Collection"))
    }

    @Test fun titleAndYearOrAVerifiedIdMakeACopyAPart() {
        val rows = listOf(
            FilmSeriesMatch.Row(10, "First Mission [Multi-Subs] [1962]", 1962, null),
            FilmSeriesMatch.Row(11, "4K| Tomorrow Comes", 1997, null),
            FilmSeriesMatch.Row(12, "Death Waits [2021]", 2021, null),
            FilmSeriesMatch.Row(13, "Remade", 2015, null), // another film with the same name
            FilmSeriesMatch.Row(14, "Something Else", null, 2), // verified id wins over the name
            FilmSeriesMatch.Row(15, "First Mission", null, null), // no year, no id: never joins
        )
        val matched = FilmSeriesMatch.match(parts, rows).associate { it.first.tmdbId to it.second }
        assertEquals(listOf(10L), matched[1])
        assertEquals(listOf(11L, 14L), matched[2])
        assertEquals(listOf(12L), matched[3])
        assertEquals(emptyList<Long>(), matched[4])
    }

    @Test fun theCollectionWordFallsOffTheRowHeading() {
        assertEquals("James Bond", FilmSeriesMatch.shortName("James Bond Collection"))
        assertEquals("James Bond", FilmSeriesMatch.shortName("James Bond-samlingen"))
        assertEquals("Collection", FilmSeriesMatch.shortName("Collection"))
    }

    @Test fun onlyAWholeNameCanBeAPerson() {
        assertEquals("tom hanks", FilmSeriesMatch.personQuery("Tom Hanks"))
        assertEquals("penelope cruz", FilmSeriesMatch.personQuery("Penélope Cruz"))
        assertEquals(null, FilmSeriesMatch.personQuery("bond"))
        assertEquals(null, FilmSeriesMatch.personQuery("a b"))
        assertEquals("Tom Hanks", AskMinTv.parse("filmer med Tom Hanks")?.person)
    }

    @Test fun aFilmIsFoundByItsTitleInEitherLanguage() {
        assertTrue(FilmSeriesMatch.queryNames("sagan om ringen", "Sagan om ringen: Härskarringen"))
        assertTrue(FilmSeriesMatch.queryNames("lord of the rings", "The Lord of the Rings: The Fellowship of the Ring"))
        assertFalse(FilmSeriesMatch.queryNames("sagan om ringen", "The Lord of the Rings: The Fellowship of the Ring"))
        // A same-year copy under the other language's title is the same film.
        val part = CollectionPart(120, "Sagan om ringen: Härskarringen", "The Lord of the Rings: The Fellowship of the Ring", 2001, null)
        val rows = listOf(FilmSeriesMatch.Row(1, "The Lord of the Rings: The Fellowship of the Ring [2001]", 2001, null))
        assertEquals(listOf(1L), FilmSeriesMatch.match(listOf(part), rows).single().second)
    }

    /** Sök → the film → the next film of the series: the details grid hands OK the next film's copy. */
    @Test fun theDetailsGridOpensTheOtherFilmsTheProviderHas() {
        val matched = listOf(parts[0] to listOf(10L), parts[1] to listOf(11L, 12L), parts[2] to emptyList(), parts[3] to listOf(13L))
        val grid = FilmSeriesMatch.detailsParts(matched, openTmdbId = 1, openable = setOf(10L, 12L), seen = setOf(10L)) { it }
        assertTrue(grid[0].current)
        assertEquals(null, grid[0].movieId) // the open film itself
        assertTrue(grid[0].seen)
        assertEquals(12L, grid[1].movieId) // 11 is hidden by the profile: the next visible copy opens
        assertFalse(grid[2].have)
        assertEquals(null, grid[2].movieId) // missing at the provider: nothing to open
        assertTrue(grid[3].have)
        assertEquals(null, grid[3].movieId) // its only copy is hidden
    }

    @Test fun aCopyInAHiddenOrLockedCategoryIsNeitherShownNorOpenable() {
        fun movie(id: Long, cat: Long?) = MovieEntity(id = id, sourceId = 1, name = "Film $id", streamUrl = "http://127.0.0.1/m$id", categoryId = cat)
        val movies = listOf(movie(1, 10), movie(2, 20), movie(3, null), movie(4, 10))
        // Category 20 is hidden, locked or adult in a children's profile; film 4 is hidden one by one.
        val allowed = FilmSeriesMatch.allowed(movies, hiddenItems = setOf("1:Film 4"), forbiddenCategories = setOf(20L))
        assertEquals(setOf(1L, 3L), allowed)
        val matched = listOf(parts[0] to listOf(1L), parts[1] to listOf(2L), parts[2] to listOf(4L))
            .map { (p, ids) -> p to ids.filter { it in allowed } }
        val shown = FilmSeriesMatch.detailsParts(matched, openTmdbId = 1, openable = allowed, seen = emptySet()) { null }
        assertEquals(listOf(true, false, false), shown.map { it.have })
        assertTrue(shown.none { it.movieId == 2L || it.movieId == 4L })
    }

    @Test fun askMinTvSplitsAWishIntoSeriesPersonAndTime() {
        assertEquals("bond", AskMinTv.subject("Bond med Daniel Craig"))
        assertEquals("Daniel Craig", AskMinTv.personCandidate("Bond med Daniel Craig"))
        assertEquals("daniel craig", AskMinTv.personCandidate("bond med daniel craig"))
        assertEquals("bond", AskMinTv.subject("bond med daniel craig"))
        assertEquals("", AskMinTv.subject("filmer med Tom Hanks från 90-talet"))
        assertEquals("Tom Hanks", AskMinTv.personCandidate("filmer med Tom Hanks från 90-talet"))
        assertEquals("tom hanks", AskMinTv.personCandidate("filmer med tom hanks från 90-talet"))
        assertEquals("bond", AskMinTv.subject("bond från 60-talet"))
        assertEquals(null, AskMinTv.personCandidate("bond från 60-talet"))
        assertEquals("tom hanks", AskMinTv.subject("tom hanks"))
        assertEquals(null, AskMinTv.personCandidate("tom hanks"))
    }

    @Test fun narrowKeepsTheSeriesFilmsOfThePersonAndTheTime() {
        assertEquals(listOf(2, 3), FilmSeriesMatch.narrow(parts, 1990..2029, null).map { it.tmdbId })
        assertEquals(listOf(3), FilmSeriesMatch.narrow(parts, null, setOf(3, 99)).map { it.tmdbId })
        assertEquals(listOf(2), FilmSeriesMatch.narrow(parts, 1990..1999, setOf(2, 3)).map { it.tmdbId })
        assertEquals(parts, FilmSeriesMatch.narrow(parts, null, null))
    }

    /**
     * Grundorsaken till att serien saknades på filmsidan: leverantören skriver seriens namn före titeln
     * ("<serie> <titel> [Multi-Subs] [år]"), så varken titelmatchningen eller TMDB:s sökning kände igen filmen.
     */
    @Test fun theSeriesNameBeforeTheTitleStillMakesTheCopyAPart() {
        val rows = listOf(
            FilmSeriesMatch.Row(20, "Max Danger Tomorrow Comes [Multi-Subs] [1997]", 1997, null),
            FilmSeriesMatch.Row(21, "Max Danger Remade [Multi-Subs] [2015]", 2015, null), // wrong year: not the part
            FilmSeriesMatch.Row(22, "Other Hero Tomorrow Comes [1997]", 1997, null), // another name before it
        )
        val matched = FilmSeriesMatch.match(parts, rows, "Max Danger Collection").associate { it.first.tmdbId to it.second }
        assertEquals(listOf(20L), matched[2])
        assertEquals(emptyList<Long>(), matched[4])
        // Without the series name the prefixed copy is no part, as before.
        assertEquals(emptyList<Long>(), FilmSeriesMatch.match(parts, rows).single { it.first.tmdbId == 2 }.second)
    }

    @Test fun aFilmWithoutATmdbMatchFindsItsCachedSeriesByTitleAndYear() {
        val danger = tv.own.owntv.core.metadata.MovieCollection(7, "Max Danger Collection", null, null, parts)
        val other = tv.own.owntv.core.metadata.MovieCollection(8, "Quiet Films", null, null,
            listOf(CollectionPart(9, "Calm", null, 2000, null), CollectionPart(10, "Calmer", null, 2002, null)))
        val found = FilmSeriesMatch.partOf(FilmSeriesMatch.Row(1, "Max Danger Remade [Multi-Subs] [1983]", 1983, null), listOf(danger, other))
        assertEquals(7 to 4, found?.let { it.first.id to it.second.tmdbId })
        assertEquals(null, FilmSeriesMatch.partOf(FilmSeriesMatch.Row(1, "Max Danger Remade [2015]", 2015, null), listOf(danger, other)))
        assertEquals(null, FilmSeriesMatch.partOf(FilmSeriesMatch.Row(1, "Something Else [1983]", 1983, null), listOf(danger, other)))
    }

    /** The first Bond-like film opened before any search: its first words are asked as the collection. */
    @Test fun anUncachedSeriesIsGuessedFromTheNamesFirstWords() {
        assertEquals(listOf("max danger", "max"), FilmSeriesMatch.seriesGuesses("Max Danger Remade"))
        assertEquals(listOf("max"), FilmSeriesMatch.seriesGuesses("Max Danger"))
        assertEquals(emptyList<String>(), FilmSeriesMatch.seriesGuesses("Remade"))
        assertEquals(emptyList<String>(), FilmSeriesMatch.seriesGuesses("Up"))
        // What the guess finds must still name the collection and hold the film by title and year.
        assertTrue(FilmSeriesMatch.queryNames("max danger", "Max Danger Collection"))
        val danger = tv.own.owntv.core.metadata.MovieCollection(7, "Max Danger Collection", null, null, parts)
        assertEquals(4, FilmSeriesMatch.partOf(FilmSeriesMatch.Row(1, "Max Danger Remade [Multi-Subs] [1983]", 1983, null), listOf(danger))?.second?.tmdbId)
    }

    /** No TMDB at all (beta 5's refused service): "bond" still names the built-in series, and a film opens in it. */
    @Test fun theBuiltInSeriesAnswerWithoutTmdb() {
        val bond = KnownFilmSeries.named("bond").single()
        assertEquals(645, bond.id)
        assertEquals("James Bond", FilmSeriesMatch.shortName(bond.name))
        assertEquals(emptyList<Int>(), KnownFilmSeries.named("bourne").map { it.id })
        assertEquals(645, KnownFilmSeries.containing(700)?.id)
        val rows = listOf(
            FilmSeriesMatch.Row(1, "James Bond A View To A Kill [1985]", 1985, null),
            FilmSeriesMatch.Row(2, "Tomorrow Never Dies", 1997, null),
            FilmSeriesMatch.Row(3, "Skyfall", 2019, null), // another film with the same name
        )
        val matched = FilmSeriesMatch.match(bond.parts, rows, bond.name).filter { it.second.isNotEmpty() }
            .associate { it.first.title to it.second }
        assertEquals(mapOf("A View to a Kill" to listOf(1L), "Tomorrow Never Dies" to listOf(2L)), matched)
        assertEquals(707, FilmSeriesMatch.partOf(rows[0], KnownFilmSeries.all)?.second?.tmdbId)
        // Every built-in series is in release order and has unique ids.
        KnownFilmSeries.all.forEach { c ->
            assertEquals(c.parts.sortedBy { it.year }, c.parts)
            assertEquals(c.parts.size, c.parts.map { it.tmdbId }.toSet().size)
        }
    }

    /** "James Bond Octopussy" with no year anywhere: the series' name plus the whole title, nothing looser. */
    @Test fun aSeriesPrefixedNameJoinsWithoutAYear() {
        val bond = KnownFilmSeries.named("bond").single()
        val rows = listOf(
            FilmSeriesMatch.Row(1, "James Bond Octopussy", null, null),
            FilmSeriesMatch.Row(2, "Octopussy", null, null), // no series name, no year: not enough
            FilmSeriesMatch.Row(3, "James Bond Octopussy Returns", null, null),
        )
        val octopussy = FilmSeriesMatch.match(bond.parts, rows, bond.name).single { it.first.tmdbId == 700 }.second
        assertEquals(listOf(1L), octopussy)
        assertEquals(emptyList<Long>(), FilmSeriesMatch.match(bond.parts, rows).single { it.first.tmdbId == 700 }.second)
    }

    /** A built-in series has no TMDB posters: the provider's own poster stands in for a film it has. */
    @Test fun aPartWithoutAPosterShowsTheProvidersOwn() {
        val matched = listOf(CollectionPart(1, "A", null, 2000, null) to listOf(10L), CollectionPart(2, "B", null, 2001, null) to emptyList())
        val shown = FilmSeriesMatch.detailsParts(matched, 1, setOf(10L), emptySet(), own = { ids -> ids.firstOrNull()?.let { "own$it" } }) { it }
        assertEquals(listOf("own10", null), shown.map { it.posterUrl })
    }

    /** "Untitled …" with no year, or a film due next year, is not shown as missing; one the provider has stays. */
    @Test fun anUnreleasedFilmIsNotMissing() {
        val matched = listOf(
            CollectionPart(1, "Out", null, 2021, null) to emptyList(),
            CollectionPart(2, "Untitled", null, null, null) to emptyList(),
            CollectionPart(3, "Next year", null, 2027, null) to emptyList(),
            CollectionPart(4, "Early copy", null, 2027, null) to listOf(40L),
        )
        val shown = FilmSeriesMatch.detailsParts(matched, 1, setOf(40L), emptySet(), thisYear = 2026) { null }
        assertEquals(listOf("Out", "Early copy"), shown.map { it.title })
    }
}
