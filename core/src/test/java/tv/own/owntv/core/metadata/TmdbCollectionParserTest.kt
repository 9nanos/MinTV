package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbCollectionParserTest {
    @Test fun searchKeepsNamedCollectionsAndDropsAdultOnes() {
        val body = """{"results":[{"id":645,"name":"Example Spy Collection","poster_path":"/p.jpg"},
            {"id":7,"name":"Adult","adult":true},{"id":0,"name":"Broken"}]}"""
        assertEquals(listOf(CollectionRef(645, "Example Spy Collection", "/p.jpg")), parseCollectionSearch(body))
    }

    @Test fun partsComeInReleaseOrderAndUndatedLast() {
        val body = """{"id":645,"name":"Example Spy Collection","poster_path":null,"backdrop_path":"/b.jpg","parts":[
            {"id":3,"title":"Third","original_title":"Third","release_date":"1999-11-08","poster_path":"/3.jpg"},
            {"id":9,"title":"Announced","release_date":""},
            {"id":1,"title":"First","original_title":"Primero","release_date":"1962-10-05"}]}"""
        val c = parseCollection(body)!!
        assertEquals(listOf(1, 3, 9), c.parts.map { it.tmdbId })
        assertEquals("Primero", c.parts.first().originalTitle)
        assertNull(c.posterPath)
        assertEquals("/b.jpg", c.backdropPath)
    }

    @Test fun aFilmNamesItsCollection() {
        assertEquals(CollectionRef(645, "Example Spy Collection"),
            parseCollectionRef(org.json.JSONObject("""{"id":645,"name":"Example Spy Collection","poster_path":null}""")))
        assertNull(parseCollectionRef(null))
    }

    @Test fun aFilmNamesItsStudios() {
        val o = org.json.JSONObject("""{"production_companies":[{"id":2,"name":"Example Pictures"},{"id":3,"name":" "},{"id":4,"name":"Example Animation"}]}""")
        assertEquals(listOf("Example Pictures", "Example Animation"), parseCompanies(o))
        assertEquals(emptyList<String>(), parseCompanies(org.json.JSONObject("{}")))
    }
}
