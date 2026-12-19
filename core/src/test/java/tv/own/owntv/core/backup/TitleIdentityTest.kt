package tv.own.owntv.core.backup

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.database.entity.MetadataMatchEntity
import tv.own.owntv.core.model.MediaType

class TitleIdentityTest {
    private fun match(key: String, id: Int? = 603, confidence: Double = 0.95, at: Long = 1) = MetadataMatchEntity(key, "movie", id, confidence, at)

    @Test fun localKeyMatchesMetadataRepositoryAndOnlyCoversMoviesAndSeries() {
        assertEquals("movie:12:tt-1", TitleIdentity.localKey(MediaType.MOVIE, 12, "tt-1", "The Matrix"))
        assertEquals("tv:12:Dark", TitleIdentity.localKey(MediaType.SERIES, 12, null, "Dark"))
        assertNull(TitleIdentity.localKey(MediaType.LIVE, 12, "1", "SVT1"))
        assertNull(TitleIdentity.localKey(MediaType.EPISODE, 12, "1", "E1"))
    }
    @Test fun onlyConfidentPositiveMatchesCount() {
        assertEquals(603, TitleIdentity.confidentId(match("movie:1:a")))
        assertNull(TitleIdentity.confidentId(match("movie:1:a", confidence = 0.9)))
        assertNull(TitleIdentity.confidentId(match("movie:1:a", id = null)))
        assertNull(TitleIdentity.confidentId(null))
    }
    @Test fun parseKeepsColonsInNamesAndRejectsKidsAndForeignKeys() {
        assertEquals(5L to "Mission: Impossible", TitleIdentity.parse(MediaType.MOVIE, "movie:5:Mission: Impossible"))
        assertNull(TitleIdentity.parse(MediaType.MOVIE, "movie:5:abc:kids"))
        assertNull(TitleIdentity.parse(MediaType.MOVIE, "tv:5:abc"))
        assertNull(TitleIdentity.parse(MediaType.MOVIE, "movie:x:abc"))
        assertNull(TitleIdentity.parse(MediaType.MOVIE, "movie:5:"))
    }
    @Test fun ownSourceIsTriedFirstThenNewestAndWeakMatchesNever() {
        val rows = listOf(match("movie:2:new-other", at = 9), match("movie:1:new-own", at = 3),
            match("movie:3:weak", confidence = 0.5, at = 99), match("movie:1:old-own", at = 1))
        assertEquals(listOf(1L to "new-own", 1L to "old-own", 2L to "new-other"), TitleIdentity.candidates(MediaType.MOVIE, 1, rows))
    }
}
