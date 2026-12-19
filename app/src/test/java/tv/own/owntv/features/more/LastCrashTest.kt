package tv.own.owntv.features.more

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class LastCrashTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun recorded(trace: String) = """
        OwnTV 0.25.1 (251)
        Google Chromecast · Android 14 (API 34)
        Crashed 2026-12-18 10:15:30 on thread "main"

    """.trimIndent() + "\n" + trace + "\n--- live diagnostics leading up to the crash ---\nzap 1\n"

    @Test
    fun readsHeadlineTimeAndOwnFrame() {
        val crash = parseLastCrash(
            recorded(
                """
                java.lang.IllegalStateException: Profile missing
                	at androidx.compose.runtime.Recomposer.run(Recomposer.kt:10)
                	at tv.own.owntv.features.home.HomeViewModel.load(HomeViewModel.kt:42)
                	at tv.own.owntv.MainActivity.onCreate(MainActivity.kt:7)
                """.trimIndent(),
            ),
            utc,
        )!!
        assertEquals("IllegalStateException: Profile missing", crash.headline)
        assertEquals(1_797_588_930_000L, crash.atMs)
        assertEquals("tv.own.owntv.features.home.HomeViewModel.load(HomeViewModel.kt:42)", crash.ownFrame)
    }

    @Test
    fun causedByNamesTheRealReason() {
        val crash = parseLastCrash(
            recorded(
                """
                java.lang.RuntimeException: Unable to start activity
                	at android.app.ActivityThread.main(ActivityThread.java:1)
                Caused by: java.lang.NullPointerException: channel was null
                	at tv.own.owntv.player.Engine.play(Engine.kt:3)
                """.trimIndent(),
            ),
            utc,
        )!!
        assertEquals("NullPointerException: channel was null", crash.headline)
        assertEquals("tv.own.owntv.player.Engine.play(Engine.kt:3)", crash.ownFrame)
    }

    @Test
    fun messageWithDotsAndNoOwnFrameIsKept() {
        val crash = parseLastCrash(recorded("java.lang.OutOfMemoryError: Failed to allocate 1.5 MB"), utc)!!
        assertEquals("OutOfMemoryError: Failed to allocate 1.5 MB", crash.headline)
        assertNull(crash.ownFrame)
    }

    @Test
    fun brokenStampStillGivesARow() {
        val text = "OwnTV x\nCrashed 2026-13-45 99:00:00 on thread \"main\"\n\njava.lang.Error\n"
        val crash = parseLastCrash(text, utc)!!
        assertEquals("Error", crash.headline)
        assertNull(crash.atMs)
    }

    @Test
    fun nothingRecordedGivesNoRow() {
        assertNull(parseLastCrash(null))
        assertNull(parseLastCrash("   "))
        assertNull(parseLastCrash("just some text\nwithout a crash line"))
        assertNull(parseLastCrash("Crashed 2026-12-18 10:15:30 on thread \"main\"\n\n"))
    }
}
