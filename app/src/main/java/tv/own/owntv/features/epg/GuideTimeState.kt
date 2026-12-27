package tv.own.owntv.features.epg

/** Absolute cursor shared by the timeline and details. Elapsed time, not wall time, measures idleness. */
internal data class GuideTimeState(
    val cursor: Long,
    val followsNow: Boolean = true,
    val lastInteractionElapsed: Long,
) {
    fun interacted(elapsed: Long) = copy(lastInteractionElapsed = elapsed)
    fun browse(time: Long, elapsed: Long) = GuideTimeState(time, false, elapsed)
    fun now(wall: Long, elapsed: Long) = GuideTimeState(wall, true, elapsed)

    /** An active manual browse survives midnight and short resumes. A long idle returns to live time. */
    fun refreshed(wall: Long, elapsed: Long): GuideTimeState = when {
        followsNow -> copy(cursor = wall)
        elapsed - lastInteractionElapsed >= IDLE_RESET_MS -> now(wall, elapsed)
        else -> this
    }

    companion object { const val IDLE_RESET_MS = 30L * 60 * 1000 }
}

/** Hour the guide's Evening tool jumps to, in the viewer's local time. */
internal const val GUIDE_EVENING_HOUR = 20

/**
 * Where the Evening tool lands: today's 20:00 local time until it has begun, then tomorrow's. From 20:00
 * on, tonight is already what Now shows, so the next evening is the one worth jumping to. The local
 * date and wall clock are resolved in [zone], so DST days still land on 20:00.
 */
internal fun guideEveningTarget(nowMs: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long {
    val now = java.time.Instant.ofEpochMilli(nowMs).atZone(zone)
    val today = now.toLocalDate().atTime(GUIDE_EVENING_HOUR, 0).atZone(zone)
    val target = if (now.isBefore(today)) today else now.toLocalDate().plusDays(1).atTime(GUIDE_EVENING_HOUR, 0).atZone(zone)
    return target.toInstant().toEpochMilli()
}

/** Never retain a programme object after its channel/cursor or backing row changes. */
internal fun programmeAt(programmes: List<tv.own.owntv.core.database.entity.EpgProgrammeEntity>?, time: Long) =
    programmes?.firstOrNull { time in it.startMs until it.stopMs }

/** A data refresh may reorder channels without moving the keyed Compose focus node. */
internal fun guideRowIndex(
    channels: List<tv.own.owntv.core.database.entity.ChannelEntity>,
    focusedChannelId: Long?,
    fallbackIndex: Int,
    /** Rows after the channels with no channel id (the evening channels, QA): reached by index only. */
    extraRows: Int = 0,
): Int = channels.indexOfFirst { it.id == focusedChannelId }.takeIf { it >= 0 }
    ?: fallbackIndex.coerceIn(0, (channels.size + extraRows - 1).coerceAtLeast(0))

/** Full descriptions come from stored time; keep the row's already-offset display interval. */
internal fun guideProgrammeDetails(
    summary: tv.own.owntv.core.database.entity.EpgProgrammeEntity?,
    full: tv.own.owntv.core.database.entity.EpgProgrammeEntity?,
): tv.own.owntv.core.database.entity.EpgProgrammeEntity? = summary?.let { row ->
    full?.takeIf { it.id == row.id }?.copy(startMs = row.startMs, stopMs = row.stopMs) ?: row
}

/**
 * Whole minutes left of a programme that is on air at [nowMs], rounded up so the last seconds still
 * read "1 min". Null when it has not begun or has already ended — only a running programme counts down.
 */
internal fun guideMinutesLeft(startMs: Long, stopMs: Long, nowMs: Long): Long? =
    if (nowMs in startMs until stopMs) (stopMs - nowMs + 59_999L) / 60_000L else null
