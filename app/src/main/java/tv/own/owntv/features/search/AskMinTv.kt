package tv.own.owntv.features.search

import java.util.Locale

/**
 * Fråga MinTV (vision 2027, idé 7): a typed or spoken wish ("svensk komedi från 90-talet", "något kort och
 * roligt", "film med Brad Pitt") read into filters by plain rules over the local metadata. No model and
 * nothing leaves the device: the filters become one bounded SQL query ([AskReader]).
 *
 * [parse] returns null for a text that carries no wish, so an ordinary title search is untouched.
 */
internal data class AskQuery(
    /** null = films and series. */
    val kind: Kind? = null,
    /** Genre names as TMDB writes them, in English and Swedish; any one matches. */
    val genres: Set<String> = emptySet(),
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minRating: Double? = null,
    /** ISO 639-1. */
    val language: String? = null,
    val short: Boolean = false,
    val person: String? = null,
) {
    enum class Kind { MOVIE, SERIES }

    /** How many separate wishes the text held; two or more lead the results. */
    val signals: Int get() = listOf(genres.isNotEmpty(), yearFrom != null, minRating != null, language != null, short, person != null)
        .count { it }
}

internal object AskMinTv {
    const val SHORT_MAX_SECS = 100 * 60
    const val GOOD_RATING = 7.0

    fun parse(raw: String): AskQuery? {
        val text = raw.lowercase(Locale.ROOT).trim()
        if (text.length < 3) return null
        val words = text.split(WORD_SPLIT).filter { it.isNotEmpty() }
        var query = AskQuery()

        KIND_WORDS.entries.firstOrNull { (word, _) -> word in words }?.let { query = query.copy(kind = it.value) }

        val genres = GENRES.filter { (keys, _) -> keys.any { key -> words.any { stemMatches(it, key) } } }.flatMap { it.second }.toSet()
        if (genres.isNotEmpty()) query = query.copy(genres = genres)
        if (words.any { it in FUNNY }) query = query.copy(genres = query.genres + COMEDY)

        decade(text)?.let { (from, to) -> query = query.copy(yearFrom = from, yearTo = to) }
            ?: YEAR.find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { query = query.copy(yearFrom = it, yearTo = it) }

        if (words.any { it in GOOD } || text.contains("högt betyg") || text.contains("high rated")) query = query.copy(minRating = GOOD_RATING)
        if (words.any { it in SHORT }) query = query.copy(short = true, kind = query.kind ?: AskQuery.Kind.MOVIE)
        LANGUAGES.entries.firstOrNull { (word, _) -> word in words }?.let { query = query.copy(language = it.value) }

        PERSON.find(raw)?.groupValues?.get(1)?.trim()?.takeIf { it.split(' ').size in 2..4 && it.first().isUpperCase() }
            ?.let { query = query.copy(person = it) }

        return query.takeIf { it.signals > 0 }
    }

    /**
     * Filmserier i Fråga MinTV: what the wish is ABOUT once its person and time are taken out —
     * "Bond med Daniel Craig" → "Bond", "filmer med Tom Hanks från 90-talet" → "" — so the rest can name a
     * film series. Kind words ("filmer") and the little words before a time ("från") go too.
     */
    fun subject(raw: String): String {
        var text = withoutTimes(PERSON.replace(raw, " "))
        PERSON_ANY_CASE.find(text)?.let { text = text.removeRange(it.range) }
        return text.lowercase(Locale.ROOT).split(WORD_SPLIT)
            .filter { it.isNotEmpty() && it !in KIND_WORDS && it !in TIME_LINKS }.joinToString(" ")
    }

    /** The person a wish names, also typed or spoken in lower case at its end ("bond med daniel craig").
     *  Only a candidate: the series reader accepts it only when TMDB knows exactly that name. */
    fun personCandidate(raw: String): String? =
        PERSON.find(raw)?.groupValues?.get(1)?.trim() ?: PERSON_ANY_CASE.find(withoutTimes(raw))?.groupValues?.get(1)?.trim()

    /** The wish with its decade, century or year phrase ("från 90-talet") taken out; kept in its own case. */
    private fun withoutTimes(raw: String): String {
        var text = raw
        for (r in listOf(CENTURY_PHRASE, DECADE_PHRASE, YEAR)) text = r.replace(text, " ")
        DECADE_WORDS.keys.forEach { text = text.replace(it, " ", ignoreCase = true) }
        return text.trim()
    }

    /**
     * A genre key is a word stem ("komedi" matches "komedin"), except the short English stems in
     * [WHOLE_WORD_GENRES], which must be the whole word: "war" is no stem of "Star Wars" or "Warcraft".
     */
    private fun stemMatches(word: String, key: String): Boolean =
        if (key in WHOLE_WORD_GENRES) word == key else word.startsWith(key)

    /**
     * "90-talet", "1990-talet", "nittiotalet", "90s", "the 1990s" → 1990..1999.
     * F7c: in Swedish "1900-talet" and "2000-talet" are the century (1900..1999, 2000..2099), unless
     * the wish says "första decenniet"; "00-talet" and the English "2000s" stay the decade.
     */
    private fun decade(text: String): Pair<Int, Int>? {
        CENTURY.find(text)?.groupValues?.get(1)?.toInt()?.let { c ->
            return if (FIRST_DECADE.containsMatchIn(text)) c to c + 9 else c to c + 99
        }
        DECADE.find(text)?.groupValues?.get(1)?.let { d ->
            val n = d.toInt()
            val start = when {
                n >= 1900 -> n
                n >= 30 -> 1900 + n
                else -> 2000 + n
            }
            if (start % 10 == 0) return start to start + 9
        }
        DECADE_WORDS.entries.firstOrNull { (word, _) -> text.contains(word) }?.let { return it.value to it.value + 9 }
        return null
    }

    private val WORD_SPLIT = Regex("""[^\p{L}\d-]+""")
    private val DECADE = Regex("""\b((?:19|20)?\d0)(?:-talet|-tal|s|'s)\b""")
    private val CENTURY = Regex("""\b((?:19|20)00)-tal""")
    private val FIRST_DECADE = Regex("""första\s+(?:decenni|tio)""")
    private val YEAR = Regex("""\b(?:från|from|år|in)\s+((?:19|20)\d\d)\b""")
    /** "med Brad Pitt", "with Meryl Streep": a capitalised name, read from the original text. */
    private val PERSON = Regex("""(?:\bmed\b|\bwith\b|\bstarring\b)\s+(\p{Lu}[\p{L}'-]+(?:\s+\p{Lu}[\p{L}'-]+){1,3})""")
    /** "med daniel craig" at the end of the wish, any case, two or three words. */
    private val PERSON_ANY_CASE = Regex("""(?i)(?:\bmed\b|\bwith\b|\bstarring\b)\s+([\p{L}'-]{2,}(?:\s+[\p{L}'-]{2,}){1,2})\s*$""")
    private val DECADE_PHRASE = Regex("""(?i)(?:\b(?:från|from|på|i|in)\s+)?(?:the\s+)?\b(?:19|20)?\d0(?:-talet|-tal|s|'s)\b""")
    private val CENTURY_PHRASE = Regex("""(?i)(?:\b(?:från|from|på|i|in)\s+)?\b(?:19|20)00-talet\b""")
    private val TIME_LINKS = setOf("från", "from", "på", "i", "in", "the")

    private val KIND_WORDS = linkedMapOf(
        "film" to AskQuery.Kind.MOVIE, "filmer" to AskQuery.Kind.MOVIE, "movie" to AskQuery.Kind.MOVIE, "movies" to AskQuery.Kind.MOVIE,
        "serie" to AskQuery.Kind.SERIES, "serier" to AskQuery.Kind.SERIES, "series" to AskQuery.Kind.SERIES, "show" to AskQuery.Kind.SERIES,
    )
    private val COMEDY = setOf("Comedy", "Komedi")
    private val FUNNY = setOf("rolig", "roligt", "roliga", "funny", "kul")
    private val GOOD = setOf("bra", "bästa", "best", "good", "toppbetyg")
    private val SHORT = setOf("kort", "korta", "short")
    private val LANGUAGES = linkedMapOf(
        "svensk" to "sv", "svenska" to "sv", "svenskt" to "sv", "swedish" to "sv",
        "engelsk" to "en", "engelska" to "en", "english" to "en",
        "norsk" to "no", "norska" to "no", "dansk" to "da", "danska" to "da", "finsk" to "fi", "finska" to "fi",
    )
    private val DECADE_WORDS = linkedMapOf(
        "sextiotalet" to 1960, "sjuttiotalet" to 1970, "åttiotalet" to 1980, "nittiotalet" to 1990,
    )

    private val WHOLE_WORD_GENRES = setOf("war")

    /** Word stems (Swedish and English) → the genre names TMDB uses in both languages. */
    private val GENRES: List<Pair<List<String>, Set<String>>> = listOf(
        listOf("komedi", "comed") to COMEDY,
        listOf("thriller", "rysare") to setOf("Thriller"),
        listOf("skräck", "horror", "läskig") to setOf("Horror", "Skräck"),
        listOf("action") to setOf("Action"),
        listOf("drama") to setOf("Drama"),
        listOf("dokumentär", "documentar") to setOf("Documentary", "Dokumentär"),
        listOf("familj", "family", "barnfilm") to setOf("Family", "Familj"),
        listOf("animerad", "tecknad", "animat") to setOf("Animation", "Animerat"),
        listOf("romantisk", "romantik", "romance", "romantic") to setOf("Romance", "Romantik"),
        listOf("sci-fi", "science", "rymd") to setOf("Science Fiction", "Sci-Fi & Fantasy"),
        listOf("deckare", "krim", "crime") to setOf("Crime", "Kriminal", "Krimi"),
        listOf("äventyr", "adventure") to setOf("Adventure", "Äventyr", "Action & Adventure"),
        listOf("fantasy") to setOf("Fantasy", "Sci-Fi & Fantasy"),
        listOf("krigsfilm", "krig", "war") to setOf("War", "Krig", "War & Politics"),
        listOf("western") to setOf("Western"),
        listOf("mysterium", "mystery", "mysteri") to setOf("Mystery", "Mysterium"),
        listOf("musikal", "musical") to setOf("Music", "Musik"),
    )
}

/** One part of a wish as Search shows it (F7d): a button that turns that part off and on again. */
internal enum class AskPart { KIND, GENRE, YEARS, RATING, LANGUAGE, SHORT, PERSON }

/** The parts this wish holds, in the order they are shown. */
internal fun AskQuery.parts(): List<AskPart> = buildList {
    if (kind != null) add(AskPart.KIND)
    if (genres.isNotEmpty()) add(AskPart.GENRE)
    if (yearFrom != null) add(AskPart.YEARS)
    if (minRating != null) add(AskPart.RATING)
    if (language != null) add(AskPart.LANGUAGE)
    if (short) add(AskPart.SHORT)
    if (person != null) add(AskPart.PERSON)
}

/** The wish with the [dropped] parts left out. */
internal fun AskQuery.without(dropped: Set<AskPart>): AskQuery = copy(
    kind = if (AskPart.KIND in dropped) null else kind,
    genres = if (AskPart.GENRE in dropped) emptySet() else genres,
    yearFrom = if (AskPart.YEARS in dropped) null else yearFrom,
    yearTo = if (AskPart.YEARS in dropped) null else yearTo,
    minRating = if (AskPart.RATING in dropped) null else minRating,
    language = if (AskPart.LANGUAGE in dropped) null else language,
    short = short && AskPart.SHORT !in dropped,
    person = if (AskPart.PERSON in dropped) null else person,
)

/** The ids of the results that answer a wish (F7b), by section. */
internal data class AskedIds(val movies: Set<Long>, val series: Set<Long>)

/** The films of a series a search named (Filmserier), in release order, and how many the provider lacks. */
internal data class SeriesHits(val name: String, val movies: List<Long>, val missing: Int)
