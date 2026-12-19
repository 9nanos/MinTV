package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Back on the programme day page (roadmap E8): one level at a time, and the page closes from the list. */
class DayPageKeysTest {
    private val days = dayPanelOrder(-3)
    private val start = DayPageCursor(onDays = false, inActions = false, index = 4, action = 0, day = 0)

    private fun press(c: DayPageCursor, vararg keys: DayPageKey, listSize: Int = 10, actions: Int = 3): Pair<DayPageCursor, List<DayPageEffect>> {
        var cur = c
        val effects = mutableListOf<DayPageEffect>()
        for (k in keys) {
            val (next, effect) = dayPageKey(cur, k, listSize, actions, days)
            cur = next; effects += effect
        }
        return cur to effects
    }

    @Test fun backFromTheListClosesThePageWithoutMovingTheProgramme() {
        val (c, effects) = press(start, DayPageKey.BACK)
        assertEquals(DayPageEffect.Dismiss, effects.single())
        assertEquals(4, c.index)
    }

    @Test fun backFromTheButtonsReturnsToTheSameProgramme() {
        val (c, effects) = press(start, DayPageKey.OK, DayPageKey.RIGHT, DayPageKey.BACK)
        assertFalse(c.inActions)
        assertEquals(4, c.index)
        assertTrue(effects.none { it == DayPageEffect.Dismiss })
        val (_, closing) = press(c, DayPageKey.BACK)
        assertEquals(DayPageEffect.Dismiss, closing.single())
    }

    @Test fun backFromTheDaysPanelClosesThePage() {
        val (c, _) = press(start, DayPageKey.LEFT, DayPageKey.DOWN)
        assertTrue(c.onDays)
        val (_, effects) = press(c, DayPageKey.BACK)
        assertEquals(DayPageEffect.Dismiss, effects.single())
    }

    @Test fun okOnAButtonRunsItAndKeepsTheCursor() {
        val (c, effects) = press(start, DayPageKey.OK, DayPageKey.RIGHT, DayPageKey.OK)
        assertEquals(DayPageEffect.Run(1), effects.last())
        assertTrue(c.inActions)
    }

    @Test fun buttonsAndListStayInBounds() {
        val (c, _) = press(start, DayPageKey.OK, DayPageKey.RIGHT, DayPageKey.RIGHT, DayPageKey.RIGHT, DayPageKey.RIGHT)
        assertEquals(2, c.action)
        val (top, _) = press(start.copy(index = 0), DayPageKey.UP)
        assertEquals(0, top.index)
        val (bottom, _) = press(start.copy(index = 9), DayPageKey.DOWN)
        assertEquals(9, bottom.index)
    }

    @Test fun anEmptyDayKeepsTheRemoteOnTheDays() {
        val onDays = start.copy(onDays = true)
        val (c, _) = press(onDays, DayPageKey.RIGHT, DayPageKey.OK, listSize = 0)
        assertTrue(c.onDays)
    }
}
