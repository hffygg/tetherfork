package app.tether.client.screen

/**
 * Whether a dropped remote screen is taken up again by itself: at most [max] times within [windowMs], so a phone that
 * keeps dropping ends with the problem shown instead of reconnecting for ever.
 */
class AutoRetry(private val max: Int = 3, private val windowMs: Long = 60_000) {
    private val times = ArrayList<Long>()

    /** True (and counted) when another try is allowed at [now] (milliseconds, any steady clock). */
    fun take(now: Long): Boolean {
        times.removeAll { now - it > windowMs }
        if (times.size >= max) return false
        times += now
        return true
    }
}
