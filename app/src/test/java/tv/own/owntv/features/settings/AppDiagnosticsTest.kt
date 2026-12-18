package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.epg.EpgSource

class AppDiagnosticsTest {
    private val now = 1_000_000_000_000L
    private val min = 60_000L

    @Test fun ageBuckets() {
        assertEquals(DiagnosticAge.Never, diagnosticAge(null, now))
        assertEquals(DiagnosticAge.Never, diagnosticAge(0, now))
        assertEquals(DiagnosticAge.JustNow, diagnosticAge(now - 30_000, now))
        assertEquals(DiagnosticAge.JustNow, diagnosticAge(now + 10 * min, now))
        assertEquals(DiagnosticAge.Minutes(1), diagnosticAge(now - min, now))
        assertEquals(DiagnosticAge.Minutes(59), diagnosticAge(now - 59 * min - 59_000, now))
        assertEquals(DiagnosticAge.Hours(1), diagnosticAge(now - 60 * min, now))
        assertEquals(DiagnosticAge.Hours(3), diagnosticAge(now - 3 * 60 * min - 5 * min, now))
        assertEquals(DiagnosticAge.Hours(47), diagnosticAge(now - 47 * 60 * min, now))
        assertEquals(DiagnosticAge.Days(2), diagnosticAge(now - 48 * 60 * min, now))
        assertEquals(DiagnosticAge.Days(10), diagnosticAge(now - 10 * 24 * 60 * min, now))
    }

    @Test fun latestGuideSyncIsNewestSuccess() {
        assertNull(latestGuideSync(emptyList()))
        assertNull(latestGuideSync(listOf(EpgSource(-1, "a", "u"))))
        val sources = listOf(
            EpgSource(-1, "a", "u", lastSyncAt = 5),
            EpgSource(-2, "b", "u", lastSyncAt = 9, lastError = "x"),
            EpgSource(-3, "c", "u"),
        )
        assertEquals(9L, latestGuideSync(sources))
    }

    @Test fun playlistHealthStates() {
        assertEquals(SourceHealth.NOT_SYNCED, playlistHealth(null, true, 0))
        assertEquals(SourceHealth.EMPTY, playlistHealth(1, true, 0))
        assertEquals(SourceHealth.OK, playlistHealth(1, false, 0))
        assertEquals(SourceHealth.OK, playlistHealth(1, true, 12))
    }

    @Test fun guideHealthStates() {
        assertEquals(SourceHealth.ERROR, guideHealth(1, "timeout"))
        assertEquals(SourceHealth.ERROR, guideHealth(null, "timeout"))
        assertEquals(SourceHealth.NOT_SYNCED, guideHealth(null, null))
        assertEquals(SourceHealth.OK, guideHealth(1, null))
    }

    @Test fun problemsListedFirstKeepingOrder() {
        val a = SourceDiagnostic("a", false, SourceHealth.OK, 3)
        val b = SourceDiagnostic("b", true, SourceHealth.ERROR, null)
        val c = SourceDiagnostic("c", false, SourceHealth.OK, 1)
        val d = SourceDiagnostic("d", false, SourceHealth.NOT_SYNCED, 0)
        assertEquals(listOf(b, d, a, c), orderForDisplay(listOf(a, b, c, d)))
    }
}
