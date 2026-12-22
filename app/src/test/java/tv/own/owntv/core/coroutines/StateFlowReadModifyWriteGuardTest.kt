package tv.own.owntv.core.coroutines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * B29c guard: in the app, a MutableStateFlow is changed from its own current value only through
 * `update {}`. `_x.value = _x.value + y` reads and writes in two steps, and a write from another
 * coroutine in between is lost. Core has the same guard (B29b).
 */
class StateFlowReadModifyWriteGuardTest {
    private val pattern = Regex("""\b(_\w+)\.value\s*=\s*\1\.value\b""")

    @Test fun noStateFlowIsChangedFromItsOwnValueOutsideUpdate() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val files = root.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("no Kotlin sources found from ${File(".").absolutePath}", files.size > 100)
        val hits = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                "${file.path}:${i + 1}: ${line.trim()}".takeIf { pattern.containsMatchIn(line) }
            }
        }
        assertEquals("use MutableStateFlow.update {} instead:\n" + hits.joinToString("\n"), emptyList<String>(), hits)
    }

    @Test fun theGuardSeesThePattern() {
        assertTrue(pattern.containsMatchIn("_deletingIds.value = _deletingIds.value + source.id"))
        assertTrue(!pattern.containsMatchIn("_audioCount.value = _audioTrackList.value.size"))
    }
}
