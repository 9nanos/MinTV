package tv.own.owntv.features.discovery

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

/** A wished film is caught however the provider files it, and a different film with its name never is. */
class WishCaughtTest {
    private val wish = WishItem(MetadataType.MOVIE, 501, "Midnattsfärjan", "The Midnight Ferry", 2026, null, 1L)
    private fun card(id: Long, name: String, year: Int? = null, tmdb: Int? = null, added: Long? = null) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, name, null, year, added, null, emptySet(), tmdb)
    private fun caught(card: DiscoveryCard): Boolean {
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), listOf(wish), showMissing = true)
        acc.add(card)
        return acc.rows().any { it.kind == DiscoveryKind.WISHED }
    }

    @Test fun caughtByItsTmdbIdWhateverTheName() = assertTrue(caught(card(1, "SE| Okänd titel", tmdb = 501)))
    @Test fun caughtWithAPrefix() = assertTrue(caught(card(1, "SE| The Midnight Ferry", 2026)))
    @Test fun caughtWithTags() = assertTrue(caught(card(1, "The Midnight Ferry [Multi-Subs] [4K] [2026]")))
    @Test fun caughtByItsSwedishTitle() = assertTrue(caught(card(1, "Midnattsfärjan (2026)")))
    @Test fun caughtWithPrefixTagsAndYearInTheName() = assertTrue(caught(card(1, "4K| Midnattsfärjan [SE] (2026)")))
    @Test fun anotherFilmWithTheSameNameIsNot() = assertFalse(caught(card(1, "The Midnight Ferry (1988)")))
    @Test fun anotherFilmWithTheSameNameAndAnotherIdIsNot() = assertFalse(caught(card(1, "The Midnight Ferry (2026)", tmdb = 777)))
    @Test fun anUndatedCopyIsNotCaughtByNameAlone() = assertFalse(caught(card(1, "The Midnight Ferry")))

    @Test fun anUndatedCopyIsLookedUpSoItsIdDecides() {
        val now = System.currentTimeMillis()
        val undated = card(1, "SE| The Midnight Ferry [Multi-Subs]", added = now)
        val wishes = listOf(wish.asCandidate(1))
        assertTrue(UndatedTrends.wanted(undated, wishes, UndatedTrends.firstWords(wishes), now - UndatedTrends.RECENT_MS))
    }

    @Test fun aWishWithoutYearLooksUpADatedCopyButNeverPairsByName() {
        val now = System.currentTimeMillis()
        val undatedWish = wish.copy(year = null)
        val dated = card(1, "The Midnight Ferry (2026)", 2026, added = now)
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), listOf(undatedWish), showMissing = true)
        acc.add(dated)
        assertTrue(acc.rows().none { it.kind == DiscoveryKind.WISHED })
        val pool = listOf(undatedWish.asCandidate(0))
        assertTrue(UndatedTrends.wanted(dated, pool, UndatedTrends.firstWords(pool), now - UndatedTrends.RECENT_MS, pool))
        assertFalse("a dated copy is not looked up for a dated title",
            UndatedTrends.wanted(dated, listOf(wish.asCandidate(0)), UndatedTrends.firstWords(pool), now - UndatedTrends.RECENT_MS))
    }
}
