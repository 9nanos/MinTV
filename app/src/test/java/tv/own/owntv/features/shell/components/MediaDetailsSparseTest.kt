package tv.own.owntv.features.shell.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The film page moves Play up under the title only when nothing else would fill the page. */
class MediaDetailsSparseTest {
    private val bare = MediaDetailsUi("Syntetisk film")

    @Test fun titleOnlyIsSparse() = assertTrue(mediaDetailsSparse(bare.copy(metaLine = "2024 · ★ 6,2", posterUrl = "poster")))

    @Test fun anyFilmDataFillsThePage() {
        assertFalse(mediaDetailsSparse(bare.copy(backdropUrl = "backdrop")))
        assertFalse(mediaDetailsSparse(bare.copy(plot = "En syntetisk handling.")))
        assertFalse(mediaDetailsSparse(bare.copy(cast = listOf(tv.own.owntv.core.metadata.CastMember("Syntetisk skådespelare")))))
        val parts = List(2) { MediaSeriesPart("Del $it", 2000 + it, null, have = true, seen = false, current = it == 0) }
        assertFalse(mediaDetailsSparse(bare.copy(series = MediaSeriesUi("Syntetisk serie", parts))))
        assertFalse(mediaDetailsSparse(bare.copy(similar = parts)))
    }

    @Test fun aSingleSeriesPartOrSimilarFilmIsNotShown() {
        val one = listOf(MediaSeriesPart("Del 1", 2001, null, have = true, seen = false, current = true))
        assertTrue(mediaDetailsSparse(bare.copy(series = MediaSeriesUi("Syntetisk serie", one), similar = one)))
    }
}
