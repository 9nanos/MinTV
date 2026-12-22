package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepsFocusAfterMenuTest {
    @Test fun aClosedMenuLeavesFocusOnItsButton() {
        assertTrue(keepsFocusAfterMenu(afterMenu = true, error = false, targeted = false))
    }

    @Test fun showingTheControlsWithoutAMenuStartsOnPlay() {
        assertFalse(keepsFocusAfterMenu(afterMenu = false, error = false, targeted = false))
    }

    @Test fun anErrorOrAKeyThatAskedForAControlWins() {
        assertFalse(keepsFocusAfterMenu(afterMenu = true, error = true, targeted = false))
        assertFalse(keepsFocusAfterMenu(afterMenu = true, error = false, targeted = true))
    }
}
