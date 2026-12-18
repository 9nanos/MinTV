package tv.own.owntv.core.coroutines

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SafeCoroutinesTest {

    /** Stands in for a network/Core/database call a ViewModel makes. */
    private class FakeSource(private val failure: Exception? = null) {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        suspend fun load(): String {
            calls++
            gate.await()
            failure?.let { throw it }
            return "data"
        }
    }

    /** The shape of a screen: what it shows, set from the launched work or its error handler. */
    private sealed interface UiState {
        data object Loading : UiState
        data class Loaded(val value: String) : UiState
        data class Failed(val error: Exception) : UiState
    }

    @Test
    fun `a failing source puts the screen in its error state instead of crashing`() = runTest {
        // runTest fails the test on any exception left uncaught in its scope: that is the crash.
        val source = FakeSource(IOException("network down"))
        var state: UiState = UiState.Loading
        val scope = this + SupervisorJob()

        scope.launchCatching("test", onError = { state = UiState.Failed(it) }) {
            state = UiState.Loaded(source.load())
        }
        source.gate.complete(Unit)
        advanceUntilIdle()

        val failed = state as UiState.Failed
        assertTrue(failed.error is IOException)
        assertEquals(1, source.calls)
    }

    @Test
    fun `the scope keeps working after a launch failed`() = runTest {
        val scope = this + SupervisorJob()
        scope.launchCatching("test") { throw IllegalStateException("bad row") }
        advanceUntilIdle()

        var ran = false
        scope.launch { ran = true }
        advanceUntilIdle()
        assertTrue(ran)
        scope.cancel()
    }

    @Test
    fun `a successful source never reaches the error handler`() = runTest {
        val source = FakeSource()
        var state: UiState = UiState.Loading
        launchCatching("test", onError = { state = UiState.Failed(it) }) { state = UiState.Loaded(source.load()) }
        source.gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(UiState.Loaded("data"), state)
    }

    @Test
    fun `leaving the screen cancels the work and is not reported as an error`() = runTest {
        val source = FakeSource()
        var error: Exception? = null
        var sawCancellation = false
        val job = launchCatching("test", onError = { error = it }) {
            try {
                source.load()
            } catch (cancelled: CancellationException) {
                sawCancellation = true
                throw cancelled
            }
        }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()

        assertTrue(job.isCancelled)
        assertTrue(sawCancellation)
        assertNull(error)
    }

    @Test
    fun `a cancellation thrown from inside the work is passed on, not handled`() = runTest {
        var error: Exception? = null
        val job = launchCatching("test", onError = { error = it }) { throw CancellationException("stop") }
        advanceUntilIdle()
        assertTrue(job.isCancelled)
        assertNull(error)
    }

    @Test
    fun `runCatchingCancellable turns a failure into a Result`() = runTest {
        val source = FakeSource(IOException("timeout"))
        source.gate.complete(Unit)
        val result = runCatchingCancellable { source.load() }
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("data", runCatchingCancellable { FakeSource().apply { gate.complete(Unit) }.load() }.getOrNull())
    }

    @Test
    fun `runCatchingCancellable rethrows cancellation`() {
        assertThrows(CancellationException::class.java) {
            runCatchingCancellable<Unit> { throw CancellationException("closing") }
        }
    }

    @Test
    fun `runCatchingCancellable stops cancelled work instead of carrying on`() = runTest {
        val source = FakeSource()
        var afterwards = false
        var result: Result<String>? = null
        val job = launch {
            result = runCatchingCancellable { source.load() }
            afterwards = true
        }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()
        assertNull(result)
        assertFalse(afterwards)
    }

    @Test
    fun `runCatchingCancellable does not hide errors`() {
        assertThrows(StackOverflowError::class.java) {
            runCatchingCancellable<Unit> { throw StackOverflowError() }
        }
    }
}
