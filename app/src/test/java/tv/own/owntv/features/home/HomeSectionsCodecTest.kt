package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** D10: Hems sparade rader läses tillbaka försiktigt; trasig eller främmande data ger standardvärden. */
class HomeSectionsCodecTest {
    private val owner = 1_700_000_000_000L

    @Test fun `saved hidden rows and order come back`() {
        val raw = """{"owner":$owner,"hidden":["MOVIES","APPS"],"order":["SERIES","FAVORITES"]}"""
        assertEquals(setOf(HomeSection.MOVIES, HomeSection.APPS), decodeHidden(raw, owner))
        val order = decodeOrder(raw, owner)
        assertEquals(listOf(HomeSection.LIVE, HomeSection.SPORT, HomeSection.TWITCH, HomeSection.SERIES, HomeSection.FAVORITES), order.take(5))
        assertEquals(HomeSection.entries.toSet(), order.toSet())
    }

    @Test fun `missing, broken or oversized data means defaults`() {
        for (raw in listOf(null, "", "{", "[]", "null", """{"owner":$owner,"hidden":"MOVIES"}""", "{\"owner\":$owner,\"pad\":\"${"x".repeat(5000)}\"}")) {
            assertEquals(raw, emptySet<HomeSection>(), decodeHidden(raw, owner))
            assertEquals(raw, defaultHomeOrder, decodeOrder(raw, owner))
        }
    }

    @Test fun `data saved by an earlier profile with the same id is ignored`() {
        val raw = """{"owner":${owner - 1},"hidden":["MOVIES"],"order":["APPS"]}"""
        assertEquals(emptySet<HomeSection>(), decodeHidden(raw, owner))
        assertEquals(defaultHomeOrder, decodeOrder(raw, owner))
        assertEquals(emptySet<HomeSection>(), decodeHidden("""{"hidden":["MOVIES"]}""", owner))
    }

    @Test fun `unknown and repeated section names are dropped, fixed rows stay first`() {
        val raw = """{"owner":$owner,"hidden":["GONE",7,null,"APPS"],"order":["APPS","APPS","LIVE","NOPE"]}"""
        assertEquals(setOf(HomeSection.APPS), decodeHidden(raw, owner))
        val order = decodeOrder(raw, owner)
        assertEquals(listOf(HomeSection.LIVE, HomeSection.SPORT, HomeSection.TWITCH, HomeSection.APPS), order.take(4))
        assertEquals(order.distinct(), order)
        assertEquals(HomeSection.entries.size, order.size)
    }

    @Test fun `an unknown name first does not push out a valid section last (B25)`() {
        val all = HomeSection.entries.map { "\"${it.name}\"" }
        val raw = """{"owner":$owner,"hidden":["BORTTAGEN",${all.joinToString(",")}],"order":["BORTTAGEN",${all.reversed().joinToString(",")}]}"""
        assertEquals(HomeSection.entries.toSet(), decodeHidden(raw, owner))
        val fixed = listOf(HomeSection.LIVE, HomeSection.SPORT, HomeSection.TWITCH)
        assertEquals(fixed + HomeSection.entries.reversed().filter { it !in fixed }, decodeOrder(raw, owner))
    }
}
