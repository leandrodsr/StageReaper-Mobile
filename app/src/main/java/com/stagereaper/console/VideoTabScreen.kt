package com.stagereaper.console

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val VidBgDark = Color(0xFF0A0F14)
private val VidCardDark = Color(0xD9111921)
private val VidHudPill = Color(0xC80D141B)
private val VidBorder = Color(0xFF22303C)
private val VidCyan = Color(0xFF00E5FF)
private val VidGreen = Color(0xFF00E676)
private val VidRed = Color(0xFFFF2A44)
private val VidAmber = Color(0xFFFFB300)
private val VidTextPrimary = Color(0xFFF2F6FA)
private val VidTextSecondary = Color(0xFF93A4B5)

private enum class FramingGuideMode(val label: String) {
    NONE("Sem Guia"),
    THIRDS("Grade 3x3"),
    REELS_9_16("Guia 9:16")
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
    onStopClickAndVs: () -> Unit = {},
    onStatusMessage: (String) -> Unit = {},
    onVideoRecordingStateChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()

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
                    text = "Libere o acesso à câmera para gravar vídeos usando o áudio processado da Joyo Momix / XR12 e o VS do StageReaper.",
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

    // Sincroniza a taxa de atualização adaptativa da tela (LTPO 60Hz/120Hz no Galaxy S25) ao FPS escolhido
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

    var showAudioMenu by remember { mutableStateOf(false) }
    var showCameraMenu by remember { mutableStateOf(false) }

    var zoomRatio by remember { mutableFloatStateOf(1.0f) }
    var evStep by remember { mutableIntStateOf(0) }
    var showEvSlider by remember { mutableStateOf(false) }
    var aeAfLocked by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var framingGuide by remember { mutableStateOf(FramingGuideMode.NONE) }
    var hideHud by remember { mutableStateOf(false) }
    var stageDimmerMode by remember { mutableStateOf(false) }
    var tallyCornerOnly by remember {
        mutableStateOf(StageVideoPrefs.loadTallyCornerOnly(context, false))
    }

    var includeInput by remember { mutableStateOf(StageVideoPrefs.loadIncludeInput(context, defaultIncludeInput)) }
    var includeVs by remember { mutableStateOf(StageVideoPrefs.loadIncludeVs(context, defaultIncludeVs)) }
    var includeClick by remember { mutableStateOf(StageVideoPrefs.loadIncludeClick(context, defaultIncludeClick)) }
    var stereoAudio by remember { mutableStateOf(StageVideoPrefs.loadStereo(context, defaultStereo)) }
    var saveSeparateWav by remember { mutableStateOf(StageVideoPrefs.loadSaveWav(context, false)) }

    LaunchedEffect(
        selectedLens, selectedResolution, selectedFps, useHevcCodec, stabilizationEnabled,
        includeInput, includeVs, includeClick, stereoAudio, saveSeparateWav, tallyCornerOnly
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
            tallyCornerOnly = tallyCornerOnly
        )
    }

    var isRecording by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var liveInputDb by remember { mutableFloatStateOf(-96f) }

    var activeHolder by remember { mutableStateOf<SurfaceHolder?>(null) }
    var previewRatio by remember { mutableFloatStateOf(if (isLandscape) 16f / 9f else 9f / 16f) }

    var savedVideos by remember { mutableStateOf<List<StageVideoItem>>(emptyList()) }
    var latestThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var showLibraryDrawer by remember { mutableStateOf(false) }
    var activePlayerVideo by remember { mutableStateOf<StageVideoItem?>(null) }
    var isMiniPlayerFullscreen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<StageVideoItem?>(null) }
    var renameInputText by remember { mutableStateOf("") }

    fun getCurrentDisplayRotation(): Int {
        return context.findActivity()?.windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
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
                    if (isRecording) {
                        isRecording = false
                        onVideoRecordingStateChanged(false)
                        elapsedSec = 0
                    }
                    videoController.pauseForBackground()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!isRecording && activeHolder != null) {
                        videoController.resumeFromBackground(activeHolder)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(videoController) {
        videoController.onPreviewSizeConfigured = { w, h, _, _ ->
            updatePreviewAspectRatio(w, h)
        }
        videoController.onError = { msg ->
            statusBanner = msg
            onStatusMessage(msg)
        }
        videoController.onStopClickAndVs = {
            onStopClickAndVs()
        }
        onDispose {
            if (videoController.isRecording()) {
                onVideoRecordingStateChanged(false)
            }
            videoController.releaseAll()
        }
    }

    LaunchedEffect(selectedLens, selectedResolution, selectedFps, stabilizationEnabled, activeHolder) {
        val lens = selectedLens ?: return@LaunchedEffect
        val holder = activeHolder ?: return@LaunchedEffect
        if (!isRecording) {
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

    fun toggleRecordVideo() {
        if (isRecording) {
            videoController.stopRecording {
                scope.launch {
                    isRecording = false
                    onVideoRecordingStateChanged(false)
                    elapsedSec = 0
                    val updated = StageVideoLibraryHelper.listSavedVideos(context)
                    savedVideos = updated
                    updated.firstOrNull()?.let { first ->
                        latestThumb = StageVideoLibraryHelper.extractVideoThumbnail(context, first)
                    }
                    val okMsg = "Vídeo salvo em Movies/StageReaper!"
                    statusBanner = okMsg
                    onStatusMessage(okMsg)
                }
            }
        } else {
            if (isAudioOnlyRecording || runCatching { NativeAudioBridge.isRecording() }.getOrDefault(false)) {
                val warn = "Pare a gravação de áudio na aba Gravar antes de gravar vídeo."
                statusBanner = warn
                onStatusMessage(warn)
                return
            }
            if (!StageStudioExtensions.hasEnoughStorage(context, 100L * 1024L * 1024L)) {
                val warn = "Espaço insuficiente no celular para gravar vídeo (mínimo 100 MB livres)."
                statusBanner = warn
                onStatusMessage(warn)
                return
            }

            if (includeInput) {
                onEnableInput()
            }

            showAudioMenu = false
            showCameraMenu = false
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
                stabilizationEnabled = stabilizationEnabled
            )

            val started = videoController.startRecording(
                config = cfg,
                displayRotationDegrees = displayDeg,
                onElapsedSec = { sec -> elapsedSec = sec }
            )
            if (started) {
                isRecording = true
                onVideoRecordingStateChanged(true)
                statusBanner = null
            } else {
                val errMsg = "Falha ao iniciar gravação de vídeo."
                statusBanner = errMsg
                onStatusMessage(errMsg)
            }
        }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. VISOR ZERO-COPY (SurfaceView direto na camada de hardware sem cópia nem transformação extra!)
        if (currentLensObj != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentLensObj.cameraId) {
                        detectTransformGestures { _, _, zoomChange, _ ->
                            if (zoomChange != 1f) {
                                val nextZoom = (zoomRatio * zoomChange)
                                    .coerceIn(currentLensObj.minZoomRatio, currentLensObj.maxZoomRatio)
                                zoomRatio = nextZoom
                                videoController.setZoomRatio(nextZoom)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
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
                    modifier = Modifier.aspectRatio(previewRatio)
                )
            }
        }

        // 2. GUIAS DE ENQUADRAMENTO
        if (framingGuide != FramingGuideMode.NONE) {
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
            }
        }

        // 3. MODO TELA PALCO
        if (stageDimmerMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isRecording) "GRAVANDO EM MODO ECONOMIA" else "TELA PALCO ATIVA",
                        color = if (isRecording) VidRed else VidTextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = formatVideoTimer(elapsedSec),
                        color = VidTextPrimary,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { stageDimmerMode = false },
                        border = BorderStroke(1.dp, VidCyan)
                    ) {
                        Text("Restaurar Visor", color = VidCyan)
                    }
                }
            }
        }

        // 4. HUD ADAPTATIVO (EM PÉ vs DEITADO)
        if (!hideHud && !stageDimmerMode) {
            val vuNorm = ((liveInputDb + 60f) / 60f).coerceIn(0f, 1f)
            val vuColor = when {
                liveInputDb > -3f -> VidRed
                liveInputDb > -12f -> VidAmber
                else -> VidGreen
            }
            val estMb = ((elapsedSec / 60f) * estimatedRateMbPerMin).roundToInt()

            if (isLandscape) {
                // --- LAYOUT PAISAGEM (DEITADO) ESTILO CÂMERA PRO ---
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Área esquerda + centro (Telemetria no topo, submenus expansíveis e zoom na base)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Pílula Resolução / FPS / Codec
                                HudTextPill(
                                    text = "${selectedResolution.shortBadge} • ${selectedFps}fps • $activeCodecLabel",
                                    active = showCameraMenu,
                                    activeColor = VidCyan,
                                    enabled = !isRecording,
                                    onClick = {
                                        showCameraMenu = !showCameraMenu
                                        if (showCameraMenu) showAudioMenu = false
                                    }
                                )

                                // Timer + Estimativa MB compacta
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
                                        text = if (isRecording) {
                                            "${formatVideoTimer(elapsedSec)} • ~${estMb}MB"
                                        } else {
                                            formatVideoTimer(elapsedSec)
                                        },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }

                                // Medidor VU compacto
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(VidHudPill)
                                        .border(1.dp, VidBorder, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 7.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(46.dp)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color(0xFF1C2733))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(vuNorm)
                                                .background(vuColor)
                                        )
                                    }
                                    Text(
                                        text = if (liveInputDb <= -90f) "-∞" else "${liveInputDb.roundToInt()}dB",
                                        color = VidTextSecondary,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }

                                HudTextPill(
                                    text = if (showAudioMenu) "Fechar Áudio" else "Áudio",
                                    active = showAudioMenu || includeInput || includeVs || includeClick,
                                    activeColor = VidGreen,
                                    onClick = {
                                        showAudioMenu = !showAudioMenu
                                        if (showAudioMenu) showCameraMenu = false
                                    }
                                )

                                HudTextPill(
                                    text = if (showCameraMenu) "Fechar Pro" else "Pro",
                                    active = showCameraMenu || aeAfLocked || evStep != 0 || framingGuide != FramingGuideMode.NONE,
                                    activeColor = VidCyan,
                                    onClick = {
                                        showCameraMenu = !showCameraMenu
                                        if (showCameraMenu) showAudioMenu = false
                                    }
                                )

                                HudTextPill(
                                    text = "Palco",
                                    active = false,
                                    activeColor = VidCyan,
                                    onClick = { stageDimmerMode = true }
                                )

                                HudIconPill(
                                    active = false,
                                    activeColor = VidCyan,
                                    onClick = { hideHud = true }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VisibilityOff,
                                        contentDescription = "Limpar HUD",
                                        tint = VidTextPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            // Submenus e banners dentro da coluna esquerda/central
                            AudioSubmenuPanel(
                                visible = showAudioMenu,
                                isRecording = isRecording,
                                includeInput = includeInput,
                                includeVs = includeVs,
                                includeClick = includeClick,
                                stereoAudio = stereoAudio,
                                saveSeparateWav = saveSeparateWav,
                                onToggleInput = { includeInput = !includeInput },
                                onToggleVs = { includeVs = !includeVs },
                                onToggleClick = { includeClick = !includeClick },
                                onToggleStereo = { stereoAudio = !stereoAudio },
                                onToggleSaveWav = { saveSeparateWav = !saveSeparateWav }
                            )

                            ProCameraSubmenuPanel(
                                visible = showCameraMenu,
                                isRecording = isRecording,
                                currentLens = currentLensObj,
                                allLenses = hardwareProfile.lenses,
                                selectedResolution = selectedResolution,
                                selectedFps = selectedFps,
                                activeCodecLabel = activeCodecLabel,
                                supportsHevc = hardwareProfile.supportsHevcEncoder,
                                useHevcCodec = useHevcCodec,
                                stabilizationEnabled = stabilizationEnabled,
                                aeAfLocked = aeAfLocked,
                                evStep = evStep,
                                showEvSlider = showEvSlider,
                                framingGuide = framingGuide,
                                torchEnabled = torchEnabled,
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
                                onSelectLens = { selectedLens = it }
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

                            StatusBannerPanel(statusBanner) { statusBanner = null }
                        }

                        // Barra de Zoom centralizada na base
                        if (currentLensObj != null) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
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
                    }

                    // Coluna lateral direita (Biblioteca, Botão REC, Troca de Câmera)
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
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

                        SwitchCameraColumn(
                            isRecording = isRecording,
                            tallyCornerOnly = tallyCornerOnly,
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
                            },
                            onToggleTallyStyle = { tallyCornerOnly = !tallyCornerOnly }
                        )
                    }
                }
            } else {
                // --- LAYOUT RETRATO (EM PÉ) ---
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Linha 1: Info câmera compacta + Timer + Palco/HUD
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (showCameraMenu) VidCyan.copy(alpha = 0.18f) else VidHudPill)
                                    .border(1.dp, if (showCameraMenu) VidCyan else VidBorder, RoundedCornerShape(8.dp))
                                    .clickable(enabled = !isRecording) {
                                        showCameraMenu = !showCameraMenu
                                        if (showCameraMenu) showAudioMenu = false
                                    }
                                    .padding(horizontal = 7.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${selectedResolution.shortBadge}•${selectedFps}p•$activeCodecLabel",
                                    color = if (showCameraMenu) VidCyan else VidTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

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
                                    text = formatVideoTimer(elapsedSec),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Surface(
                                    color = VidHudPill,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, VidBorder),
                                    modifier = Modifier.clickable { stageDimmerMode = true }
                                ) {
                                    Text(
                                        text = "Palco",
                                        color = VidTextPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                                    )
                                }
                                Surface(
                                    color = VidHudPill,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, VidBorder),
                                    modifier = Modifier.clickable { hideHud = true }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VisibilityOff,
                                        contentDescription = "Limpar HUD",
                                        tint = VidTextPrimary,
                                        modifier = Modifier
                                            .padding(5.dp)
                                            .size(15.dp)
                                    )
                                }
                            }
                        }

                        if (isRecording) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(VidHudPill)
                                    .border(1.dp, VidBorder, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = String.format(Locale.US, "Est. ~%.0f MB/min • ~%d MB", estimatedRateMbPerMin, estMb),
                                    color = VidAmber,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Linha 2: Medidor VU + Fontes Áudio + Ajustes Pro
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(VidHudPill)
                                    .border(1.dp, VidBorder, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 7.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text("ÁUDIO", color = VidCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Box(
                                    modifier = Modifier
                                        .width(52.dp)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color(0xFF1C2733))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(vuNorm)
                                            .background(vuColor)
                                    )
                                }
                                Text(
                                    text = if (liveInputDb <= -90f) "-∞" else "${liveInputDb.roundToInt()}dB",
                                    color = VidTextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                HudTextPill(
                                    text = if (showAudioMenu) "Fechar" else "Fontes Áudio",
                                    active = showAudioMenu || includeInput || includeVs || includeClick,
                                    activeColor = VidGreen,
                                    onClick = {
                                        showAudioMenu = !showAudioMenu
                                        if (showAudioMenu) showCameraMenu = false
                                    }
                                )
                                HudTextPill(
                                    text = if (showCameraMenu) "Fechar Pro" else "Ajustes Pro",
                                    active = showCameraMenu || aeAfLocked || evStep != 0 || framingGuide != FramingGuideMode.NONE,
                                    activeColor = VidCyan,
                                    onClick = {
                                        showCameraMenu = !showCameraMenu
                                        if (showCameraMenu) showAudioMenu = false
                                    }
                                )
                            }
                        }

                        AudioSubmenuPanel(
                            visible = showAudioMenu,
                            isRecording = isRecording,
                            includeInput = includeInput,
                            includeVs = includeVs,
                            includeClick = includeClick,
                            stereoAudio = stereoAudio,
                            saveSeparateWav = saveSeparateWav,
                            onToggleInput = { includeInput = !includeInput },
                            onToggleVs = { includeVs = !includeVs },
                            onToggleClick = { includeClick = !includeClick },
                            onToggleStereo = { stereoAudio = !stereoAudio },
                            onToggleSaveWav = { saveSeparateWav = !saveSeparateWav }
                        )

                        ProCameraSubmenuPanel(
                            visible = showCameraMenu,
                            isRecording = isRecording,
                            currentLens = currentLensObj,
                            allLenses = hardwareProfile.lenses,
                            selectedResolution = selectedResolution,
                            selectedFps = selectedFps,
                            activeCodecLabel = activeCodecLabel,
                            supportsHevc = hardwareProfile.supportsHevcEncoder,
                            useHevcCodec = useHevcCodec,
                            stabilizationEnabled = stabilizationEnabled,
                            aeAfLocked = aeAfLocked,
                            evStep = evStep,
                            showEvSlider = showEvSlider,
                            framingGuide = framingGuide,
                            torchEnabled = torchEnabled,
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
                            onSelectLens = { selectedLens = it }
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

                        StatusBannerPanel(statusBanner) { statusBanner = null }
                    }

                    // Base Retrato: Zoom + Biblioteca / Shutter / Alternar Câmera
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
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

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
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

                            SwitchCameraColumn(
                                isRecording = isRecording,
                                tallyCornerOnly = tallyCornerOnly,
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
                                },
                                onToggleTallyStyle = { tallyCornerOnly = !tallyCornerOnly }
                            )
                        }
                    }
                }
            }
        }

        if (hideHud && !stageDimmerMode) {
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

        if (isRecording) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 4.dp.toPx()
                val half = strokePx / 2f
                val tallyColor = VidRed.copy(alpha = tallyAlpha)

                if (!tallyCornerOnly) {
                    drawRect(
                        color = tallyColor,
                        topLeft = Offset(half, half),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        style = Stroke(width = strokePx)
                    )
                } else {
                    val cornerLen = 36.dp.toPx()
                    drawLine(tallyColor, Offset(half, half), Offset(cornerLen, half), strokePx)
                    drawLine(tallyColor, Offset(half, half), Offset(half, cornerLen), strokePx)
                    drawLine(tallyColor, Offset(size.width - cornerLen, half), Offset(size.width - half, half), strokePx)
                    drawLine(tallyColor, Offset(size.width - half, half), Offset(size.width - half, cornerLen), strokePx)
                    drawLine(tallyColor, Offset(half, size.height - half), Offset(cornerLen, size.height - half), strokePx)
                    drawLine(tallyColor, Offset(half, size.height - cornerLen), Offset(half, size.height - half), strokePx)
                    drawLine(tallyColor, Offset(size.width - cornerLen, size.height - half), Offset(size.width - half, size.height - half), strokePx)
                    drawLine(tallyColor, Offset(size.width - half, size.height - cornerLen), Offset(size.width - half, size.height - half), strokePx)
                }
            }
        }

        if (showLibraryDrawer) {
            VideoLibraryAndMiniPlayerOverlay(
                videos = savedVideos,
                activePlayerVideo = activePlayerVideo,
                isFullscreen = isMiniPlayerFullscreen,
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
                onDeleteVideo = { item ->
                    if (activePlayerVideo?.uri == item.uri) {
                        activePlayerVideo = null
                        isMiniPlayerFullscreen = false
                    }
                    if (StageVideoLibraryHelper.deleteVideo(context, item)) {
                        scope.launch {
                            savedVideos = StageVideoLibraryHelper.listSavedVideos(context)
                            latestThumb = savedVideos.firstOrNull()?.let {
                                StageVideoLibraryHelper.extractVideoThumbnail(context, it)
                            }
                        }
                    }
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioSubmenuPanel(
    visible: Boolean,
    isRecording: Boolean,
    includeInput: Boolean,
    includeVs: Boolean,
    includeClick: Boolean,
    stereoAudio: Boolean,
    saveSeparateWav: Boolean,
    onToggleInput: () -> Unit,
    onToggleVs: () -> Unit,
    onToggleClick: () -> Unit,
    onToggleStereo: () -> Unit,
    onToggleSaveWav: () -> Unit
) {
    AnimatedVisibility(visible = visible) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(VidCardDark)
                .border(1.dp, VidBorder, RoundedCornerShape(10.dp))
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
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProCameraSubmenuPanel(
    visible: Boolean,
    isRecording: Boolean,
    currentLens: CameraLensDescriptor?,
    allLenses: List<CameraLensDescriptor>,
    selectedResolution: VideoResolutionOption,
    selectedFps: Int,
    activeCodecLabel: String,
    supportsHevc: Boolean,
    useHevcCodec: Boolean,
    stabilizationEnabled: Boolean,
    aeAfLocked: Boolean,
    evStep: Int,
    showEvSlider: Boolean,
    framingGuide: FramingGuideMode,
    torchEnabled: Boolean,
    onCycleResolution: () -> Unit,
    onCycleFps: () -> Unit,
    onToggleHevc: () -> Unit,
    onToggleOis: () -> Unit,
    onToggleAeAfLock: () -> Unit,
    onToggleEvSlider: () -> Unit,
    onCycleGuide: () -> Unit,
    onToggleTorch: () -> Unit,
    onSelectLens: (CameraLensDescriptor) -> Unit
) {
    AnimatedVisibility(visible = visible) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(VidCardDark)
                .border(1.dp, VidBorder, RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // FlowRow garante que nenhum botão fique cortado ou espremido na borda direita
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
                if (currentLens?.hasFlash == true && !currentLens.isFront) {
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
            }

            if (allLenses.size > 1) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allLenses.forEach { lens ->
                        val active = lens.cameraId == currentLens?.cameraId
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
                    .background(VidHudPill)
                    .border(1.dp, VidBorder, RoundedCornerShape(10.dp))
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
    onDismiss: () -> Unit
) {
    message?.let { msg ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(VidCardDark)
                .border(1.dp, VidAmber, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(msg, color = VidTextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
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
                    fontSize = 11.sp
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

@Composable
private fun ShutterRecordButton(
    isRecording: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .border(4.dp, Color.White, CircleShape)
            .padding(6.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (isRecording) 26.dp else 54.dp)
                .clip(if (isRecording) RoundedCornerShape(6.dp) else CircleShape)
                .background(VidRed)
        )
    }
}

@Composable
private fun SwitchCameraColumn(
    isRecording: Boolean,
    tallyCornerOnly: Boolean,
    onSwitchCamera: () -> Unit,
    onToggleTallyStyle: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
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
                modifier = Modifier.size(21.dp)
            )
        }
        Text(
            text = if (tallyCornerOnly) "Cantos" else "Borda",
            color = VidTextSecondary,
            fontSize = 9.sp,
            modifier = Modifier.clickable { onToggleTallyStyle() }
        )
    }
}

@Composable
private fun VideoLibraryAndMiniPlayerOverlay(
    videos: List<StageVideoItem>,
    activePlayerVideo: StageVideoItem?,
    isFullscreen: Boolean,
    onSelectVideo: (StageVideoItem) -> Unit,
    onToggleFullscreen: () -> Unit,
    onClosePlayer: () -> Unit,
    onShareVideo: (StageVideoItem) -> Unit,
    onRequestRename: (StageVideoItem) -> Unit,
    onDeleteVideo: (StageVideoItem) -> Unit,
    onDismissDrawer: () -> Unit
) {
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.92f))
            .padding(if (isFullscreen) 0.dp else 12.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!isFullscreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Vídeos Gravados (${videos.size})",
                            color = VidTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "Pasta: Movies/StageReaper",
                            color = VidTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismissDrawer) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = VidTextPrimary)
                    }
                }
            }

            if (activePlayerVideo != null) {
                EmbeddedStageMiniPlayer(
                    item = activePlayerVideo,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onClose = onClosePlayer,
                    onShare = { onShareVideo(activePlayerVideo) },
                    modifier = if (isFullscreen) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    }
                )
            }

            if (!isFullscreen) {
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
                            var thumb by remember(item.uri) { mutableStateOf<ImageBitmap?>(null) }
                            LaunchedEffect(item.uri) {
                                thumb = StageVideoLibraryHelper.extractVideoThumbnail(context, item)
                            }

                            val isSelected = activePlayerVideo?.uri == item.uri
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
                                    .clickable { onSelectVideo(item) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 76.dp, height = 52.dp)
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
                                            .size(26.dp)
                                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                            .padding(3.dp)
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        color = VidTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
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

                                IconButton(onClick = { onRequestRename(item) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = "Renomear", tint = VidTextSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onShareVideo(item) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = VidCyan, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteVideo(item) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = VidRed, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmbeddedStageMiniPlayer(
    item: StageVideoItem,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var mediaPlayer by remember(item.uri) { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember(item.uri) { mutableStateOf(false) }
    var isPlaying by remember(item.uri) { mutableStateOf(false) }
    var currentPosMs by remember(item.uri) { mutableIntStateOf(0) }
    var durationMs by remember(item.uri) { mutableIntStateOf(item.durationMs.toInt().coerceAtLeast(1)) }
    var videoAspectRatio by remember(item.uri) { mutableFloatStateOf(9f / 16f) }

    DisposableEffect(item.uri) {
        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setDataSource(context, item.uri)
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
                prepared.start()
                isPlaying = true
            }
            setOnCompletionListener {
                isPlaying = false
                currentPosMs = durationMs
            }
            prepareAsync()
        }
        mediaPlayer = mp
        onDispose {
            runCatching { mp.stop() }
            runCatching { mp.release() }
            mediaPlayer = null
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
            modifier = if (isFullscreen) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.Black)
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(Color.Black)
            },
            contentAlignment = Alignment.Center
        ) {
            // SurfaceView direto também no player (Zero-Copy HW Video Overlay)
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
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.displayName,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = VidCyan, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Tela Cheia",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar Player", tint = VidRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Slider(
                value = currentPosMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                onValueChange = { target ->
                    currentPosMs = target.roundToInt()
                    runCatching { mediaPlayer?.seekTo(currentPosMs) }
                },
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                modifier = Modifier.height(26.dp),
                colors = SliderDefaults.colors(
                    thumbColor = VidCyan,
                    activeTrackColor = VidCyan
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${StageStudioExtensions.formatDurationMs(currentPosMs)} / ${StageStudioExtensions.formatDurationMs(durationMs)}",
                    color = VidTextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            val next = (currentPosMs - 10_000).coerceAtLeast(0)
                            runCatching { mediaPlayer?.seekTo(next) }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = VidTextPrimary)
                    }
                    IconButton(
                        onClick = {
                            val mp = mediaPlayer ?: return@IconButton
                            if (mp.isPlaying) {
                                mp.pause()
                                isPlaying = false
                            } else {
                                mp.start()
                                isPlaying = true
                            }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .background(VidCyan, CircleShape)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black
                        )
                    }
                    IconButton(
                        onClick = {
                            val next = (currentPosMs + 10_000).coerceAtMost(durationMs)
                            runCatching { mediaPlayer?.seekTo(next) }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = VidTextPrimary)
                    }
                }
            }
        }
    }
}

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
        shape = RoundedCornerShape(8.dp),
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
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (active) activeColor else VidBorder),
        modifier = Modifier.clickable { onClick() }
    ) {
        Box(modifier = Modifier.padding(6.dp), contentAlignment = Alignment.Center) {
            content()
        }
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
