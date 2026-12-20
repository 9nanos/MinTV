package tv.own.owntv.features.discovery

import java.util.Locale

/**
 * Profilens lins (C14): which of a title's copies a profile sees first. Providers list one film several
 * times ("SE| Dune", "EN| Dune", "4K| Dune [MULTI-SUB]"). The lens reads the language and quality tags in
 * the name's prefix and brackets, and puts the copy in the profile's own languages first (the audio and
 * subtitle languages it chose for the player, then the app's language), quality second. A copy with no
 * tags is neutral: it ranks under a copy in a preferred language and above one in another language.
 *
 * Only an order. Nothing is hidden: every other copy stays one press away in the variant picker.
 */
internal class CopyLens(languages: List<String>) {
    /** ISO 639-1 codes, best first, without blanks or repeats. */
    val languages: List<String> = languages.mapNotNull(::iso).distinct()

    /** Higher is better. Language outweighs quality: a Swedish HD copy beats an English 4K one for a Swedish profile. */
    fun score(name: String): Int {
        val tags = tags(name)
        val langs = tags.mapNotNull { LANGUAGE_TAGS[it] }.distinct()
        val language = when {
            languages.isEmpty() -> NEUTRAL // No preference: language says nothing, quality alone orders.
            langs.isEmpty() -> if (MULTI in tags) MULTI_SCORE else NEUTRAL
            else -> langs.maxOf { lang -> languages.indexOf(lang).let { if (it < 0) OTHER else LANGUAGE_TOP - it * LANGUAGE_STEP } }
        }
        val quality = tags.mapNotNull { QUALITY_TAGS[it] }.maxOrNull() ?: 0
        return language * 10 + quality
    }

    /** Best copy first; equal copies keep [then]'s order. */
    fun order(then: Comparator<DiscoveryCard>): Comparator<DiscoveryCard> =
        compareByDescending<DiscoveryCard> { score(it.name) }.then(then)

    /**
     * Search results (C14b): the copies of one title stay where the title's first copy ranked, with the
     * profile's best copy first. Titles never move relative to each other; nothing is dropped.
     */
    fun <T> groupCopies(items: List<T>, key: (T) -> String, name: (T) -> String): List<T> {
        if (languages.isEmpty() || items.size < 2) return items
        val groups = LinkedHashMap<String, MutableList<T>>()
        items.forEach { groups.getOrPut(key(it)) { mutableListOf() } += it }
        return groups.values.flatMap { copies -> if (copies.size < 2) copies else copies.sortedByDescending { score(name(it)) } }
    }

    companion object {
        val NONE: CopyLens by lazy { CopyLens(emptyList()) }

        /** The active profile's lens: its player languages, then the app's language. */
        fun of(audio: String?, subtitles: String?, appLanguage: String = Locale.getDefault().language): CopyLens =
            CopyLens(listOfNotNull(audio, subtitles, appLanguage))

        private const val LANGUAGE_TOP = 50
        private const val LANGUAGE_STEP = 5
        private const val MULTI_SCORE = 12
        private const val NEUTRAL = 10
        private const val OTHER = 0
        private const val MULTI = "MULTI"
        private val PREFIX = Regex("""^\s*([\p{L}\d+\- ]{1,14}?)\s*\|""")
        private val BRACKET = Regex("""[\[(]([^\])]{1,24})[\])]""")
        private val SPLIT = Regex("""[^\p{L}\d+]+""")

        /** "swe,sv" / "sv-SE" / "Swedish" → "sv". Blank or unknown → null. */
        fun iso(raw: String?): String? {
            val code = raw?.split(',', ';')?.firstOrNull()?.trim()?.substringBefore('-')?.substringBefore('_')
                ?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            return LANGUAGE_TAGS[code] ?: code.lowercase(Locale.ROOT).takeIf { it.length == 2 }
        }

        /**
         * Upper-case tokens from the name's prefix before a bar ("SE|", "4K-SE |") and every [bracket] or
         * (bracket). Only a bar marks a prefix: "It: Chapter Two" is a title, not an Italian copy.
         */
        fun tags(name: String): Set<String> {
            val out = HashSet<String>()
            val prefix = PREFIX.find(name)?.groupValues?.get(1)
            prefix?.let { out += tokens(it) }
            BRACKET.findAll(name).forEach { out += tokens(it.groupValues[1]) }
            return out
        }

        private fun tokens(text: String): List<String> =
            text.split(SPLIT).filter { it.isNotEmpty() }.map { it.uppercase(Locale.ROOT) }

        private val LANGUAGE_TAGS: Map<String, String> = buildMap {
            listOf("SE", "SV", "SWE", "SWEDISH", "SVENSK", "SVENSKA").forEach { put(it, "sv") }
            listOf("EN", "ENG", "ENGLISH", "UK", "US").forEach { put(it, "en") }
            listOf("NO", "NOR", "NOB", "NORSK", "NORWEGIAN").forEach { put(it, "no") }
            listOf("DK", "DA", "DAN", "DANSK", "DANISH").forEach { put(it, "da") }
            listOf("FI", "FIN", "SUOMI", "FINNISH").forEach { put(it, "fi") }
            listOf("DE", "GER", "DEU", "GERMAN").forEach { put(it, "de") }
            listOf("FR", "FRA", "FRE", "FRENCH").forEach { put(it, "fr") }
            listOf("ES", "SPA", "SPANISH").forEach { put(it, "es") }
            listOf("IT", "ITA", "ITALIAN").forEach { put(it, "it") }
            listOf("NL", "NLD", "DUT", "DUTCH").forEach { put(it, "nl") }
            listOf("PL", "POL", "POLISH").forEach { put(it, "pl") }
            listOf("TR", "TUR", "TURKISH").forEach { put(it, "tr") }
            listOf("AR", "ARA", "ARABIC").forEach { put(it, "ar") }
        }

        private val QUALITY_TAGS: Map<String, Int> = mapOf(
            "4K" to 4, "UHD" to 4, "2160P" to 4, "FHD" to 3, "1080P" to 3, "HD" to 2, "720P" to 2,
            "SD" to 1, "CAM" to -5,
        )
    }
}
