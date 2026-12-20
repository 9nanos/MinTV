package tv.own.owntv.features.home

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.features.sporthub.HubProvider

class SportPreferencesCodecTest {
    private val value = SportPreferences(listOf(SportsCatalog.farjestadId, "hockey:karlskoga", "football:degerfors-if"), false, true)
    @Test fun orderedTeamsAndOptionsRoundTripWithoutCredentials() {
        val json = SportPreferencesCodec.encode(value)
        assertEquals(value, SportPreferencesCodec.decode(json))
        assertFalse(json.contains("password"))
        assertFalse(json.contains("url"))
    }
    @Test fun watchingTheTeamRoundTripsAndOlderSelectionsStayOff() {
        val on = value.copy(remindGames = true)
        assertEquals(on, SportPreferencesCodec.decode(SportPreferencesCodec.encode(on)))
        assertFalse(SportPreferencesCodec.decode("{\"teams\":[\"${SportsCatalog.farjestadId}\"]}").remindGames)
    }
    @Test fun profileLifetimePreventsReusedDatabaseIdInheritingOldSelection() {
        val saved = SportPreferencesCodec.bound(value, 100L)
        assertEquals(value, SportPreferencesCodec.forOwner(saved, 100L))
        assertEquals(SportPreferences(), SportPreferencesCodec.forOwner(saved, 101L))
        assertEquals(SportPreferences(), SportPreferencesCodec.forOwner(null, 100L))
    }
    @Test fun malformedOversizedOrUnsupportedTeamIdsFailClosed() {
        for (invalid in listOf(null, "{}", "broken", "x".repeat(32_769), "{\"teams\":[\"../../secret\"]}", "{\"teams\":[\"shl:fbk\"]}"))
            assertEquals(SportPreferences(), SportPreferencesCodec.decode(invalid))
    }
    @Test fun duplicateIdsCollapseWithoutChangingPrimary() {
        assertEquals(value, SportPreferencesCodec.decode(SportPreferencesCodec.encode(value.copy(teamIds = value.teamIds + value.teamIds))))
    }
    @Test fun unknownValidClubIdSurvivesCatalogAndLeagueChanges() {
        val future = SportPreferences(listOf("hockey:new-club"))
        assertEquals(future, SportPreferencesCodec.decode(SportPreferencesCodec.encode(future)))
    }
    @Test fun oneUnreadableEntryDoesNotEraseTheRest() {
        // B26: a team id, hub team or provider this version does not know is skipped on its own.
        val json = """{"teams":["${SportsCatalog.farjestadId}","basket:new-sport","hockey:new-club"],
            "hubTeams":[{"id":"x"},{"id":"football:openliga:123","name":"Hammarby","league":"allsvenskan","sport":"FOOTBALL"}],
            "hubProviders":["RETIRED","OPENLIGA"]}"""
        val decoded = SportPreferencesCodec.decode(json)
        assertEquals(listOf(SportsCatalog.farjestadId, "hockey:new-club"), decoded.teamIds)
        assertEquals(listOf("football:openliga:123"), decoded.hubTeams.map { it.id })
        assertEquals(setOf(HubProvider.OPENLIGA), decoded.hubProviders)
    }
}
