package tv.own.owntv.core.coroutines

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B17: an exception left uncaught in `viewModelScope.launch` reaches the thread's uncaught-exception
 * handler and takes the whole app down. Every ViewModel launches through a scope with a handler
 * instead (`viewModelScope.loggingFailures(tag)`, or `launchCatching` where there is an error state
 * to show). This keeps a new bare launch from slipping back in.
 *
 * B27: the same holds for `stateIn`/`shareIn`/`launchIn` on the bare scope. They launch the flow's
 * collector there, so a Room query that throws (a closed or damaged database, a restore swapping
 * it) took the app down from any screen. They share the logging scope too, and so do the helpers a
 * ViewModel hands its scope to (B27b): the only use of the bare `viewModelScope` left is wrapping it.
 */
class ViewModelLaunchGuardTest {

    @Test
    fun noViewModelLaunchesOnTheBareViewModelScope() {
        val root = File("src/main/java")
        assertTrue("expected to run from the app module, cwd=${File(".").absolutePath}", root.isDirectory)
        // Any use of the bare scope other than wrapping it: launch, stateIn, cachedIn, or handing it to a
        // helper (B27b) all start work there without a handler.
        val bare = Regex("""\bviewModelScope\b(?!\.loggingFailures\b)""")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    val code = line.substringBefore("//").trimStart()
                    // KDoc and comments may name the pattern; only code counts.
                    if (code.startsWith("*") || code.startsWith("import ") || code.startsWith("/**") || !bare.containsMatchIn(code)) null
                    else "${file.relativeTo(root)}:${i + 1}"
                }
            }
            .toList()
        assertTrue(
            "Use a scope with a handler (viewModelScope.loggingFailures(tag)) instead of launching, stateIn, shareIn or launchIn on the bare viewModelScope:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
