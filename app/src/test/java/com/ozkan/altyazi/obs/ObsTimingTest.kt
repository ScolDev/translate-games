package com.ozkan.altyazi.obs

import org.junit.Assert.assertEquals
import org.junit.Test

class ObsTimingTest {

    @Test
    fun `requests start at least 280 ms apart`() {
        assertEquals(280L, PollPacer.nextDelay(startedAt = 1_000, now = 1_000))
        assertEquals(180L, PollPacer.nextDelay(startedAt = 1_000, now = 1_100))
    }

    @Test
    fun `a slow response is followed at once`() {
        assertEquals(0L, PollPacer.nextDelay(startedAt = 1_000, now = 1_280))
        assertEquals(0L, PollPacer.nextDelay(startedAt = 1_000, now = 4_000))
    }

    @Test
    fun `reconnect delays double up to 15 seconds`() {
        assertEquals(
            listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 15_000L, 15_000L),
            (listOf(1, 2, 3, 4, 5, 6, 1_000)).map(ReconnectBackoff::delayMs),
        )
    }

    @Test
    fun `polls only for OBS, running and in the foreground`() {
        assertEquals(true, PollGate.isOpen(obsSelected = true, paused = false, foreground = true))
        assertEquals(false, PollGate.isOpen(obsSelected = false, paused = false, foreground = true))
        assertEquals(false, PollGate.isOpen(obsSelected = true, paused = true, foreground = true))
        assertEquals(false, PollGate.isOpen(obsSelected = true, paused = false, foreground = false))
    }
}
