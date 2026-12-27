package com.ozkan.altyazi.obs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObsEndpointTest {

    @Test
    fun `port defaults to 4455`() {
        assertEquals(ObsEndpoint("192.168.1.20", 4455), ObsEndpoint.parse("192.168.1.20", ""))
    }

    @Test
    fun `explicit port and surrounding spaces`() {
        assertEquals(ObsEndpoint("gaming-pc.local", 5000), ObsEndpoint.parse(" gaming-pc.local ", " 5000 "))
    }

    @Test
    fun `host and port in one field`() {
        assertEquals(ObsEndpoint("10.0.0.2", 4460), ObsEndpoint.parse("10.0.0.2:4460", ""))
        assertEquals(ObsEndpoint("10.0.0.2", 4460), ObsEndpoint.parse("10.0.0.2:4460", "4455"))
    }

    @Test
    fun `invalid hosts are rejected`() {
        listOf("", "   ", "a b", "ws://10.0.0.2", "10.0.0.2/x", "10.0.0.300", "10.0.0", "a:b:c", "host:", ":4455", "user@host")
            .forEach { assertNull(it, ObsEndpoint.parse(it, "")) }
    }

    @Test
    fun `invalid ports are rejected`() {
        listOf("70000", "0", "-1", "abc", "65536").forEach { assertNull(it, ObsEndpoint.parse("10.0.0.2", it)) }
        assertNull(ObsEndpoint.parse("10.0.0.2:70000", ""))
    }

    @Test
    fun `port bounds are accepted`() {
        assertEquals(1, ObsEndpoint.parse("pc", "1")?.port)
        assertEquals(65535, ObsEndpoint.parse("pc", "65535")?.port)
    }

    @Test
    fun `text form is only host and port`() {
        assertEquals("10.0.0.2:4455", ObsEndpoint("10.0.0.2", 4455).toString())
    }
}
