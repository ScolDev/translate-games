package com.ozkan.altyazi.obs

/** Where an OBS WebSocket server listens. Holds no secrets, so it is safe to show and log. */
data class ObsEndpoint(val host: String, val port: Int = DEFAULT_PORT) {

    override fun toString(): String = "$host:$port"

    companion object {
        const val DEFAULT_PORT = 4455

        private val HOST_NAME = Regex("[A-Za-z0-9_]([A-Za-z0-9_-]*[A-Za-z0-9_])?(\\.[A-Za-z0-9_]([A-Za-z0-9_-]*[A-Za-z0-9_])?)*\\.?")
        private val NUMERIC = Regex("[0-9.]+")

        /**
         * Validates user input. [host] may carry the port as `host:port`, which then wins over [port].
         * @return null when the host or the port is unusable
         */
        fun parse(host: String, port: String): ObsEndpoint? {
            var name = host.trim()
            var portText = port.trim()
            if (':' in name) {
                portText = name.substringAfter(':')
                name = name.substringBefore(':')
                if (portText.isEmpty()) return null
            }
            if (!HOST_NAME.matches(name)) return null
            if (NUMERIC.matches(name) && ipv4(name) == null) return null
            val number = if (portText.isEmpty()) DEFAULT_PORT else portText.toIntOrNull() ?: return null
            return if (number in 1..65535) ObsEndpoint(name, number) else null
        }

        /** The four octets of a dotted IPv4 address, or null. */
        fun ipv4(address: String): List<Int>? {
            val octets = address.split('.').map { it.toIntOrNull() ?: return null }
            return octets.takeIf { it.size == 4 && it.all { octet -> octet in 0..255 } }
        }
    }
}
