package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.util.Base64
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

private val BgDark = Color(0xFF0C1016)
private val CardDark = Color(0xFF151C24)
private val CardElevated = Color(0xFF1E2733)
private val CyanAccent = Color(0xFF00E5FF)
private val EmeraldOk = Color(0xFF00E676)
private val AmberWarn = Color(0xFFFFB300)
private val RedAlert = Color(0xFFFF4757)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextSecondary = Color(0xFF94A3B8)

private data class DetectedAudioEndpoint(
    val id: Int,
    val label: String,
    val isUsb: Boolean,
    val isBluetooth: Boolean,
    val isSpeaker: Boolean,
    val isInput: Boolean,
    val deviceInfo: AudioDeviceInfo? = null
)

class MainActivity : ComponentActivity() {

    var volumeKeyAdvanceEnabled: Boolean = false
    var onVolumeNextSong: (() -> Unit)? = null
    var onVolumeScrollDown: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StageReaperTheme {
                StageReaperApp(activity = this)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeyAdvanceEnabled) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                onVolumeNextSong?.invoke()
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                onVolumeScrollDown?.invoke()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
fun StageReaperTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = CyanAccent,
        onPrimary = Color(0xFF002026),
        secondary = EmeraldOk,
        background = BgDark,
        surface = CardDark,
        onBackground = TextPrimary,
        onSurface = TextPrimary,
        error = RedAlert
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StageReaperApp(activity: MainActivity) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val deviceName = remember { resolveDeviceName(context) }

    var nativeBridgeReady by remember { mutableStateOf(false) }
    var nativeErrorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            nativeBridgeReady = NativeAudioBridge.isEngineRunning() || true
            nativeErrorMsg = null
        } catch (t: Throwable) {
            nativeBridgeReady = false
            nativeErrorMsg = "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasAudioPerm = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        val reqs = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            reqs.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            reqs.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        permLauncher.launch(reqs.toTypedArray())
    }

    // Perfis e Modo Básico / Pro
    var bands by remember { mutableStateOf(StageRepository.loadBands(context)) }
    var selectedBandId by remember { mutableStateOf(StageRepository.getSelectedBandId(context)) }
    val currentBand = remember(bands, selectedBandId) {
        bands.find { it.id == selectedBandId } ?: bands.first()
    }
    var isProMode by remember { mutableStateOf(StageRepository.isProMode(context)) }
    var recFormatMode by remember { mutableIntStateOf(StageRepository.getRecFormatMode(context)) }

    // Hardware Detectado Automaticamente pelo Sistema
    var availableInputs by remember { mutableStateOf(listOf<DetectedAudioEndpoint>()) }
    var availableOutputs by remember { mutableStateOf(listOf<DetectedAudioEndpoint>()) }
    var selectedInputEndpoint by remember { mutableStateOf<DetectedAudioEndpoint?>(null) }
    var selectedOutputEndpoint by remember { mutableStateOf<DetectedAudioEndpoint?>(null) }
    var userPinnedOutputType by remember { mutableStateOf<String?>(null) } // "USB", "BT", "SPEAKER"
    var inputEnabled by remember { mutableStateOf(true) }
    var outputEnabled by remember { mutableStateOf(true) }
    var engineRunning by remember { mutableStateOf(false) }
    var activeSampleRate by remember { mutableIntStateOf(48000) }

    // Navegação & Modo Palco
    var selectedTab by remember { mutableIntStateOf(0) }
    var stageModeActive by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var editingBand by remember { mutableStateOf<BandProfile?>(null) }
    var creatingNewBand by remember { mutableStateOf(false) }
    var deletingBandConfirm by remember { mutableStateOf<BandProfile?>(null) }
    var volumeKeysEnabled by remember { mutableStateOf(false) }

    // Áudio, Click & VS
    var inputTrimDb by remember { mutableFloatStateOf(0f) }
    var clickActive by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(currentBand.songs.firstOrNull()?.bpm ?: 120f) }
    var beatsPerBar by remember { mutableIntStateOf(4) }
    var subdivision by remember { mutableIntStateOf(1) }
    var accentFirst by remember { mutableStateOf(true) }
    var clickVolume by remember { mutableFloatStateOf(0.85f) }
    var clickRoute by remember { mutableIntStateOf(1) }
    var vsRoute by remember { mutableIntStateOf(2) }

    var vsLoadedName by remember { mutableStateOf("Nenhuma faixa carregada") }
    var vsPlaying by remember { mutableStateOf(false) }
    var vsVolume by remember { mutableFloatStateOf(0.85f) }
    var vsSpeed by remember { mutableFloatStateOf(1.0f) }
    var vsLoopEnabled by remember { mutableStateOf(false) }
    var vsLoopStart by remember { mutableFloatStateOf(0f) }
    var vsLoopEnd by remember { mutableFloatStateOf(0f) }
    var vsPosSec by remember { mutableFloatStateOf(0f) }
    var vsDurSec by remember { mutableFloatStateOf(0f) }
    var countInActive by remember { mutableStateOf(false) }

    // Afinador
    var tunerMode by remember { mutableIntStateOf(0) }
    var detectedHz by remember { mutableFloatStateOf(0f) }

    // Setlist & Letras
    var selectedSongIndex by remember { mutableIntStateOf(0) }
    val currentSong = currentBand.songs.getOrNull(selectedSongIndex) ?: currentBand.songs.firstOrNull()
    var showChords by remember { mutableStateOf(true) }
    var transposeSemitones by remember { mutableIntStateOf(0) }
    var lyricsFontSize by remember { mutableIntStateOf(16) }
    var autoScrollActive by remember { mutableStateOf(false) }

    // Gravação
    var isRecording by remember { mutableStateOf(false) }
    var recInput by remember { mutableStateOf(true) }
    var recInputVol by remember { mutableFloatStateOf(1.0f) }
    var recVs by remember { mutableStateOf(false) }
    var recVsVol by remember { mutableFloatStateOf(0.70f) }
    var recClick by remember { mutableStateOf(false) }
    var recClickVol by remember { mutableFloatStateOf(0.35f) }
    var chapterMinutes by remember { mutableIntStateOf(30) }
    var currentChapter by remember { mutableIntStateOf(1) }
    var recElapsedSec by remember { mutableIntStateOf(0) }

    // Telemetria
    var peakDb by remember { mutableFloatStateOf(-96f) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var currentBeat by remember { mutableIntStateOf(0) }

    fun safeNative(block: () -> Unit) {
        if (!nativeBridgeReady) return
        try {
            block()
        } catch (t: Throwable) {
            nativeErrorMsg = "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    fun applyHardwareProfile(inEp: DetectedAudioEndpoint?) {
        val isUsbIn = inEp?.isUsb == true
        if (isUsbIn) {
            inputTrimDb = 0f
            safeNative {
                NativeAudioBridge.setInputTrimDb(0f)
                NativeAudioBridge.setMonitorInputMute(true)
                NativeAudioBridge.setNoiseGate(false, -48f, 150f)
                NativeAudioBridge.setHpf(true, 40f)
                NativeAudioBridge.setCompressor(false, -16f, 3f, 0f)
                NativeAudioBridge.setOutputLimiter(true, -1.0f)
            }
        } else {
            inputTrimDb = 2f
            safeNative {
                NativeAudioBridge.setInputTrimDb(2f)
                NativeAudioBridge.setMonitorInputMute(true)
                NativeAudioBridge.setNoiseGate(true, -44f, 150f)
                NativeAudioBridge.setHpf(true, 80f)
                NativeAudioBridge.setCompressor(true, -16f, 3.5f, 2f)
                NativeAudioBridge.setOutputLimiter(true, -1.0f)
            }
        }
    }

    fun forceAndroidOutputRoute(outEp: DetectedAudioEndpoint?) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (outEp == null) {
                    audioManager.clearCommunicationDevice()
                } else {
                    val commDevices = audioManager.availableCommunicationDevices
                    val match = when {
                        outEp.isBluetooth -> commDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        }
                        outEp.isUsb -> commDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
                        }
                        outEp.isSpeaker -> commDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                        else -> commDevices.firstOrNull { it.id == outEp.id }
                    }
                    if (match != null) {
                        audioManager.setCommunicationDevice(match)
                    } else if (outEp.isSpeaker) {
                        audioManager.clearCommunicationDevice()
                        audioManager.isSpeakerphoneOn = true
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                if (outEp?.isBluetooth == true) {
                    audioManager.startBluetoothSco()
                    audioManager.isBluetoothScoOn = true
                } else {
                    audioManager.stopBluetoothSco()
                    audioManager.isBluetoothScoOn = false
                    audioManager.isSpeakerphoneOn = outEp?.isSpeaker == true
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun applyAudioRouting(
        inEp: DetectedAudioEndpoint?,
        inAct: Boolean,
        outEp: DetectedAudioEndpoint?,
        outAct: Boolean
    ) {
        if (!hasAudioPerm || !nativeBridgeReady) return
        try {
            forceAndroidOutputRoute(if (outAct) outEp else null)
            val started = NativeAudioBridge.startEngine(
                inDeviceId = inEp?.id ?: 0,
                inEnabled = inAct && inEp != null,
                outDeviceId = outEp?.id ?: 0,
                outEnabled = outAct && outEp != null,
                isOutputUsb = outEp?.isUsb == true
            )
            engineRunning = started
            if (started) {
                activeSampleRate = NativeAudioBridge.getActiveSampleRate().takeIf { it > 0 } ?: 48000
                applyHardwareProfile(inEp)
                NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                NativeAudioBridge.setRecordMatrix(recInput, recInputVol, recVs, recVsVol, recClick, recClickVol)
                val inName = if (inAct && inEp != null) inEp.label else "Entrada Desligada"
                val outName = if (outAct && outEp != null) outEp.label else "Saída Desligada"
                StageAudioService.syncService(
                    context = context,
                    active = true,
                    statusText = "$deviceName • IN: $inName • OUT: $outName",
                    isRecording = isRecording
                )
            }
        } catch (t: Throwable) {
            nativeErrorMsg = "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    fun refreshDetectedHardware(autoPickInput: Boolean) {
        val ins = mutableListOf<DetectedAudioEndpoint>()
        val outs = mutableListOf<DetectedAudioEndpoint>()

        try {
            for (dev in audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                val isUsb = dev.type == AudioDeviceInfo.TYPE_USB_DEVICE || dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
                val isBt = dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                val isBuiltInMic = dev.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
                if (isUsb || isBt || isBuiltInMic) {
                    val customName = dev.productName?.toString()?.trim().orEmpty()
                    val label = when {
                        isUsb && customName.isNotBlank() -> "USB: $customName"
                        isUsb -> "Joyo Momix (USB)"
                        isBt -> if (customName.isNotBlank()) "BT: $customName" else "Bluetooth"
                        else -> "Mic Interno ($deviceName)"
                    }
                    if (ins.none { it.label == label }) {
                        ins.add(DetectedAudioEndpoint(dev.id, label, isUsb, isBt, isSpeaker = false, isInput = true, deviceInfo = dev))
                    }
                }
            }
        } catch (_: Throwable) {
        }

        try {
            val allOutDevices = buildList {
                addAll(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    addAll(audioManager.availableCommunicationDevices)
                }
            }
            for (dev in allOutDevices) {
                if (!dev.isSink && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) continue
                val isUsb = dev.type == AudioDeviceInfo.TYPE_USB_DEVICE || dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
                val isBt = dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                val isWired = dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                val isSpeaker = dev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER

                if (isUsb || isBt || isWired || isSpeaker) {
                    val customName = dev.productName?.toString()?.trim().orEmpty()
                    val label = when {
                        isUsb && customName.isNotBlank() -> "USB: $customName"
                        isUsb -> "Joyo Momix (USB)"
                        isBt -> if (customName.isNotBlank()) "BT: $customName" else "Bluetooth"
                        isWired -> if (customName.isNotBlank()) "Fone: $customName" else "Fone Cabo"
                        else -> "Celular ($deviceName)"
                    }
                    if (outs.none { it.label == label }) {
                        outs.add(DetectedAudioEndpoint(dev.id, label, isUsb, isBt, isSpeaker, isInput = false, deviceInfo = dev))
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // Garante que o alto-falante do celular sempre apareça como opção mesmo com USB/BT plugado
        if (outs.none { it.isSpeaker }) {
            outs.add(
                DetectedAudioEndpoint(
                    id = 0,
                    label = "Celular ($deviceName)",
                    isUsb = false,
                    isBluetooth = false,
                    isSpeaker = true,
                    isInput = false
                )
            )
        }

        availableInputs = ins
        availableOutputs = outs

        // Entrada: sempre automática priorizando USB (Momix) quando plugada
        val nextIn = if (autoPickInput) {
            ins.firstOrNull { it.isUsb } ?: ins.firstOrNull()
        } else {
            ins.find { it.id == selectedInputEndpoint?.id } ?: ins.firstOrNull { it.isUsb } ?: ins.firstOrNull()
        }

        // Saída: respeita a escolha manual do usuário (Bluetooth, Celular ou Joyo USB)
        val nextOut = when (userPinnedOutputType) {
            "BT" -> outs.firstOrNull { it.isBluetooth } ?: outs.firstOrNull { it.isUsb } ?: outs.firstOrNull()
            "SPEAKER" -> outs.firstOrNull { it.isSpeaker } ?: outs.firstOrNull()
            "USB" -> outs.firstOrNull { it.isUsb } ?: outs.firstOrNull()
            else -> outs.firstOrNull { it.isUsb }
                ?: outs.firstOrNull { it.isBluetooth }
                ?: outs.firstOrNull { it.isSpeaker }
                ?: outs.firstOrNull()
        }

        selectedInputEndpoint = nextIn
        selectedOutputEndpoint = nextOut

        if (hasAudioPerm) {
            applyAudioRouting(nextIn, inputEnabled, nextOut, outputEnabled)
        }
    }

    LaunchedEffect(hasAudioPerm, nativeBridgeReady) {
        if (hasAudioPerm && nativeBridgeReady) {
            delay(300)
            refreshDetectedHardware(autoPickInput = true)
        }
    }

    DisposableEffect(hasAudioPerm, nativeBridgeReady) {
        val handler = Handler(Looper.getMainLooper())
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                if (hasAudioPerm && nativeBridgeReady && !isRecording) {
                    refreshDetectedHardware(autoPickInput = true)
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                if (hasAudioPerm && nativeBridgeReady && !isRecording) {
                    refreshDetectedHardware(autoPickInput = true)
                }
            }
        }
        try {
            audioManager.registerAudioDeviceCallback(callback, handler)
        } catch (_: Throwable) {
        }
        onDispose {
            try {
                audioManager.unregisterAudioDeviceCallback(callback)
            } catch (_: Throwable) {
            }
        }
    }

    LaunchedEffect(volumeKeysEnabled, selectedSongIndex, currentBand) {
        activity.volumeKeyAdvanceEnabled = volumeKeysEnabled
        activity.onVolumeNextSong = {
            if (currentBand.songs.isNotEmpty()) {
                selectedSongIndex = (selectedSongIndex + 1) % currentBand.songs.size
                transposeSemitones = 0
                currentBand.songs.getOrNull(selectedSongIndex)?.let { next ->
                    if (next.autoBpm) {
                        bpm = next.bpm
                        beatsPerBar = next.beatsPerBar
                        safeNative {
                            NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                        }
                    }
                }
            }
        }
        activity.onVolumeScrollDown = {
            autoScrollActive = !autoScrollActive
        }
    }

    LaunchedEffect(nativeBridgeReady) {
        var secTick = 0
        while (true) {
            delay(70)
            if (nativeBridgeReady) {
                try {
                    if (NativeAudioBridge.isEngineRunning()) {
                        peakDb = NativeAudioBridge.getInputPeakDb()
                        grDb = NativeAudioBridge.getGainReductionDb()
                        currentBeat = NativeAudioBridge.getCurrentBeat()
                        vsPlaying = NativeAudioBridge.isVsPlaying()
                        countInActive = NativeAudioBridge.isCountInActive()
                        vsPosSec = NativeAudioBridge.getVsPositionSec()
                        vsDurSec = NativeAudioBridge.getVsDurationSec()
                        if (tunerMode != 0) {
                            detectedHz = NativeAudioBridge.getDetectedPitchHz()
                        }
                        if (isRecording) {
                            currentChapter = NativeAudioBridge.getCurrentChapter()
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            secTick += 70
            if (secTick >= 1000) {
                secTick = 0
                if (isRecording) recElapsedSec++
            }
        }
    }

    val vsPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                Toast.makeText(context, "Carregando VS...", Toast.LENGTH_SHORT).show()
                val res = StageParsers.decodeAudioUriToPcm(context, uri)
                res.onSuccess { pcm ->
                    safeNative {
                        NativeAudioBridge.loadVsTrack(pcm.pcmStereo, pcm.numFrames, pcm.sampleRate)
                        vsDurSec = NativeAudioBridge.getVsDurationSec()
                    }
                    vsLoadedName = uri.lastPathSegment?.substringAfterLast("/") ?: "Faixa VS"
                    vsLoopStart = 0f
                    vsLoopEnd = vsDurSec
                    vsLoopEnabled = false
                    Toast.makeText(context, "VS pronto (${formatTime(vsDurSec)})", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Erro ao abrir áudio", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun selectSong(index: Int) {
        val song = currentBand.songs.getOrNull(index) ?: return
        selectedSongIndex = index
        transposeSemitones = 0
        if (song.autoBpm) {
            bpm = song.bpm
            beatsPerBar = song.beatsPerBar
            subdivision = song.subdivision
            safeNative {
                NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
            }
        }
        if (song.autoVs && song.vsUri.isNotBlank()) {
            scope.launch {
                val res = StageParsers.decodeAudioUriToPcm(context, Uri.parse(song.vsUri))
                res.onSuccess { pcm ->
                    safeNative {
                        NativeAudioBridge.loadVsTrack(pcm.pcmStereo, pcm.numFrames, pcm.sampleRate)
                        vsDurSec = NativeAudioBridge.getVsDurationSec()
                    }
                    vsLoadedName = song.title
                }
            }
        }
    }

    fun performCleanExit() {
        isRecording = false
        safeNative {
            NativeAudioBridge.stopRecording()
            NativeAudioBridge.stopEngine()
        }
        forceAndroidOutputRoute(null)
        StageAudioService.syncService(context, active = false, statusText = "", isRecording = false)
        activity.finish()
    }

    if (stageModeActive) {
        StagePerformanceOverlay(
            band = currentBand,
            song = currentSong,
            songIndex = selectedSongIndex,
            totalSongs = currentBand.songs.size,
            bpm = bpm,
            beatsPerBar = beatsPerBar,
            currentBeat = currentBeat,
            clickActive = clickActive,
            vsPlaying = vsPlaying,
            countInActive = countInActive,
            isRecording = isRecording,
            showChords = showChords,
            transposeSemitones = transposeSemitones,
            fontSize = lyricsFontSize,
            onToggleClick = {
                clickActive = !clickActive
                safeNative {
                    NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                }
            },
            onStartWithCountIn = { safeNative { NativeAudioBridge.startVsWithCountIn() } },
            onToggleVs = {
                val next = !vsPlaying
                safeNative { NativeAudioBridge.setVsPlayback(next) }
                vsPlaying = next
            },
            onPrevSong = {
                if (currentBand.songs.isNotEmpty()) {
                    val prev = if (selectedSongIndex - 1 < 0) currentBand.songs.size - 1 else selectedSongIndex - 1
                    selectSong(prev)
                }
            },
            onNextSong = {
                if (currentBand.songs.isNotEmpty()) {
                    selectSong((selectedSongIndex + 1) % currentBand.songs.size)
                }
            },
            onExitStageMode = { stageModeActive = false }
        )
        return
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark)
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.widthIn(max = 150.dp)) {
                        Text(
                            text = currentBand.name,
                            color = TextPrimary,
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (engineRunning) "● ${activeSampleRate / 1000}kHz" else "● Pronto",
                            color = if (engineRunning) EmeraldOk else TextSecondary,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        bands.forEach { band ->
                            val active = band.id == currentBand.id
                            Box(
                                modifier = Modifier.clickable {
                                    selectedBandId = band.id
                                    selectedSongIndex = 0
                                    StageRepository.setSelectedBandId(context, band.id)
                                }
                            ) {
                                BandAvatarCircle(
                                    name = band.name,
                                    logoBase64 = band.logoBase64,
                                    selected = active,
                                    sizeDp = 34
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(CardElevated)
                                .clickable { editingBand = currentBand },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Editar", tint = TextPrimary, modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgDark)
                            .padding(2.dp)
                    ) {
                        ModeChip("Básico", !isProMode) {
                            isProMode = false
                            StageRepository.setProMode(context, false)
                        }
                        ModeChip("Pro", isProMode) {
                            isProMode = true
                            StageRepository.setProMode(context, true)
                        }
                    }

                    Button(
                        onClick = { stageModeActive = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CardElevated, contentColor = TextPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("Palco", fontWeight = FontWeight.Bold, fontSize = 11.sp, softWrap = false)
                    }

                    Button(
                        onClick = {
                            if (isRecording || vsPlaying || clickActive) showExitConfirm = true
                            else performCleanExit()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("Sair", fontWeight = FontWeight.Bold, fontSize = 11.sp, softWrap = false)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentBand.name,
                                color = TextPrimary,
                                fontWeight = FontWeight.Black,
                                fontSize = 20.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val statusColor = when {
                                nativeErrorMsg != null -> AmberWarn
                                engineRunning -> EmeraldOk
                                else -> TextSecondary
                            }
                            val statusText = when {
                                nativeErrorMsg != null -> "● $nativeErrorMsg"
                                engineRunning -> "● Motor ${activeSampleRate / 1000}kHz Ativo • $deviceName"
                                else -> "● Preparando áudio • $deviceName"
                            }
                            Text(
                                text = statusText,
                                color = statusColor,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(BgDark)
                                .padding(2.dp)
                        ) {
                            ModeChip("Básico", !isProMode) {
                                isProMode = false
                                StageRepository.setProMode(context, false)
                            }
                            ModeChip("Pro", isProMode) {
                                isProMode = true
                                StageRepository.setProMode(context, true)
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Button(
                            onClick = { stageModeActive = true },
                            colors = ButtonDefaults.buttonColors(containerColor = CardElevated, contentColor = TextPrimary),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("Palco", fontWeight = FontWeight.Bold, fontSize = 13.sp, softWrap = false)
                        }

                        Spacer(Modifier.width(6.dp))

                        Button(
                            onClick = {
                                if (isRecording || vsPlaying || clickActive) showExitConfirm = true
                                else performCleanExit()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("Sair", fontWeight = FontWeight.Bold, fontSize = 13.sp, softWrap = false)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        bands.forEach { band ->
                            val active = band.id == currentBand.id
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(68.dp)
                                    .clickable {
                                        selectedBandId = band.id
                                        selectedSongIndex = 0
                                        StageRepository.setSelectedBandId(context, band.id)
                                        band.songs.firstOrNull()?.let { first ->
                                            if (first.autoBpm) {
                                                bpm = first.bpm
                                                beatsPerBar = first.beatsPerBar
                                                safeNative {
                                                    NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                                                }
                                            }
                                        }
                                    }
                            ) {
                                BandAvatarCircle(
                                    name = band.name,
                                    logoBase64 = band.logoBase64,
                                    selected = active,
                                    sizeDp = 56
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = band.name,
                                    color = if (active) CyanAccent else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(64.dp)
                                .clickable { editingBand = currentBand }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(CardElevated)
                                    .border(1.5.dp, TextSecondary.copy(alpha = 0.5f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Editar Banda", tint = TextPrimary)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Editar",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            val tabs = listOf("VS & Click", "Mixer", "Afinador", "Setlist", "Gravar")
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val dbStr = if (peakDb <= -90f) "-96dB" else "${peakDb.roundToInt()}dB"
                    Text(
                        text = "IN $dbStr",
                        color = if (peakDb > -3f) RedAlert else EmeraldOk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        softWrap = false
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tabs.forEachIndexed { idx, label ->
                            val sel = selectedTab == idx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) CyanAccent else BgDark)
                                    .clickable {
                                        selectedTab = idx
                                        if (idx != 2 && tunerMode != 0) {
                                            tunerMode = 0
                                            safeNative { NativeAudioBridge.setTunerMode(0) }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (sel) Color.Black else if (idx == 4 && isRecording) RedAlert else TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BgDark)
                ) {
                    TelemetryStripBar(
                        peakDb = peakDb,
                        grDb = grDb,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )

                    NavigationBar(containerColor = CardDark, tonalElevation = 4.dp) {
                        tabs.forEachIndexed { idx, label ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = {
                                    selectedTab = idx
                                    if (idx != 2 && tunerMode != 0) {
                                        tunerMode = 0
                                        safeNative { NativeAudioBridge.setTunerMode(0) }
                                    }
                                },
                                icon = {
                                    val glyph = when (idx) {
                                        0 -> "▶"
                                        1 -> "🎚"
                                        2 -> "🎯"
                                        3 -> "🎵"
                                        else -> if (isRecording) "●" else "⏺"
                                    }
                                    Text(
                                        text = glyph,
                                        fontSize = 16.sp,
                                        color = when {
                                            idx == 4 && isRecording -> RedAlert
                                            selectedTab == idx -> CyanAccent
                                            else -> TextSecondary
                                        }
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                0 -> VsAndClickSection(
                    isProMode = isProMode,
                    bpm = bpm,
                    beatsPerBar = beatsPerBar,
                    subdivision = subdivision,
                    accentFirst = accentFirst,
                    clickVolume = clickVolume,
                    clickActive = clickActive,
                    currentBeat = currentBeat,
                    clickRoute = clickRoute,
                    vsRoute = vsRoute,
                    vsLoadedName = vsLoadedName,
                    vsPlaying = vsPlaying,
                    countInActive = countInActive,
                    vsVolume = vsVolume,
                    vsSpeed = vsSpeed,
                    vsLoopEnabled = vsLoopEnabled,
                    vsLoopStart = vsLoopStart,
                    vsLoopEnd = vsLoopEnd,
                    vsPosSec = vsPosSec,
                    vsDurSec = vsDurSec,
                    onBpmChange = {
                        bpm = it.coerceIn(30f, 300f)
                        safeNative { NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume) }
                    },
                    onToggleClick = {
                        clickActive = !clickActive
                        safeNative { NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume) }
                    },
                    onBeatsChange = {
                        beatsPerBar = it
                        safeNative { NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume) }
                    },
                    onSubdivChange = {
                        subdivision = it
                        safeNative { NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume) }
                    },
                    onAccentChange = {
                        accentFirst = it
                        safeNative { NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume) }
                    },
                    onClickVolChange = {
                        clickVolume = it
                        safeNative { NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume) }
                    },
                    onClickRouteChange = {
                        clickRoute = it
                        safeNative { NativeAudioBridge.setClickRoute(it) }
                    },
                    onVsRouteChange = {
                        vsRoute = it
                        safeNative { NativeAudioBridge.setVsRoute(it) }
                    },
                    onPickVsFile = { vsPickerLauncher.launch("audio/*") },
                    onToggleVsPlay = {
                        val next = !vsPlaying
                        safeNative { NativeAudioBridge.setVsPlayback(next) }
                        vsPlaying = next
                    },
                    onStartCountIn = { safeNative { NativeAudioBridge.startVsWithCountIn() } },
                    onSeekVs = { safeNative { NativeAudioBridge.seekVsSeconds(it) } },
                    onVsVolChange = {
                        vsVolume = it
                        safeNative { NativeAudioBridge.setVsVolume(it) }
                    },
                    onVsSpeedChange = {
                        vsSpeed = it
                        safeNative { NativeAudioBridge.setVsSpeed(it) }
                    },
                    onLoopChange = { en, s, e ->
                        vsLoopEnabled = en
                        vsLoopStart = s
                        vsLoopEnd = e
                        safeNative { NativeAudioBridge.setVsLoop(en, s, e) }
                    }
                )

                1 -> {
                    HardwareIoCard(
                        title = "ENTRADA (IN) • Automática",
                        activeLabel = if (inputEnabled) (selectedInputEndpoint?.label ?: "Sem entrada") else "Desligada",
                        enabled = inputEnabled,
                        endpoints = availableInputs,
                        selectedLabel = selectedInputEndpoint?.label,
                        onToggleEnabled = { en ->
                            inputEnabled = en
                            applyAudioRouting(selectedInputEndpoint, inputEnabled, selectedOutputEndpoint, outputEnabled)
                        },
                        onSelectEndpoint = { ep ->
                            selectedInputEndpoint = ep
                            inputEnabled = true
                            applyAudioRouting(ep, true, selectedOutputEndpoint, outputEnabled)
                        },
                        onRefresh = { refreshDetectedHardware(autoPickInput = true) }
                    )

                    HardwareIoCard(
                        title = "SAÍDA (OUT) • Joyo, Bluetooth ou Celular",
                        activeLabel = if (outputEnabled) (selectedOutputEndpoint?.label ?: "Sem saída") else "Desligada",
                        enabled = outputEnabled,
                        endpoints = availableOutputs,
                        selectedLabel = selectedOutputEndpoint?.label,
                        onToggleEnabled = { en ->
                            outputEnabled = en
                            applyAudioRouting(selectedInputEndpoint, inputEnabled, selectedOutputEndpoint, outputEnabled)
                        },
                        onSelectEndpoint = { ep ->
                            selectedOutputEndpoint = ep
                            outputEnabled = true
                            userPinnedOutputType = when {
                                ep.isBluetooth -> "BT"
                                ep.isUsb -> "USB"
                                else -> "SPEAKER"
                            }
                            applyAudioRouting(selectedInputEndpoint, inputEnabled, ep, true)
                            Toast.makeText(context, "Saída: ${ep.label}", Toast.LENGTH_SHORT).show()
                        },
                        onRefresh = { refreshDetectedHardware(autoPickInput = false) }
                    )

                    MixerCleanSection(
                        isProMode = isProMode,
                        isUsbInput = selectedInputEndpoint?.isUsb == true,
                        inputTrimDb = inputTrimDb,
                        onTrimChange = {
                            inputTrimDb = it
                            safeNative { NativeAudioBridge.setInputTrimDb(it) }
                        }
                    )
                }

                2 -> TunerCleanSection(
                    tunerMode = tunerMode,
                    detectedHz = detectedHz,
                    onModeChange = {
                        tunerMode = it
                        safeNative { NativeAudioBridge.setTunerMode(it) }
                    }
                )

                3 -> SetlistCleanSection(
                    context = context,
                    isProMode = isProMode,
                    bands = bands,
                    currentBand = currentBand,
                    selectedSongIndex = selectedSongIndex,
                    showChords = showChords,
                    transposeSemitones = transposeSemitones,
                    fontSize = lyricsFontSize,
                    autoScrollActive = autoScrollActive,
                    volumeKeysEnabled = volumeKeysEnabled,
                    onSelectSong = { selectSong(it) },
                    onToggleChords = { showChords = !showChords },
                    onTranspose = { transposeSemitones = (transposeSemitones + it).coerceIn(-11, 11) },
                    onFontSizeChange = { lyricsFontSize = (lyricsFontSize + it).coerceIn(12, 26) },
                    onToggleAutoScroll = { autoScrollActive = !autoScrollActive },
                    onToggleVolumeKeys = { volumeKeysEnabled = it },
                    onSeekSection = { sec ->
                        safeNative {
                            NativeAudioBridge.seekVsSeconds(sec)
                            if (!vsPlaying) {
                                NativeAudioBridge.setVsPlayback(true)
                                vsPlaying = true
                            }
                        }
                    },
                    onUpdateBands = { updated ->
                        bands = updated
                        StageRepository.saveBands(context, updated)
                        if (selectedSongIndex >= currentBand.songs.size) {
                            selectedSongIndex = 0
                        }
                    },
                    onSelectBand = { id ->
                        selectedBandId = id
                        selectedSongIndex = 0
                        StageRepository.setSelectedBandId(context, id)
                    }
                )

                4 -> RecorderCleanSection(
                    context = context,
                    isProMode = isProMode,
                    currentBand = currentBand,
                    isRecording = isRecording,
                    recFormatMode = recFormatMode,
                    recElapsedSec = recElapsedSec,
                    currentChapter = currentChapter,
                    chapterMinutes = chapterMinutes,
                    recInput = recInput,
                    recInputVol = recInputVol,
                    recVs = recVs,
                    recVsVol = recVsVol,
                    recClick = recClick,
                    recClickVol = recClickVol,
                    onFormatChange = {
                        recFormatMode = it
                        StageRepository.setRecFormatMode(context, it)
                    },
                    onChapterMinChange = { chapterMinutes = it },
                    onMatrixChange = { rIn, vIn, rVs, vVs, rCl, vCl ->
                        recInput = rIn; recInputVol = vIn
                        recVs = rVs; recVsVol = vVs
                        recClick = rCl; recClickVol = vCl
                        safeNative { NativeAudioBridge.setRecordMatrix(rIn, vIn, rVs, vVs, rCl, vCl) }
                    },
                    onStartRec = {
                        val dir = getRecordingsDir(context)
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                        val safeBand = currentBand.name.replace(Regex("[^a-zA-Z0-9]"), "")
                        val baseName = "${safeBand}_$stamp"
                        var ok = false
                        safeNative {
                            ok = NativeAudioBridge.startRecording(dir.absolutePath, baseName, chapterMinutes, recFormatMode)
                        }
                        if (ok) {
                            isRecording = true
                            recElapsedSec = 0
                            currentChapter = 1
                            StageAudioService.syncService(
                                context,
                                active = true,
                                statusText = "Gravando ${currentBand.name} • $deviceName",
                                isRecording = true
                            )
                        }
                    },
                    onSplitChapter = { safeNative { NativeAudioBridge.splitNewChapter() } },
                    onStopRec = {
                        safeNative { NativeAudioBridge.stopRecording() }
                        isRecording = false
                        StageAudioService.syncService(
                            context,
                            active = true,
                            statusText = "$deviceName • Motor ${activeSampleRate / 1000}kHz Ativo",
                            isRecording = false
                        )
                    },
                    onLoadTakeIntoPlayer = { file ->
                        scope.launch {
                            val res = StageParsers.decodeAudioUriToPcm(context, Uri.fromFile(file))
                            res.onSuccess { pcm ->
                                safeNative {
                                    NativeAudioBridge.loadVsTrack(pcm.pcmStereo, pcm.numFrames, pcm.sampleRate)
                                    vsDurSec = NativeAudioBridge.getVsDurationSec()
                                }
                                vsLoadedName = file.name
                                vsLoopStart = 0f
                                vsLoopEnd = vsDurSec
                                selectedTab = 0
                                Toast.makeText(context, "Take carregado no VS!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
            }
        }
    }

    if (editingBand != null || creatingNewBand) {
        val target = editingBand ?: BandProfile(name = "", styleTag = "Rock / Metal")
        var nameInput by remember { mutableStateOf(target.name) }
        var styleInput by remember { mutableStateOf(target.styleTag) }
        var logoBase64State by remember { mutableStateOf(target.logoBase64) }

        val pickLogoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                val encoded = encodeUriToSquareBase64(context, uri)
                if (encoded != null) logoBase64State = encoded
            }
        }

        AlertDialog(
            onDismissRequest = {
                editingBand = null
                creatingNewBand = false
            },
            title = { Text(if (creatingNewBand) "Nova Banda" else "Editar ${target.name}") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BandAvatarCircle(
                        name = nameInput.ifBlank { "Banda" },
                        logoBase64 = logoBase64State,
                        selected = true,
                        sizeDp = 76
                    )
                    OutlinedButton(onClick = { pickLogoLauncher.launch("image/*") }) {
                        Text("Escolher Foto da Galeria")
                    }
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Nome da Banda") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = styleInput,
                        onValueChange = { styleInput = it },
                        label = { Text("Estilo") },
                        singleLine = true
                    )
                    if (!creatingNewBand && bands.size > 1) {
                        TextButton(
                            onClick = {
                                val toDelete = target
                                editingBand = null
                                deletingBandConfirm = toDelete
                            }
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = RedAlert, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Excluir esta Banda", color = RedAlert, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cleanName = nameInput.trim()
                    if (cleanName.isNotBlank()) {
                        val updatedList = if (creatingNewBand) {
                            val newBand = BandProfile(
                                name = cleanName,
                                styleTag = styleInput.trim().ifBlank { "Rock" },
                                logoBase64 = logoBase64State
                            )
                            selectedBandId = newBand.id
                            StageRepository.setSelectedBandId(context, newBand.id)
                            bands + newBand
                        } else {
                            bands.map { b ->
                                if (b.id == target.id) b.copy(
                                    name = cleanName,
                                    styleTag = styleInput.trim(),
                                    logoBase64 = logoBase64State
                                ) else b
                            }
                        }
                        bands = updatedList
                        StageRepository.saveBands(context, updatedList)
                        editingBand = null
                        creatingNewBand = false
                    }
                }) { Text("Salvar") }
            },
            dismissButton = {
                Row {
                    if (!creatingNewBand) {
                        TextButton(onClick = {
                            editingBand = null
                            creatingNewBand = true
                        }) { Text("+ Nova", color = CyanAccent) }
                    }
                    TextButton(onClick = {
                        editingBand = null
                        creatingNewBand = false
                    }) { Text("Fechar") }
                }
            }
        )
    }

    if (deletingBandConfirm != null) {
        val target = deletingBandConfirm!!
        AlertDialog(
            onDismissRequest = { deletingBandConfirm = null },
            title = { Text("Excluir ${target.name}?") },
            text = { Text("Todas as músicas e configurações desta banda serão removidas.") },
            confirmButton = {
                TextButton(onClick = {
                    val remaining = bands.filter { it.id != target.id }
                    if (remaining.isNotEmpty()) {
                        bands = remaining
                        selectedBandId = remaining.first().id
                        selectedSongIndex = 0
                        StageRepository.saveBands(context, remaining)
                        StageRepository.setSelectedBandId(context, selectedBandId)
                    }
                    deletingBandConfirm = null
                }) {
                    Text("Excluir", color = RedAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingBandConfirm = null }) { Text("Cancelar") }
            }
        )
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Encerrar StageReaper?") },
            text = { Text("Há áudio ou gravação em andamento. Deseja encerrar tudo e sair?") },
            confirmButton = {
                TextButton(onClick = { performCleanExit() }) {
                    Text("Sair", color = RedAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun HardwareIoCard(
    title: String,
    activeLabel: String,
    enabled: Boolean,
    endpoints: List<DetectedAudioEndpoint>,
    selectedLabel: String?,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectEndpoint: (DetectedAudioEndpoint) -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.6.sp)
                Text(
                    text = activeLabel,
                    color = if (enabled) TextSecondary else RedAlert,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Atualizar dispositivos", tint = CyanAccent, modifier = Modifier.size(18.dp))
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = CyanAccent
                )
            )
        }

        if (endpoints.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                endpoints.forEach { ep ->
                    val isSel = enabled && ep.label == selectedLabel
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) CardElevated else BgDark)
                            .border(
                                width = 1.dp,
                                color = if (isSel) CyanAccent else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectEndpoint(ep) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = ep.label,
                            color = if (isSel) CyanAccent else TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryStripBar(
    peakDb: Float,
    grDb: Float,
    modifier: Modifier = Modifier
) {
    val norm = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)
    val barColor = when {
        peakDb > -3f -> RedAlert
        peakDb > -12f -> AmberWarn
        else -> EmeraldOk
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val dbStr = if (peakDb <= -90f) "-96 dBFS" else "${peakDb.roundToInt()} dBFS"
            Text(
                text = "IN: $dbStr  |  Limiter: -1,0 dB",
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "GR: -${String.format(Locale.US, "%.0f", grDb)} dB",
                color = CyanAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(BgDark)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(norm.coerceAtLeast(0.04f))
                    .fillMaxHeight()
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun VsAndClickSection(
    isProMode: Boolean,
    bpm: Float,
    beatsPerBar: Int,
    subdivision: Int,
    accentFirst: Boolean,
    clickVolume: Float,
    clickActive: Boolean,
    currentBeat: Int,
    clickRoute: Int,
    vsRoute: Int,
    vsLoadedName: String,
    vsPlaying: Boolean,
    countInActive: Boolean,
    vsVolume: Float,
    vsSpeed: Float,
    vsLoopEnabled: Boolean,
    vsLoopStart: Float,
    vsLoopEnd: Float,
    vsPosSec: Float,
    vsDurSec: Float,
    onBpmChange: (Float) -> Unit,
    onToggleClick: () -> Unit,
    onBeatsChange: (Int) -> Unit,
    onSubdivChange: (Int) -> Unit,
    onAccentChange: (Boolean) -> Unit,
    onClickVolChange: (Float) -> Unit,
    onClickRouteChange: (Int) -> Unit,
    onVsRouteChange: (Int) -> Unit,
    onPickVsFile: () -> Unit,
    onToggleVsPlay: () -> Unit,
    onStartCountIn: () -> Unit,
    onSeekVs: (Float) -> Unit,
    onVsVolChange: (Float) -> Unit,
    onVsSpeedChange: (Float) -> Unit,
    onLoopChange: (Boolean, Float, Float) -> Unit
) {
    var tapTimes by remember { mutableStateOf(listOf<Long>()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("METRÔNOMO & COMPASSO", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val now = System.currentTimeMillis()
                    val recent = (tapTimes + now).filter { now - it < 3000L }.takeLast(5)
                    tapTimes = recent
                    if (recent.size >= 2) {
                        val avgMs = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
                        if (avgMs > 180f) onBpmChange(60000f / avgMs)
                    }
                },
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("TAP TEMPO", fontWeight = FontWeight.Bold, softWrap = false)
            }

            Button(
                onClick = onToggleClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (clickActive) RedAlert else CyanAccent,
                    contentColor = Color.Black
                ),
                modifier = Modifier.weight(1.2f).height(46.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (clickActive) "PARAR CLICK" else "INICIAR CLICK", fontWeight = FontWeight.Black, softWrap = false)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (b in 1..beatsPerBar) {
                val lit = clickActive && ((currentBeat == 0 && b == beatsPerBar) || currentBeat == b)
                Box(
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (lit && b == 1) RedAlert else if (lit) CyanAccent else CardElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Text(b.toString(), color = if (lit) Color.Black else TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { onBpmChange(bpm - 1f) }) { Text("-1", color = CyanAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            Text("${bpm.roundToInt()} BPM", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Black, softWrap = false)
            IconButton(onClick = { onBpmChange(bpm + 1f) }) { Text("+1", color = CyanAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }

        Slider(value = bpm, onValueChange = onBpmChange, valueRange = 40f..240f)

        RouteSelectorLine("Click:", clickRoute, onClickRouteChange)

        if (isProMode) {
            Text("Compasso:", color = TextSecondary, fontSize = 11.sp)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(2, 3, 4, 5, 6, 7).forEach { b ->
                    FilterChip(
                        selected = beatsPerBar == b,
                        onClick = { onBeatsChange(b) },
                        label = { Text("$b/4", fontSize = 11.sp, softWrap = false) }
                    )
                }
            }

            Text("Subdivisão:", color = TextSecondary, fontSize = 11.sp)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(1 to "Semínima", 2 to "Colcheia", 3 to "Tercina", 4 to "Semicolcheia").forEach { (s, lbl) ->
                    FilterChip(
                        selected = subdivision == s,
                        onClick = { onSubdivChange(s) },
                        label = { Text(lbl, fontSize = 11.sp, softWrap = false) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Acento no tempo 1", color = TextSecondary, fontSize = 12.sp)
                Switch(checked = accentFirst, onCheckedChange = onAccentChange)
            }
        }

        Text("Volume Click: ${(clickVolume * 100).roundToInt()}%", color = TextSecondary, fontSize = 12.sp)
        Slider(value = clickVolume, onValueChange = onClickVolChange, valueRange = 0f..1.2f)

        HorizontalDivider(color = BgDark)

        Text("BACKING TRACK / VS", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = vsLoadedName,
                color = CyanAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onPickVsFile) {
                Text("Abrir VS", fontSize = 12.sp, softWrap = false)
            }
        }

        if (vsDurSec > 0f) {
            Slider(value = vsPosSec.coerceIn(0f, vsDurSec), onValueChange = onSeekVs, valueRange = 0f..vsDurSec)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(vsPosSec), color = TextSecondary, fontSize = 11.sp)
                Text(formatTime(vsDurSec), color = TextSecondary, fontSize = 11.sp)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onToggleVsPlay,
                enabled = vsDurSec > 0f,
                colors = ButtonDefaults.buttonColors(containerColor = if (vsPlaying) AmberWarn else CyanAccent, contentColor = Color.Black),
                modifier = Modifier.weight(1f)
            ) {
                Text(if (vsPlaying) "PAUSAR VS" else "PLAY VS", fontWeight = FontWeight.Bold, softWrap = false)
            }
            OutlinedButton(
                onClick = onStartCountIn,
                enabled = vsDurSec > 0f,
                modifier = Modifier.weight(1.1f)
            ) {
                Text(if (countInActive) "CONTANDO..." else "COUNT-IN", fontSize = 11.sp, softWrap = false)
            }
        }

        RouteSelectorLine("VS:", vsRoute, onVsRouteChange)

        if (isProMode && vsDurSec > 0f) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0.75f to "75%", 0.85f to "85%", 1.0f to "100%").forEach { (spd, lbl) ->
                    FilterChip(
                        selected = kotlin.math.abs(vsSpeed - spd) < 0.02f,
                        onClick = { onVsSpeedChange(spd) },
                        label = { Text(lbl, fontSize = 11.sp, softWrap = false) }
                    )
                }
                OutlinedButton(onClick = { onLoopChange(vsLoopEnabled, vsPosSec, vsLoopEnd.coerceAtLeast(vsPosSec + 1f)) }) {
                    Text("A:${formatTime(vsLoopStart)}", fontSize = 11.sp, softWrap = false)
                }
                OutlinedButton(onClick = { onLoopChange(true, vsLoopStart, vsPosSec) }) {
                    Text("B:${formatTime(vsLoopEnd)}", fontSize = 11.sp, softWrap = false)
                }
                FilterChip(
                    selected = vsLoopEnabled,
                    onClick = { onLoopChange(!vsLoopEnabled, vsLoopStart, vsLoopEnd) },
                    label = { Text(if (vsLoopEnabled) "Loop ON" else "Loop", fontSize = 11.sp, softWrap = false) }
                )
            }
        }

        Text("Volume VS: ${(vsVolume * 100).roundToInt()}%", color = TextSecondary, fontSize = 12.sp)
        Slider(value = vsVolume, onValueChange = onVsVolChange, valueRange = 0f..1.2f)
    }
}

@Composable
private fun MixerCleanSection(
    isProMode: Boolean,
    isUsbInput: Boolean,
    inputTrimDb: Float,
    onTrimChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("AJUSTE DE ENTRADA", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Text(
            text = if (isUsbInput) {
                "Modo USB Ativo: Dual-Mono automático, retorno direto da interface e Limiter de proteção (-1,0 dB) ativos."
            } else {
                "Modo Microfone Celular: Corte de grave, Gate e Limiter de proteção (-1,0 dB) ativos."
            },
            color = EmeraldOk,
            fontSize = 12.sp
        )
        if (isProMode) {
            Text("Ganho de Entrada: ${if (inputTrimDb > 0) "+" else ""}${inputTrimDb.roundToInt()} dB", color = TextPrimary, fontSize = 12.sp)
            Slider(value = inputTrimDb, onValueChange = onTrimChange, valueRange = -24f..18f)
        }
    }
}

@Composable
private fun TunerCleanSection(
    tunerMode: Int,
    detectedHz: Float,
    onModeChange: (Int) -> Unit
) {
    val notes = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    var noteLabel = "--"
    var cents = 0f
    if (detectedHz > 20f) {
        val midi = 69.0 + 12.0 * (ln(detectedHz / 440.0) / ln(2.0))
        val mRound = midi.roundToInt()
        cents = ((midi - mRound) * 100.0).toFloat()
        noteLabel = "${notes[((mRound % 12) + 12) % 12]}${(mRound / 12) - 1}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(0 to "Off", 1 to "Cordas", 2 to "Bateria (Hz)").forEach { (m, lbl) ->
                FilterChip(
                    selected = tunerMode == m,
                    onClick = { onModeChange(m) },
                    label = { Text(lbl, softWrap = false) }
                )
            }
        }
        Text(
            text = noteLabel,
            fontSize = 56.sp,
            fontWeight = FontWeight.Black,
            color = if (detectedHz > 20f) CyanAccent else TextSecondary
        )
        Text(
            text = if (detectedHz > 20f) "${String.format(Locale.US, "%.1f Hz", detectedHz)} (${cents.roundToInt()}c)" else "Toque uma nota ou peça",
            color = TextPrimary,
            fontSize = 15.sp
        )
    }
}

@Composable
private fun SetlistCleanSection(
    context: Context,
    isProMode: Boolean,
    bands: List<BandProfile>,
    currentBand: BandProfile,
    selectedSongIndex: Int,
    showChords: Boolean,
    transposeSemitones: Int,
    fontSize: Int,
    autoScrollActive: Boolean,
    volumeKeysEnabled: Boolean,
    onSelectSong: (Int) -> Unit,
    onToggleChords: () -> Unit,
    onTranspose: (Int) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onToggleVolumeKeys: (Boolean) -> Unit,
    onSeekSection: (Float) -> Unit,
    onUpdateBands: (List<BandProfile>) -> Unit,
    onSelectBand: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentSong = currentBand.songs.getOrNull(selectedSongIndex)
    var showImportDialog by remember { mutableStateOf(false) }
    var showEditSongDialog by remember { mutableStateOf(false) }
    var creatingNewSong by remember { mutableStateOf(false) }
    var deletingSongConfirm by remember { mutableStateOf<SongItem?>(null) }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val raw = StageRepository.exportFullBackupJson(bands, currentBand.id)
            context.contentResolver.openOutputStream(uri)?.use { it.write(raw.toByteArray()) }
            Toast.makeText(context, "Backup salvo!", Toast.LENGTH_SHORT).show()
        }
    }

    val importJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            val data = raw?.let { StageRepository.importFullBackupJson(it) }
            if (data != null) {
                onUpdateBands(data.first)
                data.second?.let { onSelectBand(it) }
                Toast.makeText(context, "Backup restaurado!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { showImportDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk, contentColor = Color.Black)
            ) {
                Text("+ Spotify / Lista", fontWeight = FontWeight.Bold, fontSize = 12.sp, softWrap = false)
            }
            OutlinedButton(onClick = {
                creatingNewSong = true
                showEditSongDialog = true
            }) {
                Text("+ Nova Música", fontSize = 12.sp, softWrap = false)
            }
            if (currentSong != null) {
                OutlinedButton(onClick = {
                    creatingNewSong = false
                    showEditSongDialog = true
                }) {
                    Text("Editar", fontSize = 12.sp, softWrap = false)
                }
                OutlinedButton(onClick = { deletingSongConfirm = currentSong }) {
                    Text("Excluir", color = RedAlert, fontSize = 12.sp, softWrap = false)
                }
            }
            if (isProMode) {
                OutlinedButton(onClick = { exportJson.launch("StageReaper_Backup.json") }) {
                    Text("Backup", fontSize = 12.sp, softWrap = false)
                }
                OutlinedButton(onClick = { importJson.launch(arrayOf("application/json")) }) {
                    Text("Restaurar", fontSize = 12.sp, softWrap = false)
                }
            }
        }

        if (currentBand.songs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                currentBand.songs.forEachIndexed { idx, s ->
                    FilterChip(
                        selected = idx == selectedSongIndex,
                        onClick = { onSelectSong(idx) },
                        label = { Text("${idx + 1}. ${s.title}", fontSize = 12.sp, softWrap = false) }
                    )
                }
            }
        }

        if (currentSong != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(currentSong.title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Black)
                    Text(
                        "${currentSong.musicalKey} ${if (transposeSemitones != 0) "(${if (transposeSemitones > 0) "+" else ""}$transposeSemitones)" else ""} • ${currentSong.bpm.roundToInt()} BPM",
                        color = CyanAccent,
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = { onSelectSong((selectedSongIndex + 1) % currentBand.songs.size) },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black)
                ) {
                    Text("PRÓXIMA >>", fontWeight = FontWeight.Black, fontSize = 12.sp, softWrap = false)
                }
            }

            val sections = remember(currentSong.lyricsAndChords) {
                StageParsers.extractSections(currentSong.lyricsAndChords)
            }
            if (sections.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sections.forEach { sec ->
                        AssistChip(
                            onClick = { sec.timeSec?.let { onSeekSection(it) } },
                            label = {
                                val lbl = if (sec.timeSec != null) "${sec.label} (${formatTime(sec.timeSec)})" else sec.label
                                Text(lbl, fontSize = 11.sp, color = CyanAccent, softWrap = false)
                            }
                        )
                    }
                }
            }

            if (currentSong.drumCues.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(RedAlert.copy(alpha = 0.16f))
                        .padding(10.dp)
                ) {
                    Text("🥁 ${currentSong.drumCues}", color = Color(0xFFFF9AA8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showChords,
                    onClick = onToggleChords,
                    label = { Text(if (showChords) "Cifras ON" else "Só Letra", fontSize = 11.sp, softWrap = false) }
                )
                if (isProMode) {
                    OutlinedButton(onClick = { onTranspose(-1) }) { Text("Tom -1", fontSize = 11.sp, softWrap = false) }
                    OutlinedButton(onClick = { onTranspose(1) }) { Text("Tom +1", fontSize = 11.sp, softWrap = false) }
                }
                OutlinedButton(onClick = { onFontSizeChange(-2) }) { Text("A-", fontSize = 11.sp, softWrap = false) }
                OutlinedButton(onClick = { onFontSizeChange(2) }) { Text("A+", fontSize = 11.sp, softWrap = false) }
                FilterChip(
                    selected = autoScrollActive,
                    onClick = onToggleAutoScroll,
                    label = { Text(if (autoScrollActive) "Scroll ON" else "Scroll", fontSize = 11.sp, softWrap = false) }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Botões de volume controlam música", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Switch(checked = volumeKeysEnabled, onCheckedChange = onToggleVolumeKeys)
            }

            val lines = remember(currentSong.lyricsAndChords, showChords, transposeSemitones) {
                StageParsers.formatLyricsForDisplay(currentSong.lyricsAndChords, showChords, transposeSemitones)
            }
            if (lines.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgDark)
                        .padding(10.dp)
                ) {
                    lines.forEach { (text, isChord) ->
                        Text(
                            text = text.ifEmpty { " " },
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSize.sp,
                            fontWeight = if (isChord) FontWeight.Bold else FontWeight.Normal,
                            color = if (isChord) CyanAccent else TextPrimary,
                            softWrap = false,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
    }

    if (deletingSongConfirm != null) {
        val target = deletingSongConfirm!!
        AlertDialog(
            onDismissRequest = { deletingSongConfirm = null },
            title = { Text("Excluir ${target.title}?") },
            text = { Text("Remover esta música do repertório de ${currentBand.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    val updatedBands = bands.map { b ->
                        if (b.id != currentBand.id) b
                        else b.copy(songs = b.songs.filterIndexed { i, _ -> i != selectedSongIndex })
                    }
                    onUpdateBands(updatedBands)
                    deletingSongConfirm = null
                    Toast.makeText(context, "Música excluída", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Excluir", color = RedAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingSongConfirm = null }) { Text("Cancelar") }
            }
        )
    }

    if (showImportDialog) {
        var spotifyUrl by remember { mutableStateOf("") }
        var listText by remember { mutableStateOf("") }
        var importing by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!importing) showImportDialog = false },
            title = { Text("Importar Repertório") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = spotifyUrl,
                        onValueChange = { spotifyUrl = it },
                        label = { Text("Link de Playlist Pública do Spotify") },
                        singleLine = true
                    )
                    Button(
                        enabled = spotifyUrl.isNotBlank() && !importing,
                        onClick = {
                            importing = true
                            scope.launch {
                                val res = StageParsers.importFromSpotifyUrl(spotifyUrl)
                                importing = false
                                res.onSuccess { items ->
                                    val updated = bands.map {
                                        if (it.id == currentBand.id) it.copy(songs = it.songs + items) else it
                                    }
                                    onUpdateBands(updated)
                                    Toast.makeText(context, "${items.size} músicas importadas!", Toast.LENGTH_SHORT).show()
                                    showImportDialog = false
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Erro", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (importing) "Buscando..." else "Importar Spotify")
                    }
                    HorizontalDivider()
                    OutlinedTextField(
                        value = listText,
                        onValueChange = { listText = it },
                        label = { Text("Ou cole lista (Música - Artista)") },
                        minLines = 3
                    )
                    OutlinedButton(
                        enabled = listText.isNotBlank(),
                        onClick = {
                            val parsed = StageParsers.importFromPlainText(listText)
                            if (parsed.isNotEmpty()) {
                                val updated = bands.map {
                                    if (it.id == currentBand.id) it.copy(songs = it.songs + parsed) else it
                                }
                                onUpdateBands(updated)
                                showImportDialog = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Importar Lista")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showImportDialog = false }) { Text("Fechar") } }
        )
    }

    if (showEditSongDialog) {
        val editing = if (creatingNewSong) null else currentSong
        var title by remember { mutableStateOf(editing?.title ?: "") }
        var key by remember { mutableStateOf(editing?.musicalKey ?: "Em") }
        var songBpm by remember { mutableStateOf((editing?.bpm ?: 120f).roundToInt().toString()) }
        var cues by remember { mutableStateOf(editing?.drumCues ?: "") }
        var lyrics by remember { mutableStateOf(editing?.lyricsAndChords ?: "") }

        AlertDialog(
            onDismissRequest = { showEditSongDialog = false },
            title = { Text(if (editing != null) "Editar Música" else "Nova Música") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Música") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Tom") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = songBpm, onValueChange = { songBpm = it }, label = { Text("BPM") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    OutlinedTextField(value = cues, onValueChange = { cues = it }, label = { Text("Deixas") })
                    OutlinedTextField(value = lyrics, onValueChange = { lyrics = it }, label = { Text("Letra / Cifras") }, minLines = 5)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.isNotBlank()) {
                        val updatedSong = (editing ?: SongItem(title = title)).copy(
                            title = title.trim(),
                            musicalKey = key.trim().ifBlank { "Em" },
                            bpm = songBpm.toFloatOrNull()?.coerceIn(30f, 300f) ?: 120f,
                            drumCues = cues.trim(),
                            lyricsAndChords = lyrics
                        )
                        val updatedBands = bands.map { b ->
                            if (b.id != currentBand.id) b
                            else if (editing != null) b.copy(songs = b.songs.mapIndexed { i, s -> if (i == selectedSongIndex) updatedSong else s })
                            else b.copy(songs = b.songs + updatedSong)
                        }
                        onUpdateBands(updatedBands)
                        if (editing == null) onSelectSong(currentBand.songs.size)
                        showEditSongDialog = false
                    }
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { showEditSongDialog = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun RecorderCleanSection(
    context: Context,
    isProMode: Boolean,
    currentBand: BandProfile,
    isRecording: Boolean,
    recFormatMode: Int,
    recElapsedSec: Int,
    currentChapter: Int,
    chapterMinutes: Int,
    recInput: Boolean,
    recInputVol: Float,
    recVs: Boolean,
    recVsVol: Float,
    recClick: Boolean,
    recClickVol: Float,
    onFormatChange: (Int) -> Unit,
    onChapterMinChange: (Int) -> Unit,
    onMatrixChange: (Boolean, Float, Boolean, Float, Boolean, Float) -> Unit,
    onStartRec: () -> Unit,
    onSplitChapter: () -> Unit,
    onStopRec: () -> Unit,
    onLoadTakeIntoPlayer: (File) -> Unit
) {
    var takes by remember { mutableStateOf(listRecordedFiles(context)) }
    var playingName by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var renamingFile by remember { mutableStateOf<File?>(null) }
    var deletingFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(isRecording) {
        if (!isRecording) takes = listRecordedFiles(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            try { player?.stop(); player?.release() } catch (_: Exception) {}
        }
    }

    val freeGb = remember { getAvailableStorageGb(context) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = if (isRecording) formatTime(recElapsedSec.toFloat()) else "00:00",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isRecording) RedAlert else TextPrimary
                )
                Text(
                    text = if (isRecording) "Cap. $currentChapter • Ativo em segundo plano"
                    else "Livre: ${String.format(Locale.US, "%.1f", freeGb)} GB",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }

            if (!isRecording) {
                Button(
                    onClick = onStartRec,
                    colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White)
                ) {
                    Text("● GRAVAR", fontWeight = FontWeight.Black, softWrap = false)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isProMode) {
                        OutlinedButton(onClick = onSplitChapter) { Text("Cap+", fontSize = 11.sp, softWrap = false) }
                    }
                    Button(
                        onClick = onStopRec,
                        colors = ButtonDefaults.buttonColors(containerColor = TextPrimary, contentColor = Color.Black)
                    ) {
                        Text("■ PARAR", fontWeight = FontWeight.Black, softWrap = false)
                    }
                }
            }
        }

        if (!isRecording) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RecFormatMode.entries.forEach { fmt ->
                    FilterChip(
                        selected = recFormatMode == fmt.code,
                        onClick = { onFormatChange(fmt.code) },
                        label = { Text(fmt.label, fontSize = 11.sp, softWrap = false) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = recInput,
                onClick = { onMatrixChange(!recInput, recInputVol, recVs, recVsVol, recClick, recClickVol) },
                label = { Text("Entrada", fontSize = 11.sp, softWrap = false) }
            )
            FilterChip(
                selected = recVs,
                onClick = { onMatrixChange(recInput, recInputVol, !recVs, recVsVol, recClick, recClickVol) },
                label = { Text("VS", fontSize = 11.sp, softWrap = false) }
            )
            FilterChip(
                selected = recClick,
                onClick = { onMatrixChange(recInput, recInputVol, recVs, recVsVol, !recClick, recClickVol) },
                label = { Text("Click", fontSize = 11.sp, softWrap = false) }
            )
        }

        if (isProMode) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(15 to "15m", 30 to "30m", 60 to "60m", 0 to "Único").forEach { (m, lbl) ->
                    FilterChip(
                        selected = chapterMinutes == m,
                        onClick = { onChapterMinChange(m) },
                        label = { Text(lbl, fontSize = 11.sp, softWrap = false) }
                    )
                }
            }
        }

        if (takes.isNotEmpty()) {
            HorizontalDivider(color = BgDark)
            Text("GRAVAÇÕES (${takes.size})", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            takes.forEach { file ->
                val playingThis = playingName == file.name
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardElevated)
                        .padding(10.dp)
                ) {
                    Text(file.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = {
                            try {
                                player?.stop(); player?.release(); player = null
                                if (playingThis) {
                                    playingName = null
                                } else {
                                    player = MediaPlayer().apply {
                                        setDataSource(file.absolutePath)
                                        prepare()
                                        start()
                                        setOnCompletionListener { playingName = null }
                                    }
                                    playingName = file.name
                                }
                            } catch (_: Exception) {
                                playingName = null
                            }
                        }) {
                            Text(if (playingThis) "Parar" else "Ouvir", fontSize = 11.sp, softWrap = false)
                        }
                        Button(
                            onClick = { onLoadTakeIntoPlayer(file) },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black)
                        ) {
                            Text("Loop", fontSize = 11.sp, fontWeight = FontWeight.Bold, softWrap = false)
                        }
                        IconButton(onClick = { renamingFile = file }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Renomear", tint = TextSecondary)
                        }
                        IconButton(onClick = { shareAudioFile(context, file) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = EmeraldOk)
                        }
                        IconButton(onClick = { deletingFile = file }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = RedAlert)
                        }
                    }
                }
            }
        }
    }

    if (renamingFile != null) {
        val target = renamingFile!!
        var newName by remember { mutableStateOf(target.nameWithoutExtension) }
        AlertDialog(
            onDismissRequest = { renamingFile = null },
            title = { Text("Renomear") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    val clean = newName.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                    if (clean.isNotBlank()) {
                        val dest = File(target.parentFile, "$clean.wav")
                        if (target.renameTo(dest)) takes = listRecordedFiles(context)
                    }
                    renamingFile = null
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { renamingFile = null }) { Text("Cancelar") } }
        )
    }

    if (deletingFile != null) {
        val target = deletingFile!!
        AlertDialog(
            onDismissRequest = { deletingFile = null },
            title = { Text("Excluir gravação?") },
            text = { Text("Deseja apagar permanentemente ${target.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    if (playingName == target.name) {
                        try { player?.stop(); player?.release(); player = null } catch (_: Exception) {}
                        playingName = null
                    }
                    if (target.delete()) {
                        takes = listRecordedFiles(context)
                        Toast.makeText(context, "Gravação excluída", Toast.LENGTH_SHORT).show()
                    }
                    deletingFile = null
                }) {
                    Text("Excluir", color = RedAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingFile = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun StagePerformanceOverlay(
    band: BandProfile,
    song: SongItem?,
    songIndex: Int,
    totalSongs: Int,
    bpm: Float,
    beatsPerBar: Int,
    currentBeat: Int,
    clickActive: Boolean,
    vsPlaying: Boolean,
    countInActive: Boolean,
    isRecording: Boolean,
    showChords: Boolean,
    transposeSemitones: Int,
    fontSize: Int,
    onToggleClick: () -> Unit,
    onStartWithCountIn: () -> Unit,
    onToggleVs: () -> Unit,
    onPrevSong: () -> Unit,
    onNextSong: () -> Unit,
    onExitStageMode: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(band.name.uppercase(), color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(song?.title ?: "Sem música", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
            }
            OutlinedButton(onClick = onExitStageMode) {
                Text("Sair", color = CyanAccent, softWrap = false)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${bpm.roundToInt()} BPM", color = EmeraldOk, fontSize = 26.sp, fontWeight = FontWeight.Black)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (b in 1..beatsPerBar) {
                    val lit = clickActive && ((currentBeat == 0 && b == beatsPerBar) || currentBeat == b)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (lit && b == 1) RedAlert else if (lit) CyanAccent else Color(0xFF1E293B))
                    )
                }
            }
            if (isRecording) Text("● REC", color = RedAlert, fontWeight = FontWeight.Black)
        }

        if (song != null && song.drumCues.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(RedAlert.copy(alpha = 0.25f))
                    .padding(10.dp)
            ) {
                Text("🥁 ${song.drumCues}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp).verticalScroll(rememberScrollState())
        ) {
            val lines = remember(song?.lyricsAndChords, showChords, transposeSemitones) {
                StageParsers.formatLyricsForDisplay(song?.lyricsAndChords ?: "", showChords, transposeSemitones)
            }
            lines.forEach { (text, isChord) ->
                Text(
                    text = text.ifEmpty { " " },
                    fontFamily = FontFamily.Monospace,
                    fontSize = (fontSize + 2).sp,
                    fontWeight = if (isChord) FontWeight.Bold else FontWeight.Normal,
                    color = if (isChord) CyanAccent else Color.White
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onToggleClick,
                colors = ButtonDefaults.buttonColors(containerColor = if (clickActive) RedAlert else EmeraldOk, contentColor = Color.Black),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text(if (clickActive) "STOP" else "CLICK", fontWeight = FontWeight.Black, softWrap = false)
            }
            Button(
                onClick = onStartWithCountIn,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black),
                modifier = Modifier.weight(1.2f).height(52.dp)
            ) {
                Text(if (countInActive) "CONTANDO..." else "COUNT-IN", fontWeight = FontWeight.Black, fontSize = 12.sp, softWrap = false)
            }
            Button(
                onClick = onToggleVs,
                colors = ButtonDefaults.buttonColors(containerColor = CardElevated, contentColor = Color.White),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text(if (vsPlaying) "PAUSE" else "PLAY VS", fontWeight = FontWeight.Bold, softWrap = false)
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPrevSong, modifier = Modifier.weight(1f).height(48.dp)) {
                Text("<< ANT", fontWeight = FontWeight.Bold, softWrap = false)
            }
            Button(
                onClick = onNextSong,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black),
                modifier = Modifier.weight(1.4f).height(48.dp)
            ) {
                Text("PRÓXIMA (${songIndex + 1}/$totalSongs) >>", fontWeight = FontWeight.Black, softWrap = false)
            }
        }
    }
}

@Composable
private fun BandAvatarCircle(
    name: String,
    logoBase64: String,
    selected: Boolean,
    sizeDp: Int
) {
    val bitmap = remember(logoBase64) {
        if (logoBase64.isBlank()) null
        else {
            try {
                val bytes = Base64.decode(logoBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(CardElevated)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) CyanAccent else Color.White.copy(alpha = 0.14f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.take(2).uppercase(),
                color = if (selected) CyanAccent else TextPrimary,
                fontWeight = FontWeight.Black,
                fontSize = (sizeDp / 3).sp
            )
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) CyanAccent else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            softWrap = false
        )
    }
}

@Composable
private fun RouteSelectorLine(prefix: String, route: Int, onRouteChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(prefix, color = TextSecondary, fontSize = 12.sp, softWrap = false)
        listOf(0 to "Mudo", 1 to "L", 2 to "R", 3 to "L+R").forEach { (r, lbl) ->
            FilterChip(
                selected = route == r,
                onClick = { onRouteChange(r) },
                label = { Text(lbl, fontSize = 11.sp, softWrap = false) }
            )
        }
    }
}

private fun resolveDeviceName(context: Context): String {
    val sysName = try {
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim()
    } catch (_: Throwable) {
        null
    }
    if (!sysName.isNullOrBlank()) return sysName
    val model = Build.MODEL?.trim().orEmpty()
    val brand = Build.MANUFACTURER?.trim().orEmpty()
    return if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model".trim().ifBlank { "Android" }
}

private fun encodeUriToSquareBase64(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val src = BitmapFactory.decodeStream(stream) ?: return null
            val side = minOf(src.width, src.height)
            val x = (src.width - side) / 2
            val y = (src.height - side) / 2
            val cropped = Bitmap.createBitmap(src, x, y, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    } catch (_: Throwable) {
        null
    }
}

private fun formatTime(seconds: Float): String {
    val total = seconds.toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
}

private fun getRecordingsDir(context: Context): File {
    val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
    return File(base, "StageReaper_Takes").apply { mkdirs() }
}

private fun listRecordedFiles(context: Context): List<File> {
    val dir = getRecordingsDir(context)
    return dir.listFiles { f -> f.extension.equals("wav", ignoreCase = true) }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()
}

private fun getAvailableStorageGb(context: Context): Float {
    return try {
        val stat = StatFs(getRecordingsDir(context).path)
        (stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()
    } catch (_: Throwable) {
        0f
    }
}

private fun shareAudioFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar Gravação"))
    } catch (e: Exception) {
        Toast.makeText(context, "Erro ao compartilhar: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
