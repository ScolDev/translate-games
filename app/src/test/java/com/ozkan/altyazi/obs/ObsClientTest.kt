package com.ozkan.altyazi.obs

import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** [ObsClient] against a scripted obs-websocket server. */
class ObsClientTest {

    /** Says Hello, checks the Identify like OBS does, and hands requests to [onRequest]. */
    private class FakeObs(
        private val password: String? = null,
        private val rejectVersion: Boolean = false,
    ) : WebSocketListener() {
        val identifies = LinkedBlockingQueue<JSONObject>()
        val sockets = LinkedBlockingQueue<WebSocket>()
        var onRequest: (WebSocket, JSONObject) -> Unit = { _, _ -> }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            val auth = if (password == null) "" else ""","authentication":{"challenge":"ch","salt":"sa"}"""
            webSocket.send("""{"op":0,"d":{"rpcVersion":1$auth}}""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = JSONObject(text)
            val d = message.getJSONObject("d")
            when (message.getInt("op")) {
                1 -> {
                    identifies.add(d)
                    when {
                        rejectVersion -> webSocket.close(4010, "version")
                        password != null && d.optString("authentication") != ObsAuth.compute(password, "sa", "ch") ->
                            webSocket.close(4009, "auth")
                        else -> {
                            webSocket.send("""{"op":2,"d":{"negotiatedRpcVersion":1}}""")
                            sockets.add(webSocket)
                        }
                    }
                }
                6 -> onRequest(webSocket, d)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
    }

    private val server = MockWebServer()
    private val http = ObsClient.defaultHttp()
    private lateinit var endpoint: ObsEndpoint
    private val clients = mutableListOf<ObsClient>()

    @Before
    fun start() {
        server.start()
        endpoint = ObsEndpoint(server.hostName, server.port)
    }

    @After
    fun stop() {
        clients.forEach { it.close() }
        http.dispatcher.executorService.shutdown()
        runCatching { server.shutdown() }
    }

    private fun serve(obs: WebSocketListener) = server.enqueue(MockResponse().withWebSocketUpgrade(obs))

    private fun connect(password: String? = null) = runBlocking { ObsClient.connect(http, endpoint, password, 3_000) }

    private fun connected(obs: FakeObs): ObsClient {
        serve(obs)
        return (connect() as ObsConnectResult.Connected).client.also { clients += it }
    }

    private fun reply(socket: WebSocket, request: JSONObject, data: String) = socket.send(
        """{"op":7,"d":{"requestId":"${request.getString("requestId")}","requestStatus":{"result":true,"code":100},"responseData":$data}}""",
    )

    @Test
    fun `connects without authentication`() {
        val obs = FakeObs()
        serve(obs)
        val result = connect("unused") as ObsConnectResult.Connected
        clients += result.client
        assertEquals(false, result.usedPassword)
        val identify = obs.identifies.poll(3, TimeUnit.SECONDS)!!
        assertEquals(4, identify.getInt("eventSubscriptions"))
        assertEquals(false, identify.has("authentication"))
        assertEquals("obswebsocket.json", server.takeRequest().getHeader("Sec-WebSocket-Protocol"))
    }

    @Test
    fun `answers the authentication challenge`() {
        serve(FakeObs(password = "secret"))
        val result = connect("secret") as ObsConnectResult.Connected
        clients += result.client
        assertEquals(true, result.usedPassword)
    }

    @Test
    fun `a wrong password closes with 4009`() {
        serve(FakeObs(password = "secret"))
        assertEquals(ObsConnectResult.Failed(4009), connect("nope"))
    }

    @Test
    fun `a required password that is missing is reported without identifying`() {
        val obs = FakeObs(password = "secret")
        serve(obs)
        assertEquals(ObsConnectResult.PasswordRequired, connect(null))
        assertNull(obs.identifies.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `an unsupported version closes with 4010`() {
        serve(FakeObs(rejectVersion = true))
        assertEquals(ObsConnectResult.Failed(4010), connect())
    }

    @Test
    fun `nothing listening fails without a close code`() {
        server.shutdown()
        assertEquals(ObsConnectResult.Failed(null), connect())
    }

    @Test
    fun `responses are matched to their requests`() {
        val obs = FakeObs()
        val waiting = mutableListOf<JSONObject>()
        obs.onRequest = { socket, request ->
            waiting += request
            // Answer both in reverse order.
            if (waiting.size == 2) waiting.asReversed().forEach { reply(socket, it, """{"echo":"${it.getString("requestType")}"}""") }
        }
        val client = connected(obs)
        runBlocking {
            val first = async { client.request("First", timeoutMs = 3_000) }
            val second = async { client.request("Second", timeoutMs = 3_000) }
            assertEquals("First", first.await()?.data?.getString("echo"))
            assertEquals("Second", second.await()?.data?.getString("echo"))
        }
    }

    @Test
    fun `an unanswered request times out and the session stays usable`() {
        val obs = FakeObs()
        obs.onRequest = { socket, request -> if (request.getString("requestType") == "Answered") reply(socket, request, "{}") }
        val client = connected(obs)
        runBlocking {
            assertNull(client.request("Ignored", timeoutMs = 200))
            assertEquals(true, client.request("Answered", timeoutMs = 3_000)?.ok)
        }
    }

    @Test
    fun `scene events are delivered`() {
        val obs = FakeObs()
        val client = connected(obs)
        obs.sockets.poll(3, TimeUnit.SECONDS)!!.send(
            """{"op":5,"d":{"eventType":"CurrentProgramSceneChanged","eventData":{"sceneName":"B"}}}""",
        )
        val event = runBlocking { withTimeout(3_000) { client.events.first() } }
        assertEquals("CurrentProgramSceneChanged", event.type)
        assertEquals("B", ObsProtocol.programScene(event.data))
    }

    @Test
    fun `a close by the server reports its code and releases waiting requests`() {
        val obs = FakeObs()
        obs.onRequest = { socket, _ -> socket.close(4011, "kicked") }
        val client = connected(obs)
        runBlocking {
            assertNull(client.request("Anything", timeoutMs = 3_000))
            assertEquals(4011, withTimeout(3_000) { client.closed.await() })
            assertNull(client.request("TooLate", timeoutMs = 3_000))
        }
    }

    @Test
    fun `probe accepts a server that says hello`() {
        serve(FakeObs(password = "secret"))
        assertEquals(true, runBlocking { ObsClient.probe(http, endpoint, 3_000) })
    }

    @Test
    fun `probe rejects a silent web socket`() {
        serve(object : WebSocketListener() {
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }
        })
        assertEquals(false, runBlocking { ObsClient.probe(http, endpoint, 300) })
    }

    @Test
    fun `probe rejects an ordinary web server`() {
        server.enqueue(MockResponse().setBody("hello"))
        assertEquals(false, runBlocking { ObsClient.probe(http, endpoint, 3_000) })
    }
}
