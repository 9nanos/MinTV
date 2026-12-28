package tv.own.owntv.features.home

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.SwedishChannels

/** Display ordering only. This never establishes fixture/broadcaster evidence or source equivalence. */
internal fun hockeyChannelNumber(raw: String): Int? {
    val label = SwedishChannels.recognize(raw)?.label ?: raw.trim()
    if (label.equals("TV4 Hockey", true)) return 0
    return Regex("^TV4 Sport Live ([1-9][0-9]{0,2})$", RegexOption.IGNORE_CASE)
        .matchEntire(label)?.groupValues?.get(1)?.toIntOrNull()
}

/** TV4's Sportkanalen also carries SHL games: a hockey channel, placed right after TV4 Hockey. */
internal fun isSportkanalen(raw: String): Boolean = SwedishChannels.recognize(raw)?.label == "TV4 Sportkanalen"

private fun hockeyOrder(raw: String): Double? =
    hockeyChannelNumber(raw)?.let { if (it == 0) 0.0 else it.toDouble() } ?: if (isSportkanalen(raw)) 0.5 else null

internal fun sortHockeyChannels(channels: List<ChannelEntity>): List<ChannelEntity> =
    channels.sortedWith(compareBy<ChannelEntity> { hockeyOrder(it.name) == null }
        .thenBy { hockeyOrder(it.name) ?: Double.MAX_VALUE })

/** A manual choice is useful but never upgrades itself into a verified hero playback action. */
internal fun verifiedSportHeroChannel(direct: ChannelEntity?, manual: ChannelEntity?, reliable: List<ChannelEntity>, complete: Boolean): ChannelEntity? =
    direct?.takeIf { channel -> manual == null && complete && reliable.any {
        it.id == channel.id && it.sourceId == channel.sourceId &&
            tv.own.owntv.core.customize.CustomizeKeys.channel(it) == tv.own.owntv.core.customize.CustomizeKeys.channel(channel)
    } }

/** A rail is channel browsing, not event confirmation: use the normal saved-source/quality policy. */
internal fun logicalHockeyChannels(channels: List<ChannelEntity>, choices: tv.own.owntv.features.live.SwedishChoices): List<ChannelEntity> {
    val candidates = hockeyGuideChannels(channels, choices).filter { hockeyOrder(it.name) != null }
    val variants = candidates.mapNotNull { ch -> SwedishChannels.recognize(ch.name)?.let { name ->
        tv.own.owntv.features.live.SwedishVariant(ch.id, ch.sourceId, tv.own.owntv.core.customize.CustomizeKeys.channel(ch), ch.name, name, ch.number)
    } }
    return sortHockeyChannels(SwedishChannels.group(variants, choices.order, choices.hidden).mapNotNull { group ->
        val chosen = group.preferred(choices.preferred[group.identity], choices.showUhd)
        candidates.singleOrNull { it.id == chosen?.id && it.sourceId == chosen.sourceId }
    })
}

/** The Sport tab's channels: TV4's hockey/sport channels first, then the owner's other sport channels (V Sport Golf, Viaplay Sport …). */
internal fun logicalSportChannels(channels: List<ChannelEntity>, choices: tv.own.owntv.features.live.SwedishChoices): List<ChannelEntity> {
    val hockey = logicalHockeyChannels(channels, choices)
    val candidates = hockeyGuideChannels(channels, choices).filter { ch ->
        hockeyOrder(ch.name) == null && hockey.none { it.id == ch.id } &&
            // Only the owner's sport channels, as in TV › Hockey & sport; other sport channels sit under Other.
            SwedishChannels.recognize(ch.name)?.let(SwedishChannels::tab) == tv.own.owntv.features.live.SwedishCollection.SPORT
    }
    val variants = candidates.mapNotNull { ch -> SwedishChannels.recognize(ch.name)?.let { name ->
        tv.own.owntv.features.live.SwedishVariant(ch.id, ch.sourceId, tv.own.owntv.core.customize.CustomizeKeys.channel(ch), ch.name, name, ch.number)
    } }
    return hockey + SwedishChannels.group(variants, choices.order, choices.hidden).mapNotNull { group ->
        val chosen = group.preferred(choices.preferred[group.identity], choices.showUhd)
        candidates.singleOrNull { it.id == chosen?.id && it.sourceId == chosen.sourceId }
    }
}

/**
 * The general channels that also carry the owner's sports (SVT1, SVT2, SVT24, TV4, Kanal 5, TV6, TV10,
 * TV12), one preferred source each: read only for the guide of "Kommande på dina kanaler".
 */
internal fun logicalBroadcasterChannels(channels: List<ChannelEntity>, choices: tv.own.owntv.features.live.SwedishChoices): List<ChannelEntity> {
    val candidates = hockeyGuideChannels(channels, choices).filter { ch ->
        SwedishChannels.recognize(ch.name)?.let(SwedishChannels::isBroadcaster) == true
    }
    val variants = candidates.mapNotNull { ch -> SwedishChannels.recognize(ch.name)?.let { name ->
        tv.own.owntv.features.live.SwedishVariant(ch.id, ch.sourceId, tv.own.owntv.core.customize.CustomizeKeys.channel(ch), ch.name, name, ch.number)
    } }
    return SwedishChannels.group(variants, choices.order, choices.hidden).mapNotNull { group ->
        val chosen = group.preferred(choices.preferred[group.identity], choices.showUhd)
        candidates.singleOrNull { it.id == chosen?.id && it.sourceId == chosen.sourceId }
    }
}

/** Library searches that find the general channels of [logicalBroadcasterChannels]. */
internal val BROADCASTER_SEARCHES = listOf("SVT1", "SVT2", "SVT24", "SVTB", "TV4", "Kanal 5", "TV6", "TV10", "TV12")
