package tv.own.owntv.features.home

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchPhaseTest {
    private val faceoff = Instant.parse("2026-10-14T17:00:00Z").toEpochMilli() // 19:00 in Stockholm
    private val minute = 60_000L
    private val game = SportsCatalog.fixture(SportsCatalog.shl, ShlGame("g", "Färjestad BK", "Luleå HF", faceoff, null))
    private val final = game.copy(status = MatchStatus.RESULT_SNAPSHOT, score = Score(3, 2))

    @Test fun upcomingTodayShowsTheFaceoffTimeAndToday() {
        val state = matchCardState(game, faceoff - 60 * minute, onAir = false, hideScores = false)
        assertEquals(MatchCardState(MatchPhase.UPCOMING, MatchCentre.KICKOFF, stockholmTime(faceoff), today = true), state)
    }

    @Test fun upcomingOnAnotherDayIsNotToday() {
        assertFalse(matchCardState(game, faceoff - 24 * 60 * minute, onAir = false, hideScores = false).today)
    }

    @Test fun upcomingKeepsTheTimeInSpoilerFreeMode() {
        assertEquals(MatchCentre.KICKOFF, matchCardState(game, faceoff - minute, onAir = false, hideScores = true).kind)
    }

    @Test fun guideEvidenceMakesItLiveEvenBeforeScheduledFaceoff() {
        assertEquals(MatchPhase.LIVE, matchPhase(game, faceoff - 5 * minute, onAir = true))
    }

    @Test fun scheduleAloneIsLiveWithinTheSpanThenEnded() {
        assertEquals(MatchPhase.LIVE, matchPhase(game, faceoff, onAir = false))
        assertEquals(MatchPhase.LIVE, matchPhase(game, faceoff + MATCH_PHASE_LIVE_SPAN_MS - 1, onAir = false))
        assertEquals(MatchPhase.ENDED, matchPhase(game, faceoff + MATCH_PHASE_LIVE_SPAN_MS, onAir = false))
    }

    @Test fun overtimeOnAirStaysLivePastTheSpan() {
        assertEquals(MatchPhase.LIVE, matchPhase(game, faceoff + MATCH_PHASE_LIVE_SPAN_MS + 10 * minute, onAir = true))
    }

    @Test fun liveWithoutScoreDataKeepsTheFaceoffTimeInTheMiddle() {
        val state = matchCardState(game, faceoff + 20 * minute, onAir = true, hideScores = false)
        assertEquals(MatchPhase.LIVE, state.phase)
        assertEquals(MatchCentre.KICKOFF, state.kind)
        assertEquals(stockholmTime(faceoff), state.centre)
        assertFalse(state.today)
    }

    @Test fun savedResultIsEndedAndShowsTheScore() {
        val state = matchCardState(final, faceoff + 30 * minute, onAir = true, hideScores = false)
        assertEquals(MatchPhase.ENDED, state.phase)
        assertEquals(MatchCentre.SCORE, state.kind)
        assertEquals(final.result, state.centre)
    }

    @Test fun spoilerFreeMasksTheScoreButKeepsThePhase() {
        val state = matchCardState(final, faceoff + 4 * 60 * minute, onAir = false, hideScores = true)
        assertEquals(MatchCardState(MatchPhase.ENDED, MatchCentre.HIDDEN, MATCH_SCORE_MASK, today = false), state)
    }

    @Test fun spoilerFreeMasksALiveGameEvenWithoutScoreData() {
        // The mask must not reveal whether a score exists.
        val state = matchCardState(game, faceoff + 20 * minute, onAir = true, hideScores = true)
        assertEquals(MatchCentre.HIDDEN, state.kind)
        assertTrue(state.centre == MATCH_SCORE_MASK)
    }
}
