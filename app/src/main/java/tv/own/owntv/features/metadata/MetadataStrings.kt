package tv.own.owntv.features.metadata

import org.json.JSONArray

/**
 * A cached TMDB list of names (genres, for example), stored as a JSON array of strings. Blank,
 * missing or broken JSON gives an empty list; a single entry that is not text is skipped on its
 * own instead of emptying the list (B26).
 */
internal object MetadataStrings {
    fun list(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            (array.opt(i) as? String)?.trim()?.takeIf(String::isNotEmpty)
        }
    }
}
