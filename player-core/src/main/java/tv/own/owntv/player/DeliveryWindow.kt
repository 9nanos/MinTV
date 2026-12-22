package tv.own.owntv.player

/**
 * How fast a stream's bytes have actually arrived over the last minute, in [BUCKET_MS] buckets (B31,
 * "Varför hackar det?"). The player compares the last seconds before a stall with the seconds before
 * them: a live stream that played smoothly arrived at its own bitrate, so a stall whose recent rate fell
 * well below that is a stream that stopped coming fast enough — not a decoder that fell behind.
 *
 * Cheap on purpose: [add] runs for every network read, so it is a few array writes under one lock,
 * nothing allocated. Pure: the clock is passed in.
 */
class DeliveryWindow {
    private val bytes = LongArray(BUCKETS)
    private val stamps = LongArray(BUCKETS) { -1L }

    @Synchronized
    fun add(byteCount: Long, nowMs: Long) {
        val slot = nowMs / BUCKET_MS
        val i = (slot % BUCKETS).toInt()
        if (stamps[i] != slot) { stamps[i] = slot; bytes[i] = 0L }
        bytes[i] += byteCount
    }

    @Synchronized
    fun clear() {
        bytes.fill(0L); stamps.fill(-1L)
    }

    /**
     * Bits per second that arrived from [fromAgoMs] to [toAgoMs] before [nowMs] (whole buckets, the one
     * still filling left out). Null when that span is longer than the window keeps.
     */
    @Synchronized
    fun bitsPerSecond(nowMs: Long, fromAgoMs: Long, toAgoMs: Long = 0L): Long? {
        require(fromAgoMs > toAgoMs)
        val current = nowMs / BUCKET_MS
        val newest = current - 1 - toAgoMs / BUCKET_MS
        val count = ((fromAgoMs - toAgoMs) / BUCKET_MS).coerceAtLeast(1)
        val oldest = newest - count + 1
        if (current - oldest >= BUCKETS) return null
        var sum = 0L
        for (slot in oldest..newest) {
            val i = (slot % BUCKETS).toInt()
            if (stamps[i] == slot) sum += bytes[i]
        }
        return sum * 8_000L / (count * BUCKET_MS)
    }

    companion object {
        const val BUCKET_MS = 2_000L
        /** 64 s: a minute of history plus the bucket still filling. */
        private const val BUCKETS = 32
    }
}

/**
 * What the player can say about delivery when a live stream stalls (see [PlaybackEngine.deliveryReading]).
 * [recentBps]: what arrived in the last [DeliveryReading.RECENT_MS]. [beforeBps]: what arrived in the
 * [DeliveryReading.BEFORE_MS] before that, while the picture was still playing; null when the stream has
 * not been on that long. [declaredBps]: the bitrate the stream itself declares, null when it does not
 * (most raw MPEG-TS).
 */
data class DeliveryReading(val recentBps: Long, val beforeBps: Long?, val declaredBps: Long?) {
    companion object {
        const val RECENT_MS = 16_000L
        const val BEFORE_MS = 40_000L
    }
}
