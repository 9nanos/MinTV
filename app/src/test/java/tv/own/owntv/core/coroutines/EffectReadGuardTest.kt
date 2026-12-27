package tv.own.owntv.core.coroutines

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B36: an exception thrown inside `LaunchedEffect { … }` or `produceState { … }` reaches the composition and
 * closes the app. A database or settings read there (a closed or damaged database, an unreadable
 * DataStore file) must handle its failure: `readOrNull`, `runCatchingCancellable`, `loggingReadFailures`,
 * a `try`, or a `B36:` note saying why the call cannot throw.
 *
 * Covers direct reads (a Dao, a store, the settings repository, another repository, a flow's `first()`
 * after a call) and a value taken from a ViewModel call (`x = vm.read(…)`): a scan cannot see whether the
 * ViewModel method catches, so one that does says so with a `B36:` note at the call.
 */
class EffectReadGuardTest {

    @Test
    fun effectsHandleTheirOwnReadFailures() {
        val root = File("src/main/java")
        assertTrue("expected to run from the app module, cwd=${File(".").absolutePath}", root.isDirectory)
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> offendersIn(file.readText()).map { "${file.relativeTo(root)}:$it" } }
            .toList()
        assertTrue(
            "Handle the read's failure inside the effect (readOrNull, runCatchingCancellable, loggingReadFailures), " +
                "or note with B36: why it cannot throw:\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    /**
     * A flow built for one screen and collected straight into state, `remember(key) { vm.read(key) }
     * .collectAsStateWithLifecycle(…)`, throws into the composition just the same (B28). It needs
     * `loggingReadFailures`, or a `B36:` note saying why it cannot throw (settings flows catch their own).
     */
    @Test
    fun rememberedFlowsHandleTheirOwnReadFailures() {
        val root = File("src/main/java")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                val text = file.readText()
                REMEMBERED_FLOW.findAll(text)
                    .filterNot { HANDLED.containsMatchIn(it.groupValues[1]) }
                    .map { "${file.relativeTo(root)}:${text.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }
            }
            .toList()
        assertTrue("Add loggingReadFailures(tag) to the remembered flow, or note with B36: why it cannot throw:\n" +
            offenders.joinToString("\n"), offenders.isEmpty())
        assertTrue(REMEMBERED_FLOW.containsMatchIn("remember(k) { vm.page(k) }.collectAsStateWithLifecycle(null)"))
    }

    @Test
    fun theScanSeesDirectReadsOnly() {
        assertTrue(offendersIn("LaunchedEffect(p) { hidden = store.hidden(p) }").isNotEmpty())
        assertTrue(offendersIn("LaunchedEffect(Unit) { x = settings.activeProfileId.first() }").isNotEmpty())
        assertTrue(offendersIn("produceState(null) { value = channelDao.count() }").isNotEmpty())
        assertTrue(offendersIn("LaunchedEffect(p) { hidden = readOrNull { store.hidden(p) } }").isEmpty())
        assertTrue(offendersIn("LaunchedEffect(p) { focus.requestFocus(); v = list.first() }").isEmpty())
        assertTrue(offendersIn("LaunchedEffect(p) { settingsVm.setKeys(k) }").isEmpty())
        assertTrue(offendersIn("produceState(false, s) { value = vm.isInHistory(s) }").isNotEmpty())
        assertTrue(offendersIn("produceState(false, s) { value = readOrNull { vm.isInHistory(s) } ?: false }").isEmpty())
        assertTrue("a package path is not a read", offendersIn("LaunchedEffect(p) { x = tv.own.owntv.features.settings.ROWS }").isEmpty())
    }

    private fun offendersIn(source: String): List<Int> = EFFECT.findAll(source).mapNotNull { start ->
        var depth = 1
        var i = start.range.last + 1
        while (depth > 0 && i < source.length) {
            when (source[i]) { '{' -> depth++; '}' -> depth-- }
            i++
        }
        val body = source.substring(start.range.last + 1, (i - 1).coerceAtLeast(start.range.last + 1))
        if (READ.containsMatchIn(body) && !HANDLED.containsMatchIn(body)) source.substring(0, start.range.first).count { it == '\n' } + 1 else null
    }.toList()

    private companion object {
        val EFFECT = Regex("""\b(LaunchedEffect|produceState)\b[^{\n]*\{""")
        val READ = Regex(
            """(?<![.\w])\w*[Dd]ao\.\w+\(|(?<![.\w])(store|\w+Store)\.\w+\(|(?<![.\w])settings(Repo|Repository)?\.\w+|(?<![.\w])\w*Repository\.\w+\(|\)\.first\(\)|=\s*\w*(vm|Vm|ViewModel)\.\w+\(|=\s*\w*(vm|Vm|ViewModel)\.\w+\s*\{""",
        )
        val REMEMBERED_FLOW = Regex("""remember\([^)]*\)\s*\{([^{}]*)\}\s*\.collectAsState""")
        val HANDLED = Regex("""readOrNull|runCatching|loggingReadFailures|try\s*\{|launchCatching|B36:""")
    }
}
