package tv.own.owntv.features.eveningchannel

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EveningPlaybackTest {
    private val films = listOf(
        EveningFilm(11, "A", 90 * 60),
        EveningFilm(12, "B", 120 * 60),
        EveningFilm(13, "C", 95 * 60),
    )
    private val kind = EveningChannelKind.SWEDISH
    private val t = 1_766_250_000_000L
    private val now = EveningSchedule.at(films, kind.seed, t)!!
    private val session = EveningSession(kind, films, now.current)
    private val filmId = now.current.film.id

    @After fun clear() = EveningPlayback.end()

    @Test fun armedFilmBecomesTheSession() {
        EveningPlayback.arm(session, 1_000L)
        assertEquals(session, EveningPlayback.onMovieStart(filmId, 2_000L))
        assertEquals(session, EveningPlayback.active.value)
    }

    @Test fun anotherMovieEndsTheSession() {
        EveningPlayback.arm(session, 1_000L)
        EveningPlayback.onMovieStart(filmId, 2_000L)
        assertNull(EveningPlayback.onMovieStart(filmId + 100, 3_000L))
        assertNull(EveningPlayback.active.value)
    }

    @Test fun armIsUsedOnce() {
        EveningPlayback.arm(session, 1_000L)
        EveningPlayback.onMovieStart(filmId, 2_000L)
        // The same film started again in the ordinary way is ordinary watching.
        assertNull(EveningPlayback.onMovieStart(filmId, 3_000L))
    }

    @Test fun staleArmIsIgnored() {
        assertNull(EveningRules.sessionAfterStart(session, 0L, filmId, EveningRules.ARM_WINDOW_MS + 1))
        assertEquals(session, EveningRules.sessionAfterStart(session, 0L, filmId, EveningRules.ARM_WINDOW_MS))
        assertNull(EveningRules.sessionAfterStart(null, 0L, filmId, 1L))
    }

    @Test fun followingIsTheTablaasNextFilmFromItsStart() {
        val next = EveningRules.following(session)!!
        assertEquals(now.next, next.slot)
        assertEquals(session.slot.endMs, next.slot.startMs)
        assertEquals(kind, next.kind)
        // And on round the loop.
        val third = EveningRules.following(next)!!
        assertEquals(next.slot.endMs, third.slot.startMs)
    }

    @Test fun noProgressForTheChannelFilmOnly() {
        assertFalse(EveningRules.savesProgress(session, filmId))
        assertTrue(EveningRules.savesProgress(session, filmId + 1))
        assertTrue(EveningRules.savesProgress(null, filmId))
    }

    @Test fun endNeedsTheFinalSecondsAndAStillPosition() {
        val dur = 5_400_000L
        assertTrue(EveningRules.atEnd(dur, dur - 3_000, dur - 3_000, playing = true, buffering = false))
        // Still moving.
        assertFalse(EveningRules.atEnd(dur, dur - 4_000, dur - 3_000, playing = true, buffering = false))
        // Mid-film.
        assertFalse(EveningRules.atEnd(dur, 60_000, 60_000, playing = true, buffering = false))
        // Buffering near the end is not the end.
        assertFalse(EveningRules.atEnd(dur, dur - 3_000, dur - 3_000, playing = true, buffering = true))
        // Paused a few seconds before the end is the user's pause; at the very end it is the end.
        assertFalse(EveningRules.atEnd(dur, dur - 5_000, dur - 5_000, playing = false, buffering = false))
        assertTrue(EveningRules.atEnd(dur, dur, dur, playing = false, buffering = false))
        assertFalse(EveningRules.atEnd(0, 0, 0, playing = false, buffering = false))
    }

    @Test fun remainingPrefersThePlayersLength() {
        assertEquals(1_000_000L, EveningRules.remainingMs(session, 2_000_000L, 1_000_000L))
        assertEquals(session.slot.durationMs - 60_000L, EveningRules.remainingMs(session, 0L, 60_000L))
        assertEquals(0L, EveningRules.remainingMs(session, 100L, 200L))
    }

    @Test fun osdShowsThisFilmAndTheNext() {
        val osd = EveningRules.osdNow(session, 600_000L)
        assertNotNull(osd)
        assertEquals(session.slot, osd!!.current)
        assertEquals(now.next, osd.next)
        assertEquals(600_000L, osd.remainingMs)
        assertEquals(10, minutesLeft(osd.remainingMs))
    }
}
