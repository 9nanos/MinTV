package tv.own.owntv.features.home

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** B26b: TVmatchens sändningscache läses rad för rad; bara ett trasigt huvud kastar hela cachen. */
class BroadcastCacheReadTest {
    private fun assignment(home: String, date: String = "2026-12-20") = JSONObject().put("home", home).put("away", "Luleå")
        .put("date", date).put("faceoff", 1_000L).put("at", 2_000L).put("expires", 3_000L)
        .put("channels", JSONArray().put(JSONObject().put("name", "TV4 Hockey").put("linear", true)))

    private fun cache(assignments: JSONArray, index: JSONObject = JSONObject(), attempted: JSONObject = JSONObject()) =
        JSONObject().put("termsHash", TvmatchenHtml.reviewedTermsHash).put("robots", "User-agent: *")
            .put("robotsAt", 11L).put("termsAt", 12L).put("listingAt", 13L)
            .put("index", index).put("attempted", attempted).put("assignments", assignments)

    @Test fun `hel cache läses tillbaka`() {
        val state = BroadcastReadState()
        readBroadcastCache(cache(JSONArray().put(assignment("Färjestad")),
            JSONObject().put("2026-12-20", JSONArray().put("/match/farjestad-lulea-123")),
            JSONObject().put("Färjestad-Luleå", 99L)).toString(), state)
        assertEquals(listOf(11L, 12L, 13L), listOf(state.robotsAt, state.termsAt, state.listingAt))
        assertEquals("User-agent: *", state.robots)
        assertEquals(mapOf("2026-12-20" to listOf("/match/farjestad-lulea-123")), state.index)
        assertEquals(listOf("Färjestad"), state.assignments.map { it.fixture.home })
        assertEquals(LocalDate.of(2026, 12, 20), state.assignments.single().fixture.date)
        assertEquals(mapOf("Färjestad-Luleå" to 99L), state.attempted)
    }

    @Test fun `en trasig rad tappar bara sig själv och behåller stämplarna`() {
        val state = BroadcastReadState()
        val rows = JSONArray().put(assignment("Färjestad")).put(assignment("Frölunda", date = "inte ett datum"))
            .put(JSONObject().put("home", "Skellefteå")).put(assignment("Rögle"))
        val index = JSONObject().put("a", JSONArray().put("/match/ok-1")).put("b", JSONArray().put("https://elak.example/x"))
        val attempted = JSONObject().put("x", 5L).put("y", "inte ett tal")
        readBroadcastCache(cache(rows, index, attempted).toString(), state)
        assertEquals(listOf(11L, 12L, 13L), listOf(state.robotsAt, state.termsAt, state.listingAt))
        assertEquals(listOf("Färjestad", "Rögle"), state.assignments.map { it.fixture.home })
        assertEquals(mapOf("a" to listOf("/match/ok-1")), state.index)
        assertEquals(mapOf("x" to 5L), state.attempted)
    }

    @Test fun `trasigt huvud eller andra villkor ger tom cache`() {
        val other = cache(JSONArray().put(assignment("Färjestad"))).put("termsHash", "annat").toString()
        val noStamp = cache(JSONArray().put(assignment("Färjestad"))).apply { remove("robotsAt") }.toString()
        for (raw in listOf("", "{", "[]", other, noStamp)) {
            val state = BroadcastReadState()
            readBroadcastCache(raw, state)
            assertEquals(raw, 0L, state.robotsAt + state.termsAt + state.listingAt)
            assertTrue(raw, state.assignments.isEmpty() && state.index.isEmpty() && state.attempted.isEmpty())
        }
    }
}
