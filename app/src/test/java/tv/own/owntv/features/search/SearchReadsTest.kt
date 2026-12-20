package tv.own.owntv.features.search

import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SearchReadsTest {

    @Test
    fun aReadThatWorksIsReturned() = runTest {
        assertEquals(listOf(1, 2), searchRead("popular", emptyList<Int>(), log = { _, _ -> }) { listOf(1, 2) })
    }

    @Test
    fun anUnreadableDatabaseGivesTheFallbackAndIsLogged() = runTest {
        val logged = mutableListOf<String>()
        val result = searchRead("popular", emptyList<Int>(), log = { what, _ -> logged += what }) {
            throw SQLiteException("database disk image is malformed")
        }
        assertTrue(result.isEmpty())
        assertEquals(listOf("popular"), logged)
    }

    @Test
    fun cancellationIsThrownOn() = runTest {
        try {
            searchRead("popular", emptyList<Int>(), log = { _, _ -> fail("cancellation is not a failure") }) {
                throw CancellationException("left Search")
            }
            fail("expected cancellation")
        } catch (_: CancellationException) {
        }
    }
}
