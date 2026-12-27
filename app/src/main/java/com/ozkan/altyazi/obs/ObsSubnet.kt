package com.ozkan.altyazi.obs

/** The addresses worth scanning around this device. */
object ObsSubnet {

    /** Every host of [own]'s /24, without the network, broadcast and own address. */
    fun hosts(own: String): List<String> {
        val octets = ObsEndpoint.ipv4(own) ?: return emptyList()
        val prefix = octets.take(3).joinToString(".")
        return (1..254).filter { it != octets[3] }.map { "$prefix.$it" }
    }
}
