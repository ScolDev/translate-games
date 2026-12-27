package com.ozkan.altyazi.obs

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObsProtocolTest {

    @Test
    fun `identify subscribes to scene events only`() {
        val message = JSONObject(ObsProtocol.identify(authentication = null))
        assertEquals(1, message.getInt("op"))
        val d = message.getJSONObject("d")
        assertEquals(1, d.getInt("rpcVersion"))
        assertEquals(4, d.getInt("eventSubscriptions"))
        assertEquals(false, d.has("authentication"))
    }

    @Test
    fun `identify carries the authentication answer`() {
        val d = JSONObject(ObsProtocol.identify("abc=")).getJSONObject("d")
        assertEquals("abc=", d.getString("authentication"))
    }

    @Test
    fun `request wraps type, id and data`() {
        val message = JSONObject(ObsProtocol.request("GetCurrentProgramScene", "7"))
        assertEquals(6, message.getInt("op"))
        val d = message.getJSONObject("d")
        assertEquals("GetCurrentProgramScene", d.getString("requestType"))
        assertEquals("7", d.getString("requestId"))
        assertEquals(false, d.has("requestData"))
    }

    @Test
    fun `screenshot request asks for a jpeg of the scene at 1280 wide`() {
        val d = JSONObject(ObsProtocol.request("GetSourceScreenshot", "8", ObsProtocol.screenshotData("Game")))
            .getJSONObject("d").getJSONObject("requestData")
        assertEquals("Game", d.getString("sourceName"))
        assertEquals("jpg", d.getString("imageFormat"))
        assertEquals(1280, d.getInt("imageWidth"))
        assertEquals(80, d.getInt("imageCompressionQuality"))
        assertEquals(false, d.has("imageHeight"))
    }

    @Test
    fun `hello without authentication`() {
        val hello = ObsProtocol.parse("""{"op":0,"d":{"obsWebSocketVersion":"5.1.0","rpcVersion":1}}""")
        assertEquals(ObsMessage.Hello(1, null), hello)
    }

    @Test
    fun `hello with a challenge`() {
        val hello = ObsProtocol.parse("""{"op":0,"d":{"rpcVersion":1,"authentication":{"challenge":"c","salt":"s"}}}""")
        assertEquals(ObsMessage.Hello(1, ObsMessage.Challenge("c", "s")), hello)
    }

    @Test
    fun `identified`() {
        assertEquals(ObsMessage.Identified, ObsProtocol.parse("""{"op":2,"d":{"negotiatedRpcVersion":1}}"""))
    }

    @Test
    fun `event with its data`() {
        val event = ObsProtocol.parse(
            """{"op":5,"d":{"eventType":"CurrentProgramSceneChanged","eventIntent":4,"eventData":{"sceneName":"B"}}}""",
        ) as ObsMessage.Event
        assertEquals("CurrentProgramSceneChanged", event.type)
        assertEquals("B", ObsProtocol.programScene(event.data))
    }

    @Test
    fun `successful response`() {
        val response = ObsProtocol.parse(
            """{"op":7,"d":{"requestType":"X","requestId":"3","requestStatus":{"result":true,"code":100},"responseData":{"a":1}}}""",
        ) as ObsMessage.Response
        assertEquals("3", response.requestId)
        assertEquals(true, response.ok)
        assertEquals(100, response.code)
        assertNull(response.comment)
        assertEquals(1, response.data?.getInt("a"))
    }

    @Test
    fun `failed response`() {
        val response = ObsProtocol.parse(
            """{"op":7,"d":{"requestId":"4","requestStatus":{"result":false,"code":600,"comment":"No source"}}}""",
        ) as ObsMessage.Response
        assertEquals(false, response.ok)
        assertEquals(600, response.code)
        assertEquals("No source", response.comment)
        assertNull(response.data)
    }

    @Test
    fun `malformed or incomplete messages are ignored`() {
        listOf(
            "not json",
            "{}",
            """{"op":0}""",
            """{"op":0,"d":{}}""",
            """{"op":0,"d":{"rpcVersion":1,"authentication":{"salt":"s"}}}""",
            """{"op":5,"d":{}}""",
            """{"op":7,"d":{"requestStatus":{"result":true,"code":100}}}""",
            """{"op":7,"d":{"requestId":"1"}}""",
            """{"op":99,"d":{}}""",
        ).forEach { assertNull(it, ObsProtocol.parse(it)) }
    }

    @Test
    fun `program scene prefers sceneName`() {
        val data = JSONObject("""{"sceneName":"New","currentProgramSceneName":"Old"}""")
        assertEquals("New", ObsProtocol.programScene(data))
    }

    @Test
    fun `program scene falls back to the deprecated field`() {
        assertEquals("Old", ObsProtocol.programScene(JSONObject("""{"currentProgramSceneName":"Old"}""")))
    }

    @Test
    fun `program scene is null without a usable name`() {
        assertNull(ObsProtocol.programScene(JSONObject("""{"sceneName":null}""")))
        assertNull(ObsProtocol.programScene(JSONObject()))
        assertNull(ObsProtocol.programScene(null))
    }
}
