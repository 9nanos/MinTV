package tv.own.owntv.ui.stage

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One focus style (docs/design/riktlinjer.md, roadmap E4): small lifts, a ring that follows the setting. */
class StageFocusStyleTest {
    @Test
    fun liftsStayWithinTheGuidelines() {
        assertEquals(1.02f, StageLift.MAX, 0f)
        assertTrue(StageLift.SMALL_CARD <= 1.05f)
    }

    @Test
    fun defaultFocusWidthGivesTheGuidelinesThreePixelRing() {
        assertEquals(3f, focusRingMpx(2.dp), 0f)
    }

    @Test
    fun ringFollowsTheFocusHighlightSetting() {
        val rings = listOf(1, 2, 4, 6).map { focusRingMpx(it.dp) }
        assertEquals(rings.sorted(), rings)
        assertEquals(rings.size, rings.toSet().size)
    }
}
