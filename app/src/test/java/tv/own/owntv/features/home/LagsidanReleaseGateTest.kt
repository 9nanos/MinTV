package tv.own.owntv.features.home

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Releasegrind för Sport › Mina lag på TV (roadmap D7): Färjestads matchkväll ur en XMLTV-fixtur
 * (`lagsidan-epg/farjestad-matchkvall.xml`), läst vid tre tidpunkter — före, under och efter
 * matchen. Sökningen beter sig som Room-frågan `searchTitlesAscii` (LIKE, ASCII-skiftlägesokänslig,
 * `_` = ett tecken) så att samma stammar som på tv:n prövas.
 */
class LagsidanReleaseGateTest {
    private val fbk = GuideTeam.swedish(SportsCatalog.team(SportsCatalog.farjestadId)!!)
    private val xmltvTime = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")

    private data class Guide(val programmes: List<EpgProgrammeEntity>, val channels: Map<String, List<ChannelEntity>>)

    private val guide: Guide by lazy {
        val stream = javaClass.classLoader!!.getResourceAsStream("lagsidan-epg/farjestad-matchkvall.xml")!!
        val doc = stream.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val channelNodes = doc.getElementsByTagName("channel")
        val channels = (0 until channelNodes.length).map { channelNodes.item(it) as Element }.mapIndexed { i, el ->
            val id = el.getAttribute("id")
            val name = el.getElementsByTagName("display-name").item(0).textContent
            id to listOf(ChannelEntity(id = i + 1L, sourceId = 1, name = name, streamUrl = "stream-$i"))
        }.toMap()
        val nodes = doc.getElementsByTagName("programme")
        val programmes = (0 until nodes.length).map { nodes.item(it) as Element }.mapIndexed { i, el ->
            fun text(tag: String) = el.getElementsByTagName(tag).item(0)?.textContent
            EpgProgrammeEntity(
                id = i + 1L, sourceId = 1, epgChannelId = el.getAttribute("channel"),
                startMs = OffsetDateTime.parse(el.getAttribute("start"), xmltvTime).toInstant().toEpochMilli(),
                stopMs = OffsetDateTime.parse(el.getAttribute("stop"), xmltvTime).toInstant().toEpochMilli(),
                title = text("title")!!, description = text("desc"),
            )
        }
        Guide(programmes, channels)
    }

    /** SQLite `LIKE '%q%'`: ASCII folded, `_` matches any one character. */
    private fun like(title: String, q: String): Boolean {
        val t = title.lowercase()
        return (0..t.length - q.length).any { s -> q.indices.all { j -> q[j] == '_' || q[j] == t[s + j] } }
    }

    private fun reader(now: Long) = TeamOnChannels(
        search = { q, from, to ->
            guide.programmes.filter { it.startMs > from - 86_400_000L && it.startMs < to && it.stopMs > from && like(it.title, q) }
                .sortedBy { it.startMs }
        },
        channels = { keys -> guide.channels.filterKeys { it in keys } },
        now = { now },
        // Som Sport-flikens kanallista (LiveViewModel.homeSportsChannels): kanaler vars namn har ett sportord.
        sportsGuide = { from, to ->
            guide.programmes.filter { p ->
                p.stopMs > from && p.startMs < to &&
                    guide.channels[p.epgChannelId].orEmpty().any { c -> SPORT_TAB_WORDS.any { it in c.name.lowercase() } }
            }
        },
    )

    private companion object {
        val SPORT_TAB_WORDS = listOf("sport", "hockey", "shl", "eurosport", "viaplay", "c more")
    }

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(Stockholm).toInstant().toEpochMilli()

    private fun read(now: Long) = runBlocking { reader(now).read(listOf(fbk)) }

    @Test fun `1 - på matchdagens förmiddag syns kvällens match som ett kort med båda kanalerna`() {
        val now = at(22, 11)
        val games = read(now)
        val tonight = games.first()
        assertEquals(at(22, 18, 55), tonight.startMs)
        assertFalse(tonight.replay)
        assertFalse(tonight.live(now))
        assertEquals(setOf("TV4 Hockey HD", "TV4 Sport Live 2 HD"), tonight.channels.map { it.name }.toSet())
        // Förmatch, J20, sammandrag, dokumentär och Leksand – AIK är inga Färjestadsmatcher.
        val titles = games.joinToString { it.title }
        listOf("Förmatch", "J20", "Sammandrag", "dokumentär", "Leksand").forEach { assertFalse(titles, it in titles) }
        // Reprisen kommer efter den riktiga matchen och är märkt.
        val replay = games.single { it.startMs == at(22, 23, 30) }
        assertTrue(replay.replay)
        assertTrue(games.indexOf(replay) > games.indexOf(tonight))
        // Lördagens "Hockeylördag" (lagen bara i beskrivningen) syns trots att andra matcher har lagnamnet
        // i titeln (roadmap C10), som en riktig match i tidsordning före reprisen.
        val saturday = games.single { it.startMs == at(26, 15) }
        assertEquals("Hockeylördag: Skellefteå AIK – Färjestad BK", saturday.title)
        assertFalse(saturday.replay)
        assertTrue(games.indexOf(saturday) > games.indexOf(tonight))
        assertTrue(games.indexOf(saturday) < games.indexOf(replay))
    }

    @Test fun `2 - under matchen är kortet live och OK spelar i stället för att påminna`() {
        val now = at(22, 20, 30)
        val live = read(now).first()
        assertEquals(at(22, 18, 55), live.startMs)
        assertTrue(live.live(now))
        assertFalse(live.okReminds(now))
    }

    @Test fun `3 - efter matchen är den borta och bara reprisen kvar, märkt som repris`() {
        val games = read(at(22, 22, 0))
        // Kvar: lördagens match (riktig match först) och kvällens repris.
        assertEquals(listOf(at(26, 15), at(22, 23, 30)), games.map { it.startMs })
        val replay = games.last()
        assertTrue(replay.replay)
        assertFalse(games.first().replay)
        assertEquals(listOf("Sportkanalen"), replay.channels.map { it.name })
    }

    @Test fun `4 - dagen efter visar raden nästa match, som bara beskrivningen namnger`() {
        val games = read(at(23, 9))
        assertEquals(listOf(at(26, 15)), games.map { it.startMs })
        assertEquals("Hockeylördag: Skellefteå AIK – Färjestad BK", games.single().title)
        assertEquals(listOf("TV4 Hockey HD"), games.single().channels.map { it.name })
    }

    @Test fun `5 - efter sista matchen i guiden är raden tom och minns Hockeylördag som senaste match`() {
        val reader = reader(at(26, 19))
        assertTrue(runBlocking { reader.read(listOf(fbk)) }.isEmpty())
        // "Senaste match" minns även en match som bara beskrivningen namnger (roadmap C10).
        assertEquals("Hockeylördag: Skellefteå AIK – Färjestad BK", reader.lastGame?.title)
    }
}
