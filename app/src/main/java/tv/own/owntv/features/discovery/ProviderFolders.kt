package tv.own.owntv.features.discovery

import tv.own.owntv.core.metadata.MetadataType

/** Actual provider category identity. Names never assert a streaming subscription or ranking. */
internal data class ProviderFolder(val id: Long, val sourceId: Long, val stableKey: String,
    val name: String, val sourceName: String, val priority: Int, val pinned: Boolean = false)

internal object ProviderFolderOrder {
    private val prefix = Regex("^(?:MOVIE|MOVIES|SERIES)\\s*:\\s*", RegexOption.IGNORE_CASE)
    private val spaces = Regex("\\s+")
    // "Nordic" is how some providers file Swedish, Norwegian and Danish films; it ranks with "Swedish".
    private val movies = listOf("imdb top 250", "oscar movies", "disney", "swedish", "nordic", "swedish (kids)", "nordic (kids)",
        "christmas", "english", "multi subtitles")
    private val series = listOf("netflix", "hbo", "disney", "amazon prime", "swedish", "nordic", "documentary")
    /** A folder's heading without the provider's filing prefix: "Movie: Disney" → "Disney". */
    fun shown(name: String): String = name.trim().replace(shownPrefix, "").trim().ifEmpty { name.trim() }
    private val shownPrefix = Regex("^(?:MOVIE|MOVIES|SERIES|FILM|FILMER|SERIER|VOD|TV)\\s*[:|]\\s*", RegexOption.IGNORE_CASE)

    fun priority(name: String, type: MetadataType): Int {
        val key = name.trim().replace(prefix, "").lowercase(java.util.Locale.ROOT).replace(spaces, " ")
        val preferred = if (type == MetadataType.MOVIE) movies else series
        return preferred.indexOf(key).takeIf { it >= 0 } ?: 100
    }
}

/** Bounded previews only. All original rows and omitted variants stay in the complete category. */
internal class ProviderFolderCollector(private val folders: Map<Long, ProviderFolder>, lens: CopyLens = CopyLens.NONE) {
    private val groups = linkedMapOf<Long, MutableList<DiscoveryCard>>()
    private val order = compareBy<DiscoveryCard> { it.providerOrder }.thenBy { it.name }.thenBy { it.id }
    /** Among one title's copies, the profile's best copy leads (C14); the row itself keeps the provider's order. */
    private val copyOrder = lens.order(order)
    private fun identity(card: DiscoveryCard): String = if (card.tmdbId != null && card.tmdbId > 0 && card.year != null && card.year in 1888..2100)
        "${card.type}:${card.tmdbId}:${card.year}" else card.stableKey

    fun add(input: DiscoveryCard) {
        val folder = folders[input.categoryId] ?: return
        if (folder.sourceId != input.sourceId) return
        if (folder.id !in groups && groups.size >= 12) {
            val worst = groups.keys.maxWithOrNull(compareBy<Long> { folders.getValue(it).priority }.thenBy { it }) ?: return
            val previous = folders.getValue(worst)
            if (compareValuesBy(folder, previous, { it.priority }, { it.id }) >= 0) return
            groups.remove(worst)
        }
        val rows = groups.getOrPut(folder.id) { mutableListOf() }
        val key = identity(input)
        val index = rows.indexOfFirst { identity(it) == key }
        if (index < 0 && rows.size == 12 && order.compare(input, rows.last()) >= 0) return
        val card = input.copy(folderKey = folder.stableKey)
        if (index >= 0) {
            val previous = rows[index]
            val variants = (listOf(previous.copy(variants = emptyList())) + previous.variants + card)
                .distinctBy { it.stableKey }.sortedWith(copyOrder).take(4)
            // The lead copy keeps the title's place in the row: the earliest provider position of its copies.
            rows[index] = variants.first().copy(providerOrder = variants.minOf { it.providerOrder }, variants = variants.drop(1))
        } else rows += card
        rows.sortWith(order)
        if (rows.size > 12) rows.removeAt(rows.lastIndex)
    }
    fun rows(): List<DiscoveryRow> = groups.entries.sortedWith(compareBy({ folders.getValue(it.key).priority }, { it.key }))
        .map { (id, cards) -> DiscoveryRow(DiscoveryKind.PROVIDER, cards.toList(), folder = folders.getValue(id)) }
}

/**
 * Levande hyllor (vision 2027, idé 1): live rows lead and provider lists earn their place by freshness.
 * Order: personal rows, folders the profile placed by hand, live rows (top/trending/new/for you), provider
 * folders with recent additions, high rated and genres, and last the folders that have gone stale. A folder
 * without any addedAt is unknown, never stale. Stable within each group so focus memory keeps working.
 */
internal object LivingShelf {
    const val STALE_AFTER_MS = 60L * 24 * 60 * 60_000
    private val live = listOf(DiscoveryKind.NEW_SINCE, DiscoveryKind.TOP, DiscoveryKind.TRENDING, DiscoveryKind.MISSING, DiscoveryKind.RECENT, DiscoveryKind.RECOMMENDED)
    private val personal = setOf(DiscoveryKind.FAVORITES, DiscoveryKind.HISTORY, DiscoveryKind.MINE)

    /** Newest addedAt of a row in epoch millis, or null when unknown. Accepts seconds or millis. */
    fun newest(row: DiscoveryRow): Long? = row.cards.asSequence().flatMap { sequenceOf(it) + it.variants.asSequence() }
        .mapNotNull { it.addedAt?.takeIf { at -> at > 0 } }.map { if (it < 100_000_000_000L) it * 1000 else it }.maxOrNull()

    fun stale(row: DiscoveryRow, now: Long): Boolean = newest(row)?.let { now - it > STALE_AFTER_MS } ?: false

    fun arrange(rows: List<DiscoveryRow>, now: Long): List<DiscoveryRow> {
        val folders = rows.filter { it.kind == DiscoveryKind.PROVIDER }
        val pinned = folders.filter { it.folder?.pinned == true }
        val loose = folders - pinned.toSet()
        val (old, fresh) = loose.partition { stale(it, now) }
        // Children's shelves stay but always come last (the owner's wish after beta 6), in their own order.
        val kids = rows.filter(KidsShelves::isKids).toSet()
        return buildList {
            addAll(rows.filter { it.kind == DiscoveryKind.WISHED })
            addAll(rows.filter { it.kind == DiscoveryKind.ON_AIR })
            addAll(rows.filter { it.kind in personal })
            // Filmserier: the series the profile has started, right below its own rows.
            addAll(rows.filter { it.kind == DiscoveryKind.COLLECTION })
            addAll(pinned)
            live.forEach { kind -> addAll(rows.filter { it.kind == kind }) }
            addAll(rows.filter { it.kind == DiscoveryKind.THEME })
            addAll(fresh)
            addAll(rows.filter { it.kind == DiscoveryKind.RATED })
            addAll(rows.filter { it.kind == DiscoveryKind.GENRE })
            addAll(old)
        }.let { arranged -> arranged.filterNot { it in kids } + arranged.filter { it in kids } }
    }
}

/**
 * Which rows are children's shelves: a provider folder named for kids ("Swedish (Kids)", "Barnfilm"), the
 * Barn på svenska theme, or a TMDB kids/family genre. Personal rows never count: what you watch stays on top.
 */
internal object KidsShelves {
    val WORDS = listOf("kids", "barn", "children", "family", "familj")
    private val GENRES = setOf("kids", "barn", "family", "familj")
    fun isKids(row: DiscoveryRow): Boolean = when (row.kind) {
        DiscoveryKind.PROVIDER -> row.folder?.name?.lowercase(java.util.Locale.ROOT)?.let { name -> WORDS.any { it in name } } == true
        DiscoveryKind.THEME -> row.theme == ShelfTheme.SWEDISH_KIDS
        DiscoveryKind.GENRE -> row.genre?.lowercase(java.util.Locale.ROOT) in GENRES
        else -> false
    }
}
