package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Back with the player controls up: leave at once, or hide the controls first. */
class BackHidesControlsTest {
    @Test fun controlsThatCameUpAtStartLetTheFirstBackLeave() {
        val origin = ControlsOrigin()
        assertFalse(origin.backHides(visible = true, forceShow = false))
        origin.onKey(isBack = true) // Back itself does not count as touching the controls.
        assertFalse(origin.backHides(visible = true, forceShow = false))
    }

    @Test fun controlsTheViewerHasTouchedAreHiddenFirst() {
        val origin = ControlsOrigin()
        origin.onKey(isBack = false)
        assertTrue(origin.backHides(visible = true, forceShow = false))
    }

    @Test fun controlsBroughtBackAfterHidingAreHiddenFirst() {
        val origin = ControlsOrigin()
        origin.onHidden()
        assertFalse(origin.backHides(visible = false, forceShow = false))
        assertTrue(origin.backHides(visible = true, forceShow = false))
    }

    @Test fun aDialogOrAnErrorKeepsItsOwnBack() {
        val origin = ControlsOrigin()
        origin.onKey(isBack = false)
        assertFalse(origin.backHides(visible = true, forceShow = true))
    }
}
