package tv.own.owntv.features.epg

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.core.parser.EpgDetails
import tv.own.owntv.core.parser.XmltvParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/**
 * Roadmap D11: what Core's XMLTV parser hands the guide from a well-formed feed — channel names and logos,
 * the channel filter, titles, synopses and the details line. Broken feeds are in `BrokenXmltvGuideTest`.
 * Runs the real streaming parser (KXmlParser behind the test copy of android.util.Xml).
 */
class XmltvParserReadsTest {
    private data class Channel(val id: String, val name: String?, val icon: String?)
    private data class Programme(val channel: String, val title: String, val desc: String?, val details: EpgDetails)
    private class Parsed(val channels: List<Channel>, val programmes: List<Programme>)

    private suspend fun parse(bytes: ByteArray, filter: Set<String>? = null): Parsed {
        val channels = ArrayList<Channel>()
        val programmes = ArrayList<Programme>()
        XmltvParser.parse(
            ByteArrayInputStream(bytes),
            onChannel = { id, name, icon -> channels += Channel(id, name, icon) },
            onProgramme = { ch, _, _, title, desc, details -> programmes += Programme(ch, title, desc, details) },
            channelFilter = filter,
        )
        return Parsed(channels, programmes)
    }

    private suspend fun parse(body: String, filter: Set<String>? = null) =
        parse("""<?xml version="1.0" encoding="UTF-8"?><tv>$body</tv>""".toByteArray(Charsets.UTF_8), filter)

    private fun programme(channel: String = "svt1.se", inner: String = "<title>Nyheter</title>") =
        """<programme channel="$channel" start="20261217120000 +0000" stop="20261217130000 +0000">$inner</programme>"""

    private suspend fun details(inner: String) = parse(programme(inner = "<title>T</title>$inner")).programmes.single().details

    @Test fun channelKeepsFirstDisplayNameAndOnlyAnHttpLogo() = runTest {
        val parsed = parse(
            """<channel id="svt1.se"><display-name> SVT1 </display-name><display-name>SVT 1 HD</display-name>""" +
                """<icon src=" https://logo.example/svt1.png "/></channel>""" +
                """<channel id="tv4.se"><display-name>  </display-name><icon src="/sdcard/tv4.png"/></channel>""" +
                """<channel id="kanal5.se"><icon src="HTTP://logo.example/k5.png"/></channel>""",
        )
        assertEquals(
            listOf(
                Channel("svt1.se", "SVT1", "https://logo.example/svt1.png"),
                Channel("tv4.se", null, null),
                Channel("kanal5.se", null, "HTTP://logo.example/k5.png"),
            ),
            parsed.channels,
        )
    }

    @Test fun channelIdsDifferingOnlyInCaseAreOneChannel() = runTest {
        val parsed = parse("""<channel id="SVT1.se"><display-name>A</display-name></channel><channel id=" svt1.SE "><display-name>B</display-name></channel>""")
        assertEquals(listOf(Channel("SVT1.se", "A", null)), parsed.channels)
    }

    @Test fun filterKeepsMatchingProgrammesIgnoringCaseAndSpacesButReportsEveryChannel() = runTest {
        val parsed = parse(
            """<channel id="svt1.se"/><channel id="tv4.se"/>""" + programme(" SVT1.se ") + programme("tv4.se") + programme("svt1.se"),
            filter = setOf(" svt1.SE"),
        )
        assertEquals(listOf("svt1.se", "tv4.se"), parsed.channels.map { it.id })
        // The id is handed on as the feed wrote it; the caller normalises it for storage.
        assertEquals(listOf(" SVT1.se ", "svt1.se"), parsed.programmes.map { it.channel })
    }

    @Test fun emptyFilterKeepsNoProgrammes() = runTest {
        assertEquals(emptyList<Programme>(), parse(programme(), filter = emptySet()).programmes)
    }

    @Test fun titleIsFirstNonBlankAndMissingTitleIsADash() = runTest {
        val parsed = parse(
            programme(inner = "<title> </title><title> Rapport </title><title>Aktuellt</title>") +
                programme(inner = "<desc>Bara text</desc>"),
        )
        assertEquals(listOf("Rapport", "—"), parsed.programmes.map { it.title })
    }

    @Test fun markupInsideTitleAndDescIsSkippedNotFatal() = runTest {
        val parsed = parse(programme(inner = "<title>Sport<b>extra</b>nytt</title><desc>Mål <i>och</i> highlights</desc>"))
        assertEquals("Sportnytt", parsed.programmes.single().title)
        assertEquals("Mål highlights", parsed.programmes.single().desc)
    }

    @Test fun descIsCleanedAndFirstOneWins() = runTest {
        val parsed = parse(
            programme(inner = """<title>T</title><desc>  England\r\nAt   29-9-2026  </desc><desc>Annan</desc>""") +
                programme(inner = "<title>T</title><desc>   </desc>"),
        )
        assertEquals(listOf("England\nAt 29-9-2026", null), parsed.programmes.map { it.desc })
    }

    @Test fun programmeWithOnlyTitleAndDescHasNoDetails() = runTest {
        assertSame(EpgDetails.NONE, details("<desc>D</desc>"))
    }

    @Test fun detailsLineIsReadFromTheFeed() = runTest {
        val d = details(
            """<category>Film</category><category> film </category><category>Drama</category><category>Familj</category><category>Komedi</category>""" +
                """<date>20231105</date><length units="hours">2</length>""" +
                """<rating system="FSK"><value>12</value></rating><episode-num system="onscreen">Avsnitt 3</episode-num>""",
        )
        assertEquals(listOf("Film", "Drama", "Familj"), d.categoryList)
        assertEquals(2023, d.year)
        assertEquals(120, d.lengthMin)
        assertEquals("FSK 12", d.rating)
        assertEquals("Avsnitt 3", d.episode)
    }

    @Test fun xmltvNsEpisodeWinsOverOnscreenWhicheverComesFirst() = runTest {
        val before = """<episode-num system="xmltv_ns">0.2.0/1</episode-num><episode-num system="onscreen">E3</episode-num>"""
        val after = """<episode-num system="onscreen">E3</episode-num><episode-num system="xmltv_ns">1.4.</episode-num>"""
        assertEquals("S1 E3", details(before).episode)
        assertEquals("S2 E5", details(after).episode)
        assertNull(details("""<episode-num system="dd_progid">EP0123.0004</episode-num>""").episode)
    }

    @Test fun starRatingIsNotTakenForTheAgeRating() = runTest {
        val d = details("""<star-rating><value>7/10</value></star-rating><rating system="MPAA"><value>PG-13</value></rating>""")
        assertEquals("PG-13", d.rating)
        assertNull(details("""<star-rating><value>3/5</value></star-rating>""").rating)
    }

    @Test fun firstAgeRatingWins() = runTest {
        assertEquals("FSK 6", details("""<rating system="FSK"><value>6</value></rating><rating system="FSK"><value>16</value></rating>""").rating)
    }

    @Test fun lengthUnitsAndImplausibleYearsFollowTheRules() = runTest {
        assertEquals(95, details("""<length units="minutes">95</length>""").lengthMin)
        assertEquals(2, details("""<length units="seconds">150</length>""").lengthMin)
        assertNull(details("""<length units="seconds">30</length>""").lengthMin)
        assertNull(details("<date>0042</date>").year)
    }

    @Test fun gzippedGuideIsDetectedAndReadWhole() = runTest {
        val xml = """<?xml version="1.0" encoding="UTF-8"?><tv><channel id="svt1.se"><display-name>SVT1</display-name></channel>${programme()}</tv>"""
        val gz = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(xml.toByteArray(Charsets.UTF_8)) } }.toByteArray()
        val parsed = parse(gz)
        assertEquals(listOf(Channel("svt1.se", "SVT1", null)), parsed.channels)
        assertEquals(listOf("Nyheter"), parsed.programmes.map { it.title })
    }
}
