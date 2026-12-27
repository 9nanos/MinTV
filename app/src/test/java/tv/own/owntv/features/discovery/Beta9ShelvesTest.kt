package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TrendingCandidate

/** Beta 8 on the TV: raw folder names and unreadable titles in "Saknas hos dig". */
class Beta9ShelvesTest {
    private fun trending(title: String, original: String?) =
        TrendingCandidate(1, MetadataType.TV, title, original, 2025, null, null, null, null, 1.0, 1)

    @Test fun aFolderHeadingLosesTheProvidersFilingPrefix() {
        assertEquals("Disney", ProviderFolderOrder.shown("Movie: Disney"))
        assertEquals("Swedish (Kids)", ProviderFolderOrder.shown("MOVIES: Swedish (Kids)"))
        assertEquals("Netflix", ProviderFolderOrder.shown("SERIES | Netflix"))
        assertEquals("Alien: Romulus", ProviderFolderOrder.shown("Alien: Romulus"))
        assertEquals("Movie:", ProviderFolderOrder.shown("Movie:"))
    }

    @Test fun missingTitlesAreSwedishOrEnglishOrLeftOut() {
        assertEquals("Squid Game", MissingTitles.readable(trending("Squid Game", "오징어 게임"))?.localizedTitle)
        assertEquals("Bröllopet", MissingTitles.readable(trending("Bröllopet", null))?.localizedTitle)
        assertEquals("Money Heist", MissingTitles.readable(trending("ペーパー・ハウス", "Money Heist"))?.localizedTitle)
        assertNull(MissingTitles.readable(trending("오징어 게임", "오징어 게임")))
        assertNull(MissingTitles.readable(trending("天官赐福", null)))
    }
}
