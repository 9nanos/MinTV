package tv.own.owntv.features.home

import androidx.compose.runtime.snapshots.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowFocusMemoryTest {
    @Test
    fun steppingAlongTheRowDoesNotTouchTheEntryState() {
        val memory = RowFocusMemory("a")
        var reads = 0
        val observer: (Any) -> Unit = { reads++ }
        val snapshot = Snapshot.takeMutableSnapshot(readObserver = observer)
        snapshot.enter { memory.focus("b"); memory.focus("c") }
        snapshot.apply().check()
        snapshot.dispose()
        assertEquals(0, reads)
        assertEquals("c", memory.focused)
        assertEquals("a", memory.entry)
    }

    @Test
    fun leavingTheRowMovesTheEntryCardOnce() {
        val memory = RowFocusMemory("a")
        memory.focus("c")
        assertTrue(memory.commit())
        assertEquals("c", memory.entry)
        assertFalse(memory.commit())
    }

    @Test
    fun setMovesBothKeys() {
        val memory = RowFocusMemory("a")
        memory.focus("b")
        memory.set("d")
        assertEquals("d", memory.focused)
        assertEquals("d", memory.entry)
        assertFalse(memory.commit())
    }

    @Test
    fun aRemovedCardHandsFocusToItsNeighbour() {
        val memory = RowFocusMemory("b")
        memory.focus("c")
        memory.follow(listOf("a", "b", "c", "d"), listOf("a", "b", "d"))
        assertEquals("d", memory.focused)
        assertEquals("b", memory.entry)
    }

    @Test
    fun noMemoryStartsOnTheFirstCard() {
        val memory = RowFocusMemory(null)
        memory.follow(emptyList(), listOf("x", "y"))
        assertEquals("x", memory.focused)
        assertEquals("x", memory.entry)
    }
}
