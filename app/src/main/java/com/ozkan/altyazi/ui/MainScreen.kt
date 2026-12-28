package com.ozkan.altyazi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozkan.altyazi.R
import com.ozkan.altyazi.ai.AiTranslator
import com.ozkan.altyazi.core.AdaptiveLayout
import com.ozkan.altyazi.core.AdaptiveLayout.Split
import com.ozkan.altyazi.data.FrameSource
import com.ozkan.altyazi.data.Roi
import com.ozkan.altyazi.obs.ObsConnection
import com.ozkan.altyazi.obs.ObsEndpoint
import com.ozkan.altyazi.remote.Connection
import com.ozkan.altyazi.remote.PreviewFrame
import com.ozkan.altyazi.remote.SavedConsole
import com.ozkan.altyazi.translate.ModelState
import com.ozkan.altyazi.translate.OfflineTranslator
import com.ozkan.altyazi.ui.obs.ObsActions
import com.ozkan.altyazi.ui.obs.ObsScreen
import com.ozkan.altyazi.ui.remote.RemotePlayActions
import com.ozkan.altyazi.ui.remote.RemotePlayScreen
import com.ozkan.altyazi.ui.theme.AppColors
import kotlin.math.roundToInt

@Composable
fun MainScreen(viewModel: MainViewModel, crashReport: String? = null) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val remote by viewModel.remote.state.collectAsStateWithLifecycle()
    val remoteActions = remember(viewModel) { remoteActionsFor(viewModel) }
    val obs by viewModel.obs.state.collectAsStateWithLifecycle()
    val obsActions = remember(viewModel) { obsActionsFor(viewModel) }

    Box(Modifier.fillMaxSize().background(AppColors.Background).displayCutoutPadding()) {
        when (state.source) {
            null -> SourcePicker(onSelect = viewModel::selectSource)
            FrameSource.CAMERA -> {
                BackHandler { viewModel.selectSource(null) }
                CameraPermissionGate(onBack = { viewModel.selectSource(null) }) {
                    TranslatorLayout(state, viewModel, PictureKind.CAMERA)
                }
            }
            FrameSource.REMOTE_PLAY -> {
                val connection = remote.connection
                if (connection is Connection.Streaming) {
                    BackHandler { viewModel.remote.disconnect() }
                    TranslatorLayout(state, viewModel, PictureKind.REMOTE_PLAY, streamingFrom = connection.console.name)
                } else {
                    RemotePlayScreen(remote, remoteActions)
                }
            }
            FrameSource.OBS -> {
                val connection = obs.connection
                // A dropped session keeps the translator on screen with a notice instead of leaving it.
                if (connection is ObsConnection.Streaming || connection is ObsConnection.Reconnecting) {
                    BackHandler { viewModel.obs.disconnect() }
                    TranslatorLayout(
                        state, viewModel, PictureKind.OBS,
                        streamingFrom = connection.endpoint?.toString(),
                        blackFrame = obs.blackFrame,
                    )
                } else {
                    ObsScreen(obs, obsActions)
                }
            }
        }

        if (state.showAiDownloadPrompt) {
            AlertDialog(
                onDismissRequest = viewModel::dismissAiDownload,
                containerColor = AppColors.SurfaceHigh,
                title = { Text(stringResource(R.string.ai_dialog_title)) },
                text = { Text(stringResource(R.string.ai_dialog_body, stringResource(R.string.ai_size_gb, AiTranslator.MODEL_SIZE_MB / 1024f))) },
                confirmButton = { TextButton(onClick = viewModel::confirmAiDownload) { Text(stringResource(R.string.dialog_download_confirm)) } },
                dismissButton = { TextButton(onClick = viewModel::dismissAiDownload) { Text(stringResource(R.string.dialog_download_later)) } },
            )
        }

        var showCrash by rememberSaveable { mutableStateOf(crashReport != null) }
        if (showCrash && crashReport != null) CrashReportDialog(crashReport, onDismiss = { showCrash = false })

        val needs = state.modelState as? ModelState.NeedsDownload
        if (state.showDownloadPrompt && needs != null) {
            DownloadDialog(
                source = stringResource(state.settings.sourceLanguage.label),
                target = stringResource(state.settings.targetLanguage.label),
                sizeMb = needs.missing.size * OfflineTranslator.PACK_SIZE_MB,
                onConfirm = viewModel::confirmDownload,
                onDismiss = viewModel::dismissDownloadPrompt,
            )
        }
    }
}

private fun remoteActionsFor(viewModel: MainViewModel) = object : RemotePlayActions {
    private val remote = viewModel.remote
    override fun back() = viewModel.selectSource(null)
    override fun useCamera() = viewModel.selectSource(FrameSource.CAMERA)
    override fun connect(console: SavedConsole) = remote.connect(console)
    override fun cancelConnect() = remote.disconnect()
    override fun dismissError() = remote.dismissError()
    override fun submitLoginPin(pin: String) = remote.submitLoginPin(pin)
    override fun pair(host: String, accountId: String, pin: String, name: String) = remote.pair(host, accountId, pin, name)
    override fun cancelPairing() = remote.cancelPairing()
    override fun resetPairing() = remote.resetPairing()
    override fun rename(id: String, name: String) = remote.rename(id, name)
    override fun forget(id: String) = remote.forget(id)
}

private fun obsActionsFor(viewModel: MainViewModel) = object : ObsActions {
    private val obs = viewModel.obs
    override fun back() = viewModel.selectSource(null)
    override fun search() = obs.search()
    override fun connect(endpoint: ObsEndpoint) = obs.connect(endpoint)
    override fun cancel() = obs.disconnect()
    override fun submitPassword(password: String) = obs.submitPassword(password)
}

private val SEAM_WIDTH = 20.dp
private val SEAM_BUTTON_SIZE = 56.dp
private val SEAM_BUTTON_SPACING = 12.dp
/** How far the buttons reach into each pane. */
private val SEAM_OVERHANG = (SEAM_BUTTON_SIZE - SEAM_WIDTH) / 2

/** Remote Play and OBS always deliver a 16:9 picture. */
private const val STREAM_ASPECT = 16f / 9f

private val FOCUS_PREVIEW_MAX_WIDTH = 300.dp
private const val FOCUS_PREVIEW_FRACTION = 0.45f

/** Which picture the translator layout shows. */
private enum class PictureKind { CAMERA, REMOTE_PLAY, OBS }

/**
 * Picture and translated subtitles side by side, or stacked when the window is taller than wide (or
 * fullscreen subtitles with a small picture in the corner). [streamingFrom] is the PS5's name or the OBS address, null for a camera.
 */
@Composable
private fun TranslatorLayout(
    state: UiState,
    viewModel: MainViewModel,
    kind: PictureKind,
    streamingFrom: String? = null,
    blackFrame: Boolean = false,
) {
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var tvInstallOpen by rememberSaveable { mutableStateOf(false) }

    // The picture card is movable content: switching between the split and fullscreen layouts moves
    // the live preview instead of tearing it down, so recognition never stops.
    val pictureCard = remember(viewModel, kind) {
        movableContentOf { s: UiState, compact: Boolean, modifier: Modifier ->
            when (kind) {
                PictureKind.CAMERA -> CameraCard(s, viewModel, compact, modifier)
                PictureKind.REMOTE_PLAY -> RemoteCard(s, viewModel, compact, modifier)
                PictureKind.OBS -> ObsCard(s, viewModel, compact, modifier)
            }
        }
    }

    // The window size (not the screen's) also follows multi-window.
    val configuration = LocalConfiguration.current
    val stacked = AdaptiveLayout.split(configuration.screenWidthDp, configuration.screenHeightDp) == Split.STACKED

    if (state.focusMode) {
        FocusLayout(
            state = state,
            camera = { modifier -> pictureCard(state, true, modifier) },
            pictureAspect = if (kind == PictureKind.CAMERA) state.cameraAspect else STREAM_ASPECT,
            onTogglePause = viewModel::togglePause,
            onExit = { viewModel.setFocusMode(false) },
        )
    } else {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                sourceControl = {
                    when (kind) {
                        PictureKind.CAMERA -> CameraPicker(state.cameras, state.activeCameraId, viewModel::selectCamera)
                        PictureKind.REMOTE_PLAY -> RemoteSourceChip(streamingFrom.orEmpty(), onDisconnect = viewModel.remote::disconnect)
                        PictureKind.OBS -> RemoteSourceChip(
                            streamingFrom.orEmpty(),
                            onDisconnect = viewModel.obs::disconnect,
                            icon = Icons.Rounded.DesktopWindows,
                            label = stringResource(R.string.obs_streaming_from),
                        )
                    }
                },
                modelState = state.modelState,
                compact = isCompactWidth(),
                onChangeSource = { viewModel.selectSource(null) },
                onFocusMode = { viewModel.setFocusMode(true) },
                onOpenSettings = { settingsOpen = true },
                onDownload = viewModel::requestDownload,
                onRetry = viewModel::retryModel,
            )
            val subtitles = @Composable { modifier: Modifier ->
                SubtitlePanel(
                    lines = state.lines,
                    settings = state.settings,
                    onScreen = state.subtitleOnScreen,
                    placeholder = placeholderFor(state),
                    modifier = modifier,
                )
            }
            val seam = @Composable { pictureHeight: Int, modifier: Modifier ->
                SeamControls(
                    stacked = stacked,
                    paused = state.paused,
                    pictureHeight = pictureHeight,
                    onTogglePause = viewModel::togglePause,
                    onOpenSettings = { settingsOpen = true },
                    // Above both panes, which the buttons overlap.
                    modifier = modifier.zIndex(1f),
                )
            }
            val panes = Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
            if (stacked) {
                Column(panes) {
                    Column(
                        // The bottom padding keeps the footer clear of the buttons.
                        modifier = Modifier.weight(0.45f).fillMaxWidth().padding(bottom = SEAM_OVERHANG),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // As large as the space allows: a portrait camera picture is limited by height.
                        pictureCard(state, false, Modifier.weight(1f, fill = false))
                        CameraFooter(state, kind, blackFrame, fill = false)
                    }
                    seam(0, Modifier.fillMaxWidth().height(SEAM_WIDTH))
                    subtitles(Modifier.weight(0.55f).fillMaxWidth())
                }
            } else {
                var pictureHeight by remember { mutableIntStateOf(0) }
                Row(panes) {
                    Column(Modifier.weight(0.46f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        pictureCard(state, false, Modifier.fillMaxWidth().onSizeChanged { pictureHeight = it.height })
                        // The end padding keeps the text clear of the buttons.
                        CameraFooter(state, kind, blackFrame, fill = true, Modifier.padding(end = SEAM_OVERHANG))
                    }
                    seam(pictureHeight, Modifier.width(SEAM_WIDTH).fillMaxHeight())
                    subtitles(Modifier.weight(0.54f).fillMaxHeight())
                }
            }
        }
    }

    if (settingsOpen) {
        SettingsSheet(
            game = viewModel.game,
            tv = viewModel.tv,
            onInstallTv = { tvInstallOpen = true },
            packGame = state.packGame,
            settings = state.settings,
            voiceMissing = state.voiceMissing,
            aiState = state.aiState,
            onAiDownload = viewModel::requestAiDownload,
            onAiRetry = viewModel::retryAi,
            onUpdate = viewModel::updateSettings,
            onResetRoi = viewModel::resetRoi,
            onClearHistory = viewModel::clearHistory,
            onDismiss = { settingsOpen = false },
        )
    }

    if (tvInstallOpen) {
        TvInstallDialog(
            tv = viewModel.tv,
            savedHost = state.settings.tvHost,
            onInstalled = { host -> viewModel.updateSettings { it.copy(tvHost = host, tvOutput = true) } },
            onDismiss = { tvInstallOpen = false },
        )
    }
}

/**
 * The gap between the picture and the subtitles, with the round Pause and Settings buttons centered
 * on it: a row when the panes are [stacked], a column when they are side by side. They are thicker
 * than the gap and overlap both panes; in the column they move below the picture when centering them
 * would cover it.
 */
@Composable
private fun SeamControls(
    stacked: Boolean,
    paused: Boolean,
    pictureHeight: Int,
    onTogglePause: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        if (stacked) {
            Row(
                modifier = Modifier.fillMaxWidth().wrapContentHeight(unbounded = true),
                horizontalArrangement = Arrangement.spacedBy(SEAM_BUTTON_SPACING, Alignment.CenterHorizontally),
            ) {
                PauseButton(paused, onTogglePause)
                SettingsButton(onOpenSettings)
            }
        } else {
            val seam = constraints.maxHeight.toFloat()
            val top = with(LocalDensity.current) {
                AdaptiveLayout.seamStackTop(
                    seam = seam,
                    picture = pictureHeight.toFloat(),
                    stack = (SEAM_BUTTON_SIZE * 2 + SEAM_BUTTON_SPACING).toPx(),
                    margin = SEAM_BUTTON_SPACING.toPx(),
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().offset { IntOffset(0, top.roundToInt()) }.wrapContentWidth(unbounded = true),
                verticalArrangement = Arrangement.spacedBy(SEAM_BUTTON_SPACING),
            ) {
                PauseButton(paused, onTogglePause)
                SettingsButton(onOpenSettings)
            }
        }
    }
}

@Composable
private fun PauseButton(paused: Boolean, onClick: () -> Unit) {
    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = if (paused) AppColors.Accent else AppColors.Primary,
        contentColor = if (paused) Color.Black else Color.White,
        modifier = Modifier.size(SEAM_BUTTON_SIZE),
    ) {
        Icon(
            if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            stringResource(if (paused) R.string.action_resume else R.string.action_pause),
        )
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit) {
    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = AppColors.SurfaceHigh,
        contentColor = AppColors.TextPrimary,
        modifier = Modifier.size(SEAM_BUTTON_SIZE),
    ) {
        Icon(Icons.Rounded.Settings, stringResource(R.string.action_settings))
    }
}

/** The PS5's own picture (Remote Play). */
@Composable
private fun RemoteCard(state: UiState, viewModel: MainViewModel, compact: Boolean, modifier: Modifier) {
    val preview by viewModel.remote.preview.collectAsStateWithLifecycle()
    StreamCard(
        preview, state.settings.streamRoi, viewModel::updateRoi, state.paused,
        stringResource(R.string.remote_waiting_picture), compact, modifier,
    )
}

/** The active OBS scene, with a warning while it is all black. */
@Composable
private fun ObsCard(state: UiState, viewModel: MainViewModel, compact: Boolean, modifier: Modifier) {
    val preview by viewModel.obs.preview.collectAsStateWithLifecycle()
    val obs by viewModel.obs.state.collectAsStateWithLifecycle()
    StreamCard(
        preview, state.settings.obsRoi, viewModel::updateRoi, state.paused,
        stringResource(R.string.obs_waiting_picture), compact, modifier,
    ) {
        val connection = obs.connection
        val notice = when {
            connection is ObsConnection.Reconnecting -> stringResource(R.string.obs_reconnecting, connection.endpoint.toString())
            obs.blackFrame -> stringResource(R.string.obs_black_frame)
            else -> null
        }
        if (notice != null) {
            Surface(
                color = AppColors.SurfaceHigh,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.align(Alignment.Center).padding(if (compact) 6.dp else 16.dp),
            ) {
                Text(
                    notice,
                    style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** A picture received over the network with the subtitle-region selector on top. */
@Composable
private fun StreamCard(
    preview: PreviewFrame?,
    roi: Roi,
    onRoiChanged: (Roi) -> Unit,
    paused: Boolean,
    waitingText: String,
    compact: Boolean,
    modifier: Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val shape = RoundedCornerShape(if (compact) 16.dp else 24.dp)
    Box(
        modifier
            .aspectRatio(STREAM_ASPECT)
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, AppColors.Outline, shape)
    ) {
        if (preview != null) {
            // seq changes with every frame, even when a bitmap is reused.
            val image = remember(preview.seq) { preview.bitmap.asImageBitmap() }
            Image(image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp, color = AppColors.Primary)
                if (!compact) {
                    Spacer(Modifier.height(12.dp))
                    Text(waitingText, color = AppColors.TextSecondary)
                }
            }
        }
        RoiSelector(roi = roi, onRoiChanged = onRoiChanged, modifier = Modifier.fillMaxSize())
        overlay()
        PausedBadge(paused, compact)
    }
}

/** Live camera preview with the subtitle-region selector on top. */
@Composable
private fun CameraCard(state: UiState, viewModel: MainViewModel, compact: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(if (compact) 16.dp else 24.dp)
    Box(
        modifier
            .aspectRatio(state.cameraAspect)
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, AppColors.Outline, shape)
    ) {
        val cameraId = state.activeCameraId
        val selector = viewModel.selectorFor(cameraId)
        if (cameraId != null && selector != null) {
            CameraViewport(
                cameraId = cameraId,
                selector = selector,
                analyzer = viewModel.analyzer,
                executor = viewModel.analysisExecutor,
                onError = viewModel::onCameraError,
                modifier = Modifier.fillMaxSize(),
            )
            RoiSelector(
                roi = state.settings.roi,
                onRoiChanged = viewModel::updateRoi,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (state.camerasLoaded) {
            CenterMessage(Icons.Rounded.VideocamOff, stringResource(R.string.camera_none))
        }

        PausedBadge(state.paused, compact)
    }
}

@Composable
private fun BoxScope.PausedBadge(paused: Boolean, compact: Boolean) {
    if (!paused) return
    Surface(
        color = AppColors.Accent,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.align(Alignment.TopStart).padding(if (compact) 6.dp else 12.dp),
    ) {
        Text(
            stringResource(R.string.paused_badge),
            color = Color.Black,
            fontWeight = FontWeight.Bold,
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun CameraFooter(
    state: UiState,
    kind: PictureKind,
    blackFrame: Boolean,
    fill: Boolean,
    modifier: Modifier = Modifier,
) {
    // With [fill] the timings sit at the bottom of the pane.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = if (fill) modifier.fillMaxHeight() else modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.TouchApp, null, tint = AppColors.Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(
                    when (kind) {
                        PictureKind.CAMERA -> R.string.hint_roi
                        PictureKind.REMOTE_PLAY -> R.string.hint_roi_stream
                        PictureKind.OBS -> R.string.hint_roi_obs
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = AppColors.TextSecondary,
            )
        }
        if (blackFrame) {
            Text(stringResource(R.string.obs_black_frame), style = MaterialTheme.typography.bodySmall, color = AppColors.Danger)
        }
        if (kind == PictureKind.CAMERA) state.cameraError?.let {
            Text(stringResource(R.string.camera_error, it), style = MaterialTheme.typography.bodySmall, color = AppColors.Danger)
            Text(stringResource(R.string.camera_hint_external), style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
        }
        state.packGame?.let { title ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Inventory2, null, tint = AppColors.Success, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.pack_in_use, title), style = MaterialTheme.typography.bodyMedium, color = AppColors.TextSecondary)
            }
        }
        if (fill) Spacer(Modifier.weight(1f))
        state.metrics?.let {
            Text(
                if (it.aiMs != null) stringResource(R.string.metrics_ai, it.ocrMs.toInt(), it.aiMs.toInt())
                else stringResource(R.string.metrics, it.ocrMs.toInt(), (it.translateMs ?: 0L).toInt()),
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextSecondary,
            )
        }
    }
}

/**
 * Fullscreen subtitles. A small live preview stays in the top-left corner so the tablet can be
 * re-aimed (and the subtitle frame adjusted) without leaving fullscreen.
 */
@Composable
private fun FocusLayout(
    state: UiState,
    camera: @Composable (Modifier) -> Unit,
    pictureAspect: Float,
    onTogglePause: () -> Unit,
    onExit: () -> Unit,
) {
    // The system back gesture leaves fullscreen instead of closing the app.
    BackHandler(onBack = onExit)
    val compact = isCompactWidth()
    val previewWidth = minOf(FOCUS_PREVIEW_MAX_WIDTH, (LocalConfiguration.current.screenWidthDp * FOCUS_PREVIEW_FRACTION).dp)
    Box(Modifier.fillMaxSize().padding(20.dp)) {
        SubtitlePanel(
            lines = state.lines,
            settings = state.settings.copy(textSizeSp = state.settings.textSizeSp * 1.25f),
            onScreen = state.subtitleOnScreen,
            placeholder = placeholderFor(state),
            modifier = Modifier.fillMaxSize(),
            // Keep the newest lines clear of the mini preview in the corner.
            contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = previewWidth / pictureAspect + 32.dp, bottom = 32.dp),
        )
        camera(Modifier.align(Alignment.TopStart).width(previewWidth))
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onTogglePause,
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = AppColors.SurfaceHigh),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    stringResource(if (state.paused) R.string.action_resume else R.string.action_pause),
                )
            }
            // The labelled button does not fit beside the preview on a narrow screen.
            if (compact) {
                FilledIconButton(
                    onClick = onExit,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = AppColors.Primary),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Rounded.FullscreenExit, stringResource(R.string.action_exit_fullscreen))
                }
            } else {
                Button(
                    onClick = onExit,
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Icon(Icons.Rounded.FullscreenExit, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_exit_fullscreen))
                }
            }
        }
    }
}

@Composable
private fun placeholderFor(state: UiState): String = stringResource(
    when {
        state.paused -> R.string.placeholder_paused
        state.modelState is ModelState.NeedsDownload -> R.string.placeholder_missing
        state.modelState is ModelState.Failed -> R.string.placeholder_failed
        state.modelState !is ModelState.Ready -> R.string.placeholder_preparing
        else -> R.string.placeholder_waiting
    }
)

@Composable
private fun CenterMessage(icon: ImageVector, text: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = AppColors.TextSecondary, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(text, color = AppColors.TextSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DownloadDialog(source: String, target: String, sizeMb: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.SurfaceHigh,
        title = { Text(stringResource(R.string.dialog_download_title)) },
        text = { Text(stringResource(R.string.dialog_download_body, source, target, sizeMb)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.dialog_download_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_download_later)) } },
    )
}

/** Shown once after the app closed unexpectedly, so the details can be copied and reported. */
@Composable
private fun CrashReportDialog(report: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.SurfaceHigh,
        title = { Text(stringResource(R.string.crash_title)) },
        text = {
            Column {
                Text(stringResource(R.string.crash_body), color = AppColors.TextSecondary)
                Spacer(Modifier.height(12.dp))
                Surface(shape = RoundedCornerShape(12.dp), color = AppColors.Background) {
                    Text(
                        report,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(report))
                copied = true
            }) { Text(stringResource(if (copied) R.string.crash_copied else R.string.crash_copy)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
