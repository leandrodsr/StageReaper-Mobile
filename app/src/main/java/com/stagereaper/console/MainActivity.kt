package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Paleta Stage Cyan + Verde Spotify + Dark AMOLED
private val BgAmoled = Color(0xFF0A0D12)
private val CardSurface = Color(0xFF141922)
private val CardElevated = Color(0xFF1C2330)
private val SpotifyGreen = Color(0xFF1DB954)
private val StageCyan = Color(0xFF00E5FF)
private val AlertRed = Color(0xFFFF3D57)
private val WarmAmber = Color(0xFFFFB300)
private val TextPrimary = Color(0xFFF3F6FA)
private val TextSecondary = Color(0xFF94A3B8)
private val BorderSubtle = Color(0xFF263042)

private val StageDarkColorScheme = darkColorScheme(
    primary = SpotifyGreen,
    secondary = StageCyan,
    background = BgAmoled,
    surface = CardSurface,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    error = AlertRed
)

enum class StageTab(val label: String) {
    PALCO("Palco"),
    MIXER("Mixer"),
    SETLIST("Setlist"),
    AFINADOR("Afinador"),
    GRAVAR("Gravar")
}

enum class InputModeChoice(val label: String) {
    AUTO("Automático (USB / Mic)"),
    USB_ONLY("Interface USB (Momix)"),
    INTERNAL_MIC("Microfone Interno S25"),
    MUTED("Desligada (Economia)")
}

enum class OutputModeChoice(val label: String) {
    AUTO("Automático (USB / Fone)"),
    USB_ONLY("Interface USB (Momix)"),
    WIRED_OR_SPEAKER("Fone / Alto-falante S25")
}

class MainActivity : ComponentActivity() {

    private var deviceCallback: AudioDeviceCallback? = null
    private val hardwareRefreshTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                hardwareRefreshTrigger.intValue++
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                hardwareRefreshTrigger.intValue++
            }
        }
        deviceCallback = cb
        audioManager.registerAudioDeviceCallback(cb, null)

        setContent {
            MaterialTheme(colorScheme = StageDarkColorScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = BgAmoled) {
                    StageReaperApp(
                        hardwareTrigger = hardwareRefreshTrigger.intValue,
                        onForceRescan = { hardwareRefreshTrigger.intValue++ },
                        onExitCompletely = { exitApplicationCompletely() }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        deviceCallback?.let { audioManager.unregisterAudioDeviceCallback(it) }
        super.onDestroy()
    }

    private fun exitApplicationCompletely() {
        try {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            StageAudioService.stopAll(this)
            if (NativeAudioBridge.isNativeLoaded) {
                if (NativeAudioBridge.nativeIsRecording()) {
                    NativeAudioBridge.nativeStopRecording()
                }
                NativeAudioBridge.nativeStopEngine()
            }
        } catch (_: Exception) {
        }
        finishAffinity()
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}

@Composable
fun StageReaperApp(
    hardwareTrigger: Int,
    onForceRescan: () -> Unit,
    onExitCompletely: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("stagereaper_prefs_v3", Context.MODE_PRIVATE) }

    // Estado persistente do Workspace
    var workspace by remember {
        mutableStateOf(StageWorkspace.fromJsonString(prefs.getString("workspace_json", null)))
    }
    fun updateWorkspace(newWs: StageWorkspace) {
        workspace = newWs
        prefs.edit().putString("workspace_json", newWs.toJsonString()).apply()
    }

    val activeBand = workspace.bands.firstOrNull { it.id == workspace.activeBandId } ?: workspace.bands.first()
    val activeSong = activeBand.songs.firstOrNull { it.id == workspace.activeSongId } ?: activeBand.songs.firstOrNull()

    // Permissão de microfone
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPermission = granted
        onForceRescan()
    }
    LaunchedEffect(Unit) {
        if (!hasMicPermission) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Solicita notificação em segundo plano se necessário
        }
    }

    // Navegação & Submenus
    var currentTab by remember { mutableStateOf(StageTab.PALCO) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showBandDialog by remember { mutableStateOf(false) }
    var showAudioDiagDialog by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var showTimeSigDialog by remember { mutableStateOf(false) }
    var showVsLibraryDialog by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<SetlistSong?>(null) }
    var editingTakeFile by remember { mutableStateOf<File?>(null) }

    // Hardware & Roteamento
    var inputMode by remember { mutableStateOf(InputModeChoice.AUTO) }
    var outputMode by remember { mutableStateOf(OutputModeChoice.AUTO) }
    var usbInDevice by remember { mutableStateOf<AudioDeviceInfo?>(null) }
    var usbOutDevice by remember { mutableStateOf<AudioDeviceInfo?>(null) }
    var wiredOutDevice by remember { mutableStateOf<AudioDeviceInfo?>(null) }
    var isBluetoothConnected by remember { mutableStateOf(false) }

    // Estados de Áudio & Mixer
    var monoMirror by remember { mutableStateOf(true) }
    var monitorActive by remember { mutableStateOf(false) } // Desligado por padrão (Joyo Momix já tem retorno direto)
    var monitorGain by remember { mutableFloatStateOf(0.85f) }
    var inputTrimDb by remember { mutableFloatStateOf(0f) }
    var masterVolume by remember { mutableFloatStateOf(1.0f) }
    var panicMute by remember { mutableStateOf(false) }

    var activePresetId by remember { mutableStateOf("direto") }
    var hpfEnabled by remember { mutableStateOf(false) }
    var hpfFreq by remember { mutableFloatStateOf(60f) }
    var eqLowDb by remember { mutableFloatStateOf(0f) }
    var eqMidDb by remember { mutableFloatStateOf(0f) }
    var eqHighDb by remember { mutableFloatStateOf(0f) }
    var gateEnabled by remember { mutableStateOf(false) }
    var gateThreshDb by remember { mutableFloatStateOf(-50f) }
    var compEnabled by remember { mutableStateOf(false) }
    var compThreshDb by remember { mutableFloatStateOf(-16f) }
    var compRatio by remember { mutableFloatStateOf(3.0f) }
    var limiterEnabled by remember { mutableStateOf(true) }
    var limiterCeilDb by remember { mutableFloatStateOf(-1.5f) }

    // Metrônomo
    var clickActive by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(activeSong?.bpm ?: 120f) }
    var beatsPerBar by remember { mutableIntStateOf(activeSong?.timeSigNum ?: 4) }
    var timeSigDen by remember { mutableIntStateOf(activeSong?.timeSigDen ?: 4) }
    var subdivision by remember { mutableIntStateOf(1) }
    var clickVolume by remember { mutableFloatStateOf(0.85f) }
    var clickRoute by remember { mutableIntStateOf(3) } // 0=Mudo, 1=L, 2=R, 3=L+R
    val tapTimes = remember { mutableStateListOf<Long>() }

    // VS Player
    var loadedVsItem by remember { mutableStateOf<VsTrackItem?>(null) }
    var vsPlaying by remember { mutableStateOf(false) }
    var vsVolume by remember { mutableFloatStateOf(0.85f) }
    var vsSpeed by remember { mutableFloatStateOf(1.0f) }
    var vsRoute by remember { mutableIntStateOf(3) } // 0=Mudo, 1=L, 2=R, 3=L+R
    var vsLoopEnabled by remember { mutableStateOf(false) }
    var vsLoopStartSec by remember { mutableFloatStateOf(0f) }
    var vsLoopEndSec by remember { mutableFloatStateOf(0f) }
    var vsPositionSec by remember { mutableFloatStateOf(0f) }
    var vsDurationSec by remember { mutableFloatStateOf(0f) }
    var isImportingVs by remember { mutableStateOf(false) }
    var importStatusText by remember { mutableStateOf("") }

    // Letra & Karaokê
    var karaokeFullScreen by remember { mutableStateOf(false) }
    var autoScrollSpeed by remember { mutableIntStateOf(0) } // 0=Off, 1=Lento, 2=Médio, 3=Rápido
    var voiceSensorEnabled by remember { mutableStateOf(false) }

    // Afinador & Diapasão
    var tunerSubMode by remember { mutableIntStateOf(2) } // 1=Cordas, 2=Bateria
    var drumTargetHz by remember { mutableFloatStateOf(196f) }
    var drumTargetLabel by remember { mutableStateOf("Caixa G3 (196 Hz)") }
    var refToneActive by remember { mutableStateOf(false) }
    var refToneFreq by remember { mutableFloatStateOf(196f) }

    // Gravação
    var isRecording by remember { mutableStateOf(false) }
    var recQualityMode by remember { mutableIntStateOf(1) } // 0=Estúdio 24-bit, 1=Show 16-bit, 2=Rascunho Mono
    var recChapterMinutes by remember { mutableIntStateOf(30) }
    var recInputOn by remember { mutableStateOf(true) }
    var recVsOn by remember { mutableStateOf(false) }
    var recClickOn by remember { mutableStateOf(false) }
    var recElapsedSec by remember { mutableIntStateOf(0) }
    var recChapter by remember { mutableIntStateOf(1) }
    var recordingsVersion by remember { mutableIntStateOf(0) }

    // Telemetria em Tempo Real
    var peakDb by remember { mutableFloatStateOf(-96f) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var currentBeat by remember { mutableIntStateOf(1) }
    var detectedPitchHz by remember { mutableFloatStateOf(0f) }
    var vocalLevel by remember { mutableFloatStateOf(0f) }
    var isCountInActive by remember { mutableStateOf(false) }
    var latencyMs by remember { mutableFloatStateOf(12f) }
    var activeSampleRate by remember { mutableIntStateOf(48000) }

    // Determina se precisa abrir captura de áudio (economia + sem eco + sem perfil telefone BT)
    val needsInputStream = hasMicPermission &&
        inputMode != InputModeChoice.MUTED &&
        (monitorActive || isRecording || currentTab == StageTab.AFINADOR || voiceSensorEnabled)

    // Detecta dispositivos USB / Fone / BT e inicializa motor C++
    LaunchedEffect(hardwareTrigger, inputMode, outputMode, needsInputStream, hasMicPermission) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val inputs = am.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val foundUsbIn = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val foundUsbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val foundWiredOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }
        val foundBt = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }

        usbInDevice = foundUsbIn
        usbOutDevice = foundUsbOut
        wiredOutDevice = foundWiredOut
        isBluetoothConnected = foundBt

        val selectedInId = when (inputMode) {
            InputModeChoice.MUTED -> 0
            InputModeChoice.USB_ONLY -> foundUsbIn?.id ?: 0
            InputModeChoice.INTERNAL_MIC -> inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }?.id ?: 0
            InputModeChoice.AUTO -> foundUsbIn?.id ?: 0
        }

        val selectedOutId = when (outputMode) {
            OutputModeChoice.USB_ONLY -> foundUsbOut?.id ?: 0
            OutputModeChoice.WIRED_OR_SPEAKER -> foundWiredOut?.id ?: 0
            OutputModeChoice.AUTO -> foundUsbOut?.id ?: (foundWiredOut?.id ?: 0)
        }

        val isOutUsb = (outputMode == OutputModeChoice.USB_ONLY && foundUsbOut != null) ||
            (outputMode == OutputModeChoice.AUTO && foundUsbOut != null)

        // Se plugou USB agora, garante retorno digital mudo para não dar eco sobre a Momix
        if (isOutUsb && !monitorActive && NativeAudioBridge.isNativeLoaded) {
            NativeAudioBridge.nativeSetMonitorInputMute(true)
        }

        if (NativeAudioBridge.isNativeLoaded) {
            val openIn = needsInputStream && (inputMode != InputModeChoice.USB_ONLY || foundUsbIn != null)
            NativeAudioBridge.nativeStartEngine(
                inDeviceId = selectedInId,
                inEnabled = openIn,
                outDeviceId = selectedOutId,
                outEnabled = true,
                isOutputUsb = isOutUsb
            )
            activeSampleRate = NativeAudioBridge.nativeGetActiveSampleRate()
            latencyMs = NativeAudioBridge.nativeGetEstimatedLatencyMs()

            // Reaplica parâmetros DSP
            NativeAudioBridge.nativeSetMonoInputMirror(monoMirror)
            NativeAudioBridge.nativeSetInputTrimDb(inputTrimDb)
            NativeAudioBridge.nativeSetMonitorInputMute(!monitorActive)
            NativeAudioBridge.nativeSetMonitorGain(monitorGain)
            NativeAudioBridge.nativeSetMasterVolume(masterVolume)
            NativeAudioBridge.nativeSetPanicMute(panicMute)
            NativeAudioBridge.nativeSetHpf(hpfEnabled, hpfFreq)
            NativeAudioBridge.nativeSetEq3Band(true, eqLowDb, eqMidDb, eqHighDb)
            NativeAudioBridge.nativeSetNoiseGate(gateEnabled, gateThreshDb, 120f)
            NativeAudioBridge.nativeSetCompressor(compEnabled, compThreshDb, compRatio, 2f)
            NativeAudioBridge.nativeSetOutputLimiter(limiterEnabled, limiterCeilDb)
            NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
            NativeAudioBridge.nativeSetTimeSignatureDenominator(timeSigDen)
            NativeAudioBridge.nativeSetClickRoute(clickRoute)
            NativeAudioBridge.nativeSetVsRoute(vsRoute)
            NativeAudioBridge.nativeSetVsVolume(vsVolume)
            NativeAudioBridge.nativeSetVsSpeed(vsSpeed)
            NativeAudioBridge.nativeSetTunerMode(if (currentTab == StageTab.AFINADOR) tunerSubMode else 0)
            NativeAudioBridge.nativeSetReferenceTone(refToneActive, refToneFreq)
        }
    }

    // Atualiza modo do afinador ao trocar de aba
    LaunchedEffect(currentTab, tunerSubMode) {
        if (NativeAudioBridge.isNativeLoaded) {
            NativeAudioBridge.nativeSetTunerMode(if (currentTab == StageTab.AFINADOR) tunerSubMode else 0)
        }
        // Mantém tela sempre acesa no Palco ou Setlist
        val activity = context as? ComponentActivity
        if (currentTab == StageTab.PALCO || currentTab == StageTab.SETLIST) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Carrega música ativa do Setlist automaticamente
    LaunchedEffect(activeSong?.id) {
        val song = activeSong ?: return@LaunchedEffect
        bpm = song.bpm
        beatsPerBar = song.timeSigNum
        timeSigDen = song.timeSigDen
        if (NativeAudioBridge.isNativeLoaded) {
            NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
            NativeAudioBridge.nativeSetTimeSignatureDenominator(timeSigDen)
        }

        val linkedVs = activeBand.vsLibrary.firstOrNull { it.id == song.vsTrackId }
        if (linkedVs != null && linkedVs.id != loadedVsItem?.id) {
            val res = UniversalVsAudioLoader.decodeFromPath(linkedVs.filePath)
            res.onSuccess { dec ->
                loadedVsItem = linkedVs
                vsDurationSec = dec.durationSec
                vsPositionSec = 0f
                vsLoopStartSec = 0f
                vsLoopEndSec = dec.durationSec
                if (NativeAudioBridge.isNativeLoaded) {
                    NativeAudioBridge.nativeLoadVsTrack(dec.stereoPcm, dec.numFrames, dec.sampleRate)
                }
            }
        }
    }

    // Serviço em 2º plano quando houver áudio/gravação ativa
    LaunchedEffect(isRecording, clickActive, vsPlaying, monitorActive) {
        if (isRecording || clickActive || vsPlaying || monitorActive) {
            val statusMsg = when {
                isRecording -> "Gravando WAV • Capítulo $recChapter"
                vsPlaying -> "Tocando VS • ${loadedVsItem?.title ?: "Faixa"}"
                clickActive -> "Metrônomo Ativo • ${bpm.toInt()} BPM"
                else -> "Monitoramento Ao Vivo Ativo"
            }
            StageAudioService.updateForegroundState(
                context = context,
                title = "StageReaper • ${activeBand.name}",
                subtitle = statusMsg,
                usesMic = needsInputStream
            )
        } else {
            StageAudioService.stopAll(context)
        }
    }

    // Loop de telemetria (~30 fps)
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            delay(33L)
            if (NativeAudioBridge.isNativeLoaded) {
                peakDb = NativeAudioBridge.nativeGetInputPeakDb()
                grDb = NativeAudioBridge.nativeGetGainReductionDb()
                currentBeat = NativeAudioBridge.nativeGetCurrentBeat()
                detectedPitchHz = NativeAudioBridge.nativeGetDetectedPitchHz()
                vocalLevel = NativeAudioBridge.nativeGetVocalActivityLevel()
                vsPositionSec = NativeAudioBridge.nativeGetVsPositionSec()
                vsPlaying = NativeAudioBridge.nativeIsVsPlaying()
                isCountInActive = NativeAudioBridge.nativeIsCountInActive()
                isRecording = NativeAudioBridge.nativeIsRecording()
                recChapter = NativeAudioBridge.nativeGetCurrentChapter()
            }
            tick++
            if (tick >= 30) {
                tick = 0
                if (isRecording) recElapsedSec++ else recElapsedSec = 0
            }
        }
    }

    // Seletor de arquivo de VS
    val vsPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isImportingVs = true
            importStatusText = "Lendo arquivo..."
            val result = UniversalVsAudioLoader.importAndDecode(context, uri) { msg ->
                importStatusText = msg
            }
            isImportingVs = false
            result.fold(
                onSuccess = { (newItem, decoded) ->
                    val updatedBand = activeBand.copy(vsLibrary = listOf(newItem) + activeBand.vsLibrary)
                    val updatedBands = workspace.bands.map { if (it.id == activeBand.id) updatedBand else it }
                    updateWorkspace(workspace.copy(bands = updatedBands))

                    loadedVsItem = newItem
                    vsDurationSec = decoded.durationSec
                    vsPositionSec = 0f
                    vsLoopStartSec = 0f
                    vsLoopEndSec = decoded.durationSec
                    if (NativeAudioBridge.isNativeLoaded) {
                        NativeAudioBridge.nativeLoadVsTrack(decoded.stereoPcm, decoded.numFrames, decoded.sampleRate)
                    }
                    Toast.makeText(context, "VS carregado: ${newItem.title} (${newItem.formatInfo})", Toast.LENGTH_SHORT).show()
                },
                onFailure = { err ->
                    Toast.makeText(context, err.message ?: "Erro ao decodificar VS.", Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Modo Play Karaokê em Tela Cheia
    if (karaokeFullScreen && activeSong != null) {
        KaraokeFullScreenDialog(
            song = activeSong,
            bpm = bpm,
            currentBeat = currentBeat,
            beatsPerBar = beatsPerBar,
            clickActive = clickActive,
            vsPlaying = vsPlaying,
            vsPositionSec = vsPositionSec,
            autoScrollSpeed = autoScrollSpeed,
            voiceSensorEnabled = voiceSensorEnabled,
            vocalLevel = vocalLevel,
            onToggleClick = {
                clickActive = !clickActive
                if (NativeAudioBridge.isNativeLoaded) {
                    NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
                }
            },
            onToggleVs = {
                val next = !vsPlaying
                vsPlaying = next
                if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetVsPlayback(next)
            },
            onCycleScrollSpeed = { autoScrollSpeed = (autoScrollSpeed + 1) % 4 },
            onToggleVoiceSensor = { voiceSensorEnabled = !voiceSensorEnabled },
            onClose = { karaokeFullScreen = false }
        )
    }

    Scaffold(
        containerColor = BgAmoled,
        topBar = {
            StageTopHeader(
                profile = workspace.profile,
                band = activeBand,
                hasUsb = (usbInDevice != null || usbOutDevice != null),
                isRecording = isRecording,
                recElapsedSec = recElapsedSec,
                panicMute = panicMute,
                onOpenProfile = { showProfileDialog = true },
                onOpenBands = { showBandDialog = true },
                onOpenAudioDiag = { showAudioDiagDialog = true },
                onTogglePanic = {
                    panicMute = !panicMute
                    if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetPanicMute(panicMute)
                },
                onClickExit = { showExitConfirm = true }
            )
        },
        bottomBar = {
            if (!isLandscape) {
                StageBottomNavBar(currentTab = currentTab, onSelectTab = { currentTab = it })
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isLandscape) {
                StageSideNavRail(currentTab = currentTab, onSelectTab = { currentTab = it })
            }

            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (currentTab) {
                    StageTab.PALCO -> PalcoTabScreen(
                        isLandscape = isLandscape,
                        activeSong = activeSong,
                        bpm = bpm,
                        beatsPerBar = beatsPerBar,
                        timeSigDen = timeSigDen,
                        currentBeat = currentBeat,
                        clickActive = clickActive,
                        clickVolume = clickVolume,
                        clickRoute = clickRoute,
                        onChangeBpm = { newBpm ->
                            bpm = newBpm.coerceIn(30f, 320f)
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
                            }
                        },
                        onTapTempo = {
                            val now = SystemClock.elapsedRealtime()
                            if (tapTimes.isNotEmpty() && now - tapTimes.last() > 2200L) tapTimes.clear()
                            tapTimes.add(now)
                            if (tapTimes.size > 6) tapTimes.removeAt(0)
                            if (tapTimes.size >= 2) {
                                val diffs = tapTimes.zipWithNext { a, b -> b - a }
                                val avgMs = diffs.average()
                                if (avgMs > 180.0) {
                                    bpm = (60000.0 / avgMs).toFloat().coerceIn(30f, 320f)
                                    if (NativeAudioBridge.isNativeLoaded) {
                                        NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
                                    }
                                }
                            }
                        },
                        onAlignBeatOne = {
                            if (NativeAudioBridge.isNativeLoaded) {
                                if (!clickActive) {
                                    clickActive = true
                                    NativeAudioBridge.nativeSetMetronome(true, bpm, beatsPerBar, subdivision, true, clickVolume)
                                }
                                NativeAudioBridge.nativeAlignBeatOneNow()
                            }
                        },
                        onToggleClick = {
                            clickActive = !clickActive
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
                            }
                        },
                        onNudgeMs = { ms ->
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeNudgeMetronomeMs(ms)
                        },
                        onChangeClickVol = { v ->
                            clickVolume = v
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
                            }
                        },
                        onChangeClickRoute = { r ->
                            clickRoute = r
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetClickRoute(r)
                        },
                        onOpenTimeSig = { showTimeSigDialog = true },
                        loadedVs = loadedVsItem,
                        vsLibraryCount = activeBand.vsLibrary.size,
                        vsPlaying = vsPlaying,
                        isCountInActive = isCountInActive,
                        vsPositionSec = vsPositionSec,
                        vsDurationSec = vsDurationSec,
                        vsVolume = vsVolume,
                        vsSpeed = vsSpeed,
                        vsRoute = vsRoute,
                        vsLoopEnabled = vsLoopEnabled,
                        onOpenVsLibrary = { showVsLibraryDialog = true },
                        onToggleVsPlay = {
                            if (loadedVsItem == null) {
                                showVsLibraryDialog = true
                            } else {
                                val next = !vsPlaying
                                vsPlaying = next
                                if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetVsPlayback(next)
                            }
                        },
                        onStartCountIn = {
                            if (loadedVsItem == null) {
                                showVsLibraryDialog = true
                            } else if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeStartVsWithCountIn()
                            }
                        },
                        onSeekVs = { sec ->
                            vsPositionSec = sec
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSeekVsSeconds(sec)
                        },
                        onChangeVsVol = { v ->
                            vsVolume = v
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetVsVolume(v)
                        },
                        onChangeVsSpeed = { sp ->
                            vsSpeed = sp
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetVsSpeed(sp)
                        },
                        onChangeVsRoute = { r ->
                            vsRoute = r
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetVsRoute(r)
                        },
                        onToggleVsLoop = {
                            vsLoopEnabled = !vsLoopEnabled
                            val end = if (vsLoopEndSec > 0.5f) vsLoopEndSec else vsDurationSec
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetVsLoop(vsLoopEnabled, vsLoopStartSec, end)
                            }
                        },
                        onSendMediaKey = { keyCode ->
                            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
                        },
                        onOpenSpotify = {
                            val launch = context.packageManager.getLaunchIntentForPackage("com.spotify.music")
                            if (launch != null) {
                                context.startActivity(launch)
                            } else {
                                Toast.makeText(context, "Spotify não instalado neste aparelho.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        autoScrollSpeed = autoScrollSpeed,
                        voiceSensorEnabled = voiceSensorEnabled,
                        vocalLevel = vocalLevel,
                        onCycleScrollSpeed = { autoScrollSpeed = (autoScrollSpeed + 1) % 4 },
                        onToggleVoiceSensor = { voiceSensorEnabled = !voiceSensorEnabled },
                        onOpenKaraokeFullScreen = {
                            if (activeSong != null) karaokeFullScreen = true
                        }
                    )

                    StageTab.MIXER -> MixerTabScreen(
                        isLandscape = isLandscape,
                        hasUsb = (usbInDevice != null || usbOutDevice != null),
                        isBluetooth = isBluetoothConnected,
                        latencyMs = latencyMs,
                        sampleRate = activeSampleRate,
                        peakDb = peakDb,
                        grDb = grDb,
                        monoMirror = monoMirror,
                        monitorActive = monitorActive,
                        monitorGain = monitorGain,
                        inputTrimDb = inputTrimDb,
                        masterVolume = masterVolume,
                        panicMute = panicMute,
                        activePresetId = activePresetId,
                        hpfEnabled = hpfEnabled,
                        hpfFreq = hpfFreq,
                        eqLowDb = eqLowDb,
                        eqMidDb = eqMidDb,
                        eqHighDb = eqHighDb,
                        gateEnabled = gateEnabled,
                        gateThreshDb = gateThreshDb,
                        compEnabled = compEnabled,
                        compThreshDb = compThreshDb,
                        compRatio = compRatio,
                        limiterEnabled = limiterEnabled,
                        limiterCeilDb = limiterCeilDb,
                        onToggleMonitor = {
                            if (!monitorActive && usbOutDevice == null && wiredOutDevice == null) {
                                Toast.makeText(
                                    context,
                                    "Atenção: Sem fone ou USB conectado, o retorno pode dar microfonia!",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            monitorActive = !monitorActive
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetMonitorInputMute(!monitorActive)
                            }
                        },
                        onChangeMonitorGain = { g ->
                            monitorGain = g
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetMonitorGain(g)
                        },
                        onToggleMonoMirror = {
                            monoMirror = !monoMirror
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetMonoInputMirror(monoMirror)
                        },
                        onChangeTrim = { db ->
                            inputTrimDb = db
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetInputTrimDb(db)
                        },
                        onChangeMasterVol = { g ->
                            masterVolume = g
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetMasterVolume(g)
                        },
                        onTogglePanic = {
                            panicMute = !panicMute
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetPanicMute(panicMute)
                        },
                        onApplyPreset = { p ->
                            activePresetId = p.id
                            hpfEnabled = p.hpfEnabled
                            hpfFreq = p.hpfFreq
                            eqLowDb = p.eqLowDb
                            eqMidDb = p.eqMidDb
                            eqHighDb = p.eqHighDb
                            gateEnabled = p.gateEnabled
                            gateThreshDb = p.gateThreshDb
                            compEnabled = p.compEnabled
                            compThreshDb = p.compThreshDb
                            compRatio = p.compRatio
                            limiterEnabled = p.limiterEnabled
                            limiterCeilDb = p.limiterCeilingDb
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetHpf(hpfEnabled, hpfFreq)
                                NativeAudioBridge.nativeSetEq3Band(true, eqLowDb, eqMidDb, eqHighDb)
                                NativeAudioBridge.nativeSetNoiseGate(gateEnabled, gateThreshDb, 120f)
                                NativeAudioBridge.nativeSetCompressor(compEnabled, compThreshDb, compRatio, 2f)
                                NativeAudioBridge.nativeSetOutputLimiter(limiterEnabled, limiterCeilDb)
                            }
                        },
                        onChangeEq3Band = { l, m, h ->
                            activePresetId = "custom"
                            eqLowDb = l
                            eqMidDb = m
                            eqHighDb = h
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetEq3Band(true, l, m, h)
                        },
                        onToggleHpf = {
                            hpfEnabled = !hpfEnabled
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetHpf(hpfEnabled, hpfFreq)
                        },
                        onChangeHpfFreq = { f ->
                            hpfFreq = f
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetHpf(hpfEnabled, f)
                        },
                        onToggleGate = {
                            gateEnabled = !gateEnabled
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetNoiseGate(gateEnabled, gateThreshDb, 120f)
                        },
                        onToggleComp = {
                            compEnabled = !compEnabled
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetCompressor(compEnabled, compThreshDb, compRatio, 2f)
                        },
                        onToggleLimiter = {
                            limiterEnabled = !limiterEnabled
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetOutputLimiter(limiterEnabled, limiterCeilDb)
                        }
                    )

                    StageTab.SETLIST -> SetlistTabScreen(
                        band = activeBand,
                        activeSongId = activeSong?.id,
                        recordingsMeta = workspace.recordingsMeta,
                        onSelectSong = { song ->
                            updateWorkspace(workspace.copy(activeSongId = song.id))
                            currentTab = StageTab.PALCO
                        },
                        onEditSong = { song -> editingSong = song },
                        onAddNewSong = {
                            val newSong = SetlistSong(
                                title = "Nova Música ${activeBand.songs.size + 1}",
                                artist = activeBand.name,
                                bpm = 120f
                            )
                            val updatedBand = activeBand.copy(songs = activeBand.songs + newSong)
                            val updatedBands = workspace.bands.map { if (it.id == activeBand.id) updatedBand else it }
                            updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = newSong.id))
                            editingSong = newSong
                        }
                    )

                    StageTab.AFINADOR -> AfinadorTabScreen(
                        isLandscape = isLandscape,
                        hasUsb = (usbInDevice != null),
                        tunerSubMode = tunerSubMode,
                        detectedHz = detectedPitchHz,
                        drumTargetHz = drumTargetHz,
                        drumTargetLabel = drumTargetLabel,
                        refToneActive = refToneActive,
                        refToneFreq = refToneFreq,
                        onSelectSubMode = { mode ->
                            tunerSubMode = mode
                            if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeSetTunerMode(mode)
                        },
                        onSelectDrumTarget = { label, hz ->
                            drumTargetLabel = label
                            drumTargetHz = hz
                        },
                        onToggleRefTone = { freq ->
                            if (refToneActive && abs(refToneFreq - freq) < 0.5f) {
                                refToneActive = false
                            } else {
                                refToneFreq = freq
                                refToneActive = true
                            }
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetReferenceTone(refToneActive, refToneFreq)
                            }
                        }
                    )

                    StageTab.GRAVAR -> GravarTabScreen(
                        context = context,
                        band = activeBand,
                        isRecording = isRecording,
                        recElapsedSec = recElapsedSec,
                        recChapter = recChapter,
                        recQualityMode = recQualityMode,
                        recChapterMinutes = recChapterMinutes,
                        recInputOn = recInputOn,
                        recVsOn = recVsOn,
                        recClickOn = recClickOn,
                        recordingsMeta = workspace.recordingsMeta,
                        recordingsVersion = recordingsVersion,
                        onSelectQuality = { q -> recQualityMode = q },
                        onSelectChapterMin = { m -> recChapterMinutes = m },
                        onToggleMatrix = { inOn, vsOn, clkOn ->
                            recInputOn = inOn
                            recVsOn = vsOn
                            recClickOn = clkOn
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetRecordMatrix(inOn, 1.0f, vsOn, 0.8f, clkOn, 0.35f)
                            }
                        },
                        onStartRec = {
                            if (recInputOn && !hasMicPermission) {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@GravarTabScreen
                            }
                            val dir = RecordingStorageHelper.getRecordingsDir(context)
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                            val safeBand = activeBand.name.replace(Regex("[^a-zA-Z0-9]"), "_").ifBlank { "Stage" }
                            val base = "${safeBand}_$stamp"
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSetRecordMatrix(recInputOn, 1.0f, recVsOn, 0.8f, recClickOn, 0.35f)
                                val ok = NativeAudioBridge.nativeStartRecording(dir.absolutePath, base, recChapterMinutes, recQualityMode)
                                if (ok) {
                                    isRecording = true
                                    recElapsedSec = 0
                                } else {
                                    Toast.makeText(context, "Falha ao iniciar arquivo WAV.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onSplitChapter = {
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeSplitNewChapter()
                                recordingsVersion++
                            }
                        },
                        onStopRec = {
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeStopRecording()
                                isRecording = false
                                recordingsVersion++
                            }
                        },
                        onPromoteToVs = { file ->
                            scope.launch {
                                val res = UniversalVsAudioLoader.decodeFromPath(file.absolutePath)
                                res.fold(
                                    onSuccess = { dec ->
                                        val newItem = VsTrackItem(
                                            title = file.nameWithoutExtension,
                                            filePath = file.absolutePath,
                                            durationSec = dec.durationSec,
                                            sampleRate = dec.sampleRate,
                                            formatInfo = dec.formatInfo
                                        )
                                        val updatedBand = activeBand.copy(vsLibrary = listOf(newItem) + activeBand.vsLibrary)
                                        val updatedBands = workspace.bands.map { if (it.id == activeBand.id) updatedBand else it }
                                        updateWorkspace(workspace.copy(bands = updatedBands))
                                        loadedVsItem = newItem
                                        vsDurationSec = dec.durationSec
                                        vsPositionSec = 0f
                                        if (NativeAudioBridge.isNativeLoaded) {
                                            NativeAudioBridge.nativeLoadVsTrack(dec.stereoPcm, dec.numFrames, dec.sampleRate)
                                        }
                                        Toast.makeText(context, "Enviado para Biblioteca de VS!", Toast.LENGTH_SHORT).show()
                                    },
                                    onFailure = {
                                        Toast.makeText(context, "Não foi possível carregar este WAV como VS.", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        },
                        onEditTakeMeta = { file -> editingTakeFile = file },
                        onDeleteTake = { file ->
                            file.delete()
                            val cleanMeta = workspace.recordingsMeta.filterNot { it.fileName == file.name }
                            updateWorkspace(workspace.copy(recordingsMeta = cleanMeta))
                            recordingsVersion++
                        }
                    )
                }
            }
        }
    }

    // --- SUBMENUS E DIÁLOGOS ---

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            containerColor = CardSurface,
            title = { Text("Encerrar StageReaper?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Isso vai salvar qualquer gravação em andamento, desligar o motor C++ de áudio e fechar o app para economizar bateria.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { onExitCompletely() },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed, contentColor = Color.White)
                ) {
                    Text("Sair Agora", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) {
                    Text("Cancelar", color = StageCyan)
                }
            }
        )
    }

    if (showAudioDiagDialog) {
        AudioDiagnosticDialog(
            hasUsbIn = usbInDevice != null,
            hasUsbOut = usbOutDevice != null,
            usbProductName = usbOutDevice?.productName?.toString() ?: usbInDevice?.productName?.toString() ?: "Joyo Momix / USB Audio",
            hasWired = wiredOutDevice != null,
            isBluetooth = isBluetoothConnected,
            sampleRate = activeSampleRate,
            latencyMs = latencyMs,
            detectedChannels = if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeGetDetectedInputChannels() else 0,
            inputMode = inputMode,
            outputMode = outputMode,
            onSelectInputMode = { inputMode = it },
            onSelectOutputMode = { outputMode = it },
            onRescan = onForceRescan,
            onDismiss = { showAudioDiagDialog = false }
        )
    }

    if (showProfileDialog) {
        ProfileAndBackupDialog(
            profile = workspace.profile,
            workspaceJson = workspace.toJsonString(),
            onSaveProfile = { newProf ->
                updateWorkspace(workspace.copy(profile = newProf))
                showProfileDialog = false
            },
            onRestoreJson = { json ->
                val restored = StageWorkspace.fromJsonString(json)
                updateWorkspace(restored)
                showProfileDialog = false
                Toast.makeText(context, "Backup restaurado com sucesso!", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showProfileDialog = false }
        )
    }

    if (showBandDialog) {
        BandManagerDialog(
            bands = workspace.bands,
            activeBandId = activeBand.id,
            onSelectBand = { bId ->
                val targetBand = workspace.bands.first { it.id == bId }
                updateWorkspace(workspace.copy(activeBandId = bId, activeSongId = targetBand.songs.firstOrNull()?.id))
                showBandDialog = false
            },
            onCreateBand = { name ->
                val newBand = BandProfile(name = name)
                updateWorkspace(workspace.copy(bands = workspace.bands + newBand, activeBandId = newBand.id, activeSongId = null))
                showBandDialog = false
            },
            onDeleteBand = { bId ->
                if (workspace.bands.size > 1) {
                    val remaining = workspace.bands.filterNot { it.id == bId }
                    updateWorkspace(workspace.copy(bands = remaining, activeBandId = remaining.first().id))
                }
            },
            onDismiss = { showBandDialog = false }
        )
    }

    if (showTimeSigDialog) {
        TimeSignatureDialog(
            currentNum = beatsPerBar,
            currentDen = timeSigDen,
            currentSub = subdivision,
            onApply = { n, d, s ->
                beatsPerBar = n
                timeSigDen = d
                subdivision = s
                if (NativeAudioBridge.isNativeLoaded) {
                    NativeAudioBridge.nativeSetMetronome(clickActive, bpm, beatsPerBar, subdivision, true, clickVolume)
                    NativeAudioBridge.nativeSetTimeSignatureDenominator(timeSigDen)
                }
                showTimeSigDialog = false
            },
            onDismiss = { showTimeSigDialog = false }
        )
    }

    if (showVsLibraryDialog) {
        VsLibraryDialog(
            vsList = activeBand.vsLibrary,
            loadedVsId = loadedVsItem?.id,
            isImporting = isImportingVs,
            importStatus = importStatusText,
            onImportClick = { vsPickerLauncher.launch(arrayOf("audio/*", "*/*")) },
            onSelectTrack = { item ->
                scope.launch {
                    val res = UniversalVsAudioLoader.decodeFromPath(item.filePath)
                    res.fold(
                        onSuccess = { dec ->
                            loadedVsItem = item
                            vsDurationSec = dec.durationSec
                            vsPositionSec = 0f
                            vsLoopStartSec = 0f
                            vsLoopEndSec = dec.durationSec
                            if (NativeAudioBridge.isNativeLoaded) {
                                NativeAudioBridge.nativeLoadVsTrack(dec.stereoPcm, dec.numFrames, dec.sampleRate)
                            }
                            showVsLibraryDialog = false
                        },
                        onFailure = { err ->
                            Toast.makeText(context, err.message ?: "Erro ao abrir VS.", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onDeleteTrack = { item ->
                File(item.filePath).delete()
                if (loadedVsItem?.id == item.id) {
                    loadedVsItem = null
                    if (NativeAudioBridge.isNativeLoaded) NativeAudioBridge.nativeUnloadVsTrack()
                }
                val updatedBand = activeBand.copy(vsLibrary = activeBand.vsLibrary.filterNot { it.id == item.id })
                val updatedBands = workspace.bands.map { if (it.id == activeBand.id) updatedBand else it }
                updateWorkspace(workspace.copy(bands = updatedBands))
            },
            onDismiss = { showVsLibraryDialog = false }
        )
    }

    editingSong?.let { songToEdit ->
        SongEditorDialog(
            song = songToEdit,
            vsLibrary = activeBand.vsLibrary,
            onSave = { updated ->
                val updatedSongs = activeBand.songs.map { if (it.id == updated.id) updated else it }
                val updatedBand = activeBand.copy(songs = updatedSongs)
                val updatedBands = workspace.bands.map { if (it.id == activeBand.id) updatedBand else it }
                updateWorkspace(workspace.copy(bands = updatedBands))
                editingSong = null
            },
            onDelete = {
                val updatedSongs = activeBand.songs.filterNot { it.id == songToEdit.id }
                val updatedBand = activeBand.copy(songs = updatedSongs)
                val updatedBands = workspace.bands.map { if (it.id == activeBand.id) updatedBand else it }
                updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = updatedSongs.firstOrNull()?.id))
                editingSong = null
            },
            onDismiss = { editingSong = null }
        )
    }

    editingTakeFile?.let { file ->
        val currentMeta = workspace.recordingsMeta.firstOrNull { it.fileName == file.name }
            ?: RecordingMetadata(fileName = file.name, customTitle = file.nameWithoutExtension)
        TakeMetadataDialog(
            file = file,
            meta = currentMeta,
            songs = activeBand.songs,
            onSave = { newMeta ->
                val others = workspace.recordingsMeta.filterNot { it.fileName == file.name }
                updateWorkspace(workspace.copy(recordingsMeta = others + newMeta))
                editingTakeFile = null
                recordingsVersion++
            },
            onDismiss = { editingTakeFile = null }
        )
    }
}

// ============================================================================
// TOP BAR & NAVEGAÇÃO
// ============================================================================

@Composable
private fun StageTopHeader(
    profile: MusicianProfile,
    band: BandProfile,
    hasUsb: Boolean,
    isRecording: Boolean,
    recElapsedSec: Int,
    panicMute: Boolean,
    onOpenProfile: () -> Unit,
    onOpenBands: () -> Unit,
    onOpenAudioDiag: () -> Unit,
    onTogglePanic: () -> Unit,
    onClickExit: () -> Unit
) {
    Surface(color = Color(0xFF0E141B), shadowElevation = 4.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar Perfil
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CardElevated)
                    .border(2.dp, StageCyan, CircleShape)
                    .clickable { onOpenProfile() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profile.name.take(2).uppercase(),
                    color = StageCyan,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    maxLines = 1
                )
            }

            Spacer(Modifier.width(10.dp))

            // Banda & Músico
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onOpenBands() }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${band.name} ▾",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${profile.name} • ${profile.instrument}",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isRecording) {
                Surface(
                    color = AlertRed,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = "● ${RecordingStorageHelper.formatDuration(recElapsedSec.toFloat())}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Selo Hardware Áudio (USB / S25)
            Surface(
                onClick = onOpenAudioDiag,
                color = if (hasUsb) SpotifyGreen.copy(alpha = 0.2f) else CardElevated,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (hasUsb) SpotifyGreen else BorderSubtle)
            ) {
                Text(
                    text = if (hasUsb) "USB" else "S25",
                    color = if (hasUsb) SpotifyGreen else TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.width(6.dp))

            // Botão Sair (Encerra motor + serviço)
            Surface(
                onClick = onClickExit,
                color = AlertRed.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, AlertRed.copy(alpha = 0.6f))
            ) {
                Text(
                    text = "Sair",
                    color = AlertRed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun StageBottomNavBar(currentTab: StageTab, onSelectTab: (StageTab) -> Unit) {
    NavigationBar(containerColor = Color(0xFF0E141B), tonalElevation = 6.dp) {
        StageTab.entries.forEach { tab ->
            val selected = tab == currentTab
            val activeColor = when (tab) {
                StageTab.GRAVAR -> AlertRed
                StageTab.PALCO -> SpotifyGreen
                else -> StageCyan
            }
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    StageTabVectorIcon(tab = tab, tint = if (selected) activeColor else TextSecondary)
                },
                label = {
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = activeColor,
                    selectedTextColor = activeColor,
                    indicatorColor = activeColor.copy(alpha = 0.16f),
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary
                )
            )
        }
    }
}

@Composable
private fun StageSideNavRail(currentTab: StageTab, onSelectTab: (StageTab) -> Unit) {
    NavigationRail(containerColor = Color(0xFF0E141B)) {
        StageTab.entries.forEach { tab ->
            val selected = tab == currentTab
            val activeColor = if (tab == StageTab.GRAVAR) AlertRed else SpotifyGreen
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = { StageTabVectorIcon(tab = tab, tint = if (selected) activeColor else TextSecondary) },
                label = { Text(tab.label, fontSize = 10.sp, maxLines = 1) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = activeColor,
                    selectedTextColor = activeColor,
                    indicatorColor = activeColor.copy(alpha = 0.18f),
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary
                )
            )
        }
    }
}

@Composable
private fun StageTabVectorIcon(tab: StageTab, tint: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val sw = 2.dp.toPx()
        when (tab) {
            StageTab.PALCO -> {
                val p = Path().apply {
                    moveTo(w * 0.28f, h * 0.18f)
                    lineTo(w * 0.82f, h * 0.50f)
                    lineTo(w * 0.28f, h * 0.82f)
                    close()
                }
                drawPath(p, color = tint)
            }
            StageTab.MIXER -> {
                for (i in 0..2) {
                    val x = w * (0.24f + i * 0.26f)
                    drawLine(tint, Offset(x, h * 0.15f), Offset(x, h * 0.85f), sw, StrokeCap.Round)
                    val knobY = h * (0.35f + (i % 2) * 0.30f)
                    drawCircle(tint, radius = 3.2.dp.toPx(), center = Offset(x, knobY))
                }
            }
            StageTab.SETLIST -> {
                for (i in 0..2) {
                    val y = h * (0.28f + i * 0.22f)
                    drawCircle(tint, radius = 1.8.dp.toPx(), center = Offset(w * 0.20f, y))
                    drawLine(tint, Offset(w * 0.34f, y), Offset(w * 0.84f, y), sw, StrokeCap.Round)
                }
            }
            StageTab.AFINADOR -> {
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.25f),
                    size = Size(w * 0.72f, h * 0.72f),
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.72f), Offset(w * 0.68f, h * 0.32f), sw, StrokeCap.Round)
            }
            StageTab.GRAVAR -> {
                drawCircle(tint, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.5f))
            }
        }
    }
}

// ============================================================================
// ABA 1: PALCO (METRÔNOMO + ALINHAR SPOTIFY + VS COMPLETO + LETRA/KARAOKÊ)
// ============================================================================

@Composable
private fun PalcoTabScreen(
    isLandscape: Boolean,
    activeSong: SetlistSong?,
    bpm: Float,
    beatsPerBar: Int,
    timeSigDen: Int,
    currentBeat: Int,
    clickActive: Boolean,
    clickVolume: Float,
    clickRoute: Int,
    onChangeBpm: (Float) -> Unit,
    onTapTempo: () -> Unit,
    onAlignBeatOne: () -> Unit,
    onToggleClick: () -> Unit,
    onNudgeMs: (Float) -> Unit,
    onChangeClickVol: (Float) -> Unit,
    onChangeClickRoute: (Int) -> Unit,
    onOpenTimeSig: () -> Unit,
    loadedVs: VsTrackItem?,
    vsLibraryCount: Int,
    vsPlaying: Boolean,
    isCountInActive: Boolean,
    vsPositionSec: Float,
    vsDurationSec: Float,
    vsVolume: Float,
    vsSpeed: Float,
    vsRoute: Int,
    vsLoopEnabled: Boolean,
    onOpenVsLibrary: () -> Unit,
    onToggleVsPlay: () -> Unit,
    onStartCountIn: () -> Unit,
    onSeekVs: (Float) -> Unit,
    onChangeVsVol: (Float) -> Unit,
    onChangeVsSpeed: (Float) -> Unit,
    onChangeVsRoute: (Int) -> Unit,
    onToggleVsLoop: () -> Unit,
    onSendMediaKey: (Int) -> Unit,
    onOpenSpotify: () -> Unit,
    autoScrollSpeed: Int,
    voiceSensorEnabled: Boolean,
    vocalLevel: Float,
    onCycleScrollSpeed: () -> Unit,
    onToggleVoiceSensor: () -> Unit,
    onOpenKaraokeFullScreen: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Metrônomo & Sincronia de Batida
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, if (clickActive) SpotifyGreen.copy(alpha = 0.5f) else BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "METRÔNOMO & COMPASSO",
                        color = StageCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    OutlinedButton(
                        onClick = onOpenTimeSig,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StageCyan.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Compasso $beatsPerBar/$timeSigDen ▾", color = StageCyan, fontSize = 12.sp, maxLines = 1)
                    }
                }

                // Bolinhas de Tempo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val visibleBeats = beatsPerBar.coerceAtMost(8)
                    for (b in 1..visibleBeats) {
                        val isNow = clickActive && (currentBeat == b)
                        val isFirst = b == 1
                        val bg = when {
                            isNow && isFirst -> SpotifyGreen
                            isNow -> StageCyan
                            else -> CardElevated
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(bg)
                                .border(1.5.dp, if (isFirst) SpotifyGreen else BorderSubtle, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$b",
                                color = if (isNow) Color.Black else TextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Linha BPM (- 120 +)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FilledTonalButton(
                        onClick = { onChangeBpm(bpm - 1f) },
                        modifier = Modifier.size(52.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("−", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${bpm.toInt()}",
                            color = TextPrimary,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1
                        )
                        Text("BPM", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = { onChangeBpm(bpm + 1f) },
                        modifier = Modifier.size(52.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                // Botões Largos (TAP | 1 ALINHAR | CLICK) — Nunca quebram texto
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onTapTempo,
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, StageCyan)
                    ) {
                        Text("TAP", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = onAlignBeatOne,
                        modifier = Modifier.weight(1.25f).height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, SpotifyGreen)
                    ) {
                        Text("1 (ALINHAR)", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = onToggleClick,
                        modifier = Modifier.weight(1.25f).height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (clickActive) SpotifyGreen else StageCyan,
                            contentColor = Color.Black
                        )
                    ) {
                        Text(
                            text = if (clickActive) "PARAR" else "CLICK",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Nudge + Saída Click (L / R / L+R)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { onNudgeMs(-15f) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("<< Atrasa", fontSize = 11.sp, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { onNudgeMs(15f) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Adianta >>", fontSize = 11.sp, maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    RouteSelectorChips(
                        prefix = "Click",
                        selectedRoute = clickRoute,
                        onSelectRoute = onChangeClickRoute
                    )
                }

                // Volume do Click
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Vol. Click", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.width(64.dp), maxLines = 1)
                    Slider(
                        value = clickVolume,
                        onValueChange = onChangeClickVol,
                        valueRange = 0f..1.3f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = SpotifyGreen, activeTrackColor = SpotifyGreen)
                    )
                    Text("${(clickVolume * 100).toInt()}%", color = TextPrimary, fontSize = 11.sp, modifier = Modifier.width(38.dp), textAlign = TextAlign.End)
                }
            }
        }

        // Card 2: Spotify / Áudio Externo
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Logo Spotify Canvas
                Canvas(modifier = Modifier.size(32.dp).clickable { onOpenSpotify() }) {
                    drawCircle(SpotifyGreen)
                    val sw = 2.2.dp.toPx()
                    drawArc(Color.Black, 200f, 140f, false, Offset(size.width * 0.22f, size.height * 0.30f), Size(size.width * 0.56f, size.height * 0.35f), style = Stroke(sw, cap = StrokeCap.Round))
                    drawArc(Color.Black, 200f, 140f, false, Offset(size.width * 0.26f, size.height * 0.44f), Size(size.width * 0.48f, size.height * 0.28f), style = Stroke(sw * 0.9f, cap = StrokeCap.Round))
                }
                Column(modifier = Modifier.weight(1f).clickable { onOpenSpotify() }) {
                    Text("Spotify / Áudio Externo", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                    Text("Use TAP + 1 (ALINHAR) para cravar a batida", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.height(38.dp)
                ) { Text("⏮", maxLines = 1) }
                Button(
                    onClick = { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(38.dp)
                ) { Text("⏯", fontWeight = FontWeight.Bold, maxLines = 1) }
                FilledTonalButton(
                    onClick = { onSendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.height(38.dp)
                ) { Text("⏭", maxLines = 1) }
            }
        }

        // Card 3: Backing Track / VS (Com Volume e L/R na cara!)
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, if (vsPlaying) SpotifyGreen.copy(alpha = 0.6f) else BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("BACKING TRACK / VS", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                        Text(
                            text = loadedVs?.title ?: "Nenhum VS selecionado",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (loadedVs != null) {
                            Text(loadedVs.formatInfo, color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    FilledTonalButton(
                        onClick = onOpenVsLibrary,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Biblioteca ($vsLibraryCount)", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                    }
                }

                // Contagem Prévia Gigante (1 - 2 - 3 - 4) quando Count-In ativo
                if (isCountInActive) {
                    Surface(
                        color = SpotifyGreen.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, SpotifyGreen),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "CONTAGEM: $currentBeat / $beatsPerBar",
                            color = SpotifyGreen,
                            fontWeight = FontWeight.Black,
                            fontSize = 22.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                // Barra de Progresso
                Slider(
                    value = if (vsDurationSec > 0f) vsPositionSec.coerceIn(0f, vsDurationSec) else 0f,
                    onValueChange = { onSeekVs(it) },
                    valueRange = 0f..(vsDurationSec.coerceAtLeast(1f)),
                    colors = SliderDefaults.colors(thumbColor = StageCyan, activeTrackColor = StageCyan)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(RecordingStorageHelper.formatDuration(vsPositionSec), color = TextSecondary, fontSize = 11.sp)
                    Text(RecordingStorageHelper.formatDuration(vsDurationSec), color = TextSecondary, fontSize = 11.sp)
                }

                // Play | Count-In | Loop A-B
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onToggleVsPlay,
                        modifier = Modifier.weight(1.2f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (vsPlaying) SpotifyGreen else CardElevated,
                            contentColor = if (vsPlaying) Color.Black else TextPrimary
                        )
                    ) {
                        Text(if (vsPlaying) "❚❚ PAUSAR" else "▶ TOCAR VS", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = onStartCountIn,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SpotifyGreen)
                    ) {
                        Text("Count-In", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = onToggleVsLoop,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (vsLoopEnabled) StageCyan else BorderSubtle)
                    ) {
                        Text(
                            text = if (vsLoopEnabled) "Loop ON" else "Loop A-B",
                            color = if (vsLoopEnabled) StageCyan else TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Saída VS (L / R / L+R) + Velocidade
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RouteSelectorChips(
                        prefix = "VS",
                        selectedRoute = vsRoute,
                        onSelectRoute = onChangeVsRoute
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0.85f, 0.90f, 1.0f).forEach { spd ->
                            val active = abs(vsSpeed - spd) < 0.01f
                            Surface(
                                onClick = { onChangeVsSpeed(spd) },
                                color = if (active) StageCyan else CardElevated,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (spd == 1.0f) "1.0x" else "${spd}x",
                                    color = if (active) Color.Black else TextSecondary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Volume dedicado do VS
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Vol. VS", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.width(64.dp), maxLines = 1)
                    Slider(
                        value = vsVolume,
                        onValueChange = onChangeVsVol,
                        valueRange = 0f..1.3f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = StageCyan, activeTrackColor = StageCyan)
                    )
                    Text("${(vsVolume * 100).toInt()}%", color = TextPrimary, fontSize = 11.sp, modifier = Modifier.width(38.dp), textAlign = TextAlign.End)
                }
            }
        }

        // Card 4: Letra / Cifra & Modo Karaokê
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("LETRA & DEIXAS NO PALCO", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                        Text(
                            text = activeSong?.title ?: "Nenhuma música selecionada",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1
                        )
                    }
                    Button(
                        onClick = onOpenKaraokeFullScreen,
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Modo Karaokê", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val scrollLabels = listOf("Rolagem: OFF", "Rolagem: Lenta", "Rolagem: Média", "Rolagem: Rápida")
                    OutlinedButton(
                        onClick = onCycleScrollSpeed,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (autoScrollSpeed > 0) StageCyan else BorderSubtle)
                    ) {
                        Text(scrollLabels[autoScrollSpeed], color = if (autoScrollSpeed > 0) StageCyan else TextSecondary, fontSize = 11.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onToggleVoiceSensor,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (voiceSensorEnabled) SpotifyGreen else BorderSubtle)
                    ) {
                        Text(
                            text = if (voiceSensorEnabled) "Sensor Voz: ON" else "Sensor Voz: OFF",
                            color = if (voiceSensorEnabled) SpotifyGreen else TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }

                val lyricsText = activeSong?.lyricsAndChords?.ifBlank {
                    "Sem letra cadastrada. Abra a aba Setlist para buscar online ou colar a letra."
                } ?: "Selecione uma música no Setlist."

                Text(
                    text = lyricsText,
                    color = TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BgAmoled, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun RouteSelectorChips(prefix: String, selectedRoute: Int, onSelectRoute: (Int) -> Unit) {
    // 1=L, 2=R, 3=L+R, 0=Mudo
    val options = listOf(1 to "L", 2 to "R", 3 to "L+R", 0 to "Mudo")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$prefix:", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
        options.forEach { (code, label) ->
            val active = selectedRoute == code
            Surface(
                onClick = { onSelectRoute(code) },
                color = if (active) (if (code == 0) AlertRed else StageCyan) else CardElevated,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = label,
                    color = if (active) Color.Black else TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                )
            }
        }
    }
}

// ============================================================================
// ABA 2: MIXER (MONITORAMENTO PRINCIPAL + EQ 3 BANDAS + PRESETS + PÂNICO)
// ============================================================================

@Composable
private fun MixerTabScreen(
    isLandscape: Boolean,
    hasUsb: Boolean,
    isBluetooth: Boolean,
    latencyMs: Float,
    sampleRate: Int,
    peakDb: Float,
    grDb: Float,
    monoMirror: Boolean,
    monitorActive: Boolean,
    monitorGain: Float,
    inputTrimDb: Float,
    masterVolume: Float,
    panicMute: Boolean,
    activePresetId: String,
    hpfEnabled: Boolean,
    hpfFreq: Float,
    eqLowDb: Float,
    eqMidDb: Float,
    eqHighDb: Float,
    gateEnabled: Boolean,
    gateThreshDb: Float,
    compEnabled: Boolean,
    compThreshDb: Float,
    compRatio: Float,
    limiterEnabled: Boolean,
    limiterCeilDb: Float,
    onToggleMonitor: () -> Unit,
    onChangeMonitorGain: (Float) -> Unit,
    onToggleMonoMirror: () -> Unit,
    onChangeTrim: (Float) -> Unit,
    onChangeMasterVol: (Float) -> Unit,
    onTogglePanic: () -> Unit,
    onApplyPreset: (MixerPresetConfig) -> Unit,
    onChangeEq3Band: (Float, Float, Float) -> Unit,
    onToggleHpf: () -> Unit,
    onChangeHpfFreq: (Float) -> Unit,
    onToggleGate: () -> Unit,
    onToggleComp: () -> Unit,
    onToggleLimiter: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Cartão Principal: Monitoramento Ao Vivo & Latência
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, if (monitorActive) SpotifyGreen else BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("MONITORAMENTO AO VIVO (FONE)", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                        Text(
                            text = if (hasUsb) "USB Ativo • ${sampleRate / 1000} kHz • ~${latencyMs.toInt()} ms"
                            else "Hardware S25 • ${sampleRate / 1000} kHz • ~${latencyMs.toInt()} ms",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = onTogglePanic,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (panicMute) AlertRed else CardElevated,
                            contentColor = if (panicMute) Color.White else AlertRed
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(if (panicMute) "MUDO GERAL ON" else "PÂNICO", fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, maxLines = 1)
                    }
                }

                if (isBluetooth) {
                    Surface(
                        color = WarmAmber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, WarmAmber)
                    ) {
                        Text(
                            text = "⚠️ Bluetooth detectado: impõe ~180 ms de atraso. Use cabo/Momix no palco.",
                            color = WarmAmber,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                if (hasUsb && !monitorActive) {
                    Text(
                        text = "Joyo Momix detectada: retorno digital desligado por padrão (zero eco sobre o retorno analógico direto da Momix).",
                        color = SpotifyGreen,
                        fontSize = 11.sp
                    )
                }

                // Medidor de Pico em Tempo Real
                val normLevel = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)
                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Nível Entrada: ${peakDb.toInt()} dB", color = TextPrimary, fontSize = 11.sp)
                        Text("GR Comp: -${grDb.toInt()} dB", color = StageCyan, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { normLevel },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (peakDb > -3f) AlertRed else SpotifyGreen,
                        trackColor = BgAmoled
                    )
                }

                Button(
                    onClick = onToggleMonitor,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (monitorActive) SpotifyGreen else CardElevated,
                        contentColor = if (monitorActive) Color.Black else TextPrimary
                    )
                ) {
                    Text(
                        text = if (monitorActive) "RETORNO DIGITAL LIGADO (TOQUE P/ DESLIGAR)" else "LIGAR RETORNO DIGITAL NO FONE",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }

                // Volume do Retorno + Master
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Vol. Retorno", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.width(82.dp))
                    Slider(
                        value = monitorGain,
                        onValueChange = onChangeMonitorGain,
                        valueRange = 0f..1.5f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = SpotifyGreen, activeTrackColor = SpotifyGreen)
                    )
                    Text("${(monitorGain * 100).toInt()}%", color = TextPrimary, fontSize = 11.sp, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Master Saída", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.width(82.dp))
                    Slider(
                        value = masterVolume,
                        onValueChange = onChangeMasterVol,
                        valueRange = 0f..1.3f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = StageCyan, activeTrackColor = StageCyan)
                    )
                    Text("${(masterVolume * 100).toInt()}%", color = TextPrimary, fontSize = 11.sp, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                }

                // Chave Mono Joyo Momix (L -> L+R)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Espelhar Entrada Mono (L → L+R)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("Duplica o canal mono da Momix para os dois ouvidos", color = TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = monoMirror, onCheckedChange = { onToggleMonoMirror() })
                }
            }
        }

        // 2. Presets Reais do Rig
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PRESETS DO RIG (BEHRINGER + MOMIX / S25)", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                STAGE_MIXER_PRESETS.chunked(2).forEach { rowPresets ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowPresets.forEach { preset ->
                            val selected = activePresetId == preset.id
                            Surface(
                                onClick = { onApplyPreset(preset) },
                                modifier = Modifier.weight(1f),
                                color = if (selected) SpotifyGreen.copy(alpha = 0.2f) else CardElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (selected) SpotifyGreen else BorderSubtle)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(preset.name, color = if (selected) SpotifyGreen else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                                    Text(preset.subtitle, color = TextSecondary, fontSize = 10.sp, maxLines = 2)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Ganho (Trim) & Equalizador de 3 Bandas (Grave / Médio / Agudo)
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("GANHO & EQ DE 3 BANDAS", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    TextButton(onClick = { onChangeEq3Band(0f, 0f, 0f) }) {
                        Text("Zerar EQ", color = SpotifyGreen, fontSize = 11.sp)
                    }
                }

                EqFaderRow("Ganho (Trim)", inputTrimDb, -18f..18f, "dB") { onChangeTrim(it) }
                EqFaderRow("Grave (100Hz)", eqLowDb, -12f..12f, "dB") { onChangeEq3Band(it, eqMidDb, eqHighDb) }
                EqFaderRow("Médio (1kHz)", eqMidDb, -12f..12f, "dB") { onChangeEq3Band(eqLowDb, it, eqHighDb) }
                EqFaderRow("Agudo (8kHz)", eqHighDb, -12f..12f, "dB") { onChangeEq3Band(eqLowDb, eqMidDb, it) }
            }
        }

        // 4. Dinâmica & Proteção Auditiva
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("DINÂMICA & PROTEÇÃO AUDITIVA", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Corte de Grave (HPF ${hpfFreq.toInt()} Hz)", color = TextPrimary, fontSize = 13.sp)
                    Switch(checked = hpfEnabled, onCheckedChange = { onToggleHpf() })
                }
                if (hpfEnabled) {
                    Slider(value = hpfFreq, onValueChange = onChangeHpfFreq, valueRange = 30f..200f)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Noise Gate (${gateThreshDb.toInt()} dB)", color = TextPrimary, fontSize = 13.sp)
                    Switch(checked = gateEnabled, onCheckedChange = { onToggleGate() })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Compressor (${compRatio}:1)", color = TextPrimary, fontSize = 13.sp)
                    Switch(checked = compEnabled, onCheckedChange = { onToggleComp() })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Limiter de Proteção (${limiterCeilDb} dB)", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Protege seu fone contra picos ou estalos na mesa", color = TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = limiterEnabled, onCheckedChange = { onToggleLimiter() })
                }
            }
        }
    }
}

@Composable
private fun EqFaderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, onValueChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSecondary, fontSize = 11.sp, modifier = Modifier.width(86.dp), maxLines = 1)
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = StageCyan, activeTrackColor = StageCyan)
        )
        val sign = if (value > 0.2f) "+" else ""
        Text(
            text = "$sign${"%.1f".format(value)} $unit",
            color = TextPrimary,
            fontSize = 11.sp,
            modifier = Modifier.width(56.dp),
            textAlign = TextAlign.End,
            maxLines = 1
        )
    }
}

// ============================================================================
// ABA 3: SETLIST (MÚSICAS + VÍNCULO EXPLÍCITO DE VS + TAKES)
// ============================================================================

@Composable
private fun SetlistTabScreen(
    band: BandProfile,
    activeSongId: String?,
    recordingsMeta: List<RecordingMetadata>,
    onSelectSong: (SetlistSong) -> Unit,
    onEditSong: (SetlistSong) -> Unit,
    onAddNewSong: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("SETLIST • ${band.name.uppercase()}", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Toque na música para carregar no Palco", color = TextSecondary, fontSize = 11.sp)
            }
            Button(
                onClick = onAddNewSong,
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("+ Música", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(band.songs, key = { it.id }) { song ->
                val isSelected = song.id == activeSongId
                val linkedVs = band.vsLibrary.firstOrNull { it.id == song.vsTrackId }
                val linkedTakesCount = recordingsMeta.count { it.linkedSongId == song.id }

                Card(
                    onClick = { onSelectSong(song) },
                    colors = CardDefaults.cardColors(containerColor = if (isSelected) CardElevated else CardSurface),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isSelected) SpotifyGreen else BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                color = if (isSelected) SpotifyGreen else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${song.bpm.toInt()} BPM • ${song.timeSigNum}/${song.timeSigDen} • Tom ${song.keySignature}",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (linkedVs != null) "🎵 VS: ${linkedVs.title}" else "Sem VS vinculado",
                                color = if (linkedVs != null) StageCyan else TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (linkedTakesCount > 0) {
                                Text(
                                    text = "🎙️ $linkedTakesCount gravação(ões) vinculada(s)",
                                    color = SpotifyGreen,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = { onEditSong(song) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Editar", color = StageCyan, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// ABA 4: AFINADOR ESTILO CIFRA CLUB (AGULHA + BATERIA HZ + DIAPASÃO FORTE)
// ============================================================================

@Composable
private fun AfinadorTabScreen(
    isLandscape: Boolean,
    hasUsb: Boolean,
    tunerSubMode: Int,
    detectedHz: Float,
    drumTargetHz: Float,
    drumTargetLabel: String,
    refToneActive: Boolean,
    refToneFreq: Float,
    onSelectSubMode: (Int) -> Unit,
    onSelectDrumTarget: (String, Float) -> Unit,
    onToggleRefTone: (Float) -> Unit
) {
    val (chromaticName, chromaticCents, _) = RecordingStorageHelper.nearestChromaticNote(detectedHz)
    val activeCents = if (tunerSubMode == 2) {
        RecordingStorageHelper.centsOffset(detectedHz, drumTargetHz).coerceIn(-50f, 50f)
    } else {
        chromaticCents.coerceIn(-50f, 50f)
    }
    val hasSignal = detectedHz > 20f
    val isInTune = hasSignal && abs(activeCents) <= 5f
    val animatedCents by animateFloatAsState(targetValue = if (hasSignal) activeCents else 0f, label = "needle")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card Principal do Afinador com Agulha
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, if (isInTune) SpotifyGreen else BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (hasUsb) "Ouvindo: Interface USB (Momix)" else "Ouvindo: Mic Interno S25",
                        color = if (hasUsb) SpotifyGreen else StageCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                    Text(
                        text = if (hasSignal) "${"%.1f".format(detectedHz)} Hz" else "-- Hz",
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                // Seletor Cordas vs Bateria
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSelectSubMode(1) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (tunerSubMode == 1) StageCyan else CardElevated,
                            contentColor = if (tunerSubMode == 1) Color.Black else TextPrimary
                        )
                    ) {
                        Text("Cordas / Cromático", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                    }
                    Button(
                        onClick = { onSelectSubMode(2) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (tunerSubMode == 2) SpotifyGreen else CardElevated,
                            contentColor = if (tunerSubMode == 2) Color.Black else TextPrimary
                        )
                    ) {
                        Text("Bateria (Hz)", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                    }
                }

                // Mostrador Semicircular Estilo Cifra Club
                Box(modifier = Modifier.fillMaxWidth().height(155.dp), contentAlignment = Alignment.BottomCenter) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height * 0.88f
                        val radius = minOf(size.width * 0.42f, size.height * 0.78f)

                        // Arco de fundo
                        drawArc(
                            color = BorderSubtle,
                            startAngle = 195f,
                            sweepAngle = 150f,
                            useCenter = false,
                            topLeft = Offset(cx - radius, cy - radius),
                            size = Size(radius * 2f, radius * 2f),
                            style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Zona Verde Central
                        drawArc(
                            color = SpotifyGreen,
                            startAngle = 262f,
                            sweepAngle = 16f,
                            useCenter = false,
                            topLeft = Offset(cx - radius, cy - radius),
                            size = Size(radius * 2f, radius * 2f),
                            style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Marcações (-50, -25, 0, +25, +50)
                        for (tick in -50..50 step 10) {
                            val angleDeg = 270.0 + (tick / 50.0) * 70.0
                            val rad = Math.toRadians(angleDeg)
                            val inner = radius - 14.dp.toPx()
                            val outer = radius + 6.dp.toPx()
                            drawLine(
                                color = if (tick == 0) SpotifyGreen else TextSecondary,
                                start = Offset(cx + (cos(rad) * inner).toFloat(), cy + (sin(rad) * inner).toFloat()),
                                end = Offset(cx + (cos(rad) * outer).toFloat(), cy + (sin(rad) * outer).toFloat()),
                                strokeWidth = if (tick == 0) 3.dp.toPx() else 1.5.dp.toPx()
                            )
                        }

                        // Agulha Animada
                        val needleDeg = 270.0 + (animatedCents / 50.0) * 70.0
                        val needleRad = Math.toRadians(needleDeg)
                        val needleLen = radius - 4.dp.toPx()
                        val needleColor = when {
                            !hasSignal -> TextSecondary
                            isInTune -> SpotifyGreen
                            else -> WarmAmber
                        }
                        drawLine(
                            color = needleColor,
                            start = Offset(cx, cy),
                            end = Offset(cx + (cos(needleRad) * needleLen).toFloat(), cy + (sin(needleRad) * needleLen).toFloat()),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawCircle(color = needleColor, radius = 8.dp.toPx(), center = Offset(cx, cy))
                    }
                }

                // Nota / Diferença em Hz
                if (tunerSubMode == 1) {
                    Text(
                        text = if (hasSignal) chromaticName else "--",
                        color = if (isInTune) SpotifyGreen else TextPrimary,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = if (hasSignal) "${if (activeCents > 0) "+" else ""}${activeCents.toInt()} cents" else "Toque uma corda...",
                        color = if (isInTune) SpotifyGreen else TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    Text(
                        text = drumTargetLabel,
                        color = StageCyan,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    val diffHz = if (hasSignal) (detectedHz - drumTargetHz) else 0f
                    Text(
                        text = when {
                            !hasSignal -> "Bata no centro ou próximo à borda da pele..."
                            abs(diffHz) <= 1.2f -> "CRAVADO NO ALVO! (${"%.1f".format(detectedHz)} Hz)"
                            diffHz < 0f -> "Apertar pele: faltam +${"%.1f".format(abs(diffHz))} Hz"
                            else -> "Afrouxar pele: passou ${"%.1f".format(diffHz)} Hz"
                        },
                        color = if (hasSignal && abs(diffHz) <= 1.2f) SpotifyGreen else WarmAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                // Alvos Rápidos de Bateria
                if (tunerSubMode == 2) {
                    val targets = listOf(
                        "Caixa G3 (196 Hz)" to 196f,
                        "Bumbo (60 Hz)" to 60f,
                        "Surdo (85 Hz)" to 85f,
                        "Tom 2 (110 Hz)" to 110f,
                        "Tom 1 (145 Hz)" to 145f
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        targets.take(3).forEach { (lbl, hz) ->
                            val sel = abs(drumTargetHz - hz) < 1f
                            Surface(
                                onClick = { onSelectDrumTarget(lbl, hz) },
                                modifier = Modifier.weight(1f),
                                color = if (sel) SpotifyGreen else CardElevated,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = lbl.substringBefore(" ("),
                                    color = if (sel) Color.Black else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 7.dp)
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        targets.drop(3).forEach { (lbl, hz) ->
                            val sel = abs(drumTargetHz - hz) < 1f
                            Surface(
                                onClick = { onSelectDrumTarget(lbl, hz) },
                                modifier = Modifier.weight(1f),
                                color = if (sel) SpotifyGreen else CardElevated,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = lbl.substringBefore(" ("),
                                    color = if (sel) Color.Black else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 2: Diapasão / Gerador de Nota Reforçado com Harmônicos
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, if (refToneActive) StageCyan else BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("DIAPASÃO REFORÇADO (OUVIR ONDAS)", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    if (refToneActive) {
                        Text("TOCANDO ${refToneFreq.toInt()} Hz", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
                Text("Projeta fundamental + harmônicos para ouvir o batimento na pele ou corda", color = TextSecondary, fontSize = 11.sp)

                val stringNotes = listOf("E2 82Hz" to 82.41f, "A2 110Hz" to 110f, "D3 147Hz" to 146.83f, "G3 196Hz" to 196f, "B3 247Hz" to 246.94f, "E4 330Hz" to 329.63f)
                stringNotes.chunked(3).forEach { rowNotes ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowNotes.forEach { (lbl, hz) ->
                            val active = refToneActive && abs(refToneFreq - hz) < 0.5f
                            OutlinedButton(
                                onClick = { onToggleRefTone(hz) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) SpotifyGreen else BorderSubtle),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (active) SpotifyGreen.copy(alpha = 0.2f) else Color.Transparent
                                )
                            ) {
                                Text(lbl, color = if (active) SpotifyGreen else TextPrimary, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }

                val drumNotes = listOf("Bumbo 60Hz" to 60f, "Surdo 85Hz" to 85f, "Tom 2 110Hz" to 110f, "Caixa G3 196Hz" to 196f)
                drumNotes.chunked(2).forEach { rowNotes ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowNotes.forEach { (lbl, hz) ->
                            val active = refToneActive && abs(refToneFreq - hz) < 0.5f
                            OutlinedButton(
                                onClick = { onToggleRefTone(hz) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) StageCyan else BorderSubtle),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (active) StageCyan.copy(alpha = 0.2f) else Color.Transparent
                                )
                            ) {
                                Text(lbl, color = if (active) StageCyan else TextPrimary, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// ABA 5: GRAVAR (3 NÍVEIS + RENOMEAR + VINCULAR MÚSICA + WHATSAPP)
// ============================================================================

@Composable
private fun GravarTabScreen(
    context: Context,
    band: BandProfile,
    isRecording: Boolean,
    recElapsedSec: Int,
    recChapter: Int,
    recQualityMode: Int,
    recChapterMinutes: Int,
    recInputOn: Boolean,
    recVsOn: Boolean,
    recClickOn: Boolean,
    recordingsMeta: List<RecordingMetadata>,
    recordingsVersion: Int,
    onSelectQuality: (Int) -> Unit,
    onSelectChapterMin: (Int) -> Unit,
    onToggleMatrix: (Boolean, Boolean, Boolean) -> Unit,
    onStartRec: () -> Unit,
    onSplitChapter: () -> Unit,
    onStopRec: () -> Unit,
    onPromoteToVs: (File) -> Unit,
    onEditTakeMeta: (File) -> Unit,
    onDeleteTake: (File) -> Unit
) {
    val files = remember(recordingsVersion, isRecording) {
        RecordingStorageHelper.listWavFiles(context)
    }

    var playingFilePath by remember { mutableStateOf<String?>(null) }
    val mediaPlayer = remember { MediaPlayer() }
    DisposableEffect(Unit) {
        onDispose {
            try {
                mediaPlayer.release()
            } catch (_: Exception) {
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card Principal do Gravador WAV
        Card(
            colors = CardDefaults.cardColors(containerColor = if (isRecording) Color(0xFF281016) else CardSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, if (isRecording) AlertRed else BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isRecording) "● NO AR • CAPÍTULO $recChapter" else "GRAVADOR WAV (2º PLANO)",
                            color = if (isRecording) AlertRed else StageCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                        Text(
                            text = "Continua gravando mesmo com a tela apagada",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = RecordingStorageHelper.formatDuration(recElapsedSec.toFloat()),
                        color = TextPrimary,
                        fontWeight = FontWeight.Black,
                        fontSize = 22.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Seletor de Qualidade (3 Níveis)
                val qualityOptions = listOf(
                    0 to "Estúdio 24-bit",
                    1 to "Show 16-bit",
                    2 to "Rascunho Mono"
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    qualityOptions.forEach { (code, label) ->
                        val active = recQualityMode == code
                        Surface(
                            onClick = { if (!isRecording) onSelectQuality(code) },
                            modifier = Modifier.weight(1f),
                            color = if (active) StageCyan else CardElevated,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.Black else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp)
                            )
                        }
                    }
                }

                // Matriz de Fontes (Entrada/USB | + VS | + Click)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = recInputOn,
                        onClick = { onToggleMatrix(!recInputOn, recVsOn, recClickOn) },
                        label = { Text("Entrada/USB", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = recVsOn,
                        onClick = { onToggleMatrix(recInputOn, !recVsOn, recClickOn) },
                        label = { Text("+ VS", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(0.8f)
                    )
                    FilterChip(
                        selected = recClickOn,
                        onClick = { onToggleMatrix(recInputOn, recVsOn, !recClickOn) },
                        label = { Text("+ Click", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(0.8f)
                    )
                }

                if (!isRecording) {
                    Button(
                        onClick = onStartRec,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)
                    ) {
                        Text("INICIAR GRAVAÇÃO", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onStopRec,
                            modifier = Modifier.weight(1.4f).height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AlertRed, contentColor = Color.White)
                        ) {
                            Text("ENCERRAR", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onSplitChapter,
                            modifier = Modifier.weight(1f).height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.5.dp, StageCyan)
                        ) {
                            Text("Novo Cap.", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Lista de Gravações Salvas
        Text("TAKES GRAVADOS (${files.size})", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)

        files.forEach { file ->
            val meta = recordingsMeta.firstOrNull { it.fileName == file.name }
            val displayTitle = meta?.customTitle?.ifBlank { file.nameWithoutExtension } ?: file.nameWithoutExtension
            val isPlayingThis = playingFilePath == file.absolutePath

            Card(
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (isPlayingThis) SpotifyGreen else BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(displayTitle, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${RecordingStorageHelper.formatSizeKb(file.length())} • ${file.name}",
                                color = TextSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!meta?.linkedSongTitle.isNullOrBlank()) {
                                Text("🎸 Música: ${meta?.linkedSongTitle}", color = SpotifyGreen, fontSize = 11.sp, maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = { onEditTakeMeta(file) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Renomear / Link", color = StageCyan, fontSize = 11.sp, maxLines = 1)
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = {
                                if (isPlayingThis) {
                                    mediaPlayer.stop()
                                    playingFilePath = null
                                } else {
                                    try {
                                        mediaPlayer.reset()
                                        mediaPlayer.setDataSource(file.absolutePath)
                                        mediaPlayer.prepare()
                                        mediaPlayer.setOnCompletionListener { playingFilePath = null }
                                        mediaPlayer.start()
                                        playingFilePath = file.absolutePath
                                    } catch (_: Exception) {
                                        playingFilePath = null
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isPlayingThis) AlertRed else SpotifyGreen,
                                contentColor = if (isPlayingThis) Color.White else Color.Black
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text(if (isPlayingThis) "❚❚ Parar" else "▶ Ouvir", fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
                        }

                        FilledTonalButton(
                            onClick = { onPromoteToVs(file) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("+VS", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
                        }

                        FilledTonalButton(
                            onClick = { RecordingStorageHelper.shareFile(context, file, targetWhatsApp = true) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("WhatsApp", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
                        }

                        Spacer(Modifier.weight(1f))

                        TextButton(onClick = { onDeleteTake(file) }) {
                            Text("Excluir", color = AlertRed, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// SUBMENUS E DIÁLOGOS AUXILIARES
// ============================================================================

@Composable
private fun KaraokeFullScreenDialog(
    song: SetlistSong,
    bpm: Float,
    currentBeat: Int,
    beatsPerBar: Int,
    clickActive: Boolean,
    vsPlaying: Boolean,
    vsPositionSec: Float,
    autoScrollSpeed: Int,
    voiceSensorEnabled: Boolean,
    vocalLevel: Float,
    onToggleClick: () -> Unit,
    onToggleVs: () -> Unit,
    onCycleScrollSpeed: () -> Unit,
    onToggleVoiceSensor: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val scrollState = rememberScrollState()

        // Auto-rolagem controlada pelo sensor de voz (se ativo)
        LaunchedEffect(autoScrollSpeed, voiceSensorEnabled, vsPlaying, clickActive) {
            if (autoScrollSpeed > 0) {
                while (true) {
                    delay(50L)
                    val shouldScroll = if (voiceSensorEnabled) {
                        vocalLevel > 0.14f
                    } else {
                        vsPlaying || clickActive
                    }
                    if (shouldScroll) {
                        val step = when (autoScrollSpeed) {
                            1 -> 1
                            2 -> 2
                            else -> 4
                        }
                        scrollState.scrollTo((scrollState.value + step).coerceAtMost(scrollState.maxValue))
                    }
                }
            }
        }

        Surface(modifier = Modifier.fillMaxSize(), color = BgAmoled) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(song.title, color = SpotifyGreen, fontWeight = FontWeight.Black, fontSize = 18.sp, maxLines = 1)
                        Text("${bpm.toInt()} BPM • Pulso $currentBeat/$beatsPerBar", color = StageCyan, fontSize = 12.sp)
                    }
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(containerColor = AlertRed, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Fechar", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onToggleClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (clickActive) SpotifyGreen else CardElevated,
                            contentColor = if (clickActive) Color.Black else TextPrimary
                        )
                    ) { Text(if (clickActive) "Click ON" else "Click OFF", fontSize = 11.sp) }

                    Button(
                        onClick = onToggleVs,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (vsPlaying) StageCyan else CardElevated,
                            contentColor = if (vsPlaying) Color.Black else TextPrimary
                        )
                    ) { Text(if (vsPlaying) "Pausar VS" else "Play VS", fontSize = 11.sp) }

                    OutlinedButton(onClick = onCycleScrollSpeed) {
                        Text("Rolagem: ${listOf("OFF", "1x", "2x", "3x")[autoScrollSpeed]}", color = StageCyan, fontSize = 11.sp)
                    }

                    OutlinedButton(onClick = onToggleVoiceSensor) {
                        Text(if (voiceSensorEnabled) "Voz: ON" else "Voz: OFF", color = SpotifyGreen, fontSize = 11.sp)
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (song.syncedLines.isNotEmpty()) {
                    // Modo Sincronizado (.lrc) com destaque gigante na frase atual
                    val currentIdx = song.syncedLines.indexOfLast { it.timeSec <= vsPositionSec }.coerceAtLeast(0)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(song.syncedLines.size) { idx ->
                            val line = song.syncedLines[idx]
                            val isNow = idx == currentIdx
                            Text(
                                text = line.text,
                                color = if (isNow) SpotifyGreen else TextSecondary.copy(alpha = 0.65f),
                                fontSize = if (isNow) 26.sp else 18.sp,
                                fontWeight = if (isNow) FontWeight.Black else FontWeight.Medium,
                                lineHeight = if (isNow) 34.sp else 24.sp
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
                        Text(
                            text = song.lyricsAndChords.ifBlank { "Nenhuma letra cadastrada." },
                            color = TextPrimary,
                            fontSize = 22.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioDiagnosticDialog(
    hasUsbIn: Boolean,
    hasUsbOut: Boolean,
    usbProductName: String,
    hasWired: Boolean,
    isBluetooth: Boolean,
    sampleRate: Int,
    latencyMs: Float,
    detectedChannels: Int,
    inputMode: InputModeChoice,
    outputMode: OutputModeChoice,
    onSelectInputMode: (InputModeChoice) -> Unit,
    onSelectOutputMode: (OutputModeChoice) -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = { Text("Diagnóstico & Roteamento de Hardware", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Interface USB: ${if (hasUsbIn || hasUsbOut) usbProductName else "Não conectada"}", color = if (hasUsbIn || hasUsbOut) SpotifyGreen else TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Fone com Fio: ${if (hasWired) "Conectado" else "Não"} • Bluetooth: ${if (isBluetooth) "Ativo" else "Desligado"}", color = TextSecondary, fontSize = 11.sp)
                Text("Taxa Real: $sampleRate Hz • Latência: ~${"%.1f".format(latencyMs)} ms • Canais In: $detectedChannels", color = TextPrimary, fontSize = 11.sp)

                HorizontalDivider(color = BorderSubtle)
                Text("Entrada de Áudio (Evita mic ligado à toa):", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                InputModeChoice.entries.forEach { choice ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectInputMode(choice) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = inputMode == choice, onClick = { onSelectInputMode(choice) })
                        Text(choice.label, color = TextPrimary, fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = BorderSubtle)
                Text("Saída de Áudio:", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                OutputModeChoice.entries.forEach { choice ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectOutputMode(choice) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = outputMode == choice, onClick = { onSelectOutputMode(choice) })
                        Text(choice.label, color = TextPrimary, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onRescan, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)) {
                Text("Reescanear USB", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar", color = StageCyan) }
        }
    )
}

@Composable
private fun VsLibraryDialog(
    vsList: List<VsTrackItem>,
    loadedVsId: String?,
    isImporting: Boolean,
    importStatus: String,
    onImportClick: () -> Unit,
    onSelectTrack: (VsTrackItem) -> Unit,
    onDeleteTrack: (VsTrackItem) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Biblioteca de VS", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Button(
                    onClick = onImportClick,
                    enabled = !isImporting,
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)
                ) {
                    Text("+ Importar Áudio", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isImporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = SpotifyGreen)
                    Text(importStatus, color = SpotifyGreen, fontSize = 12.sp)
                }
                if (vsList.isEmpty()) {
                    Text(
                        "Nenhum VS importado ainda. Aceita WAV (16/24/32-bit), MP3, M4A, FLAC e OGG.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    vsList.forEach { item ->
                        val active = item.id == loadedVsId
                        Surface(
                            onClick = { onSelectTrack(item) },
                            color = if (active) SpotifyGreen.copy(alpha = 0.2f) else CardElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) SpotifyGreen else BorderSubtle)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                                    Text("${item.formatInfo} • ${RecordingStorageHelper.formatDuration(item.durationSec)}", color = TextSecondary, fontSize = 11.sp)
                                }
                                TextButton(onClick = { onDeleteTrack(item) }) {
                                    Text("Remover", color = AlertRed, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar", color = StageCyan) }
        }
    )
}

@Composable
private fun SongEditorDialog(
    song: SetlistSong,
    vsLibrary: List<VsTrackItem>,
    onSave: (SetlistSong) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var bpmText by remember { mutableStateOf(song.bpm.toInt().toString()) }
    var keySig by remember { mutableStateOf(song.keySignature) }
    var lyrics by remember { mutableStateOf(song.lyricsAndChords) }
    var selectedVsId by remember { mutableStateOf(song.vsTrackId) }
    var syncedLines by remember { mutableStateOf(song.syncedLines) }
    var isSearching by remember { mutableStateOf(false) }
    var searchStatus by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = { Text("Editar Música & Vínculo VS", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nome da Música") }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Banda / Artista") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bpmText, onValueChange = { bpmText = it }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = keySig, onValueChange = { keySig = it }, label = { Text("Tom") }, singleLine = true, modifier = Modifier.weight(1f))
                }

                // Seletor de VS Associado
                Text("VS Associado a esta Música:", color = StageCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Surface(
                    onClick = { selectedVsId = null },
                    color = if (selectedVsId == null) StageCyan.copy(alpha = 0.2f) else CardElevated,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Nenhum VS vinculado", color = TextPrimary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(8.dp))
                }
                vsLibrary.forEach { vs ->
                    val sel = selectedVsId == vs.id
                    Surface(
                        onClick = { selectedVsId = vs.id },
                        color = if (sel) SpotifyGreen.copy(alpha = 0.2f) else CardElevated,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("🎵 ${vs.title}", color = if (sel) SpotifyGreen else TextPrimary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(8.dp))
                    }
                }

                // Busca Online de Letra + Tempo (.lrc)
                Button(
                    onClick = {
                        scope.launch {
                            isSearching = true
                            searchStatus = "Buscando letra e tempos..."
                            val res = OnlineLyricsService.searchLyricsWithSync(title, artist)
                            isSearching = false
                            res.fold(
                                onSuccess = { found ->
                                    lyrics = found.plainLyrics
                                    syncedLines = found.syncedLines
                                    searchStatus = if (found.syncedLines.isNotEmpty()) {
                                        "Letra + ${found.syncedLines.size} linhas sincronizadas!"
                                    } else {
                                        "Letra importada com sucesso!"
                                    }
                                },
                                onFailure = { err ->
                                    searchStatus = err.message ?: "Não encontrada."
                                }
                            )
                        }
                    },
                    enabled = !isSearching,
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isSearching) "Buscando..." else "Buscar Letra Online (+ Karaokê)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                if (searchStatus.isNotBlank()) {
                    Text(searchStatus, color = StageCyan, fontSize = 11.sp)
                }

                OutlinedTextField(
                    value = lyrics,
                    onValueChange = { lyrics = it },
                    label = { Text("Letra / Cifra / Deixas") },
                    modifier = Modifier.fillMaxWidth().height(140.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        song.copy(
                            title = title.ifBlank { song.title },
                            artist = artist,
                            bpm = bpmText.toFloatOrNull()?.coerceIn(30f, 320f) ?: song.bpm,
                            keySignature = keySig,
                            lyricsAndChords = lyrics,
                            vsTrackId = selectedVsId,
                            syncedLines = syncedLines
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)
            ) {
                Text("Salvar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Excluir", color = AlertRed) }
                TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) }
            }
        }
    )
}

@Composable
private fun TakeMetadataDialog(
    file: File,
    meta: RecordingMetadata,
    songs: List<SetlistSong>,
    onSave: (RecordingMetadata) -> Unit,
    onDismiss: () -> Unit
) {
    var customTitle by remember { mutableStateOf(meta.customTitle.ifBlank { file.nameWithoutExtension }) }
    var linkedSongId by remember { mutableStateOf(meta.linkedSongId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = { Text("Editar Gravação", color = StageCyan, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text("Nome do Take") },
                    singleLine = true
                )
                Text("Vincular a uma música do Setlist:", color = StageCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Surface(
                    onClick = { linkedSongId = null },
                    color = if (linkedSongId == null) StageCyan.copy(alpha = 0.2f) else CardElevated,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Sem vínculo", color = TextPrimary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(8.dp))
                }
                songs.forEach { s ->
                    val sel = linkedSongId == s.id
                    Surface(
                        onClick = { linkedSongId = s.id },
                        color = if (sel) SpotifyGreen.copy(alpha = 0.2f) else CardElevated,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("🎸 ${s.title}", color = if (sel) SpotifyGreen else TextPrimary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(8.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val songTitle = songs.firstOrNull { it.id == linkedSongId }?.title ?: ""
                    onSave(meta.copy(customTitle = customTitle, linkedSongId = linkedSongId, linkedSongTitle = songTitle))
                },
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)
            ) {
                Text("Salvar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) }
        }
    )
}

@Composable
private fun ProfileAndBackupDialog(
    profile: MusicianProfile,
    workspaceJson: String,
    onSaveProfile: (MusicianProfile) -> Unit,
    onRestoreJson: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(profile.name) }
    var instrument by remember { mutableStateOf(profile.instrument) }
    var notes by remember { mutableStateOf(profile.tuningNotes) }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val txt = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (!txt.isNullOrBlank()) onRestoreJson(txt)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = { Text("Perfil & Backup Completo", color = StageCyan, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome do Músico") }, singleLine = true)
                OutlinedTextField(value = instrument, onValueChange = { instrument = it }, label = { Text("Instrumento") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas de Afinação") })

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val backupFile = File(context.cacheDir, "StageReaper_Backup.json")
                            backupFile.writeText(workspaceJson)
                            RecordingStorageHelper.shareFile(context, backupFile, mimeType = "application/json")
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Exportar .JSON", color = SpotifyGreen, fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Restaurar .JSON", color = StageCyan, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveProfile(profile.copy(name = name, instrument = instrument, tuningNotes = notes)) },
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)
            ) {
                Text("Salvar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar", color = TextSecondary) }
        }
    )
}

@Composable
private fun BandManagerDialog(
    bands: List<BandProfile>,
    activeBandId: String,
    onSelectBand: (String) -> Unit,
    onCreateBand: (String) -> Unit,
    onDeleteBand: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newBandName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = { Text("Minhas Bandas", color = StageCyan, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                bands.forEach { b ->
                    val sel = b.id == activeBandId
                    Surface(
                        onClick = { onSelectBand(b.id) },
                        color = if (sel) SpotifyGreen.copy(alpha = 0.2f) else CardElevated,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(b.name, color = if (sel) SpotifyGreen else TextPrimary, fontWeight = FontWeight.Bold)
                            if (bands.size > 1) {
                                TextButton(onClick = { onDeleteBand(b.id) }) {
                                    Text("Excluir", color = AlertRed, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = newBandName,
                        onValueChange = { newBandName = it },
                        label = { Text("Nova Banda") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newBandName.isNotBlank()) {
                                onCreateBand(newBandName.trim())
                                newBandName = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)
                    ) {
                        Text("Criar")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar", color = StageCyan) }
        }
    )
}

@Composable
private fun TimeSignatureDialog(
    currentNum: Int,
    currentDen: Int,
    currentSub: Int,
    onApply: (Int, Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var num by remember { mutableIntStateOf(currentNum) }
    var den by remember { mutableIntStateOf(currentDen) }
    var sub by remember { mutableIntStateOf(currentSub) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        title = { Text("Compasso & Subdivisão", color = StageCyan, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Fórmulas Rápidas (Padrão & Ímpares):", color = TextSecondary, fontSize = 12.sp)
                val presets = listOf(
                    "4/4" to (4 to 4),
                    "3/4" to (3 to 4),
                    "6/8" to (6 to 8),
                    "5/4" to (5 to 4),
                    "7/8" to (7 to 8),
                    "9/8" to (9 to 8),
                    "11/8" to (11 to 8),
                    "13/8" to (13 to 8)
                )
                presets.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (lbl, pair) ->
                            val active = num == pair.first && den == pair.second
                            Surface(
                                onClick = {
                                    num = pair.first
                                    den = pair.second
                                },
                                modifier = Modifier.weight(1f),
                                color = if (active) SpotifyGreen else CardElevated,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = lbl,
                                    color = if (active) Color.Black else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                Text("Subdivisão do Click:", color = TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "Semínima", 2 to "Colcheia", 3 to "Tercina", 4 to "Semicol.").forEach { (s, lbl) ->
                        val active = sub == s
                        Surface(
                            onClick = { sub = s },
                            modifier = Modifier.weight(1f),
                            color = if (active) StageCyan else CardElevated,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(lbl, color = if (active) Color.Black else TextPrimary, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 7.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(num, den, sub) }, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)) {
                Text("Aplicar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) }
        }
    )
}
