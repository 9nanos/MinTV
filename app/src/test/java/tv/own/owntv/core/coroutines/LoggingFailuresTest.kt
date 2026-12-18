package tv.own.owntv.core.coroutines

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoggingFailuresTest {

    /** A stand-in for viewModelScope: a SupervisorJob on a test dispatcher. */
    private fun TestScope.screenScope() = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

    @Test
    fun `a failing launch is logged and the scope keeps working`() = runTest {
        val logged = mutableListOf<Throwable>()
        val base = screenScope()
        val scope = base.loggingFailures("Test") { _, error -> logged += error }
        val boom = IllegalStateException("database closed")

        scope.launch { throw boom }
        var ranAfter = false
        scope.launch { ranAfter = true }
        advanceUntilIdle()

        assertEquals(listOf<Throwable>(boom), logged)
        assertTrue("a sibling launch still runs after the failure", ranAfter)
        base.cancel()
    }

    @Test
    fun `cancelling the screen is not logged`() = runTest {
        val logged = mutableListOf<Throwable>()
        val base = screenScope()
        val scope = base.loggingFailures("Test") { _, error -> logged += error }

        val job = scope.launch { awaitCancellation() }
        advanceUntilIdle()
        base.cancel()
        advanceUntilIdle()

        assertTrue(job.isCancelled)
        assertTrue(logged.isEmpty())
    }
}
