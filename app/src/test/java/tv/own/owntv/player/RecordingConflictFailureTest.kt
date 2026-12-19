package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which playback failures count as "the provider refused a second stream" while recording. */
class RecordingConflictFailureTest {

    @Test
    fun `account in use is a session limit`() {
        assertTrue(isSessionLimitFailure(PlaybackFailure.AccountInUse))
    }

    @Test
    fun `stream unavailable counts while something records`() {
        assertTrue(isSessionLimitFailure(PlaybackFailure.StreamUnavailable(customUserAgentHint = false)))
        assertTrue(isSessionLimitFailure(PlaybackFailure.StreamUnavailable(customUserAgentHint = true)))
    }

    @Test
    fun `raw provider text carrying HTTP 458 counts`() {
        assertTrue(isSessionLimitFailure(PlaybackFailure.Raw("HTTP 458 Too many connections")))
        assertFalse(isSessionLimitFailure(PlaybackFailure.Raw("HTTP 404 Not Found")))
        assertFalse(isSessionLimitFailure(PlaybackFailure.Raw("")))
    }

    @Test
    fun `connection and decoder failures never blame the recording`() {
        val unrelated = listOf(
            PlaybackFailure.LostConnection, PlaybackFailure.NoInternet, PlaybackFailure.DecoderBusy,
            PlaybackFailure.DecoderExhausted, PlaybackFailure.Channel, PlaybackFailure.StreamLink,
            PlaybackFailure.NotStreaming, PlaybackFailure.FairPlay, PlaybackFailure.MpvStreamNeverStarted,
            PlaybackFailure.ExoPlay("ERROR_CODE_IO_BAD_HTTP_STATUS"), PlaybackFailure.ExoDecode("decoder"),
        )
        unrelated.forEach { assertFalse(it.toString(), isSessionLimitFailure(it)) }
    }
}
