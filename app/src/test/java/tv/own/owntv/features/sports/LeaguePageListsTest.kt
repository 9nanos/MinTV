package tv.own.owntv.features.sports

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import java.time.Instant
import java.time.ZoneId

/** A league page's Fixtures, its rounds, "This matchday" beside the table, and which tab is open. */
class LeaguePageListsTest {
    private val stockholm = ZoneId.of("Europe/Stockholm")
    private val day = 86_400_000L
    private val now = Instant.parse("2026-11-04T12:00:00Z").toEpochMilli()

    private fun m(id: String, at: Long, state: MatchState = MatchState.PRE) = Match(
        id = id, sport = Sport.HOCKEY, feed = League.keyOf(Sport.HOCKEY, "shl"), leagueSlug = "shl",
        leagueName = "SHL", startMs = at, state = state, statusText = "", title = "",
    )

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test fun postponedAndCancelledGoAfterTheComingGames() {
        val postponed = m("p", now - 30 * day, MatchState.POSTPONED)
        val cancelled = m("c", now - 10 * day, MatchState.CANCELLED)
        val next = m("n", now + day)
        val later = m("l", now + 5 * day)
        val played = m("x", now - day, MatchState.POST)
        assertEquals(listOf("n", "l", "p", "c"), fixtureOrder(listOf(later, postponed, played, next, cancelled)).map { it.id })
    }

    @Test fun thisMatchdayIsNotStartedByAPostponedGameWeeksAgo() {
        val fixtures = fixtureOrder(
            listOf(
                m("p", now - 30 * day, MatchState.POSTPONED),
                m("a", now + 2 * day),
                m("b", now + 3 * day),
                m("c", now + 9 * day),
            ),
        )
        assertEquals(listOf("a", "b"), matchdayOf(emptyList(), fixtures, now).map { it.id })
    }

    @Test fun thisMatchdayIsNotStartedByAGameStillListedAsComingDaysAfterItsKickOff() {
        val fixtures = fixtureOrder(listOf(m("stale", now - 3 * day), m("a", now + 2 * day), m("b", now + 4 * day)))
        assertEquals(listOf("a", "b"), matchdayOf(emptyList(), fixtures, now).map { it.id })
    }

    @Test fun thisMatchdayKeepsALiveGameAndTheBoardWins() {
        val live = m("live", now - 2 * 3_600_000L * 10, MatchState.IN)
        assertEquals(listOf("live"), matchdayOf(emptyList(), fixtureOrder(listOf(live, m("a", now + 6 * day))), now).map { it.id })
        val board = listOf(m("today", now + 3_600_000L))
        assertEquals(board, matchdayOf(board, listOf(m("a", now + day)), now))
    }

    @Test fun thisMatchdayIsEmptyWhenNothingIsToCome() =
        assertEquals(emptyList<Match>(), matchdayOf(emptyList(), listOf(m("p", now - day, MatchState.POSTPONED)), now))

    @Test fun aPostponedGameOnAComingMatchdayIsItsOwnRound() {
        val sat = at("2026-11-07T14:00:00Z")
        val list = fixtureOrder(listOf(m("a", sat), m("b", sat + 3_600_000L), m("p", sat, MatchState.POSTPONED)))
        assertEquals(listOf(listOf("a", "b"), listOf("p")), roundsOf(list, stockholm).map { r -> r.map { it.id } })
    }

    @Test fun roundsFollowStockholmDaysAcrossTheEndOfSummerTime() {
        // Sat 24 Oct 14:00, then 00:30 on Monday 26 Oct in Stockholm (still Sunday 25 Oct in UTC): a day apart, two rounds.
        val list = listOf(m("sat", at("2026-10-24T12:00:00Z")), m("mon", at("2026-10-25T23:30:00Z")))
        assertEquals(2, roundsOf(list, stockholm).size)
        assertEquals(1, roundsOf(list, ZoneId.of("UTC")).size)
    }

    @Test fun resultsLatestFirstStayInRounds() {
        val list = listOf(m("c", at("2026-11-02T18:00:00Z"), MatchState.POST), m("b", at("2026-11-01T18:00:00Z"), MatchState.POST), m("a", at("2026-10-28T18:00:00Z"), MatchState.POST))
        assertEquals(listOf(listOf("c", "b"), listOf("a")), roundsOf(list, stockholm).map { r -> r.map { it.id } })
    }

    @Test fun aNewLeagueOpensOnItsFirstTabAtOnce() {
        assertEquals(0, leaguePaneIndex("hockey/shl", tabOf = "soccer/eng.1", index = 2))
        assertEquals(2, leaguePaneIndex("soccer/eng.1", tabOf = "soccer/eng.1", index = 2))
        assertEquals(1, leaguePaneIndex(null, tabOf = "soccer/eng.1", index = 1))
    }
}
