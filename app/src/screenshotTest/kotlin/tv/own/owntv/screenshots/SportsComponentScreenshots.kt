package tv.own.owntv.screenshots

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import java.time.Instant
import java.util.Locale
import tv.own.owntv.core.sports.model.Competitor
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Score
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team
import tv.own.owntv.features.home.Competition
import tv.own.owntv.features.home.MatchScorecard
import tv.own.owntv.features.home.MatchStatus
import tv.own.owntv.features.home.SportFixture
import tv.own.owntv.features.home.Stockholm
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.features.home.Score as FixtureScore
import tv.own.owntv.features.home.Sport as FixtureSport
import tv.own.owntv.features.home.Team as FixtureTeam
import tv.own.owntv.features.sports.TeamMatchRow

/*
 * D5: Sport. Made-up teams ("Nordlaget" and friends) and a made-up league. Past results are dated in the
 * past and upcoming games far ahead, so the day labels do not change with the date the test runs.
 */

private val norr = Team(id = "norr", name = "Nordlaget", abbreviation = "NOR")
private val syd = Team(id = "syd", name = "Sydlaget", abbreviation = "SYD")
private val ost = Team(id = "ost", name = "Östlaget", abbreviation = "ÖST")

private fun match(id: String, startMs: Long, state: MatchState, home: Team, away: Team, homeGoals: Int? = null, awayGoals: Int? = null) = Match(
    id = id, sport = Sport.HOCKEY, feed = "exempel", leagueSlug = "exempelserien", leagueName = "Exempelserien",
    startMs = startMs, state = state, statusText = "", title = "${home.name} – ${away.name}",
    competitors = listOf(
        Competitor(home, home = true, winner = homeGoals?.let { it > (awayGoals ?: 0) }, score = homeGoals?.let { Score("$it", it) }),
        Competitor(away, home = false, winner = awayGoals?.let { it > (homeGoals ?: 0) }, score = awayGoals?.let { Score("$it", it) }),
    ),
)

/** Lagsidan's rows for Nordlaget: upcoming, the next one (with a reminder), a result and the same result spoiler-free. */
@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "light", device = TV, uiMode = LIGHT, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun TeamMatchRowScreenshot() = Shot(width = 1100.mpx) {
    val sv = Locale.forLanguageTag("sv")
    val result = match("3", at(2026, 3, 6, 19), MatchState.POST, norr, ost, 4, 2)
    TeamMatchRow(match("1", at(2099, 1, 17, 19), MatchState.PRE, syd, norr), "norr", sv, isNext = false, hidden = false, reminded = false, onClick = {}, onHold = {})
    TeamMatchRow(match("2", at(2099, 1, 10, 19), MatchState.PRE, norr, syd), "norr", sv, isNext = true, hidden = false, reminded = true, onClick = {}, onHold = {})
    TeamMatchRow(result, "norr", sv, isNext = false, hidden = false, reminded = false, onClick = {}, onHold = {})
    TeamMatchRow(result, "norr", sv, isNext = false, hidden = true, reminded = false, onClick = {}, onHold = {})
}

private val league = Competition("exempelserien", FixtureSport.ICE_HOCKEY, "Exempelserien", scheduleAvailable = true)
private val homeTeam = FixtureTeam("norr", FixtureSport.ICE_HOCKEY, "Nordlaget")
private val awayTeam = FixtureTeam("syd", FixtureSport.ICE_HOCKEY, "Sydlaget")

private fun fixture(hour: Int, score: FixtureScore? = null) = SportFixture(
    id = "f$hour", competition = league, homeTeam = homeTeam, awayTeam = awayTeam,
    kickoff = Instant.ofEpochMilli(at(2026, 3, 6, hour, zone = Stockholm)),
    status = if (score != null) MatchStatus.RESULT_SNAPSHOT else MatchStatus.SCHEDULED, score = score,
)

/** Upcoming today, on now, ended, and ended spoiler-free; the followed team's card is the selected one. */
@PreviewTest
@Preview(name = "dark", device = TV, uiMode = DARK, locale = SV)
@Preview(name = "dark-font130", device = TV, uiMode = DARK, locale = SV, fontScale = LARGE_FONT)
@Composable
fun MatchScorecardScreenshot() = Shot(width = 1000.mpx) {
    val now = at(2026, 3, 6, 15, zone = Stockholm)
    val card = Modifier.fillMaxWidth()
    MatchScorecard(fixture(19), now, hideScores = false, favorite = true, broadcaster = "Kanal Exempel", onClick = {}, onWatch = null, modifier = card)
    MatchScorecard(fixture(14), now, hideScores = false, favorite = false, broadcaster = "Kanal Exempel", onClick = {}, onWatch = {}, modifier = card, onAir = true)
    MatchScorecard(fixture(11, FixtureScore(3, 2)), now, hideScores = false, favorite = false, broadcaster = null, onClick = {}, onWatch = null, modifier = card)
    MatchScorecard(fixture(11, FixtureScore(3, 2)), now, hideScores = true, favorite = false, broadcaster = "Kanal Exempel", onClick = {}, onWatch = null, modifier = card, probable = true)
}
