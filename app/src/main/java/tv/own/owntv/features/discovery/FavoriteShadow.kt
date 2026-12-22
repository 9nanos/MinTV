package tv.own.owntv.features.discovery

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.metadata.MetadataType

/**
 * Titeln äger ditt tittande (C11, del 2 and 3): a favorite or a started title whose film or series disappears from the provider is not
 * silently lost. MinTV remembers each favorite's work (confident TMDB id); when no row of the catalog has that
 * work any more, the title becomes a wish marked "Inte hos leverantören just nu", and "Nu i ditt bibliotek"
 * says so the day it comes back.
 *
 * A sync rewrites the catalog clear-then-insert, so a half-written table must never look like a disappearance:
 * a title has to stay missing for [CONFIRM_AFTER_MS], and a build where more than [MAX_LOST_PER_BUILD] favorites
 * look missing changes nothing at all.
 */
internal data class ShadowEntry(val item: WishItem, val missingSince: Long? = null)

internal object FavoriteShadow {
    const val CONFIRM_AFTER_MS = 60L * 60_000
    const val MAX_LOST_PER_BUILD = 5
    const val MAX = 200

    data class Result(val shadow: List<ShadowEntry>, val lost: List<WishItem>)

    /**
     * [favorites] are every work the profile follows: its favorites and the titles it has started. While
     * a sync runs ([syncing]) nothing changes. [syncedAt] is when the oldest of the profile's playlists last
     * synced successfully (0 if one never has): a disappearance is only confirmed once a successful sync
     * finished after it was first seen, so a failed or half-written sync never turns a title lost. Null
     * skips that check (the tests of the hour rule alone).
     */
    fun reconcile(shadow: List<ShadowEntry>, favorites: List<WishItem>, present: Set<Int>, now: Long,
        syncing: Boolean = false, syncedAt: Long? = null): Result {
        if (syncing) return Result(shadow, emptyList())
        val favoriteIds = favorites.map { it.tmdbId }.toSet()
        val gone = shadow.filter { it.item.tmdbId !in favoriteIds && it.item.tmdbId !in present }
        if (gone.size > MAX_LOST_PER_BUILD) return Result(shadow, emptyList())
        val lost = ArrayList<WishItem>(); val kept = ArrayList<ShadowEntry>()
        favorites.distinctBy { it.tmdbId }.forEach { kept += ShadowEntry(it) }
        gone.forEach { entry ->
            val since = entry.missingSince ?: now
            if (now - since >= CONFIRM_AFTER_MS && (syncedAt == null || syncedAt > since)) lost += entry.item.copy(addedAt = now, lostAt = now)
            else kept += entry.copy(missingSince = since)
        }
        // Entries still in the catalog but no longer favorites were removed on purpose: forget them.
        return Result(kept.take(MAX), lost)
    }

    fun encode(entries: List<ShadowEntry>): String = JSONArray().apply {
        entries.take(MAX).forEach { e -> put(JSONObject().put("w", JSONArray(WishlistCodec.encode(listOf(e.item))).getJSONObject(0))
            .apply { e.missingSince?.let { put("m", it) } }) }
    }.toString()

    fun decode(raw: String?): List<ShadowEntry> = runCatching {
        if (raw.isNullOrBlank() || raw.length > 400_000) return emptyList()
        val rows = JSONArray(raw)
        (0 until minOf(rows.length(), MAX)).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val item = WishlistCodec.decode(JSONArray().put(row.optJSONObject("w") ?: return@mapNotNull null).toString()).singleOrNull()
                ?: return@mapNotNull null
            ShadowEntry(item, row.optLong("m", 0L).takeIf { it > 0 })
        }
    }.getOrDefault(emptyList())
}

internal class FavoriteShadowStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mintv_favorite_shadow", Context.MODE_PRIVATE)
    private fun key(profile: Long, type: MetadataType) = "p${profile}_${type.name}"
    fun reconcile(profile: Long, type: MetadataType, favorites: List<WishItem>, present: Set<Int>, now: Long,
        syncing: Boolean, syncedAt: Long): List<WishItem> {
        val k = key(profile, type)
        val result = FavoriteShadow.reconcile(FavoriteShadow.decode(prefs.getString(k, null)), favorites, present, now, syncing, syncedAt)
        prefs.edit().putString(k, FavoriteShadow.encode(result.shadow)).apply()
        return result.lost
    }
}
