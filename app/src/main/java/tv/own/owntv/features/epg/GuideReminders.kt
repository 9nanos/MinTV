package tv.own.owntv.features.epg

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.ReminderEntity

/** The guide's "Remind me" toggle, apart from the view model so it can be tested. */
internal object GuideReminders {
    /** [programme]'s reminder on [channel] among the profile's [rows]: same channel, same start. */
    fun find(rows: List<ReminderEntity>, channel: ChannelEntity, programme: EpgProgrammeEntity): ReminderEntity? =
        rows.firstOrNull { it.channelId == channel.id && it.startMs == programme.startMs }

    /**
     * Takes [existing] away, or else adds a reminder for the active profile ([profileId]) with [leadMinutes].
     * Without a profile nothing happens. Returns what was done.
     */
    suspend fun toggle(
        existing: ReminderEntity?,
        profileId: suspend () -> Long?,
        leadMinutes: Int,
        add: suspend (profileId: Long, leadMinutes: Int) -> Boolean,
        dismiss: suspend (id: Long) -> Unit,
    ): Toggle {
        if (existing != null) { dismiss(existing.id); return Toggle.REMOVED }
        val pid = profileId() ?: return Toggle.NONE
        return if (add(pid, leadMinutes)) Toggle.ADDED else Toggle.NONE
    }

    enum class Toggle { ADDED, REMOVED, NONE }
}
