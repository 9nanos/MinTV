package tv.own.owntv.core.repository

/**
 * Guide ids an app wants stored although none of the user's channels reads them. A guide sync keeps
 * only the user's own channels' programmes; an app may still need a few others' for their times, such
 * as a sport that only foreign channels list. Keep the set small: every id is stored like a channel's
 * own guide, and never shown as a channel.
 */
fun interface GuideExtraIds {
    fun ids(): Set<String>

    companion object {
        val NONE = GuideExtraIds { emptySet() }
    }
}
