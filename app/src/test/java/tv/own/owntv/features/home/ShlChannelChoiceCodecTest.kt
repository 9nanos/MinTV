package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** D10: SHL-kanalvalen per profil och match sparas lokalt och läses tillbaka försiktigt. */
class ShlChannelChoiceCodecTest {
    private fun choice(profile: Long = 1, fixture: String = "shl|fbk|lhc|2026-12-20|1", channel: Long = 10, expires: Long = 5_000) =
        FixtureChannelChoice(profile, fixture, channel, 2, "TV4 Hockey", expires)

    @Test fun `choices survive a round trip`() {
        val values = listOf(choice(), choice(profile = 2, channel = 11), choice(fixture = "shl|a|b|2026-12-21|2", expires = 9_000))
        assertEquals(values, ShlChannelChoiceCodec.decode(ShlChannelChoiceCodec.encode(values)))
    }

    @Test fun `broken or oversized data is an empty list`() {
        val tooMany = ShlChannelChoiceCodec.encode((1..17L).map { choice(channel = it) })
        for (raw in listOf(null, "", "  ", "{", "{}", "null", "[1,", "[\"" + "x".repeat(12_001) + "\"]", tooMany)) {
            assertTrue(raw?.take(20), ShlChannelChoiceCodec.decode(raw).isEmpty())
        }
    }

    @Test fun `one bad row no longer wipes the other choices`() {
        val raw = """[
            {"profile":1,"fixture":"f1","channel":10,"source":2,"name":"TV4 Hockey","expires":5000},
            {"profile":1,"fixture":"f2","channel":10,"source":2,"expires":5000},
            {"profile":1,"fixture":"  ","channel":10,"source":2,"name":"x","expires":5000},
            "inte ett objekt",
            {"profile":"ett","fixture":"f3","channel":10,"source":2,"name":"x","expires":5000},
            {"profile":2,"fixture":"f4","channel":12,"source":3,"name":"TV4 Sport Live 1","expires":6000}
        ]"""
        assertEquals(listOf("f1", "f4"), ShlChannelChoiceCodec.decode(raw).map { it.fixture })
    }

    @Test fun `saving replaces the same match for the same profile and drops expired ones`() {
        val old = listOf(choice(channel = 10), choice(profile = 2, channel = 20), choice(fixture = "gammal", expires = 900))
        val saved = ShlChannelChoiceCodec.upsert(old, choice(channel = 30), now = 1_000)
        assertEquals(listOf(20L, 30L), saved.map { it.channelId })
    }

    @Test fun `at most sixteen choices are kept, the newest last`() {
        var values = emptyList<FixtureChannelChoice>()
        for (i in 1..20L) values = ShlChannelChoiceCodec.upsert(values, choice(fixture = "f$i", channel = i), now = 0)
        assertEquals(ShlChannelChoiceCodec.MAX_CHOICES, values.size)
        assertEquals((5..20L).toList(), values.map { it.channelId })
        assertEquals(values, ShlChannelChoiceCodec.decode(ShlChannelChoiceCodec.encode(values)))
    }

    @Test fun `find respects profile, match and expiry`() {
        val values = listOf(choice(profile = 1, channel = 10), choice(profile = 2, channel = 20))
        assertEquals(20L, ShlChannelChoiceCodec.find(values, 2, choice().fixture, now = 1_000)?.channelId)
        assertNull(ShlChannelChoiceCodec.find(values, 3, choice().fixture, now = 1_000))
        assertNull(ShlChannelChoiceCodec.find(values, 1, "annan", now = 1_000))
        assertNull(ShlChannelChoiceCodec.find(values, 1, choice().fixture, now = 5_000))
    }

    @Test fun `clearing removes only that profile's choice for the match`() {
        val values = listOf(choice(profile = 1), choice(profile = 2), choice(profile = 1, fixture = "annan"))
        val left = ShlChannelChoiceCodec.remove(values, 1, choice().fixture)
        assertEquals(listOf(2L to choice().fixture, 1L to "annan"), left.map { it.profileId to it.fixture })
    }
}
