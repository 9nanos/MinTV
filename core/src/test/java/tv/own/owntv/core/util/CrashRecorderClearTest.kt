package tv.own.owntv.core.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CrashRecorderClearTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun clearDeletesTheRecordedCrash() {
        val filesDir = tmp.newFolder("files")
        val crash = File(File(filesDir, "diagnostics"), "last_crash.txt").apply {
            parentFile?.mkdirs()
            writeText("Crashed 2026-12-18 10:00:00 on thread \"main\"")
        }

        assertTrue(CrashRecorder.clearIn(filesDir))
        assertFalse(crash.exists())
    }

    @Test
    fun clearWithoutACrashIsFine() {
        assertTrue(CrashRecorder.clearIn(tmp.newFolder("empty")))
    }

    @Test
    fun clearLeavesTheRestOfTheDiagnosticsAlone() {
        val filesDir = tmp.newFolder("files")
        val dir = File(filesDir, "diagnostics").apply { mkdirs() }
        File(dir, "last_crash.txt").writeText("x")
        val other = File(dir, "playback_errors.json").apply { writeText("[]") }

        assertTrue(CrashRecorder.clearIn(filesDir))
        assertTrue(other.exists())
    }
}
