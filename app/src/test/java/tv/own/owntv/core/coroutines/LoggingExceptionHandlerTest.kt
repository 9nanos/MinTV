package tv.own.owntv.core.coroutines

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoggingExceptionHandlerTest {

    @Test
    fun failedJobIsLoggedAndScopeKeepsWorking() = runTest {
        val logged = mutableListOf<Throwable>()
        val scope = CoroutineScope(
            SupervisorJob() + StandardTestDispatcher(testScheduler) +
                loggingExceptionHandler("test") { _, e -> logged += e },
        )
        var ranAfter = false

        scope.launch { throw IOException("disk full") }
        advanceUntilIdle()
        scope.launch { ranAfter = true }
        advanceUntilIdle()

        assertEquals(1, logged.size)
        assertTrue(logged.single() is IOException)
        assertTrue(ranAfter)
        assertTrue(scope.isActive)
        scope.cancel()
    }

    @Test
    fun loggingFailuresSharesTheJobAndSurvivesAFailure() = runTest {
        val logged = mutableListOf<Throwable>()
        val parentJob = SupervisorJob()
        val parent = CoroutineScope(parentJob + StandardTestDispatcher(testScheduler))
        val scope = parent.loggingFailures("test") { _, e -> logged += e }
        var ranAfter = false

        scope.launch { error("boom") }
        advanceUntilIdle()
        scope.launch { ranAfter = true }
        advanceUntilIdle()

        assertEquals(1, logged.size)
        assertTrue(ranAfter)
        assertTrue(scope.coroutineContext[Job] === parentJob)
        parent.cancel()
    }

    @Test
    fun cancellationIsNotLoggedAndStillStopsTheWork() = runTest {
        val logged = mutableListOf<Throwable>()
        val parent = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val scope = parent.loggingFailures("test") { _, e -> logged += e }

        val job = scope.launch { awaitCancellation() }
        val selfCancelled = scope.launch { throw CancellationException("gone") }
        advanceUntilIdle()
        parent.cancel()
        advanceUntilIdle()

        assertTrue(job.isCancelled)
        assertTrue(selfCancelled.isCancelled)
        assertFalse(scope.isActive)
        assertTrue(logged.isEmpty())
    }
}
