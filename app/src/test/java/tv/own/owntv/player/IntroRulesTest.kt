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

    @Test fun seekPressesAMomentApartAddUpToOneJump() {
        val burst = SeekBurst()
        // Playing from 44 s, then six presses of a 10 s step 400 ms apart.
        assertNull(burst.onSample(44_000, 45_000, 1_000))
        var pos = 45_000L; var now = 1_000L
        repeat(6) { now += 400; assertNull(burst.onSample(pos, pos + 10_000, now)); pos += 10_000 }
        assertTrue(burst.pending())
        // Playback resumes; the burst ends once it has been quiet long enough.
        assertNull(burst.onSample(pos, pos + 500, now + 500))
        val jump = burst.onSample(pos + 500, pos + 2_000, now + SeekBurst.BURST_MS)
        assertEquals(45_000L to 105_000L, jump)
        assertTrue(IntroRules.isIntroJump(jump!!.first, jump.second))
        assertFalse(burst.pending())
    }

    @Test fun pressesFarApartAreSeparateJumps() {
        val burst = SeekBurst()
        assertNull(burst.onSample(45_000, 55_000, 1_000))
        val first = burst.onSample(55_000, 57_000, 1_000 + SeekBurst.BURST_MS)
        assertEquals(45_000L to 55_000L, first)
        assertFalse(IntroRules.isIntroJump(first!!.first, first.second)) // one 10 s step is not an intro skip
    }

    @Test fun normalPlaybackAndSeekingBackAreNotJumps() {
        val burst = SeekBurst()
        assertNull(burst.onSample(45_000, 46_000, 1_000))
        assertFalse(burst.pending())
        assertNull(burst.onSample(46_000, 56_000, 1_400))
        assertNull(burst.onSample(56_000, 40_000, 1_800)) // back again: the burst is dropped
        assertFalse(burst.pending())
        assertNull(burst.onSample(40_000, 41_000, 10_000))
    }

    @Test fun theOldPositionRightAfterTheSkipIsNotRegret() {
        val regret = SkipRegret(targetMs = 100_000)
        // The player still reports where it was before the seek took effect.
        assertFalse(regret.onSample(40_000, 41_000, 1_000))
        assertFalse(regret.onSample(41_000, 42_000, 2_000))
        // Landed (mpv seeks in whole seconds, so a little short), then plays on.
        assertFalse(regret.onSample(42_000, 99_400, 2_500))
        assertFalse(regret.onSample(99_400, 100_400, 3_500))
    }

    @Test fun oneSeekStepBackAfterTheSkipIsRegret() {
        val regret = SkipRegret(targetMs = 100_000)
        assertFalse(regret.onSample(40_000, 100_000, 1_000))
        assertFalse(regret.onSample(100_000, 103_000, 4_000))
        // One press of the default 10 s step lands before the target.
        assertTrue(regret.onSample(103_000, 93_000, 5_000))
    }

    @Test fun seekingBackLaterOrStayingPastTheIntroIsNotRegret() {
        val late = SkipRegret(targetMs = 100_000)
        assertFalse(late.onSample(40_000, 100_000, 1_000))
        assertFalse(late.onSample(100_000, 111_000, 12_000))
        assertFalse(late.onSample(111_000, 95_000, 12_500)) // past REGRET_MS after landing

        val shortBack = SkipRegret(targetMs = 100_000)
        assertFalse(shortBack.onSample(40_000, 100_000, 1_000))
        assertFalse(shortBack.onSample(100_000, 115_000, 4_000)) // a jump forward
        assertFalse(shortBack.onSample(115_000, 105_000, 5_000)) // back, but still past the intro
    }
}
