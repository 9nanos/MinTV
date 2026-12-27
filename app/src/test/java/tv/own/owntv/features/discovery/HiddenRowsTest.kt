package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenRowsTest {
    private val genre = DiscoveryRow(DiscoveryKind.GENRE, emptyList(), genre = "Action")
    private val rated = DiscoveryRow(DiscoveryKind.RATED, emptyList())
    private val mine = DiscoveryRow(DiscoveryKind.MINE, emptyList())
    private val rows = listOf(mine, genre, rated)

    @Test
    fun hiddenRowsLeaveAndTheRestKeepTheirOrder() {
        assertEquals(listOf(mine, rated), HiddenRows.visible(rows, setOf(genre.key)))
        assertEquals(1, HiddenRows.hiddenCount(rows, setOf(genre.key)))
    }

    @Test
    fun theViewersOwnRowsCannotBeHidden() {
        assertFalse(HiddenRows.canHide(mine))
        assertFalse(HiddenRows.canHide(DiscoveryRow(DiscoveryKind.HISTORY, emptyList())))
        assertTrue(HiddenRows.canHide(genre))
        assertEquals(rows, HiddenRows.visible(rows, setOf(mine.key)))
        assertEquals(0, HiddenRows.hiddenCount(rows, setOf(mine.key)))
    }

    @Test
    fun aKeyForARowNotOnThePageIsNotCounted() {
        assertEquals(0, HiddenRows.hiddenCount(rows, setOf("provider:gone")))
    }

    @Test
    fun hidingTwiceKeepsOneKeyAndTheListIsBounded() {
        assertEquals(listOf("a", "b"), HiddenRows.hide(listOf("b", "a"), "b"))
        val many = (1..HiddenRows.MAX_KEYS).map { "k$it" }
        val after = HiddenRows.hide(many, "new")
        assertEquals(HiddenRows.MAX_KEYS, after.size)
        assertEquals("new", after.last())
        assertFalse("k1" in after)
    }

    @Test
    fun keysSurviveTheRoundTripAndBrokenTextIsIgnored() {
        val keys = listOf("GENRE:Action", "provider:12:Exempel", "theme:XMAS")
        assertEquals(keys, HiddenRows.decode(HiddenRows.encode(keys)))
        assertEquals(emptyList<String>(), HiddenRows.decode(null))
        assertEquals(listOf("a"), HiddenRows.decode("\n\na\n a \n".replace(" a ", "a")))
    }
}
