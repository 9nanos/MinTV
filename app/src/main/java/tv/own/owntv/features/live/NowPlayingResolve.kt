package tv.own.owntv.features.live

import kotlinx.coroutines.CancellationException

/**
 * Every id in [ids] mapped to what [lookup] found for it, or null for "no guide".
 *
 * A failed lookup still counts as "no guide", so a broken guide is not re-queried on every append.
 * A *cancelled* one is not an answer at all: it is rethrown, so nothing is published and the
 * channels stay missing until they are asked for again.
 */
internal suspend fun <V : Any> resolveNowPlaying(ids: List<Long>, lookup: suspend () -> Map<Long, V>): Map<Long, V?> {
    val found = try {
        lookup()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap()
    }
    return ids.associateWith { found[it] }
}
