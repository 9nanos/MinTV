package tv.own.owntv.features.home

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity

/** D2: what Home shows with no data, with cached data, and when the source/network fails. */
class HomeStatesTest {
    private val now = 10 * SMART_SERIES_WINDOW_MS
    private val channel = ChannelEntity(id = 1, sourceId = 101, name = "SVT1", streamUrl = "http://example.invalid/svt1")
    private val row = listOf(SmartChannel("svt1", "SVT1", channel))
    private val resume = SmartResume("movie:1", SmartResumeKind.MOVIE, 1, title = "Film", playedAt = now - 1, position = 10, duration = 100)
    private val shl = SportsCatalog.shl
    private fun issue(kind: HockeyFailureKind) = HockeyIssue(kind, HockeyStage.SCHEDULE, now)

    // --- Empty state ---

    @Test fun beforeAnySnapshotHeroLoadsQuietlyAndOnlyOffersTv() {
        assertEquals(R.string.mintv_smart_loading, smartHeroFallbackTitle(null))
        assertNull(smartHeroHint(null))
        assertEquals(R.string.mintv_smart_evening, smartHeroEyebrow(null))
        assertEquals(SmartHeroAction.OPEN_TV, smartHeroAction(null))
        assertEquals(R.string.mintv_home_live, smartHeroActionLabel(SmartHeroAction.OPEN_TV))
    }

    @Test fun profileWithoutSourcesAsksForASourceAndShowsNoStaleRows() {
        val empty = selectSmartHome(7, false, row, channel, now - 5, listOf(resume), now)
        assertTrue(empty.channels.isEmpty()); assertTrue(empty.resumes.isEmpty()); assertNull(empty.live); assertNull(empty.heroResume)
        assertEquals(R.string.mintv_smart_start, smartHeroFallbackTitle(empty))
        assertEquals(R.string.mintv_smart_source_hint, smartHeroHint(empty))
        assertEquals(SmartHeroAction.ADD_SOURCE, smartHeroAction(empty))
        assertEquals(R.string.mintv_smart_add_source, smartHeroActionLabel(SmartHeroAction.ADD_SOURCE))
    }

    @Test fun sourcesWithoutChannelsOrProgressPointToTvBrowsing() {
        val empty = selectSmartHome(7, true, emptyList(), null, null, emptyList(), now)
        assertNull(empty.live); assertNull(empty.heroResume); assertTrue(empty.resumes.isEmpty())
        assertEquals(R.string.mintv_smart_start, smartHeroFallbackTitle(empty))
        assertEquals(R.string.mintv_smart_browse_hint, smartHeroHint(empty))
        assertEquals(SmartHeroAction.OPEN_TV, smartHeroAction(empty))
    }

    @Test fun sportsWithoutAnySnapshotSaysNotLoaded() {
        assertEquals(R.string.mintv_sports_not_loaded, sportsStatusRes(shl, true, SportsLoadState()))
        assertEquals(R.string.mintv_sports_loading, sportsStatusRes(shl, true, SportsLoadState(loading = true)))
        assertEquals(R.string.mintv_shl_disabled, sportsStatusRes(shl, false, SportsLoadState(issue = issue(HockeyFailureKind.NETWORK))))
    }

    // --- Cached (stored) content ---

    @Test fun storedHistoryAndProgressDriveHeroWithoutHints() {
        val watched = selectSmartHome(7, true, row, channel, now - 5, emptyList(), now)
        assertEquals(channel, watched.live)
        assertEquals(R.string.mintv_smart_back_channel, smartHeroEyebrow(watched))
        assertEquals(SmartHeroAction.WATCH_CHANNEL, smartHeroAction(watched))
        assertEquals(R.string.mintv_watch_channel, smartHeroActionLabel(SmartHeroAction.WATCH_CHANNEL))
        assertNull(smartHeroHint(watched))
        assertEquals(R.string.mintv_v08_empty_now, smartHeroFallbackTitle(watched))

        val resumed = selectSmartHome(7, true, emptyList(), null, null, listOf(resume), now)
        assertEquals(resume, resumed.heroResume)
        assertEquals(R.string.search_continue, smartHeroEyebrow(resumed))
        assertEquals(SmartHeroAction.RESUME, smartHeroAction(resumed))
        assertEquals(R.string.content_action_resume, smartHeroActionLabel(SmartHeroAction.RESUME))
        assertNull(smartHeroHint(resumed))
        val episode = resume.copy(key = "episode:2", kind = SmartResumeKind.EPISODE, seriesId = 3)
        assertEquals(R.string.mintv_smart_continue_series, smartHeroEyebrow(selectSmartHome(7, true, emptyList(), null, null, listOf(episode), now)))
    }

    @Test fun firstStoredChannelIsOfferedWhenThereIsNoHistory() {
        val first = selectSmartHome(7, true, row, null, null, emptyList(), now)
        assertEquals(channel, first.live)
        assertEquals(R.string.mintv_smart_evening, smartHeroEyebrow(first))
        assertEquals(SmartHeroAction.WATCH_CHANNEL, smartHeroAction(first))
    }

    @Test fun cachedSportsSnapshotIsFreshForSixHoursAndThenStale() {
        val snapshot = SportSnapshot(shl, "2026", emptyList(), fetchedAt = now, sourceUpdatedAt = null)
        assertTrue(sportsSnapshotFresh(snapshot, SportsLoadState(cached = true), now))
        assertTrue(sportsSnapshotFresh(snapshot, SportsLoadState(cached = true), now + 6 * 60 * 60_000L - 1))
        assertFalse(sportsSnapshotFresh(snapshot, SportsLoadState(cached = true), now + 6 * 60 * 60_000L))
        assertFalse("future fetchedAt is not trusted", sportsSnapshotFresh(snapshot, SportsLoadState(cached = true), now - 1))
        assertEquals(R.string.mintv_sports_no_scheduled, sportsStatusRes(shl, true, SportsLoadState(cached = true), hasSnapshot = true))
    }

    // --- Network/source failure ---

    @Test fun failedLocalReadKeepsTvReachableWithoutInventingContent() {
        val failed = smartHomeReadFailed(7)
        assertEquals(7L, failed.profile); assertTrue(failed.hasSources)
        assertTrue(failed.channels.isEmpty()); assertTrue(failed.resumes.isEmpty()); assertTrue(failed.favorites.isEmpty())
        assertNull(failed.live); assertNull(failed.heroResume); assertNull(failed.liveWatchedAt)
        assertEquals(SmartHeroAction.OPEN_TV, smartHeroAction(failed))
        assertEquals(R.string.mintv_smart_start, smartHeroFallbackTitle(failed))
    }

    @Test fun failedLocalReadSaysSoInsteadOfLookingLikeAnEmptyLibrary() {
        // D14: an empty but readable library gets the browse hint; a failed read says it failed.
        val failed = smartHomeReadFailed(7)
        assertTrue(failed.readFailed)
        assertEquals(R.string.mintv_smart_read_failed, smartHeroHint(failed))
        assertEquals(R.string.mintv_smart_browse_hint, smartHeroHint(failed.copy(readFailed = false)))
    }

    @Test fun networkLikeFailuresShowFetchFailedEvenWhenCacheExists() {
        for (kind in listOf(HockeyFailureKind.NETWORK, HockeyFailureKind.HTTP, HockeyFailureKind.TIMEOUT, HockeyFailureKind.FORMAT, HockeyFailureKind.CACHE)) {
            assertEquals(kind.name, R.string.mintv_sports_fetch_failed, sportsStatusRes(shl, true, SportsLoadState(issue = issue(kind))))
            assertEquals(kind.name, R.string.mintv_sports_fetch_failed, sportsStatusRes(shl, true, SportsLoadState(issue = issue(kind), cached = true), hasSnapshot = true))
        }
        assertEquals(R.string.mintv_sports_access, sportsStatusRes(shl, true, SportsLoadState(issue = issue(HockeyFailureKind.ACCESS))))
        assertEquals(R.string.mintv_sports_limited, sportsStatusRes(shl, true, SportsLoadState(issue = issue(HockeyFailureKind.RATE_LIMITED))))
        assertEquals(R.string.mintv_shl_disabled, sportsStatusRes(shl, true, SportsLoadState(issue = issue(HockeyFailureKind.DISABLED))))
    }

    @Test fun failingSnapshotIsNeverFreshAndUnknownErrorsBecomeRetryableCacheIssues() {
        val snapshot = SportSnapshot(shl, "2026", emptyList(), fetchedAt = now, sourceUpdatedAt = null)
        assertFalse(sportsSnapshotFresh(snapshot, SportsLoadState(issue = issue(HockeyFailureKind.NETWORK), cached = true), now))
        val offline = sportsIssue(java.io.IOException("offline"), now)
        assertEquals(HockeyFailureKind.NETWORK, offline.kind); assertTrue(offline.retryable)
        val unknown = sportsIssue(IllegalStateException("bad state"), now)
        assertEquals(HockeyFailureKind.CACHE, unknown.kind); assertTrue(unknown.retryable)
        val known = issue(HockeyFailureKind.NETWORK)
        assertEquals(known, sportsIssue(HockeyDataException(known), now + 5))
    }

    @Test fun loadingWinsOverAnOldIssueButScheduleUnavailableWinsOverEverything() {
        assertEquals(R.string.mintv_sports_loading, sportsStatusRes(shl, true, SportsLoadState(loading = true, issue = issue(HockeyFailureKind.NETWORK))))
        assertEquals(R.string.mintv_schedule_unavailable, sportsStatusRes(shl.copy(scheduleAvailable = false), false, SportsLoadState(issue = issue(HockeyFailureKind.NETWORK))))
    }

    @Test fun aFailedHomeReadIsTriedAgainThreeTimesLaterEachTime() {
        assertEquals(listOf(5_000L, 15_000L, 45_000L, null), (0..3).map { homeReadRetryDelay(it) })
    }
}
