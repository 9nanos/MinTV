package tv.own.owntv.features.settings

import kotlinx.coroutines.CancellationException
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.util.classifySyncFailure

/**
 * Shared semi-auto EPG sync used by both onboarding and Settings → Playlists. Registers the playlist's own
 * guide feed as an [EpgSource][tv.own.owntv.core.epg.EpgSource] in the [store] (re-using an existing entry
 * with the same URL) so it appears in Settings → EPG Sources, then downloads it keyed by that source id while
 * reporting a live programme count through [setState].
 */
suspend fun runSemiAutoEpgSync(
    source: SourceEntity,
    epgRepository: EpgRepository,
    store: EpgSourceStore,
    setState: (EpgSyncUi) -> Unit,
) = syncGuideFeeds(
    guideUrls = { epgRepository.guideUrls(source) },
    // Show up in Settings → EPG Sources like any other feed (so the user can re-sync / delete it there).
    // Two feeds of one playlist share its name and are told apart by the URL shown beneath it.
    register = { url -> store.getAll().firstOrNull { it.url == url } ?: store.add(source.name, url, source.userAgent) },
    download = { feed, onCount ->
        epgRepository.refreshUrl(feed.id, feed.url, feed.userAgent) { _, count -> onCount(count) }
    },
    markSuccess = { feed, at -> store.setSynced(feed.id, at, null) },
    markFailure = { feed, error -> store.markError(feed.id, error) },
    now = System::currentTimeMillis,
    setState = setState,
)

/**
 * The semi-auto sync without its Android/Room dependencies, so it can be tested with broken guides.
 *
 * Never throws except for cancellation: it is launched straight from a ViewModel scope, where an
 * escaped exception kills the app. A feed that is cut off, empty, an HTML error page or otherwise
 * unreadable ends as that feed's error line and, when nothing came through at all, as
 * [EpgSyncUi.Failed]; whatever the parser had already stored is kept.
 */
internal suspend fun <F> syncGuideFeeds(
    guideUrls: suspend () -> List<String>,
    register: suspend (url: String) -> F,
    download: suspend (feed: F, onCount: (Int) -> Unit) -> Int,
    markSuccess: suspend (F, Long) -> Unit,
    markFailure: suspend (F, String?) -> Unit,
    now: () -> Long,
    setState: (EpgSyncUi) -> Unit,
) {
    // A playlist header may advertise several feeds in one comma-separated url-tvg; each is its own
    // EPG source, since only one address can be downloaded at a time.
    val urls = try {
        guideUrls()
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        setState(EpgSyncUi.Failed(classifySyncFailure(e.message, online = true)))
        return
    }
    if (urls.isEmpty()) { setState(EpgSyncUi.Done); return }
    setState(EpgSyncUi.Syncing(0))
    var total = 0
    var anySucceeded = false
    var failure: Exception? = null
    for (url in urls) {
        try {
            val feed = register(url)
            val written = refreshEpgFeed(
                refresh = { download(feed) { count -> setState(EpgSyncUi.Syncing(total + count.coerceAtLeast(0))) } },
                markSuccess = { at -> markSuccess(feed, at) },
                markFailure = { error ->
                    // Recording the error must not replace the feed's own failure with a second one.
                    try { markFailure(feed, error) } catch (c: CancellationException) { throw c } catch (_: Exception) { }
                },
                now = now,
            )
            total += written.coerceAtLeast(0)
            anySucceeded = true
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            // One dead feed must not cost the user the ones that do work — remember it and carry on.
            failure = e
        }
    }
    // Only report failure when nothing came through at all; one dead feed beside a working one is
    // already visible as that feed's error line in Settings → EPG Sources.
    val e = failure
    setState(if (e != null && !anySucceeded) EpgSyncUi.Failed(classifySyncFailure(e.message, online = true)) else EpgSyncUi.Done)
}

/** Only a completed download advances freshness; failures and cancellation preserve the last success. */
internal suspend fun refreshEpgFeed(
    refresh: suspend () -> Int,
    markSuccess: suspend (Long) -> Unit,
    markFailure: suspend (String?) -> Unit,
    now: () -> Long,
): Int {
    val written = try {
        refresh()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        markFailure(error.message)
        throw error
    }
    markSuccess(now())
    return written
}
