package tv.own.owntv.features.live

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reserve stream (F3) through a whole bad moment: what it switches to, how often, and where it ends
 * once a stream plays again. Drives the same pure pieces [ReserveStreamSwitcher] uses, in its order.
 */
class ReserveRecoveryTest {
    private val versions = listOf(1L, 2L, 3L)

    /** The switcher's state, as the composable holds it. */
    private class Switcher(origin: Long, val memory: ReserveMemory = ReserveMemory()) {
        var session: ReserveStream.Session? = null
        var playing = origin
        val tuned = mutableListOf<Long>()
        val gate = OneAtATime()

        /** What switchNow does: read the session, pick the next version, advance, tune. */
        suspend fun switchFrom(versions: List<Long>, pause: suspend () -> Unit = {}) = gate.run {
            val run = session?.takeIf { it.owns(playing) } ?: ReserveStream.start(playing)
            pause() // reading the versions and the reliability store happens off the main thread
            val target = ReserveStream.next(run, versions, memory.held(run.originId), playing) ?: return@run
            session = ReserveStream.advance(run, target)
            playing = target
            tuned += target
        }

        /** The reserve kept playing for HELD_MS: remembered for next time. */
        fun held() { session?.let { if (playing != it.originId) memory.remember(it.originId, playing) } }

        /** The user picks a channel: a channel this run did not switch to starts over. */
        fun pick(id: Long) { if (session?.owns(id) != true) session = null; playing = id }
    }

    @Test fun twoFailuresAtOnceThenPlaybackSwitchOnceAndStay() = runBlocking {
        val s = Switcher(origin = 1L)
        val reading = CompletableDeferred<Unit>()
        // The error and a long stall arrive together: two collectors call switchFrom at once.
        val byError = async { s.switchFrom(versions) { reading.await() } }
        yield()
        val byStall = s.switchFrom(versions)
        reading.complete(Unit)
        assertTrue(byError.await())
        assertEquals("the second trigger is dropped, not queued", false, byStall)
        assertEquals(listOf(2L), s.tuned)
        assertEquals(1, s.session!!.hops)

        // Version 2 plays from here on: it is remembered, and nothing switches again.
        s.held()
        assertEquals(2L, s.memory.held(1L))
        assertEquals(listOf(2L), s.tuned)

        // Later the user opens the channel again (a new player, the same process): it plays as chosen,
        // and if it fails, the version that held is tried first.
        val later = Switcher(origin = 1L, memory = s.memory)
        later.switchFrom(versions)
        assertEquals(listOf(2L), later.tuned)
    }

    @Test fun pickingAnotherChannelStartsOver() {
        val s = Switcher(origin = 1L)
        s.session = ReserveStream.advance(ReserveStream.start(1L), 2L)
        s.pick(5L)
        assertNull(s.session)
    }

    @Test fun whenEveryReserveFailsTheChosenChannelGetsOneMoreGo() = runBlocking {
        val s = Switcher(origin = 1L)
        val two = listOf(1L, 2L)
        s.switchFrom(two) // 1 failed → 2
        s.switchFrom(two) // 2 failed too, nothing else untried → back to 1
        assertEquals(listOf(2L, 1L), s.tuned)
        s.switchFrom(two) // the session is spent: the channel stays, and B30's patient retry takes over
        assertEquals(listOf(2L, 1L), s.tuned)
    }

    @Test fun theOriginItselfFailingDoesNotRetuneItself() {
        val session = ReserveStream.advance(ReserveStream.start(1L), 2L)
        assertNull(ReserveStream.next(session, listOf(1L, 2L), held = null, playingId = 1L))
    }

    @Test fun aChannelWithoutTheOriginAmongItsVersionsNeverJumpsToIt() {
        val session = ReserveStream.advance(ReserveStream.start(1L), 2L)
        assertNull(ReserveStream.next(session, listOf(2L), held = null, playingId = 2L))
    }
}
