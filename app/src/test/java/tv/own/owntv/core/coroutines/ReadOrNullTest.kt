package tv.own.owntv.core.coroutines

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/** E1d: a screen's read tells a failure apart from an empty answer (from the scheduled run's PlaylistGuidesReadTest). */
class ReadOrNullTest {
    @Test fun aReadThatWorksGivesItsAnswer() = runTest {
        assertEquals(listOf("a", "b"), readOrNull { listOf("a", "b") })
    }

    @Test fun anEmptyAnswerIsNotAFailure() = runTest {
        assertEquals(emptyList<String>(), readOrNull { emptyList<String>() })
    }

    @Test fun aFailedReadIsNull() = runTest {
        assertNull(readOrNull<List<String>> { throw IllegalStateException("database closed") })
    }

    @Test fun closingTheScreenStillCancelsTheRead() = runTest {
        try {
            readOrNull<List<String>> { throw CancellationException("screen closed") }
            fail("cancellation must not be swallowed")
        } catch (_: CancellationException) {
        }
    }
}
