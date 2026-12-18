package tv.own.owntv.perf

import org.junit.Assert.assertEquals
import org.junit.Test

class PreOnCreateTimelineTest {
    @Test
    fun offsetsAreNegativeAndInStartOrder() {
        assertEquals(
            listOf(
                "process-requested @-900ms",
                "process-start @-700ms",
                "attach-base-context @-120ms",
                "providers-start @-40ms",
            ),
            PreOnCreateTimeline.lines(1_000L, 100L, 300L, 880L, 960L),
        )
    }

    @Test
    fun unknownOrLaterTimesAreLeftOut() {
        // Below API 33 there is no request time; a time after onCreate cannot be a pre-onCreate step.
        assertEquals(
            listOf("process-start @-500ms"),
            PreOnCreateTimeline.lines(1_000L, 0L, 500L, 0L, 1_200L),
        )
    }

    @Test
    fun labelsMatchTheStartupAbParser() {
        val parser = Regex("([a-z-]+) @(-?[0-9]+)ms")
        for (line in PreOnCreateTimeline.lines(1_000L, 1L, 2L, 3L, 4L)) {
            assertEquals(line, parser.matchEntire(line)?.value)
        }
    }
}
