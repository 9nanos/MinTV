package tv.own.owntv.features.epg

import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.AutoRefresh
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/**
 * Keeps the stored TV guide from running out. An IPTV provider's guide is a rolling window of about one
 * day ahead, but a guide source refreshes only on its "Auto refresh" setting, which is off unless chosen,
 * and only when the app starts or comes back. Beta 9's guide on the owner's TV therefore ended the next
 * evening at 18:45, before that evening's SHL games, so neither Sport nor Mina lag på TV could show them.
 *
 * Min TV refreshes a guide source that has synced before when its last good sync is older than
 * [MAX_AGE_MS], whatever longer interval is set. The job is the ordinary automatic guide sync: KEEP (a
 * sync already running or queued is left alone), and held back by the worker while something plays.
 * A source never synced is left alone: adding a guide is the opt-in.
 */
class GuideKeepFresh(
    private val settings: SettingsRepository,
    private val sources: EpgSourceStore,
    private val scheduler: EpgSyncScheduler,
    private val epgDao: EpgDao,
) {
    suspend fun check(now: Long = System.currentTimeMillis()) {
        val modes = settings.epgAutoRefresh.first()
        sources.getAll().forEach { src ->
            if (due(modes[src.id] ?: EpgRefresh.OFF, src.lastSyncAt, now)) {
                scheduler.enqueueSync(src.id, AutoRefresh.REASON, epgDao.countForSources(listOf(src.id)), ExistingWorkPolicy.KEEP)
            }
        }
    }

    companion object {
        /** A quarter of the provider's one-day window: the guide always reaches well into tomorrow. */
        const val MAX_AGE_MS = 6 * 3_600_000L
        /** How often the app, while it runs, asks again. */
        const val CHECK_EVERY_MS = 60 * 60_000L
        /** After a cold start, wait this long so the guide sync never competes with the first screens. */
        const val AFTER_START_MS = 90_000L
        /** Back in front: let the screen settle first. */
        const val AFTER_RESUME_MS = 20_000L

        /** Whether a source last synced at [lastSyncAt] is due under Min TV's rule, given its own [refresh]. */
        fun due(refresh: EpgRefresh, lastSyncAt: Long?, now: Long): Boolean {
            val synced = lastSyncAt ?: return false
            val limit = minOf(refresh.thresholdMs ?: Long.MAX_VALUE, MAX_AGE_MS)
            return now - synced >= limit
        }
    }
}
