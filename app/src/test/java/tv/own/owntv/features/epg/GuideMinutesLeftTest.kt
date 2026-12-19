package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The countdown on the guide's running programme: whole minutes, rounded up, only while on air. */
class GuideMinutesLeftTest {
    private val min = 60_000L
    private val start = 1_000_000_000L
    private val stop = start + 95 * min

    @Test fun exactMinutes() = assertEquals(31L, guideMinutesLeft(start, stop, stop - 31 * min))
    @Test fun partialMinuteRoundsUp() = assertEquals(31L, guideMinutesLeft(start, stop, stop - 30 * min - 1))
    @Test fun lastSecondsReadOneMinute() = assertEquals(1L, guideMinutesLeft(start, stop, stop - 1))
    @Test fun atStartTheWholeLength() = assertEquals(95L, guideMinutesLeft(start, stop, start))
    @Test fun overAnHourKeepsMinutes() = assertEquals(65L, guideMinutesLeft(start, stop, stop - 65 * min))
    @Test fun endedProgrammeHasNone() {
        assertNull(guideMinutesLeft(start, stop, stop))
        assertNull(guideMinutesLeft(start, stop, stop + min))
    }
    @Test fun upcomingProgrammeHasNone() = assertNull(guideMinutesLeft(start, stop, start - 1))
    @Test fun emptyIntervalHasNone() = assertNull(guideMinutesLeft(start, start, start))
}
