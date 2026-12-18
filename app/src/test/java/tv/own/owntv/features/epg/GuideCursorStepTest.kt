package tv.own.owntv.features.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** ◀ ▶ in a guide row: programme by programme, half an hour at a time across gaps, never out of the window. */
class GuideCursorStepTest {
    private val min = 60_000L
    private fun prog(startMin: Long, stopMin: Long, id: Long = startMin) =
        EpgProgrammeEntity(id = id, sourceId = 1, epgChannelId = "c", startMs = startMin * min, stopMs = stopMin * min, title = "P$startMin")

    // A 0–60, B 60–120, a two-hour hole, C 240–300; the window is 0–600 minutes.
    private val row = listOf(prog(0, 60), prog(60, 120), prog(240, 300))
    private fun step(cursorMin: Long, dir: Int, progs: List<EpgProgrammeEntity> = row) =
        cursorStep(progs, cursorMin * min, dir, 0, 600 * min) / min

    @Test fun `right moves to the next programme when it follows directly`() {
        assertEquals(60, step(10, +1))
    }

    @Test fun `right stops at the end of a programme before a long gap, then walks the gap in half hours`() {
        assertEquals(120, step(70, +1))
        assertEquals(150, step(120, +1))
        assertEquals(240, step(220, +1))
    }

    @Test fun `right past the last programme keeps walking in half hours`() {
        assertEquals(300, step(250, +1))
        assertEquals(330, step(300, +1))
    }

    @Test fun `left moves to the previous programme or half an hour into a gap`() {
        assertEquals(0, step(70, -1))
        assertEquals(210, step(250, -1))
        assertEquals(60, step(130, -1))
        assertEquals(170, step(200, -1))
    }

    @Test fun `the cursor is clamped to the window at both ends`() {
        assertEquals(0, step(10, -1))
        assertEquals(599, step(590, +1, emptyList()))
        assertEquals(0, step(0, -1, emptyList()))
    }

    @Test fun `an empty guide row steps in half hours and never fails`() {
        assertEquals(130, step(100, +1, emptyList()))
        assertEquals(70, step(100, -1, emptyList()))
    }

    @Test fun `duplicate and overlapping programmes from a feed still move the cursor forward`() {
        val dup = listOf(prog(0, 60, id = 1), prog(0, 60, id = 2), prog(30, 90, id = 3))
        assertEquals(60, step(10, +1, dup))
        assertEquals(90, step(60, +1, dup))
        assertEquals(0, step(60, -1, dup))
    }

    @Test fun `every step moves the cursor unless it is pinned at the window edge`() {
        val random = java.util.Random(42)
        repeat(200) {
            var t = 0L
            val progs = List(random.nextInt(12)) {
                val start = t + random.nextInt(90)
                val stop = start + 1 + random.nextInt(120)
                t = if (random.nextBoolean()) stop else start + 1
                prog(start, stop)
            }
            val cursor = random.nextInt(600).toLong() * min
            val right = cursorStep(progs, cursor, +1, 0, 600 * min)
            val left = cursorStep(progs, cursor, -1, 0, 600 * min)
            assertTrue(right > cursor || right == 600 * min - 1)
            assertTrue(left < cursor || left == 0L)
            assertTrue(right in 0 until 600 * min && left in 0 until 600 * min)
        }
    }
}
