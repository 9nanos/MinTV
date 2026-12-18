package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.nav.MainSection

class ShellRestoreTest {

    @Test
    fun `every section round-trips through its saved name`() {
        for (section in MainSection.entries) {
            assertEquals(section, ShellRestore.section(section.name, MainSection.HOME))
        }
    }

    @Test
    fun `nothing saved falls back`() {
        assertEquals(MainSection.HOME, ShellRestore.section(null, MainSection.HOME))
        assertEquals(MainSection.MORE, ShellRestore.section(null, MainSection.MORE))
    }

    @Test
    fun `a name that is no longer a section falls back instead of crashing`() {
        assertEquals(MainSection.HOME, ShellRestore.section("REMOVED_SECTION", MainSection.HOME))
        assertEquals(MainSection.HOME, ShellRestore.section("", MainSection.HOME))
    }

    @Test
    fun `no app-icon entry does nothing`() {
        assertEquals(AppEntryAction.NONE, appEntryAction(0, recreated = false, firstRun = true))
        assertEquals(AppEntryAction.NONE, appEntryAction(0, recreated = true, firstRun = true))
    }

    @Test
    fun `a recreated activity keeps its restored tab on its first entry signal`() {
        assertEquals(AppEntryAction.KEEP_RESTORED, appEntryAction(1, recreated = true, firstRun = true))
    }

    @Test
    fun `a cold start or a later app-icon entry resets to Home`() {
        assertEquals(AppEntryAction.RESET_TO_HOME, appEntryAction(1, recreated = false, firstRun = true))
        assertEquals(AppEntryAction.RESET_TO_HOME, appEntryAction(2, recreated = true, firstRun = false))
        assertEquals(AppEntryAction.RESET_TO_HOME, appEntryAction(2, recreated = false, firstRun = false))
    }
}
