package com.ozkan.altyazi.obs

import org.junit.Assert.assertEquals
import org.junit.Test

class ObsConnectionPolicyTest {

    private fun closed(code: Int?, established: Boolean, usedPassword: Boolean = false) =
        ObsConnectionPolicy.onClosed(code, established, usedPassword)

    @Test
    fun `authentication failure asks for the password and never retries`() {
        assertEquals(CloseAction.NeedsPassword(incorrect = true), closed(4009, established = false, usedPassword = true))
        assertEquals(CloseAction.NeedsPassword(incorrect = false), closed(4009, established = false))
        assertEquals(CloseAction.NeedsPassword(incorrect = true), closed(4009, established = true, usedPassword = true))
    }

    @Test
    fun `unsupported rpc version fails`() {
        assertEquals(CloseAction.Fail(ObsError.UnsupportedVersion), closed(4010, established = false))
        assertEquals(CloseAction.Fail(ObsError.UnsupportedVersion), closed(4010, established = true))
    }

    @Test
    fun `a kicked session is not reconnected`() {
        assertEquals(CloseAction.Fail(ObsError.Kicked), closed(4011, established = true))
    }

    @Test
    fun `losing an established session reconnects`() {
        assertEquals(CloseAction.Reconnect, closed(null, established = true))
        assertEquals(CloseAction.Reconnect, closed(1001, established = true, usedPassword = true))
    }

    @Test
    fun `failing to establish a session is unreachable`() {
        assertEquals(CloseAction.Fail(ObsError.Unreachable), closed(null, established = false))
        assertEquals(CloseAction.Fail(ObsError.Unreachable), closed(1000, established = false))
    }

    private val a = ObsEndpoint("10.0.0.2")
    private val b = ObsEndpoint("10.0.0.3")

    @Test
    fun `a single scan result connects, several are listed, none is not found`() {
        assertEquals(ScanOutcome.Connect(a), ObsConnectionPolicy.afterScan(listOf(a)))
        assertEquals(ScanOutcome.Choose(listOf(a, b)), ObsConnectionPolicy.afterScan(listOf(a, b)))
        assertEquals(ScanOutcome.NotFound, ObsConnectionPolicy.afterScan(emptyList()))
    }
}
