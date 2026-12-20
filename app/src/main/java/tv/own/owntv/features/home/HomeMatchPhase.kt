package tv.own.owntv.features.home

/** C1/E3: where a followed team's game stands on its card. */
internal enum class MatchPhase { UPCOMING, LIVE, ENDED }

/** What sits in the middle of the card, between the teams. */
internal enum class MatchCentre { KICKOFF, SCORE, HIDDEN }

/**
 * Everything [MatchScorecard] varies by phase, so the three phases keep one fixed layout:
 * [centre] is the faceoff time, the score, or the spoiler mask; [today] marks an upcoming game
 * that starts today ("I dag 19:00").
 */
internal data class MatchCardState(val phase: MatchPhase, val kind: MatchCentre, val centre: String, val today: Boolean)

/** A hockey game with intermissions and overtime is over well within this from faceoff. */
internal const val MATCH_PHASE_LIVE_SPAN_MS = 3 * 60 * 60_000L

/** The team page's spoiler-free score: same width class and height as a real one. */
internal const val MATCH_SCORE_MASK = "• – •"

/**
 * A saved result means the game is over. Otherwise an on-air programme in the guide (the same
 * evidence the feed uses) means it is on; without it the schedule decides: before faceoff upcoming,
 * within [MATCH_PHASE_LIVE_SPAN_MS] after it on, later over.
 */
internal fun matchPhase(game: SportFixture, now: Long, onAir: Boolean): MatchPhase = when {
    game.status == MatchStatus.RESULT_SNAPSHOT || game.score != null -> MatchPhase.ENDED
    onAir -> MatchPhase.LIVE
    game.faceoff > now -> MatchPhase.UPCOMING
    now - game.faceoff < MATCH_PHASE_LIVE_SPAN_MS -> MatchPhase.LIVE
    else -> MatchPhase.ENDED
}

/**
 * Spoiler-free ("Dölj resultat") masks the score of every started game, whether or not a score is
 * known, so the card never reveals that a result exists. An upcoming game shows its faceoff time;
 * a started game without score data falls back to the faceoff time too.
 */
internal fun matchCardState(game: SportFixture, now: Long, onAir: Boolean, hideScores: Boolean): MatchCardState {
    val phase = matchPhase(game, now, onAir)
    val score = game.result
    val (kind, centre) = when {
        phase == MatchPhase.UPCOMING -> MatchCentre.KICKOFF to stockholmTime(game.faceoff)
        hideScores -> MatchCentre.HIDDEN to MATCH_SCORE_MASK
        score != null -> MatchCentre.SCORE to score
        else -> MatchCentre.KICKOFF to stockholmTime(game.faceoff)
    }
    return MatchCardState(phase, kind, centre, phase == MatchPhase.UPCOMING && stockholmDay(game.faceoff) == stockholmDay(now))
}
