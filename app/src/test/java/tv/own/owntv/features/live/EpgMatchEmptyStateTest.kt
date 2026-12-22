package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** E1c: the Match EPG picker tells a failed read, an empty search and a missing guide apart. */
class EpgMatchEmptyStateTest {
    @Test fun aTypedSearchThatFoundNothingOffersToClearIt() {
        assertEquals(EpgMatchEmpty.NOTHING_FOUND, epgMatchEmptyState("svt1", readFailed = false))
    }

    @Test fun noSearchAndNoChannelsMeansNoGuideData() {
        assertEquals(EpgMatchEmpty.NO_GUIDE, epgMatchEmptyState("", readFailed = false))
        assertEquals(EpgMatchEmpty.NO_GUIDE, epgMatchEmptyState("   ", readFailed = false))
    }

    @Test fun aFailedReadWinsOverTheSearch() {
        assertEquals(EpgMatchEmpty.READ_FAILED, epgMatchEmptyState("svt1", readFailed = true))
        assertEquals(EpgMatchEmpty.READ_FAILED, epgMatchEmptyState("", readFailed = true))
    }
}
