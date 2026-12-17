package tv.own.owntv.features.update

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRecoveryTest {
    private val candidate = UpdatePolicy.Candidate("qa", "tv.mintv.app.qa", 1000099, "0.16.0-test-fixture",
        "synthetic.apk", "0".repeat(64), 42_000_000, 28, setOf("arm64-v8a"), "Synthetic notes", "qa-1000099")
    private val interrupted = MinTvUpdater.State.Available(candidate, interrupted = true)

    @Test fun unexpectedFailuresEndInARetryableFailedState() {
        val failures = listOf(IOException("reset"), IOException("write failed: ENOSPC (No space left on device)"),
            JSONException("broken"), IllegalArgumentException(), IllegalStateException("Unreadable APK"),
            SecurityException(), MinTvUpdater.UpdateError(MinTvUpdater.Problem.UNSUPPORTED), OutOfMemoryError())
        for (error in failures) for (resting in listOf<MinTvUpdater.State>(MinTvUpdater.State.Idle, interrupted)) {
            val state = updateStateAfterError(error, foreground = true, resting)
            assertTrue(state is MinTvUpdater.State.Failed)
            assertFalse(updateExperience(state).busy)
            assertEquals(UpdateAction.CHECK, updateExperience(state).action)
            assertTrue(checkUpdateOnEntry(state))
        }
    }

    @Test fun cancellationAndLeavingForegroundAreNotShownAsErrors() {
        assertSame(interrupted, updateStateAfterError(CancellationException(), foreground = true, interrupted))
        assertEquals(MinTvUpdater.State.Idle, updateStateAfterError(CancellationException(), foreground = true, MinTvUpdater.State.Idle))
        assertSame(interrupted, updateStateAfterError(IOException(), foreground = false, interrupted))
        assertEquals(UpdateAction.DOWNLOAD, updateExperience(updateStateAfterError(CancellationException(), true, interrupted)).action)
    }

    @Test fun problemsAreClassifiedForTheUser() {
        assertEquals(MinTvUpdater.Problem.NETWORK, updateProblem(IOException("timeout")))
        assertEquals(MinTvUpdater.Problem.STORAGE, updateProblem(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(MinTvUpdater.Problem.STORAGE, updateProblem(IOException("copy", IOException("No space left on device"))))
        assertEquals(MinTvUpdater.Problem.INVALID, updateProblem(JSONException("Unterminated array")))
        assertEquals(MinTvUpdater.Problem.INVALID, updateProblem(IllegalArgumentException()))
        assertEquals(MinTvUpdater.Problem.RATE_LIMIT, updateProblem(MinTvUpdater.UpdateError(MinTvUpdater.Problem.RATE_LIMIT)))
        assertEquals(MinTvUpdater.Problem.INSTALL,
            (updateStateAfterError(IOException(), true, MinTvUpdater.State.Idle, MinTvUpdater.Problem.INSTALL) as MinTvUpdater.State.Failed).reason)
    }

    @Test fun onlyCancellationAndVmErrorsPropagate() {
        rethrowAfterUpdateError(IOException()); rethrowAfterUpdateError(JSONException("x"))
        assertTrue(runCatching { rethrowAfterUpdateError(CancellationException()) }.exceptionOrNull() is CancellationException)
        assertTrue(runCatching { rethrowAfterUpdateError(OutOfMemoryError()) }.exceptionOrNull() is OutOfMemoryError)
    }
}
