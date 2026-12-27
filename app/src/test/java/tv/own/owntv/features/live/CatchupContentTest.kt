package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** E1c: the archive picker tells a failed read, a missing guide and an archive without a guide apart. */
class CatchupContentTest {
    @Test fun programmesAreListedWhenTheGuideHasThem() {
        assertEquals(CatchupContent.PROGRAMMES, catchupContent(programmes = 3, hasArchiveWindow = true, readFailed = false))
        assertEquals(CatchupContent.PROGRAMMES, catchupContent(programmes = 1, hasArchiveWindow = false, readFailed = false))
    }

    @Test fun anArchiveWithoutAGuideOffersTimesToJumpTo() {
        assertEquals(CatchupContent.JUMP_TIMES, catchupContent(programmes = 0, hasArchiveWindow = true, readFailed = false))
    }

    @Test fun noGuideAndNoArchiveWindowPointsToTheGuideMatch() {
        assertEquals(CatchupContent.NO_GUIDE, catchupContent(programmes = 0, hasArchiveWindow = false, readFailed = false))
    }

    @Test fun aFailedReadIsNeverShownAsAnEmptyGuide() {
        assertEquals(CatchupContent.READ_FAILED, catchupContent(programmes = 0, hasArchiveWindow = false, readFailed = true))
        assertEquals(CatchupContent.READ_FAILED, catchupContent(programmes = 0, hasArchiveWindow = true, readFailed = true))
    }
}
