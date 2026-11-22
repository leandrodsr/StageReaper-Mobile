package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

private val BgDark = Color(0xFF0B0F14)
private val CardDark = Color(0xFF131A22)
private val CardElevated = Color(0xFF1A232E)
private val CyanAccent = Color(0xFF00E5FF)
private val EmeraldOk = Color(0xFF00E676)
private val AmberWarn = Color(0xFFFFB300)
private val RedAlert = Color(0xFFFF3D57)
private val TextPrimary = Color(0xFFF1F5F9)
private val TextSecondary = Color(0xFF94A3B8)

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
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    // Permissões Runtime (Microfone + Notificações para Foreground Service)
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasAudioPerm = grants[Manifest.permission.RECORD_AUDIO] == true || hasAudioPerm
    }

    LaunchedEffect(Unit) {
        val reqs = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            reqs.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permLauncher.launch(reqs.toTypedArray())
    }

    // Estados Persistidos (Bandas, Modo Básico/Pro, Formato REC)
    var bands by remember { mutableStateOf(StageRepository.loadBands(context)) }
    var selectedBandId by remember { mutableStateOf(StageRepository.getSelectedBandId(context)) }
    val currentBand = remember(bands, selectedBandId) {
        bands.find { it.id == selectedBandId } ?: bands.first()
    }
    var isProMode by remember { mutableStateOf(StageRepository.isProMode(context)) }
    var recFormatMode by remember { mutableIntStateOf(StageRepository.getRecFormatMode(context)) }

    // Estados de Hardware Auto-Detectados
    var usbConnected by remember { mutableStateOf(false) }
    var hardwareLabel by remember { mutableStateOf("Detectando áudio...") }
    var activePreset by remember { mutableStateOf(HardwarePresetType.MIXER_MOMIX) }
    var detectedChannels by remember { mutableIntStateOf(1) }
    var activeSampleRate by remember { mutableIntStateOf(48000) }

    // Navegação & Modo Palco
    var selectedTab by remember { mutableIntStateOf(0) }
    var stageModeActive by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var volumeKeysEnabled by remember { mutableStateOf(false) }

    // Estados de Áudio & Channel Strip Modular
    var inputTrimDb by remember { mutableFloatStateOf(0f) }
    var phaseInvert by remember { mutableStateOf(false) }
    var monitorInputMute by remember { mutableStateOf(true) } // OFF por padrão na Momix (evita eco)
    var gateEnabled by remember { mutableStateOf(false) }
    var gateThreshDb by remember { mutableFloatStateOf(-48f) }
    var hpfEnabled by remember { mutableStateOf(true) }
    var hpfFreqHz by remember { mutableFloatStateOf(40f) }
    var eqEnabled by remember { mutableStateOf(false) }
    var eqGains by remember { mutableStateOf(listOf(0f, 0f, 0f, 0f, 0f)) }
    var compEnabled by remember { mutableStateOf(false) }
    var compThreshDb by remember { mutableFloatStateOf(-14f) }
    var compRatio by remember { mutableFloatStateOf(3.0f) }
    var compMakeupDb by remember { mutableFloatStateOf(0f) }
    var limiterEnabled by remember { mutableStateOf(true) }
    var limiterCeilingDb by remember { mutableFloatStateOf(-1.0f) }

    // Metrônomo & Roteamento L/R
    var clickActive by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(currentBand.songs.firstOrNull()?.bpm ?: 120f) }
    var beatsPerBar by remember { mutableIntStateOf(4) }
    var subdivision by remember { mutableIntStateOf(1) }
    var accentFirst by remember { mutableStateOf(true) }
    var clickVolume by remember { mutableFloatStateOf(0.85f) }
    var clickRoute by remember { mutableIntStateOf(1) } // 1 = Só L (Padrão Cabo Y)
    var vsRoute by remember { mutableIntStateOf(2) }    // 2 = Só R (Padrão Cabo Y)
    var testToneMode by remember { mutableIntStateOf(0) }

    // Player de VS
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

    // Gravação Blindada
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

    // Telemetria em Tempo Real
    var peakDb by remember { mutableFloatStateOf(-96f) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var currentBeat by remember { mutableIntStateOf(0) }

    // Função para aplicar Preset de Hardware
    fun applyHardwarePreset(preset: HardwarePresetType) {
        activePreset = preset
        when (preset) {
            HardwarePresetType.MIXER_MOMIX -> {
                inputTrimDb = 0f
                monitorInputMute = true
                gateEnabled = false
                hpfEnabled = true
                hpfFreqHz = 40f
                eqEnabled = false
                compEnabled = false
                limiterEnabled = true
                limiterCeilingDb = -1.0f
            }
            HardwarePresetType.PHONE_MIC -> {
                inputTrimDb = 2f
                monitorInputMute = true // Nunca retorna mic interno para evitar microfonia
                gateEnabled = true
                gateThreshDb = -44f
                hpfEnabled = true
                hpfFreqHz = 80f
                eqEnabled = false
                compEnabled = true
                compThreshDb = -16f
                compRatio = 3.5f
                compMakeupDb = 2f
                limiterEnabled = true
            }
            HardwarePresetType.EXTERNAL_MIC -> {
                inputTrimDb = 6f
                monitorInputMute = true
                gateEnabled = true
                gateThreshDb = -48f
                hpfEnabled = true
                hpfFreqHz = 65f
                eqEnabled = false
                compEnabled = true
                compThreshDb = -15f
                compRatio = 2.5f
                compMakeupDb = 2f
                limiterEnabled = true
            }
            HardwarePresetType.PRACTICE_VS -> {
                inputTrimDb = -60f // Mudo absoluto (-inf)
                monitorInputMute = true
                gateEnabled = false
                hpfEnabled = false
                eqEnabled = false
                compEnabled = false
                clickRoute = 1
                vsRoute = 2
            }
        }
        NativeAudioBridge.setInputTrimDb(inputTrimDb)
        NativeAudioBridge.setMonitorInputMute(monitorInputMute)
        NativeAudioBridge.setNoiseGate(gateEnabled, gateThreshDb, 150f)
        NativeAudioBridge.setHpf(hpfEnabled, hpfFreqHz)
        NativeAudioBridge.setEqEnabled(eqEnabled)
        NativeAudioBridge.setCompressor(compEnabled, compThreshDb, compRatio, compMakeupDb)
        NativeAudioBridge.setOutputLimiter(limiterEnabled, limiterCeilingDb)
        NativeAudioBridge.setClickRoute(clickRoute)
        NativeAudioBridge.setVsRoute(vsRoute)
    }

    // Função de Detecção Automática de Hardware + Inicialização do Motor C++
    fun scanAndStartAudioEngine() {
        if (!hasAudioPerm) return
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val usbIn = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val usbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val wiredOut = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES }

        val hasUsb = (usbIn != null || usbOut != null)
        usbConnected = hasUsb

        val inId = usbIn?.id ?: 0
        val outId = usbOut?.id ?: wiredOut?.id ?: 0

        val started = NativeAudioBridge.startEngine(
            inDeviceId = inId,
            inEnabled = true,
            outDeviceId = outId,
            outEnabled = true,
            isOutputUsb = (usbOut != null)
        )

        if (started) {
            detectedChannels = NativeAudioBridge.getDetectedInputChannels()
            activeSampleRate = NativeAudioBridge.getActiveSampleRate()
            val devName = usbIn?.productName?.toString()?.takeIf { it.isNotBlank() }
                ?: if (hasUsb) "USB Audio (Momix)" else "Mic Interno (${Build.MODEL})"
            val chTag = if (detectedChannels >= 2) "Estéreo" else "Dual-Mono"
            hardwareLabel = "$devName • ${activeSampleRate / 1000}kHz $chTag"

            if (hasUsb) {
                applyHardwarePreset(HardwarePresetType.MIXER_MOMIX)
            } else {
                applyHardwarePreset(HardwarePresetType.PHONE_MIC)
            }

            NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
            NativeAudioBridge.setRecordMatrix(recInput, recInputVol, recVs, recVsVol, recClick, recClickVol)

            StageAudioService.syncService(
                context = context,
                active = true,
                statusText = "${currentBand.name} • $hardwareLabel",
                isRecording = isRecording
            )
        }
    }

    // Listener Plug & Play (Detecta na hora quando você pluga/despluga a Joyo Momix)
    DisposableEffect(hasAudioPerm) {
        if (hasAudioPerm) {
            scanAndStartAudioEngine()
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                if (hasAudioPerm && !isRecording) {
                    scanAndStartAudioEngine()
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                if (hasAudioPerm && !isRecording) {
                    scanAndStartAudioEngine()
                }
            }
        }
        audioManager.registerAudioDeviceCallback(callback, null)
        onDispose {
            audioManager.unregisterAudioDeviceCallback(callback)
        }
    }

    // Sincroniza controles de tecla de volume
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
                        NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                    }
                }
            }
        }
        activity.onVolumeScrollDown = {
            autoScrollActive = !autoScrollActive
        }
    }

    // Loop leve de telemetria (apenas lê estado atômico do C++)
    LaunchedEffect(Unit) {
        var secTick = 0
        while (true) {
            delay(65)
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
            secTick += 65
            if (secTick >= 1000) {
                secTick = 0
                if (isRecording) recElapsedSec++
            }
        }
    }

    // Launcher para carregar arquivo de VS do celular
    val vsPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                Toast.makeText(context, "Decodificando faixa para 48kHz...", Toast.LENGTH_SHORT).show()
                val res = StageParsers.decodeAudioUriToPcm(context, uri)
                res.onSuccess { pcm ->
                    NativeAudioBridge.loadVsTrack(pcm.pcmStereo, pcm.numFrames, pcm.sampleRate)
                    vsLoadedName = uri.lastPathSegment?.substringAfterLast("/") ?: "Faixa VS"
                    vsDurSec = NativeAudioBridge.getVsDurationSec()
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
            NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
        }
        if (song.autoVs && song.vsUri.isNotBlank()) {
            scope.launch {
                val res = StageParsers.decodeAudioUriToPcm(context, Uri.parse(song.vsUri))
                res.onSuccess { pcm ->
                    NativeAudioBridge.loadVsTrack(pcm.pcmStereo, pcm.numFrames, pcm.sampleRate)
                    vsLoadedName = song.title
                    vsDurSec = NativeAudioBridge.getVsDurationSec()
                }
            }
        }
    }

    fun performCleanExit() {
        isRecording = false
        NativeAudioBridge.stopRecording()
        NativeAudioBridge.stopEngine()
        StageAudioService.syncService(context, active = false, statusText = "", isRecording = false)
        activity.finish()
    }

    // --- MODO PALCO TELA CHEIA (ALTO CONTRASTE PARA BATERIA) ---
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
                NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
            },
            onStartWithCountIn = { NativeAudioBridge.startVsWithCountIn() },
            onToggleVs = {
                val next = !vsPlaying
                NativeAudioBridge.setVsPlayback(next)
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
            onSeekSection = { sec ->
                NativeAudioBridge.seekVsSeconds(sec)
                if (!vsPlaying) {
                    NativeAudioBridge.setVsPlayback(true)
                    vsPlaying = true
                }
            },
            onExitStageMode = { stageModeActive = false }
        )
        return
    }

    // --- INTERFACE PRINCIPAL ---
    Scaffold(
        containerColor = BgDark,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardDark)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "STAGEREAPER",
                                color = CyanAccent,
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                letterSpacing = 1.sp
                            )
                            if (isRecording) {
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(RedAlert)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text("● REC", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Text(
                            text = hardwareLabel,
                            color = if (usbConnected) EmeraldOk else TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Seletor Básico | Pro
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgDark)
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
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

                    Spacer(Modifier.width(6.dp))

                    // Botão Palco
                    Button(
                        onClick = { stageModeActive = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Palco", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Spacer(Modifier.width(4.dp))

                    // Botão Sair Seguro
                    IconButton(
                        onClick = {
                            if (isRecording || vsPlaying || clickActive) {
                                showExitConfirm = true
                            } else {
                                performCleanExit()
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Sair", tint = RedAlert)
                    }
                }

                // Barra de Seleção Rápida de Banda
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bands.forEach { b ->
                        val active = b.id == currentBand.id
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedBandId = b.id
                                selectedSongIndex = 0
                                StageRepository.setSelectedBandId(context, b.id)
                                StageAudioService.syncService(
                                    context,
                                    active = true,
                                    statusText = "${b.name} • $hardwareLabel",
                                    isRecording = isRecording
                                )
                            },
                            label = {
                                Text(
                                    b.name,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanAccent.copy(alpha = 0.2f),
                                selectedLabelColor = CyanAccent
                            )
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = CardDark, tonalElevation = 4.dp) {
                val tabs = listOf("VS/Click", "Mixer", "Afinador", "Setlist", "Gravar")
                tabs.forEachIndexed { idx, label ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = {
                            selectedTab = idx
                            if (idx != 2 && tunerMode != 0) {
                                tunerMode = 0
                                NativeAudioBridge.setTunerMode(0)
                            }
                        },
                        icon = {
                            val badge = when (idx) {
                                0 -> if (clickActive || vsPlaying) "▶" else "⏱"
                                1 -> "🎚"
                                2 -> "🎯"
                                3 -> "🎵"
                                else -> if (isRecording) "●" else "⏺"
                            }
                            Text(
                                text = badge,
                                fontSize = 16.sp,
                                color = if (idx == 4 && isRecording) RedAlert
                                else if (selectedTab == idx) CyanAccent else TextSecondary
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
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            when (selectedTab) {
                0 -> VsAndClickTab(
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
                    testToneMode = testToneMode,
                    onBpmChange = {
                        bpm = it.coerceIn(30f, 300f)
                        NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                    },
                    onToggleClick = {
                        clickActive = !clickActive
                        NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                    },
                    onBeatsChange = {
                        beatsPerBar = it
                        NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                    },
                    onSubdivChange = {
                        subdivision = it
                        NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                    },
                    onAccentChange = {
                        accentFirst = it
                        NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                    },
                    onClickVolChange = {
                        clickVolume = it
                        NativeAudioBridge.setMetronome(clickActive, bpm, beatsPerBar, subdivision, accentFirst, clickVolume)
                    },
                    onClickRouteChange = {
                        clickRoute = it
                        NativeAudioBridge.setClickRoute(it)
                    },
                    onVsRouteChange = {
                        vsRoute = it
                        NativeAudioBridge.setVsRoute(it)
                    },
                    onPickVsFile = { vsPickerLauncher.launch("audio/*") },
                    onToggleVsPlay = {
                        val next = !vsPlaying
                        NativeAudioBridge.setVsPlayback(next)
                        vsPlaying = next
                    },
                    onStartCountIn = { NativeAudioBridge.startVsWithCountIn() },
                    onSeekVs = { NativeAudioBridge.seekVsSeconds(it) },
                    onVsVolChange = {
                        vsVolume = it
                        NativeAudioBridge.setVsVolume(it)
                    },
                    onVsSpeedChange = {
                        vsSpeed = it
                        NativeAudioBridge.setVsSpeed(it)
                    },
                    onLoopChange = { en, s, e ->
                        vsLoopEnabled = en
                        vsLoopStart = s
                        vsLoopEnd = e
                        NativeAudioBridge.setVsLoop(en, s, e)
                    },
                    onTestToneChange = {
                        testToneMode = it
                        NativeAudioBridge.setTestTone(it)
                    }
                )

                1 -> MixerStudioTab(
                    isProMode = isProMode,
                    activePreset = activePreset,
                    hardwareLabel = hardwareLabel,
                    peakDb = peakDb,
                    grDb = grDb,
                    inputTrimDb = inputTrimDb,
                    phaseInvert = phaseInvert,
                    monitorInputMute = monitorInputMute,
                    gateEnabled = gateEnabled,
                    gateThreshDb = gateThreshDb,
                    hpfEnabled = hpfEnabled,
                    hpfFreqHz = hpfFreqHz,
                    eqEnabled = eqEnabled,
                    eqGains = eqGains,
                    compEnabled = compEnabled,
                    compThreshDb = compThreshDb,
                    compRatio = compRatio,
                    compMakeupDb = compMakeupDb,
                    limiterEnabled = limiterEnabled,
                    limiterCeilingDb = limiterCeilingDb,
                    onSelectPreset = { applyHardwarePreset(it) },
                    onTrimChange = {
                        inputTrimDb = it
                        NativeAudioBridge.setInputTrimDb(it)
                    },
                    onPhaseChange = {
                        phaseInvert = it
                        NativeAudioBridge.setPhaseInvert(it)
                    },
                    onMonitorMuteChange = {
                        monitorInputMute = it
                        NativeAudioBridge.setMonitorInputMute(it)
                    },
                    onGateChange = { en, th ->
                        gateEnabled = en
                        gateThreshDb = th
                        NativeAudioBridge.setNoiseGate(en, th, 150f)
                    },
                    onHpfChange = { en, freq ->
                        hpfEnabled = en
                        hpfFreqHz = freq
                        NativeAudioBridge.setHpf(en, freq)
                    },
                    onEqToggle = {
                        eqEnabled = it
                        NativeAudioBridge.setEqEnabled(it)
                    },
                    onEqBandChange = { idx, gain ->
                        val freqs = listOf(80f, 250f, 1000f, 4000f, 10000f)
                        val updated = eqGains.toMutableList().apply { this[idx] = gain }
                        eqGains = updated
                        NativeAudioBridge.setEqBand(idx, freqs[idx], 1.2f, gain)
                    },
                    onCompChange = { en, th, rat, mk ->
                        compEnabled = en
                        compThreshDb = th
                        compRatio = rat
                        compMakeupDb = mk
                        NativeAudioBridge.setCompressor(en, th, rat, mk)
                    },
                    onLimiterChange = { en, ceil ->
                        limiterEnabled = en
                        limiterCeilingDb = ceil
                        NativeAudioBridge.setOutputLimiter(en, ceil)
                    }
                )

                2 -> TunerTab(
                    tunerMode = tunerMode,
                    detectedHz = detectedHz,
                    onModeChange = {
                        tunerMode = it
                        NativeAudioBridge.setTunerMode(it)
                    }
                )

                3 -> SetlistAndLyricsTab(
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
                        NativeAudioBridge.seekVsSeconds(sec)
                        if (!vsPlaying) {
                            NativeAudioBridge.setVsPlayback(true)
                            vsPlaying = true
                        }
                    },
                    onUpdateBands = { updated ->
                        bands = updated
                        StageRepository.saveBands(context, updated)
                    },
                    onSelectBand = { id ->
                        selectedBandId = id
                        selectedSongIndex = 0
                        StageRepository.setSelectedBandId(context, id)
                    }
                )

                4 -> RecorderTab(
                    context = context,
                    isProMode = isProMode,
                    currentBand = currentBand,
                    currentSong = currentSong,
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
                        NativeAudioBridge.setRecordMatrix(rIn, vIn, rVs, vVs, rCl, vCl)
                    },
                    onStartRec = {
                        val dir = getRecordingsDir(context)
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                        val safeBand = currentBand.name.replace(Regex("[^a-zA-Z0-9]"), "")
                        val baseName = "${safeBand}_$stamp"
                        val ok = NativeAudioBridge.startRecording(dir.absolutePath, baseName, chapterMinutes, recFormatMode)
                        if (ok) {
                            isRecording = true
                            recElapsedSec = 0
                            currentChapter = 1
                            StageAudioService.syncService(
                                context,
                                active = true,
                                statusText = "Gravando ${currentBand.name} (${RecFormatMode.entries[recFormatMode].label})",
                                isRecording = true
                            )
                        }
                    },
                    onSplitChapter = { NativeAudioBridge.splitNewChapter() },
                    onStopRec = {
                        NativeAudioBridge.stopRecording()
                        isRecording = false
                        StageAudioService.syncService(
                            context,
                            active = true,
                            statusText = "${currentBand.name} • $hardwareLabel",
                            isRecording = false
                        )
                    },
                    onLoadTakeIntoPlayer = { file ->
                        scope.launch {
                            val res = StageParsers.decodeAudioUriToPcm(context, Uri.fromFile(file))
                            res.onSuccess { pcm ->
                                NativeAudioBridge.loadVsTrack(pcm.pcmStereo, pcm.numFrames, pcm.sampleRate)
                                vsLoadedName = file.name
                                vsDurSec = NativeAudioBridge.getVsDurationSec()
                                vsLoopStart = 0f
                                vsLoopEnd = vsDurSec
                                selectedTab = 0
                                Toast.makeText(context, "Take carregado no Player (Loop A-B e Speed prontos!)", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
            }
        }
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Encerrar StageReaper?") },
            text = { Text("Há gravação ou áudio ativo no momento. Deseja parar tudo e sair do aplicativo?") },
            confirmButton = {
                TextButton(onClick = { performCleanExit() }) {
                    Text("Parar e Sair", color = RedAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

// =========================================================================
// ABA 1: VS / CLICK (RELÓGIO MESTRE + COUNT-IN + LOOP A-B)
// =========================================================================
@Composable
fun VsAndClickTab(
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
    testToneMode: Int,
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
    onLoopChange: (Boolean, Float, Float) -> Unit,
    onTestToneChange: (Int) -> Unit
) {
    var tapTimes by remember { mutableStateOf(listOf<Long>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Card Metrônomo Mestre
        SectionCard(title = "METRÔNOMO & RELÓGIO MESTRE 48kHz") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onBpmChange(bpm - 1f) }) { Text("-1", color = CyanAccent, fontWeight = FontWeight.Bold) }
                    Text(
                        text = "${bpm.roundToInt()} BPM",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary
                    )
                    IconButton(onClick = { onBpmChange(bpm + 1f) }) { Text("+1", color = CyanAccent, fontWeight = FontWeight.Bold) }
                }

                // Tap Tempo
                OutlinedButton(onClick = {
                    val now = System.currentTimeMillis()
                    val recent = (tapTimes + now).filter { now - it < 3000L }.takeLast(5)
                    tapTimes = recent
                    if (recent.size >= 2) {
                        val avgMs = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
                        if (avgMs > 180f) onBpmChange(60000f / avgMs)
                    }
                }) {
                    Text("TAP", fontWeight = FontWeight.Bold)
                }
            }

            Slider(
                value = bpm,
                onValueChange = onBpmChange,
                valueRange = 40f..260f,
                colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent)
            )

            // LEDs de Compasso
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (b in 1..beatsPerBar) {
                    val lit = clickActive && ((currentBeat == 0 && b == beatsPerBar) || currentBeat == b)
                    val color = when {
                        lit && b == 1 -> RedAlert
                        lit -> CyanAccent
                        else -> CardElevated
                    }
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(if (b == 1) 24.dp else 18.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (clickActive) RedAlert else EmeraldOk,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (clickActive) "PARAR CLICK" else "INICIAR CLICK", fontWeight = FontWeight.Black)
                }
                OutlinedButton(onClick = { NativeAudioBridge.resetClickPhase() }) {
                    Text("Reset 1")
                }
            }

            // Roteamento L/R do Click
            Spacer(Modifier.height(6.dp))
            RouteSelectorRow("Saída Click:", clickRoute, onClickRouteChange)

            if (isProMode) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Compasso:", color = TextSecondary, fontSize = 12.sp)
                    listOf(2, 3, 4, 5, 6, 7).forEach { b ->
                        FilterChip(
                            selected = beatsPerBar == b,
                            onClick = { onBeatsChange(b) },
                            label = { Text("$b/4", fontSize = 11.sp) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Subdivisão:", color = TextSecondary, fontSize = 12.sp)
                    listOf(1 to "Semínima", 2 to "Colcheia", 3 to "Tercina", 4 to "Semicol.").forEach { (sub, lbl) ->
                        FilterChip(
                            selected = subdivision == sub,
                            onClick = { onSubdivChange(sub) },
                            label = { Text(lbl, fontSize = 10.sp) }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { NativeAudioBridge.nudgeClickPhaseMs(-5f) }, modifier = Modifier.weight(1f)) {
                        Text("-5ms", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { NativeAudioBridge.nudgeClickPhaseMs(5f) }, modifier = Modifier.weight(1f)) {
                        Text("+5ms", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { onTestToneChange((testToneMode + 1) % 3) },
                        modifier = Modifier.weight(1.3f)
                    ) {
                        val tLabel = when (testToneMode) {
                            1 -> "Tom: L"
                            2 -> "Tom: R"
                            else -> "Teste L/R"
                        }
                        Text(tLabel, fontSize = 11.sp)
                    }
                }
            }

            Text("Volume Click: ${(clickVolume * 100).roundToInt()}%", color = TextSecondary, fontSize = 12.sp)
            Slider(value = clickVolume, onValueChange = onClickVolChange, valueRange = 0f..1.2f)
        }

        // Card Player de VS & Estudo Songsterr
        SectionCard(title = "PLAYER DE VS & ESTUDO (LOOP A–B)") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = vsLoadedName,
                    color = CyanAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = onPickVsFile) {
                    Text("Carregar Áudio", fontSize = 12.sp)
                }
            }

            if (vsDurSec > 0f) {
                Slider(
                    value = vsPosSec.coerceIn(0f, vsDurSec),
                    onValueChange = onSeekVs,
                    valueRange = 0f..vsDurSec
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatTime(vsPosSec), color = TextSecondary, fontSize = 11.sp)
                    Text(formatTime(vsDurSec), color = TextSecondary, fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleVsPlay,
                    enabled = vsDurSec > 0f,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (vsPlaying) AmberWarn else CyanAccent,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (vsPlaying) "PAUSAR VS" else "PLAY VS", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onStartCountIn,
                    enabled = vsDurSec > 0f,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (countInActive) RedAlert else CardElevated,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier.weight(1.1f)
                ) {
                    Text(
                        if (countInActive) "CONTANDO..." else "COUNT-IN (1 COMP.)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            RouteSelectorRow("Saída VS:", vsRoute, onVsRouteChange)

            // Ferramentas Estilo Songsterr: Velocidade + Loop A-B
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Velocidade:", color = TextSecondary, fontSize = 12.sp)
                listOf(0.75f to "75%", 0.85f to "85%", 1.0f to "100%").forEach { (spd, lbl) ->
                    FilterChip(
                        selected = kotlin.math.abs(vsSpeed - spd) < 0.02f,
                        onClick = { onVsSpeedChange(spd) },
                        label = { Text(lbl, fontSize = 11.sp) }
                    )
                }
            }

            if (vsDurSec > 0f) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { onLoopChange(vsLoopEnabled, vsPosSec, vsLoopEnd.coerceAtLeast(vsPosSec + 1f)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Marcar A (${formatTime(vsLoopStart)})", fontSize = 10.sp)
                    }
                    OutlinedButton(
                        onClick = { onLoopChange(true, vsLoopStart, vsPosSec) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Marcar B (${formatTime(vsLoopEnd)})", fontSize = 10.sp)
                    }
                    FilterChip(
                        selected = vsLoopEnabled,
                        onClick = { onLoopChange(!vsLoopEnabled, vsLoopStart, vsLoopEnd) },
                        label = { Text(if (vsLoopEnabled) "Loop ON" else "Loop OFF", fontSize = 11.sp) }
                    )
                }
            }

            Text("Volume VS: ${(vsVolume * 100).roundToInt()}%", color = TextSecondary, fontSize = 12.sp)
            Slider(value = vsVolume, onValueChange = onVsVolChange, valueRange = 0f..1.2f)
        }
    }
}

// =========================================================================
// ABA 2: MIXER MODULAR (ESTÚDIO LIGA / DESLIGA + PRESETS DE HARDWARE)
// =========================================================================
@Composable
fun MixerStudioTab(
    isProMode: Boolean,
    activePreset: HardwarePresetType,
    hardwareLabel: String,
    peakDb: Float,
    grDb: Float,
    inputTrimDb: Float,
    phaseInvert: Boolean,
    monitorInputMute: Boolean,
    gateEnabled: Boolean,
    gateThreshDb: Float,
    hpfEnabled: Boolean,
    hpfFreqHz: Float,
    eqEnabled: Boolean,
    eqGains: List<Float>,
    compEnabled: Boolean,
    compThreshDb: Float,
    compRatio: Float,
    compMakeupDb: Float,
    limiterEnabled: Boolean,
    limiterCeilingDb: Float,
    onSelectPreset: (HardwarePresetType) -> Unit,
    onTrimChange: (Float) -> Unit,
    onPhaseChange: (Boolean) -> Unit,
    onMonitorMuteChange: (Boolean) -> Unit,
    onGateChange: (Boolean, Float) -> Unit,
    onHpfChange: (Boolean, Float) -> Unit,
    onEqToggle: (Boolean) -> Unit,
    onEqBandChange: (Int, Float) -> Unit,
    onCompChange: (Boolean, Float, Float, Float) -> Unit,
    onLimiterChange: (Boolean, Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Presets de Hardware
        SectionCard(title = "PRESET DE HARDWARE (AUTO-CALIBRADO)") {
            Text(hardwareLabel, color = EmeraldOk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            HardwarePresetType.entries.forEach { preset ->
                val selected = activePreset == preset
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) CyanAccent.copy(alpha = 0.16f) else CardElevated)
                        .border(
                            width = 1.dp,
                            color = if (selected) CyanAccent else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelectPreset(preset) }
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(preset.title, color = if (selected) CyanAccent else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(preset.subtitle, color = TextSecondary, fontSize = 11.sp)
                    }
                    if (selected) {
                        Text("ATIVO", color = CyanAccent, fontWeight = FontWeight.Black, fontSize = 11.sp)
                    }
                }
            }
        }

        // Medidor VU Real & Pré-Ganho
        SectionCard(title = "ENTRADA & MEDIDOR VU") {
            val normVu = ((peakDb + 60f) / 60f).coerceIn(0f, 1f)
            val vuColor = when {
                peakDb > -3f -> RedAlert
                peakDb > -12f -> AmberWarn
                else -> EmeraldOk
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Nível de Entrada:", color = TextSecondary, fontSize = 12.sp)
                Text(
                    text = if (peakDb <= -90f) "-∞ dBFS" else "${peakDb.roundToInt()} dBFS",
                    color = vuColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(BgDark)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(normVu)
                        .fillMaxHeight()
                        .background(vuColor)
                )
            }

            Spacer(Modifier.height(8.dp))
            val trimLabel = if (inputTrimDb <= -59.5f) "MUDO (-∞ dB)" else "${if (inputTrimDb > 0) "+" else ""}${inputTrimDb.roundToInt()} dB"
            Text("Pré-Ganho (Trim): $trimLabel", color = TextPrimary, fontSize = 12.sp)
            Slider(value = inputTrimDb, onValueChange = onTrimChange, valueRange = -60f..24f)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ouvir Retorno no Fone (Software)", color = TextPrimary, fontSize = 12.sp)
                    Text("Deixe OFF na Joyo Momix (ela já tem retorno direto)", color = TextSecondary, fontSize = 10.sp)
                }
                Switch(checked = !monitorInputMute, onCheckedChange = { onMonitorMuteChange(!it) })
            }

            if (isProMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Inverter Fase (Ø 180°)", color = TextPrimary, fontSize = 12.sp)
                    Switch(checked = phaseInvert, onCheckedChange = onPhaseChange)
                }
            }
        }

        // Blocos Modulares Liga / Desliga
        SectionCard(title = "MÓDULOS DSP (LIGA / DESLIGA INDIVIDUAL)") {
            // 1. HPF
            ModuleToggleHeader("Corte de Grave (HPF — ${hpfFreqHz.roundToInt()} Hz)", hpfEnabled) {
                onHpfChange(it, hpfFreqHz)
            }
            if (hpfEnabled && isProMode) {
                Slider(value = hpfFreqHz, onValueChange = { onHpfChange(true, it) }, valueRange = 30f..200f)
            }

            HorizontalDivider(color = BgDark, modifier = Modifier.padding(vertical = 4.dp))

            // 2. Noise Gate
            ModuleToggleHeader("Noise Gate (${gateThreshDb.roundToInt()} dB)", gateEnabled) {
                onGateChange(it, gateThreshDb)
            }
            if (gateEnabled && isProMode) {
                Slider(value = gateThreshDb, onValueChange = { onGateChange(true, it) }, valueRange = -70f..-20f)
            }

            HorizontalDivider(color = BgDark, modifier = Modifier.padding(vertical = 4.dp))

            // 3. EQ 5 Bandas
            ModuleToggleHeader("Equalizador 5 Bandas", eqEnabled) { onEqToggle(it) }
            if (eqEnabled) {
                val bandNames = listOf("80Hz", "250Hz", "1kHz", "4kHz", "10kHz")
                bandNames.forEachIndexed { idx, name ->
                    val g = eqGains.getOrElse(idx) { 0f }
                    Text("$name: ${if (g > 0) "+" else ""}${g.roundToInt()} dB", color = TextSecondary, fontSize = 11.sp)
                    Slider(value = g, onValueChange = { onEqBandChange(idx, it) }, valueRange = -12f..12f)
                }
            }

            HorizontalDivider(color = BgDark, modifier = Modifier.padding(vertical = 4.dp))

            // 4. Compressor
            ModuleToggleHeader(
                "Compressor ${if (compEnabled && grDb > 0.2f) "(-${String.format(Locale.US, "%.1f", grDb)} dB)" else ""}",
                compEnabled
            ) {
                onCompChange(it, compThreshDb, compRatio, compMakeupDb)
            }
            if (compEnabled && isProMode) {
                Text("Threshold: ${compThreshDb.roundToInt()} dB | Ratio: ${String.format(Locale.US, "%.1f", compRatio)}:1", color = TextSecondary, fontSize = 11.sp)
                Slider(value = compThreshDb, onValueChange = { onCompChange(true, it, compRatio, compMakeupDb) }, valueRange = -36f..0f)
                Slider(value = compRatio, onValueChange = { onCompChange(true, compThreshDb, it, compMakeupDb) }, valueRange = 1.5f..10f)
            }

            HorizontalDivider(color = BgDark, modifier = Modifier.padding(vertical = 4.dp))

            // 5. Limiter de Proteção do Fone
            ModuleToggleHeader("Limiter Proteção Fone (${String.format(Locale.US, "%.1f", limiterCeilingDb)} dBFS)", limiterEnabled) {
                onLimiterChange(it, limiterCeilingDb)
            }
        }
    }
}

// =========================================================================
// ABA 3: AFINADOR CROMÁTICO & BATERIA (Hz)
// =========================================================================
@Composable
fun TunerTab(
    tunerMode: Int,
    detectedHz: Float,
    onModeChange: (Int) -> Unit
) {
    val noteNames = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    var noteText = "--"
    var centsOffset = 0f

    if (detectedHz > 20f) {
        val midiFloat = 69.0 + 12.0 * (ln(detectedHz / 440.0) / ln(2.0))
        val midiRound = midiFloat.roundToInt()
        centsOffset = ((midiFloat - midiRound) * 100.0).toFloat()
        val noteIdx = ((midiRound % 12) + 12) % 12
        val octave = (midiRound / 12) - 1
        noteText = "${noteNames[noteIdx]}$octave"
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SectionCard(title = "AFINADOR DE PALCO (CORDAS & BATERIA Hz)") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0 to "Desligado", 1 to "Violão/Guitarra", 2 to "Bateria (Hz)").forEach { (m, lbl) ->
                    FilterChip(
                        selected = tunerMode == m,
                        onClick = { onModeChange(m) },
                        label = { Text(lbl, fontSize = 12.sp) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val inTune = detectedHz > 20f && kotlin.math.abs(centsOffset) < 6f
                Text(
                    text = noteText,
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Black,
                    color = when {
                        tunerMode == 0 -> TextSecondary
                        inTune -> EmeraldOk
                        detectedHz > 20f -> CyanAccent
                        else -> TextSecondary
                    }
                )
                Text(
                    text = if (detectedHz > 20f) String.format(Locale.US, "%.1f Hz", detectedHz) else "Aguardando som...",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                if (detectedHz > 20f) {
                    Text(
                        text = "${if (centsOffset > 0) "+" else ""}${centsOffset.roundToInt()} cents",
                        color = if (inTune) EmeraldOk else AmberWarn,
                        fontSize = 13.sp
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// =========================================================================
// ABA 4: SETLIST, SPOTIFY, CIFRA CLUB & MAPA DE SEÇÕES (SONGSTERR)
// =========================================================================
@Composable
fun SetlistAndLyricsTab(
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
    val scrollState = rememberScrollState()
    val currentSong = currentBand.songs.getOrNull(selectedSongIndex)

    var showImportDialog by remember { mutableStateOf(false) }
    var showEditSongDialog by remember { mutableStateOf(false) }
    var showNewBandDialog by remember { mutableStateOf(false) }

    // Teleprompter Auto-Scroll
    LaunchedEffect(autoScrollActive, currentSong?.id) {
        while (autoScrollActive) {
            delay(60)
            if (scrollState.value < scrollState.maxValue) {
                scrollState.scrollTo(scrollState.value + 1)
            }
        }
    }

    // Exportador & Importador Backup JSON
    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val json = StageRepository.exportFullBackupJson(bands, currentBand.id)
            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
            Toast.makeText(context, "Backup completo salvo!", Toast.LENGTH_SHORT).show()
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            val imported = raw?.let { StageRepository.importFullBackupJson(it) }
            if (imported != null) {
                onUpdateBands(imported.first)
                imported.second?.let { onSelectBand(it) }
                Toast.makeText(context, "Backup restaurado com sucesso!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Arquivo JSON inválido.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Barra de Ações do Repertório
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = { showImportDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk, contentColor = Color.Black),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text("+ Spotify / Lista", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            OutlinedButton(onClick = { showEditSongDialog = true }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(if (currentSong != null) "Editar Música" else "+ Música", fontSize = 12.sp)
            }
            OutlinedButton(onClick = { showNewBandDialog = true }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text("+ Banda", fontSize = 12.sp)
            }
            if (isProMode) {
                OutlinedButton(
                    onClick = { exportJsonLauncher.launch("StageReaper_Backup.json") },
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text("Backup", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { importJsonLauncher.launch(arrayOf("application/json")) },
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text("Restaurar", fontSize = 12.sp)
                }
            }
        }

        // Lista Horizontal das Músicas da Banda
        if (currentBand.songs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                currentBand.songs.forEachIndexed { idx, s ->
                    val sel = idx == selectedSongIndex
                    FilterChip(
                        selected = sel,
                        onClick = { onSelectSong(idx) },
                        label = { Text("${idx + 1}. ${s.title}", fontSize = 12.sp) }
                    )
                }
            }
        }

        if (currentSong != null) {
            // Cabeçalho da Música + Próxima Música Gigante
            SectionCard(title = "MÚSICA ATUAL (${selectedSongIndex + 1}/${currentBand.songs.size})") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(currentSong.title, fontSize = 18.sp, fontWeight = FontWeight.Black, color = TextPrimary)
                        Text(
                            "${currentSong.artist.ifBlank { currentBand.name }} • Tom: ${currentSong.musicalKey} ${if (transposeSemitones != 0) "(${if (transposeSemitones > 0) "+" else ""}$transposeSemitones)" else ""} • ${currentSong.bpm.roundToInt()} BPM",
                            color = CyanAccent,
                            fontSize = 12.sp
                        )
                    }
                    Button(
                        onClick = { onSelectSong((selectedSongIndex + 1) % currentBand.songs.size) },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black)
                    ) {
                        Text("PRÓXIMA >>", fontWeight = FontWeight.Black, fontSize = 12.sp)
                    }
                }

                // Mapa de Seções Clicáveis (Estilo Songsterr)
                val sections = remember(currentSong.lyricsAndChords) {
                    StageParsers.extractSections(currentSong.lyricsAndChords)
                }
                if (sections.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sections.forEach { sec ->
                            AssistChip(
                                onClick = { sec.timeSec?.let { onSeekSection(it) } },
                                label = {
                                    val tag = if (sec.timeSec != null) "${sec.label} (${formatTime(sec.timeSec)})" else sec.label
                                    Text(tag, fontSize = 11.sp, color = CyanAccent)
                                }
                            )
                        }
                    }
                }

                // Deixas de Bateria em Destaque
                if (currentSong.drumCues.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(RedAlert.copy(alpha = 0.16f))
                            .border(1.dp, RedAlert, RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "🥁 DEIXAS: ${currentSong.drumCues}",
                            color = Color(0xFFFF8A9B),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Controles do Visor de Cifras
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = showChords,
                        onClick = onToggleChords,
                        label = { Text(if (showChords) "Cifras ON" else "Só Letra", fontSize = 11.sp) }
                    )
                    if (isProMode) {
                        OutlinedButton(onClick = { onTranspose(-1) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Tom -1", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = { onTranspose(1) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Tom +1", fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(onClick = { onFontSizeChange(-2) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("A-", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { onFontSizeChange(2) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("A+", fontSize = 11.sp)
                    }
                    FilterChip(
                        selected = autoScrollActive,
                        onClick = onToggleAutoScroll,
                        label = { Text(if (autoScrollActive) "Scroll ON" else "Auto-Scroll", fontSize = 11.sp) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Avançar música pelos botões de Volume (pedal/celular)", color = TextSecondary, fontSize = 11.sp)
                    Switch(checked = volumeKeysEnabled, onCheckedChange = onToggleVolumeKeys)
                }
            }

            // Visor de Letra e Cifras Alinhadas (Fonte Monospace Travada)
            SectionCard(title = "LETRA & CIFRAS (ALINHAMENTO TRAVADO)") {
                val lines = remember(currentSong.lyricsAndChords, showChords, transposeSemitones) {
                    StageParsers.formatLyricsForDisplay(currentSong.lyricsAndChords, showChords, transposeSemitones)
                }
                if (lines.isEmpty()) {
                    Text("Toque em 'Editar Música' para colar a letra ou cifra do Cifra Club.", color = TextSecondary, fontSize = 13.sp)
                } else {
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

    // Modal Importar Spotify ou Lista de Texto
    if (showImportDialog) {
        var spotifyInput by remember { mutableStateOf("") }
        var plainTextInput by remember { mutableStateOf("") }
        var loading by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!loading) showImportDialog = false },
            title = { Text("Importar Setlist para ${currentBand.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Link de Playlist Pública do Spotify:", fontSize = 12.sp, color = EmeraldOk, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = spotifyInput,
                        onValueChange = { spotifyInput = it },
                        placeholder = { Text("https://open.spotify.com/playlist/...") },
                        singleLine = true
                    )
                    Button(
                        enabled = spotifyInput.isNotBlank() && !loading,
                        onClick = {
                            loading = true
                            scope.launch {
                                val res = StageParsers.importFromSpotifyUrl(spotifyInput)
                                loading = false
                                res.onSuccess { imported ->
                                    val updatedBands = bands.map {
                                        if (it.id == currentBand.id) it.copy(songs = it.songs + imported) else it
                                    }
                                    onUpdateBands(updatedBands)
                                    Toast.makeText(context, "${imported.size} músicas importadas!", Toast.LENGTH_SHORT).show()
                                    showImportDialog = false
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Erro", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (loading) "Importando..." else "Importar do Spotify")
                    }

                    HorizontalDivider()
                    Text("2. Ou cole lista de texto (Música - Banda):", fontSize = 12.sp, color = CyanAccent, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = plainTextInput,
                        onValueChange = { plainTextInput = it },
                        placeholder = { Text("1. Paranoid - Black Sabbath\n2. Tempo Perdido - Legião Urbana") },
                        minLines = 3,
                        maxLines = 5
                    )
                    OutlinedButton(
                        enabled = plainTextInput.isNotBlank(),
                        onClick = {
                            val parsed = StageParsers.importFromPlainText(plainTextInput)
                            if (parsed.isNotEmpty()) {
                                val updatedBands = bands.map {
                                    if (it.id == currentBand.id) it.copy(songs = it.songs + parsed) else it
                                }
                                onUpdateBands(updatedBands)
                                Toast.makeText(context, "${parsed.size} músicas adicionadas!", Toast.LENGTH_SHORT).show()
                                showImportDialog = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Importar Lista de Texto")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Fechar") }
            }
        )
    }

    // Modal Editar / Adicionar Música
    if (showEditSongDialog) {
        val editing = currentSong
        var title by remember { mutableStateOf(editing?.title ?: "") }
        var artist by remember { mutableStateOf(editing?.artist ?: currentBand.name) }
        var key by remember { mutableStateOf(editing?.musicalKey ?: "Em") }
        var songBpm by remember { mutableStateOf((editing?.bpm ?: 120f).roundToInt().toString()) }
        var cues by remember { mutableStateOf(editing?.drumCues ?: "") }
        var lyrics by remember { mutableStateOf(editing?.lyricsAndChords ?: "") }

        AlertDialog(
            onDismissRequest = { showEditSongDialog = false },
            title = { Text(if (editing != null) "Editar Música" else "Nova Música") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nome da Música") }, singleLine = true)
                    OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artista / Banda") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Tom") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = songBpm, onValueChange = { songBpm = it }, label = { Text("BPM") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    OutlinedTextField(value = cues, onValueChange = { cues = it }, label = { Text("Deixas de Bateria") }, maxLines = 2)
                    OutlinedTextField(
                        value = lyrics,
                        onValueChange = { lyrics = it },
                        label = { Text("Letra + Cifras (Cole do Cifra Club)") },
                        minLines = 5,
                        maxLines = 8
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.isNotBlank()) {
                        val updatedSong = (editing ?: SongItem(title = title)).copy(
                            title = title.trim(),
                            artist = artist.trim(),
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
                        showEditSongDialog = false
                    }
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { showEditSongDialog = false }) { Text("Cancelar") }
            }
        )
    }

    // Modal Nova Banda
    if (showNewBandDialog) {
        var bandName by remember { mutableStateOf("") }
        var style by remember { mutableStateOf("Rock / Metal") }
        AlertDialog(
            onDismissRequest = { showNewBandDialog = false },
            title = { Text("Criar Perfil de Banda") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bandName, onValueChange = { bandName = it }, label = { Text("Nome da Banda") }, singleLine = true)
                    OutlinedTextField(value = style, onValueChange = { style = it }, label = { Text("Estilo") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (bandName.isNotBlank()) {
                        val created = BandProfile(name = bandName.trim(), styleTag = style.trim())
                        onUpdateBands(bands + created)
                        onSelectBand(created.id)
                        showNewBandDialog = false
                    }
                }) { Text("Criar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewBandDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

// =========================================================================
// ABA 5: ESTÚDIO DE GRAVAÇÃO BLINDADO + REAPROVEITAMENTO DE TAKES
// =========================================================================
@Composable
fun RecorderTab(
    context: Context,
    isProMode: Boolean,
    currentBand: BandProfile,
    currentSong: SongItem?,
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
    var playingFile by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var renamingFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(isRecording) {
        if (!isRecording) {
            takes = listRecordedFiles(context)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { mediaPlayer?.stop(); mediaPlayer?.release() } catch (_: Exception) {}
        }
    }

    val freeGb = remember { getAvailableStorageGb(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Card Transporte de Gravação
        SectionCard(title = "ESTÚDIO DE GRAVAÇÃO WAV (SEGUNDO PLANO ATIVO)") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isRecording) formatTime(recElapsedSec.toFloat()) else "00:00",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isRecording) RedAlert else TextPrimary
                    )
                    Text(
                        text = if (isRecording) "Capítulo $currentChapter • Tela pode apagar normalmente"
                        else "Espaço livre no S25: ${String.format(Locale.US, "%.1f", freeGb)} GB",
                        fontSize = 11.sp,
                        color = if (freeGb < 0.5f) RedAlert else TextSecondary
                    )
                }

                if (!isRecording) {
                    Button(
                        onClick = onStartRec,
                        colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("● GRAVAR", fontWeight = FontWeight.Black)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isProMode) {
                            OutlinedButton(onClick = onSplitChapter) {
                                Text("Novo Cap.", fontSize = 11.sp)
                            }
                        }
                        Button(
                            onClick = onStopRec,
                            colors = ButtonDefaults.buttonColors(containerColor = TextPrimary, contentColor = Color.Black)
                        ) {
                            Text("■ PARAR", fontWeight = FontWeight.Black)
                        }
                    }
                }
            }

            // Seletor de Qualidade de Áudio (Tamanho vs Fidelidade)
            if (!isRecording) {
                Spacer(Modifier.height(8.dp))
                Text("Qualidade do Arquivo WAV:", color = TextSecondary, fontSize = 12.sp)
                RecFormatMode.entries.forEach { fmt ->
                    val sel = recFormatMode == fmt.code
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) CyanAccent.copy(alpha = 0.15f) else CardElevated)
                            .clickable { onFormatChange(fmt.code) }
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(fmt.label, color = if (sel) CyanAccent else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(fmt.detail, color = TextSecondary, fontSize = 10.sp)
                        }
                        if (sel) Text("✓", color = CyanAccent, fontWeight = FontWeight.Black)
                    }
                }
            }

            // Matriz de Gravação (Auto-Balanceada no Básico / Volumes Individuais no Pro)
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isProMode) "Matriz de Gravação (Volumes Individuais):"
                else "Matriz de Gravação (Auto-Balanceamento Ativo):",
                color = CyanAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = recInput,
                    onClick = { onMatrixChange(!recInput, recInputVol, recVs, recVsVol, recClick, recClickVol) },
                    label = { Text("Entrada/Mesa", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = recVs,
                    onClick = { onMatrixChange(recInput, recInputVol, !recVs, recVsVol, recClick, recClickVol) },
                    label = { Text("VS", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = recClick,
                    onClick = { onMatrixChange(recInput, recInputVol, recVs, recVsVol, !recClick, recClickVol) },
                    label = { Text("Click", fontSize = 11.sp) }
                )
            }

            if (isProMode) {
                if (recInput) {
                    Text("Vol. REC Entrada: ${(recInputVol * 100).roundToInt()}%", color = TextSecondary, fontSize = 11.sp)
                    Slider(value = recInputVol, onValueChange = { onMatrixChange(recInput, it, recVs, recVsVol, recClick, recClickVol) }, valueRange = 0f..1.3f)
                }
                if (recVs) {
                    Text("Vol. REC VS: ${(recVsVol * 100).roundToInt()}%", color = TextSecondary, fontSize = 11.sp)
                    Slider(value = recVsVol, onValueChange = { onMatrixChange(recInput, recInputVol, recVs, it, recClick, recClickVol) }, valueRange = 0f..1.3f)
                }
                if (recClick) {
                    Text("Vol. REC Click: ${(recClickVol * 100).roundToInt()}%", color = TextSecondary, fontSize = 11.sp)
                    Slider(value = recClickVol, onValueChange = { onMatrixChange(recInput, recInputVol, recVs, recVsVol, recClick, it) }, valueRange = 0f..1.0f)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Dividir Capítulos:", color = TextSecondary, fontSize = 11.sp)
                    listOf(15 to "15m", 30 to "30m", 60 to "60m", 0 to "Contínuo").forEach { (m, lbl) ->
                        FilterChip(selected = chapterMinutes == m, onClick = { onChapterMinChange(m) }, label = { Text(lbl, fontSize = 10.sp) })
                    }
                }
            }
        }

        // Lista de Takes Gravados (Ouvir, Enviar p/ Player Loop A-B, Renomear, Compartilhar)
        SectionCard(title = "TAKES GRAVADOS (${takes.size})") {
            if (takes.isEmpty()) {
                Text("Nenhuma gravação salva ainda.", color = TextSecondary, fontSize = 12.sp)
            } else {
                takes.forEach { file ->
                    val isPlayingThis = playingFile == file.name
                    val sizeMb = file.length() / (1024f * 1024f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardElevated)
                            .padding(10.dp)
                    ) {
                        Text(file.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${String.format(Locale.US, "%.1f", sizeMb)} MB", color = TextSecondary, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        mediaPlayer?.stop(); mediaPlayer?.release(); mediaPlayer = null
                                        if (isPlayingThis) {
                                            playingFile = null
                                        } else {
                                            mediaPlayer = MediaPlayer().apply {
                                                setDataSource(file.absolutePath)
                                                prepare()
                                                start()
                                                setOnCompletionListener { playingFile = null }
                                            }
                                            playingFile = file.name
                                        }
                                    } catch (_: Exception) {
                                        playingFile = null
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text(if (isPlayingThis) "Parar" else "Ouvir", fontSize = 11.sp)
                            }

                            Button(
                                onClick = { onLoadTakeIntoPlayer(file) },
                                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("Estudar / Loop", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            IconButton(onClick = { renamingFile = file }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "Renomear", tint = TextSecondary)
                            }

                            IconButton(
                                onClick = { shareAudioFile(context, file) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = EmeraldOk)
                            }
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
            title = { Text("Renomear Take") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    val clean = newName.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                    if (clean.isNotBlank()) {
                        val dest = File(target.parentFile, "$clean.wav")
                        if (target.renameTo(dest)) {
                            takes = listRecordedFiles(context)
                        }
                    }
                    renamingFile = null
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { renamingFile = null }) { Text("Cancelar") }
            }
        )
    }
}

// =========================================================================
// MODO PALCO TELA CHEIA (ALTO CONTRASTE)
// =========================================================================
@Composable
fun StagePerformanceOverlay(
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
    onSeekSection: (Float) -> Unit,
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
                Text(
                    text = song?.title ?: "Sem música",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(onClick = onExitStageMode) {
                Text("Sair do Palco", color = CyanAccent)
            }
        }

        // Pulso Visual Gigante
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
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
            if (isRecording) {
                Text("● REC", color = RedAlert, fontWeight = FontWeight.Black, fontSize = 16.sp)
            }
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

        // Letra / Cifra em Alto Contraste
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .verticalScroll(rememberScrollState())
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

        // Botões Gigantes de Palco
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onToggleClick,
                colors = ButtonDefaults.buttonColors(containerColor = if (clickActive) RedAlert else EmeraldOk, contentColor = Color.Black),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text(if (clickActive) "STOP CLICK" else "CLICK", fontWeight = FontWeight.Black)
            }
            Button(
                onClick = onStartWithCountIn,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black),
                modifier = Modifier.weight(1.2f).height(52.dp)
            ) {
                Text(if (countInActive) "CONTANDO..." else "COUNT-IN VS", fontWeight = FontWeight.Black, fontSize = 12.sp)
            }
            Button(
                onClick = onToggleVs,
                colors = ButtonDefaults.buttonColors(containerColor = CardElevated, contentColor = Color.White),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text(if (vsPlaying) "PAUSE VS" else "PLAY VS", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onPrevSong, modifier = Modifier.weight(1f).height(48.dp)) {
                Text("<< ANTERIOR", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onNextSong,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black),
                modifier = Modifier.weight(1.4f).height(48.dp)
            ) {
                Text("PRÓXIMA (${songIndex + 1}/$totalSongs) >>", fontWeight = FontWeight.Black)
            }
        }
    }
}

// =========================================================================
// COMPONENTES & UTILITÁRIOS
// =========================================================================
@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        content()
    }
}

@Composable
fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) CyanAccent else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun ModuleToggleHeader(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (checked) CyanAccent else TextSecondary,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
            fontSize = 13.sp
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun RouteSelectorRow(label: String, currentRoute: Int, onRouteChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextSecondary, fontSize = 12.sp)
        listOf(0 to "Mudo", 1 to "Só L", 2 to "Só R", 3 to "L+R").forEach { (r, txt) ->
            FilterChip(
                selected = currentRoute == r,
                onClick = { onRouteChange(r) },
                label = { Text(txt, fontSize = 11.sp) }
            )
        }
    }
}

fun formatTime(seconds: Float): String {
    val total = seconds.toInt().coerceAtLeast(0)
    val mins = total / 60
    val secs = total % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun getRecordingsDir(context: Context): File {
    val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
    return File(base, "StageReaper_Takes").apply { mkdirs() }
}

fun listRecordedFiles(context: Context): List<File> {
    val dir = getRecordingsDir(context)
    return dir.listFiles { f -> f.extension.equals("wav", ignoreCase = true) }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()
}

fun getAvailableStorageGb(context: Context): Float {
    return try {
        val dir = getRecordingsDir(context)
        val stat = StatFs(dir.path)
        (stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()
    } catch (_: Exception) {
        10f
    }
}

fun shareAudioFile(context: Context, file: File) {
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
