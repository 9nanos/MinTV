package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PatientRetryTest {
    @Test fun aChannelDownAtTheProviderKeepsTrying() {
        assertTrue(PatientRetry.keepsTrying(PlaybackFailure.LostConnection, isLive = true))
        assertTrue(PatientRetry.keepsTrying(PlaybackFailure.NoInternet, isLive = true))
        assertTrue(PatientRetry.keepsTrying(PlaybackFailure.Channel, isLive = true))
        assertTrue(PatientRetry.keepsTrying(PlaybackFailure.NotStreaming, isLive = true))
        assertTrue(PatientRetry.keepsTrying(PlaybackFailure.StreamUnavailable(customUserAgentHint = false), isLive = true))
    }

    @Test fun filmsAndEpisodesKeepTheirErrorScreen() {
        assertFalse(PatientRetry.keepsTrying(PlaybackFailure.LostConnection, isLive = false))
    }

    @Test fun failuresThatWouldRepeatOnEveryAttemptDoNotRetry() {
        // A recording holds the account's only stream: retrying would just fail again (RecordingConflict).
        assertFalse(PatientRetry.keepsTrying(PlaybackFailure.AccountInUse, isLive = true))
        assertFalse(PatientRetry.keepsTrying(PlaybackFailure.DecoderExhausted, isLive = true))
        assertFalse(PatientRetry.keepsTrying(PlaybackFailure.FileCorrupt, isLive = true))
        assertFalse(PatientRetry.keepsTrying(PlaybackFailure.ExoDecode("4003"), isLive = true))
        assertFalse(PatientRetry.keepsTrying(null, isLive = true))
    }

    @Test fun firstQuickThenTwiceAMinuteWhileTheRemoteIsInUse() {
        assertEquals(15_000L, PatientRetry.delayMs(attempt = 1, sinceLastKeyMs = 0L))
        assertEquals(30_000L, PatientRetry.delayMs(attempt = 2, sinceLastKeyMs = 0L))
        assertEquals(30_000L, PatientRetry.delayMs(attempt = 50, sinceLastKeyMs = 60_000L))
    }

    @Test fun aboutOnceAMinuteOnceTheRemoteHasBeenLeftAlone() {
        assertEquals(60_000L, PatientRetry.delayMs(attempt = 1, sinceLastKeyMs = PatientRetry.IDLE_AFTER_MS))
        assertEquals(60_000L, PatientRetry.delayMs(attempt = 9, sinceLastKeyMs = 3 * 60 * 60_000L))
    }

    @Test fun aMissingChannelSaysItSeemsGoneAfterHalfAnHourButKeepsTryingOnceAMinute() {
        val half = PatientRetry.GONE_AFTER_MS
        assertFalse(PatientRetry.seemsGone(PlaybackFailure.Channel, half - 1))
        assertTrue(PatientRetry.seemsGone(PlaybackFailure.Channel, half))
        assertTrue(PatientRetry.seemsGone(PlaybackFailure.StreamUnavailable(customUserAgentHint = false), 2 * half))
        // The line or the box, not the channel: never called gone.
        assertFalse(PatientRetry.seemsGone(PlaybackFailure.LostConnection, 10 * half))
        assertFalse(PatientRetry.seemsGone(PlaybackFailure.NoInternet, 10 * half))
        assertEquals(60_000L, PatientRetry.delayMs(attempt = 2, sinceLastKeyMs = 0L, seemsGone = true))
    }

    @Test fun neverGivesUp() {
        // No attempt number ends the schedule: every delay is a finite, positive wait.
        for (attempt in 1..1_000) assertTrue(PatientRetry.delayMs(attempt, 0L) in 1L..PatientRetry.IDLE_DELAY_MS)
    }
}
