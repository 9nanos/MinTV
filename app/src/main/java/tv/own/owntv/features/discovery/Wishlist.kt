package tv.own.owntv.features.discovery

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TrendingCandidate

/**
 * Bevaka (vision 2027): titles the profile wants but the provider does not have yet. MinTV checks every catalog
 * read and moves a title to "Bevakat – finns nu" the moment the provider adds it. Device-local; never leaves the TV.
 */
internal data class WishItem(val type: MetadataType, val tmdbId: Int, val title: String, val originalTitle: String?,
    val year: Int?, val posterPath: String?, val addedAt: Long, val foundAt: Long? = null, val lostAt: Long? = null) {
    /** The same conservative identity rule as trending: TMDB id, or exact title plus year. */
    fun asCandidate(rank: Int) = TrendingCandidate(tmdbId, type, title, originalTitle, year, null, posterPath, null, null, 0.0, rank)
}

internal object WishlistCodec {
    const val MAX = 100
    private val posterPath = Regex("/[A-Za-z0-9_./-]{1,200}")
    fun encode(items: List<WishItem>): String = JSONArray().apply {
        items.take(MAX).forEach { put(JSONObject().put("type", it.type.name).put("id", it.tmdbId).put("title", it.title.take(200))
            .put("original", it.originalTitle?.take(200)).put("year", it.year ?: 0).put("poster", it.posterPath).put("at", it.addedAt)
            .apply { it.foundAt?.let { found -> put("found", found) }; it.lostAt?.let { lost -> put("lost", lost) } }) }
    }.toString()
    fun decode(raw: String?): List<WishItem> = runCatching {
        if (raw.isNullOrBlank() || raw.length > 200_000) return emptyList()
        val rows = JSONArray(raw)
        (0 until minOf(rows.length(), MAX)).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val type = runCatching { MetadataType.valueOf(row.optString("type")) }.getOrNull()?.takeIf { it == MetadataType.MOVIE || it == MetadataType.TV }
                ?: return@mapNotNull null
            val id = row.optInt("id", 0).takeIf { it > 0 } ?: return@mapNotNull null
            val title = row.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            WishItem(type, id, title, row.optString("original").takeIf { it.isNotBlank() && !row.isNull("original") },
                row.optInt("year", 0).takeIf { it in 1888..2100 }, row.optString("poster").takeIf { !row.isNull("poster") && it.matches(posterPath) && !it.contains("..") },
                row.optLong("at", 0L), row.optLong("found", 0L).takeIf { it > 0 }, row.optLong("lost", 0L).takeIf { it > 0 })
        }.distinctBy { it.type to it.tmdbId }
    }.getOrDefault(emptyList())
    /** Newest first; a second press on the same title removes it. */
    fun toggle(items: List<WishItem>, item: WishItem): List<WishItem> =
        if (items.any { it.type == item.type && it.tmdbId == item.tmdbId }) items.filterNot { it.type == item.type && it.tmdbId == item.tmdbId }
        else (listOf(item) + items).take(MAX)
    /** The first time the provider had a wish; the "Nu i ditt bibliotek" row lets it go [FOUND_FOR_MS] later. */
    fun markFound(items: List<WishItem>, found: Set<Int>, now: Long): List<WishItem> =
        items.map { if (it.tmdbId in found && it.foundAt == null) it.copy(foundAt = now) else it }
    const val FOUND_FOR_MS = 14L * 24 * 60 * 60_000
}

internal class WishlistStore(context: Context) {
    /** Adds wishes that are not already there, newest first; used when favorites vanish from the provider. */
    fun addAll(profile: Long, items: List<WishItem>) {
        if (items.isEmpty()) return
        val current = read(profile)
        val fresh = items.filter { item -> current.none { it.type == item.type && it.tmdbId == item.tmdbId } }
        if (fresh.isNotEmpty()) prefs.edit().putString(key(profile), WishlistCodec.encode((fresh + current).take(WishlistCodec.MAX))).apply()
    }
    private val prefs = context.applicationContext.getSharedPreferences("mintv_wishlist", Context.MODE_PRIVATE)
    private fun key(profile: Long) = "profile_$profile"
    fun read(profile: Long): List<WishItem> = WishlistCodec.decode(prefs.getString(key(profile), null))
    fun toggle(profile: Long, item: WishItem): Boolean {
        val next = WishlistCodec.toggle(read(profile), item)
        prefs.edit().putString(key(profile), WishlistCodec.encode(next)).apply()
        return next.any { it.type == item.type && it.tmdbId == item.tmdbId }
    }
    fun markFound(profile: Long, type: MetadataType, found: Set<Int>, now: Long) {
        if (found.isEmpty()) return
        val current = read(profile)
        val next = WishlistCodec.markFound(current.filter { it.type == type }, found, now).associateBy { it.tmdbId }
        val merged = current.map { if (it.type == type) next.getValue(it.tmdbId) else it }
        if (merged != current) prefs.edit().putString(key(profile), WishlistCodec.encode(merged)).apply()
    }
}

/** C15: what Search offers to watch for when the catalog has no film or series for the query. */
internal data class WishSuggestion(val item: WishItem, val wished: Boolean)

internal object WishSuggestions {
    const val MAX = 4
    /** TMDB's own relevance order, two films and two series at most, never adult, wished ones marked. */
    fun pick(movies: List<tv.own.owntv.core.metadata.MetadataSearchResult>, series: List<tv.own.owntv.core.metadata.MetadataSearchResult>,
        wished: List<WishItem>, now: Long): List<WishSuggestion> {
        fun take(rows: List<tv.own.owntv.core.metadata.MetadataSearchResult>, type: MetadataType) =
            rows.asSequence().filter { it.tmdbId > 0 && it.type == type && it.title.isNotBlank() }.distinctBy { it.tmdbId }.take(2)
                .map { WishItem(type, it.tmdbId, it.title.take(200), it.originalTitle, it.year?.takeIf { y -> y in 1888..2100 }, it.posterPath, now) }.toList()
        return marked((take(movies, MetadataType.MOVIE) + take(series, MetadataType.TV)).take(MAX).map { WishSuggestion(it, false) }, wished)
    }
    /** [suggestions] with each one marked by whether [wished] holds it, so OK shows Bevakar at once. */
    fun marked(suggestions: List<WishSuggestion>, wished: List<WishItem>): List<WishSuggestion> = suggestions.map { s ->
        s.copy(wished = wished.any { it.type == s.item.type && it.tmdbId == s.item.tmdbId })
    }
}
