package tv.own.owntv.features.eveningchannel

import java.util.Locale

/** The channels the prototype derives from the movie catalog. Pure: names in, kinds out. */
internal enum class EveningChannelKind(val seedKey: String) {
    /** "Ikväll för dig": the most recently added movies in the library. */
    TONIGHT("mintv-evening:tonight"),
    /** Movie categories named horror / skräck. */
    HORROR("mintv-evening:horror"),
    /** Movie categories named Swedish / svensk / nordic, or tagged "SE |". */
    SWEDISH("mintv-evening:swedish"),
    ;

    val seed: Long get() = EveningSchedule.seedOf(seedKey)
}

internal data class EveningChannel(val kind: EveningChannelKind, val films: List<EveningFilm>)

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

    /** Channels in display order, each with enough films; empty kinds are left out. */
    fun assemble(films: Map<EveningChannelKind, List<EveningFilm>>): List<EveningChannel> =
        EveningChannelKind.entries.mapNotNull { kind ->
            val list = films[kind].orEmpty().distinctBy { it.id }.take(MAX_FILMS)
            if (list.size < MIN_FILMS) null else EveningChannel(kind, list)
        }
}
