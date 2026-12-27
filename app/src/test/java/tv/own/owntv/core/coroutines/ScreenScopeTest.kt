package tv.own.owntv.core.coroutines

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B35: a composable's own work goes through [rememberScreenScope], so a failed write never closes the app. */
class ScreenScopeTest {

    @Test
    fun aFailedSettingsWriteIsLoggedAndTheNextPressStillWorks() {
        val test = TestScope(StandardTestDispatcher())
        val composition = CoroutineScope(test.coroutineContext + Job())
        val logged = ArrayList<Throwable>()
        val scope = screenScope(composition, "Test") { _, error -> logged += error }
        scope.launch { throw IOException("settings file not writable") }
        var secondRan = false
        scope.launch { secondRan = true }
        test.advanceUntilIdle()
        assertEquals(1, logged.size)
        assertTrue(secondRan)
        assertTrue("the composition is untouched", composition.coroutineContext[Job]!!.isActive)
    }

    @Test
    fun leavingTheScreenStillCancelsItsWorkAndLogsNothing() {
        val test = TestScope(StandardTestDispatcher())
        val compositionJob = Job()
        val logged = ArrayList<Throwable>()
        val scope = screenScope(CoroutineScope(test.coroutineContext + compositionJob), "Test") { _, error -> logged += error }
        val work = scope.launch { awaitCancellation() }
        test.advanceUntilIdle()
        compositionJob.cancel()
        test.advanceUntilIdle()
        assertTrue(work.isCancelled)
        assertFalse(scope.coroutineContext[Job]!!.isActive)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun noComposableUsesTheBareRememberCoroutineScope() {
        val root = File("src/main/java")
        assertTrue("expected to run from the app module, cwd=${File(".").absolutePath}", root.isDirectory)
        val bare = Regex("""\brememberCoroutineScope\s*\(""")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "ScreenScope.kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    val code = line.substringBefore("//").trimStart()
                    if (code.startsWith("*") || code.startsWith("/**") || !bare.containsMatchIn(code)) null
                    else "${file.relativeTo(root)}:${i + 1}"
                }
            }
            .toList()
        assertTrue(
            "Use rememberScreenScope(tag) instead of rememberCoroutineScope(), so a failed write is logged instead of closing the app:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
