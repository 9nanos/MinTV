package tv.own.owntv.features.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.core.customize.RenameRules

class BulkRenameDraftTest {
    private val add = RenameRules.Rule(RenameRules.Action.ADD, RenameRules.Placement.PREFIX, "a")
    private val remove = RenameRules.Rule(RenameRules.Action.REMOVE, RenameRules.Placement.SUFFIX, "b")
    private val draft = listOf(add, remove)

    @Test fun updatesOnlyTheNamedRow() {
        val out = draft.updateRuleAt(1) { it.copy(value = "c") }
        assertEquals(listOf(add, remove.copy(value = "c")), out)
    }

    @Test fun staleIndexLeavesDraftUnchanged() {
        assertSame(draft, draft.updateRuleAt(2) { it.copy(value = "x") })
        assertSame(draft, draft.updateRuleAt(-1) { it.copy(value = "x") })
        val empty = emptyList<RenameRules.Rule>()
        assertSame(empty, empty.updateRuleAt(0) { it.copy(value = "x") })
    }

    @Test fun closedPickerLeavesDraftUnchanged() {
        assertSame(draft, draft.updateRuleAt(null) { it.copy(value = "x") })
    }
}
