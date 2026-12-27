package tv.own.owntv.features.live

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RecognizeInParallelTest {
    @Test fun keepsRowOrderForAFullPage() = runBlocking {
        val rows = (0 until 400).toList()
        assertEquals(rows.map { it * 3 }, recognizeInParallel(rows) { it * 3 })
    }

    @Test fun smallAndEmptyPagesStayInOrder() = runBlocking {
        assertEquals(emptyList<Int>(), recognizeInParallel(emptyList<Int>()) { it })
        assertEquals(listOf(2, 4, 6), recognizeInParallel(listOf(1, 2, 3)) { it * 2 })
    }

    @Test fun keepsNullsInPlace() = runBlocking {
        val rows = (0 until 401).toList()
        val result = recognizeInParallel(rows) { if (it % 7 == 0) null else "c$it" }
        assertEquals(rows.map { if (it % 7 == 0) null else "c$it" }, result)
    }
}
