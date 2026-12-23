package tv.own.owntv.features.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/** E1d: the playlist-guide picker tells a failed read apart from "no playlist has a guide". */
class PlaylistGuidesReadTest {
    @Test fun aReadThatWorksGivesTheGuides() = runTest {
        assertEquals(listOf("a", "b"), readPlaylistGuides { listOf("a", "b") })
    }

    @Test fun noPlaylistWithAGuideIsAnEmptyListNotAFailure() = runTest {
        assertEquals(emptyList<String>(), readPlaylistGuides { emptyList<String>() })
    }

    @Test fun aFailedReadIsNull() = runTest {
        assertNull(readPlaylistGuides<String> { throw IllegalStateException("database closed") })
    }

    @Test fun closingThePickerStillCancelsTheRead() = runTest {
        try {
            readPlaylistGuides<String> { throw CancellationException("picker closed") }
            fail("cancellation must not be swallowed")
        } catch (_: CancellationException) {
        }
    }
}
