package com.ozkan.altyazi.obs

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

sealed interface ObsConnectResult {
    /** Identified; [usedPassword] is false when the server asks for none. */
    data class Connected(val client: ObsClient, val usedPassword: Boolean) : ObsConnectResult
    data object PasswordRequired : ObsConnectResult
    /** [closeCode] is null when the server could not be reached or did not finish in time. */
    data class Failed(val closeCode: Int?) : ObsConnectResult
}

/**
 * One obs-websocket session. Pure JVM; obtain it with [connect] and [close] it when done.
 * The password and the authentication answer are never logged or kept.
 */
class ObsClient private constructor(private val password: String?) : WebSocketListener() {

    @Volatile private var socket: WebSocket? = null
    private val handshake = CompletableDeferred<ObsConnectResult>()
    private val closeCode = CompletableDeferred<Int?>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<ObsMessage.Response?>>()
    private val eventChannel = Channel<ObsMessage.Event>(Channel.UNLIMITED)
    private val lastId = AtomicLong()
    @Volatile private var usedPassword = false

    /** Scene events, buffered until collected; completes when the session ends. */
    val events: Flow<ObsMessage.Event> = eventChannel.receiveAsFlow()

    /** Completes when the session ends, with the close code if there was one. */
    val closed: Deferred<Int?> get() = closeCode

    /** @return the response, or null when none arrived within [timeoutMs] or the session ended */
    suspend fun request(type: String, data: JSONObject? = null, timeoutMs: Long): ObsMessage.Response? {
        val id = lastId.incrementAndGet().toString()
        val reply = CompletableDeferred<ObsMessage.Response?>()
        pending[id] = reply
        try {
            // Checked after registering, so an end of session cannot slip in between.
            if (closeCode.isCompleted || socket?.send(ObsProtocol.request(type, id, data)) != true) return null
            return withTimeoutOrNull(timeoutMs) { reply.await() }
        } finally {
            pending.remove(id)
        }
    }

    fun close() {
        finish(null)
        socket?.let { if (!it.close(NORMAL_CLOSURE, null)) it.cancel() }
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        socket = webSocket
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        when (val message = ObsProtocol.parse(text)) {
            is ObsMessage.Hello -> identify(webSocket, message.authentication)
            ObsMessage.Identified -> handshake.complete(ObsConnectResult.Connected(this, usedPassword))
            is ObsMessage.Event -> eventChannel.trySend(message)
            is ObsMessage.Response -> pending.remove(message.requestId)?.complete(message)
            null -> Unit
        }
    }

    private fun identify(webSocket: WebSocket, challenge: ObsMessage.Challenge?) {
        val answer = if (challenge == null) null else {
            val secret = password
            if (secret == null) {
                handshake.complete(ObsConnectResult.PasswordRequired)
                return
            }
            usedPassword = true
            ObsAuth.compute(secret, challenge.salt, challenge.challenge)
        }
        webSocket.send(ObsProtocol.identify(answer))
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        finish(code)
        webSocket.close(NORMAL_CLOSURE, null)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish(code)

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = finish(null)

    /** Ends the session once; later calls change nothing. */
    private fun finish(code: Int?) {
        // The code is set first, so whoever is released by the lines below can already read it.
        closeCode.complete(code)
        handshake.complete(ObsConnectResult.Failed(code))
        pending.values.forEach { it.complete(null) }
        eventChannel.close()
    }

    companion object {
        private const val NORMAL_CLOSURE = 1000
        private const val CONNECT_TIMEOUT_MS = 3_000L
        private const val HANDSHAKE_TIMEOUT_MS = 5_000L
        private const val PROBE_TIMEOUT_MS = 1_500L
        private const val PING_INTERVAL_MS = 10_000L

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            // Notices a silently dead connection while no screenshots are being requested.
            .pingInterval(PING_INTERVAL_MS, TimeUnit.MILLISECONDS)
            .build()

        /** Opens a session and completes the handshake. */
        suspend fun connect(
            http: OkHttpClient,
            endpoint: ObsEndpoint,
            password: String?,
            timeoutMs: Long = HANDSHAKE_TIMEOUT_MS,
        ): ObsConnectResult {
            val request = request(endpoint) ?: return ObsConnectResult.Failed(null)
            val client = ObsClient(password)
            val socket = http.newWebSocket(request, client)
            client.socket = socket
            var connected = false
            try {
                val result = withTimeoutOrNull(timeoutMs) { client.handshake.await() } ?: ObsConnectResult.Failed(null)
                connected = result is ObsConnectResult.Connected
                return result
            } finally {
                // Also runs when the caller is cancelled.
                if (!connected) socket.cancel()
            }
        }

        /** True when an obs-websocket server answers at [endpoint] with its Hello. */
        suspend fun probe(http: OkHttpClient, endpoint: ObsEndpoint, timeoutMs: Long = PROBE_TIMEOUT_MS): Boolean {
            val request = request(endpoint) ?: return false
            val hello = CompletableDeferred<Boolean>()
            val socket = http.newWebSocket(request, object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    hello.complete(ObsProtocol.parse(text) is ObsMessage.Hello)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    hello.complete(false)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    hello.complete(false)
                }
            })
            try {
                return withTimeoutOrNull(timeoutMs) { hello.await() } ?: false
            } finally {
                socket.cancel()
            }
        }

        private fun request(endpoint: ObsEndpoint): Request? = try {
            Request.Builder()
                .url("ws://$endpoint")
                .header("Sec-WebSocket-Protocol", ObsProtocol.SUBPROTOCOL)
                .build()
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
