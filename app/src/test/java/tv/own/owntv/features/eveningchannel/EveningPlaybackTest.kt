package tv.own.owntv.features.eveningchannel

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import android.view.KeyEvent
import tv.own.owntv.core.settings.PlayerDpadUpDownAction
import tv.own.owntv.core.settings.PlayerRemoteOptions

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

    private val horror = EveningChannel(EveningChannelKind.HORROR, listOf(EveningFilm(21, "H1", 80 * 60), EveningFilm(22, "H2", 85 * 60)))
    private val nineties = EveningChannel(EveningChannelKind.DECADE, (31L..38L).map { EveningFilm(it, "D$it", 100 * 60) }, 1990)
    private val lineup = listOf(EveningChannel(kind, films), horror, nineties)

    @Test fun zapTunesTheNextChannelAtItsComputedPosition() {
        val start = EveningSession.of(lineup[0], now.current, lineup)
        assertTrue(EveningRules.canZap(start))
        val up = EveningRules.zap(start, 1, t)!!
        val on = EveningSchedule.at(horror.films, horror.seed, t)!!
        assertEquals(EveningChannelKind.HORROR, up.session.kind)
        assertEquals(on.current, up.session.slot)
        assertEquals(on.positionMs, up.positionMs)
        assertEquals(lineup, up.session.lineup)
        // Down from the first wraps to the last, the decade channel with its own tablå.
        val down = EveningRules.zap(start, -1, t)!!
        assertEquals(1990, down.session.decade)
        assertEquals(EveningSchedule.at(nineties.films, nineties.seed, t)!!.current, down.session.slot)
        // And the decade channel's tablå carries on with its own films.
        assertTrue(EveningRules.following(down.session)!!.slot.film.id in 31L..38L)
    }

    @Test fun dpadUpDownZapsLikeLiveWhileTheControlsAreHidden() {
        val options = PlayerRemoteOptions()
        // Same direction as live and CH+/CH−: Up the next channel, Down the previous.
        assertEquals(1, EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_UP, hudVisible = false, sessionActive = true, options))
        assertEquals(-1, EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_DOWN, hudVisible = false, sessionActive = true, options))
        // "Swap channel up/down" flips them, as it does for live.
        val swapped = PlayerRemoteOptions(swapChannelKeys = true)
        assertEquals(-1, EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_UP, hudVisible = false, sessionActive = true, swapped))
        assertEquals(1, EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_DOWN, hudVisible = false, sessionActive = true, swapped))
    }

    @Test fun dpadUpDownIsLeftAloneOtherwise() {
        val options = PlayerRemoteOptions()
        // Controls showing: Up/Down move in them as before.
        assertNull(EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_UP, hudVisible = true, sessionActive = true, options))
        // No session (an ordinary film): unchanged.
        assertNull(EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_DOWN, hudVisible = false, sessionActive = false, options))
        // Other keys are not D-pad zaps (the CH and media keys have their own path).
        assertNull(EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_LEFT, hudVisible = false, sessionActive = true, options))
        assertNull(EveningRules.zapForKey(KeyEvent.KEYCODE_CHANNEL_UP, hudVisible = false, sessionActive = true, options))
        // The player-button setting gives Up/Down another job: it does not zap here either.
        for (action in listOf(PlayerDpadUpDownAction.CONTROLS_AND_HISTORY, PlayerDpadUpDownAction.DISABLED)) {
            assertNull(EveningRules.zapForKey(KeyEvent.KEYCODE_DPAD_UP, false, true, PlayerRemoteOptions(dpadUpDown = action)))
        }
    }

    @Test fun noZapWithoutOtherChannels() {
        assertFalse(EveningRules.canZap(session))
        assertNull(EveningRules.zap(session, 1, t))
        val alone = EveningSession.of(lineup[0], now.current, lineup.take(1))
        assertNull(EveningRules.zap(alone, -1, t))
    }

    @Test fun lastPlayedChannelAndZapBase() {
        val zapped = EveningRules.zap(EveningSession.of(lineup[0], now.current, lineup), 1, t)!!.session
        EveningPlayback.arm(session, 1_000L)
        EveningPlayback.onMovieStart(filmId, 2_000L)
        assertEquals(session.key, EveningPlayback.lastPlayedKey.value)
        // A zap still starting its film is what the next zap starts from.
        EveningPlayback.arm(zapped, 3_000L)
        assertEquals(zapped, EveningPlayback.latest(4_000L))
        assertEquals(session, EveningPlayback.latest(3_000L + EveningRules.ARM_WINDOW_MS + 1))
        EveningPlayback.onMovieStart(zapped.slot.film.id, 5_000L)
        assertEquals(horror.key, EveningPlayback.lastPlayedKey.value)
        // Another movie ends the session but the tab still remembers the channel.
        EveningPlayback.onMovieStart(999L, 6_000L)
        assertEquals(horror.key, EveningPlayback.lastPlayedKey.value)
    }
}
