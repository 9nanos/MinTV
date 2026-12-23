package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TyposTest {
    @Test fun oneWordOfAWorthwhileLengthOnly() {
        assertEquals("bnod", Typos.candidate("Bnod"))
        assertNull(Typos.candidate("abc"))
        assertNull(Typos.candidate("max danger"))
        assertNull("a long word is not worth the scan", Typos.candidate("abcdefghijk"))
    }

    @Test fun thePatternsCoverEverySpellingOneKeyAway() {
        val p = Typos.patterns("bnod")
        assertTrue("swapped", "bond" in p)
        assertTrue("replaced", "b_od" in p)
        assertTrue("missing", "bn_od" in p)
        assertTrue("no extra-letter patterns under 5 letters", p.none { it.length == 3 })
        assertTrue("extra", "skyfal" in Typos.patterns("skyyfal"))
    }

    @Test fun theCorrectionIsTheCommonestWordOneEditAway() {
        val names = listOf("Max Danger Bond [1985]", "Bond Forever", "Bonded By Blood", "Pond Life")
        assertEquals("bond", Typos.correction("bnod", names))
        assertNull(Typos.correction("bnod", listOf("Something Else")))
        assertEquals(1, Typos.distance("bnod", "bond"))
        assertEquals(1, Typos.distance("skyfal", "skyfall"))
        assertEquals(2, Typos.distance("bnod", "bonded"))
    }
}
