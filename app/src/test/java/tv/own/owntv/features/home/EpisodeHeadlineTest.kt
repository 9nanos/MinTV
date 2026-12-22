package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Test

class EpisodeHeadlineTest {
    @Test fun dropsSeriesAndEpisodeCode() =
        assertEquals("Bowing Out", episodeHeadline("Below Deck Mediterranean - S10E10 - Bowing Out", "Below Deck Mediterranean"))

    @Test fun dropsCodeWithoutSeriesPrefix() = assertEquals("Pilot", episodeHeadline("S01E01 - Pilot", "Show"))

    @Test fun keepsTitleWhenNothingIsLeft() =
        assertEquals("Show - S02E03", episodeHeadline("Show - S02E03", "Show"))

    @Test fun leavesPlainTitles() = assertEquals("Bowing Out", episodeHeadline("Bowing Out", "Below Deck"))

    @Test fun seriesMatchIgnoresCase() = assertEquals("Finale", episodeHeadline("below deck: S1E9: Finale", "Below Deck"))
}
