package tv.own.owntv.features.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tv.own.owntv.core.content.SearchResults

class SearchOutcomeTest {

    @Test
    fun aSuccessfulReadKeepsItsResults() = runTest {
        val read = SearchResults()
        val outcome = searchOutcome { read }
        assertSame(read, outcome.results)
        assertFalse(outcome.failed)
    }

    @Test
    fun aFailedReadIsReportedAndShowsTheErrorPanelInsteadOfNothingFound() = runTest {
        val errors = mutableListOf<Exception>()
        val outcome = searchOutcome(onError = { errors += it }) { throw IllegalStateException("database closed") }
        assertTrue(outcome.failed)
        assertTrue(outcome.results.isEmpty)
        assertEquals(listOf("database closed"), errors.map { it.message })
    }

    @Test
    fun cancellationIsNotTreatedAsAFailure() = runTest {
        try {
            searchOutcome(onError = { fail("cancellation must not be logged as a failure") }) {
                throw CancellationException("query replaced")
            }
            fail("cancellation must propagate")
        } catch (_: CancellationException) {
        }
    }
}
