package tv.own.owntv.core.coroutines

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B34: plain `runCatching` catches every [Throwable], so around a suspend call it swallows the
 * `CancellationException` that leaving a screen sends. The coroutine then carries on as if nothing
 * happened: it writes a stale result, moves focus on a screen that is gone, or keeps a closing
 * screen's database read running. `runCatchingCancellable` catches the same failures but lets
 * cancellation through.
 *
 * A source scan cannot know which calls suspend, so this looks for the calls that always or usually do
 * (delay, withContext, await, withTimeout, a flow's first, a Dao call, emit, collect, send/receive, join)
 * inside a `runCatching { … }` block. A non-suspending call it flags is harmless to convert: the
 * cancellable version is inline and catches the same exceptions.
 */
class RunCatchingCancellationGuardTest {

    @Test
    fun noPlainRunCatchingAroundSuspendCalls() {
        val root = File("src/main/java")
        assertTrue("expected to run from the app module, cwd=${File(".").absolutePath}", root.isDirectory)
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> offendersIn(file.readText()).map { line -> "${file.relativeTo(root)}:$line" } }
            .toList()
        assertTrue(
            "Use runCatchingCancellable instead of runCatching around suspend calls, so cancellation still stops the work:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun theScanFindsSuspendCallsInsideTheBlockOnly() {
        assertTrue(offendersIn("val x = runCatching { dao.load(1) }").isNotEmpty())
        assertTrue(offendersIn("runCatching {\n  delay(150)\n  focus.requestFocus()\n}").isNotEmpty())
        assertTrue(offendersIn("runCatchingCancellable { dao.load(1) }").isEmpty())
        assertTrue(offendersIn("runCatching { parse(text) }\ndelay(10)").isEmpty())
    }

    private fun offendersIn(source: String): List<Int> =
        BLOCK_START.findAll(source).mapNotNull { start ->
            var depth = 1
            var i = start.range.last + 1
            while (depth > 0 && i < source.length) {
                when (source[i]) { '{' -> depth++; '}' -> depth-- }
                i++
            }
            val body = source.substring(start.range.last + 1, (i - 1).coerceAtLeast(start.range.last + 1))
            if (SUSPEND_CALL.containsMatchIn(body)) source.substring(0, start.range.first).count { it == '\n' } + 1 else null
        }.toList()

    private companion object {
        val BLOCK_START = Regex("""\brunCatching\s*\{""")
        val SUSPEND_CALL = Regex(
            """\bdelay\(|withContext\(|\.await\(|withTimeout|suspendCancellableCoroutine|\.first\(\)|\.firstOrNull\(\)|\.single\(\)|Dao\.\w+\(|dao\.\w+\(|\.emit\(|\.collect\b|\.join\(\)|\.send\(|\.receive\(""",
        )
    }
}
