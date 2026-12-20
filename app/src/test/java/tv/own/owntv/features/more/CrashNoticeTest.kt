package tv.own.owntv.features.more

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CrashNoticeTest {

    private fun crash(stamp: String) = """
        OwnTV 0.25 (250)
        Google Chromecast · Android 14 (API 34)
        Crashed $stamp on thread "main"

        java.lang.IllegalStateException: boom
            at tv.own.owntv.features.home.HomeScreen.render(HomeScreen.kt:10)
    """.trimIndent()

    @Test
    fun noCrashMeansNoNotice() {
        assertNull(CrashNotice.unseenKey(null, null))
        assertNull(CrashNotice.unseenKey("   ", null))
    }

    @Test
    fun unrecognisableTextMeansNoNotice() {
        assertNull(CrashNotice.unseenKey("garbage\nmore garbage", null))
    }

    @Test
    fun aNewCrashIsShown() {
        assertEquals(
            "Crashed 2026-12-18 10:00:00 on thread \"main\"",
            CrashNotice.unseenKey(crash("2026-12-18 10:00:00"), null),
        )
    }

    @Test
    fun theSameCrashIsShownOnlyOnce() {
        val key = CrashNotice.unseenKey(crash("2026-12-18 10:00:00"), null)
        assertNull(CrashNotice.unseenKey(crash("2026-12-18 10:00:00"), key))
    }

    @Test
    fun aLaterCrashIsShownAgain() {
        val key = CrashNotice.unseenKey(crash("2026-12-18 10:00:00"), null)
        assertEquals(
            "Crashed 2026-12-19 08:30:00 on thread \"main\"",
            CrashNotice.unseenKey(crash("2026-12-19 08:30:00"), key),
        )
    }
}
