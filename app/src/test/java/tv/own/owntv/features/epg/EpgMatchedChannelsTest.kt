package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity

/** The guide's manually matched channels: added once, in order, never next to themselves. */
class EpgMatchedChannelsTest {

    private fun channel(id: Long, sourceId: Long = 7, remoteId: String? = "r$id", name: String = "Ch $id") =
        ChannelEntity(id = id, sourceId = sourceId, categoryId = null, name = name, streamUrl = "http://x/$id.ts", remoteId = remoteId)

    private fun run(
        listed: List<ChannelEntity>,
        matches: Map<String, String>,
        resolved: List<ChannelEntity>,
        names: Map<String, String> = emptyMap(),
        query: String = "",
    ) = withMatchedChannels(
        listed, listed.mapTo(HashSet()) { CustomizeKeys.channel(it) }, matches.keys.toList(), matches,
        resolved.groupBy { it.remoteId ?: it.name }, names, query,
    )

    @Test
    fun `a match stored under the old and the new playlist id adds the channel once`() {
        val listed = listOf(channel(1))
        val matched = channel(2)
        // "3:r2" from before the playlist was re-added (it was source 3), "7:r2" from after.
        val out = run(listed, mapOf("3:r2" to "old.epg", "7:r2" to "new.epg"), listOf(matched))
        assertEquals(listOf(1L, 2L), out.map { it.id })
        assertEquals("old.epg", out[1].epgChannelId)
    }

    @Test
    fun `a listed channel renamed without a provider id is not added again`() {
        // Listed under its Customize name, so its key no longer matches the stored one.
        val raw = channel(5, remoteId = null, name = "Kanal")
        val listed = listOf(raw.copy(name = "My Kanal"))
        val out = run(listed, mapOf("7:Kanal" to "k.epg"), listOf(raw))
        assertEquals(listOf(5L), out.map { it.id })
    }

    @Test
    fun `the ordinary case keeps the list and appends each missing match in order`() {
        val listed = listOf(channel(1), channel(2))
        val out = run(
            listed,
            linkedMapOf("7:r4" to "four", "7:r1" to "one", "7:r3" to "three"),
            listOf(channel(3), channel(4), channel(1)),
            names = mapOf("7:r3" to "Three"),
        )
        assertEquals(listOf(1L, 2L, 4L, 3L), out.map { it.id })
        assertEquals("Three", out.last().name)
    }

    @Test
    fun `a search keeps out matches whose name does not contain it`() {
        val out = run(emptyList(), mapOf("7:r3" to "three"), listOf(channel(3)), query = "zzz")
        assertEquals(emptyList<Long>(), out.map { it.id })
    }
}
