package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** D10: Hem-sektionernas sparade val; trasig eller främmande data ger standardvärden. */
class HomeSectionsCodecTest {
    private val owner = 1_700_000_000_000L

    @Test fun `saknad, trasig eller för lång data ger standard`() {
        for (raw in listOf(null, "", "{", "not json", "[]", "{\"owner\":\"x\"}", "{\"owner\":$owner,\"hidden\":" + "[" + "\"LIVE\",".repeat(600) + "\"LIVE\"]}")) {
            assertEquals(raw.toString(), emptySet<HomeSection>(), decodeHomeHidden(raw, owner))
            assertEquals(raw.toString(), defaultHomeOrder, decodeHomeOrder(raw, owner))
        }
    }

    @Test fun `en annan profils data används inte`() {
        val raw = """{"owner":${owner + 1},"hidden":["MOVIES"],"order":["APPS","MOVIES"]}"""
        assertEquals(emptySet<HomeSection>(), decodeHomeHidden(raw, owner))
        assertEquals(defaultHomeOrder, decodeHomeOrder(raw, owner))
    }

    @Test fun `dolda sektioner läses och okända namn hoppas över`() {
        val raw = """{"owner":$owner,"hidden":["MOVIES","NOPE","SERIES"]}"""
        assertEquals(setOf(HomeSection.MOVIES, HomeSection.SERIES), decodeHomeHidden(raw, owner))
    }

    @Test fun `ordningen behåller fasta ankare och fyller på resten`() {
        val raw = """{"owner":$owner,"order":["APPS","LIVE","MOVIES"]}"""
        val order = decodeHomeOrder(raw, owner)
        assertEquals(listOf(HomeSection.LIVE, HomeSection.SPORT, HomeSection.TWITCH, HomeSection.APPS, HomeSection.MOVIES), order.take(5))
        assertEquals(HomeSection.entries.size, order.toSet().size)
        assertEquals(defaultHomeOrder.toSet(), order.toSet())
    }

    @Test fun `bara ordning sparad döljer inget`() {
        val raw = """{"owner":$owner,"order":["MOVIES"]}"""
        assertEquals(emptySet<HomeSection>(), decodeHomeHidden(raw, owner))
    }
}
