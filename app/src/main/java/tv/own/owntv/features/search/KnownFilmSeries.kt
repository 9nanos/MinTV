package tv.own.owntv.features.search

import tv.own.owntv.core.metadata.CollectionPart
import tv.own.owntv.core.metadata.MovieCollection

/**
 * Kända filmserier utan nätet: a few large film series written into the app, with TMDB's own ids, titles
 * and years, so "bond" finds the Bond films and a Bond film's page shows the series even when TMDB cannot
 * be reached (no key, a refused service, no network). The catalog's copies still join only by the strict
 * rule of [FilmSeriesMatch.match]: the same title and the same year. TMDB's own collection, when it
 * answers, takes the place of these (the same id), posters and later films included.
 */
internal object KnownFilmSeries {
    private fun part(id: Int, title: String, year: Int) = CollectionPart(id, title, null, year, null)

    val all: List<MovieCollection> = listOf(
        MovieCollection(645, "James Bond Collection", null, null, listOf(
            part(646, "Dr. No", 1962), part(657, "From Russia with Love", 1963), part(658, "Goldfinger", 1964),
            part(660, "Thunderball", 1965), part(667, "You Only Live Twice", 1967),
            part(668, "On Her Majesty's Secret Service", 1969), part(681, "Diamonds Are Forever", 1971),
            part(253, "Live and Let Die", 1973), part(682, "The Man with the Golden Gun", 1974),
            part(691, "The Spy Who Loved Me", 1977), part(698, "Moonraker", 1979), part(699, "For Your Eyes Only", 1981),
            part(700, "Octopussy", 1983), part(707, "A View to a Kill", 1985), part(708, "The Living Daylights", 1987),
            part(709, "Licence to Kill", 1989), part(710, "GoldenEye", 1995), part(714, "Tomorrow Never Dies", 1997),
            part(36643, "The World Is Not Enough", 1999), part(36669, "Die Another Day", 2002),
            part(36557, "Casino Royale", 2006), part(10764, "Quantum of Solace", 2008), part(37724, "Skyfall", 2012),
            part(206647, "Spectre", 2015), part(370172, "No Time to Die", 2021),
        )),
        MovieCollection(1241, "Harry Potter Collection", null, null, listOf(
            part(671, "Harry Potter and the Philosopher's Stone", 2001), part(672, "Harry Potter and the Chamber of Secrets", 2002),
            part(673, "Harry Potter and the Prisoner of Azkaban", 2004), part(674, "Harry Potter and the Goblet of Fire", 2005),
            part(675, "Harry Potter and the Order of the Phoenix", 2007), part(767, "Harry Potter and the Half-Blood Prince", 2009),
            part(12444, "Harry Potter and the Deathly Hallows: Part 1", 2010),
            part(12445, "Harry Potter and the Deathly Hallows: Part 2", 2011),
        )),
        MovieCollection(119, "The Lord of the Rings Collection", null, null, listOf(
            part(120, "The Lord of the Rings: The Fellowship of the Ring", 2001),
            part(121, "The Lord of the Rings: The Two Towers", 2002),
            part(122, "The Lord of the Rings: The Return of the King", 2003),
        )),
        MovieCollection(87359, "Mission: Impossible Collection", null, null, listOf(
            part(954, "Mission: Impossible", 1996), part(955, "Mission: Impossible II", 2000),
            part(956, "Mission: Impossible III", 2006), part(56292, "Mission: Impossible - Ghost Protocol", 2011),
            part(177677, "Mission: Impossible - Rogue Nation", 2015), part(353081, "Mission: Impossible - Fallout", 2018),
            part(575264, "Mission: Impossible - Dead Reckoning Part One", 2023),
        )),
    )

    /** The series [query] names, by [FilmSeriesMatch.queryNames]: "bond" → James Bond. */
    fun named(query: String): List<MovieCollection> = all.filter { FilmSeriesMatch.queryNames(query, it.name) }

    /** The series film [tmdbId] is part of; null when none of these. */
    fun containing(tmdbId: Int): MovieCollection? = all.firstOrNull { c -> c.parts.any { it.tmdbId == tmdbId } }
}
