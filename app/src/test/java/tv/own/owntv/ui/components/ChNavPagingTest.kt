package tv.own.owntv.ui.components

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutAction.JUMP_TO_FIRST
import tv.own.owntv.core.settings.RemoteShortcutAction.JUMP_TO_LAST
import tv.own.owntv.core.settings.RemoteShortcutAction.PAGE_TOWARD_FIRST
import tv.own.owntv.core.settings.RemoteShortcutAction.PAGE_TOWARD_LAST
import tv.own.owntv.core.settings.RemoteShortcutBinding
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.core.settings.RemoteShortcutPress

class ChNavPagingTest {

    private fun target(action: RemoteShortcutAction, current: Int, last: Int, longPress: Boolean = true) =
        pagingTarget(action, current, last, upSkip = 10, downSkip = 7, longPressEnabled = longPress)

    @Test
    fun `short presses skip by their own step sizes`() {
        assertEquals(20, target(PAGE_TOWARD_FIRST, current = 30, last = 100))
        assertEquals(37, target(PAGE_TOWARD_LAST, current = 30, last = 100))
    }

    @Test
    fun `skips stop at the ends instead of overshooting`() {
        assertEquals(0, target(PAGE_TOWARD_FIRST, current = 4, last = 100))
        assertEquals(100, target(PAGE_TOWARD_LAST, current = 97, last = 100))
    }

    @Test
    fun `nothing moves when already at the end`() {
        assertNull(target(PAGE_TOWARD_FIRST, current = 0, last = 100))
        assertNull(target(PAGE_TOWARD_LAST, current = 100, last = 100))
        assertNull(target(JUMP_TO_FIRST, current = 0, last = 100))
        assertNull(target(JUMP_TO_LAST, current = 100, last = 100))
    }

    @Test
    fun `long presses jump to the first and last item`() {
        assertEquals(0, target(JUMP_TO_FIRST, current = 50, last = 100))
        assertEquals(100, target(JUMP_TO_LAST, current = 50, last = 100))
    }

    @Test
    fun `jumps are ignored where long press is disabled, as on the huge All list`() {
        assertNull(target(JUMP_TO_FIRST, current = 50, last = 170_000, longPress = false))
        assertNull(target(JUMP_TO_LAST, current = 50, last = 170_000, longPress = false))
        // Short skips still work there.
        assertEquals(57, target(PAGE_TOWARD_LAST, current = 50, last = 170_000, longPress = false))
    }

    @Test
    fun `an empty list never jumps`() {
        for (action in listOf(PAGE_TOWARD_FIRST, PAGE_TOWARD_LAST, JUMP_TO_FIRST, JUMP_TO_LAST)) {
            assertNull(action.name, target(action, current = 0, last = -1))
        }
    }

    @Test
    fun `a stale focus index beyond the list is pulled back inside it`() {
        // The list shrank (filter, sync) while focus still pointed past its end.
        assertEquals(5, target(PAGE_TOWARD_LAST, current = 40, last = 5))
    }

    @Test
    fun `non paging actions produce no jump`() {
        assertNull(target(RemoteShortcutAction.OPEN_GUIDE, current = 3, last = 10))
        assertNull(target(RemoteShortcutAction.PREVIOUS_CHANNEL, current = 3, last = 10))
    }

    private fun bindingsFor(keyCode: Int) = RemoteShortcutBindings.defaults.filter { it.keyCode == keyCode }

    @Test
    fun `factory CH keys page on a tap and jump on a hold`() {
        val up = bindingsFor(KeyEvent.KEYCODE_CHANNEL_UP)
        assertEquals(PAGE_TOWARD_FIRST, pagingBindingFor(up, heldLong = false)?.action)
        assertEquals(JUMP_TO_FIRST, pagingBindingFor(up, heldLong = true)?.action)
        val down = bindingsFor(KeyEvent.KEYCODE_CHANNEL_DOWN)
        assertEquals(PAGE_TOWARD_LAST, pagingBindingFor(down, heldLong = false)?.action)
        assertEquals(JUMP_TO_LAST, pagingBindingFor(down, heldLong = true)?.action)
    }

    @Test
    fun `a hold on a key with only a short binding still runs it`() {
        val shortOnly = listOf(RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_RED, RemoteShortcutPress.SHORT, PAGE_TOWARD_LAST))
        assertEquals(PAGE_TOWARD_LAST, pagingBindingFor(shortOnly, heldLong = true)?.action)
    }

    @Test
    fun `a tap on a key with only a long binding does nothing`() {
        val longOnly = listOf(RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_RED, RemoteShortcutPress.LONG, JUMP_TO_LAST))
        assertNull(pagingBindingFor(longOnly, heldLong = false))
        assertEquals(JUMP_TO_LAST, pagingBindingFor(longOnly, heldLong = true)?.action)
    }
}
