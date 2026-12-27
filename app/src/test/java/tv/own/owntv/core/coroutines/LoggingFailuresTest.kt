package tv.own.owntv.core.coroutines

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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

    @Test
    fun `a stateIn whose database read throws is logged and keeps its last value`() = runTest {
        val logged = mutableListOf<Throwable>()
        val base = screenScope()
        val scope = base.loggingFailures("Test") { _, error -> logged += error }
        val boom = IllegalStateException("database disk image is malformed")
        val rows = MutableStateFlow(1)

        // B27: a screen's StateFlow over a Room query. The read fails on the second value.
        val shown = rows.map { if (it == 2) throw boom else it * 10 }.stateIn(scope, SharingStarted.Eagerly, 0)
        advanceUntilIdle()
        assertEquals(10, shown.value)
        rows.value = 2
        advanceUntilIdle()

        assertEquals(listOf<Throwable>(boom), logged)
        assertEquals("the screen keeps what it showed", 10, shown.value)
        var ranAfter = false
        scope.launch { ranAfter = true }
        advanceUntilIdle()
        assertTrue("the screen's other work still runs", ranAfter)
        base.cancel()
    }

    @Test
    fun `a flow that fails before its first value leaves the initial value`() = runTest {
        val logged = mutableListOf<Throwable>()
        val base = screenScope()
        val scope = base.loggingFailures("Test") { _, error -> logged += error }

        val shown = flow<Int> { throw IllegalStateException("no such table") }.stateIn(scope, SharingStarted.Eagerly, -1)
        advanceUntilIdle()

        assertEquals(-1, shown.value)
        assertEquals(1, logged.size)
        base.cancel()
    }
}
