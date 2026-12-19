package tv.own.owntv.features.more

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * The crash Core's `CrashRecorder` left on disk, cut down to what fits one row of the error log.
 *
 * Until now the trace only left the device through *Export*; a crash that happened while nobody
 * was holding a laptop was invisible in the app itself. The row lets the viewer see that the app
 * went down, when, and with what — the rest stays in the exported file.
 */
internal data class LastCrash(
    /** Exception class without package, plus its message: `IllegalStateException: boom`. */
    val headline: String,
    /** When the process went down, or null when the stamp could not be read. */
    val atMs: Long?,
    /** The first stack frame in this app's own code, or null when the trace has none. */
    val ownFrame: String?,
)

/** The recorder's `Crashed <stamp> on thread …` line; [CrashNotice] keys on it too. */
internal val CRASHED_LINE = Regex("""^Crashed (\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}) on thread""")
private const val OWN_PACKAGE = "tv.own.owntv."

/**
 * Reads the text `CrashRecorder` writes (version line, device line, `Crashed <stamp> on thread …`,
 * a blank line, then the stack trace). The stamp was written in the device's own time zone, which
 * [zone] stands in for in tests. Returns null for blank or unrecognisable text, never throws.
 */
internal fun parseLastCrash(text: String?, zone: TimeZone = TimeZone.getDefault()): LastCrash? {
    if (text.isNullOrBlank()) return null
    val lines = text.lines()
    val crashedAt = lines.indexOfFirst { CRASHED_LINE.containsMatchIn(it) }
    if (crashedAt < 0) return null
    val stamp = CRASHED_LINE.find(lines[crashedAt])?.groupValues?.get(1)
    val atMs = stamp?.let {
        try {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = zone; isLenient = false }.parse(it)?.time
        } catch (_: ParseException) {
            null
        }
    }
    // The recorder appends its diagnostics after a "--- … ---" line; only the trace above it counts.
    val trace = lines.drop(crashedAt + 1).map { it.trim() }.takeWhile { !it.startsWith("--- ") }.filter { it.isNotEmpty() }
    val first = trace.firstOrNull() ?: return null
    // "Caused by:" names the real reason when the top exception only wraps it.
    val rootLine = trace.lastOrNull { it.startsWith("Caused by: ") }?.removePrefix("Caused by: ") ?: first
    val frame = trace.firstOrNull { it.startsWith("at $OWN_PACKAGE") }?.removePrefix("at ")
    return LastCrash(headline = withoutPackage(rootLine), atMs = atMs, ownFrame = frame)
}

/** `java.lang.IllegalStateException: a.b c` → `IllegalStateException: a.b c` (the message is kept). */
private fun withoutPackage(line: String): String {
    val colon = line.indexOf(':')
    val type = if (colon < 0) line else line.substring(0, colon)
    val rest = if (colon < 0) "" else line.substring(colon)
    return type.substringAfterLast('.') + rest
}
