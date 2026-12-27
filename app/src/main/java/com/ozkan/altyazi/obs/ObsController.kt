package com.ozkan.altyazi.obs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.ozkan.altyazi.remote.PreviewFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ObsConnection {
    val endpoint: ObsEndpoint?

    data object Idle : ObsConnection { override val endpoint: ObsEndpoint? = null }
    data object Searching : ObsConnection { override val endpoint: ObsEndpoint? = null }
    data class Connecting(override val endpoint: ObsEndpoint) : ObsConnection
    data class NeedsPassword(override val endpoint: ObsEndpoint, val incorrect: Boolean) : ObsConnection
    data class Streaming(override val endpoint: ObsEndpoint) : ObsConnection
    /** An established session was lost and is being restored. */
    data class Reconnecting(override val endpoint: ObsEndpoint) : ObsConnection
    data class Failed(override val endpoint: ObsEndpoint?, val error: ObsError) : ObsConnection
}

data class ObsUiState(
    val connection: ObsConnection = ObsConnection.Idle,
    /** Servers found when the scan turned up more than one. */
    val found: List<ObsEndpoint> = emptyList(),
    /** The last server that worked, to prefill manual entry. */
    val saved: ObsEndpoint? = null,
    /** OBS keeps returning an all-black picture. */
    val blackFrame: Boolean = false,
)

/**
 * OBS Studio as a subtitle source: finds it on the network and pulls screenshots of the active
 * program scene, one at a time. Frames go to [preview] and, unless black, to [frameSink] (for OCR).
 *
 * All public functions are called on the main thread. A single job does the searching or runs the
 * session, so starting or cancelling it can never leave a stale session behind.
 */
class ObsController(context: Context, private val scope: CoroutineScope) {

    private val store = ObsStore(context)
    private val http = ObsClient.defaultHttp()
    private val discovery = ObsDiscovery(http)
    private val blackFrames = BlackFrameDetector()

    private val _state = MutableStateFlow(ObsUiState())
    val state: StateFlow<ObsUiState> = _state.asStateFlow()

    private val _preview = MutableStateFlow<PreviewFrame?>(null)
    val preview: StateFlow<PreviewFrame?> = _preview.asStateFlow()

    /** Receives each picture on a background thread. The bitmap stays in use here and must not be recycled. */
    @Volatile var frameSink: ((Bitmap) -> Unit)? = null

    private val polling = MutableStateFlow(false)
    private val foreground = MutableStateFlow(true)
    private var job: Job? = null
    private var previewSeq = 0L

    /** Screenshots are requested only while this is true; the connection stays open either way. */
    fun setPolling(enabled: Boolean) {
        polling.value = enabled
    }

    /** Reconnect attempts wait while the app is in the background. */
    fun setForeground(visible: Boolean) {
        foreground.value = visible
    }

    /** Tries the last server, then scans the network. */
    fun search() = start {
        show(ObsConnection.Searching)
        _state.update { it.copy(found = emptyList()) }
        val saved = store.load()
        _state.update { it.copy(saved = saved?.endpoint) }
        if (saved != null && ObsClient.probe(http, saved.endpoint)) {
            runSession(saved.endpoint, saved.password)
            return@start
        }
        when (val outcome = ObsConnectionPolicy.afterScan(discovery.scan())) {
            is ScanOutcome.Connect -> runSession(outcome.endpoint, passwordFor(outcome.endpoint))
            is ScanOutcome.Choose -> {
                _state.update { it.copy(found = outcome.endpoints) }
                show(ObsConnection.Idle)
            }
            ScanOutcome.NotFound -> show(ObsConnection.Failed(null, ObsError.NotFound))
        }
    }

    fun connect(endpoint: ObsEndpoint) = start { runSession(endpoint, passwordFor(endpoint)) }

    fun submitPassword(password: String) {
        val current = _state.value.connection as? ObsConnection.NeedsPassword ?: return
        start { runSession(current.endpoint, password) }
    }

    /** Stops searching, connecting, reconnecting or capturing. */
    fun disconnect() {
        job?.cancel()
        job = null
        clearPicture()
        show(ObsConnection.Idle)
    }

    /** Used when leaving OBS or when the screen is destroyed. */
    fun close() {
        disconnect()
        _state.update { it.copy(found = emptyList()) }
    }

    private fun start(block: suspend () -> Unit) {
        val previous = job
        job = scope.launch {
            previous?.cancelAndJoin()
            clearPicture()
            block()
        }
    }

    private fun show(connection: ObsConnection) = _state.update { it.copy(connection = connection) }

    /** The stored password is only ever offered to the server it was saved for. */
    private suspend fun passwordFor(endpoint: ObsEndpoint): String? =
        store.load()?.takeIf { it.endpoint == endpoint }?.password

    /** Connects and captures, reconnecting after losses, until it fails for good or is cancelled. */
    private suspend fun runSession(endpoint: ObsEndpoint, password: String?) {
        var established = false
        var usedPassword = false
        var attempt = 0
        show(ObsConnection.Connecting(endpoint))
        while (true) {
            val closeCode = when (val result = ObsClient.connect(http, endpoint, password)) {
                ObsConnectResult.PasswordRequired -> {
                    show(ObsConnection.NeedsPassword(endpoint, incorrect = false))
                    return
                }
                is ObsConnectResult.Failed -> {
                    usedPassword = password != null
                    result.closeCode
                }
                is ObsConnectResult.Connected -> try {
                    established = true
                    attempt = 0
                    usedPassword = result.usedPassword
                    store.save(endpoint, password.takeIf { result.usedPassword })
                    _state.update { it.copy(saved = endpoint, found = emptyList()) }
                    show(ObsConnection.Streaming(endpoint))
                    capture(result.client)
                } finally {
                    result.client.close()
                    clearPicture()
                }
            }
            when (val action = ObsConnectionPolicy.onClosed(closeCode, established, usedPassword)) {
                is CloseAction.NeedsPassword -> {
                    show(ObsConnection.NeedsPassword(endpoint, action.incorrect))
                    return
                }
                is CloseAction.Fail -> {
                    show(ObsConnection.Failed(endpoint, action.error))
                    return
                }
                CloseAction.Reconnect -> {
                    show(ObsConnection.Reconnecting(endpoint))
                    delay(ReconnectBackoff.delayMs(++attempt))
                    foreground.first { it }
                }
            }
        }
    }

    /** Follows the program scene and polls it until the session ends; returns the close code. */
    private suspend fun capture(client: ObsClient): Int? = coroutineScope {
        val scene = MutableStateFlow<String?>(null)
        val events = launch {
            client.events.collect { event ->
                if (event.type == ObsProtocol.PROGRAM_SCENE_CHANGED) ObsProtocol.programScene(event.data)?.let { scene.value = it }
            }
        }
        val poll = launch { poll(client, scene) }
        val code = client.closed.await()
        poll.cancel()
        events.cancel()
        code
    }

    private suspend fun poll(client: ObsClient, scene: MutableStateFlow<String?>) {
        while (true) {
            polling.first { it }
            val started = SystemClock.elapsedRealtime()
            val name = scene.value ?: queryScene(client, scene)
            if (name != null) {
                val response = client.request(ObsProtocol.GET_SCREENSHOT, ObsProtocol.screenshotData(name), REQUEST_TIMEOUT_MS)
                    ?: break
                // An error usually means the scene was renamed or removed: ask again.
                if (response.ok) handleFrame(response.data?.optString("imageData")) else scene.value = null
            } else if (client.closed.isCompleted) {
                break
            }
            delay(PollPacer.nextDelay(started, SystemClock.elapsedRealtime()))
        }
        // A request that timed out means the connection is dead.
        client.close()
    }

    private suspend fun queryScene(client: ObsClient, scene: MutableStateFlow<String?>): String? {
        val response = client.request(ObsProtocol.GET_PROGRAM_SCENE, timeoutMs = REQUEST_TIMEOUT_MS)
        if (response == null) {
            client.close()
            return null
        }
        val name = ObsProtocol.programScene(response.data) ?: return null
        // A change event that arrived meanwhile is newer than this answer.
        scene.compareAndSet(null, name)
        return scene.value
    }

    /** Decodes one screenshot; anything unusable is dropped. */
    private suspend fun handleFrame(imageData: String?) {
        val (bitmap, pixels) = withContext(Dispatchers.Default) {
            try {
                ObsDataUri.decode(imageData)
                    ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    ?.let { it to sample(it) }
            } catch (e: OutOfMemoryError) {
                null
            }
        } ?: return
        blackFrames.accept(pixels)
        _state.update { it.copy(blackFrame = blackFrames.hint) }
        _preview.value = PreviewFrame(bitmap, previewSeq++)
        // OCR runs on every frame: white subtitles on a black cutscene look "black" in the sample.
        withContext(Dispatchers.Default) { frameSink?.invoke(bitmap) }
    }

    private fun sample(bitmap: Bitmap): IntArray {
        val width = BlackFrameDetector.SAMPLE_WIDTH
        val height = BlackFrameDetector.SAMPLE_HEIGHT
        val small = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== bitmap) small.recycle()
        return pixels
    }

    private fun clearPicture() {
        _preview.value = null
        blackFrames.reset()
        _state.update { it.copy(blackFrame = false) }
    }

    private companion object {
        const val REQUEST_TIMEOUT_MS = 3_000L
    }
}
