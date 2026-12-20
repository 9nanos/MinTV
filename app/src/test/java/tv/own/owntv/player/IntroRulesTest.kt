package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroRulesTest {
    @Test fun onlyAForwardJumpEarlyInTheEpisodeCounts() {
        assertTrue(IntroRules.isIntroJump(45_000, 105_000))
        assertFalse(IntroRules.isIntroJump(0, 90_000)) // a resume, not a skip
        assertFalse(IntroRules.isIntroJump(45_000, 55_000)) // a 10 s step
        assertFalse(IntroRules.isIntroJump(45_000, 25 * 60_000)) // jumping to the end
        assertFalse(IntroRules.isIntroJump(20 * 60_000, 21 * 60_000)) // mid-episode
    }

    @Test fun twoEpisodesLandingTogetherTeachTheIntro() {
        var jumps = IntroRules.record(emptyList(), IntroJump("e1", 40_000, 100_000))
        assertNull(IntroRules.learned(jumps))
        // The same episode twice teaches nothing.
        jumps = IntroRules.record(jumps, IntroJump("e1", 42_000, 101_000))
        assertNull(IntroRules.learned(jumps))
        jumps = IntroRules.record(jumps, IntroJump("e2", 35_000, 106_000))
        val window = IntroRules.learned(jumps)!!
        assertEquals(32_000L, window.fromMs)
        assertTrue(window.toMs in 101_000..106_000)
    }

    @Test fun landingsFarApartTeachNothing() {
        val jumps = listOf(IntroJump("e1", 40_000, 100_000), IntroJump("e2", 40_000, 160_000))
        assertNull(IntroRules.learned(jumps))
    }

    @Test fun skipsOnlyInsideTheWindow() {
        val window = IntroWindow(32_000, 104_000)
        assertFalse(IntroRules.shouldSkip(window, 10_000))
        assertTrue(IntroRules.shouldSkip(window, 33_000))
        assertFalse(IntroRules.shouldSkip(window, 100_000)) // almost through: let it finish
    }

    @Test fun keepsTheNewestJumps() {
        var jumps = emptyList<IntroJump>()
        for (i in 1..10) jumps = IntroRules.record(jumps, IntroJump("e$i", 40_000, 100_000))
        assertEquals(IntroRules.MAX_JUMPS, jumps.size)
        assertEquals("e10", jumps.last().episodeKey)
    }
}
