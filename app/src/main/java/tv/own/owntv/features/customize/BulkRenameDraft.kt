package tv.own.owntv.features.customize

import tv.own.owntv.core.customize.RenameRules

/**
 * The draft with the rule at [index] replaced by [change] of it, or the draft unchanged when [index]
 * no longer names a row (the list shrank, or the picker that asked has already closed). A nested
 * picker's callback can run after the draft it was opened for changed; it must never crash then.
 */
internal fun List<RenameRules.Rule>.updateRuleAt(
    index: Int?,
    change: (RenameRules.Rule) -> RenameRules.Rule,
): List<RenameRules.Rule> {
    val rule = index?.let { getOrNull(it) } ?: return this
    return toMutableList().also { it[index] = change(rule) }
}
