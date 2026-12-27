package com.ozkan.altyazi.obs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObsSubnetTest {

    @Test
    fun `lists the other hosts of the slash 24`() {
        val hosts = ObsSubnet.hosts("192.168.1.37")
        assertEquals(253, hosts.size)
        assertEquals("192.168.1.1", hosts.first())
        assertEquals("192.168.1.254", hosts.last())
        assertFalse("own address", "192.168.1.37" in hosts)
        assertFalse("network", "192.168.1.0" in hosts)
        assertFalse("broadcast", "192.168.1.255" in hosts)
        assertTrue("192.168.1.38" in hosts)
    }

    @Test
    fun `invalid own address gives no hosts`() {
        listOf("", "abc", "192.168.1", "192.168.1.999", "fe80::1").forEach { assertEquals(it, emptyList<String>(), ObsSubnet.hosts(it)) }
    }
}
