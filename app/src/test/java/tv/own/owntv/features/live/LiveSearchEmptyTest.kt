package tv.own.owntv.features.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** E1c: only an empty list caused by a typed search gets the panel with "Clear search". */
class LiveSearchEmptyTest {
    @Test fun aTypedSearchThatFoundNothingGetsThePanel() {
        assertTrue(liveSearchFoundNothing("svt", sealed = false, readFailed = false))
    }

    @Test fun blankSearchIsJustAnEmptyCategory() {
        assertFalse(liveSearchFoundNothing("", sealed = false, readFailed = false))
        assertFalse(liveSearchFoundNothing("   ", sealed = false, readFailed = false))
    }

    @Test fun aLockOrAFailedReadKeepsItsOwnState() {
        assertFalse(liveSearchFoundNothing("svt", sealed = true, readFailed = false))
        assertFalse(liveSearchFoundNothing("svt", sealed = false, readFailed = true))
    }
}
