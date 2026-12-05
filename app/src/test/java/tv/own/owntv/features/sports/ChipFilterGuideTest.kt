package tv.own.owntv.features.sports

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.core.sports.GuideSport
import tv.own.owntv.core.sports.GuideSportItem
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.model.Sport

/** "Sport on your channels now" obeys the same chips as the matches. */
class ChipFilterGuideTest {
    private fun item(sport: GuideSport, title: String) = GuideSportItem(sport, title, 0L, 1L, emptyList())
    private val config = SportsConfig(teams = listOf(FollowedTeam(Sport.SOCCER, "359", "Arsenal")))
    private val shown = listOf(
        item(GuideSport.AMERICAN_FOOTBALL, "College Football: Big 12 Championship"),
        item(GuideSport.FOOTBALL, "Champions League Magazine"),
        item(GuideSport.FOOTBALL, "Premier League: Arsenal - Chelsea"),
        item(GuideSport.GOLF, "Golf: Hero World Challenge"),
    )

    private fun titles(chips: Set<HubChip>) = shown.filter(ChipFilter(config, chips, emptySet())::passes).map { it.title }

    @Test fun noChipShowsEverything() = assertEquals(shown.map { it.title }, titles(emptySet()))

    @Test fun myTeamsShowsOnlyTitlesNamingAFollowedTeam() =
        assertEquals(listOf("Premier League: Arsenal - Chelsea"), titles(setOf(HubChip.MyTeams)))

    @Test fun myTeamsWithNoFollowedTeamOnShowsNothing() =
        assertEquals(emptyList<String>(), shown.filter(ChipFilter(SportsConfig(), setOf(HubChip.MyTeams), emptySet())::passes))

    @Test fun aSportChipKeepsThatSportsProgrammes() =
        assertEquals(listOf("Golf: Hero World Challenge"), titles(setOf(HubChip.One(Sport.GOLF))))

    @Test fun soccerMeansTheGuidesFootballNotAmericanFootball() =
        assertEquals(listOf("Champions League Magazine", "Premier League: Arsenal - Chelsea"), titles(setOf(HubChip.One(Sport.SOCCER))))
}
