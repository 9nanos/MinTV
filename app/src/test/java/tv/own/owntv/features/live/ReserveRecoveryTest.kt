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
 * once a stream plays again. Drives the switcher's own decisions ([ReserveStream.step], [ReserveStream.ongoing],
 * [ReserveStream.heldReserve]), so this test and the composable cannot drift apart.
 */
class ReserveRecoveryTest {
    private val versions = listOf(1L, 2L, 3L)

    /** The switcher's state, as the composable holds it. */
    private class Switcher(origin: Long, val memory: ReserveMemory = ReserveMemory()) {
        var session: ReserveStream.Session? = null
        var playing = origin
        val tuned = mutableListOf<Long>()
        val gate = OneAtATime()

        /** What switchNow does: read the versions off the main thread, then the switcher's own [ReserveStream.step]. */
        suspend fun switchFrom(versions: List<Long>, pause: suspend () -> Unit = {}) = gate.run {
            pause() // reading the versions and the reliability store happens off the main thread
            val step = ReserveStream.step(session, playing, versions, memory::held) ?: return@run
            session = step.session
            playing = step.target
            tuned += step.target
        }

        /** The stream played HELD_MS ([failed] = it had an error by then): a reserve that held is remembered. */
        fun held(failed: Boolean = false) {
            val run = session ?: return
            ReserveStream.heldReserve(run, playing, failed)?.let { memory.remember(run.originId, it) }
        }

        /** The user picks a channel: a channel this run did not switch to starts over. */
        fun pick(id: Long) { session = ReserveStream.ongoing(session, id); playing = id }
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

    @Test fun landingOnTheOriginOrAReserveKeepsTheSession() {
        val run = ReserveStream.advance(ReserveStream.start(1L), 2L)
        assertEquals(run, ReserveStream.ongoing(run, 1L))
        assertEquals(run, ReserveStream.ongoing(run, 2L))
        assertNull(ReserveStream.ongoing(run, null))
        assertNull(ReserveStream.ongoing(null, 1L))
    }

    @Test fun aSwitchFromAChannelTheUserPickedStartsANewSessionFromIt() {
        val old = ReserveStream.advance(ReserveStream.advance(ReserveStream.start(1L), 2L), 3L)
        // The old session is spent, but channel 7 is not one of its switches: a fresh run from 7.
        val step = ReserveStream.step(old, playingId = 7L, versions = listOf(7L, 8L), held = { null })!!
        assertEquals(8L, step.target)
        assertEquals(ReserveStream.Session(7L, setOf(7L, 8L), hops = 1), step.session)
    }

    @Test fun theVersionThatHeldForTheOriginGoesFirst() {
        val step = ReserveStream.step(null, playingId = 1L, versions = listOf(1L, 2L, 3L), held = { if (it == 1L) 3L else null })!!
        assertEquals(3L, step.target)
    }

    @Test fun nothingLeftToTryIsNoStep() {
        assertNull(ReserveStream.step(null, playingId = 1L, versions = listOf(1L), held = { null }))
        assertNull(ReserveStream.step(null, playingId = 1L, versions = emptyList(), held = { null }))
    }

    @Test fun aReserveThatFailsBeforeItHeldIsNotRemembered() {
        val s = Switcher(origin = 1L)
        s.session = ReserveStream.advance(ReserveStream.start(1L), 2L)
        s.playing = 2L
        s.held(failed = true)
        assertNull(s.memory.held(1L))
        // The chosen channel itself playing on is nothing to remember either.
        s.playing = 1L
        s.held()
        assertNull(s.memory.held(1L))
        assertNull(ReserveStream.heldReserve(null, 2L, failed = false))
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
