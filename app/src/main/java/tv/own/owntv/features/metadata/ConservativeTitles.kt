package tv.own.owntv.features.metadata

import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.TitleNormalizer

/** Guard the pinned normalizer when it would discard meaningful title content.
 * No provider title is rewritten and no override is inserted/deleted automatically. */
internal object ConservativeTitles {
    private val prefix = Regex("(?i)^\\s*(?:SE|EN|SV|NO|DK|FI|DE|FR|4K|FHD|UHD|HD)\\s*[|:]\\s*")
    // The provider tags the normalizer strips too: "[Multi-Subs]", "[Multi-Audio]" and a bracketed language code
    // ("[EN]") are no title words, so "Pizza Night [Multi-Subs] [2024]" stays safe to match by name and year.
    private val tags = Regex("(?i)[\\[(](?:4K|FHD|UHD|HD|SD|HDR|HDR10|HEVC|H264|H265|X264|X265|MULTI-SUBS?|MULTI-AUDIO|DUAL-AUDIO|1080p|720p)[\\])]")
    private val languageTag = Regex("(?i)\\[(?:SE|SV|SWE|EN|ENG|UK|US|NO|DK|DA|FI|DE|FR|ES|IT|NL|PL|TR|AR|NORDIC|MULTI)\\]")
    private val yearTag = Regex("[\\[(](19[0-9]{2}|20[0-9]{2})[\\])]\\s*$")
    fun safeForAutoMatch(raw: String): Boolean {
        var safe = raw.trim()
        do { val previous = safe; safe = safe.replace(prefix, ""); if (safe == previous) break } while (true)
        safe = safe.replace(tags, " ").replace(languageTag, " ").replace(yearTag, " ").replace(Regex("\\s+"), " ").trim()
        val legacy = TitleNormalizer.normalize(raw).query
        return safe.isNotBlank() && safe.equals(legacy, ignoreCase = true)
    }
}

/**
 * A film or series title as a poster shows it (F2 del 1): without the provider's leading language or
 * quality prefixes ("SE| ", "4K| ", "EN: ") and its quality tags ("[4K]", "(FHD)", a trailing "4K").
 * The year and everything else stay. Display only: matching, sorting and stored names keep the
 * provider's own spelling, and a title that would be empty is shown as the provider wrote it.
 */
internal object VodTitles {
    // Any two or three capitals before a bar ("SE|", "NF |"); before a colon only known codes, since a
    // colon also ends real titles ("Alien: Romulus" never matches, "UK: Alien" does).
    private val barPrefix = Regex("^\\s*(?:[A-Z]{2,3}|4K|8K)\\s*\\|\\s*")
    private val colonPrefix = Regex("^\\s*(?:SE|SV|EN|UK|US|NO|DK|FI|DE|FR|NL|4K|FHD|UHD|HD)\\s*:\\s*")
    private val bracketTag = Regex("(?i)\\s*[\\[(](?:4K|8K|FHD|UHD|HD|SD|HDR|HDR10|DV|HEVC|H264|H265|X264|X265|MULTI-SUBS?|MULTI-AUDIO|DUAL-AUDIO|1080p|2160p|720p)[\\])]")
    // Square-bracketed language codes ("[EN]", "[SE]", "[SC]", "[NORDIC]") and a bracketed year, "[2024]" or
    // "(2024)": the year is shown in the card's own line, never lost (beta 8 showed it twice, "Dexter (2025) 2025").
    private val bracketLanguage = Regex("(?i)\\s*\\[(?:SE|SV|SWE|SC|EN|ENG|UK|US|NO|DK|DA|FI|DE|FR|ES|IT|NL|PL|TR|AR|NORDIC|MULTI)\\]")
    private val bracketYear = Regex("\\s*[\\[(](?:19|20)\\d\\d[\\])]")
    private val anyYear = Regex("[\\[(]((?:19|20)\\d\\d)[\\])]")

    /** The year a provider wrote in the name, "[2024]" or "(2024)", for cards whose catalog row has none. */
    fun year(raw: String): Int? = anyYear.findAll(raw).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
    private val trailingTag = Regex("(?i)\\s+[-|]?\\s*(?:4K|8K|UHD|FHD|HDR|HEVC|H265)$")
    private val spaces = Regex("\\s+")

    // Providers file section dividers as titles: "▬▬ MOVIE: English ▬▬", "===== 4K =====", "#### NEW ####".
    private val ornamentRun = Regex("^\\s*[=#*~_\\-]{3,}|[=#*~_\\-]{3,}\\s*$")

    /**
     * True for a provider's section divider posing as a title: it opens with a box, block or shape glyph
     * (U+2500–U+25FF, "▬", "━", "■") or opens or closes with three or more of = # * ~ _ -. A real title
     * never does: "M*A*S*H", "Wall-E" and "#Alive" keep their single marks.
     */
    fun isDivider(raw: String): Boolean {
        val name = raw.trim()
        if (name.isEmpty()) return false
        if (name.first().code in 0x2500..0x25FF) return true
        return ornamentRun.containsMatchIn(name)
    }

    private val marks = Regex("\\p{M}+")

    /**
     * The provider's name with the letters it lost put back from the verified TMDB title: "Snostormen [SE]"
     * becomes "Snöstormen [SE]" when TMDB says "Snöstormen". Only when the two differ in accents alone, so
     * a translated or different title never replaces the provider's; tags and the year stay as written.
     */
    fun withAccents(raw: String, tmdbTitle: String?): String {
        val tmdb = tmdbTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return raw
        val fixed = repaired(raw)
        val shown = display(fixed)
        if (shown == tmdb || !lostLettersOnly(shown, tmdb, whole = true)) return fixed
        val at = fixed.indexOf(shown)
        if (at < 0 || fixed.indexOf(shown, at + 1) >= 0) return fixed
        return fixed.replaceRange(at, at + shown.length, tmdb)
    }

    /**
     * True when [providerName] is [correct] (or, with [prefix], starts a word with it) with only accented
     * letters broken: shown without the accent ("Snostormen"), as "?" or "\uFFFD" ("Sn?stormen"), as
     * UTF-8 read as Latin-1 ("SnÃ¶stormen") or dropped ("Snstormen"). Search uses it to find the
     * provider's spelling from the right one; at most a quarter of the letters, and three, may be lost.
     */
    fun brokenSpellingOf(providerName: String, correct: String, prefix: Boolean = false): Boolean {
        val shown = display(repaired(providerName))
        val want = correct.trim()
        if (want.length < 3) return false
        if (!prefix) return lostLettersOnly(shown, want, whole = true)
        return shown.indices.any { at ->
            (at == 0 || !shown[at - 1].isLetterOrDigit()) && lostLettersOnly(shown.substring(at), want, whole = false)
        }
    }

    /** UTF-8 that a provider re-read as Latin-1 or CP1252, put back: "SnÃ¶stormen" → "Snöstormen". */
    fun repaired(raw: String): String {
        if (raw.indexOf(LEAD) < 0) return raw
        var out = raw
        for ((broken, right) in mojibake) out = out.replace(broken, right)
        return out
    }

    // The two-byte UTF-8 form of a letter starts with 0xC3, which Latin-1 shows as "Ã".
    private val LEAD = 0xC3.toChar()
    // CP1252 shows four of the second bytes as punctuation instead of Latin-1's control codes.
    private val cp1252 = mapOf(0x84 to 0x201E, 0x85 to 0x2026, 0x89 to 0x2030, 0x96 to 0x2013)
    private val mojibake: List<Pair<String, String>> =
        intArrayOf(0xE5, 0xE4, 0xF6, 0xE9, 0xFC, 0xF8, 0xE6, 0xC5, 0xC4, 0xD6, 0xC9).flatMap { code ->
            val right = code.toChar().toString()
            val second = right.toByteArray(Charsets.UTF_8)[1].toInt() and 0xFF
            listOfNotNull(second, cp1252[second]).distinct().map { charArrayOf(LEAD, it.toChar()).concatToString() to right }
        }

    /**
     * [shown] equals [title] letter by letter, except where [title] has an accented letter that [shown]
     * lost: written plain, as "?" or "\uFFFD", or left out. With [whole] false [shown] may go on after
     * [title] ends. The lost letters are at most three and a quarter of the title, so "Sn" never becomes
     * "Snöstormen".
     */
    private fun lostLettersOnly(shown: String, title: String, whole: Boolean): Boolean {
        val a = shown.lowercase(java.util.Locale.ROOT)
        val b = title.lowercase(java.util.Locale.ROOT)
        val budget = minOf(3, b.count { it.isLetter() } / 4)
        // lost[i][j]: fewest lost letters to match a[i..] against b[j..]; MAX when it cannot.
        val none = Int.MAX_VALUE
        val lost = Array(a.length + 1) { IntArray(b.length + 1) { none } }
        for (i in a.length downTo 0) for (j in b.length downTo 0) {
            lost[i][j] = when {
                j == b.length -> if (i == a.length || !whole) 0 else none
                else -> {
                    val c = b[j]
                    val accented = c.code in 0xC0..0x24F && c.isLetter()
                    var best = none
                    if (i < a.length && (a[i] == c || accented && base(a[i]) == base(c))) best = lost[i + 1][j + 1]
                    if (accented && i < a.length && (a[i] == '?' || a[i].code == 0xFFFD)) best = minOf(best, lost[i + 1][j + 1].plusOne())
                    if (accented) best = minOf(best, lost[i][j + 1].plusOne())
                    best
                }
            }
        }
        return lost[0][0] <= budget
    }

    private fun Int.plusOne() = if (this == Int.MAX_VALUE) this else this + 1

    private fun base(c: Char): String = fold(c.toString())

    private fun fold(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(marks, "").lowercase(java.util.Locale.ROOT)

    fun display(raw: String): String {
        var title = repaired(raw).trim()
        while (true) {
            val next = title.replaceFirst(barPrefix, "").replaceFirst(colonPrefix, "")
            if (next == title) break
            title = next
        }
        title = title.replace(bracketTag, " ").replace(bracketLanguage, " ").replace(bracketYear, " ")
        while (true) {
            val next = title.replace(trailingTag, "")
            if (next == title) break
            title = next
        }
        title = title.replace(spaces, " ").trim()
        return title.ifEmpty { raw.trim() }
    }
}

internal suspend fun MetadataRepository.resolveSafeMovie(movie: MovieEntity) =
    withSafeMetadataSearch(movie.name, { movieOverride(movie) != null }) { resolveMovie(movie) }

internal suspend fun MetadataRepository.resolveSafeSeries(series: SeriesEntity) =
    withSafeMetadataSearch(series.name, { seriesOverride(series) != null }) { resolveSeries(series) }

internal suspend fun MetadataRepository.cachedSafeMoviePosters(movies: List<MovieEntity>) =
    cachedMoviePosters(movies)

internal suspend fun MetadataRepository.cachedSafeSeriesPosters(series: List<SeriesEntity>) =
    cachedSeriesPosters(series)

internal suspend fun MetadataRepository.resolveSafeEpisode(series: SeriesEntity, episode: EpisodeEntity) =
    withSafeMetadataSearch(series.name, { seriesOverride(series) != null }) { resolveEpisode(series, episode) }

internal suspend fun MetadataRepository.cachedSafeSeasonEpisodes(series: SeriesEntity, episodes: List<EpisodeEntity>) =
    cachedSeasonEpisodes(series, episodes)

internal suspend fun MetadataRepository.resolveSafeSeasonEpisodes(series: SeriesEntity, episodes: List<EpisodeEntity>) =
    withSafeMetadataSearch(series.name, { seriesOverride(series) != null }) { resolveSeasonEpisodes(series, episodes) }

/** Block only a NEW automatic search, not existing matches, ID details or cache-only lookups.
 * Coroutine context follows Core's IO work without leaking into another profile/request. */
internal class MetadataSearchAbstention : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<MetadataSearchAbstention>
}

internal suspend fun <T> withSafeMetadataSearch(raw: String, hasOverride: suspend () -> Boolean,
    resolve: suspend () -> T): T =
    if (ConservativeTitles.safeForAutoMatch(raw) || hasOverride()) resolve()
    else withContext(MetadataSearchAbstention()) { resolve() }
