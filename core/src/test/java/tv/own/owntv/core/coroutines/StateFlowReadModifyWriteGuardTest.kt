package tv.own.owntv.core.coroutines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * B29b guard: a MutableStateFlow is changed from its own current value only through `update {}`.
 *
 * `_x.value = _x.value.map { … }` reads and writes in two steps; a write from another thread in
 * between (mpv's event thread refreshing the track list, a login finishing on IO) is lost without a
 * trace. B29 fixed the shared registries; this keeps the pattern from coming back anywhere in Core.
 */
class StateFlowReadModifyWriteGuardTest {
    private val pattern = Regex("""\b(_\w+)\.value\s*=\s*\1\.value\b""")

    @Test fun noStateFlowIsChangedFromItsOwnValueOutsideUpdate() {
        val roots = listOf(File("src/main/java"), File("../player-core/src/main/java"))
        val files = roots.filter { it.isDirectory }.flatMap { root -> root.walkTopDown().filter { it.extension == "kt" }.toList() }
        assertTrue("no Kotlin sources found from ${File(".").absolutePath}", files.size > 100)
        val hits = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                "${file.path}:${i + 1}: ${line.trim()}".takeIf { pattern.containsMatchIn(line) }
            }
        }
        assertEquals("use MutableStateFlow.update {} instead:\n" + hits.joinToString("\n"), emptyList<String>(), hits)
    }

    @Test fun theGuardSeesThePattern() {
        assertTrue(pattern.containsMatchIn("        _subTrackList.value = _subTrackList.value.map { it }"))
        assertTrue(pattern.containsMatchIn("_sessions.value = _sessions.value - profileId"))
        assertTrue(!pattern.containsMatchIn("_audioCount.value = _audioTrackList.value.size"))
    }
}
