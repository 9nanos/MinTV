package tv.own.owntv.features.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.model.Competitor
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.core.sports.model.Team

/** The hub's sport / league / My teams chips over matches, and which sides get a team page. */
class ChipFilterMatchTest {
    private val epl = League.keyOf(Sport.SOCCER, "eng.1")
    private val mls = League.keyOf(Sport.SOCCER, "usa.1")
    private val nhl = League.keyOf(Sport.HOCKEY, "nhl")
    private val config = SportsConfig(
        leagues = listOf(epl, mls, nhl),
        teams = listOf(FollowedTeam(Sport.HOCKEY, "21", "Toronto Maple Leafs")),
    )

    private fun match(sport: Sport, slug: String, vararg teams: Team) = Match(
        id = "m-$slug-${teams.joinToString { it.id }}", sport = sport, feed = League.keyOf(sport, slug), leagueSlug = slug,
        leagueName = slug, startMs = 0L, state = MatchState.PRE, statusText = "", title = "",
        competitors = teams.mapIndexed { i, t -> Competitor(t, home = i == 0, winner = null, score = null) },
    )

    private val arsenal = match(Sport.SOCCER, "eng.1", Team("359", "Arsenal"), Team("363", "Chelsea"))
    private val mlsGame = match(Sport.SOCCER, "usa.1", Team("1", "LA Galaxy"), Team("2", "Inter Miami"))
    private val leafs = match(Sport.HOCKEY, "nhl", Team("21", "Toronto Maple Leafs"), Team("1", "Boston Bruins"))
    private val otherNhl = match(Sport.HOCKEY, "nhl", Team("3", "Calgary Flames"), Team("4", "Edmonton Oilers"))
    private val all = listOf(arsenal, mlsGame, leafs, otherNhl)

    private fun shown(chips: Set<HubChip>, leagues: Set<String> = emptySet()) =
        all.filter(ChipFilter(config, chips, leagues)::passes)

    @Test fun noChipShowsEveryMatch() = assertEquals(all, shown(emptySet()))

    @Test fun aSportChipKeepsEveryLeagueOfThatSport() =
        assertEquals(listOf(arsenal, mlsGame), shown(setOf(HubChip.One(Sport.SOCCER))))

    @Test fun aLeagueChipNarrowsItsSport() =
        assertEquals(listOf(arsenal), shown(setOf(HubChip.One(Sport.SOCCER)), setOf(epl)))

    @Test fun aLeagueChipOfAnotherSportDoesNotHideThisSport() =
        // NHL chosen as league, soccer chosen as sport with no league of its own: soccer stays whole.
        assertEquals(listOf(arsenal, mlsGame, leafs, otherNhl), shown(setOf(HubChip.One(Sport.SOCCER), HubChip.One(Sport.HOCKEY)), setOf(nhl)))

    @Test fun aRememberedLeagueNoLongerFollowedFiltersNothing() =
        assertEquals(listOf(arsenal, mlsGame), shown(setOf(HubChip.One(Sport.SOCCER)), setOf(League.keyOf(Sport.SOCCER, "esp.1"))))

    @Test fun myTeamsAloneShowsOnlyFollowedTeamsMatches() =
        assertEquals(listOf(leafs), shown(setOf(HubChip.MyTeams)))

    @Test fun myTeamsAddsToASportChip() =
        assertEquals(listOf(arsenal, mlsGame, leafs), shown(setOf(HubChip.One(Sport.SOCCER), HubChip.MyTeams)))

    @Test fun oneSportOnlyWhenExactlyOneIsChosen() {
        assertEquals(Sport.SOCCER, ChipFilter(config, setOf(HubChip.One(Sport.SOCCER), HubChip.MyTeams), emptySet()).oneSport)
        assertNull(ChipFilter(config, setOf(HubChip.One(Sport.SOCCER), HubChip.One(Sport.HOCKEY)), emptySet()).oneSport)
        assertNull(ChipFilter(config, emptySet(), emptySet()).oneSport)
    }

    @Test fun leagueKeysFollowTheChips() {
        assertEquals(setOf(epl, mls, nhl), ChipFilter(config, emptySet(), emptySet()).leagueKeys.toSet())
        assertEquals(listOf(epl), ChipFilter(config, setOf(HubChip.One(Sport.SOCCER)), setOf(epl)).leagueKeys)
        // My teams brings in the leagues of the followed teams' sport.
        assertEquals(listOf(nhl), ChipFilter(config, setOf(HubChip.MyTeams), emptySet()).leagueKeys)
    }

    @Test fun everySportExceptAussieRulesAndLacrosseHasAGuideSport() {
        for (sport in Sport.entries) {
            val guide = guideSportOf(sport)
            if (sport == Sport.AUSSIE_RULES || sport == Sport.LACROSSE) assertNull(sport.name, guide) else assertNotNull(sport.name, guide)
        }
        assertEquals(GuideSport.FOOTBALL, guideSportOf(Sport.SOCCER))
        assertEquals(GuideSport.AMERICAN_FOOTBALL, guideSportOf(Sport.FOOTBALL))
    }

    @Test fun teamPagesExistOnlyForRealTeamsInTeamSports() {
        val nhlLeague = SportsCatalog.league(nhl)!!
        assertNotNull(teamRefOf(nhlLeague, Team("21", "Toronto Maple Leafs")))
        assertNull(teamRefOf(nhlLeague, Team("", "TBD")))
        assertNull(teamRefOf(nhlLeague, Team("9", "Someone", isAthlete = true)))
        assertFalse(hasTeamPages(Sport.TENNIS))
        assertTrue(hasTeamPages(Sport.SOCCER))
        assertNull(teamRefOf(match(Sport.TENNIS, "atp", Team("7", "Player")), Team("7", "Player")))
    }

    @Test fun aMatchFindsItsLeaguesTeamPage() {
        val ref = teamRefOf(arsenal, Team("359", "Arsenal"))
        assertEquals(epl, ref?.league?.key)
    }
}
