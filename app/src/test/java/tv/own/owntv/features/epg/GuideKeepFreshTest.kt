package tv.own.owntv.features.epg

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh

class GuideKeepFreshTest {
    private val hour = 3_600_000L
    private val now = 1_000 * hour

    @Test fun aGuideOlderThanSixHoursIsRefreshedEvenWithAutoRefreshOff() {
        assertTrue(GuideKeepFresh.due(EpgRefresh.OFF, now - 7 * hour, now))
        assertTrue(GuideKeepFresh.due(EpgRefresh(EpgAutoRefresh.STARTUP), now - 6 * hour, now))
        assertTrue(GuideKeepFresh.due(EpgRefresh(EpgAutoRefresh.HOURS_24), now - 6 * hour, now))
        assertFalse(GuideKeepFresh.due(EpgRefresh.OFF, now - 5 * hour, now))
    }
    @Test fun aShorterChosenIntervalStillCounts() {
        assertTrue(GuideKeepFresh.due(EpgRefresh(EpgAutoRefresh.HOURS_3), now - 3 * hour, now))
    }
    @Test fun aGuideNeverSyncedIsLeftAlone() {
        assertFalse(GuideKeepFresh.due(EpgRefresh(EpgAutoRefresh.HOURS_1), null, now))
    }
}
