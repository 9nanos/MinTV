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
    /** The parts between the time and the slot label ("Svensk hockey", a league or a channel family), as written. */
    val family: List<String> = emptyList(),
) {
    enum class Status { LIVE, NEXT, ENDED }
}

internal object PpvEvents {
    private val split = Regex("\\s*\\|\\s*")
    private val versus = Regex("\\s+(?:VS\\.?|V\\.?)\\s+", RegexOption.IGNORE_CASE)
    // Some families write "Lag A - Lag B"; only a dash with spaces on both sides, so "Wall-E" never splits.
    private val dash = Regex("\\s+[-–]\\s+")
    private val time = Regex("^(?:[A-Za-z]{3}\\s+)?(\\d{1,2})\\s+([A-Za-z]{3})\\s+(\\d{1,2}):(\\d{2})(?:\\s+([A-Za-z]{2,4}))?(?:\\s*\\([A-Za-z]{2}\\))?$")
    // "PPV 10", and with a family in front: "SE: EXPRESSEN PPV 1".
    private val slotLabel = Regex("^(?:.*[\\s:])?(?:PPV|EVENT)\\s*\\d{1,3}$", RegexOption.IGNORE_CASE)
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
        val teams = parts[1].split(versus).takeIf { it.size == 2 } ?: parts[1].split(dash)
        if (teams.size != 2 || teams.any { it.isBlank() }) return null
        val rest = parts.drop(2)
        val start = rest.firstNotNullOfOrNull { start(it, now) }
        val slot = rest.lastOrNull { slotLabel.matches(it) }
        val family = rest.filter { it != slot && start(it, now) == null }
        return PpvEvent(status, teams[0].trim(), teams[1].trim(), start, slot, family)
    }

    /**
     * [parse], or a booked slot that names one event rather than two teams ("LIVE | TOUR DE SKI: SPRINT,
     * KLASSISK STIL (D/H) | Fri 01 Jan 10:45 CET (SE) | … | SE: PLAY+ PPV 3"): then [PpvEvent.home] is the
     * event and [PpvEvent.away] is empty. Only with a slot label, so a studio show's name never counts.
     */
    fun parseAny(name: String, now: Long = System.currentTimeMillis()): PpvEvent? {
        parse(name, now)?.let { return it }
        val parts = name.trim().split(split).filter { it.isNotEmpty() }
        if (parts.size < 3) return null
        val status = runCatching { PpvEvent.Status.valueOf(parts[0].uppercase(Locale.ROOT)) }.getOrNull() ?: return null
        val rest = parts.drop(2)
        val slot = rest.lastOrNull { slotLabel.matches(it) } ?: return null
        val start = rest.firstNotNullOfOrNull { start(it, now) }
        val family = rest.filter { it != slot && start(it, now) == null }
        return PpvEvent(status, parts[1].trim(), "", start, slot, family)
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
