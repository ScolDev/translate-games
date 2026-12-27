package com.ozkan.altyazi.obs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Finds OBS on the local network; OBS does not advertise itself, so the /24 is scanned. */
class ObsDiscovery(private val http: OkHttpClient) {

    /** Every host of this device's subnet that answers with an obs-websocket Hello on [port]. */
    suspend fun scan(port: Int = ObsEndpoint.DEFAULT_PORT): List<ObsEndpoint> = withContext(Dispatchers.IO) {
        val own = localAddress() ?: return@withContext emptyList()
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            ObsSubnet.hosts(own).map { host ->
                async {
                    gate.withPermit {
                        val endpoint = ObsEndpoint(host, port)
                        // The cheap TCP check weeds out almost every address before the WebSocket one.
                        endpoint.takeIf { isOpen(endpoint) && ObsClient.probe(http, endpoint) }
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun isOpen(endpoint: ObsEndpoint): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress(endpoint.host, endpoint.port), TCP_TIMEOUT_MS) }
    }.isSuccess

    /** This tablet's Wi-Fi / LAN IPv4 address. */
    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private companion object {
        const val PARALLEL = 48
        const val TCP_TIMEOUT_MS = 400
    }
}
