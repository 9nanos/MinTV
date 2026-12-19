package tv.own.owntv.core.coroutines

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B17: an exception left uncaught in `viewModelScope.launch` reaches the thread's uncaught-exception
 * handler and takes the whole app down. Every ViewModel launches through a scope with a handler
 * instead (`viewModelScope.loggingFailures(tag)`, or `launchCatching` where there is an error state
 * to show). This keeps a new bare launch from slipping back in.
 */
class ViewModelLaunchGuardTest {

    @Test
    fun noViewModelLaunchesOnTheBareViewModelScope() {
        val root = File("src/main/java")
        assertTrue("expected to run from the app module, cwd=${File(".").absolutePath}", root.isDirectory)
        val bare = Regex("""\bviewModelScope\.launch\b""")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    val code = line.substringBefore("//").trimStart()
                    // KDoc and comments may name the pattern; only code counts.
                    if (code.startsWith("*") || !bare.containsMatchIn(code)) null
                    else "${file.relativeTo(root)}:${i + 1}"
                }
            }
            .toList()
        assertTrue(
            "Use a scope with a handler (viewModelScope.loggingFailures(tag)) instead of a bare viewModelScope.launch:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
