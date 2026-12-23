package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskMinTvTest {
    @Test fun swedishComedyFromTheNineties() {
        val q = AskMinTv.parse("svensk komedi från 90-talet")!!
        assertEquals("sv", q.language)
        assertTrue("Komedi" in q.genres && "Comedy" in q.genres)
        assertEquals(1990, q.yearFrom); assertEquals(1999, q.yearTo)
        assertEquals(3, q.signals)
    }

    @Test fun somethingShortAndFunny() {
        val q = AskMinTv.parse("något kort och roligt")!!
        assertTrue(q.short)
        assertEquals(AskQuery.Kind.MOVIE, q.kind)
        assertTrue("Comedy" in q.genres)
    }

    @Test fun filmWithAnActor() {
        val q = AskMinTv.parse("film från 90-talet med Brad Pitt")!!
        assertEquals("Brad Pitt", q.person)
        assertEquals(AskQuery.Kind.MOVIE, q.kind)
        assertEquals(1990, q.yearFrom)
    }

    @Test fun englishWorksToo() {
        val q = AskMinTv.parse("good horror movies from the 80s")!!
        assertEquals(7.0, q.minRating!!, 0.0)
        assertTrue("Horror" in q.genres)
        assertEquals(1980, q.yearFrom)
        assertEquals(AskQuery.Kind.MOVIE, q.kind)
    }

    @Test fun decadesAndYears() {
        assertEquals(2010, AskMinTv.parse("thriller 2010-talet")!!.yearFrom)
        assertEquals(1980, AskMinTv.parse("deckare från åttiotalet")!!.yearFrom)
        assertEquals(2019, AskMinTv.parse("drama från 2019")!!.yearTo)
    }

    @Test fun anOrdinaryTitleSearchIsNotAWish() {
        assertNull(AskMinTv.parse("Dune"))
        assertNull(AskMinTv.parse("breaking bad"))
        assertNull(AskMinTv.parse("ab"))
        // A lower-case "med" without a name is no person.
        assertNull(AskMinTv.parse("en film med"))
    }

    @Test fun shortEnglishGenreStemsMustBeTheWholeWord() {
        // "Star Wars" and "Warcraft" are titles, not a wish for war films.
        assertNull(AskMinTv.parse("star wars"))
        assertNull(AskMinTv.parse("warcraft"))
        assertTrue("War" in AskMinTv.parse("war movies")!!.genres)
        assertTrue("Krig" in AskMinTv.parse("krigsfilmer")!!.genres)
    }

    @Test fun swedishStemsMatchInflectedWords() {
        assertTrue("Horror" in AskMinTv.parse("läskiga filmer")!!.genres)
        assertTrue("Documentary" in AskMinTv.parse("dokumentärer om rymden")!!.genres)
        assertTrue("Science Fiction" in AskMinTv.parse("dokumentärer om rymden")!!.genres)
    }

    @Test fun seriesKindAndShortness() {
        val q = AskMinTv.parse("bra serier från 2000-talet")!!
        assertEquals(AskQuery.Kind.SERIES, q.kind)
        assertEquals(7.0, q.minRating!!, 0.0)
        assertEquals(2000, q.yearFrom); assertEquals(2099, q.yearTo)
        // "kort" asks for a film, but an explicit "serie" is kept.
        assertEquals(AskQuery.Kind.SERIES, AskMinTv.parse("kort serie")!!.kind)
    }

    @Test fun swedishCenturiesAreCenturies() {
        val old = AskMinTv.parse("svensk film från 1900-talet")!!
        assertEquals(1900, old.yearFrom); assertEquals(1999, old.yearTo)
        val first = AskMinTv.parse("filmer från 2000-talets första decennium")!!
        assertEquals(2000, first.yearFrom); assertEquals(2009, first.yearTo)
        // The two-digit form and the English plural stay the decade.
        assertEquals(2009, AskMinTv.parse("action 00-talet")!!.yearTo)
        assertEquals(2009, AskMinTv.parse("movies from the 2000s")!!.yearTo)
        assertEquals(1999, AskMinTv.parse("thriller 1990-talet")!!.yearTo)
    }

    @Test fun twoDigitDecadesAroundTheCentury() {
        assertEquals(2020, AskMinTv.parse("komedi från 20-talet")!!.yearFrom)
        assertEquals(1930, AskMinTv.parse("drama 30s")!!.yearFrom)
        assertEquals(2000, AskMinTv.parse("action 00-talet")!!.yearFrom)
    }

    @Test fun personNeedsACapitalisedNameOfTwoToFourWords() {
        assertNull(AskMinTv.parse("komedi med Madonna")!!.person)
        assertEquals("Meryl Streep", AskMinTv.parse("movies with Meryl Streep")!!.person)
        // A lower-case name is not read as a person, and alone it carries no wish.
        assertNull(AskMinTv.parse("med brad pitt"))
    }

    /** F7d: the wish's parts are buttons; one turned off leaves the rest of the wish as it was. */
    @Test fun aWishsPartsCanBeTurnedOffOneByOne() {
        val q = AskMinTv.parse("svensk komedi från 90-talet")!!
        assertEquals(listOf(AskPart.GENRE, AskPart.YEARS, AskPart.LANGUAGE), q.parts())
        val noYears = q.without(setOf(AskPart.YEARS))
        assertNull(noYears.yearFrom)
        assertNull(noYears.yearTo)
        assertEquals(q.genres, noYears.genres)
        assertEquals(q.language, noYears.language)
        assertEquals(2, noYears.signals)
        assertEquals(0, q.without(q.parts().toSet()).signals)
        assertEquals(q, q.without(emptySet()))
    }
}
