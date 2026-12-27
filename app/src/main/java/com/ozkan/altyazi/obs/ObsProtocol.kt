package com.ozkan.altyazi.obs

import org.json.JSONException
import org.json.JSONObject

/** Messages the server sends. */
sealed interface ObsMessage {
    data class Challenge(val challenge: String, val salt: String)
    /** First message of every connection; [authentication] is null when no password is set. */
    data class Hello(val rpcVersion: Int, val authentication: Challenge?) : ObsMessage
    data object Identified : ObsMessage
    data class Event(val type: String, val data: JSONObject?) : ObsMessage
    data class Response(
        val requestId: String,
        val ok: Boolean,
        val code: Int,
        val comment: String?,
        val data: JSONObject?,
    ) : ObsMessage
}

/** The part of the obs-websocket v5 protocol the app uses. */
object ObsProtocol {

    const val SUBPROTOCOL = "obswebsocket.json"
    private const val RPC_VERSION = 1
    /** EventSubscription::Scenes; nothing else is of interest. */
    private const val SCENE_EVENTS = 4

    private const val OP_HELLO = 0
    private const val OP_IDENTIFY = 1
    private const val OP_IDENTIFIED = 2
    private const val OP_EVENT = 5
    private const val OP_REQUEST = 6
    private const val OP_RESPONSE = 7

    const val GET_PROGRAM_SCENE = "GetCurrentProgramScene"
    const val GET_SCREENSHOT = "GetSourceScreenshot"
    const val PROGRAM_SCENE_CHANGED = "CurrentProgramSceneChanged"

    private const val SCREENSHOT_FORMAT = "jpg"
    private const val SCREENSHOT_WIDTH = 1280
    private const val SCREENSHOT_QUALITY = 80

    fun identify(authentication: String?): String {
        val data = JSONObject().put("rpcVersion", RPC_VERSION).put("eventSubscriptions", SCENE_EVENTS)
        if (authentication != null) data.put("authentication", authentication)
        return message(OP_IDENTIFY, data)
    }

    fun request(type: String, id: String, data: JSONObject? = null): String {
        val body = JSONObject().put("requestType", type).put("requestId", id)
        if (data != null) body.put("requestData", data)
        return message(OP_REQUEST, body)
    }

    /** Height is left out so OBS keeps the aspect ratio. */
    fun screenshotData(sceneName: String): JSONObject = JSONObject()
        .put("sourceName", sceneName)
        .put("imageFormat", SCREENSHOT_FORMAT)
        .put("imageWidth", SCREENSHOT_WIDTH)
        .put("imageCompressionQuality", SCREENSHOT_QUALITY)

    /** Scene name of a program scene response or change event. */
    fun programScene(data: JSONObject?): String? =
        data?.string("sceneName") ?: data?.string("currentProgramSceneName")

    /** @return null for anything malformed or not used by the app */
    fun parse(text: String): ObsMessage? = try {
        val root = JSONObject(text)
        val d = root.getJSONObject("d")
        when (root.getInt("op")) {
            OP_HELLO -> hello(d)
            OP_IDENTIFIED -> ObsMessage.Identified
            OP_EVENT -> d.string("eventType")?.let { ObsMessage.Event(it, d.optJSONObject("eventData")) }
            OP_RESPONSE -> response(d)
            else -> null
        }
    } catch (e: JSONException) {
        null
    }

    private fun hello(d: JSONObject): ObsMessage.Hello? {
        val version = d.getInt("rpcVersion")
        val auth = d.optJSONObject("authentication") ?: return ObsMessage.Hello(version, null)
        val challenge = auth.string("challenge") ?: return null
        val salt = auth.string("salt") ?: return null
        return ObsMessage.Hello(version, ObsMessage.Challenge(challenge, salt))
    }

    private fun response(d: JSONObject): ObsMessage.Response? {
        val id = d.string("requestId") ?: return null
        val status = d.getJSONObject("requestStatus")
        return ObsMessage.Response(
            requestId = id,
            ok = status.getBoolean("result"),
            code = status.getInt("code"),
            comment = status.string("comment"),
            data = d.optJSONObject("responseData"),
        )
    }

    private fun message(op: Int, data: JSONObject): String = JSONObject().put("op", op).put("d", data).toString()

    /** A non-empty string value; JSON null and other types count as missing. */
    private fun JSONObject.string(name: String): String? = (opt(name) as? String)?.takeIf { it.isNotEmpty() }
}
