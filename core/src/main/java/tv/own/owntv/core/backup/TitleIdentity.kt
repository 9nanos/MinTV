package tv.own.owntv.core.backup

import tv.own.owntv.core.database.entity.MetadataMatchEntity
import tv.own.owntv.core.model.MediaType

/**
 * "Titeln äger ditt tittande": a favorite, history row or resume position on a movie or series also
 * remembers the work it is (its confident TMDB id). When the provider renames a title or hands out new
 * ids, the record finds the same work again instead of dying with the old row.
 *
 * Only confident matches count (the same 0.92 threshold the TV app's rows use), kids-scoped keys are
 * never used, and the provider's own identity always wins: this is the fallback, never the first try.
 */
object TitleIdentity {
    const val MIN_CONFIDENCE = 0.92
    const val KEY = "tmdb"

    fun metadataType(type: MediaType): String? = when (type) {
        MediaType.MOVIE -> "movie"
        MediaType.SERIES -> "tv"
        else -> null
    }

    /** The metadata_match key for a provider row, exactly as MetadataRepository writes it. */
    fun localKey(type: MediaType, sourceId: Long, remoteId: String?, name: String): String? =
        metadataType(type)?.let { "$it:$sourceId:${remoteId ?: name}" }

    fun confidentId(match: MetadataMatchEntity?): Int? =
        match?.takeIf { it.confidence >= MIN_CONFIDENCE }?.tmdbId?.takeIf { it > 0 }

    /** Source and provider key (remoteId or name) of a match row; null for kids-scoped or foreign keys. */
    fun parse(type: MediaType, localKey: String): Pair<Long, String>? {
        val prefix = metadataType(type) ?: return null
        if (localKey.endsWith(":kids")) return null
        val parts = localKey.split(':', limit = 3)
        if (parts.size != 3 || parts[0] != prefix) return null
        val source = parts[1].toLongOrNull() ?: return null
        return parts[2].takeIf { it.isNotEmpty() }?.let { source to it }
    }

    /** Candidates to try, the record's own source first, then the newest matches. */
    fun candidates(type: MediaType, preferredSource: Long, matches: List<MetadataMatchEntity>): List<Pair<Long, String>> =
        matches.filter { it.confidence >= MIN_CONFIDENCE }
            .sortedWith(compareByDescending<MetadataMatchEntity> { parse(type, it.localKey)?.first == preferredSource }.thenByDescending { it.updatedAt })
            .mapNotNull { parse(type, it.localKey) }.distinct()
}
