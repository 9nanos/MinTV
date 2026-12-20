package tv.own.owntv.features.home

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.dao.ProfileDao

internal enum class HomeSection { LIVE, FAVORITES, CONTINUE, SPORT, MOVIES, SERIES, TWITCH, APPS, NOW }
internal class HomeSections(context: Context, private val profiles: ProfileDao) {
    private val writes = Mutex()
    private val prefs = context.getSharedPreferences("mintv-home-sections", 0)
    private val revision = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Bumps after every save so an open Home re-reads its rows. */
    val changes: kotlinx.coroutines.flow.StateFlow<Int> = revision
    suspend fun hidden(profile: Long): Set<HomeSection> = withContext(Dispatchers.IO) {
        val owner = profiles.getById(profile)?.createdAt ?: return@withContext emptySet()
        decodeHidden(prefs.getString("profile:$profile", null), owner)
    }
    suspend fun order(profile: Long): List<HomeSection> = withContext(Dispatchers.IO) {
        val owner = profiles.getById(profile)?.createdAt ?: return@withContext defaultHomeOrder
        decodeOrder(prefs.getString("profile:$profile", null), owner)
    }
    suspend fun saveOrder(profile: Long, order: List<HomeSection>) = withContext(Dispatchers.IO) {
        val owner = profiles.getById(profile)?.createdAt ?: return@withContext
        writes.withLock {
            val previous = readOwned(profile, owner)
            check(prefs.edit().putString("profile:$profile", previous.put("owner", owner)
            .put("order", JSONArray(normalizedHomeOrder(order).map { it.name })).toString()).commit())
        }
        revision.value++
    }
    private fun readOwned(profile: Long, owner: Long): JSONObject = runCatching {
        val raw = prefs.getString("profile:$profile", null) ?: return@runCatching JSONObject()
        require(raw.length <= 4096)
        JSONObject(raw).takeIf { it.optLong("owner", -1) == owner } ?: JSONObject()
    }.getOrElse { JSONObject() }
    suspend fun save(profile: Long, hidden: Set<HomeSection>) = withContext(Dispatchers.IO) {
        val owner = profiles.getById(profile)?.createdAt ?: return@withContext
        writes.withLock {
            check(prefs.edit().putString("profile:$profile", readOwned(profile, owner).put("owner", owner)
            .put("hidden", JSONArray(hidden.map { it.name })).toString()).commit())
        }
        revision.value++
    }
}

/**
 * A profile's stored Home sections, read back defensively: missing, oversized or broken JSON, or JSON
 * saved by an earlier profile with the same id ([owner] is the profile's creation time), means defaults.
 */
internal fun decodeHidden(raw: String?, owner: Long): Set<HomeSection> = ownedSections(raw, owner)?.let { o ->
    val a = o.optJSONArray("hidden") ?: return@let emptySet()
    sectionsIn(a).toSet()
} ?: emptySet()

/** The stored row order, normalized; [defaultHomeOrder] when nothing usable is stored. See [decodeHidden]. */
internal fun decodeOrder(raw: String?, owner: Long): List<HomeSection> = ownedSections(raw, owner)?.let { o ->
    val a = o.optJSONArray("order")
    normalizedHomeOrder(a?.let(::sectionsIn).orEmpty())
} ?: defaultHomeOrder

/**
 * The known sections [a] names, in order and once each. Unknown names (a section since removed) are
 * filtered out rather than counted: capping at the number of sections let one such name first push a
 * valid section last out of the list (B25). The stored text is at most 4 KB, so the loop is bounded.
 */
private fun sectionsIn(a: JSONArray): List<HomeSection> =
    (0 until a.length()).mapNotNull { i -> HomeSection.entries.firstOrNull { it.name == a.optString(i) } }.distinct()

private fun ownedSections(raw: String?, owner: Long): JSONObject? = runCatching {
    if (raw == null || raw.length > 4096) return null
    JSONObject(raw).takeIf { it.optLong("owner", -1) == owner }
}.getOrNull()

/** Maps stable section IDs to real lazy items as optional rows arrive/disappear. */
internal fun homeSectionIndices(visible: List<Boolean>): List<Int> {
    var item = 0
    return visible.map { if (it) item++ else -1 }
}

/** Stable names preserve legacy visibility; the live hero and companion pair have fixed anchors. */
internal val defaultHomeOrder = listOf(HomeSection.LIVE, HomeSection.SPORT, HomeSection.TWITCH,
    HomeSection.FAVORITES, HomeSection.NOW, HomeSection.CONTINUE, HomeSection.SERIES, HomeSection.MOVIES, HomeSection.APPS)
internal fun normalizedHomeOrder(saved: List<HomeSection>): List<HomeSection> =
    listOf(HomeSection.LIVE, HomeSection.SPORT, HomeSection.TWITCH) +
        (saved + defaultHomeOrder).distinct().filter { it !in setOf(HomeSection.LIVE, HomeSection.SPORT, HomeSection.TWITCH) }
