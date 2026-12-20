package tv.own.owntv.features.home

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

internal data class FixtureChannelChoice(val profileId: Long, val fixture: String, val channelId: Long,
    val sourceId: Long, val name: String, val expiresAt: Long) {
    fun usable(profile: Long, game: BroadcastFixture, now: Long, id: Long, source: Long, channelName: String): Boolean =
        profile == profileId && fixture == fixtureKey(game) && now < expiresAt && channelId == id && sourceId == source && name == channelName
}

/**
 * Sparformatet för SHL-kanalvalen (D10). Rena funktioner så att det kan testas utan Android:
 * trasig eller för stor text ger en tom lista, enskilda trasiga rader hoppas över.
 */
internal object ShlChannelChoiceCodec {
    const val MAX_CHOICES = 16
    private const val MAX_TEXT = 12_000

    fun decode(text: String?): List<FixtureChannelChoice> {
        if (text.isNullOrBlank() || text.length > MAX_TEXT) return emptyList()
        val rows = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        if (rows.length() > MAX_CHOICES) return emptyList()
        return (0 until rows.length()).mapNotNull { i -> runCatching {
            rows.getJSONObject(i).let {
                FixtureChannelChoice(it.getLong("profile"), it.getString("fixture"), it.getLong("channel"),
                    it.getLong("source"), it.getString("name"), it.getLong("expires"))
            }
        }.getOrNull()?.takeIf { it.fixture.isNotBlank() } }
    }

    fun encode(values: List<FixtureChannelChoice>): String = JSONArray().apply { values.forEach {
        put(JSONObject().put("profile", it.profileId).put("fixture", it.fixture).put("channel", it.channelId)
            .put("source", it.sourceId).put("name", it.name).put("expires", it.expiresAt))
    } }.toString()

    /** Utgångna val och ett tidigare val för samma profil och match ersätts; högst [MAX_CHOICES] sparas. */
    fun upsert(values: List<FixtureChannelChoice>, choice: FixtureChannelChoice, now: Long): List<FixtureChannelChoice> =
        values.filter { it.expiresAt > now && !(it.profileId == choice.profileId && it.fixture == choice.fixture) }
            .takeLast(MAX_CHOICES - 1) + choice

    fun find(values: List<FixtureChannelChoice>, profile: Long, fixture: String, now: Long): FixtureChannelChoice? =
        values.lastOrNull { it.profileId == profile && it.fixture == fixture && now < it.expiresAt }

    fun remove(values: List<FixtureChannelChoice>, profile: Long, fixture: String): List<FixtureChannelChoice> =
        values.filterNot { it.profileId == profile && it.fixture == fixture }
}

/** Device-local, profile-scoped explicit choice, never treated as an externally confirmed broadcaster. */
internal class ShlChannelOverrides(context: Context) {
    private val preferences = context.getSharedPreferences("mintv-shl-channel-choices", Context.MODE_PRIVATE)
    fun read(profile: Long, fixture: BroadcastFixture, now: Long): FixtureChannelChoice? =
        ShlChannelChoiceCodec.find(all(), profile, fixtureKey(fixture), now)
    fun save(choice: FixtureChannelChoice, now: Long) = write(ShlChannelChoiceCodec.upsert(all(), choice, now))
    fun clear(profile: Long, fixture: BroadcastFixture) = write(ShlChannelChoiceCodec.remove(all(), profile, fixtureKey(fixture)))
    private fun write(values: List<FixtureChannelChoice>) {
        preferences.edit { putString("choices", ShlChannelChoiceCodec.encode(values)) }
    }
    private fun all(): List<FixtureChannelChoice> = ShlChannelChoiceCodec.decode(preferences.getString("choices", null))
}
