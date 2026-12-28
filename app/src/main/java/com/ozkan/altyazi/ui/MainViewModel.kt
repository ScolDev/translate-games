package com.ozkan.altyazi.ui

import android.app.Application
import android.graphics.Bitmap
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ozkan.altyazi.ai.AiTranslator
import com.ozkan.altyazi.ai.AiState
import com.ozkan.altyazi.camera.CameraSource
import com.ozkan.altyazi.camera.CameraSources
import com.ozkan.altyazi.camera.awaitCameraProvider
import com.ozkan.altyazi.camera.FrameCropper
import com.ozkan.altyazi.core.AdaptiveLayout
import com.ozkan.altyazi.core.AiPrompt
import com.ozkan.altyazi.core.Read
import com.ozkan.altyazi.core.ResumeGate
import com.ozkan.altyazi.core.SpellingRepair
import com.ozkan.altyazi.core.SubtitleStabilizer
import com.ozkan.altyazi.core.SubtitleText
import com.ozkan.altyazi.core.WordDictionary
import com.ozkan.altyazi.data.AppSettings
import com.ozkan.altyazi.data.FrameSource
import com.ozkan.altyazi.data.Language
import com.ozkan.altyazi.data.Roi
import com.ozkan.altyazi.data.SettingsRepository
import com.ozkan.altyazi.obs.ObsController
import com.ozkan.altyazi.obs.PollGate
import com.ozkan.altyazi.ocr.SubtitleEnhancer
import com.ozkan.altyazi.ocr.SubtitleOcr
import com.ozkan.altyazi.remote.RemotePlayController
import com.ozkan.altyazi.remote.StreamFrame
import com.ozkan.altyazi.translate.GameTranslation
import com.ozkan.altyazi.tv.TvLink
import com.ozkan.altyazi.translate.LineOrigin
import com.ozkan.altyazi.translate.ModelState
import com.ozkan.altyazi.translate.OfflineTranslator
import com.ozkan.altyazi.tts.Speaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** One subtitle in the transcript and where its translation came from. */
data class SubtitleLine(
    val id: Long,
    val original: String,
    val translated: String,
    val origin: LineOrigin = LineOrigin.FAST,
)

/** Last subtitle's timings; [translateMs] is null when the line was translated by the AI. */
data class Metrics(val ocrMs: Long, val translateMs: Long?, val aiMs: Long? = null)

data class UiState(
    /** Chosen on every launch; null while the source picker is shown. */
    val source: FrameSource? = null,
    val settings: AppSettings = AppSettings(),
    val settingsLoaded: Boolean = false,
    val cameras: List<CameraSource> = emptyList(),
    val camerasLoaded: Boolean = false,
    val activeCameraId: String? = null,
    val cameraError: String? = null,
    /** Width over height of the upright camera picture; follows the device's orientation. */
    val cameraAspect: Float = 16f / 9f,
    val modelState: ModelState = ModelState.Checking,
    val showDownloadPrompt: Boolean = false,
    /** Translated subtitles, newest first. */
    val lines: List<SubtitleLine> = emptyList(),
    val subtitleOnScreen: Boolean = false,
    val metrics: Metrics? = null,
    val paused: Boolean = false,
    val focusMode: Boolean = false,
    val voiceMissing: Boolean = false,
    val aiState: AiState = AiState.Off,
    /** Game recognized from its translation pack (CouchSubs packs); null until a pack line is seen. */
    val packGame: String? = null,
    val showAiDownloadPrompt: Boolean = false,
)

/**
 * Pipeline: frame (camera, PS5 Remote Play or OBS) → subtitle crop → OCR → stabilizer → translation →
 * screen (+ voice).
 *
 * OCR runs on the analysis thread one frame at a time (CameraX keeps only the latest frame; stream
 * and OBS frames are skipped while a frame is being read), which gives natural back-pressure. Translation
 * runs on the main scope and the newest subtitle always wins.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val settingsRepository = SettingsRepository(app)
    private val ocr = SubtitleOcr()
    private val translator = OfflineTranslator(viewModelScope)
    private val speaker = Speaker(app)
    private val stabilizer = SubtitleStabilizer()
    /** Confined to the analysis thread. */
    private val resumeGate = ResumeGate()
    private val ai = AiTranslator(app, viewModelScope)
    val remote = RemotePlayController(app, viewModelScope)
    val obs = ObsController(app, viewModelScope)
    /** Game packs, online engines and the improved ML Kit layer (from CouchSubs). */
    val game = GameTranslation(app, viewModelScope)
    /** Translations on the TV, over the game (CouchSubs webOS app). */
    val tv = TvLink(app, viewModelScope)
    /** True while a stream or OBS frame is being read; newer frames are dropped meanwhile. */
    private val streamBusy = AtomicBoolean(false)
    @Volatile private var source: FrameSource? = null
    private var foreground = true

    /** Recent AI translations given to the model as context (names, tone, forms of address). */
    private val aiContext = ArrayDeque<AiPrompt.ContextLine>()

    /** English dictionary for OCR repair; loaded once in the background (~0.5 MB asset). */
    @Volatile private var dictionary: WordDictionary? = null
    @Volatile private var repair: SpellingRepair? = null
    private var aiJob: Job? = null

    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "subtitle-analysis") }
    val analyzer = ImageAnalysis.Analyzer { image -> image.use(::analyze) }

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    // Snapshots read by the analysis thread.
    @Volatile private var settings = AppSettings()
    @Volatile private var paused = false
    /**
     * Grows on every pause and source switch, so work started before one is recognized as stale even
     * after resuming.
     */
    @Volatile private var generation = 0
    @Volatile private var modelReady = false
    private var lastFrameAt = 0L

    private var translateJob: Job? = null
    private var translatorState: ModelState = ModelState.Checking
    private var nextLineId = 0L

    private val cameraInfos = mutableMapOf<String, CameraInfo>()
    private val cameraManager = app.getSystemService(CameraManager::class.java)
    private var cameraRefreshJob: Job? = null
    private val availabilityCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraAvailable(cameraId: String) = scheduleCameraRefresh()
        override fun onCameraUnavailable(cameraId: String) = scheduleCameraRefresh()
    }

    init {
        viewModelScope.launch {
            var first = true
            settingsRepository.settings.collect { s ->
                val previous = settings
                settings = s
                val pairChanged = previous.sourceLanguage != s.sourceLanguage || previous.targetLanguage != s.targetLanguage
                val translationChanged = previous.translationEnabled != s.translationEnabled
                if (translationChanged) {
                    // Results of the old mode must never show up in the new one.
                    translateJob?.cancel()
                    aiJob?.cancel()
                    stabilizer.reset()
                    aiContext.clear()
                }
                if (s.translationEnabled && (first || pairChanged || translationChanged)) {
                    translator.prepare(s.sourceLanguage, s.targetLanguage)
                }
                if (first || pairChanged) stabilizer.reset()
                if (first || previous.speechLanguage != s.speechLanguage) speaker.setLanguage(s.speechLanguage.key)
                speaker.setRate(s.speechRate)
                speaker.setQueueMode(s.queueSpeech)
                if (first || previous.speak != s.speak) speaker.setEnabled(s.speak)
                if (!first && s.interruptsSpeech(previous)) speaker.stop()
                tv.setEnabled(s.tvOutput, s)
                val aiWanted = s.aiTranslation && s.translationEnabled
                if (first || aiWanted != (previous.aiTranslation && previous.translationEnabled)) {
                    if (aiWanted) ai.enable() else ai.disable()
                }
                if (pairChanged) aiContext.clear()
                if (previous.roi != s.roi || previous.streamRoi != s.streamRoi || previous.obsRoi != s.obsRoi) stabilizer.reset()
                _ui.update { it.copy(settings = s, settingsLoaded = true) }
                if (first || translationChanged) publishModelState()
                if (first || previous.cameraId != s.cameraId) chooseCamera()
                first = false
            }
        }
        viewModelScope.launch {
            translator.state.collect { state ->
                translatorState = state
                publishModelState()
            }
        }
        viewModelScope.launch {
            ai.state.collect { state ->
                _ui.update {
                    it.copy(
                        aiState = state,
                        showAiDownloadPrompt = state is AiState.NeedsDownload && settings.aiTranslation && settings.translationEnabled,
                    )
                }
            }
        }
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { app.assets.open(DICTIONARY_ASSET).use(WordDictionary::load) }.getOrNull()
            }
            dictionary = loaded
            repair = loaded?.let(::SpellingRepair)
        }
        viewModelScope.launch {
            speaker.voiceAvailable.collect { available ->
                _ui.update { it.copy(voiceMissing = available == false) }
            }
        }
        cameraManager.registerAvailabilityCallback(availabilityCallback, Handler(Looper.getMainLooper()))
        viewModelScope.launch { refreshCameras() }
        remote.frameSink = ::onStreamFrame
        obs.frameSink = ::onObsFrame
        viewModelScope.launch { game.game.collect { title -> _ui.update { it.copy(packGame = title) } } }
    }

    /** Without translation there is no model to wait for, so the pipeline counts as ready. */
    private fun publishModelState() {
        val translating = settings.translationEnabled
        val state = if (translating) translatorState else ModelState.Ready
        modelReady = state is ModelState.Ready
        _ui.update { it.copy(modelState = state, showDownloadPrompt = translating && state is ModelState.NeedsDownload) }
    }

    // ---------- Source ----------

    /** Switches between camera, PS5 Remote Play and OBS; null returns to the source picker. */
    fun selectSource(value: FrameSource?) {
        if (value == source) return
        generation++
        source = value
        translateJob?.cancel()
        aiJob?.cancel()
        speaker.stop()
        stabilizer.reset()
        if (value == FrameSource.REMOTE_PLAY) remote.startDiscovery() else remote.close()
        updatePolling()
        if (value == FrameSource.OBS) obs.search() else obs.close()
        _ui.update { it.copy(source = value, subtitleOnScreen = false, metrics = null) }
    }

    /** The activity became visible or hidden. */
    fun setForeground(visible: Boolean) {
        foreground = visible
        obs.setForeground(visible)
        updatePolling()
    }

    private fun updatePolling() = obs.setPolling(PollGate.isOpen(source == FrameSource.OBS, paused, foreground))

    // ---------- Camera ----------

    fun selectorFor(id: String?): CameraSelector? = id?.let { cameraInfos[it]?.cameraSelector }

    fun selectCamera(id: String) {
        _ui.update { it.copy(activeCameraId = id, cameraError = null) }
        updateSettings { it.copy(cameraId = id) }
    }

    fun onCameraError(message: String?) = _ui.update { it.copy(cameraError = message) }

    private fun scheduleCameraRefresh() {
        cameraRefreshJob?.cancel()
        cameraRefreshJob = viewModelScope.launch {
            delay(700) // coalesce the burst of events a USB plug/unplug produces
            refreshCameras()
        }
    }

    private suspend fun refreshCameras() {
        val provider = try {
            getApplication<Application>().awaitCameraProvider()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _ui.update { it.copy(cameraError = e.localizedMessage ?: e.javaClass.simpleName, camerasLoaded = true) }
            return
        }
        val previousIds = cameraInfos.keys.toSet()
        val sources = CameraSources.list(provider)
        cameraInfos.clear()
        sources.forEach { (source, info) -> cameraInfos[source.id] = info }
        _ui.update { it.copy(cameras = sources.map { s -> s.first }, camerasLoaded = true) }

        // A camera plugged in while the app is running is picked automatically.
        val newExternal = sources.map { it.first }.firstOrNull {
            it.kind == CameraSource.Kind.EXTERNAL && previousIds.isNotEmpty() && it.id !in previousIds
        }
        if (newExternal != null) selectCamera(newExternal.id) else chooseCamera()
    }

    private fun chooseCamera() {
        val cameras = _ui.value.cameras
        if (cameras.isEmpty()) {
            _ui.update { it.copy(activeCameraId = null) }
            return
        }
        val remembered = settings.cameraId?.takeIf { id -> cameras.any { it.id == id } }
        val chosen = remembered
            ?: cameras.firstOrNull { it.kind == CameraSource.Kind.EXTERNAL }?.id
            ?: cameras.firstOrNull { it.kind == CameraSource.Kind.BACK }?.id
            ?: cameras.first().id
        if (chosen != _ui.value.activeCameraId) _ui.update { it.copy(activeCameraId = chosen, cameraError = null) }
    }

    // ---------- Analysis pipeline ----------

    private fun analyze(image: ImageProxy) {
        val frameGeneration = generation
        if (source != FrameSource.CAMERA) return
        // Published even while paused: the preview must keep its shape across rotations.
        publishCameraAspect(image)
        if (paused || !modelReady) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastFrameAt < MIN_FRAME_INTERVAL_MS) return
        lastFrameAt = now
        val s = settings
        val crop = try {
            FrameCropper.crop(image, s.roi)
        } catch (e: Exception) {
            return
        } catch (e: OutOfMemoryError) {
            return
        }
        analyzeCrop(crop, s, frameGeneration)
    }

    private fun publishCameraAspect(image: ImageProxy) {
        val aspect = AdaptiveLayout.uprightAspect(image.width, image.height, image.imageInfo.rotationDegrees)
        if (_ui.value.cameraAspect != aspect) _ui.update { it.copy(cameraAspect = aspect) }
    }

    /**
     * Called on the stream's GL thread. The subtitle region is read back right away (already scaled
     * for OCR by the GPU) and recognized on the analysis thread.
     */
    private fun onStreamFrame(frame: StreamFrame) {
        val frameGeneration = generation
        if (source != FrameSource.REMOTE_PLAY || paused || !modelReady) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastFrameAt < MIN_FRAME_INTERVAL_MS || !streamBusy.compareAndSet(false, true)) return
        lastFrameAt = now
        val s = settings
        val crop = try {
            val roi = s.streamRoi
            val (w, h) = FrameCropper.ocrSize(
                roi.width * RemotePlayController.VIDEO_WIDTH,
                roi.height * RemotePlayController.VIDEO_HEIGHT,
            )
            frame.read(roi, w, h)
        } catch (e: Throwable) {
            streamBusy.set(false)
            return
        }
        try {
            analysisExecutor.execute {
                try {
                    analyzeCrop(crop, s, frameGeneration)
                } finally {
                    streamBusy.set(false)
                }
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            crop.recycle()
            streamBusy.set(false)
        }
    }

    /**
     * Called with each OBS picture on a background thread; [frame] belongs to the controller's preview, so
     * only the cropped copy goes to the analysis thread.
     */
    private fun onObsFrame(frame: Bitmap) {
        val frameGeneration = generation
        if (source != FrameSource.OBS || paused || !modelReady) return
        if (!streamBusy.compareAndSet(false, true)) return
        val s = settings
        val crop = try {
            FrameCropper.crop(frame, s.obsRoi)
        } catch (e: Throwable) {
            streamBusy.set(false)
            return
        }
        try {
            analysisExecutor.execute {
                try {
                    // The user may have left OBS while this frame was queued.
                    if (source == FrameSource.OBS) analyzeCrop(crop, s, frameGeneration) else crop.recycle()
                } finally {
                    streamBusy.set(false)
                }
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            crop.recycle()
            streamBusy.set(false)
        }
    }

    /** OCR + voting on one subtitle crop; runs on the analysis thread and recycles [crop]. */
    private fun analyzeCrop(crop: Bitmap, s: AppSettings, frameGeneration: Int) {
        val started = SystemClock.elapsedRealtime()
        val read = try {
            readSubtitle(crop, s)
        } catch (e: Exception) {
            Read.EMPTY
        } catch (e: OutOfMemoryError) {
            // A dropped frame is harmless; an uncaught error here would close the app.
            Read.EMPTY
        }
        val ocrMs = SystemClock.elapsedRealtime() - started
        // Dropped before the stabilizer and the resume gate, which must only see current frames.
        if (isStale(frameGeneration)) return

        // The AI fixes leftover OCR mistakes itself, so it can start from an earlier, 2-frame read.
        val reads = s.requiredReadsFor(source)
        stabilizer.requiredHits = if (aiActive()) minOf(reads, AI_REQUIRED_READS) else reads
        val meaningful = if (SubtitleText.isMeaningful(read.text)) read else Read.EMPTY
        resumeGate.observe(meaningful.text)
        when (val event = stabilizer.accept(meaningful)) {
            is SubtitleStabilizer.Event.Commit ->
                onCommit(event.text, ocrMs, frameGeneration, resumeGate.shouldSpeak(event.text))
            SubtitleStabilizer.Event.Cleared -> {
                _ui.update { it.copy(subtitleOnScreen = false) }
                tv.clear()
            }
            null -> Unit
        }
    }

    private fun isStale(frameGeneration: Int) = paused || generation != frameGeneration

    /**
     * OCRs the subtitle crop and, in dual-pass mode, a high-contrast copy that isolates the white
     * subtitle text from the scene behind it. The better-scoring read wins.
     */
    private fun readSubtitle(crop: Bitmap, s: AppSettings): Read {
        val english = s.sourceLanguage == Language.ENGLISH
        val variants = mutableListOf(crop)
        try {
            if (s.quality.dualPass) variants += SubtitleEnhancer.isolateSubtitleText(crop)
            return variants
                .map { bitmap ->
                    val raw = ocr.readBlocking(bitmap)
                    var text = SubtitleText.clean(raw.text, english)
                    val dict = if (english) dictionary else null
                    if (dict != null) text = repair?.repair(text) ?: text
                    Read.of(text, raw.confidence, dict)
                }
                .maxBy { it.score }
        } finally {
            // ~8 crops per second: free them now instead of waiting for the GC, which keeps memory
            // flat next to the 2.6 GB AI model.
            variants.forEach { it.recycle() }
        }
    }

    /**
     * Translation order for a committed subtitle:
     * 1. the game's translation pack (ready-made, reviewed, instant) for English → Turkish;
     * 2. the online engine with the user's key, if one is set up;
     * 3. the on-device AI (Gemma), if enabled;
     * 4. ML Kit, through CouchSubs' sentence layer for English → Turkish.
     */
    private fun onCommit(text: String, ocrMs: Long, frameGeneration: Int, aloud: Boolean) {
        viewModelScope.launch {
            // A pause or source switch may have happened since the analysis thread checked.
            if (isStale(frameGeneration)) return@launch
            translateJob?.cancel() // a newer subtitle makes the pending translation obsolete
            aiJob?.cancel()
            val id = lineIdFor(text)
            val s = settings
            if (!s.translationRequired) {
                // Passthrough: same cleaning as the translation pipeline, but no engine, model or AI.
                val line = SubtitleText.splitSpeaker(text)
                val cleaned = line.format(SubtitleText.toSentenceCase(line.body, s.sourceLanguage == Language.ENGLISH))
                present(id, text, cleaned, LineOrigin.ORIGINAL, Metrics(ocrMs, 0), aloud)
                return@launch
            }
            translateJob = launch {
                val started = SystemClock.elapsedRealtime()
                if (s.gameTranslationPair && s.packsEnabled) {
                    game.lookup(text)?.let { match ->
                        val metrics = Metrics(ocrMs, SystemClock.elapsedRealtime() - started)
                        present(id, text, match.text, LineOrigin.PACK, metrics, aloud)
                        return@launch
                    }
                }
                if (s.gameTranslationPair && game.onlineConfigured(s)) {
                    val result = withContext(Dispatchers.IO) {
                        runCatching { game.translateOnline(text, s, translator::translateBlocking) }.getOrNull()
                    }
                    if (result != null) {
                        val metrics = Metrics(ocrMs, SystemClock.elapsedRealtime() - started)
                        present(id, text, result.text, result.origin, metrics, aloud)
                        return@launch
                    }
                }
                if (aiActive()) {
                    translateWithAi(id, text, ocrMs, aloud)
                    return@launch
                }
                val translated = translateFast(text) ?: return@launch
                present(id, text, translated.first, LineOrigin.FAST, Metrics(ocrMs, translated.second), aloud)
            }
        }
    }

    /**
     * Shows a finished translation, keeps it as context for the AI and reads it aloud if enabled and
     * [aloud] allows it.
     */
    private fun present(
        id: Long,
        text: String,
        translated: String,
        origin: LineOrigin,
        metrics: Metrics,
        aloud: Boolean,
    ) {
        if (paused) return
        showLine(SubtitleLine(id, text, translated, origin), metrics)
        tv.subtitle(translated)
        if (origin != LineOrigin.ORIGINAL) aiContext.addLast(AiPrompt.ContextLine(text, translated))
        while (aiContext.size > AI_CONTEXT_LINES) aiContext.removeFirst()
        if (settings.speak && aloud) speaker.speak(translated, key = text)
    }

    private fun aiActive() = settings.aiTranslation && settings.translationEnabled && ai.state.value is AiState.Ready

    /**
     * Typewriter-style subtitles grow in place: if the committed text extends the latest line, that
     * line is reused instead of stacking a near-duplicate in the history.
     */
    private fun lineIdFor(text: String): Long {
        val last = _ui.value.lines.firstOrNull() ?: return nextLineId++
        val prev = last.original
        val extends = text.length > prev.length &&
            text.startsWith(prev.take((prev.length * 0.8).toInt().coerceAtLeast(4)), ignoreCase = true)
        return if (extends) last.id else nextLineId++
    }

    /** Inserts [line], or replaces the line with the same id (typewriter extension / streaming). */
    private fun showLine(line: SubtitleLine, metrics: Metrics? = null) {
        _ui.update { state ->
            val replaced = state.lines.any { it.id == line.id }
            state.copy(
                lines = if (replaced) state.lines.map { if (it.id == line.id) line else it }
                else (listOf(line) + state.lines).take(HISTORY_LIMIT),
                subtitleOnScreen = true,
                metrics = metrics ?: state.metrics,
            )
        }
    }

    /** ML Kit translation; returns the text and its duration, or null on failure. */
    private suspend fun translateFast(text: String): Pair<String, Long>? {
        val started = SystemClock.elapsedRealtime()
        return try {
            translate(text) to (SystemClock.elapsedRealtime() - started)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * AI-only translation: the line appears once, complete, when the on-device model has finished.
     * Nothing is shown in between (the previous subtitle stays on screen), so a line never changes
     * after it appears. Only if the model fails, times out or replies with something implausible
     * does the regular offline translator provide the line instead. A newer subtitle cancels this
     * job, which also stops generation.
     */
    private suspend fun translateWithAi(id: Long, text: String, ocrMs: Long, aloud: Boolean) {
        val s = settings
        val started = SystemClock.elapsedRealtime()

        val english = s.sourceLanguage == Language.ENGLISH
        val speakerLine = SubtitleText.splitSpeaker(text)
        val body = SubtitleText.toSentenceCase(speakerLine.body, english)
        val reply = withTimeoutOrNull(AI_TIMEOUT_MS) {
            ai.translate(body, s.sourceLanguage.englishName(), s.targetLanguage.englishName(), aiContext.toList())
        }

        if (reply == null) {
            val fallback = translateFast(text) ?: return
            present(id, text, fallback.first, LineOrigin.FAST, Metrics(ocrMs, fallback.second), aloud)
            return
        }

        val aiMs = SystemClock.elapsedRealtime() - started
        present(id, text, speakerLine.format(reply), LineOrigin.AI, Metrics(ocrMs, null, aiMs), aloud)
    }

    private fun com.ozkan.altyazi.data.Language.englishName(): String =
        java.util.Locale.forLanguageTag(key).getDisplayLanguage(java.util.Locale.ENGLISH)

    /**
     * Prepares the text for the translation model: the speaker name is kept as-is, ALL-CAPS text is
     * converted to sentence case, and "- line - line" dialogue is translated line by line.
     */
    private suspend fun translate(text: String): String {
        // English → Turkish goes through CouchSubs' sentence layer (glossary, context, cache).
        if (settings.gameTranslationPair) return withContext(Dispatchers.IO) { game.translateFree(text, translator::translateBlocking) }
        val english = settings.sourceLanguage == Language.ENGLISH
        val line = SubtitleText.splitSpeaker(text)
        val parts = SubtitleText.splitDialogue(SubtitleText.toSentenceCase(line.body, english))
        val translated = parts.map { translator.translate(it) }
        val body = if (translated.size > 1) translated.joinToString("\n") { "– $it" } else translated.first()
        return line.format(body)
    }

    // ---------- User actions ----------

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun updateRoi(roi: Roi) {
        val target = source
        updateSettings { it.withRoi(target, roi) }
    }

    fun resetRoi() = updateRoi(Roi.defaultFor(source))

    fun togglePause() {
        if (!paused) {
            paused = true
            generation++
            translateJob?.cancel()
            aiJob?.cancel()
            speaker.silence()
        } else {
            // Queued before unpausing, so it runs before any frame taken in after the resume.
            analysisExecutor.execute {
                stabilizer.reset()
                resumeGate.arm()
            }
            paused = false
        }
        updatePolling()
        _ui.update { it.copy(paused = paused) }
    }

    fun setFocusMode(enabled: Boolean) = _ui.update { it.copy(focusMode = enabled) }

    fun confirmAiDownload() {
        _ui.update { it.copy(showAiDownloadPrompt = false) }
        ai.download()
    }

    fun dismissAiDownload() {
        _ui.update { it.copy(showAiDownloadPrompt = false) }
        updateSettings { it.copy(aiTranslation = false) }
    }

    fun requestAiDownload() = _ui.update { it.copy(showAiDownloadPrompt = true) }

    fun retryAi() {
        ai.disable()
        ai.enable()
    }

    fun clearHistory() {
        translateJob?.cancel()
        aiJob?.cancel()
        speaker.stop()
        _ui.update { it.copy(lines = emptyList(), subtitleOnScreen = false) }
    }

    fun confirmDownload() {
        _ui.update { it.copy(showDownloadPrompt = false) }
        translator.download()
    }

    fun dismissDownloadPrompt() = _ui.update { it.copy(showDownloadPrompt = false) }

    fun requestDownload() {
        if (_ui.value.modelState is ModelState.NeedsDownload) _ui.update { it.copy(showDownloadPrompt = true) }
    }

    fun retryModel() = translator.retry()

    override fun onCleared() {
        remote.frameSink = null
        remote.close()
        obs.frameSink = null
        obs.close()
        tv.close()
        cameraManager.unregisterAvailabilityCallback(availabilityCallback)
        analysisExecutor.shutdown()
        ocr.close()
        translator.close()
        speaker.shutdown()
        ai.close()
    }

    private companion object {
        /** At most ~8 OCR passes per second: catches subtitles instantly without heating the tablet. */
        const val MIN_FRAME_INTERVAL_MS = 120L
        const val HISTORY_LIMIT = 500
        const val AI_TIMEOUT_MS = 6_000L
        const val AI_CONTEXT_LINES = 2
        const val AI_REQUIRED_READS = 2
        const val DICTIONARY_ASSET = "dict/en_words.txt.gz"
    }
}
