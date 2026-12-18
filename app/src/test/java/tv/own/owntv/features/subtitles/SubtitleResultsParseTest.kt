package tv.own.owntv.features.subtitles

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** OpenSubtitles' answer as the result list: one row per file, in the answer's order. */
class SubtitleResultsParseTest {

    private fun entry(fileId: Long, release: String) =
        """{"attributes":{"language":"sv","release":"$release","files":[{"file_id":$fileId}]}}"""

    @Test
    fun `a file listed twice is shown once, at its first place`() {
        val json = JSONObject("""{"data":[${entry(11, "A")},${entry(22, "B")},${entry(11, "A again")},${entry(33, "C")}]}""")
        val out = parseSubtitleResults(json)
        assertEquals(listOf(11L, 22L, 33L), out.map { it.fileId })
        assertEquals("A", out.first().releaseName)
    }

    @Test
    fun `entries without a file are skipped`() {
        val json = JSONObject("""{"data":[{"attributes":{"files":[]}},${entry(5, "X")}]}""")
        assertEquals(listOf(5L), parseSubtitleResults(json).map { it.fileId })
    }
}
