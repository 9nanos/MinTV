package tv.own.owntv.features.epg

import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity

/**
 * The guide's channel list with the manually matched channels that did not appear by themselves added
 * at the end, each carrying its matched guide id and its Customize name.
 *
 * [listed] is the guide's own list (already overridden), [listedKeys] its Customize keys. A match is
 * looked up by its key's tail in [resolvedByTail], so two stored keys for one channel — the match made
 * before a playlist was deleted and re-added, and the one made after — both lead to the same row. Each
 * channel is added once and never when it is already listed (by id: a renamed channel without a provider
 * id is keyed by its new name, which the stored key does not carry). The guide keys its rows by channel
 * id, and a repeated id crashes Compose's lazy list.
 */
internal fun withMatchedChannels(
    listed: List<ChannelEntity>,
    listedKeys: Set<String>,
    missingKeys: List<String>,
    matches: Map<String, String>,
    resolvedByTail: Map<String, List<ChannelEntity>>,
    itemNames: Map<String, String>,
    query: String,
): List<ChannelEntity> {
    val out = listed.toMutableList()
    val ids = listed.mapTo(HashSet()) { it.id }
    for (key in missingKeys) {
        val epgId = matches[key] ?: continue
        val ch = resolvedByTail[CustomizeKeys.tailOf(key)]?.singleOrNull() ?: continue
        if (CustomizeKeys.channel(ch) in listedKeys || ch.id in ids) continue // already in the list, already overridden
        val name = itemNames[key] ?: ch.name
        if (query.isNotBlank() && !name.contains(query, ignoreCase = true)) continue
        ids += ch.id
        out += ch.copy(epgChannelId = epgId, name = name)
    }
    return out
}
