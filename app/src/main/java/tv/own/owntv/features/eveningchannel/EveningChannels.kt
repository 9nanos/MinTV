package tv.own.owntv.features.eveningchannel

import java.util.Locale

/** The channels the prototype derives from the movie catalog. Pure: names in, kinds out. */
internal enum class EveningChannelKind(val seedKey: String) {
    /** "Ikväll för dig": picked from what the profile watches, frozen per evening-day ([EveningTonight]); else the newest additions. */
    TONIGHT("mintv-evening:tonight"),
    /** Movie categories named horror / skräck. */
    HORROR("mintv-evening:horror"),
    /** Movie categories named Swedish / svensk / nordic, or tagged "SE |". */
    SWEDISH("mintv-evening:swedish"),
    /** One decade of release years ("The 80s"), from the movies' year metadata. Which decade is [EveningChannel.decade]. */
    DECADE("mintv-evening:decade"),
    ;

    /** The tablå seed and the stable key of the channel of this kind; [decade] only tells decade channels apart. */
    fun seedFor(decade: Int): Long = EveningSchedule.seedOf(keyFor(decade))
    fun keyFor(decade: Int): String = if (this == DECADE) "$seedKey:$decade" else seedKey

    val seed: Long get() = seedFor(0)
}

/** A channel: its kind, its films and, for [EveningChannelKind.DECADE], the first year of its decade (1980, 2000…). */
internal data class EveningChannel(val kind: EveningChannelKind, val films: List<EveningFilm>, val decade: Int = 0) {
    /** Stable across reads: names the channel in test tags, focus memory and the player's lineup. */
    val key: String get() = kind.keyFor(decade)
    val seed: Long get() = kind.seedFor(decade)
    /** Test-tag and focus-memory suffix: the kind's name, plus the decade for decade channels. */
    val tag: String get() = if (kind == EveningChannelKind.DECADE) "${kind.name}_$decade" else kind.name
}

internal object EveningChannels {
    /** Fewer films than this is no channel worth tuning to. */
    const val MIN_FILMS = 2
    /** Upper bound per channel: keeps the read and the loop small on a Chromecast. */
    const val MAX_FILMS = 300

    private val horror = Regex("""skr[äa]ck|horror""")
    private val swedish = Regex("""svensk|swedish|sverige|sweden|nordic|nordisk|skandinav|scandinav""")
    /** Provider tags such as "SE | Filmer", "SE: Drama", "[SE] Komedi". */
    private val swedishTag = Regex("""^\W*se\s*[|:\-\]]""")

    /** Which category-based channel a movie category feeds, if any. */
    fun kindOf(categoryName: String): EveningChannelKind? {
        val name = categoryName.lowercase(Locale.ROOT)
        return when {
            horror.containsMatchIn(name) -> EveningChannelKind.HORROR
            swedish.containsMatchIn(name) || swedishTag.containsMatchIn(name) -> EveningChannelKind.SWEDISH
            else -> null
        }
    }

    /**
     * Channels in display order, each with enough films; empty kinds are left out. Decade channels
     * ([decades], keyed by decade) come last, most films first, and need [MIN_DECADE_FILMS] each.
     */
    fun assemble(films: Map<EveningChannelKind, List<EveningFilm>>, decades: Map<Int, List<EveningFilm>> = emptyMap()): List<EveningChannel> {
        val fixed = EveningChannelKind.entries.filter { it != EveningChannelKind.DECADE }.mapNotNull { kind ->
            val list = films[kind].orEmpty().distinctBy { it.id }.take(MAX_FILMS)
            if (list.size < MIN_FILMS) null else EveningChannel(kind, list)
        }
        val counted = decades.mapValues { (_, list) -> list.distinctBy { it.id }.take(MAX_FILMS) }
        val byDecade = pickDecades(counted.mapValues { it.value.size }).map { EveningChannel(EveningChannelKind.DECADE, counted.getValue(it), it) }
        return fixed + byDecade
    }

    /** A decade channel needs at least this many films: fewer would repeat within an evening. */
    const val MIN_DECADE_FILMS = 8
    /** At most this many decade channels, the ones with the most films. */
    const val MAX_DECADES = 2
    /** Release years outside this range are metadata noise ("0", "9999"), not a decade. */
    private val YEARS = 1900..2099

    /** The decade a release year belongs to (1987 → 1980), or null for no usable year. */
    fun decadeOf(year: Int?): Int? = year?.takeIf { it in YEARS }?.let { it - it % 10 }

    /** Which decades get a channel from films counted per decade: enough films, most first (ties: the later decade). */
    fun pickDecades(counts: Map<Int, Int>, limit: Int = MAX_DECADES): List<Int> =
        counts.filter { (decade, count) -> decadeOf(decade) == decade && count >= MIN_DECADE_FILMS }
            .entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
            .take(limit).map { it.key }

    /** The number in a decade's name: "80" for 1980 ("80-talet", "The 80s"), the whole year from 2000 ("2000-talet"). */
    fun decadeLabel(decade: Int): Int = if (decade < 2000) decade % 100 else decade

    /**
     * The channel [delta] steps from [currentKey] in [lineup] (+1 the next, -1 the previous), wrapping
     * around at either end like a TV's channel list. Null when there is nowhere else to go: fewer than
     * two channels, or the current one is not in the lineup.
     */
    fun neighbour(lineup: List<EveningChannel>, currentKey: String, delta: Int): EveningChannel? {
        if (lineup.size < 2 || delta == 0) return null
        val index = lineup.indexOfFirst { it.key == currentKey }
        if (index < 0) return null
        return lineup[Math.floorMod(index + delta, lineup.size)]
    }

    /** Which channel tile the tab's focus enters: the one played last if it is still there, else the first. */
    fun entryKey(lineup: List<EveningChannel>, lastPlayedKey: String?): String? =
        lineup.firstOrNull { it.key == lastPlayedKey }?.key ?: lineup.firstOrNull()?.key
}
