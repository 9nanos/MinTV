package tv.own.owntv.features.sports

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Matchen hittar dig (F4): a provider's booked pay-per-view slot names its event in a fixed shape,
 * "LIVE | Team A VS Team B | Mon 21 Dec 21:25 CET | … | PPV 10", with LIVE, NEXT or ENDED first.
 * [parse] reads it into an event a match card can show; any other channel name gives null.
 * Pure, so the channel lists, the Sport tab and the team pages can all share it.
 */
internal data class PpvEvent(
    val status: Status,
    val home: String,
    val away: String,
    /** Kick-off in epoch millis, or null when the name carries no time this parser trusts. */
    val startMs: Long?,
    /** The slot's own label ("PPV 10"), or null. */
    val slot: String?,
) {
    enum class Status { LIVE, NEXT, ENDED }
}

internal object PpvEvents {
    private val split = Regex("\\s*\\|\\s*")
    private val versus = Regex("\\s+(?:VS\\.?|V\\.?)\\s+", RegexOption.IGNORE_CASE)
    private val time = Regex("^(?:[A-Za-z]{3}\\s+)?(\\d{1,2})\\s+([A-Za-z]{3})\\s+(\\d{1,2}):(\\d{2})(?:\\s+([A-Za-z]{2,4}))?$")
    private val slotLabel = Regex("^(?:PPV|EVENT)\\s*\\d{1,3}$", RegexOption.IGNORE_CASE)
    private val months = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
    private val zones = mapOf(
        "CET" to "Europe/Paris", "CEST" to "Europe/Paris", "GMT" to "Europe/London", "BST" to "Europe/London",
        "UK" to "Europe/London", "UTC" to "UTC", "ET" to "America/New_York", "EST" to "America/New_York",
        "EDT" to "America/New_York",
    )

    fun parse(name: String, now: Long = System.currentTimeMillis()): PpvEvent? {
        val parts = name.trim().split(split).filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val status = runCatching { PpvEvent.Status.valueOf(parts[0].uppercase(Locale.ROOT)) }.getOrNull() ?: return null
        val teams = parts[1].split(versus)
        if (teams.size != 2 || teams.any { it.isBlank() }) return null
        val start = parts.drop(2).firstNotNullOfOrNull { start(it, now) }
        val slot = parts.drop(2).lastOrNull { slotLabel.matches(it) }
        return PpvEvent(status, teams[0].trim(), teams[1].trim(), start, slot)
    }

    /** "Mon 21 Dec 21:25 CET" → epoch millis in the year that puts it nearest [now]. */
    private fun start(text: String, now: Long): Long? {
        val m = time.find(text.trim()) ?: return null
        val month = months.indexOf(m.groupValues[2].uppercase(Locale.ROOT)) + 1
        if (month == 0) return null
        val zone = m.groupValues[5].takeIf { it.isNotEmpty() }?.let { zones[it.uppercase(Locale.ROOT)] ?: return null } ?: "UTC"
        val day = m.groupValues[1].toInt(); val hour = m.groupValues[3].toInt(); val minute = m.groupValues[4].toInt()
        val year = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.of(zone)).year
        return (year - 1..year + 1).mapNotNull { y ->
            runCatching { LocalDateTime.of(y, month, day, hour, minute).atZone(ZoneId.of(zone)).toInstant().toEpochMilli() }.getOrNull()
        }.minByOrNull { kotlin.math.abs(it - now) }
    }
}
