package tv.own.owntv.core.metadata

/**
 * A metadata service that refuses this app (HTTP 401/403: no key, a wrong key, an edge rule) answers the
 * same to every call, so asking again only burns time and allowance. After a refusal the same endpoint
 * (base URL and key, compared by a fingerprint that is never logged) is left alone for [pauseMs]; a new
 * endpoint (the user adds a key or a server) is asked at once. Any other failure (offline, 5xx, a
 * timeout) pauses nothing: it may pass.
 */
class RefusalPause(private val pauseMs: Long = 30 * 60_000L, private val now: () -> Long = System::currentTimeMillis) {
    @Volatile private var refused: Pair<Int, Long>? = null

    /** Whether calls to [endpoint] should be skipped right now. */
    fun paused(endpoint: Int): Boolean = refused?.let { (who, until) -> who == endpoint && now() < until } == true

    /** Records [code] from [endpoint]; true when it is a refusal that starts a new pause (log it once). */
    fun record(endpoint: Int, code: Int): Boolean {
        if (code != 401 && code != 403) return false
        val fresh = !paused(endpoint)
        refused = endpoint to now() + pauseMs
        return fresh
    }

    /** A call that worked: the endpoint is not refused (a key that was just fixed). */
    fun clear(endpoint: Int) { if (refused?.first == endpoint) refused = null }
}
