package tv.own.owntv.features.live

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.player.enginePinKey

/**
 * The player already remembers the audio and subtitle language per stream. In Min TV one channel
 * (SVT1, TV4 …) is often several streams: HD and FHD, or the same channel from two sources. This
 * copies a choice made in the player to the other streams of the same channel, so "Swedish
 * subtitles on SVT1" holds whichever version plays next time. Runs only when the user picks a
 * track, never while tuning, so zapping costs nothing extra.
 */
internal class LogicalTrackMemory(
    private val store: SwedishChannelStore,
    private val db: OwnTVDatabase,
    private val prefs: PlaybackPrefsStore,
) {
    /** [lang] is the picked track's language, or [PlaybackPrefsStore.SUBTITLES_OFF] for subtitles off. */
    suspend fun share(profile: Long, sources: List<Long>, playing: ChannelEntity, audio: Boolean, lang: String?) {
        if (lang.isNullOrBlank()) return
        try {
            val keys = withContext(Dispatchers.IO) {
                val library = store.library(profile, sources, store.choices(profile))
                siblingIds(library.groups, playing.id).mapNotNull { id ->
                    db.channelDao().getById(id)?.let { enginePinKey(it.sourceId, MediaType.LIVE.name, it.remoteId) }
                }
            }
            for (key in keys) if (audio) prefs.rememberAudioLang(key, lang) else prefs.rememberSubtitleLang(key, lang)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { } // A convenience: the stream on screen has already remembered the choice.
    }

    internal companion object {
        /** The other streams of the logical channel [channelId] belongs to; none when it stands alone. */
        fun siblingIds(groups: List<SwedishGroup>, channelId: Long): List<Long> =
            groups.firstOrNull { g -> g.variants.any { it.id == channelId } }
                ?.variants?.map { it.id }?.filter { it != channelId }?.distinct().orEmpty()
    }
}
