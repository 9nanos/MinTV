package tv.own.owntv.features.search

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RevealPositionTest {
    /** A list of ids 0 until [size], served in pages of the requested size; [loads] counts reads. */
    private class Ids(private val size: Int, private val failAt: Int? = null) : PagingSource<Int, Long>() {
        var loads = 0
        override fun getRefreshKey(state: PagingState<Int, Long>): Int? = null
        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Long> {
            loads++
            val offset = params.key ?: 0
            if (offset == failAt) return LoadResult.Error(IllegalStateException("read failed"))
            val end = minOf(size, offset + params.loadSize)
            val data = (offset until end).map { it.toLong() }
            return LoadResult.Page(data, prevKey = null, nextKey = if (end < size) end else null)
        }
    }

    @Test fun findsARowOnTheFirstPage() = runBlocking {
        val source = Ids(50)
        assertEquals(42, source.positionOf(42L, { it }))
        assertEquals(1, source.loads)
    }

    @Test fun pagesOnUntilTheRowIsFound() = runBlocking {
        val source = Ids(3_500)
        assertEquals(2_345, source.positionOf(2_345L, { it }))
        assertEquals(3, source.loads)
    }

    @Test fun aMissingRowIsNullAfterTheLastPage() = runBlocking {
        val source = Ids(2_500)
        assertNull(source.positionOf(9_999L, { it }))
        assertEquals(3, source.loads)
    }

    @Test fun aFailedReadIsNull() = runBlocking {
        assertNull(Ids(3_000, failAt = 1_000).positionOf(2_500L, { it }))
    }

    @Test fun stopsAtMaxRows() = runBlocking {
        val source = Ids(10_000)
        assertNull(source.positionOf(5_000L, { it }, maxRows = 2_000))
        assertEquals(2, source.loads)
    }

    @Test fun anEmptyListIsNull() = runBlocking {
        assertNull(Ids(0).positionOf(0L, { it }))
    }
}
