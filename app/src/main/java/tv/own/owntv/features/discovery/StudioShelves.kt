package tv.own.owntv.features.discovery

import android.content.Context
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.metadata.resolveSafeMovie

/**
 * A provider folder named for a studio ("Movie: Disney") shows that studio's films. Beta 8: the provider's
 * Disney folder held films that were nothing of the kind. Which studio made a film comes from TMDB's
 * production companies ([StudioFill] looks them up calmly and remembers them). The row shows the films
 * known to be the studio's first, then the ones not looked up yet (the folder still fills the row when film
 * data is missing), and never one known to be another studio's.
 */
internal object StudioShelves {
    /** A studio and the words one of a film's companies must contain to count as its film. */
    enum class Studio(val folderWord: String, val companyWords: List<String>) {
        DISNEY("disney", listOf("disney", "pixar")),
    }

    /** The studio a folder is named for, by its shown name ("Movie: Disney" → Disney); null for any other folder. */
    fun studioOf(folderName: String): Studio? {
        val name = ProviderFolderOrder.shown(folderName).lowercase(Locale.ROOT)
        return Studio.entries.firstOrNull { name.split(WORD).contains(it.folderWord) }
    }

    fun madeBy(companies: List<String>, studio: Studio): Boolean =
        companies.any { company -> company.lowercase(Locale.ROOT).let { c -> studio.companyWords.any { it in c } } }

    /**
     * [row] for its studio: films known to be the studio's first, unknown ones after in the folder's order,
     * known others left out. [verdict] says per TMDB id whether the film is the studio's (null: not known).
     */
    fun arrange(row: DiscoveryRow, studio: Studio, verdict: (Int) -> Boolean?): DiscoveryRow {
        val known = ArrayList<DiscoveryCard>(); val unknown = ArrayList<DiscoveryCard>()
        for (card in row.cards) {
            when (card.tmdbId?.let(verdict)) {
                true -> known += card
                false -> Unit
                null -> unknown += card
            }
        }
        return row.copy(cards = known + unknown)
    }

    private val WORD = Regex("[^\\p{L}\\p{N}]+")
}

/**
 * Looks up which studio made the films of a studio folder: the film's TMDB match (the same safe match a
 * details page makes) and then its details' production companies. Calm for the Chromecast like [GenreFill]:
 * only after a shelf is on screen, [PER_RUN] films a run with [GAP_MS] between them, each film once per app
 * session and at most [PER_SESSION] a session. The verdicts are kept on the device ([PREFS]), so a film is
 * looked up once. Nothing runs without TMDB.
 */
internal class StudioFill(
    context: Context,
    private val db: OwnTVDatabase,
    private val metadata: MetadataRepository,
    private val provider: MetadataProvider,
    private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val running = AtomicBoolean(false)
    private val tried = ConcurrentHashMap.newKeySet<Long>()
    private val spent = AtomicInteger(0)

    /** Whether film [tmdbId] is [studio]'s, as looked up before; null when not known. */
    fun verdict(studio: StudioShelves.Studio, tmdbId: Int): Boolean? =
        prefs.getString(key(studio, tmdbId), null)?.let { it == YES }

    /** Looks up the [cards] of a [studio] folder whose studio is not known yet; [onFound] redraws the shelf. */
    fun fill(cards: List<DiscoveryCard>, studio: StudioShelves.Studio, onFound: () -> Unit) {
        val budget = PER_SESSION - spent.get()
        val todo = cards.filter { !it.external && it.type == MetadataType.MOVIE && it.id !in tried &&
            (it.tmdbId == null || verdict(studio, it.tmdbId) == null) }.take(minOf(PER_RUN, budget).coerceAtLeast(0))
        if (todo.isEmpty() || !running.compareAndSet(false, true)) return
        tried += todo.map { it.id }
        spent.addAndGet(todo.size)
        scope.launch(Dispatchers.IO) {
            var found = false
            try {
                delay(START_DELAY_MS)
                for (card in todo) {
                    val tmdbId = card.tmdbId ?: runCatching {
                        db.movieDao().getById(card.id)?.let { metadata.resolveSafeMovie(it) }?.tmdbId
                    }.getOrNull()
                    if (tmdbId != null && tmdbId > 0) {
                        val details = runCatching { provider.movieDetails(tmdbId) }.getOrNull()
                        if (details != null) {
                            prefs.edit().putString(key(studio, tmdbId), if (StudioShelves.madeBy(details.companies, studio)) YES else NO).apply()
                            found = true
                        }
                    }
                    delay(GAP_MS)
                }
            } finally {
                running.set(false)
            }
            if (found) onFound()
        }
    }

    private fun key(studio: StudioShelves.Studio, tmdbId: Int) = studio.folderWord + KEY_JOIN + tmdbId

    companion object {
        const val PREFS = "mintv_studios"
        const val PER_RUN = 30
        const val PER_SESSION = 150
        const val START_DELAY_MS = 4_000L
        const val GAP_MS = 400L
        private const val YES = "1"
        private const val NO = "0"
        private const val KEY_JOIN = ":"
    }
}
