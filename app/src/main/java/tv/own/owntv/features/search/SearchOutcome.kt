package tv.own.owntv.features.search

import kotlin.coroutines.cancellation.CancellationException
import tv.own.owntv.core.content.SearchResults

/**
 * One read of Search's results, or that the read failed (roadmap B24). A failed read shows the error
 * panel with "Try again" instead of the "nothing found" text, so a broken database never looks like
 * an empty library, and never takes the app down.
 */
data class SearchOutcome(val results: SearchResults = SearchResults(), val failed: Boolean = false)

/** Runs [read] and turns a failure into a failed [SearchOutcome]; cancellation still cancels. */
internal suspend fun searchOutcome(
    onError: (Exception) -> Unit = {},
    read: suspend () -> SearchResults,
): SearchOutcome = try {
    SearchOutcome(read())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onError(e)
    SearchOutcome(failed = true)
}
