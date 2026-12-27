package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class StudioShelvesTest {
    private fun card(id: Long, tmdbId: Int?) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, "Film $id", null, 2010, id, null, emptySet(), tmdbId)

    @Test fun aFolderNamedForAStudioIsThatStudios() {
        assertEquals(StudioShelves.Studio.DISNEY, StudioShelves.studioOf("Movie: Disney"))
        assertEquals(StudioShelves.Studio.DISNEY, StudioShelves.studioOf("Disney+ Originals"))
        assertNull(StudioShelves.studioOf("MOVIE: Swedish"))
        assertNull(StudioShelves.studioOf("Disneyland Documentaries"))
    }

    @Test fun theStudioComesFromTheProductionCompanies() {
        assertTrue(StudioShelves.madeBy(listOf("Walt Disney Pictures"), StudioShelves.Studio.DISNEY))
        assertTrue(StudioShelves.madeBy(listOf("Example Films", "Pixar"), StudioShelves.Studio.DISNEY))
        assertFalse(StudioShelves.madeBy(listOf("Example Films"), StudioShelves.Studio.DISNEY))
        assertFalse(StudioShelves.madeBy(emptyList(), StudioShelves.Studio.DISNEY))
    }

    @Test fun knownStudioFilmsLeadUnknownFillAndOthersLeave() {
        val row = DiscoveryRow(DiscoveryKind.PROVIDER, listOf(card(1, 10), card(2, 20), card(3, null), card(4, 40), card(5, 50)))
        val verdicts = mapOf(10 to false, 40 to true, 50 to true)
        val out = StudioShelves.arrange(row, StudioShelves.Studio.DISNEY) { verdicts[it] }
        // 40 and 50 are Disney's; 20 and the unmatched 3 are not known yet and fill; 10 is another studio's.
        assertEquals(listOf(4L, 5L, 2L, 3L), out.cards.map { it.id })
    }
}
