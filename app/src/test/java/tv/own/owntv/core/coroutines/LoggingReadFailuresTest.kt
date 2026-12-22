package tv.own.owntv.core.coroutines

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** B28: a composable's own database read ends quietly instead of closing the app. */
class LoggingReadFailuresTest {

    @Test
    fun `a read that throws is logged and the values before it are kept`() = runTest {
        val logged = mutableListOf<Throwable>()
        val boom = IllegalStateException("attempt to re-open an already-closed object")

        val seen = flow { emit(1); emit(2); throw boom }
            .loggingReadFailures("Test") { _, error -> logged += error }
            .toList()

        assertEquals(listOf(1, 2), seen)
        assertEquals(listOf<Throwable>(boom), logged)
    }

    @Test
    fun `a read that works is passed through untouched`() = runTest {
        val logged = mutableListOf<Throwable>()

        val seen = flow { emit("a"); emit("b") }.loggingReadFailures("Test") { _, error -> logged += error }.toList()

        assertEquals(listOf("a", "b"), seen)
        assertTrue(logged.isEmpty())
    }
}
