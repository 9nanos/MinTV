package tv.own.owntv.features.discovery

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.metadata.resolveSafeMovie
import tv.own.owntv.features.metadata.resolveSafeSeries

/**
 * Genre rows with titles in them. A genre ("Action", "Thriller") comes only from TMDB data the catalog has
 * cached, and that was mostly the films someone opened: beta 6's Action row held one Bond film. This looks
 * up the newest additions that have no TMDB data yet, through the same safe match a details page makes,
 * so the next shelf build files them under their genres. Calm by design for the Chromecast: only after a
 * shelf is on screen (never at start), [PER_RUN] titles a run with [GAP_MS] between them, one run at a time,
 * each title once per app session and at most [PER_SESSION] lookups a session. Nothing runs without TMDB.
 */
internal class GenreFill(
    private val db: OwnTVDatabase,
    private val metadata: MetadataRepository,
    private val scope: CoroutineScope,
) {
    private val running = AtomicBoolean(false)
    private val tried = ConcurrentHashMap.newKeySet<Long>()
    private val spent = AtomicInteger(0)

    /** The [cards] to look up, newest addition first, as [Wanted] collects them during the shelf's scan. */
    fun fill(cards: List<DiscoveryCard>, type: MetadataType, onFound: () -> Unit) {
        val budget = PER_SESSION - spent.get()
        val todo = cards.filter { it.id !in tried }.take(minOf(PER_RUN, budget))
        if (todo.isEmpty() || !running.compareAndSet(false, true)) return
        tried += todo.map { it.id }
        spent.addAndGet(todo.size)
        scope.launch(Dispatchers.IO) {
            var found = false
            try {
                delay(START_DELAY_MS)
                for (card in todo) {
                    val hit = runCatching {
                        if (type == MetadataType.MOVIE) db.movieDao().getById(card.id)?.let { metadata.resolveSafeMovie(it) }
                        else db.seriesDao().getSeriesById(card.id)?.let { metadata.resolveSafeSeries(it) }
                    }.getOrNull()
                    if (hit != null) found = true
                    delay(GAP_MS)
                }
            } finally {
                running.set(false)
            }
            if (found) onFound()
        }
    }

    /**
     * Bounded, during the shelf's scan of the whole catalog: the newest additions without TMDB data (no id).
     * Per card only a comparison and, when it gets in, one binary insertion; copies of one title are folded
     * once at the end, among the [KEEP] kept, so a 100 000-title scan stays cheap on the Chromecast.
     */
    class Wanted {
        private val cards = ArrayList<DiscoveryCard>(KEEP + 1)
        private val order = compareByDescending<DiscoveryCard> { it.addedAt ?: 0L }.thenByDescending { it.id }
        fun add(card: DiscoveryCard) {
            if (card.external || card.tmdbId != null || card.addedAt == null || card.addedAt <= 0) return
            if (cards.size == KEEP && order.compare(card, cards.last()) >= 0) return
            val at = cards.binarySearch(card, order).let { if (it < 0) -it - 1 else it }
            cards.add(at, card)
            if (cards.size > KEEP) cards.removeAt(cards.lastIndex)
        }
        /** Newest first, one card per washed title, at most [SIZE]. */
        fun cards(): List<DiscoveryCard> =
            cards.distinctBy { tv.own.owntv.features.metadata.VodTitles.display(it.name) }.take(SIZE)
    }

    companion object {
        const val SIZE = 60
        /** Kept during the scan before copies are folded: room for a few copies of each title. */
        const val KEEP = 3 * SIZE
        /** A run redraws the shelf once at its end (each redraw re-reads the catalog), so runs are long and few. */
        const val PER_RUN = 40
        const val PER_SESSION = 240
        const val START_DELAY_MS = 3_000L
        const val GAP_MS = 400L
    }
}
