package tv.own.owntv.features.live

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** D10: kanalvalen per profil (ordning, dolda, UHD, föredragen källa) överlever och faller tillbaka säkert. */
class SwedishChoicesCodecTest {
    private val owner = 1_700_000_000_000L

    @Test fun `sparade val läses tillbaka oförändrade`() {
        val choices = SwedishChoices(showUhd = true, showVariants = true, order = listOf("svt1", "tv4", "svt2"),
            hidden = setOf("kanal5"), preferred = mapOf("svt1" to "3:abc", "tv4" to "1:xyz"))
        assertEquals(choices, decodeSwedishChoices(encodeSwedishChoices(owner, choices), owner))
        assertEquals(SwedishChoices(), decodeSwedishChoices(encodeSwedishChoices(owner, SwedishChoices()), owner))
    }

    @Test fun `saknad eller trasig data ger standardval`() {
        for (raw in listOf(null, "", "{", "null", "[1,2]", "{\"owner\":\"inte ett tal\"}", "{\"uhd\":true}")) {
            assertEquals(raw.toString(), SwedishChoices(), decodeSwedishChoices(raw, owner))
        }
    }

    @Test fun `en annan ägares data används inte`() {
        val raw = encodeSwedishChoices(owner + 1, SwedishChoices(showUhd = true, hidden = setOf("svt1")))
        assertEquals(SwedishChoices(), decodeSwedishChoices(raw, owner))
    }

    @Test fun `för stor data ger standardval`() {
        val raw = encodeSwedishChoices(owner, SwedishChoices(order = List(5_000) { "kanal-nummer-$it" }))
        assert(raw.length > 65_536)
        assertEquals(SwedishChoices(), decodeSwedishChoices(raw, owner))
    }

    @Test fun `listorna kapas vid 4096 poster`() {
        val raw = JSONObject().put("owner", owner).put("order", JSONArray(List(4_100) { "$it" })).toString()
        assertEquals(4096, decodeSwedishChoices(raw, owner).order.size)
    }

    @Test fun `fel typ i ett fält ger standardval i stället för krasch`() {
        val raw = JSONObject().put("owner", owner).put("preferred", JSONObject().put("svt1", JSONObject())).toString()
        assertEquals(SwedishChoices(), decodeSwedishChoices(raw, owner))
        val broken = JSONObject().put("owner", owner).put("order", "inte en lista").put("uhd", true).toString()
        assertEquals(SwedishChoices(showUhd = true), decodeSwedishChoices(broken, owner))
    }

    @Test fun `en trasig post tömmer inte resten av valen`() {
        // B26: förut tömde en enda null-post hela profilens ordning, dolda kanaler och källval.
        val raw = """{"owner":$owner,"uhd":true,"order":["svt1",null,"tv4",7,""],"hidden":[null,"kanal5"],""" +
            """"preferred":{"svt1":"3:abc","tv4":null,"svt2":{"x":1}}}"""
        assertEquals(SwedishChoices(showUhd = true, order = listOf("svt1", "tv4"), hidden = setOf("kanal5"),
            preferred = mapOf("svt1" to "3:abc")), decodeSwedishChoices(raw, owner))
    }
}
