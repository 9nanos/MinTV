package tv.own.owntv.features.live

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneAtATimeTest {
    @Test fun aSecondSwitchWhileOneRunsIsDropped() = runBlocking {
        val gate = OneAtATime()
        val release = CompletableDeferred<Unit>()
        var switches = 0
        val first = async { gate.run { switches++; release.await() } }
        yield() // the first is now inside, waiting
        val second = gate.run { switches++ }
        release.complete(Unit)
        assertTrue(first.await())
        assertFalse(second)
        assertEquals(1, switches)
    }

    @Test fun theNextSwitchRunsOnceTheFirstIsDone() = runBlocking {
        val gate = OneAtATime()
        assertTrue(gate.run { })
        assertTrue(gate.run { })
    }

    @Test fun aFailedSwitchDoesNotBlockTheNext() = runBlocking {
        val gate = OneAtATime()
        runCatching { gate.run { error("versions could not be read") } }
        assertTrue(gate.run { })
    }
}
