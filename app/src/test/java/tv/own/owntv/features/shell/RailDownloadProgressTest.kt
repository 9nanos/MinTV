package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.model.MediaType

class RailDownloadProgressTest {

    private fun download(done: Long, total: Long) = DownloadEntity(
        profileId = 1L,
        mediaType = MediaType.MOVIE,
        itemId = 1L,
        title = "t",
        streamUrl = "http://example.invalid/x",
        status = DownloadStatus.RUNNING,
        downloadedBytes = done,
        totalBytes = total,
    )

    @Test
    fun `nothing running or no known size shows no percentage`() {
        assertNull(runningDownloadProgress(emptyList()))
        assertNull(runningDownloadProgress(listOf(download(done = 500, total = 0))))
    }

    @Test
    fun `one download reports its own share`() {
        assertEquals(0.25f, runningDownloadProgress(listOf(download(done = 250, total = 1_000)))!!, 0.0001f)
    }

    @Test
    fun `several downloads are weighted by size`() {
        val progress = runningDownloadProgress(listOf(download(done = 100, total = 100), download(done = 0, total = 300)))
        assertEquals(0.25f, progress!!, 0.0001f)
    }

    @Test
    fun `a download of unknown length does not push the total past 100 percent`() {
        // Before: (500 + 2_000) / 1_000 = 250 %.
        val progress = runningDownloadProgress(listOf(download(done = 500, total = 1_000), download(done = 2_000, total = 0)))
        assertEquals(0.5f, progress!!, 0.0001f)
    }

    @Test
    fun `an overrun or negative counter is held inside 0 to 100 percent`() {
        assertEquals(1f, runningDownloadProgress(listOf(download(done = 1_200, total = 1_000)))!!, 0.0001f)
        assertEquals(0f, runningDownloadProgress(listOf(download(done = -5, total = 1_000)))!!, 0.0001f)
    }

    @Test
    fun `multi gigabyte sizes do not overflow`() {
        val big = 8L * 1024 * 1024 * 1024
        assertEquals(0.5f, runningDownloadProgress(listOf(download(done = big / 2, total = big), download(done = big / 2, total = big)))!!, 0.0001f)
    }
}
