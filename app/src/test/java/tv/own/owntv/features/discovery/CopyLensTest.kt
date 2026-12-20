package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class CopyLensTest {
    private val swedish = CopyLens.of(audio = "swe,sv", subtitles = "en", appLanguage = "sv")

    @Test fun readsTagsFromBarPrefixAndBracketsOnly() {
        assertEquals(setOf("4K", "SE"), CopyLens.tags("4K-SE | Dune"))
        assertEquals(setOf("MULTI", "SUB", "2021"), CopyLens.tags("Dune (2021) [MULTI-SUB]"))
        // A colon is part of the title, not a language prefix.
        assertTrue(CopyLens.tags("It: Chapter Two").isEmpty())
    }

    @Test fun normalisesThePlayersLanguageCodes() {
        assertEquals(listOf("sv", "en"), swedish.languages)
        assertEquals("de", CopyLens.iso("de-DE"))
        assertEquals(null, CopyLens.iso(" "))
    }

    @Test fun languageOutweighsQuality() {
        val names = listOf("EN| Dune 4K", "4K| Dune", "SE| Dune", "Dune", "DE| Dune", "SE| Dune [CAM]")
        val ranked = names.sortedByDescending { swedish.score(it) }
        assertEquals(listOf("SE| Dune", "SE| Dune [CAM]", "EN| Dune 4K", "4K| Dune", "Dune", "DE| Dune"), ranked)
    }

    @Test fun anEnglishProfileGetsTheEnglishCopy() {
        val english = CopyLens.of(audio = "eng", subtitles = "", appLanguage = "en")
        assertEquals("EN| Dune", listOf("SE| Dune", "EN| Dune").maxByOrNull { english.score(it) })
    }

    @Test fun noLensKeepsTheProvidersOrder() {
        val names = listOf("SE| Dune", "EN| Dune", "Dune")
        assertEquals(1, names.map { CopyLens.NONE.score(it) }.distinct().size)
    }

    @Test fun folderPreviewLeadsWithTheProfilesCopyAndKeepsItsPlace() {
        fun card(id: Long, name: String, order: Int, tmdb: Int?) = DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, name,
            null, 2021, null, null, emptySet(), tmdb, categoryId = 1, providerOrder = order)
        val collector = ProviderFolderCollector(mapOf(1L to ProviderFolder(1, 1, "f:1", "Film", "Source", 1)), swedish)
        collector.add(card(1, "EN| Dune", 1, 77))
        collector.add(card(2, "Arrival", 2, 78))
        collector.add(card(3, "SE| Dune", 3, 77))
        val cards = collector.rows().single().cards
        assertEquals(listOf(3L, 2L), cards.map { it.id })
        assertEquals(listOf(1L), cards.first().variants.map { it.id })
    }
}

class CopyLensSearchTest {
    @Test fun copiesOfATitleStayTogetherWhereItFirstRankedBestCopyFirst() {
        val lens = CopyLens.of(audio = "sv", subtitles = null, appLanguage = "sv")
        val hits = listOf("EN| Dune" to "dune", "Arrival" to "arrival", "SE| Dune" to "dune", "EN| Arrival" to "arrival", "Heat" to "heat")
        val ordered = lens.groupCopies(hits, { it.second }, { it.first }).map { it.first }
        assertEquals(listOf("SE| Dune", "EN| Dune", "Arrival", "EN| Arrival", "Heat"), ordered)
    }

    @Test fun withoutLanguagesTheOrderIsUntouched() {
        val hits = listOf("EN| Dune" to "dune", "Arrival" to "arrival", "SE| Dune" to "dune")
        assertEquals(hits, CopyLens.NONE.groupCopies(hits, { it.second }, { it.first }))
    }
}
