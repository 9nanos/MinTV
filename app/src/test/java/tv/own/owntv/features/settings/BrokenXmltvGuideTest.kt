package tv.own.owntv.features.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tv.own.owntv.core.parser.XmltvParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream

/**
 * Broken XMLTV must end as an empty guide, or the programmes read before the damage — never as a
 * crash. Runs Core's real streaming parser (KXmlParser behind the test copy of android.util.Xml) and
 * MinTV's semi-auto sync around it.
 */
class BrokenXmltvGuideTest {
    private data class Programme(val channel: String, val startMs: Long, val stopMs: Long, val title: String)
    private class Parsed(val channels: List<String>, val programmes: List<Programme>, val error: Throwable?)

    private suspend fun parse(bytes: ByteArray): Parsed {
        val channels = ArrayList<String>()
        val programmes = ArrayList<Programme>()
        val error = try {
            XmltvParser.parse(
                ByteArrayInputStream(bytes),
                onChannel = { id, _, _ -> channels += id },
                onProgramme = { ch, start, stop, title, _, _ -> programmes += Programme(ch, start, stop, title) },
            )
            null
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            e
        }
        return Parsed(channels, programmes, error)
    }

    private suspend fun parse(xml: String) = parse(xml.toByteArray(Charsets.UTF_8))

    /** Whatever the parser could not handle quietly must be an exception the callers already catch. */
    private fun assertHandled(parsed: Parsed) {
        val e = parsed.error ?: return
        assertTrue("unexpected ${e::class.java.name}: ${e.message}", e is IOException || e is org.xmlpull.v1.XmlPullParserException)
    }

    private fun guide(body: String) = """<?xml version="1.0" encoding="UTF-8"?><tv>$body</tv>"""

    private fun programme(channel: String = "svt1.se", start: String = "20261217120000 +0000", stop: String = "20261217130000 +0000", title: String = "Nyheter") =
        """<programme channel="$channel" start="$start" stop="$stop"><title>$title</title><desc>Text</desc></programme>"""

    private val noon = 1_797_508_800_000L // 2026-12-17T12:00:00Z
    private val hour = 3_600_000L

    private fun gzip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    @Test fun wellFormedGuideIsReadWhole() = runTest {
        val parsed = parse(guide("""<channel id="svt1.se"><display-name>SVT1</display-name></channel>""" + programme() +
            programme(start = "20261217130000 +0000", stop = "20261217140000 +0000", title = "Sport")))
        assertNull(parsed.error)
        assertEquals(listOf("svt1.se"), parsed.channels)
        assertEquals(listOf(Programme("svt1.se", noon, noon + hour, "Nyheter"), Programme("svt1.se", noon + hour, noon + 2 * hour, "Sport")), parsed.programmes)
    }

    @Test fun fileCutInsideProgrammeKeepsTheProgrammesBeforeTheCut() = runTest {
        val whole = guide(programme(title = "Hel") + programme(start = "20261217130000 +0000", stop = "20261217140000 +0000", title = "Avbruten"))
        val cut = whole.substring(0, whole.indexOf("Avbruten") + 3)
        val parsed = parse(cut)
        assertHandled(parsed)
        assertEquals("Hel", parsed.programmes.first().title)
        // Known Core behaviour: relaxed KXml reports end-of-document inside the open element, and the
        // parser hands on the half programme (valid times, title cut to "Avb"). Pinned so a change shows.
        assertEquals(listOf("Hel", "Avb"), parsed.programmes.map { it.title })
    }

    @Test fun fileCutInsideAnAttributeOrTagKeepsWhatCameBefore() = runTest {
        val whole = guide(programme(title = "Hel") + programme(title = "Nästa"))
        for (end in listOf(whole.lastIndexOf("start=") + 9, whole.lastIndexOf("<programme") + 4, whole.lastIndexOf("</title") + 3)) {
            val parsed = parse(whole.substring(0, end))
            assertHandled(parsed)
            assertEquals("cut at $end", "Hel", parsed.programmes.first().title)
            assertTrue("cut at $end", parsed.programmes.size <= 2)
        }
    }

    @Test fun invalidOrMissingTimesDropOnlyThatProgramme() = runTest {
        val parsed = parse(guide(
            programme(start = "", title = "TomStart") +
                """<programme channel="svt1.se" stop="20261217130000 +0000"><title>IngenStart</title></programme>""" +
                """<programme channel="svt1.se" start="20261217120000 +0000"><title>IngenStopp</title></programme>""" +
                programme(start = "igår", title = "Text") +
                programme(start = "2026121712", title = "Kort") +
                programme(start = "20261217120000 +0", title = "HalvZon") +
                programme(title = "Bra"),
        ))
        assertHandled(parsed)
        assertEquals(listOf("Bra"), parsed.programmes.map { it.title })
    }

    @Test fun unknownTimeZonesNeverCrashAndNeverInventTimes() = runTest {
        val parsed = parse(guide(
            programme(start = "20261217120000 CET", stop = "20261217130000 CET", title = "Namn") +
                programme(start = "20261217120000 +ZZZZ", stop = "20261217130000 +ZZZZ", title = "Skräp") +
                programme(start = "20261217120000 +9999", stop = "20261217130000 +9999", title = "Orimlig"),
        ))
        assertHandled(parsed)
        // A zone name is ignored (read as UTC, like the old SimpleDateFormat did); junk drops the programme.
        assertEquals(listOf("Namn", "Orimlig"), parsed.programmes.map { it.title })
        parsed.programmes.forEach { assertEquals(hour, it.stopMs - it.startMs) }
    }

    @Test fun missingChannelIdIsSkipped() = runTest {
        val parsed = parse(guide(
            """<channel><display-name>Utan id</display-name></channel><channel id=""/>""" +
                """<programme start="20261217120000 +0000" stop="20261217130000 +0000"><title>Ingen</title></programme>""" +
                programme(channel = "  ", title = "Blank") +
                programme(title = "Bra"),
        ))
        assertHandled(parsed)
        assertTrue(parsed.channels.isEmpty())
        assertEquals(listOf("Bra"), parsed.programmes.map { it.title })
    }

    @Test fun duplicatesDoNotCrashAndChannelsAreReportedOnce() = runTest {
        val parsed = parse(guide(
            """<channel id="svt1.se"/><channel id="SVT1.se "/><channel id="svt1.se"/>""" + programme() + programme(),
        ))
        assertHandled(parsed)
        assertEquals(listOf("svt1.se"), parsed.channels)
        // Identical programmes are passed on; the repository's (channel, start) key keeps one row.
        assertEquals(2, parsed.programmes.size)
    }

    @Test fun stopBeforeOrAtStartIsDropped() = runTest {
        val parsed = parse(guide(
            programme(start = "20261217130000 +0000", stop = "20261217120000 +0000", title = "Baklänges") +
                programme(start = "20261217120000 +0000", stop = "20261217120000 +0000", title = "Noll") +
                programme(title = "Bra"),
        ))
        assertEquals(listOf("Bra"), parsed.programmes.map { it.title })
    }

    @Test fun gzipCutMidStreamFailsAsReadErrorAfterKeepingEarlierProgrammes() = runTest {
        val body = buildString { repeat(400) { append(programme(title = "P$it")) } }
        val zipped = gzip(guide(body).toByteArray())
        val parsed = parse(zipped.copyOf(zipped.size / 2))
        // A cut stream is a read failure, not "end of guide": the repository keeps the rows and skips pruning.
        assertTrue("expected IOException, got ${parsed.error}", parsed.error is IOException)
        assertTrue(parsed.programmes.isNotEmpty())
        assertEquals(parsed.programmes.indices.map { "P$it" }, parsed.programmes.map { it.title })
    }

    @Test fun gzipHeaderOnlyIsHandled() = runTest {
        assertHandled(parse(gzip(ByteArray(0)).copyOf(2)))
        assertHandled(parse(gzip(ByteArray(0)).copyOf(10)))
    }

    @Test fun emptyResponseIsAnEmptyGuide() = runTest {
        for (body in listOf(ByteArray(0), byteArrayOf(' '.code.toByte()), "\n\n".toByteArray())) {
            val parsed = parse(body)
            assertHandled(parsed)
            assertTrue(parsed.programmes.isEmpty())
        }
    }

    @Test fun htmlErrorPageIsAnEmptyGuide() = runTest {
        val pages = listOf(
            """<!DOCTYPE html><html><head><title>502 Bad Gateway</title></head><body><h1>502</h1><br><p>nginx &copy; </body></html>""",
            """<html><body>Error 404 & not found<script>if (a < b) {}</script></body></html>""",
            """{"user_info":{"auth":0}}""",
            "Too many requests",
        )
        for (page in pages) {
            val parsed = parse(page)
            assertHandled(parsed)
            assertTrue(page, parsed.programmes.isEmpty())
        }
    }

    @Test fun wrongOrUnknownEncodingIsHandled() = runTest {
        val latin1 = guide(programme(title = "Måndag")).replace("UTF-8", "ISO-8859-1").toByteArray(Charsets.ISO_8859_1)
        assertEquals(listOf("Måndag"), parse(latin1).programmes.map { it.title })
        val mislabelled = guide(programme(title = "Måndag")).toByteArray(Charsets.ISO_8859_1) // says UTF-8, is Latin-1
        assertHandled(parse(mislabelled))
        assertHandled(parse(guide(programme()).replace("UTF-8", "x-no-such-charset").toByteArray()))
        assertHandled(parse(ByteArray(4096) { (it * 31 % 251).toByte() }))
    }

    @Test fun extremelyLongTitleIsKept() = runTest {
        val long = "A".repeat(1_000_000)
        val parsed = parse(guide(programme(title = long) + programme(start = "20261217130000 +0000", stop = "20261217140000 +0000")))
        assertHandled(parsed)
        assertEquals(2, parsed.programmes.size)
        assertEquals(long.length, parsed.programmes[0].title.length)
    }

    @Test fun malformedMarkupInsideAProgrammeSkipsOnlyThatOne() = runTest {
        val parsed = parse(guide(
            programme(title = "Före") +
                """<programme channel="svt1.se" start="20261217130000 +0000" stop="20261217140000 +0000"><title>A & B <i>kursiv</title></programme>""" +
                programme(start = "20261217140000 +0000", stop = "20261217150000 +0000", title = "Efter"),
        ))
        assertHandled(parsed)
        assertTrue(parsed.programmes.map { it.title }.containsAll(listOf("Före")))
    }

    // ---- MinTV's semi-auto sync around the parser ----

    private class Run {
        val states = ArrayList<EpgSyncUi>()
        val errors = HashMap<String, String?>()
        val synced = HashSet<String>()
    }

    /** Mirrors EpgRepository.refreshUrl: a partial guide is kept, nothing at all rethrows. */
    private suspend fun store(bytes: ByteArray, onCount: (Int) -> Unit): Int {
        val parsed = parse(bytes)
        onCount(parsed.programmes.size)
        if (parsed.error != null && parsed.programmes.isEmpty() && parsed.channels.isEmpty()) throw parsed.error
        return parsed.programmes.size
    }

    private suspend fun sync(feeds: Map<String, ByteArray>, register: suspend (String) -> String = { it }, markFailure: suspend (String, String?) -> Unit = { _, _ -> }): Run {
        val run = Run()
        syncGuideFeeds(
            guideUrls = { feeds.keys.toList() },
            register = register,
            download = { url, onCount -> store(feeds.getValue(url), onCount) },
            markSuccess = { url, _ -> run.synced += url },
            markFailure = { url, error -> run.errors[url] = error; markFailure(url, error) },
            now = { 1L },
            setState = { run.states += it },
        )
        return run
    }

    @Test fun brokenFeedsEndTheSyncInsteadOfCrashing() = runTest {
        val zipped = gzip(guide(buildString { repeat(200) { append(programme(title = "P$it")) } }).toByteArray())
        val run = sync(mapOf(
            "empty" to ByteArray(0),
            "html" to "<html><body>502</body></html>".toByteArray(),
            "charset" to guide(programme()).replace("UTF-8", "x-no-such-charset").toByteArray(),
            "cut-gzip" to zipped.copyOf(zipped.size / 2),
            "header-only-gzip" to zipped.copyOf(4),
        ))
        assertEquals(EpgSyncUi.Done, run.states.last())
        assertTrue(run.synced.containsAll(listOf("empty", "html", "cut-gzip")))
    }

    @Test fun onlyUnreadableFeedsReportFailure() = runTest {
        val run = sync(mapOf("header-only-gzip" to gzip(ByteArray(0)).copyOf(4)))
        assertTrue(run.states.last() is EpgSyncUi.Failed)
        assertTrue(run.errors.containsKey("header-only-gzip"))
    }

    @Test fun failuresAroundTheDownloadAreContained() = runTest {
        val good = guide(programme()).toByteArray()
        // Registering the feed fails for one; recording the error fails for another.
        val run = sync(
            mapOf("store-broken" to good, "bad" to ByteArray(0).let { gzip(it).copyOf(4) }, "good" to good),
            register = { if (it == "store-broken") throw IllegalStateException("DataStore") else it },
            markFailure = { _, _ -> throw IOException("disk full") },
        )
        assertEquals(EpgSyncUi.Done, run.states.last())
        assertEquals(setOf("good"), run.synced)

        val noUrls = Run()
        syncGuideFeeds<String>({ throw IllegalArgumentException("bad url-tvg") }, { it }, { _, _ -> 0 }, { _, _ -> }, { _, _ -> }, { 1L }) { noUrls.states += it }
        assertTrue(noUrls.states.single() is EpgSyncUi.Failed)
    }

    @Test fun cancellationStillPropagates() = runTest {
        try {
            syncGuideFeeds<String>({ listOf("a") }, { it }, { _, _ -> throw CancellationException() }, { _, _ -> }, { _, _ -> }, { 1L }) { }
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
    }
}
