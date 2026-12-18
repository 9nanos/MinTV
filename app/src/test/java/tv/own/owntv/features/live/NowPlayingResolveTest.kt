package tv.own.owntv.features.live

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NowPlayingResolveTest {
    @Test
    fun foundAndMissingIdsAreBothAnswered() = runTest {
        val result = resolveNowPlaying(listOf(1L, 2L)) { mapOf(1L to "News") }
        assertEquals(mapOf(1L to "News", 2L to null), result)
    }

    @Test
    fun aFailedLookupCountsAsNoGuide() = runTest {
        val result = resolveNowPlaying<String>(listOf(1L)) { error("guide broken") }
        assertEquals(mapOf<Long, String?>(1L to null), result)
    }

    @Test
    fun aCancelledLookupPublishesNothing() = runTest {
        val never = CompletableDeferred<Map<Long, String>>()
        var published = false
        val job = launch {
            resolveNowPlaying(listOf(1L, 2L)) { never.await() }
            published = true
        }
        runCurrent()
        job.cancel()
        runCurrent()
        assertFalse("a cancelled lookup must not mark its channels as having no guide", published)
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsRethrown() = runTest {
        resolveNowPlaying<String>(listOf(1L)) { throw CancellationException("superseded") }
    }
}
