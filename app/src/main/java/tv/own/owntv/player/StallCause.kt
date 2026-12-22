package tv.own.owntv.player

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * B31 "Varför hackar det?": when a live channel keeps stalling, say in plain words whether it is the
 * provider, the home network or the box, and only when the measurements back it. Anything less certain
 * is [StallCause.Unknown]: a wrong culprit is worse than none, because it sends the viewer to restart a
 * router that was fine.
 *
 * Pure: everything measured is passed in, so the verdicts are unit-testable.
 */
internal sealed interface StallCause {
    /** The stream arrived at [deliveredBps] while it needs [neededBps], over a connection that is strong. */
    data class ProviderSlow(val deliveredBps: Long, val neededBps: Long) : StallCause
    /** The stream slowed down, and the Wi-Fi signal is weak. */
    data object WeakWifi : StallCause
    /** The stream arrives fast enough, but the box drops frames: it cannot keep up with the picture. */
    data object Device : StallCause
    data object Unknown : StallCause
}

/** The box's own link to the home network, read from Android when the cause is needed. */
internal data class LinkReading(val ethernet: Boolean, val wifiRssiDbm: Int?)

internal object StallCauses {
    /** Stalls of one channel, this close together, before the player names a cause. */
    const val STALLS_BEFORE_CAUSE = 2
    const val STALL_WINDOW_MS = 5 * 60_000L

    /** Wi-Fi at or below this is weak (Android's own two-bar line sits around −75 dBm). */
    const val WEAK_WIFI_DBM = -75
    /** Wi-Fi at or above this is strong enough not to be the bottleneck for a TV stream. */
    const val STRONG_WIFI_DBM = -65
    /** Arriving below this share of what the stream needs counts as too slow. */
    const val SLOW_SHARE = 0.75
    /** A "before" rate below this says nothing about the stream's needs (it was barely playing). */
    const val MIN_MEANINGFUL_BPS = 500_000L

    /** Whether [reading] shows the stream arriving well below what it needs (the provider or the line, not unevenness). */
    fun starved(reading: tv.own.owntv.player.DeliveryReading?): Boolean {
        val needed = reading?.let { r -> r.declaredBps ?: r.beforeBps?.takeIf { it >= MIN_MEANINGFUL_BPS } } ?: return false
        return reading.recentBps < needed * SLOW_SHARE
    }

    fun cause(
        reading: tv.own.owntv.player.DeliveryReading?,
        link: LinkReading?,
        droppingFrames: Boolean,
    ): StallCause {
        val needed = reading?.let { r -> r.declaredBps ?: r.beforeBps?.takeIf { it >= MIN_MEANINGFUL_BPS } }
        val slow = reading != null && needed != null && reading.recentBps < needed * SLOW_SHARE
        val fastEnough = reading != null && needed != null && !slow
        val rssi = link?.wifiRssiDbm.takeIf { link?.ethernet == false }
        return when {
            slow && rssi != null && rssi <= WEAK_WIFI_DBM -> StallCause.WeakWifi
            slow && (link?.ethernet == true || (rssi != null && rssi >= STRONG_WIFI_DBM)) ->
                StallCause.ProviderSlow(deliveredBps = reading!!.recentBps, neededBps = needed!!)
            fastEnough && droppingFrames -> StallCause.Device
            else -> StallCause.Unknown
        }
    }

    /** Whether the stall that started at [stallAtMs] is the [STALLS_BEFORE_CAUSE]th within the window. */
    fun repeated(stallStarts: List<Long>, stallAtMs: Long): Boolean =
        stallStarts.count { stallAtMs - it in 0..STALL_WINDOW_MS } >= STALLS_BEFORE_CAUSE
}

/** The box's link right now: Ethernet, or Wi-Fi with its signal in dBm (null when Android does not say). */
internal fun readLink(context: android.content.Context): LinkReading? {
    val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return null
    val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull() ?: return null
    if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)) return LinkReading(ethernet = true, wifiRssiDbm = null)
    if (!caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return null
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return LinkReading(ethernet = false, wifiRssiDbm = null)
    val dbm = caps.signalStrength.takeIf { it != android.net.NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && it < 0 }
    return LinkReading(ethernet = false, wifiRssiDbm = dbm)
}

/**
 * The HUD's cause line for the stall that is on now, or null: only on a repeated stall
 * ([StallCauses.repeated]) of a live channel, read once per stall a moment after it started, so the
 * reading covers the stall and nothing ticks while it stays up.
 */
@androidx.compose.runtime.Composable
internal fun rememberStallCause(
    player: PlaybackEngine,
    isLive: Boolean,
    stalledSinceMs: Long?,
    channelKey: Any?,
): StallCause? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val starts = androidx.compose.runtime.remember(channelKey) { ArrayList<Long>() }
    val droppingFrames by player.smoothnessHint.collectAsStateWithLifecycle()
    val cause = androidx.compose.runtime.produceState<StallCause?>(null, stalledSinceMs, channelKey, isLive) {
        value = null
        val since = stalledSinceMs ?: return@produceState
        if (!isLive) return@produceState
        if (starts.lastOrNull() != since) starts += since
        starts.removeAll { since - it > StallCauses.STALL_WINDOW_MS }
        if (!StallCauses.repeated(starts, since)) return@produceState
        kotlinx.coroutines.delay(CAUSE_READ_AFTER_MS)
        value = StallCauses.cause(player.deliveryReading(), readLink(context), droppingFrames)
        android.util.Log.i(CAUSE_TAG, "repeated stall: $value")
    }
    return cause.value
}

/** Long enough into the stall that the recent rate covers it. */
private const val CAUSE_READ_AFTER_MS = 4_000L
private const val CAUSE_TAG = "StallCause"
