package com.ozkan.altyazi.obs

/** Spacing of screenshot requests: one at a time, about 3.5 per second at most. */
object PollPacer {

    const val MIN_INTERVAL_MS = 280L

    /** How long to wait after the request started at [startedAt] before starting the next one. */
    fun nextDelay(startedAt: Long, now: Long): Long = (MIN_INTERVAL_MS - (now - startedAt)).coerceIn(0, MIN_INTERVAL_MS)
}

/** Growing delays between reconnect attempts. */
object ReconnectBackoff {

    private val DELAYS_MS = longArrayOf(1_000, 2_000, 4_000, 8_000, 15_000)

    /** @param attempt 1 for the first retry */
    fun delayMs(attempt: Int): Long = DELAYS_MS[(attempt - 1).coerceIn(0, DELAYS_MS.lastIndex)]
}

/** Whether screenshots may be requested right now. */
object PollGate {
    fun isOpen(obsSelected: Boolean, paused: Boolean, foreground: Boolean): Boolean = obsSelected && !paused && foreground
}
