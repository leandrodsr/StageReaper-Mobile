package com.stagereaper.console

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val VidBgDark = Color(0xFF0A0F14)
private val VidCardDark = Color(0xE6111921)
private val VidHudPill = Color(0xCC0D141B)
// Etapa 5: mesma identidade visual das abas Palco/Mixer/Setlist (paleta compartilhada).
private val VidBorder: Color get() = BorderSubtle
private val VidCyan: Color get() = AccentCyan
private val VidGreen: Color get() = AccentGreen
private val VidRed: Color get() = AccentRed
private val VidAmber: Color get() = AccentAmber
private val VidTextPrimary: Color get() = TextPrimary
private val VidTextSecondary: Color get() = TextSecondary

// Etapa 5: submenus de alto contraste (fundo fosco escuro + borda definida).
private val VidSubmenuBg = Color(0xE60D1418)
private val VidSubmenuBorder = Color(0xFF3B5263)

private enum class FramingGuideMode(val label: String) {
    NONE("Sem Guia"),
    THIRDS("Grade 3x3"),
    REELS_9_16("Guia 9:16")
}

// v6.0: os popovers da Gaveta de Palco descem a partir do topo (logo abaixo do VU), com mola + fade,
// e nunca chegam na pílula de zoom nem no REC.
private val videoSubmenuEnter =
    fadeIn(tween(180)) +
        expandVertically(spring(dampingRatio = 0.8f, stiffness = 420f), expandFrom = Alignment.Top) +
        slideInVertically(spring(dampingRatio = 0.8f, stiffness = 420f)) { -it / 4 }
private val videoSubmenuExit =
    fadeOut(tween(140)) +
        shrinkVertically(tween(180), shrinkTowards = Alignment.Top) +
        slideOutVertically(tween(180)) { -it / 4 }

private enum class ActiveVideoSubmenu {
    NONE,
    VIDEO,
    AUDIO,
    STAGE,
    TIMERS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoTabScreen(
    isAudioOnlyRecording: Boolean = false,
    activeSongTitle: String? = null,
    defaultIncludeInput: Boolean = true,
    defaultIncludeVs: Boolean = true,
    defaultIncludeClick: Boolean = false,
    defaultStereo: Boolean = true,
    onEnableInput: () -> Unit = {},
    onStartClickAndVs: (Boolean, Boolean) -> Unit = { _, _ -> },
    onStopClickAndVs: () -> Unit = {},
    onStatusMessage: (String) -> Unit = {},
    onVideoRecordingStateChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()

    // Callbacks sempre atualizados: os DisposableEffect abaixo registram listeners uma única vez
    // no controlador de vídeo e não podem chamar versões antigas dos callbacks da MainActivity.
    val latestOnStartClickAndVs by rememberUpdatedState(onStartClickAndVs)
    val latestOnStopClickAndVs by rememberUpdatedState(onStopClickAndVs)

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    if (!hasCameraPermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VidBgDark)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Videocam,
                    contentDescription = null,
                    tint = VidCyan,
                    modifier = Modifier.size(54.dp)
                )
                Text(
                    text = "Modo Câmera de Palco",
                    color = VidTextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Libere o acesso à câmera para gravar vídeos usando o áudio da sua interface USB ou mesa e o VS do StageReaper.",
                    color = VidTextSecondary,
                    fontSize = 13.sp
                )
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = VidCyan, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Autorizar Câmera", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val hardwareProfile = remember { CameraHardwareInspector.inspectAllCameras(context) }
    val videoController = remember { StageVideoController(context) }

    var selectedLens by remember {
        val savedId = StageVideoPrefs.loadLensId(context)
        val restored = hardwareProfile.lenses.firstOrNull { it.cameraId == savedId }
            ?: hardwareProfile.defaultBackLens()
            ?: hardwareProfile.lenses.firstOrNull()
        mutableStateOf(restored)
    }
    var selectedResolution by remember(selectedLens) {
        val savedW = StageVideoPrefs.loadResWidth(context, 1920)
        val savedH = StageVideoPrefs.loadResHeight(context, 1080)
        val restored = selectedLens?.resolutions?.firstOrNull { it.width == savedW && it.height == savedH }
            ?: selectedLens?.bestDefaultResolution()
            ?: VideoResolutionOption(1920, 1080, "1080p Full HD", "1080p", listOf(60, 30))
        mutableStateOf(restored)
    }
    var selectedFps by remember(selectedResolution) {
        val savedFps = StageVideoPrefs.loadFps(context, 60)
        val restored = if (selectedResolution.supportedFps.contains(savedFps)) savedFps
        else if (selectedResolution.supportedFps.contains(60)) 60
        else if (selectedResolution.supportedFps.contains(30)) 30
        else selectedResolution.supportedFps.firstOrNull() ?: 30
        mutableIntStateOf(restored)
    }
    var useHevcCodec by remember {
        mutableStateOf(StageVideoPrefs.loadHevc(context, hardwareProfile.supportsHevcEncoder))
    }
    var stabilizationEnabled by remember {
        mutableStateOf(StageVideoPrefs.loadStabilization(context, true))
    }

    LaunchedEffect(selectedFps) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        val window = activity.window ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager?.defaultDisplay
            }
            val modes = display?.supportedModes.orEmpty()
            val targetHz = if (selectedFps >= 50) 120f else 60f
            val bestMode = modes.minByOrNull { abs(it.refreshRate - targetHz) }
                ?: modes.minByOrNull { abs(it.refreshRate - selectedFps.toFloat()) }
            if (bestMode != null) {
                val params = window.attributes
                params.preferredDisplayModeId = bestMode.modeId
                window.attributes = params
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val activity = context.findActivity() ?: return@onDispose
            val window = activity.window ?: return@onDispose
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val params = window.attributes
                params.preferredDisplayModeId = 0
                window.attributes = params
            }
        }
    }

    var openSubmenu by remember { mutableStateOf(ActiveVideoSubmenu.NONE) }

    var zoomRatio by remember { mutableFloatStateOf(1.0f) }
    var evStep by remember { mutableIntStateOf(0) }
    var showEvSlider by remember { mutableStateOf(false) }
    var aeAfLocked by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var framingGuide by remember { mutableStateOf(FramingGuideMode.NONE) }
    var hideHud by remember { mutableStateOf(false) }
    var stageDimmerMode by remember { mutableStateOf(false) }

    // 0 = Borda, 1 = Cantos, 2 = Off
    var tallyStyleMode by remember {
        mutableIntStateOf(StageVideoPrefs.loadTallyStyleMode(context, 0))
    }

    var includeInput by remember { mutableStateOf(StageVideoPrefs.loadIncludeInput(context, defaultIncludeInput)) }
    var includeVs by remember { mutableStateOf(StageVideoPrefs.loadIncludeVs(context, defaultIncludeVs)) }
    var includeClick by remember { mutableStateOf(StageVideoPrefs.loadIncludeClick(context, defaultIncludeClick)) }
    var stereoAudio by remember { mutableStateOf(StageVideoPrefs.loadStereo(context, defaultStereo)) }
    var saveSeparateWav by remember { mutableStateOf(StageVideoPrefs.loadSaveWav(context, false)) }
    var autoStartPlaybackOnRec by remember {
        mutableStateOf(StageVideoPrefs.loadAutoStartPlaybackOnRec(context, true))
    }
    // Etapa 4 — ajuste fino de latência USB (persistido) e ida-e-volta medida pelo Oboe
    var recLatencyTrimMs by remember { mutableIntStateOf(StageVideoPrefs.loadRecLatencyTrimMs(context, 0)) }
    var measuredRoundTripMs by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(recLatencyTrimMs) {
        StageVideoPrefs.saveRecLatencyTrimMs(context, recLatencyTrimMs)
        NativeAudioBridge.setRecordingLatencyTrimMs(recLatencyTrimMs.toFloat())
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            val info = runCatching { NativeAudioBridge.getAudioClockInfo() }.getOrNull()
            measuredRoundTripMs = info?.roundTripMs ?: -1f
            delay(1000L)
        }
    }
    var videoAudioGainDb by remember {
        mutableIntStateOf(StageVideoPrefs.loadVideoAudioGainDb(context, 0))
    }

    var useSongTitleInFilename by remember { mutableStateOf(StageVideoPrefs.loadUseSongTitle(context, true)) }
    var segmentEvery15Min by remember { mutableStateOf(StageVideoPrefs.loadSegment15Min(context, false)) }
    var countdownSeconds by remember { mutableIntStateOf(StageVideoPrefs.loadCountdownSec(context, 0)) }
    var autoStopMinutes by remember { mutableIntStateOf(StageVideoPrefs.loadAutoStopMinutes(context, 0)) }
    var horizonLevelEnabled by remember { mutableStateOf(StageVideoPrefs.loadHorizonLevel(context, false)) }

    // Garante pelo menos 1 fonte de áudio ativa
    LaunchedEffect(includeInput, includeVs, includeClick) {
        if (!includeInput && !includeVs && !includeClick) {
            includeInput = true
        }
    }

    LaunchedEffect(
        selectedLens, selectedResolution, selectedFps, useHevcCodec, stabilizationEnabled,
        includeInput, includeVs, includeClick, stereoAudio, saveSeparateWav, tallyStyleMode,
        useSongTitleInFilename, segmentEvery15Min, countdownSeconds, autoStopMinutes,
        horizonLevelEnabled, autoStartPlaybackOnRec, videoAudioGainDb
    ) {
        StageVideoPrefs.saveAll(
            context = context,
            lensId = selectedLens?.cameraId,
            resW = selectedResolution.width,
            resH = selectedResolution.height,
            fps = selectedFps,
            hevc = useHevcCodec,
            ois = stabilizationEnabled,
            incInput = includeInput,
            incVs = includeVs,
            incClick = includeClick,
            stereo = stereoAudio,
            saveWav = saveSeparateWav,
            tallyStyleMode = tallyStyleMode,
            useSongTitle = useSongTitleInFilename,
            segment15Min = segmentEvery15Min,
            countdownSec = countdownSeconds,
            autoStopMinutes = autoStopMinutes,
            horizonLevel = horizonLevelEnabled,
            autoStartPlaybackOnRec = autoStartPlaybackOnRec,
            videoAudioGainDb = videoAudioGainDb
        )
    }

    var isRecording by remember { mutableStateOf(false) }
    var pendingAutoStartPlayback by remember { mutableStateOf(false) }
    // Escolhas de VS/Click congeladas no início da gravação: o primeiro quadro útil repassa
    // exatamente o que foi configurado, e a parada só desliga o que esta gravação iniciou.
    var autoPlaybackRequestedForRec by remember { mutableStateOf(false) }
    var recSnapshotIncludeVs by remember { mutableStateOf(false) }
    var recSnapshotIncludeClick by remember { mutableStateOf(false) }
    var isTouchLockedDuringRec by remember { mutableStateOf(false) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var canWatchLatestBanner by remember { mutableStateOf(false) }
    var liveInputDb by remember { mutableFloatStateOf(-96f) }

    var thermalReading by remember { mutableStateOf(StageThermalMonitor.readThermalState(context)) }
    var lastCriticalAlertTemp by remember { mutableFloatStateOf(0f) }
    var freeStorageBytes by remember { mutableStateOf(queryFreeStorageBytes()) }

    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var viewfinderBoxSize by remember { mutableStateOf(IntSize.Zero) }
    var horizonRollDeg by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(statusBanner, canWatchLatestBanner) {
        if (statusBanner != null) {
            delay(if (canWatchLatestBanner) 6000L else 4000L)
            statusBanner = null
            canWatchLatestBanner = false
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            val reading = StageThermalMonitor.readThermalState(context)
            thermalReading = reading
            if (reading.isValid && reading.severity == ThermalSeverity.CRITICAL &&
                abs(reading.tempCelsius - lastCriticalAlertTemp) >= 1.0f
            ) {
                lastCriticalAlertTemp = reading.tempCelsius
                val msg = String.format(
                    Locale.US,
                    "Temperatura alta (%.0f°C) — ative a Tela Palco ou use 30fps!",
                    reading.tempCelsius
                )
                canWatchLatestBanner = false
                statusBanner = msg
                onStatusMessage(msg)
            }
            freeStorageBytes = queryFreeStorageBytes()
            delay(3000L)
        }
    }

    DisposableEffect(horizonLevelEnabled) {
        if (!horizonLevelEnabled) {
            onDispose {}
        } else {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (sm == null || sensor == null) {
                onDispose {}
            } else {
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent?) {
                        val vals = event?.values ?: return
                        if (vals.size < 2) return
                        val x = vals[0]
                        val y = vals[1]
                        val angleDeg = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                        val normalized = when {
                            abs(angleDeg) <= 45f -> angleDeg
                            angleDeg > 45f -> angleDeg - 90f
                            else -> angleDeg + 90f
                        }
                        horizonRollDeg = horizonRollDeg * 0.75f + normalized * 0.25f
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                }
                runCatching {
                    sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                }
                onDispose {
                    runCatching { sm.unregisterListener(listener) }
                }
            }
        }
    }

    var activeHolder by remember { mutableStateOf<SurfaceHolder?>(null) }
    var previewRatio by remember { mutableFloatStateOf(if (isLandscape) 16f / 9f else 9f / 16f) }

    var savedVideos by remember { mutableStateOf<List<StageVideoItem>>(emptyList()) }
    var latestThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var showLibraryDrawer by remember { mutableStateOf(false) }
    var activePlayerVideo by remember { mutableStateOf<StageVideoItem?>(null) }
    var isMiniPlayerFullscreen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<StageVideoItem?>(null) }
    var renameInputText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<StageVideoItem?>(null) }

    // Desliga a câmera enquanto a Biblioteca/Player estiver aberta e religa ao fechar
    LaunchedEffect(showLibraryDrawer) {
        if (showLibraryDrawer) {
            if (!isRecording) {
                videoController.pauseForBackground()
            }
        } else {
            if (!isRecording && activeHolder != null) {
                videoController.resumeFromBackground(activeHolder)
            }
        }
    }

    fun getCurrentDisplayRotation(): Int {
        val activity = context.findActivity() ?: return Surface.ROTATION_0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
    }

    fun updatePreviewAspectRatio(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val longSide = maxOf(w, h).toFloat()
        val shortSide = minOf(w, h).toFloat()
        previewRatio = if (isLandscape) (longSide / shortSide) else (shortSide / longSide)
    }

    LaunchedEffect(isLandscape) {
        val sz = videoController.getActivePreviewSize()
        updatePreviewAspectRatio(sz.width, sz.height)
    }

    LaunchedEffect(Unit) {
        val list = StageVideoLibraryHelper.listSavedVideos(context)
        savedVideos = list
        list.firstOrNull()?.let { first ->
            latestThumb = StageVideoLibraryHelper.extractVideoThumbnail(context, first)
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            runCatching {
                liveInputDb = NativeAudioBridge.getInputLevelDb()
            }
            delay(80L)
        }
    }

    DisposableEffect(lifecycleOwner, videoController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    val hadAutoPlayback = isRecording && autoPlaybackRequestedForRec
                    countdownRemaining = 0
                    pendingAutoStartPlayback = false
                    autoPlaybackRequestedForRec = false
                    videoController.cancelFlashPulse()
                    if (isRecording) {
                        isRecording = false
                        isTouchLockedDuringRec = false
                        onVideoRecordingStateChanged(false)
                        elapsedSec = 0
                        if (hadAutoPlayback) {
                            latestOnStopClickAndVs()
                        }
                    }
                    videoController.pauseForBackground()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!isRecording && !showLibraryDrawer && activeHolder != null) {
                        videoController.resumeFromBackground(activeHolder)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        // V7.5: Vídeo tem °C, VU com CLIP e mic próprios — só a barra inferior; tela acesa com a aba aberta
        VideoFocus.enter(lifecycleOwner)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            VideoFocus.leave(lifecycleOwner)
        }
    }

    DisposableEffect(videoController) {
        videoController.onPreviewSizeConfigured = { w, h, _, _ ->
            updatePreviewAspectRatio(w, h)
        }
        videoController.onError = { msg ->
            // Erro da câmera/gravação: nenhum VS/Click pendente pode disparar depois.
            pendingAutoStartPlayback = false
            canWatchLatestBanner = false
            statusBanner = msg
            onStatusMessage(msg)
        }
        videoController.onInfoMessage = { msg ->
            canWatchLatestBanner = false
            statusBanner = msg
        }
        videoController.onFirstVideoFrameReady = {
            if (pendingAutoStartPlayback) {
                pendingAutoStartPlayback = false
                // Primeiro quadro útil: repassa (includeVs, includeClick) na ordem da assinatura.
                latestOnStartClickAndVs(recSnapshotIncludeVs, recSnapshotIncludeClick)
            }
        }
        videoController.onStopClickAndVs = {
            latestOnStopClickAndVs()
        }
        onDispose {
            val hadAutoPlayback = (isRecording || videoController.isRecording()) && autoPlaybackRequestedForRec
            countdownRemaining = 0
            pendingAutoStartPlayback = false
            autoPlaybackRequestedForRec = false
            videoController.onFirstVideoFrameReady = null
            if (isRecording || videoController.isRecording()) {
                isRecording = false
                onVideoRecordingStateChanged(false)
                if (hadAutoPlayback) {
                    latestOnStopClickAndVs()
                }
            }
            videoController.releaseAll()
        }
    }

    LaunchedEffect(selectedLens, selectedResolution, selectedFps, stabilizationEnabled, activeHolder) {
        val lens = selectedLens ?: return@LaunchedEffect
        val holder = activeHolder ?: return@LaunchedEffect
        if (!isRecording && !showLibraryDrawer) {
            zoomRatio = 1.0f.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
            evStep = 0
            aeAfLocked = false
            torchEnabled = false
            videoController.openCamera(
                lens = lens,
                surfaceHolder = holder,
                desiredWidth = selectedResolution.width,
                desiredHeight = selectedResolution.height,
                fps = selectedFps,
                stabilization = stabilizationEnabled
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "tallyPulse")
    val tallyAlpha by infiniteTransition.animateFloat(
        initialValue = 0.30f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tallyAlpha"
    )

    fun stopCurrentVideoRecording() {
        val shouldStopAutoPlayback = isRecording && autoPlaybackRequestedForRec
        pendingAutoStartPlayback = false
        autoPlaybackRequestedForRec = false
        if (shouldStopAutoPlayback) {
            latestOnStopClickAndVs()
        }
        videoController.stopRecording {
            scope.launch {
                isRecording = false
                isTouchLockedDuringRec = false
                stageDimmerMode = false
                onVideoRecordingStateChanged(false)
                elapsedSec = 0
                val updated = StageVideoLibraryHelper.listSavedVideos(context)
                savedVideos = updated
                updated.firstOrNull()?.let { first ->
                    latestThumb = StageVideoLibraryHelper.extractVideoThumbnail(context, first)
                }
                val okMsg = "Vídeo salvo em Movies/StageReaper!"
                canWatchLatestBanner = updated.isNotEmpty()
                statusBanner = okMsg
                onStatusMessage(okMsg)
            }
        }
    }

    fun executeImmediateStartRecording() {
        if (isAudioOnlyRecording || runCatching { NativeAudioBridge.isRecording() }.getOrDefault(false)) {
            val warn = "Pare a gravação de áudio na aba Gravar antes de gravar vídeo."
            canWatchLatestBanner = false
            statusBanner = warn
            onStatusMessage(warn)
            return
        }
        if (!StageStudioExtensions.hasEnoughStorage(context, 100L * 1024L * 1024L)) {
            val warn = "Espaço insuficiente no celular para gravar vídeo (mínimo 100 MB livres)."
            canWatchLatestBanner = false
            statusBanner = warn
            onStatusMessage(warn)
            return
        }

        if (includeInput) {
            onEnableInput()
        }

        openSubmenu = ActiveVideoSubmenu.NONE
        activePlayerVideo = null
        isMiniPlayerFullscreen = false

        val displayDeg = when (getCurrentDisplayRotation()) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }

        val cfg = VideoRecordingConfig(
            width = selectedResolution.width,
            height = selectedResolution.height,
            fps = selectedFps,
            useHevc = useHevcCodec && hardwareProfile.supportsHevcEncoder,
            includeInput = includeInput,
            includeVs = includeVs,
            includeClick = includeClick,
            stereo = stereoAudio,
            saveSeparateWav = saveSeparateWav,
            stabilizationEnabled = stabilizationEnabled,
            useSongTitle = useSongTitleInFilename,
            songTitle = activeSongTitle,
            segmentEvery15Min = segmentEvery15Min,
            audioGainDb = videoAudioGainDb
        )

        statusBanner = null
        canWatchLatestBanner = false
        recSnapshotIncludeVs = includeVs
        recSnapshotIncludeClick = includeClick
        autoPlaybackRequestedForRec = autoStartPlaybackOnRec && (includeVs || includeClick)
        pendingAutoStartPlayback = autoPlaybackRequestedForRec
        val started = videoController.startRecording(
            config = cfg,
            displayRotationDegrees = displayDeg,
            onElapsedSec = { sec -> elapsedSec = sec }
        )
        if (started) {
            isRecording = true
            onVideoRecordingStateChanged(true)
        } else {
            pendingAutoStartPlayback = false
            autoPlaybackRequestedForRec = false
            if (statusBanner == null) {
                val errMsg = "Não foi possível iniciar a câmera para gravação."
                statusBanner = errMsg
                onStatusMessage(errMsg)
            }
        }
    }

    // Contagem regressiva antes de iniciar REC + pulso de flash a cada segundo
    LaunchedEffect(countdownRemaining) {
        if (countdownRemaining > 0) {
            videoController.triggerFlashPulse(durationMs = 110L)
            delay(1000L)
            if (countdownRemaining > 1) {
                countdownRemaining -= 1
            } else {
                countdownRemaining = 0
                executeImmediateStartRecording()
            }
        }
    }

    // Auto-Stop no tempo configurado + pulso de flash nos últimos 5 segundos
    LaunchedEffect(isRecording, elapsedSec, autoStopMinutes) {
        if (isRecording && autoStopMinutes > 0) {
            val totalTargetSec = autoStopMinutes * 60
            val remaining = totalTargetSec - elapsedSec
            if (remaining in 1..5) {
                videoController.triggerFlashPulse(durationMs = 110L)
            }
            if (elapsedSec >= totalTargetSec) {
                stopCurrentVideoRecording()
            }
        }
    }

    fun toggleRecordVideo() {
        if (countdownRemaining > 0) {
            countdownRemaining = 0
            videoController.cancelFlashPulse()
            return
        }
        if (isRecording) {
            stopCurrentVideoRecording()
        } else if (countdownSeconds > 0) {
            openSubmenu = ActiveVideoSubmenu.NONE
            countdownRemaining = countdownSeconds
        } else {
            executeImmediateStartRecording()
        }
    }

    fun applyShowPreset() {
        val fhd = selectedLens?.resolutions?.firstOrNull { it.width == 1920 && it.height == 1080 }
            ?: selectedLens?.bestDefaultResolution()
        if (fhd != null) {
            selectedResolution = fhd
            selectedFps = if (fhd.supportedFps.contains(30)) 30 else fhd.supportedFps.firstOrNull() ?: 30
        }
        if (hardwareProfile.supportsHevcEncoder) useHevcCodec = true
        segmentEvery15Min = true
        framingGuide = FramingGuideMode.NONE
        canWatchLatestBanner = false
        statusBanner = "Perfil Show (2h): 1080p • 30fps • HEVC • Blocos 15m"
    }

    fun applyReelsPreset() {
        val fhd = selectedLens?.resolutions?.firstOrNull { it.width == 1920 && it.height == 1080 }
            ?: selectedLens?.bestDefaultResolution()
        if (fhd != null) {
            selectedResolution = fhd
            selectedFps = if (fhd.supportedFps.contains(60)) 60 else fhd.supportedFps.firstOrNull() ?: 30
        }
        framingGuide = FramingGuideMode.REELS_9_16
        useSongTitleInFilename = true
        canWatchLatestBanner = false
        statusBanner = "Perfil Reels: 1080p • 60fps • Guia 9:16"
    }

    val currentLensObj = selectedLens
    val activeCodecLabel = if (useHevcCodec && hardwareProfile.supportsHevcEncoder) "HEVC" else "H.264"
    val estimatedRateMbPerMin = remember(selectedResolution, selectedFps, useHevcCodec, hardwareProfile.supportsHevcEncoder, stereoAudio, saveSeparateWav) {
        estimateMbPerMinute(
            width = selectedResolution.width,
            height = selectedResolution.height,
            fps = selectedFps,
            useHevc = useHevcCodec && hardwareProfile.supportsHevcEncoder,
            stereo = stereoAudio,
            saveSeparateWav = saveSeparateWav
        )
    }
    val remainingStorageMinutes = remember(freeStorageBytes, estimatedRateMbPerMin) {
        val freeMb = freeStorageBytes / (1024f * 1024f)
        if (estimatedRateMbPerMin > 0.1f) (freeMb / estimatedRateMbPerMin).toInt().coerceAtLeast(0) else 0
    }

    val timerBadgeSummary = remember(countdownSeconds, autoStopMinutes) {
        val parts = mutableListOf<String>()
        if (countdownSeconds > 0) parts.add("${countdownSeconds}s")
        if (autoStopMinutes > 0) parts.add("${autoStopMinutes}m")
        if (parts.isEmpty()) "Timers" else parts.joinToString("/")
    }

    val isAudioClipping = liveInputDb >= -0.8f

    // ------------------------------------------------------------------------
    // ETAPA 5 (UI): blocos do HUD reaproveitados em retrato e paisagem.
    // Só a disposição muda; estado, callbacks e regras de gravação/sincronia são os mesmos.
    // ------------------------------------------------------------------------
    val vuNorm = ((liveInputDb + 60f) / 60f).coerceIn(0f, 1f)
    val estMb = ((elapsedSec / 60f) * estimatedRateMbPerMin).roundToInt()
    val hudVisible = !hideHud && !stageDimmerMode && !isTouchLockedDuringRec && !showLibraryDrawer
    val lowStorageWarning = remainingStorageMinutes in 1..30
    val bezelNote: String? = when {
        lowStorageWarning -> "Espaço baixo: ${remainingStorageMinutes}m"
        useSongTitleInFilename && !activeSongTitle.isNullOrBlank() -> activeSongTitle
        else -> null
    }

    fun toggleSubmenu(target: ActiveVideoSubmenu) {
        openSubmenu = if (openSubmenu == target) ActiveVideoSubmenu.NONE else target
    }

    val videoFormatToggle: @Composable () -> Unit = {
        SubmenuTogglePill(
            label = if (isLandscape) {
                "${selectedResolution.shortBadge}•${selectedFps}p•$activeCodecLabel"
            } else {
                "${selectedResolution.shortBadge}•${selectedFps}p"
            },
            closeLabel = "Fechar Vídeo",
            open = openSubmenu == ActiveVideoSubmenu.VIDEO,
            enabled = !isRecording,
            onClick = { toggleSubmenu(ActiveVideoSubmenu.VIDEO) }
        )
    }

    val hideHudButton: @Composable () -> Unit = {
        HudIconPill(
            active = false,
            activeColor = VidCyan,
            onClick = { hideHud = true }
        ) {
            Icon(
                imageVector = Icons.Default.VisibilityOff,
                contentDescription = "Limpar HUD",
                tint = VidTextPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
    }

    // v6.0: Gaveta Compacta de Ferramentas de Palco — 3 botões-ícone de 34 dp com badge luminoso,
    // numa linha discreta logo abaixo do VU (retrato e paisagem). Substitui os 3 balões grandes
    // (IN/VS/CLK SYNC, Palco & Visual, Timers) que ficavam empilhados em cima do zoom e do REC.
    val syncArmed = autoStartPlaybackOnRec && (includeVs || includeClick)
    val stageVisualActive = framingGuide != FramingGuideMode.NONE || horizonLevelEnabled ||
        torchEnabled || aeAfLocked || tallyStyleMode != 0
    val timersActive = countdownSeconds > 0 || autoStopMinutes > 0
    val stageToolsDrawer: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StageToolIconButton(
                open = openSubmenu == ActiveVideoSubmenu.AUDIO,
                badgeColor = if (syncArmed) VidGreen else null,
                description = "Áudio e Sincronia (IN • VS • CLK)",
                onClick = { toggleSubmenu(ActiveVideoSubmenu.AUDIO) }
            ) {
                SyncDotsBadge(includeInput, includeVs, includeClick)
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = VidTextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
            StageToolIconButton(
                open = openSubmenu == ActiveVideoSubmenu.STAGE,
                badgeColor = if (stageVisualActive) VidCyan else null,
                description = "Palco & Visual",
                onClick = { toggleSubmenu(ActiveVideoSubmenu.STAGE) }
            ) {
                Icon(
                    imageVector = Icons.Default.Theaters,
                    contentDescription = null,
                    tint = VidTextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
            StageToolIconButton(
                open = openSubmenu == ActiveVideoSubmenu.TIMERS,
                badgeColor = if (timersActive) VidAmber else null,
                description = "Timers ($timerBadgeSummary)",
                enabled = !isRecording,
                onClick = { toggleSubmenu(ActiveVideoSubmenu.TIMERS) }
            ) {
                Icon(
                    imageVector = Icons.Default.Timer,
                    contentDescription = null,
                    tint = if (isRecording) VidTextSecondary.copy(alpha = 0.5f) else VidTextPrimary,
                    modifier = Modifier.size(16.dp)
                )
                if (timersActive) {
                    Text(
                        text = timerBadgeSummary,
                        color = VidAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (isRecording) {
                StageToolIconButton(
                    open = false,
                    badgeColor = null,
                    description = "Marcar Corte",
                    onClick = { videoController.addHighlightMarker(elapsedSec) }
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        tint = VidCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }

    val submenuPanels: @Composable () -> Unit = {
        RenderActiveSubmenus(
            openSubmenu = openSubmenu,
            isRecording = isRecording,
            currentLensObj = currentLensObj,
            allLenses = hardwareProfile.lenses,
            selectedResolution = selectedResolution,
            selectedFps = selectedFps,
            activeCodecLabel = activeCodecLabel,
            supportsHevc = hardwareProfile.supportsHevcEncoder,
            useHevcCodec = useHevcCodec,
            stabilizationEnabled = stabilizationEnabled,
            onCycleResolution = {
                val list = currentLensObj?.resolutions.orEmpty()
                if (list.isNotEmpty()) {
                    val idx = list.indexOfFirst { it.shortBadge == selectedResolution.shortBadge }
                    selectedResolution = list[(idx + 1) % list.size]
                }
            },
            onCycleFps = {
                val fpsOpts = selectedResolution.supportedFps
                if (fpsOpts.isNotEmpty()) {
                    val idx = fpsOpts.indexOf(selectedFps)
                    selectedFps = fpsOpts[(idx + 1) % fpsOpts.size]
                }
            },
            onToggleHevc = { useHevcCodec = !useHevcCodec },
            onToggleOis = { stabilizationEnabled = !stabilizationEnabled },
            onSelectLens = { selectedLens = it },
            onApplyShowPreset = { applyShowPreset() },
            onApplyReelsPreset = { applyReelsPreset() },
            includeInput = includeInput,
            includeVs = includeVs,
            includeClick = includeClick,
            stereoAudio = stereoAudio,
            saveSeparateWav = saveSeparateWav,
            autoStartPlaybackOnRec = autoStartPlaybackOnRec,
            videoAudioGainDb = videoAudioGainDb,
            onToggleInput = {
                if (!includeInput || includeVs || includeClick) includeInput = !includeInput
            },
            onToggleVs = {
                if (!includeVs || includeInput || includeClick) includeVs = !includeVs
            },
            onToggleClick = {
                if (!includeClick || includeInput || includeVs) includeClick = !includeClick
            },
            onToggleStereo = { stereoAudio = !stereoAudio },
            onToggleSaveWav = { saveSeparateWav = !saveSeparateWav },
            onToggleAutoStartPlayback = { autoStartPlaybackOnRec = !autoStartPlaybackOnRec },
            onCycleAudioGain = {
                videoAudioGainDb = when (videoAudioGainDb) {
                    0 -> 6
                    6 -> 12
                    else -> 0
                }
            },
            recLatencyTrimMs = recLatencyTrimMs,
            measuredRoundTripMs = measuredRoundTripMs,
            onCycleRecLatencyTrim = { recLatencyTrimMs = StageVideoPrefs.nextRecLatencyTrimMs(recLatencyTrimMs) },
            tallyStyleMode = tallyStyleMode,
            onCycleTallyStyle = { tallyStyleMode = (tallyStyleMode + 1) % 3 },
            aeAfLocked = aeAfLocked,
            evStep = evStep,
            showEvSlider = showEvSlider,
            framingGuide = framingGuide,
            torchEnabled = torchEnabled,
            horizonLevelEnabled = horizonLevelEnabled,
            useSongTitleInFilename = useSongTitleInFilename,
            segmentEvery15Min = segmentEvery15Min,
            onToggleAeAfLock = {
                aeAfLocked = !aeAfLocked
                videoController.setAeAfLocked(aeAfLocked)
            },
            onToggleEvSlider = { showEvSlider = !showEvSlider },
            onCycleGuide = {
                val next = (framingGuide.ordinal + 1) % FramingGuideMode.entries.size
                framingGuide = FramingGuideMode.entries[next]
            },
            onToggleTorch = {
                torchEnabled = !torchEnabled
                videoController.setTorchEnabled(torchEnabled)
            },
            onToggleHorizon = { horizonLevelEnabled = !horizonLevelEnabled },
            onToggleSongTitle = { useSongTitleInFilename = !useSongTitleInFilename },
            onToggleSegment15m = { segmentEvery15Min = !segmentEvery15Min },
            onActivateStageDimmer = {
                openSubmenu = ActiveVideoSubmenu.NONE
                stageDimmerMode = true
            },
            countdownSeconds = countdownSeconds,
            autoStopMinutes = autoStopMinutes,
            onSelectCountdown = { countdownSeconds = it },
            onSelectAutoStop = { autoStopMinutes = it }
        )

        EvSliderPanel(
            visible = showEvSlider && currentLensObj != null,
            lens = currentLensObj,
            evStep = evStep,
            onChangeEv = {
                evStep = it
                videoController.setEvStep(it)
            }
        )

        StatusBannerPanel(
            message = statusBanner,
            showWatchAction = canWatchLatestBanner && savedVideos.isNotEmpty(),
            onWatchLatest = {
                savedVideos.firstOrNull()?.let { latest ->
                    activePlayerVideo = latest
                    showLibraryDrawer = true
                }
                statusBanner = null
                canWatchLatestBanner = false
            },
            onDismiss = {
                statusBanner = null
                canWatchLatestBanner = false
            }
        )
    }

    val zoomPill: @Composable () -> Unit = {
        if (currentLensObj != null) {
            ZoomStopsPill(
                lens = currentLensObj,
                zoomRatio = zoomRatio,
                onSelectZoom = { stop ->
                    zoomRatio = stop
                    videoController.setZoomRatio(stop)
                }
            )
        }
    }

    // Travar Tela fica no topo; só trava durante a gravação (fora dela apenas avisa).
    val lockScreenButton: @Composable () -> Unit = {
        HudIconPill(
            active = isRecording,
            activeColor = VidAmber,
            onClick = {
                if (isRecording) {
                    isTouchLockedDuringRec = true
                } else {
                    canWatchLatestBanner = false
                    statusBanner = "Travar Tela fica disponível durante a gravação."
                }
            }
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "Travar Tela",
                tint = if (isRecording) VidAmber else VidTextSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
    }

    val transportControls: @Composable () -> Unit = {
        LibraryThumbButton(
            latestThumb = latestThumb,
            count = savedVideos.size,
            onClick = {
                scope.launch {
                    savedVideos = StageVideoLibraryHelper.listSavedVideos(context)
                }
                showLibraryDrawer = true
            }
        )

        ShutterRecordButton(
            isRecording = isRecording,
            onClick = { toggleRecordVideo() }
        )

        SwitchCameraButton(
            isRecording = isRecording,
            onSwitchCamera = {
                val isCurrentlyFront = currentLensObj?.isFront == true
                val nextLens = if (isCurrentlyFront) {
                    hardwareProfile.defaultBackLens()
                } else {
                    hardwareProfile.defaultFrontLens()
                }
                if (nextLens != null) {
                    selectedLens = nextLens
                }
            }
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // v7.2.3: classe da janela (a câmera segue a orientação física; o arranjo da tela segue a largura útil)
        val sideBySide = StageLayout.videoSideBySide(LocalStageWindow.current) && maxWidth >= STUDIO_SIDE_BY_SIDE_MIN_WIDTH
        val geo = computePreviewGeometry(maxWidth, maxHeight, sideBySide, previewRatio)
        // Altura total capturada aqui: dentro das Columns o receptor implícito do BoxWithConstraints não é acessível
        val popoverMaxHeight = (maxHeight - PORTRAIT_BOTTOM_RESERVED).coerceAtLeast(120.dp)

        // 1. PREVIEW EDGE-TO-EDGE (estilo câmera nativa): ocupa toda a largura em pé e toda a altura
        // útil deitado, em modo "preencher" (corte central só na visualização; o arquivo grava o quadro
        // inteiro). Fica sempre no mesmo ponto da árvore: girar só reposiciona, sem recriar a SurfaceView.
        Box(
            modifier = Modifier
                .size(width = geo.viewportWidth, height = geo.viewportHeight)
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            if (currentLensObj != null) {
                Box(
                    modifier = Modifier
                        .requiredSize(width = geo.contentWidth, height = geo.contentHeight)
                        .onSizeChanged { viewfinderBoxSize = it }
                        .pointerInput(currentLensObj.cameraId, showLibraryDrawer) {
                            if (showLibraryDrawer) return@pointerInput
                            detectTransformGestures { _, _, zoomChange, _ ->
                                if (zoomChange != 1f) {
                                    val nextZoom = (zoomRatio * zoomChange)
                                        .coerceIn(currentLensObj.minZoomRatio, currentLensObj.maxZoomRatio)
                                    zoomRatio = nextZoom
                                    videoController.setZoomRatio(nextZoom)
                                }
                            }
                        }
                        .pointerInput(currentLensObj.cameraId, showLibraryDrawer) {
                            if (showLibraryDrawer) return@pointerInput
                            detectTapGestures { tapOffset ->
                                // 1 toque fora de um popover aberto só fecha o popover (não foca)
                                if (openSubmenu != ActiveVideoSubmenu.NONE) {
                                    openSubmenu = ActiveVideoSubmenu.NONE
                                    return@detectTapGestures
                                }
                                if (viewfinderBoxSize.width > 0 && viewfinderBoxSize.height > 0) {
                                    val nx = tapOffset.x / viewfinderBoxSize.width.toFloat()
                                    val ny = tapOffset.y / viewfinderBoxSize.height.toFloat()
                                    if (videoController.triggerTapToFocus(nx, ny, lockAfterFocus = false)) {
                                        focusTapOffset = tapOffset
                                    }
                                }
                            }
                        }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(h: SurfaceHolder) {
                                        activeHolder = h
                                    }

                                    override fun surfaceChanged(
                                        h: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int
                                    ) {
                                        activeHolder = h
                                    }

                                    override fun surfaceDestroyed(h: SurfaceHolder) {
                                        if (activeHolder == h) {
                                            activeHolder = null
                                        }
                                        videoController.onSurfaceDestroyed(h)
                                    }
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Retículo circular de foco/exposição (pulsa ao tocar na cena)
                    focusTapOffset?.let { pt ->
                        LaunchedEffect(pt) {
                            delay(1500L)
                            focusTapOffset = null
                        }
                        FocusReticle(center = pt)
                    }
                }
            }

            // Guias de enquadramento e nível de horizonte (0°) sobre a área visível
            if (framingGuide != FramingGuideMode.NONE || horizonLevelEnabled) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val guideColor = Color.White.copy(alpha = 0.34f)
                    when (framingGuide) {
                        FramingGuideMode.THIRDS -> {
                            val w3 = size.width / 3f
                            val h3 = size.height / 3f
                            drawLine(guideColor, Offset(w3, 0f), Offset(w3, size.height), strokeWidth = 1.5f)
                            drawLine(guideColor, Offset(w3 * 2f, 0f), Offset(w3 * 2f, size.height), strokeWidth = 1.5f)
                            drawLine(guideColor, Offset(0f, h3), Offset(size.width, h3), strokeWidth = 1.5f)
                            drawLine(guideColor, Offset(0f, h3 * 2f), Offset(size.width, h3 * 2f), strokeWidth = 1.5f)
                        }
                        FramingGuideMode.REELS_9_16 -> {
                            val targetW = (size.height * (9f / 16f)).coerceAtMost(size.width * 0.92f)
                            val left = (size.width - targetW) / 2f
                            drawRect(
                                color = VidCyan.copy(alpha = 0.55f),
                                topLeft = Offset(left, 16f),
                                size = Size(targetW, size.height - 32f),
                                style = Stroke(width = 2.5f)
                            )
                        }
                        FramingGuideMode.NONE -> Unit
                    }

                    if (horizonLevelEnabled) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val isLevel = abs(horizonRollDeg) <= 1.5f
                        val levelColor = if (isLevel) VidGreen else Color.White.copy(alpha = 0.65f)
                        val span = 56.dp.toPx()

                        drawLine(
                            color = Color.White.copy(alpha = 0.35f),
                            start = Offset(cx - span - 14.dp.toPx(), cy),
                            end = Offset(cx - span, cy),
                            strokeWidth = 2f
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.35f),
                            start = Offset(cx + span, cy),
                            end = Offset(cx + span + 14.dp.toPx(), cy),
                            strokeWidth = 2f
                        )

                        rotate(degrees = -horizonRollDeg, pivot = Offset(cx, cy)) {
                            drawLine(
                                color = levelColor,
                                start = Offset(cx - span, cy),
                                end = Offset(cx + span, cy),
                                strokeWidth = if (isLevel) 3.5f else 2f
                            )
                        }
                    }
                }
            }

            // Borda REC / Cantos REC / aviso de clip desenhados na borda da imagem
            if (!showLibraryDrawer) {
                StudioTallyOverlay(
                    isRecording = isRecording,
                    tallyStyleMode = tallyStyleMode,
                    isClipping = isAudioClipping,
                    tallyAlpha = tallyAlpha,
                    idleCorners = geo.sideBySide
                )
            }

            // Deitado: pílula de zoom flutuando sobre a base da imagem (como na câmera nativa)
            if (hudVisible && geo.sideBySide) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ) {
                    zoomPill()
                }
            }
        }

        // 2. OVERLAY DE CONTAGEM REGRESSIVA (3-2-1)
        if (countdownRemaining > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable {
                        countdownRemaining = 0
                        videoController.cancelFlashPulse()
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$countdownRemaining",
                        color = VidCyan,
                        fontSize = 84.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "Toque para cancelar",
                        color = VidTextPrimary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // 3. MODO TELA PALCO (Economia de bateria e temperatura)
        if (stageDimmerMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isRecording) "GRAVANDO EM MODO PALCO" else "TELA PALCO ATIVA",
                        color = if (isRecording) VidRed else VidTextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = formatVideoTimer(elapsedSec),
                        color = VidTextPrimary,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    if (thermalReading.isValid) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = String.format(Locale.US, "Aparelho: %.0f°C", thermalReading.tempCelsius),
                            color = when (thermalReading.severity) {
                                ThermalSeverity.CRITICAL -> VidRed
                                ThermalSeverity.WARM -> VidAmber
                                ThermalSeverity.NORMAL -> VidTextSecondary
                            },
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = { stageDimmerMode = false },
                        border = BorderStroke(1.dp, VidCyan)
                    ) {
                        Text("Restaurar Visor", color = VidCyan)
                    }
                }
            }
        }

        // 4. TRAVA ANTI-ESBARRÃO DURANTE GRAVAÇÃO
        if (isRecording && isTouchLockedDuringRec && !stageDimmerMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
                    .padding(16.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    color = VidCardDark,
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, VidAmber),
                    modifier = Modifier.clickable { isTouchLockedDuringRec = false }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Destravar",
                            tint = VidAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Tela Travada (${formatVideoTimer(elapsedSec)}) • Toque para destravar",
                            color = VidTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 5. HUD ESTILO CÂMERA NATIVA
        //    Em pé: topo em 1 linha + VU fino + gaveta compacta de Palco (popovers descem dali);
        //    base limpa em 2 linhas (zoom • Galeria/REC/Câmera).
        //    Deitado: 2 colunas completas — imagem à esquerda; painel rolável + trilho fixo do REC à direita.
        if (hudVisible) {
            if (geo.sideBySide) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = geo.viewportWidth)
                        .width(geo.panelWidth)
                        .fillMaxHeight()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF0E161D), Color(0xFF080C10))
                            )
                        )
                        .drawBehind {
                            drawLine(
                                color = VidSubmenuBorder,
                                start = Offset(0f, 0f),
                                end = Offset(0f, size.height),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        videoFormatToggle()
                        TimerStatusPill(
                            isRecording = isRecording,
                            elapsedSec = elapsedSec,
                            autoStopMinutes = autoStopMinutes,
                            estMb = estMb
                        )
                        ThermalPill(
                            reading = thermalReading,
                            pulseAlpha = tallyAlpha
                        )
                        lockScreenButton()
                        hideHudButton()
                    }

                    ThinVuMeter(
                        vuNorm = vuNorm,
                        liveInputDb = liveInputDb,
                        isClipping = isAudioClipping,
                        note = bezelNote,
                        noteIsWarning = lowStorageWarning
                    )

                    // Gaveta compacta de Palco (1 linha) logo abaixo do VU; popovers descem abaixo dela.
                    stageToolsDrawer()

                    StagePopoverHost(scrollable = false) { submenuPanels() }
                }

                // Trilho fixo: Galeria • REC • Trocar Câmera sempre visíveis
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(geo.railWidth)
                        .fillMaxHeight()
                        .background(Color(0xFF05080B))
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    transportControls()
                }
            } else {
                // Topo: 1 linha + VU fino
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        videoFormatToggle()
                        TimerStatusPill(
                            isRecording = isRecording,
                            elapsedSec = elapsedSec,
                            autoStopMinutes = autoStopMinutes,
                            estMb = estMb
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            ThermalPill(
                                reading = thermalReading,
                                pulseAlpha = tallyAlpha
                            )
                            lockScreenButton()
                            hideHudButton()
                        }
                    }
                    ThinVuMeter(
                        vuNorm = vuNorm,
                        liveInputDb = liveInputDb,
                        isClipping = isAudioClipping,
                        note = bezelNote,
                        noteIsWarning = lowStorageWarning
                    )

                    // Gaveta compacta de Palco: 1 linha discreta de ícones de 34 dp
                    stageToolsDrawer()

                    // Popovers descem daqui com altura limitada: nunca alcançam o zoom nem o REC
                    StagePopoverHost(
                        modifier = Modifier.heightIn(max = popoverMaxHeight)
                    ) {
                        submenuPanels()
                    }
                }

                // Base limpa: só a pílula de zoom e a linha Galeria • REC • Câmera
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                        .padding(start = 10.dp, end = 10.dp, top = 20.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Linha 1: zoom compacto (sempre em linha única, sozinho acima do REC)
                    zoomPill()

                    // Linha 2: Galeria • REC • Trocar Câmera
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        transportControls()
                    }
                }
            }
        }

        if (hideHud && !stageDimmerMode && !showLibraryDrawer) {
            Surface(
                color = VidHudPill,
                shape = CircleShape,
                border = BorderStroke(1.dp, VidBorder),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .clickable { hideHud = false }
            ) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = "Mostrar HUD",
                    tint = VidCyan,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(18.dp)
                )
            }
        }

        if (showLibraryDrawer) {
            VideoLibraryAndMiniPlayerOverlay(
                videos = savedVideos,
                activePlayerVideo = activePlayerVideo,
                isFullscreen = isMiniPlayerFullscreen,
                isLandscape = isLandscape,
                onSelectVideo = { item -> activePlayerVideo = item },
                onToggleFullscreen = { isMiniPlayerFullscreen = !isMiniPlayerFullscreen },
                onClosePlayer = {
                    activePlayerVideo = null
                    isMiniPlayerFullscreen = false
                },
                onShareVideo = { item -> StageVideoLibraryHelper.shareVideo(context, item) },
                onRequestRename = { item ->
                    renameTarget = item
                    renameInputText = item.displayName
                },
                onRequestDelete = { item ->
                    deleteTarget = item
                },
                onDismissDrawer = {
                    activePlayerVideo = null
                    isMiniPlayerFullscreen = false
                    showLibraryDrawer = false
                }
            )
        }

        renameTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                containerColor = Color(0xFF131B24),
                title = { Text("Renomear Vídeo", color = VidTextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = renameInputText,
                        onValueChange = { renameInputText = it },
                        singleLine = true,
                        label = { Text("Nome do arquivo") }
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (StageVideoLibraryHelper.renameVideo(context, target, renameInputText)) {
                                scope.launch {
                                    savedVideos = StageVideoLibraryHelper.listSavedVideos(context)
                                }
                            }
                            renameTarget = null
                        }
                    ) {
                        Text("Salvar", color = VidCyan, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { renameTarget = null }) {
                        Text("Cancelar", color = VidTextSecondary)
                    }
                }
            )
        }

        deleteTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                containerColor = Color(0xFF131B24),
                title = { Text("Excluir Vídeo?", color = VidTextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = "Deseja apagar \"${target.displayName}\" permanentemente da galeria?",
                        color = VidTextSecondary,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (activePlayerVideo?.uri == target.uri) {
                                activePlayerVideo = null
                                isMiniPlayerFullscreen = false
                            }
                            if (StageVideoLibraryHelper.deleteVideo(context, target)) {
                                scope.launch {
                                    savedVideos = StageVideoLibraryHelper.listSavedVideos(context)
                                    latestThumb = savedVideos.firstOrNull()?.let {
                                        StageVideoLibraryHelper.extractVideoThumbnail(context, it)
                                    }
                                }
                            }
                            deleteTarget = null
                        }
                    ) {
                        Text("Excluir", color = VidRed, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteTarget = null }) {
                        Text("Cancelar", color = VidTextSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun ThermalPill(
    reading: DeviceThermalReading,
    pulseAlpha: Float
) {
    if (!reading.isValid) return
    val bgColor = when (reading.severity) {
        ThermalSeverity.CRITICAL -> VidRed.copy(alpha = 0.25f + 0.55f * pulseAlpha)
        ThermalSeverity.WARM -> VidAmber.copy(alpha = 0.22f)
        ThermalSeverity.NORMAL -> VidHudPill
    }
    val borderColor = when (reading.severity) {
        ThermalSeverity.CRITICAL -> VidRed
        ThermalSeverity.WARM -> VidAmber
        ThermalSeverity.NORMAL -> VidBorder
    }
    val textColor = when (reading.severity) {
        ThermalSeverity.CRITICAL -> Color.White
        ThermalSeverity.WARM -> VidAmber
        ThermalSeverity.NORMAL -> VidTextSecondary
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Thermostat,
            contentDescription = "Temperatura",
            tint = textColor,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = String.format(Locale.US, "%.0f°C", reading.tempCelsius),
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun TimerStatusPill(
    isRecording: Boolean,
    elapsedSec: Int,
    autoStopMinutes: Int,
    estMb: Int
) {
    val timeText = if (isRecording && autoStopMinutes > 0) {
        val rem = (autoStopMinutes * 60 - elapsedSec).coerceAtLeast(0)
        "-${formatVideoTimer(rem)}"
    } else if (isRecording && estMb > 0) {
        "${formatVideoTimer(elapsedSec)} • ~${estMb}MB"
    } else {
        formatVideoTimer(elapsedSec)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isRecording) VidRed.copy(alpha = 0.88f) else VidHudPill)
            .border(1.dp, if (isRecording) VidRed else VidBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (isRecording) Color.White else VidTextSecondary)
        )
        Text(
            text = timeText,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderActiveSubmenus(
    openSubmenu: ActiveVideoSubmenu,
    isRecording: Boolean,
    currentLensObj: CameraLensDescriptor?,
    allLenses: List<CameraLensDescriptor>,
    selectedResolution: VideoResolutionOption,
    selectedFps: Int,
    activeCodecLabel: String,
    supportsHevc: Boolean,
    useHevcCodec: Boolean,
    stabilizationEnabled: Boolean,
    onCycleResolution: () -> Unit,
    onCycleFps: () -> Unit,
    onToggleHevc: () -> Unit,
    onToggleOis: () -> Unit,
    onSelectLens: (CameraLensDescriptor) -> Unit,
    onApplyShowPreset: () -> Unit,
    onApplyReelsPreset: () -> Unit,
    includeInput: Boolean,
    includeVs: Boolean,
    includeClick: Boolean,
    stereoAudio: Boolean,
    saveSeparateWav: Boolean,
    autoStartPlaybackOnRec: Boolean,
    videoAudioGainDb: Int,
    onToggleInput: () -> Unit,
    onToggleVs: () -> Unit,
    onToggleClick: () -> Unit,
    onToggleStereo: () -> Unit,
    onToggleSaveWav: () -> Unit,
    onToggleAutoStartPlayback: () -> Unit,
    onCycleAudioGain: () -> Unit,
    recLatencyTrimMs: Int = 0,
    measuredRoundTripMs: Float = -1f,
    onCycleRecLatencyTrim: () -> Unit = {},
    tallyStyleMode: Int,
    onCycleTallyStyle: () -> Unit,
    aeAfLocked: Boolean,
    evStep: Int,
    showEvSlider: Boolean,
    framingGuide: FramingGuideMode,
    torchEnabled: Boolean,
    horizonLevelEnabled: Boolean,
    useSongTitleInFilename: Boolean,
    segmentEvery15Min: Boolean,
    onToggleAeAfLock: () -> Unit,
    onToggleEvSlider: () -> Unit,
    onCycleGuide: () -> Unit,
    onToggleTorch: () -> Unit,
    onToggleHorizon: () -> Unit,
    onToggleSongTitle: () -> Unit,
    onToggleSegment15m: () -> Unit,
    onActivateStageDimmer: () -> Unit,
    countdownSeconds: Int,
    autoStopMinutes: Int,
    onSelectCountdown: (Int) -> Unit,
    onSelectAutoStop: (Int) -> Unit
) {
    // SUBMENU 1: VÍDEO & LENTE
    AnimatedVisibility(
        visible = openSubmenu == ActiveVideoSubmenu.VIDEO,
        enter = videoSubmenuEnter,
        exit = videoSubmenuExit
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(VidSubmenuBg)
                .border(1.dp, VidSubmenuBorder, RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HudTextPill(
                    text = selectedResolution.shortBadge,
                    active = true,
                    activeColor = VidCyan,
                    enabled = !isRecording,
                    onClick = onCycleResolution
                )
                HudTextPill(
                    text = "${selectedFps}FPS",
                    active = selectedFps >= 50,
                    activeColor = VidGreen,
                    enabled = !isRecording,
                    onClick = onCycleFps
                )
                if (supportsHevc) {
                    HudTextPill(
                        text = activeCodecLabel,
                        active = useHevcCodec,
                        activeColor = VidGreen,
                        enabled = !isRecording,
                        onClick = onToggleHevc
                    )
                }
                HudTextPill(
                    text = "OIS",
                    active = stabilizationEnabled,
                    activeColor = VidGreen,
                    enabled = !isRecording,
                    onClick = onToggleOis
                )
                HudTextPill(
                    text = "Modo Show (2h)",
                    active = false,
                    activeColor = VidAmber,
                    enabled = !isRecording,
                    onClick = onApplyShowPreset
                )
                HudTextPill(
                    text = "Modo Reels",
                    active = false,
                    activeColor = VidCyan,
                    enabled = !isRecording,
                    onClick = onApplyReelsPreset
                )
            }

            if (allLenses.size > 1) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allLenses.forEach { lens ->
                        val active = lens.cameraId == currentLensObj?.cameraId
                        HudTextPill(
                            text = lens.shortLabel,
                            active = active,
                            activeColor = VidCyan,
                            enabled = !isRecording,
                            onClick = { onSelectLens(lens) }
                        )
                    }
                }
            }
        }
    }

    // SUBMENU 2: ÁUDIO, GANHO E GATILHO DE PLAY
    AnimatedVisibility(
        visible = openSubmenu == ActiveVideoSubmenu.AUDIO,
        enter = videoSubmenuEnter,
        exit = videoSubmenuExit
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(VidSubmenuBg)
                .border(1.dp, VidSubmenuBorder, RoundedCornerShape(10.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HudTextPill(
                text = if (includeInput) "✓ Entrada" else "Entrada",
                active = includeInput,
                activeColor = VidGreen,
                enabled = !isRecording,
                onClick = onToggleInput
            )
            HudTextPill(
                text = if (includeVs) "✓ VS" else "VS",
                active = includeVs,
                activeColor = VidCyan,
                enabled = !isRecording,
                onClick = onToggleVs
            )
            HudTextPill(
                text = if (includeClick) "✓ Click" else "Click",
                active = includeClick,
                activeColor = VidAmber,
                enabled = !isRecording,
                onClick = onToggleClick
            )
            HudTextPill(
                text = if (autoStartPlaybackOnRec) "✓ Tocar VS/Click ao gravar" else "Tocar VS/Click ao gravar",
                active = autoStartPlaybackOnRec,
                activeColor = VidGreen,
                enabled = !isRecording,
                onClick = onToggleAutoStartPlayback
            )
            HudTextPill(
                text = if (videoAudioGainDb == 0) "Ganho: 0 dB" else "Ganho: +${videoAudioGainDb} dB",
                active = videoAudioGainDb > 0,
                activeColor = VidAmber,
                enabled = !isRecording,
                onClick = onCycleAudioGain
            )
            // v7.1 (Frente 3): mesma chave da aba Gravar (Puro = bypass total; Mixado = Mixer + Reverb + Limiter −1 dB)
            run {
                val ctx = LocalContext.current
                var recMode by remember { mutableIntStateOf(StageRecPrefs.load(ctx).mode) }
                HudTextPill(
                    text = if (recMode == StageRecPrefs.MODE_MIXED) "Áudio Mixado" else "Áudio Puro",
                    active = recMode == StageRecPrefs.MODE_MIXED,
                    activeColor = VidAmber,
                    enabled = !isRecording,
                    onClick = {
                        val cur = StageRecPrefs.load(ctx)
                        recMode = if (recMode == StageRecPrefs.MODE_MIXED) StageRecPrefs.MODE_PURE else StageRecPrefs.MODE_MIXED
                        StageRecPrefs.save(ctx, StageRecPrefs.Settings(recMode, cur.reverbMix, cur.roomSize))
                    }
                )
            }
            HudTextPill(
                text = if (stereoAudio) "Estéreo" else "Mono",
                active = stereoAudio,
                activeColor = VidCyan,
                enabled = !isRecording,
                onClick = onToggleStereo
            )
            HudTextPill(
                text = if (saveSeparateWav) "+WAV" else "Só MP4",
                active = saveSeparateWav,
                activeColor = VidGreen,
                enabled = !isRecording,
                onClick = onToggleSaveWav
            )
            // Etapa 4 — latência ida-e-volta medida (fone -> músico -> Joyo/USB) e ajuste fino manual
            val rtLabel = if (measuredRoundTripMs >= 0f) "${measuredRoundTripMs.roundToInt()} ms" else "medindo…"
            val trimLabel = when {
                recLatencyTrimMs > 0 -> " +$recLatencyTrimMs"
                recLatencyTrimMs < 0 -> " $recLatencyTrimMs"
                else -> ""
            }
            HudTextPill(
                // v7.3: "Latência Mic" com o microfone do aparelho; "Latência USB" só com interface USB conectada
                text = avLatencyLabel(rememberInputRoute()) + ": $rtLabel$trimLabel",
                active = recLatencyTrimMs != 0,
                activeColor = VidAmber,
                enabled = !isRecording,
                onClick = onCycleRecLatencyTrim
            )
            // v7.3: sincronia A/V do MP4 por entrada (Mic/USB) e FPS (30/60) — só o arquivo, nunca o monitor
            VideoAvSyncPill(enabled = !isRecording)
        }
    }

    // SUBMENU 3: PALCO & VISUAL (Borda REC, Guias, Horizonte, Luz, Tela Palco)
    AnimatedVisibility(
        visible = openSubmenu == ActiveVideoSubmenu.STAGE,
        enter = videoSubmenuEnter,
        exit = videoSubmenuExit
    ) {
        val tallyLabel = when (tallyStyleMode) {
            0 -> "Borda REC"
            1 -> "Cantos REC"
            else -> "Sem Borda"
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(VidSubmenuBg)
                .border(1.dp, VidSubmenuBorder, RoundedCornerShape(10.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HudTextPill(
                text = tallyLabel,
                active = tallyStyleMode != 2,
                activeColor = VidRed,
                onClick = onCycleTallyStyle
            )
            HudIconPill(
                active = framingGuide != FramingGuideMode.NONE,
                activeColor = VidCyan,
                onClick = onCycleGuide
            ) {
                Icon(
                    imageVector = Icons.Default.GridOn,
                    contentDescription = "Guias",
                    tint = if (framingGuide != FramingGuideMode.NONE) VidCyan else VidTextPrimary,
                    modifier = Modifier.size(15.dp)
                )
            }
            HudTextPill(
                text = "Horizonte",
                active = horizonLevelEnabled,
                activeColor = VidGreen,
                onClick = onToggleHorizon
            )
            HudIconPill(
                active = aeAfLocked,
                activeColor = VidAmber,
                onClick = onToggleAeAfLock
            ) {
                Icon(
                    imageVector = if (aeAfLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = "Travar Luz/Foco",
                    tint = if (aeAfLocked) VidAmber else VidTextPrimary,
                    modifier = Modifier.size(15.dp)
                )
            }
            HudTextPill(
                text = if (evStep == 0) "EV" else String.format(Locale.US, "%+d", evStep),
                active = showEvSlider || evStep != 0,
                activeColor = VidCyan,
                onClick = onToggleEvSlider
            )
            if (currentLensObj?.hasFlash == true && !currentLensObj.isFront) {
                HudIconPill(
                    active = torchEnabled,
                    activeColor = VidAmber,
                    onClick = onToggleTorch
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "Lanterna",
                        tint = if (torchEnabled) VidAmber else VidTextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            HudTextPill(
                text = "Nome Música",
                active = useSongTitleInFilename,
                activeColor = VidCyan,
                enabled = !isRecording,
                onClick = onToggleSongTitle
            )
            HudTextPill(
                text = "Blocos 15m",
                active = segmentEvery15Min,
                activeColor = VidAmber,
                enabled = !isRecording,
                onClick = onToggleSegment15m
            )
            HudTextPill(
                text = "Tela Palco",
                active = false,
                activeColor = VidCyan,
                onClick = onActivateStageDimmer
            )
        }
    }

    // SUBMENU 4: TIMERS (CONTAGEM INÍCIO + AUTO-STOP COM PISCA DE FLASH)
    AnimatedVisibility(
        visible = openSubmenu == ActiveVideoSubmenu.TIMERS,
        enter = videoSubmenuEnter,
        exit = videoSubmenuExit
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(VidSubmenuBg)
                .border(1.dp, VidSubmenuBorder, RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.Timer, contentDescription = null, tint = VidCyan, modifier = Modifier.size(14.dp))
                Text("Início (Flash):", color = VidTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                listOf(0, 3, 5, 10).forEach { sec ->
                    HudTextPill(
                        text = if (sec == 0) "Off" else "${sec}s",
                        active = countdownSeconds == sec,
                        activeColor = VidCyan,
                        enabled = !isRecording,
                        onClick = { onSelectCountdown(sec) }
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Auto-Stop (Flash):", color = VidTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                listOf(0, 1, 3, 5, 15).forEach { mins ->
                    HudTextPill(
                        text = if (mins == 0) "Livre" else "${mins}m",
                        active = autoStopMinutes == mins,
                        activeColor = VidGreen,
                        enabled = !isRecording,
                        onClick = { onSelectAutoStop(mins) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EvSliderPanel(
    visible: Boolean,
    lens: CameraLensDescriptor?,
    evStep: Int,
    onChangeEv: (Int) -> Unit
) {
    AnimatedVisibility(visible = visible && lens != null) {
        lens?.let { l ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(VidSubmenuBg)
                    .border(1.dp, VidSubmenuBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Brilho EV", color = VidTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = evStep.toFloat(),
                    onValueChange = { onChangeEv(it.roundToInt()) },
                    valueRange = l.minEvStep.toFloat()..l.maxEvStep.toFloat(),
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = VidCyan,
                        activeTrackColor = VidCyan
                    )
                )
                Text(
                    text = "Reset",
                    color = VidAmber,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { onChangeEv(0) }
                )
            }
        }
    }
}

@Composable
private fun StatusBannerPanel(
    message: String?,
    showWatchAction: Boolean = false,
    onWatchLatest: () -> Unit = {},
    onDismiss: () -> Unit
) {
    message?.let { msg ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(VidSubmenuBg)
                .border(1.dp, if (showWatchAction) VidGreen else VidAmber, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(msg, color = VidTextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
            if (showWatchAction) {
                Spacer(Modifier.width(6.dp))
                Surface(
                    color = VidCyan,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.clickable { onWatchLatest() }
                ) {
                    Text(
                        text = "Assistir",
                        color = Color.Black,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Fechar",
                tint = VidTextSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onDismiss() }
            )
        }
    }
}

@Composable
private fun ZoomStopsPill(
    lens: CameraLensDescriptor,
    zoomRatio: Float,
    onSelectZoom: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(VidHudPill)
            .border(1.dp, VidBorder, CircleShape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        lens.quickZoomStops.forEach { stop ->
            val isSelected = abs(zoomRatio - stop) < 0.08f
            val label = if (stop == stop.roundToInt().toFloat()) {
                "${stop.roundToInt()}x"
            } else {
                String.format(Locale.US, "%.1fx", stop)
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isSelected) VidCyan else Color.Transparent)
                    .clickable { onSelectZoom(stop) }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isSelected) {
                        String.format(Locale.US, "%.1fx", zoomRatio)
                    } else {
                        label
                    },
                    color = if (isSelected) Color.Black else VidTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun LibraryThumbButton(
    latestThumb: ImageBitmap?,
    count: Int,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(VidHudPill)
            .border(1.5.dp, VidBorder, RoundedCornerShape(12.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (latestThumb != null) {
            Image(
                bitmap = latestThumb,
                contentDescription = "Vídeos Gravados",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.VideoLibrary,
                contentDescription = "Vídeos Gravados",
                tint = VidTextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
        if (count > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "$count",
                    color = VidCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Botão REC com halo pulsante em expansão enquanto grava (feedback visual apenas). */
@Composable
private fun ShutterRecordButton(
    isRecording: Boolean,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 26.dp else 54.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "rec_inner_size"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 6.dp else 27.dp,
        animationSpec = tween(220),
        label = "rec_inner_corner"
    )
    val ringColor by animateColorAsState(
        targetValue = if (isRecording) VidRed else Color.White,
        animationSpec = tween(260),
        label = "rec_ring_color"
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressGlow by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(120),
        label = "rec_press_glow"
    )

    // Anel luminoso: respira em espera; gira (varredura) + halo em expansão durante a gravação.
    val ring = rememberInfiniteTransition(label = "rec_ring")
    val sweepDeg by ring.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rec_ring_sweep"
    )
    val breath by ring.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100),
            repeatMode = RepeatMode.Restart
        ),
        label = "rec_ring_breath"
    )

    Box(
        modifier = Modifier.size(88.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val base = 36.dp.toPx()
            if (isRecording) {
                drawCircle(color = VidRed.copy(alpha = 0.18f), radius = base + 3.dp.toPx())
                drawCircle(
                    color = VidRed.copy(alpha = 0.6f * (1f - breath)),
                    radius = base + breath * 6.dp.toPx(),
                    style = Stroke(width = 3.dp.toPx())
                )
                rotate(degrees = sweepDeg) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(Color.Transparent, VidRed.copy(alpha = 0.95f), Color.Transparent)
                        ),
                        startAngle = 0f,
                        sweepAngle = 300f,
                        useCenter = false,
                        topLeft = Offset(center.x - base - 2.dp.toPx(), center.y - base - 2.dp.toPx()),
                        size = Size((base + 2.dp.toPx()) * 2f, (base + 2.dp.toPx()) * 2f),
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
            } else {
                val idleGlow = 0.10f + 0.10f * kotlin.math.sin(breath * 6.2832f)
                drawCircle(color = Color.White.copy(alpha = idleGlow + 0.25f * pressGlow), radius = base + 4.dp.toPx())
            }
        }
        Box(
            modifier = Modifier
                .size(72.dp)
                .pressScale(interaction, 0.88f)
                .clip(CircleShape)
                .border(4.dp, ringColor, CircleShape)
                .clickable(interactionSource = interaction, indication = null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(RoundedCornerShape(innerCorner))
                    .background(VidRed)
            )
        }
    }
}

@Composable
private fun SwitchCameraButton(
    isRecording: Boolean,
    onSwitchCamera: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(VidHudPill)
            .border(1.5.dp, VidBorder, CircleShape)
            .clickable(enabled = !isRecording) { onSwitchCamera() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Cameraswitch,
            contentDescription = "Alternar Frontal/Traseira",
            tint = if (isRecording) VidTextSecondary else VidTextPrimary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun VideoLibraryAndMiniPlayerOverlay(
    videos: List<StageVideoItem>,
    activePlayerVideo: StageVideoItem?,
    isFullscreen: Boolean,
    isLandscape: Boolean,
    onSelectVideo: (StageVideoItem) -> Unit,
    onToggleFullscreen: () -> Unit,
    onClosePlayer: () -> Unit,
    onShareVideo: (StageVideoItem) -> Unit,
    onRequestRename: (StageVideoItem) -> Unit,
    onRequestDelete: (StageVideoItem) -> Unit,
    onDismissDrawer: () -> Unit
) {
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VidBgDark)
            .padding(if (isFullscreen) 0.dp else 10.dp)
    ) {
        if (isFullscreen && activePlayerVideo != null) {
            EmbeddedStageMiniPlayer(
                item = activePlayerVideo,
                isFullscreen = true,
                isCompactLandscape = false,
                onToggleFullscreen = onToggleFullscreen,
                onClose = onClosePlayer,
                onShare = { onShareVideo(activePlayerVideo) },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Vídeos Gravados (${videos.size})",
                            color = VidTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "• Movies/StageReaper",
                            color = VidTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismissDrawer, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = VidTextPrimary)
                    }
                }

                if (isLandscape && activePlayerVideo != null) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EmbeddedStageMiniPlayer(
                            item = activePlayerVideo,
                            isFullscreen = false,
                            isCompactLandscape = true,
                            onToggleFullscreen = onToggleFullscreen,
                            onClose = onClosePlayer,
                            onShare = { onShareVideo(activePlayerVideo) },
                            modifier = Modifier
                                .weight(1.15f)
                                .fillMaxHeight()
                        )

                        LazyColumn(
                            modifier = Modifier
                                .weight(0.85f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            items(videos, key = { it.uri.toString() }) { item ->
                                VideoLibraryListCard(
                                    context = context,
                                    item = item,
                                    isSelected = activePlayerVideo.uri == item.uri,
                                    compact = true,
                                    onSelect = { onSelectVideo(item) },
                                    onRename = { onRequestRename(item) },
                                    onShare = { onShareVideo(item) },
                                    onDelete = { onRequestDelete(item) }
                                )
                            }
                        }
                    }
                } else {
                    if (activePlayerVideo != null) {
                        EmbeddedStageMiniPlayer(
                            item = activePlayerVideo,
                            isFullscreen = false,
                            isCompactLandscape = false,
                            onToggleFullscreen = onToggleFullscreen,
                            onClose = onClosePlayer,
                            onShare = { onShareVideo(activePlayerVideo) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        )
                    }

                    if (videos.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Nenhum vídeo gravado ainda. Aperte REC na câmera!",
                                color = VidTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            items(videos, key = { it.uri.toString() }) { item ->
                                VideoLibraryListCard(
                                    context = context,
                                    item = item,
                                    isSelected = activePlayerVideo?.uri == item.uri,
                                    compact = false,
                                    onSelect = { onSelectVideo(item) },
                                    onRename = { onRequestRename(item) },
                                    onShare = { onShareVideo(item) },
                                    onDelete = { onRequestDelete(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoLibraryListCard(
    context: Context,
    item: StageVideoItem,
    isSelected: Boolean,
    compact: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var thumb by remember(item.uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.uri) {
        thumb = StageVideoLibraryHelper.extractVideoThumbnail(context, item)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF131C26))
            .border(
                width = 1.dp,
                color = if (isSelected) VidCyan else VidBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onSelect() }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = if (compact) 62.dp else 76.dp, height = if (compact) 44.dp else 52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val itemThumb = thumb
            if (itemThumb != null) {
                Image(
                    bitmap = itemThumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Assistir",
                tint = Color.White,
                modifier = Modifier
                    .size(24.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    .padding(2.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                color = VidTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sizeMb = item.sizeBytes / (1024f * 1024f)
            val durStr = if (item.durationMs > 0L) {
                StageStudioExtensions.formatDurationMs(item.durationMs.toInt())
            } else {
                "00:00"
            }
            Text(
                text = String.format(Locale.US, "%s • %.1f MB", durStr, sizeMb),
                color = VidTextSecondary,
                fontSize = 11.sp
            )
        }

        IconButton(onClick = onRename, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Default.Edit, contentDescription = "Renomear", tint = VidTextSecondary, modifier = Modifier.size(16.dp))
        }
        IconButton(onClick = onShare, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = VidCyan, modifier = Modifier.size(16.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = VidRed, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun PlayerCircleButton(
    icon: ImageVector,
    contentDescription: String,
    buttonSize: Dp,
    iconSize: Dp,
    backgroundColor: Color,
    iconTint: Color,
    borderColor: Color? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(backgroundColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, CircleShape)
                } else {
                    Modifier
                }
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/** V7.7.3: +10 s num helper (o EmbeddedStageMiniPlayer é dívida do dex-guard e não pode crescer). */
@Composable
private fun VideoForwardButton(mediaPlayer: MediaPlayer?, currentPosMs: Int, durationMs: Int) {
    PlayerCircleButton(
        icon = Icons.Default.Forward10,
        contentDescription = "+10s",
        buttonSize = 34.dp,
        iconSize = 18.dp,
        backgroundColor = VidHudPill,
        iconTint = VidTextPrimary,
        borderColor = VidBorder,
        onClick = {
            val next = (currentPosMs + 10_000).coerceAtMost(durationMs)
            runCatching { mediaPlayer?.seekTo(next) }
        }
    )
}

/** V7.7.3: |◄ (0:00), −10 s, os botões do meio ([center]: Play/Pause e Parar) e +10 s do player da galeria. */
@Composable
private fun VideoTransportRow(
    mediaPlayer: MediaPlayer?, isPrepared: Boolean, currentPosMs: Int, durationMs: Int, onPos: (Int) -> Unit, center: @Composable () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VideoRestart(mediaPlayer, isPrepared, 34) { onPos(0) }
        VideoBackButton(mediaPlayer, currentPosMs)
        center()
        VideoForwardButton(mediaPlayer, currentPosMs, durationMs)
    }
}

@Composable
private fun VideoBackButton(mediaPlayer: MediaPlayer?, currentPosMs: Int) {
    PlayerCircleButton(
        icon = Icons.Default.Replay10,
        contentDescription = "-10s",
        buttonSize = 34.dp,
        iconSize = 18.dp,
        backgroundColor = VidHudPill,
        iconTint = VidTextPrimary,
        borderColor = VidBorder,
        onClick = {
            val next = (currentPosMs - 10_000).coerceAtLeast(0)
            runCatching { mediaPlayer?.seekTo(next) }
        }
    )
}

@Composable
private fun EmbeddedStageMiniPlayer(
    item: StageVideoItem,
    isFullscreen: Boolean,
    isCompactLandscape: Boolean,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var mediaPlayer by remember(item.uri) { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(item.uri) { mutableStateOf(false) }
    var isPlaying by remember(item.uri) { mutableStateOf(false) }
    var playbackSpeed by remember(item.uri) { mutableFloatStateOf(1.0f) }
    var currentPosMs by remember(item.uri) { mutableIntStateOf(0) }
    var durationMs by remember(item.uri) { mutableIntStateOf(item.durationMs.toInt().coerceAtLeast(1)) }
    var videoAspectRatio by remember(item.uri) { mutableFloatStateOf(9f / 16f) }

    fun applySpeedToPlayer(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(speed)
                if (!wasPlaying && mp.isPlaying) {
                    mp.pause()
                }
            }
        }
    }

    DisposableEffect(item.uri) {
        val mp = MediaPlayer().apply {
            setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoAspectRatio = (w.toFloat() / h.toFloat()).coerceIn(0.4f, 2.5f)
                }
            }
            setOnPreparedListener { prepared ->
                durationMs = prepared.duration.coerceAtLeast(1)
                if (prepared.videoWidth > 0 && prepared.videoHeight > 0) {
                    videoAspectRatio = (prepared.videoWidth.toFloat() / prepared.videoHeight.toFloat()).coerceIn(0.4f, 2.5f)
                }
                isPrepared = true
                applySpeedToPlayer(prepared, playbackSpeed)
                prepared.start()
                isPlaying = true
            }
            setOnCompletionListener {
                isPlaying = false
                currentPosMs = durationMs
            }
            prepareGallerySource(context, item.uri) { isPlaying = false }
        }
        mediaPlayer = mp
        onDispose {
            runCatching { mp.stop() }
            runCatching { mp.release() }
            mediaPlayer = null
        }
    }

    // Pausa automaticamente o player se o app for para segundo plano ou bloquear a tela
    DisposableEffect(lifecycleOwner, item.uri) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val mp = mediaPlayer
                if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
                    runCatching { mp.pause() }
                    isPlaying = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(item.uri, isPlaying) {
        while (isActive) {
            val mp = mediaPlayer
            if (mp != null) {
                runCatching {
                    val d = mp.duration
                    if (d > 0) durationMs = d
                    currentPosMs = mp.currentPosition
                    isPlaying = mp.isPlaying
                }
            }
            delay(150L)
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(if (isFullscreen) 0.dp else 14.dp))
            .background(Color(0xFF0C1219))
            .border(1.dp, VidCyan.copy(alpha = 0.6f), RoundedCornerShape(if (isFullscreen) 0.dp else 14.dp))
    ) {
        Box(
            modifier = if (isFullscreen || isCompactLandscape) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.Black)
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(195.dp)
                    .background(Color.Black)
            },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(videoAspectRatio, matchHeightConstraintsFirst = true)
            ) {
                key(item.uri) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setZOrderMediaOverlay(true)
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(h: SurfaceHolder) {
                                        val mp = mediaPlayer ?: return
                                        runCatching {
                                            mp.setDisplay(h)
                                            if (isPrepared && !mp.isPlaying) {
                                                mp.start()
                                                isPlaying = true
                                            }
                                        }
                                    }

                                    override fun surfaceChanged(
                                        h: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int
                                    ) {
                                    }

                                    override fun surfaceDestroyed(h: SurfaceHolder) {
                                        runCatching { mediaPlayer?.setDisplay(null) }
                                    }
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.displayName,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onShare, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = VidCyan, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Tela Cheia",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar Player", tint = VidRed, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = StageStudioExtensions.formatDurationMs(currentPosMs),
                    color = VidTextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                Slider(
                    value = currentPosMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = { target ->
                        currentPosMs = target.roundToInt()
                        runCatching { mediaPlayer?.seekTo(currentPosMs) }
                    },
                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = VidCyan,
                        activeTrackColor = VidCyan
                    )
                )
                Text(
                    text = StageStudioExtensions.formatDurationMs(durationMs),
                    color = VidTextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Velocidade (0.5x / 1.0x)
                Surface(
                    color = if (playbackSpeed < 1.0f) VidAmber.copy(alpha = 0.22f) else VidHudPill,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (playbackSpeed < 1.0f) VidAmber else VidBorder),
                    modifier = Modifier.clickable {
                        val nextSpeed = if (playbackSpeed >= 1.0f) 0.5f else 1.0f
                        playbackSpeed = nextSpeed
                        mediaPlayer?.let { applySpeedToPlayer(it, nextSpeed) }
                    }
                ) {
                    Text(
                        text = if (playbackSpeed < 1.0f) "0.5x" else "1.0x",
                        color = if (playbackSpeed < 1.0f) VidAmber else VidTextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }

                // Controles proporcionais: |◄, -10s, Play/Pause, Stop, +10s
                // V7.7.3: a linha virou helper com os botões do meio como slot (o EmbeddedStageMiniPlayer é dívida no DEX)
                VideoTransportRow(mediaPlayer, isPrepared, currentPosMs, durationMs, { currentPosMs = it }) {
                    PlayerCircleButton(
                        icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        buttonSize = 38.dp,
                        iconSize = 20.dp,
                        backgroundColor = VidCyan,
                        iconTint = Color.Black,
                        onClick = {
                            val mp = mediaPlayer ?: return@PlayerCircleButton
                            if (mp.isPlaying) {
                                mp.pause()
                                isPlaying = false
                            } else {
                                applySpeedToPlayer(mp, playbackSpeed)
                                mp.start()
                                isPlaying = true
                            }
                        }
                    )

                    PlayerCircleButton(
                        icon = Icons.Default.Stop,
                        contentDescription = "Parar",
                        buttonSize = 34.dp,
                        iconSize = 18.dp,
                        backgroundColor = VidHudPill,
                        iconTint = VidRed,
                        borderColor = VidBorder,
                        onClick = {
                            val mp = mediaPlayer ?: return@PlayerCircleButton
                            runCatching {
                                if (mp.isPlaying) {
                                    mp.pause()
                                }
                                mp.seekTo(0)
                            }
                            isPlaying = false
                            currentPosMs = 0
                        }
                    )
                }

                // Espaçador simétrico para centralizar os botões
                Spacer(modifier = Modifier.width(38.dp))
            }
        }
    }
}

// ============================================================================
// ETAPA 5 / 5.1 (UI): PREVIEW EDGE-TO-EDGE, VU FINO, BORDA REC, RETÍCULO DE FOCO
// ============================================================================

/** Deitado: abaixo desta largura o celular continua com o HUD empilhado. */
private val STUDIO_SIDE_BY_SIDE_MIN_WIDTH = 480.dp

/** Deitado: trilho fixo do REC (Galeria • REC • Câmera) e faixa do painel de controles. */
private val LANDSCAPE_RAIL_WIDTH = 96.dp
private val LANDSCAPE_PANEL_MIN = 220.dp
private val LANDSCAPE_PANEL_MAX = 300.dp

private data class PreviewGeometry(
    val viewportWidth: Dp,
    val viewportHeight: Dp,
    val contentWidth: Dp,
    val contentHeight: Dp,
    val panelWidth: Dp,
    val railWidth: Dp,
    val sideBySide: Boolean
)

/**
 * Área visível do preview (viewport) e tamanho real da imagem em modo "preencher" (cobre a viewport
 * inteira mantendo a proporção do sensor; o excesso fica fora da área visível).
 * Em pé: viewport = aba inteira. Deitado: viewport = coluna esquerda (altura útil total).
 */
private fun computePreviewGeometry(
    maxW: Dp,
    maxH: Dp,
    sideBySide: Boolean,
    ratio: Float
): PreviewGeometry {
    val safeRatio = if (ratio.isFinite() && ratio > 0.1f) ratio else 16f / 9f
    val rail = if (sideBySide) LANDSCAPE_RAIL_WIDTH else 0.dp
    val panel = if (sideBySide) (maxW * 0.30f).coerceIn(LANDSCAPE_PANEL_MIN, LANDSCAPE_PANEL_MAX) else 0.dp
    val viewportW = (maxW - rail - panel).coerceAtLeast(120.dp)
    val viewportH = maxH.coerceAtLeast(120.dp)
    val viewportRatio = viewportW / viewportH
    val contentW: Dp
    val contentH: Dp
    if (viewportRatio > safeRatio) {
        contentW = viewportW
        contentH = viewportW / safeRatio
    } else {
        contentH = viewportH
        contentW = viewportH * safeRatio
    }
    return PreviewGeometry(
        viewportWidth = viewportW,
        viewportHeight = viewportH,
        contentWidth = contentW,
        contentHeight = contentH,
        panelWidth = panel,
        railWidth = rail,
        sideBySide = sideBySide
    )
}

/** Borda REC pulsando em vermelho, Cantos REC, aviso âmbar de clip e cantoneiras discretas. */
@Composable
private fun StudioTallyOverlay(
    isRecording: Boolean,
    tallyStyleMode: Int,
    isClipping: Boolean,
    tallyAlpha: Float,
    idleCorners: Boolean
) {
    val recBorder = isRecording && tallyStyleMode == 0
    val recCorners = isRecording && tallyStyleMode == 1
    if (!recBorder && !recCorners && !isClipping && !idleCorners) return
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (recBorder || isClipping) {
            val strokePx = 3.dp.toPx()
            val half = strokePx / 2f
            drawRect(
                color = if (isClipping) VidAmber.copy(alpha = 0.95f) else VidRed.copy(alpha = tallyAlpha),
                topLeft = Offset(half, half),
                size = Size(size.width - strokePx, size.height - strokePx),
                style = Stroke(width = strokePx)
            )
        }
        if (recCorners || idleCorners) {
            val margin = 12.dp.toPx()
            val len = 22.dp.toPx()
            val stroke = if (recCorners) 3.5.dp.toPx() else 2.dp.toPx()
            val cornerColor = when {
                recCorners -> VidRed.copy(alpha = tallyAlpha)
                else -> Color.White.copy(alpha = 0.55f)
            }
            val w = size.width
            val h = size.height
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(cornerColor, Offset(x, y), Offset(x + dx * len, y), stroke, StrokeCap.Square)
                drawLine(cornerColor, Offset(x, y), Offset(x, y + dy * len), stroke, StrokeCap.Square)
            }
            corner(margin, margin, 1f, 1f)
            corner(w - margin, margin, -1f, 1f)
            corner(margin, h - margin, 1f, -1f)
            corner(w - margin, h - margin, -1f, -1f)
        }
    }
}

/** VU fino por LEDs (3 dp) para o topo do HUD — informa sem poluir a imagem. */
@Composable
private fun ThinVuMeter(
    vuNorm: Float,
    liveInputDb: Float,
    isClipping: Boolean,
    note: String?,
    noteIsWarning: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = if (isClipping) "CLIP" else "VU",
            color = if (isClipping) VidRed else VidCyan,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(3.dp)
        ) {
            val segments = 40
            val gap = 1.dp.toPx()
            val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(1f)
            val lit = (vuNorm * segments).roundToInt()
            for (i in 0 until segments) {
                val pos = (i + 1).toFloat() / segments
                val base = when {
                    pos > 0.95f -> VidRed
                    pos > 0.80f -> VidAmber
                    else -> VidGreen
                }
                drawRect(
                    color = if (i < lit) base else Color.White.copy(alpha = 0.14f),
                    topLeft = Offset(i * (segW + gap), 0f),
                    size = Size(segW, size.height)
                )
            }
        }
        Text(
            text = if (liveInputDb <= -90f) "-∞" else "${liveInputDb.roundToInt()}dB",
            color = if (isClipping) VidRed else VidTextSecondary,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(32.dp)
        )
        if (note != null) {
            Text(
                text = note,
                color = if (noteIsWarning) VidAmber else VidCyan.copy(alpha = 0.85f),
                fontSize = 9.sp,
                fontWeight = if (noteIsWarning) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 110.dp)
            )
        }
    }
}

/** Retículo circular de foco/exposição: "encaixa" com mola, pulsa suave e some após ~1,4 s. */
@Composable
private fun FocusReticle(center: Offset) {
    val reticleSize = 84.dp
    val halfPx = with(LocalDensity.current) { reticleSize.toPx() / 2f }
    val snap = remember(center) { Animatable(1.45f) }
    val fade = remember(center) { Animatable(1f) }
    LaunchedEffect(center) {
        launch { snap.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f)) }
        delay(1050L)
        fade.animateTo(0f, tween(380))
    }
    val pulse = rememberInfiniteTransition(label = "focus_pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "focus_pulse_scale"
    )
    Canvas(
        modifier = Modifier
            .offset {
                IntOffset(
                    (center.x - halfPx).roundToInt(),
                    (center.y - halfPx).roundToInt()
                )
            }
            .size(reticleSize)
            .graphicsLayer { alpha = fade.value }
    ) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = (size.minDimension / 2f - 4.dp.toPx()) * 0.78f * snap.value * pulseScale
        drawCircle(color = Color.Black.copy(alpha = 0.35f), radius = r, center = c, style = Stroke(width = 4.dp.toPx()))
        drawCircle(color = Color.White, radius = r, center = c, style = Stroke(width = 2.dp.toPx()))
        drawCircle(color = VidAmber, radius = 3.dp.toPx(), center = c)
        val tick = 6.dp.toPx()
        for (k in 0 until 4) {
            val a = Math.toRadians(k * 90.0)
            val dx = kotlin.math.cos(a).toFloat()
            val dy = kotlin.math.sin(a).toFloat()
            drawLine(
                color = Color.White,
                start = Offset(c.x + dx * (r - tick), c.y + dy * (r - tick)),
                end = Offset(c.x + dx * (r - 1.dp.toPx()), c.y + dy * (r - 1.dp.toPx())),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Etapa 5.2: chip "glass" da faixa flutuante — altura fixa de 36 dp, conteúdo centralizado na vertical,
 * vidro escuro translúcido; aberto vira botão sólido de alto contraste. Cores animadas + toque com mola e háptico.
 */
@Composable
private fun GlassStripChip(
    solid: Boolean,
    accent: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val fill by animateColorAsState(
        targetValue = if (solid) accent else Color(0x8C0B1218),
        animationSpec = tween(200),
        label = "glass_chip_fill"
    )
    val stroke by animateColorAsState(
        targetValue = if (solid) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.18f),
        animationSpec = tween(200),
        label = "glass_chip_stroke"
    )
    val shape = stageShape(10.dp)
    Row(
        modifier = Modifier
            .height(36.dp)
            .pressScale(interaction, 0.94f)
            .clip(shape)
            .background(fill)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = if (solid) 0.10f else 0.08f), Color.Transparent)
                )
            )
            .border(1.dp, stroke, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled || solid
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/**
 * Abre/fecha um submenu. Fechado = chip glass do HUD; aberto = botão sólido de alto contraste
 * "✕ Fechar …". Altura fixa de 36 dp para alinhar com a faixa de sincronia.
 */
@Composable
private fun SubmenuTogglePill(
    label: String,
    closeLabel: String,
    open: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    GlassStripChip(
        solid = open,
        accent = VidCyan,
        enabled = enabled,
        onClick = onClick
    ) {
        if (open) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = if (open) closeLabel else label,
            color = when {
                open -> Color.Black
                !enabled -> VidTextSecondary.copy(alpha = 0.5f)
                else -> VidTextPrimary
            },
            fontSize = 12.sp,
            fontWeight = if (open) FontWeight.ExtraBold else FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * v6.0: botão-ícone da Gaveta Compacta de Palco — 34 dp de altura, vidro escuro; aberto vira sólido
 * ciano. O badge luminoso (ponto com halo) acende quando o recurso está ativo/armado.
 * Tocar de novo no próprio ícone fecha o popover.
 */
@Composable
private fun StageToolIconButton(
    open: Boolean,
    badgeColor: Color?,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val fill by animateColorAsState(
        targetValue = if (open) VidCyan.copy(alpha = 0.30f) else Color(0x8C0B1218),
        animationSpec = tween(180),
        label = "stage_tool_fill"
    )
    val stroke by animateColorAsState(
        targetValue = if (open) VidCyan else Color.White.copy(alpha = 0.18f),
        animationSpec = tween(180),
        label = "stage_tool_stroke"
    )
    val shape = stageShape(10.dp)
    Box {
        Row(
            modifier = Modifier
                .height(34.dp)
                .widthIn(min = 40.dp)
                .pressScale(interaction, 0.92f)
                .clip(shape)
                .background(fill)
                .border(1.dp, stroke, shape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled || open,
                    onClickLabel = description
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            content = content
        )
        if (badgeColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .size(9.dp)
                    .drawBehind {
                        drawCircle(color = badgeColor.copy(alpha = 0.35f), radius = size.minDimension)
                        drawCircle(color = badgeColor, radius = size.minDimension / 2f)
                    }
            )
        }
    }
}

/** Os 3 pontos coloridos de IN / VS / CLK (acesos = entram no vídeo), sem texto. */
@Composable
private fun SyncDotsBadge(includeInput: Boolean, includeVs: Boolean, includeClick: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        listOf(includeInput to VidGreen, includeVs to VidCyan, includeClick to VidAmber).forEach { (on, color) ->
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (on) color else VidBorder)
            )
        }
    }
}

/**
 * Hospeda os popovers (Vídeo, Áudio, Palco, Timers, EV e avisos): rola quando passa da altura
 * permitida e consome toques no próprio painel (só um toque FORA dele fecha).
 */
@Composable
private fun StagePopoverHost(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    content: @Composable () -> Unit
) {
    // Deitado o painel lateral já rola: aqui não pode haver um segundo scroll vertical aninhado.
    val scrollModifier = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Column(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures { } }
            .then(scrollModifier),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

/** Retrato: altura reservada para a base (pílula de zoom + REC 88 dp + margens) que nenhum popover cobre. */
private val PORTRAIT_BOTTOM_RESERVED = 330.dp

@Composable
private fun HudTextPill(
    text: String,
    active: Boolean,
    activeColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) activeColor.copy(alpha = 0.22f) else VidHudPill,
        shape = stageShape(8.dp),
        border = BorderStroke(1.dp, if (active) activeColor else VidBorder),
        modifier = Modifier.clickable(enabled = enabled) { onClick() }
    ) {
        Text(
            text = text,
            color = when {
                !enabled -> VidTextSecondary.copy(alpha = 0.5f)
                active -> activeColor
                else -> VidTextPrimary
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun HudIconPill(
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        color = if (active) activeColor.copy(alpha = 0.22f) else VidHudPill,
        shape = stageShape(8.dp),
        border = BorderStroke(1.dp, if (active) activeColor else VidBorder),
        modifier = Modifier.clickable { onClick() }
    ) {
        Box(modifier = Modifier.padding(6.dp), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

private fun queryFreeStorageBytes(): Long {
    return try {
        val stat = StatFs(Environment.getDataDirectory().path)
        stat.availableBlocksLong * stat.blockSizeLong
    } catch (_: Exception) {
        0L
    }
}

private fun estimateMbPerMinute(
    width: Int,
    height: Int,
    fps: Int,
    useHevc: Boolean,
    stereo: Boolean,
    saveSeparateWav: Boolean
): Float {
    val pixels = width * height
    val baseMbps = when {
        pixels >= 3840 * 2160 -> if (fps >= 50) 48f else 32f
        pixels >= 1920 * 1080 -> if (fps >= 50) 20f else 14f
        else -> if (fps >= 50) 10f else 7f
    }
    val videoMbps = if (useHevc) baseMbps * 0.72f else baseMbps
    val audioMbps = 0.32f
    val videoMbPerMin = ((videoMbps + audioMbps) * 60f) / 8f
    val wavMbPerMin = if (saveSeparateWav) {
        val channels = if (stereo) 2 else 1
        (48_000f * channels * 2f * 60f) / (1024f * 1024f)
    } else {
        0f
    }
    return videoMbPerMin + wavMbPerMin
}

private fun formatVideoTimer(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * v7.4 (varredura A/V): atributos, fonte e preparo do player da galeria, fora do @Composable (dex). Vídeo apagado ou
 * sem permissão fora do app lançava IOException dentro da composição (fechava a aba Vídeo); agora o player só fica parado.
 */
internal fun MediaPlayer.prepareGallerySource(context: Context, uri: android.net.Uri, onError: () -> Unit) {
    setAudioAttributes(
        AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()
    )
    setOnErrorListener { _, _, _ -> onError(); true }
    if (runCatching { setDataSource(context, uri) }.isSuccess) runCatching { prepareAsync() }
}
