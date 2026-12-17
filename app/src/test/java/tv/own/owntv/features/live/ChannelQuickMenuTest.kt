package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelQuickMenuTest {
    private val later = SwedishProgramme(1, "Rapport", 2_000, 3_000)

    @Test fun `without the channel row only play, sources and hide are offered`() {
        assertEquals(listOf(QuickAction.PLAY, QuickAction.SOURCES, QuickAction.HIDE), quickActions(false, later, 1_000))
    }

    @Test fun `a programme still to come can be reminded`() {
        assertEquals(listOf(QuickAction.PLAY, QuickAction.SOURCES, QuickAction.FAVORITE, QuickAction.REMIND, QuickAction.RECORD, QuickAction.HIDE),
            quickActions(true, later, 1_000))
    }

    @Test fun `no reminder for a programme that has started, has no title or is missing`() {
        assertEquals(false, QuickAction.REMIND in quickActions(true, later, 2_000))
        assertEquals(false, QuickAction.REMIND in quickActions(true, later.copy(title = " "), 1_000))
        assertEquals(false, QuickAction.REMIND in quickActions(true, null, 1_000))
    }

    @Test fun `every row has its own test tag`() {
        assertEquals(QuickAction.entries.size, QuickAction.entries.map { it.tag }.toSet().size)
    }
}
