package tv.own.owntv.features.live

import java.text.Normalizer
import java.util.Locale

internal enum class ChannelQuality { FHD, HD, SD, UNKNOWN, UHD;
    // Keep declaration order stable; advertised quality is not measured stream quality.
    val automaticRank: Int get() = when (this) {
        HD -> 0
        SD -> 1
        FHD -> 2
        UNKNOWN -> 3
        UHD -> 4
    }
}
internal enum class SwedishCollection { GENERAL, SPORT, NEWS, CHILDREN, OTHER }
internal data class SwedishName(val identity: String, val label: String, val quality: ChannelQuality,
    val collection: SwedishCollection, val order: Int)
internal data class SwedishVariant(val id: Long, val sourceId: Long, val stableKey: String, val rawName: String,
    val name: SwedishName, val number: Int?)
internal data class SwedishGroup(val identity: String, val label: String, val variants: List<SwedishVariant>) {
    fun preferred(key: String?, showUhd: Boolean): SwedishVariant? = variants.firstOrNull { it.stableKey == key }
        ?: variants.filter { showUhd || it.name.quality != ChannelQuality.UHD }
            .minWithOrNull(compareBy<SwedishVariant> { it.name.quality.automaticRank }.thenBy { it.sourceId }.thenBy { it.id })
}

/** Names are evidence of identity/advertised quality, never proof of stream reliability. */
internal object SwedishChannels {
    private val quality = Regex("(?i)(?<![a-z0-9])(?:ultra[ -]?hd|3840[x×]2160|2160p|1080p|720p|576p|480p|4k|uhd|fhd|hd|sd)(?![a-z0-9])")
    private val country = Regex("^(SE|SWE|SVERIGE|SWEDEN|[A-Z]{2})\\s*[:|]\\s*", RegexOption.IGNORE_CASE)
    private val suffix = Regex("\\s+(SE|SWE|SVERIGE|SWEDEN)$", RegexOption.IGNORE_CASE)
    private val general = listOf("SVT1", "SVT2", "TV3", "TV4", "Kanal 5", "TV6", "Sjuan", "TV8", "Kanal 9", "TV10", "Kanal 11", "TV12", "SVT24", "SVT Barn", "Kunskapskanalen")
    private val known = general + listOf("TV4 Hockey", "TV4 Sport Live 1", "TV4 Sport Live 2", "TV4 Sport Live 3", "TV4 Sport Live 4", "TV4 Sportkanalen", "TV4 Fotboll", "V Sport Premium", "V Sport Hockey", "V Sport Motor", "V Sport Vinter", "V Sport Extra", "V Sport Golf", "V Sport Fotboll", "V Sport 1", "V Sport 2", "V Sport 3", "Eurosport 1", "Eurosport 2", "Expressen TV", "BBC News", "CNN", "Al Jazeera", "Nickelodeon", "Nick Jr", "Disney Channel", "Cartoon Network")
    // Immutable recognition tables: the bounded catalog scan visits thousands of rows.
    private val knownByCompact = known.associateBy { it.lowercase(Locale.ROOT).replace(" ", "") }
    private val whitespace = Regex("\\s+")
    /**
     * Subtitle and audio tags ("[Multi-sub]", "(Multi-Subs)", "[EN]"): the same channel, so one card.
     * Beta 8 listed Animal Planet twice under Other, once as "FHD" and once as "[Multi-sub]".
     */
    private val streamTag = Regex("(?i)\\s*(?:\\[[^\\]]{1,24}]|\\((?:multi|sub|audio|eng?|sv|se)[^)]{0,20}\\))")
    private val sportLive = Regex("tv4sportlive[1-9][0-9]{0,2}")
    private val hockeyLive = Regex("(?:tv4|tv)hockeylive[1-9][0-9]{0,2}")
    // Viaplay's linear sport channels are listed both as "V Sport X" and "Viaplay (Sport) X": one channel, one card.
    // Vinter carries cross-country skiing, Golf the PGA/TGL golf, Extra and Viaplay Sport the darts.
    private val viaplaySport = Regex("(?:viaplay(?:sport)?|vsport)(premium|extra|hockey|motor|vinter|fotboll|football|golf|[1-9])")
    /**
     * General channels that also carry the owner's sports, so Hockey & sport always lists them too:
     * SHL on TV4/TV12, junior world championship and Euro Hockey Tour on SVT1/SVT2/SVT24,
     * darts and CHL on TV10, cross-country skiing on TV6 and Ski Classics on Kanal 5
     * (TV listings 7 Dec 2026 – 4 Jan 2027). Matched on identity, so it survives playlist changes.
     */
    // Canadian channels are only taken in where they carry the owner's sports: TSN shows the junior
    // world championship and Canada's pre-tournament games. Other Canadian channels stay out.
    private val canadaSuffix = Regex("\\s+CA$", RegexOption.IGNORE_CASE)
    private val tsn = Regex("tsn([1-5])")
    private val sportBroadcasters = setOf("svt1", "svt2", "svt24", "tv4", "kanal5", "tv6", "tv10", "tv12")
    /**
     * The sport channels that carry the owner's sports (SHL, junior world championship, golf, darts
     * world championship, cross-country skiing), from the same listings. Only these sit in Hockey & sport;
     * every other sport channel (Hockeyettan, football, motor …) is listed under Other instead.
     */
    private val ownersSport = setOf("tv4hockey", "tv4sportlive1", "tv4sportlive2", "tv4sportlive3", "tv4sportlive4",
        "tv4sportkanalen", "vsportgolf", "viaplaysport", "vsportextra", "vsportvinter", "eurosport2", "expressentv",
        "tsn1", "tsn2", "tsn3", "tsn4", "tsn5")
    private fun base(name: SwedishName) = name.identity.substringBefore(':')
    /** Whether Hockey & sport lists [name]: the owner's sport channels, general channels that carry them, and match slots. */
    fun inSport(name: SwedishName): Boolean = tab(name) == SwedishCollection.SPORT || base(name) in sportBroadcasters
    /** The one tab a channel is listed under first: news, children's and other sport channels sit under Other. */
    fun tab(name: SwedishName): SwedishCollection = when {
        SportPpvSlots.isSlot(name) -> SwedishCollection.SPORT
        name.collection == SwedishCollection.SPORT -> if (base(name) in ownersSport) SwedishCollection.SPORT else SwedishCollection.OTHER
        name.collection == SwedishCollection.NEWS || name.collection == SwedishCollection.CHILDREN -> SwedishCollection.OTHER
        else -> name.collection
    }
    fun isBroadcaster(name: SwedishName): Boolean = base(name) in sportBroadcasters
    fun recognize(raw: String): SwedishName? {
        if (raw.length !in 1..512) return null
        var value = Normalizer.normalize(raw, Normalizer.Form.NFKC).trim()
        val prefix = country.find(value)
        val prefixCountry = prefix?.groupValues?.get(1)?.uppercase(Locale.ROOT)
        var canadian = prefixCountry == "CA" || canadaSuffix.containsMatchIn(value)
        if (prefix != null && !canadian && prefixCountry !in setOf("SE", "SWE", "SVERIGE", "SWEDEN")) return null
        val tagged = prefix != null || suffix.containsMatchIn(value)
        if (prefix != null) value = value.substring(prefix.range.last + 1)
        value = suffix.replace(canadaSuffix.replace(value, ""), "")
        // The quality labels are only read once the name is known to be recognized: most rows of a
        // big playlist are not, and the catalog scan runs this for every row (roadmap A2h).
        val labelled = value
        value = quality.replace(streamTag.replace(value, " "), " ").replace(whitespace, " ").trim().trim('|', ':', '-', ' ')
        // Remove a Swedish suffix that was separated by a quality label (TV4 HD SE).
        value = suffix.replace(value, "").trim()
        canadian = canadian || canadaSuffix.containsMatchIn(value)
        if (canadian) value = canadaSuffix.replace(value, "").trim()
        val compact = value.lowercase(Locale.ROOT).replace(" ", "")
        if (canadian) return tsn.matchEntire(compact)?.let { m ->
            val n = m.groupValues[1].toInt()
            SwedishName("tsn$n", "TSN $n", qualityOf(labelled), SwedishCollection.SPORT, 1350 + n)
        }
        val exact = knownByCompact[compact]
            ?: when {
                compact in listOf("svt1värmland", "svt1varmland", "svt2värmland", "svt2varmland") ->
                    "${if (compact.startsWith("svt1")) "SVT1" else "SVT2"} Värmland"
                compact == "tv7" -> "Sjuan"
                compact == "tvhockey" -> "TV4 Hockey"
                // TV4 renamed it "Sportkanalen"; playlists use both names.
                compact == "sportkanalen" -> "TV4 Sportkanalen"
                // Viaplay's main linear sport channel, listed without a number since the V Sport rename.
                compact == "viaplaysport" -> "Viaplay Sport"
                sportLive.matches(compact) -> "TV4 Sport Live ${compact.removePrefix("tv4sportlive").toInt()}"
                hockeyLive.matches(compact) -> "TV4 Sport Live ${compact.substringAfter("hockeylive").toInt()}"
                viaplaySport.matches(compact) -> viaplaySport.matchEntire(compact)!!.groupValues[1].let { kind ->
                    "V Sport " + if (kind == "football") "Fotboll" else kind.replaceFirstChar { it.uppercase() }
                }
                // The shared SVT Barn/SVT24 channel; SVT24 carries junior world championship games.
                compact == "svtb/svt24" || compact == "svtbarn/svt24" -> "SVT24"
                else -> null
            }
        // Unknown suffixes (regions, +1, audio, alternate broadcasts) stay in a distinct identity.
        // Only country-tagged unknown names enter Other; untagged uncertain names stay in All.
        if (exact == null && !tagged) return null
        if (compact.isEmpty() || compact == "tv4playhockey") return null // An OTT service is not a linear channel.
        val q = qualityOf(labelled)
        val label = exact ?: value
        val collection = when {
            label in general || label.endsWith(" Värmland") -> SwedishCollection.GENERAL
            exact?.contains("Sport", true) == true || exact?.contains("Hockey", true) == true || exact?.startsWith("Eurosport") == true || exact?.startsWith("Viaplay ") == true || exact == "TV4 Fotboll" ||
                exact == "Expressen TV" -> SwedishCollection.SPORT // Expressen streams Swedish junior national-team hockey.
            exact in listOf("BBC News", "CNN", "Al Jazeera") -> SwedishCollection.NEWS
            exact in listOf("Nickelodeon", "Nick Jr", "Disney Channel", "Cartoon Network") -> SwedishCollection.CHILDREN
            else -> SwedishCollection.OTHER
        }
        return SwedishName(label.lowercase(Locale.ROOT).replace(" ", "").replace("värmland", "varmland"), label, q, collection,
            general.indexOf(label.substringBefore(" Värmland")).takeIf { it >= 0 } ?: sportOrder(label))
    }
    private fun qualityOf(name: String): ChannelQuality {
        val labels = quality.findAll(name).map { it.value.lowercase(Locale.ROOT).replace(" ", "").replace("-", "") }.toSet()
        return when {
            labels.any { it in setOf("4k", "uhd", "ultrahd", "2160p", "3840x2160", "3840×2160") } -> ChannelQuality.UHD
            labels.any { it in setOf("fhd", "1080p") } -> ChannelQuality.FHD
            labels.any { it in setOf("hd", "720p") } -> ChannelQuality.HD
            labels.any { it in setOf("sd", "576p", "480p") } -> ChannelQuality.SD
            else -> ChannelQuality.UNKNOWN
        }
    }
    private fun sportOrder(label: String): Int = when {
        label == "TV4 Hockey" -> 100
        label.startsWith("TV4 Sport Live ") -> 100 + (label.substringAfterLast(' ').toIntOrNull() ?: 999)
        label == "TV4 Sportkanalen" -> 1200
        label.startsWith("TV4 ") -> 1201
        label.startsWith("Viaplay ") || label.startsWith("V Sport ") -> 1250
        label.startsWith("Eurosport ") -> 1300 + (label.substringAfterLast(' ').toIntOrNull() ?: 9)
        else -> 1400
    }
    fun group(variants: List<SwedishVariant>, order: List<String> = emptyList(), hidden: Set<String> = emptySet()): List<SwedishGroup> =
        variants.filter { it.name.identity !in hidden }.groupBy { it.name.identity }.mapNotNull { (id, rows) ->
            // A name-only key occurring on different provider rows cannot identify a saved source.
            val unambiguous = rows.groupBy { it.stableKey }.values.mapNotNull { it.distinctBy { row -> row.id }.singleOrNull() }
            if (unambiguous.isEmpty()) null else SwedishGroup(id, unambiguous.first().name.label, unambiguous)
        }.sortedWith(compareBy<SwedishGroup> { order.indexOf(it.identity).takeIf { n -> n >= 0 } ?: (order.size + it.variants.first().name.order) }.thenBy { it.label })
}

/** "Värmland" for a regional service's label ("SVT1 Värmland"), null for a national channel. */
internal fun swedishRegion(label: String): String? = if (label.endsWith(REGION_VARMLAND)) REGION_VARMLAND.trim() else null

private const val REGION_VARMLAND = " Värmland"
