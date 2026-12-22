package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class TmdbPersonParserTest {
    @Test fun searchKeepsNamedPeopleAndDropsAdultOnes() {
        val body = """{"results":[{"id":31,"name":"Example Actor","known_for_department":"Acting","profile_path":"/a.jpg","popularity":40.5},
            {"id":8,"name":"Adult","adult":true},{"id":0,"name":"Broken"},{"id":9,"name":"","popularity":1}]}"""
        assertEquals(listOf(PersonRef(31, "Example Actor", "Acting", "/a.jpg", 40.5)), parsePersonSearch(body))
    }

    @Test fun filmsAreCastAndDirectingEachOnceBestKnownFirst() {
        val body = """{"cast":[
            {"id":1,"title":"Small","release_date":"1990-01-01","vote_count":10},
            {"id":2,"title":"Big","original_title":"Grande","release_date":"1994-07-06","vote_count":9000},
            {"id":3,"title":"Hidden","adult":true,"vote_count":99999}],
          "crew":[
            {"id":2,"title":"Big","job":"Director","vote_count":9000},
            {"id":4,"title":"Directed","release_date":"2001-05-05","job":"Director","vote_count":500},
            {"id":5,"title":"Produced","job":"Producer","vote_count":7000}]}"""
        val f = parsePersonFilms(31, body)
        assertEquals(listOf(2, 4, 1), f.films.map { it.tmdbId })
        assertEquals("Grande", f.films.first().originalTitle)
        assertEquals(1994, f.films.first().year)
    }
}
