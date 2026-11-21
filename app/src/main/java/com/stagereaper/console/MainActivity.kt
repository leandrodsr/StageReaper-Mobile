package com.stagereaper.console

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.WindowManager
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

data class BandDspPreset(
    val inputGainDb: Float = 0f,
    val phaseInvert: Boolean = false,
    val gateThreshDb: Float = -65f,
    val hpfFreq: Float = 45f,
    val eqGains: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val compThreshDb: Float = -14f,
    val compRatio: Float = 4f,
    val compMakeupDb: Float = 2f
)

data class BandProfile(
    val id: String,
    val name: String,
    val defaultBpm: Float,
    val imagePath: String = "",
    val preset: BandDspPreset = BandDspPreset()
)

data class VsCueMarker(
    val id: String,
    val label: String,
    val timeSec: Float
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 101)
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF00E5FF),
                    secondary = Color(0xFFFF5252),
                    background = Color(0xFF0D1117),
                    surface = Color(0xFF161B22),
                    onSurface = Color(0xFFF0F6FC)
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    StageReaperApp()
                }
            }
        }
    }
}

@Composable
private fun CompactPillText(
    text: String,
    fontSizeSp: Int = 11,
    bold: Boolean = false,
    color: Color = Color.Unspecified
) {
    Text(
        text = text,
        fontSize = fontSizeSp.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

// Medidor VU isolado em 30 FPS (33ms) para resposta instantânea sem travar o resto da tela
@Composable
private fun LiveInputVuCard(
    engineRunning: Boolean,
    inputEnabled: Boolean,
    outputLimiterDb: Float
) {
    var inputPeakDb by remember { mutableFloatStateOf(-96f) }
    var gainReductionDb by remember { mutableFloatStateOf(0f) }
    var clipHoldFrames by remember { mutableIntStateOf(0) }

    LaunchedEffect(engineRunning, inputEnabled) {
        while (engineRunning && inputEnabled) {
            val peak = NativeAudioBridge.getInputPeakDb()
            inputPeakDb = peak
            if (peak >= -1.0f) {
                clipHoldFrames = 30
            } else if (clipHoldFrames > 0) {
                clipHoldFrames--
            }
            gainReductionDb = NativeAudioBridge.getGainReductionDb()
            delay(33)
        }
        inputPeakDb = -96f
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (inputEnabled) "IN: ${inputPeakDb.roundToInt()} dBFS  |  Limiter: ${"%.1f".format(outputLimiterDb)} dB" else "ENTRADA DESLIGADA",
                    fontSize = 11.sp,
                    color = Color.LightGray,
                    maxLines = 1
                )
                if (clipHoldFrames > 0 && inputEnabled) {
                    CompactPillText("CLIP!", 11, bold = true, color = Color(0xFFFF5252))
                } else {
                    CompactPillText("GR: -${gainReductionDb.roundToInt()} dB", 11, color = Color(0xFF00E5FF))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            val normPeak = if (inputEnabled) ((inputPeakDb + 60f) / 60f).coerceIn(0f, 1f) else 0f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF21262D))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(normPeak)
                        .fillMaxHeight()
                        .background(
                            when {
                                clipHoldFrames > 0 || inputPeakDb > -3f -> Color(0xFFFF5252)
                                inputPeakDb > -12f -> Color(0xFFFFD740)
                                else -> Color(0xFF00E676)
                            }
                        )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StageReaperApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bands by remember { mutableStateOf(loadBandProfiles(context)) }
    var selectedBandId by remember { mutableStateOf(bands.firstOrNull()?.id ?: "pieta") }
    val currentBand = bands.find { it.id == selectedBandId } ?: bands.first()

    var stageCompactMode by remember { mutableStateOf(false) }

    // Motor, Entrada e Saída Independentes
    var engineRunning by remember { mutableStateOf(false) }
    var inputEnabled by remember { mutableStateOf(true) }
    var inputMode by remember { mutableIntStateOf(0) } // 0=USB Momix, 1=Mic S25
    var activeInputLabel by remember { mutableStateOf("USB Momix") }

    var outputEnabled by remember { mutableStateOf(true) }
    var outputMode by remember { mutableIntStateOf(0) } // 0=USB Momix, 1=Bluetooth, 2=Alto-falante S25
    var activeOutputLabel by remember { mutableStateOf("USB Momix") }

    // Channel Strip (Mixer)
    var inputGainDb by remember { mutableFloatStateOf(currentBand.preset.inputGainDb) }
    var phaseInvert by remember { mutableStateOf(currentBand.preset.phaseInvert) }
    var monitorInput by remember { mutableStateOf(false) }
    var gateThreshDb by remember { mutableFloatStateOf(currentBand.preset.gateThreshDb) }
    var hpfFreq by remember { mutableFloatStateOf(currentBand.preset.hpfFreq) }
    var eqGains by remember { mutableStateOf(currentBand.preset.eqGains) }
    var compThreshDb by remember { mutableFloatStateOf(currentBand.preset.compThreshDb) }
    var compRatio by remember { mutableFloatStateOf(currentBand.preset.compRatio) }
    var compMakeupDb by remember { mutableFloatStateOf(currentBand.preset.compMakeupDb) }
    var outputLimiterDb by remember { mutableFloatStateOf(-1.0f) }

    // Metrônomo Completo
    var clickRoute by remember { mutableIntStateOf(1) }
    var vsRoute by remember { mutableIntStateOf(2) }
    var metroActive by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(currentBand.defaultBpm) }
    var beatsPerBar by remember { mutableIntStateOf(4) }
    var subdivision by remember { mutableIntStateOf(1) }
    var accentFirstBeat by remember { mutableStateOf(true) }
    var clickVolume by remember { mutableFloatStateOf(0.80f) }
    var nudgeOffsetMs by remember { mutableIntStateOf(0) }
    var currentBeatDisplay by remember { mutableIntStateOf(0) }
    val tapTimestamps = remember { mutableStateListOf<Long>() }

    // VS Player Completo
    var vsTrackName by remember { mutableStateOf("Nenhuma faixa carregada") }
    var vsLoading by remember { mutableStateOf(false) }
    var vsPlaying by remember { mutableStateOf(false) }
    var vsPosSec by remember { mutableFloatStateOf(0f) }
    var vsDurSec by remember { mutableFloatStateOf(0f) }
    var vsVolume by remember { mutableFloatStateOf(0.85f) }
    var vsSpeed by remember { mutableFloatStateOf(1.0f) }
    var vsLoopEnabled by remember { mutableStateOf(false) }
    var vsLoopStartSec by remember { mutableFloatStateOf(0f) }
    var vsLoopEndSec by remember { mutableFloatStateOf(0f) }
    var vsBeatSync by remember { mutableStateOf(false) }
    var countInEnabled by remember { mutableStateOf(false) }
    var countingIn by remember { mutableStateOf(false) }
    var countInJob by remember { mutableStateOf<Job?>(null) }
    var vsMarkers by remember { mutableStateOf<List<VsCueMarker>>(emptyList()) }

    // Afinador
    var tunerMode by remember { mutableIntStateOf(0) }
    var detectedHz by remember { mutableFloatStateOf(0f) }

    // Gravador Interativo
    var isRecording by remember { mutableStateOf(false) }
    var recordingStartMs by remember { mutableLongStateOf(0L) }
    var recordingElapsedSec by remember { mutableIntStateOf(0) }
    var chapterMins by remember { mutableIntStateOf(15) }
    var currentChapter by remember { mutableIntStateOf(1) }

    // Navegação e Diálogos
    var selectedTab by remember { mutableIntStateOf(0) }
    var showBandEditor by remember { mutableStateOf(false) }
    var recordingsList by remember { mutableStateOf(listOf<File>()) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingFileName by remember { mutableStateOf<String?>(null) }
    var previewPosMs by remember { mutableIntStateOf(0) }
    var previewDurMs by remember { mutableIntStateOf(0) }
    var fileToRename by remember { mutableStateOf<File?>(null) }
    var renameInputText by remember { mutableStateOf("") }
    var fileToDelete by remember { mutableStateOf<File?>(null) }

    fun applyPresetToEngine(preset: BandDspPreset) {
        inputGainDb = preset.inputGainDb
        phaseInvert = preset.phaseInvert
        gateThreshDb = preset.gateThreshDb
        hpfFreq = preset.hpfFreq
        eqGains = preset.eqGains
        compThreshDb = preset.compThreshDb
        compRatio = preset.compRatio
        compMakeupDb = preset.compMakeupDb

        NativeAudioBridge.setInputTrimDb(preset.inputGainDb)
        NativeAudioBridge.setPhaseInvert(preset.phaseInvert)
        NativeAudioBridge.setNoiseGate(preset.gateThreshDb, 120f)
        NativeAudioBridge.setHpfFreq(preset.hpfFreq)
        val freqs = listOf(80f, 250f, 1000f, 3500f, 10000f)
        preset.eqGains.forEachIndexed { i, g ->
            NativeAudioBridge.setEqBand(i, freqs[i], 1.4f, g)
        }
        NativeAudioBridge.setCompressor(preset.compThreshDb, preset.compRatio, preset.compMakeupDb)
    }

    fun persistCurrentBandPreset() {
        val updatedPreset = BandDspPreset(
            inputGainDb = inputGainDb,
            phaseInvert = phaseInvert,
            gateThreshDb = gateThreshDb,
            hpfFreq = hpfFreq,
            eqGains = eqGains,
            compThreshDb = compThreshDb,
            compRatio = compRatio,
            compMakeupDb = compMakeupDb
        )
        bands = bands.map {
            if (it.id == selectedBandId) it.copy(defaultBpm = bpm, preset = updatedPreset) else it
        }
        saveBandProfiles(context, bands)
    }

    fun reconfigureAudioEngine(
        newInEnabled: Boolean = inputEnabled,
        newInMode: Int = inputMode,
        newOutEnabled: Boolean = outputEnabled,
        newOutMode: Int = outputMode
    ) {
        inputEnabled = newInEnabled
        inputMode = newInMode
        outputEnabled = newOutEnabled
        outputMode = newOutMode

        val inChoice = NativeAudioBridge.resolveInputDevice(context, newInMode)
        val outChoice = NativeAudioBridge.resolveOutputDevice(context, newOutMode)
        activeInputLabel = if (newInEnabled) inChoice.label else "Entrada Desligada"
        activeOutputLabel = if (newOutEnabled) outChoice.label else "Saída Mutada"

        val ok = NativeAudioBridge.startEngine(
            inDeviceId = inChoice.deviceId,
            inEnabled = newInEnabled,
            outDeviceId = outChoice.deviceId,
            outEnabled = newOutEnabled,
            isOutputUsb = outChoice.isUsb
        )
        engineRunning = ok
        if (ok) {
            ContextCompat.startForegroundService(context, Intent(context, AudioEngineService::class.java))
            NativeAudioBridge.setMonitorInputMute(!monitorInput)
            NativeAudioBridge.setClickRoute(clickRoute)
            NativeAudioBridge.setVsRoute(vsRoute)
            NativeAudioBridge.setOutputLimiterDb(outputLimiterDb)
            NativeAudioBridge.setVsVolume(vsVolume)
            NativeAudioBridge.setVsSpeed(vsSpeed)
            NativeAudioBridge.setVsBeatSync(vsBeatSync)
            NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
            applyPresetToEngine(currentBand.preset)
        }
    }

    fun handleTapTempo() {
        val now = System.currentTimeMillis()
        if (tapTimestamps.isNotEmpty() && now - tapTimestamps.last() > 2500L) {
            tapTimestamps.clear()
        }
        tapTimestamps.add(now)
        if (tapTimestamps.size > 5) {
            tapTimestamps.removeAt(0)
        }
        if (tapTimestamps.size >= 2) {
            val avgMs = (tapTimestamps.last() - tapTimestamps.first()).toFloat() / (tapTimestamps.size - 1)
            if (avgMs > 200f) {
                val calculated = ((60000f / avgMs) * 10f).roundToInt() / 10f
                bpm = calculated.coerceIn(40f, 260f)
                NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
            }
        }
    }

    fun toggleVsPlaybackWithOptionalCountIn() {
        if (vsDurSec <= 0f) return
        if (countingIn) {
            countInJob?.cancel()
            countingIn = false
            return
        }
        if (vsPlaying) {
            NativeAudioBridge.setVsPlayback(false)
            vsPlaying = false
            return
        }
        if (countInEnabled) {
            countingIn = true
            metroActive = true
            NativeAudioBridge.setMetronome(true, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
            NativeAudioBridge.resetClickPhase()
            val barDurationMs = ((60000f / bpm) * beatsPerBar).toLong()
            countInJob = scope.launch {
                delay(barDurationMs)
                countingIn = false
                NativeAudioBridge.resetClickPhase()
                NativeAudioBridge.setVsPlayback(true)
                vsPlaying = true
            }
        } else {
            if (metroActive) NativeAudioBridge.resetClickPhase()
            NativeAudioBridge.setVsPlayback(true)
            vsPlaying = true
        }
    }

    fun shutdownAppCompletely() {
        countInJob?.cancel()
        persistCurrentBandPreset()
        previewPlayer?.release()
        previewPlayer = null
        metroActive = false
        vsPlaying = false
        isRecording = false
        engineRunning = false
        NativeAudioBridge.setVsPlayback(false)
        NativeAudioBridge.stopRecording()
        NativeAudioBridge.stopEngine()
        context.stopService(Intent(context, AudioEngineService::class.java))
        (context as? Activity)?.finishAndRemoveTask()
    }

    DisposableEffect(Unit) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                val hasUsb = addedDevices.any {
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (hasUsb && !isRecording) {
                    reconfigureAudioEngine(newInEnabled = true, newInMode = 0, newOutEnabled = true, newOutMode = 0)
                    Toast.makeText(context, "Interface USB detectada!", Toast.LENGTH_SHORT).show()
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                val hadUsb = removedDevices.any {
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (hadUsb && !isRecording) {
                    reconfigureAudioEngine()
                    Toast.makeText(context, "Interface USB desconectada", Toast.LENGTH_SHORT).show()
                }
            }
        }
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose {
            audioManager.unregisterAudioDeviceCallback(callback)
        }
    }

    val vsPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            vsLoading = true
            vsTrackName = "Carregando faixa..."
            scope.launch {
                val decoded = decodeAudioToStereoPcmFast(context, uri)
                if (decoded != null) {
                    val (pcm, sampleRate, displayName) = decoded
                    NativeAudioBridge.loadVsTrack(pcm, sampleRate)
                    val dur = NativeAudioBridge.getVsDurationSec()
                    vsDurSec = dur
                    vsPosSec = 0f
                    vsLoopEnabled = false
                    vsLoopStartSec = 0f
                    vsLoopEndSec = dur
                    nudgeOffsetMs = 0
                    vsMarkers = listOf(VsCueMarker("start", "Início", 0f))
                    vsTrackName = displayName
                    Toast.makeText(context, "VS carregado (${formatTimeSec(dur)})", Toast.LENGTH_SHORT).show()
                } else {
                    vsTrackName = "Não foi possível abrir este arquivo"
                    Toast.makeText(context, "Formato não suportado ou arquivo vazio", Toast.LENGTH_SHORT).show()
                }
                vsLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        recordingsList = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        reconfigureAudioEngine()
    }

    LaunchedEffect(engineRunning) {
        while (engineRunning) {
            currentChapter = NativeAudioBridge.getCurrentChapter()
            currentBeatDisplay = NativeAudioBridge.getCurrentBeat()
            if (vsDurSec > 0f) {
                vsPosSec = NativeAudioBridge.getVsPositionSec()
                vsPlaying = NativeAudioBridge.isVsPlaying()
            }
            if (tunerMode > 0) {
                detectedHz = NativeAudioBridge.getDetectedPitchHz()
            }
            if (isRecording && recordingStartMs > 0L) {
                recordingElapsedSec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt()
            }
            val player = previewPlayer
            if (player != null && playingFileName != null) {
                try {
                    if (player.isPlaying) {
                        previewPosMs = player.currentPosition
                        previewDurMs = player.duration
                    }
                } catch (_: Exception) {
                }
            }
            delay(80)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // --- 1. TOPO: PERFIS DE BANDA ESTILO REDE SOCIAL + BOTÕES ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentBand.name,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (engineRunning) "● Motor 48kHz Ativo" else "○ Motor Parado",
                            fontSize = 11.sp,
                            color = if (engineRunning) Color(0xFF00E676) else Color(0xFFFF5252),
                            maxLines = 1
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = { stageCompactMode = !stageCompactMode },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            CompactPillText(if (stageCompactMode) "Estúdio" else "Palco", 12, bold = true)
                        }
                        Button(
                            onClick = { shutdownAppCompletely() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFF5252),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            CompactPillText("Sair", 12, bold = true, color = Color.White)
                        }
                    }
                }

                // Carrossel de Perfis de Banda
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    bands.forEach { band ->
                        val isSelected = band.id == selectedBandId
                        val bmp = remember(band.imagePath) { loadScaledBitmap(band.imagePath, 160) }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(68.dp)
                                .clickable {
                                    persistCurrentBandPreset()
                                    selectedBandId = band.id
                                    bpm = band.defaultBpm
                                    nudgeOffsetMs = 0
                                    applyPresetToEngine(band.preset)
                                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF21262D))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) Color(0xFF00E5FF) else Color(0xFF30363D),
                                        shape = CircleShape
                                    )
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = band.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = band.name.take(2).uppercase(),
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) Color(0xFF00E5FF) else Color.LightGray,
                                        fontSize = 16.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = band.name,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) Color(0xFF00E5FF) else Color.LightGray,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(68.dp)
                            .clickable { showBandEditor = true }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF21262D))
                                .border(1.dp, Color(0xFF484F58), CircleShape)
                        ) {
                            Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Editar",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            maxLines = 1
                        )
                    }
                }

                // No Modo Palco, oculta seletores de hardware para deixar o painel limpo e direto
                if (!stageCompactMode) {
                    HorizontalDivider(color = Color(0xFF21262D))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("ENTRADA (IN)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                                Text(activeInputLabel, fontSize = 11.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(
                                checked = inputEnabled,
                                onCheckedChange = { reconfigureAudioEngine(newInEnabled = it) }
                            )
                        }
                        if (inputEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                FilterChip(
                                    selected = inputMode == 0,
                                    onClick = { reconfigureAudioEngine(newInEnabled = true, newInMode = 0) },
                                    label = { CompactPillText("USB Momix") }
                                )
                                FilterChip(
                                    selected = inputMode == 1,
                                    onClick = { reconfigureAudioEngine(newInEnabled = true, newInMode = 1) },
                                    label = { CompactPillText("Mic Celular") }
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("SAÍDA (OUT)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E676))
                                Text(activeOutputLabel, fontSize = 11.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(
                                checked = outputEnabled,
                                onCheckedChange = { reconfigureAudioEngine(newOutEnabled = it) }
                            )
                        }
                        if (outputEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(0 to "USB Momix", 1 to "Bluetooth", 2 to "Celular").forEach { (mode, lbl) ->
                                    FilterChip(
                                        selected = outputMode == mode,
                                        onClick = { reconfigureAudioEngine(newOutEnabled = true, newOutMode = mode) },
                                        label = { CompactPillText(lbl) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 2. MEDIDOR VU RÁPIDO (30 FPS) ---
        LiveInputVuCard(
            engineRunning = engineRunning,
            inputEnabled = inputEnabled,
            outputLimiterDb = outputLimiterDb
        )

        // --- 3. MODO PALCO vs MODO ESTÚDIO ---
        if (stageCompactMode) {
            StageCompactPanel(
                bpm = bpm,
                onBpmChange = { newBpm ->
                    bpm = newBpm.coerceIn(40f, 260f)
                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                },
                onTapTempo = { handleTapTempo() },
                metroActive = metroActive,
                onToggleMetro = {
                    metroActive = !metroActive
                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                },
                beatsPerBar = beatsPerBar,
                currentBeat = currentBeatDisplay,
                nudgeOffsetMs = nudgeOffsetMs,
                onNudgeMs = { delta ->
                    nudgeOffsetMs += delta
                    NativeAudioBridge.nudgeClickPhaseMs(delta.toFloat())
                },
                onResetPhase = {
                    nudgeOffsetMs = 0
                    NativeAudioBridge.resetClickPhase()
                },
                vsTrackName = vsTrackName,
                vsPlaying = vsPlaying,
                countingIn = countingIn,
                vsPosSec = vsPosSec,
                vsDurSec = vsDurSec,
                onToggleVsPlay = { toggleVsPlaybackWithOptionalCountIn() },
                isRecording = isRecording,
                currentChapter = currentChapter,
                elapsedSec = recordingElapsedSec,
                onToggleRec = {
                    if (!isRecording) {
                        if (!inputEnabled) reconfigureAudioEngine(newInEnabled = true)
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                        val safeBand = currentBand.name.replace(Regex("[^A-Za-z0-9]"), "_")
                        val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                        if (NativeAudioBridge.startRecording(dir, "${safeBand}_$stamp", chapterMins)) {
                            isRecording = true
                            recordingStartMs = System.currentTimeMillis()
                            recordingElapsedSec = 0
                        }
                    } else {
                        NativeAudioBridge.stopRecording()
                        isRecording = false
                        recordingsList = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                    }
                },
                onSplitChapter = { NativeAudioBridge.splitNewChapter() }
            )
        } else {
            // --- 4. BARRA DE ABAS ---
            TabRow(selectedTabIndex = selectedTab) {
                listOf("VS & Click", "Mixer", "Afinador", "Gravar").forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { CompactPillText(title, 12, bold = selectedTab == index) }
                    )
                }
            }

            // --- 5. CONTEÚDO DAS ABAS ---
            when (selectedTab) {
                // ==================== ABA 0: METRÔNOMO COMPLETO & VS ====================
                0 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("METRÔNOMO & COMPASSO", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { handleTapTempo() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    CompactPillText("TAP TEMPO", 12, bold = true)
                                }
                                Button(
                                    onClick = {
                                        metroActive = !metroActive
                                        NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (metroActive) Color(0xFFFF5252) else Color(0xFF00E5FF),
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.weight(1.3f)
                                ) {
                                    CompactPillText(if (metroActive) "PARAR CLICK" else "INICIAR CLICK", 12, bold = true, color = Color.Black)
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                for (b in 1..beatsPerBar) {
                                    val lit = metroActive && currentBeatDisplay == b
                                    val ledColor = when {
                                        !lit -> Color(0xFF21262D)
                                        b == 1 && accentFirstBeat -> Color(0xFFFF5252)
                                        else -> Color(0xFF00E5FF)
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(ledColor)
                                    ) {
                                        Text(
                                            text = "$b",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (lit) Color.Black else Color.Gray
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "${"%.1f".format(bpm)} BPM",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        bpm = (bpm - 1f).coerceIn(40f, 260f)
                                        NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { CompactPillText("-1", 12, bold = true) }

                                OutlinedButton(
                                    onClick = {
                                        bpm = (((bpm - 0.1f) * 10f).roundToInt() / 10f).coerceIn(40f, 260f)
                                        NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { CompactPillText("-0.1", 12) }

                                OutlinedButton(
                                    onClick = {
                                        bpm = (((bpm + 0.1f) * 10f).roundToInt() / 10f).coerceIn(40f, 260f)
                                        NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { CompactPillText("+0.1", 12) }

                                OutlinedButton(
                                    onClick = {
                                        bpm = (bpm + 1f).coerceIn(40f, 260f)
                                        NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { CompactPillText("+1", 12, bold = true) }
                            }

                            Text("Fórmula de Compasso:", fontSize = 12.sp, color = Color.LightGray)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(2 to "2/4", 3 to "3/4", 4 to "4/4", 5 to "5/4", 6 to "6/8", 7 to "7/8").forEach { (beats, label) ->
                                    FilterChip(
                                        selected = beatsPerBar == beats,
                                        onClick = {
                                            beatsPerBar = beats
                                            NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                        },
                                        label = { CompactPillText(label) }
                                    )
                                }
                            }

                            Text("Figura Rítmica / Subdivisão:", fontSize = 12.sp, color = Color.LightGray)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    1 to "Semínima (1/4)",
                                    2 to "Colcheia (1/8)",
                                    3 to "Tercina",
                                    4 to "Semicolcheia (1/16)",
                                    5 to "Contratempo"
                                ).forEach { (sub, lbl) ->
                                    FilterChip(
                                        selected = subdivision == sub,
                                        onClick = {
                                            subdivision = sub
                                            NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                        },
                                        label = { CompactPillText(lbl) }
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Acentuar Tempo 1", fontSize = 12.sp, color = Color.White)
                                    Text(
                                        text = if (accentFirstBeat) "Tempo 1 mais agudo (marca o compasso)" else "Todas as batidas iguais (sem acento)",
                                        fontSize = 10.sp,
                                        color = Color.Gray
                                    )
                                }
                                Switch(
                                    checked = accentFirstBeat,
                                    onCheckedChange = {
                                        accentFirstBeat = it
                                        NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                    }
                                )
                            }

                            Text("Volume do Click: ${(clickVolume * 100).roundToInt()}%", fontSize = 12.sp, color = Color.LightGray)
                            Slider(
                                value = clickVolume,
                                onValueChange = {
                                    clickVolume = it
                                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, accentFirstBeat, clickVolume)
                                },
                                valueRange = 0f..1.4f
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        nudgeOffsetMs -= 10
                                        NativeAudioBridge.nudgeClickPhaseMs(-10f)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { CompactPillText("-10ms", 11) }

                                Button(
                                    onClick = {
                                        nudgeOffsetMs = 0
                                        NativeAudioBridge.resetClickPhase()
                                    },
                                    modifier = Modifier.weight(1.3f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { CompactPillText("Tempo 1 (${nudgeOffsetMs}ms)", 11, bold = true) }

                                OutlinedButton(
                                    onClick = {
                                        nudgeOffsetMs += 10
                                        NativeAudioBridge.nudgeClickPhaseMs(10f)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { CompactPillText("+10ms", 11) }
                            }

                            Text("Saída do Click:", fontSize = 12.sp, color = Color.LightGray)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1 to "Só L (Fone)", 2 to "Só R", 3 to "L+R", 0 to "Mudo").forEach { (r, lbl) ->
                                    FilterChip(
                                        selected = clickRoute == r,
                                        onClick = {
                                            clickRoute = r
                                            NativeAudioBridge.setClickRoute(r)
                                        },
                                        label = { CompactPillText(lbl) }
                                    )
                                }
                            }
                        }
                    }

                    // --- CARD PLAYER DE VS (LAYOUT CORRIGIDO EM PÉ E DEITADO) ---
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("PLAYER DE VS (48kHz)", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                                Button(
                                    onClick = { vsPickerLauncher.launch("audio/*") },
                                    enabled = !vsLoading
                                ) {
                                    CompactPillText(if (vsLoading) "Carregando..." else "Carregar VS", 12, bold = true)
                                }
                            }

                            Text(vsTrackName, fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)

                            if (vsDurSec > 0f) {
                                Slider(
                                    value = vsPosSec.coerceIn(0f, vsDurSec),
                                    onValueChange = {
                                        vsPosSec = it
                                        NativeAudioBridge.seekVsSeconds(it)
                                    },
                                    valueRange = 0f..vsDurSec
                                )
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(formatTimeSec(vsPosSec), fontSize = 11.sp, color = Color.Gray)
                                    Text(formatTimeSec(vsDurSec), fontSize = 11.sp, color = Color.Gray)
                                }

                                // Botão PLAY VS em largura total para não esmagar Stop e + Marca
                                Button(
                                    onClick = { toggleVsPlaybackWithOptionalCountIn() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = when {
                                            countingIn -> Color(0xFF00E5FF)
                                            vsPlaying -> Color(0xFFFFD740)
                                            else -> Color(0xFF00E676)
                                        },
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                ) {
                                    CompactPillText(
                                        text = when {
                                            countingIn -> "CONTANDO 1..$beatsPerBar"
                                            vsPlaying -> "PAUSAR VS"
                                            else -> "PLAY VS"
                                        },
                                        fontSizeSp = 13,
                                        bold = true,
                                        color = Color.Black
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            countInJob?.cancel()
                                            countingIn = false
                                            NativeAudioBridge.setVsPlayback(false)
                                            NativeAudioBridge.seekVsSeconds(0f)
                                            vsPlaying = false
                                            vsPosSec = 0f
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { CompactPillText("Stop (Início)", 12) }

                                    OutlinedButton(
                                        onClick = {
                                            val idx = vsMarkers.size + 1
                                            vsMarkers = vsMarkers + VsCueMarker(
                                                id = "m_$idx",
                                                label = "Parte $idx (${formatTimeSec(vsPosSec)})",
                                                timeSec = vsPosSec
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { CompactPillText("+ Marcar Ponto", 12) }
                                }

                                if (vsMarkers.isNotEmpty()) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        vsMarkers.forEach { marker ->
                                            AssistChip(
                                                onClick = {
                                                    NativeAudioBridge.seekVsSeconds(marker.timeSec)
                                                    vsPosSec = marker.timeSec
                                                },
                                                label = { CompactPillText(marker.label) }
                                            )
                                        }
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            vsLoopStartSec = vsPosSec
                                            if (vsLoopEndSec <= vsLoopStartSec) vsLoopEndSec = vsDurSec
                                            if (vsLoopEnabled) NativeAudioBridge.setVsLoop(true, vsLoopStartSec, vsLoopEndSec)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp)
                                    ) { CompactPillText("Ponto A (${formatTimeSec(vsLoopStartSec)})", 11) }

                                    OutlinedButton(
                                        onClick = {
                                            vsLoopEndSec = vsPosSec.coerceAtLeast(vsLoopStartSec + 1f)
                                            if (vsLoopEnabled) NativeAudioBridge.setVsLoop(true, vsLoopStartSec, vsLoopEndSec)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp)
                                    ) { CompactPillText("Ponto B (${formatTimeSec(vsLoopEndSec)})", 11) }

                                    FilterChip(
                                        selected = vsLoopEnabled,
                                        onClick = {
                                            vsLoopEnabled = !vsLoopEnabled
                                            NativeAudioBridge.setVsLoop(vsLoopEnabled, vsLoopStartSec, vsLoopEndSec)
                                        },
                                        label = { CompactPillText("Loop A-B") }
                                    )
                                }

                                Text("Volume VS: ${(vsVolume * 100).roundToInt()}%", fontSize = 12.sp, color = Color.LightGray)
                                Slider(
                                    value = vsVolume,
                                    onValueChange = {
                                        vsVolume = it
                                        NativeAudioBridge.setVsVolume(it)
                                    },
                                    valueRange = 0f..1.4f
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Velocidade Ensaio: ${(vsSpeed * 100).roundToInt()}%", fontSize = 12.sp, color = Color.LightGray)
                                    TextButton(onClick = {
                                        vsSpeed = 1.0f
                                        NativeAudioBridge.setVsSpeed(1.0f)
                                    }) { CompactPillText("Normal (100%)", 11) }
                                }
                                Slider(
                                    value = vsSpeed,
                                    onValueChange = {
                                        vsSpeed = it
                                        NativeAudioBridge.setVsSpeed(it)
                                    },
                                    valueRange = 0.75f..1.25f
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pré-Count (1 compasso antes do VS)", fontSize = 12.sp, color = Color.White)
                                    Text("Conta $beatsPerBar batidas no fone antes de soltar o VS", fontSize = 10.sp, color = Color.Gray)
                                }
                                Switch(checked = countInEnabled, onCheckedChange = { countInEnabled = it })
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Correção de Batida (PLL)", fontSize = 12.sp, color = Color.White)
                                    Text("Sincroniza o click pelo grave do VS", fontSize = 10.sp, color = Color.Gray)
                                }
                                Switch(
                                    checked = vsBeatSync,
                                    onCheckedChange = {
                                        vsBeatSync = it
                                        NativeAudioBridge.setVsBeatSync(it)
                                    }
                                )
                            }

                            Text("Saída do VS:", fontSize = 12.sp, color = Color.LightGray)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(2 to "Só R (Mesa)", 1 to "Só L", 3 to "L+R", 0 to "Mudo").forEach { (r, lbl) ->
                                    FilterChip(
                                        selected = vsRoute == r,
                                        onClick = {
                                            vsRoute = r
                                            NativeAudioBridge.setVsRoute(r)
                                        },
                                        label = { CompactPillText(lbl) }
                                    )
                                }
                            }
                        }
                    }
                }

                // ==================== ABA 1: MIXER & CHANNEL STRIP ====================
                1 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("PRÉ, GATE & PROTEÇÃO NO FONE", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                            Button(
                                onClick = {
                                    persistCurrentBandPreset()
                                    Toast.makeText(context, "Configuração salva para ${currentBand.name}", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                CompactPillText("Salvar Preset na Banda (${currentBand.name})", 12, bold = true)
                            }

                            Text("Ganho Entrada (Momix): ${"%.1f".format(inputGainDb)} dB", fontSize = 12.sp)
                            Slider(
                                value = inputGainDb,
                                onValueChange = {
                                    inputGainDb = it
                                    NativeAudioBridge.setInputTrimDb(it)
                                },
                                valueRange = -24f..24f
                            )

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = phaseInvert,
                                    onClick = {
                                        phaseInvert = !phaseInvert
                                        NativeAudioBridge.setPhaseInvert(phaseInvert)
                                    },
                                    label = { CompactPillText("Inverter Fase Ø") }
                                )
                                FilterChip(
                                    selected = monitorInput,
                                    onClick = {
                                        monitorInput = !monitorInput
                                        NativeAudioBridge.setMonitorInputMute(!monitorInput)
                                    },
                                    label = { CompactPillText("Ouvir Retorno Mic") }
                                )
                            }

                            Text("Noise Gate: ${gateThreshDb.roundToInt()} dB", fontSize = 12.sp)
                            Slider(
                                value = gateThreshDb,
                                onValueChange = {
                                    gateThreshDb = it
                                    NativeAudioBridge.setNoiseGate(it, 120f)
                                },
                                valueRange = -80f..-15f
                            )

                            Text("Filtro Corte Grave (HPF): ${hpfFreq.roundToInt()} Hz", fontSize = 12.sp)
                            Slider(
                                value = hpfFreq,
                                onValueChange = {
                                    hpfFreq = it
                                    NativeAudioBridge.setHpfFreq(it)
                                },
                                valueRange = 20f..250f
                            )

                            Text("Limiter Proteção Fone (Teto): ${"%.1f".format(outputLimiterDb)} dBFS", fontSize = 12.sp, color = Color(0xFFFFD740))
                            Slider(
                                value = outputLimiterDb,
                                onValueChange = {
                                    outputLimiterDb = it
                                    NativeAudioBridge.setOutputLimiterDb(it)
                                },
                                valueRange = -15f..-0.3f
                            )
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("EQUALIZADOR 5 BANDAS", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                            val bandLabels = listOf("80 Hz (Sub/Bumbo)", "250 Hz (Corpo)", "1 kHz (Médio)", "3.5 kHz (Ataque)", "10 kHz (Brilho)")
                            val bandFreqs = listOf(80f, 250f, 1000f, 3500f, 10000f)
                            bandLabels.forEachIndexed { idx, label ->
                                Text("$label: ${"%.1f".format(eqGains[idx])} dB", fontSize = 11.sp)
                                Slider(
                                    value = eqGains[idx],
                                    onValueChange = { newVal ->
                                        eqGains = eqGains.toMutableList().also { it[idx] = newVal }
                                        NativeAudioBridge.setEqBand(idx, bandFreqs[idx], 1.4f, newVal)
                                    },
                                    valueRange = -12f..12f
                                )
                            }
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("COMPRESSOR VCA", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                            Text("Threshold: ${compThreshDb.roundToInt()} dB", fontSize = 12.sp)
                            Slider(
                                value = compThreshDb,
                                onValueChange = {
                                    compThreshDb = it
                                    NativeAudioBridge.setCompressor(it, compRatio, compMakeupDb)
                                },
                                valueRange = -36f..0f
                            )
                            Text("Ratio: ${"%.1f".format(compRatio)}:1", fontSize = 12.sp)
                            Slider(
                                value = compRatio,
                                onValueChange = {
                                    compRatio = it
                                    NativeAudioBridge.setCompressor(compThreshDb, it, compMakeupDb)
                                },
                                valueRange = 1f..12f
                            )
                            Text("Makeup Gain: +${"%.1f".format(compMakeupDb)} dB", fontSize = 12.sp)
                            Slider(
                                value = compMakeupDb,
                                onValueChange = {
                                    compMakeupDb = it
                                    NativeAudioBridge.setCompressor(compThreshDb, compRatio, it)
                                },
                                valueRange = 0f..18f
                            )
                        }
                    }
                }

                // ==================== ABA 2: AFINADOR COMPLETO ====================
                2 -> TunerPanelComplete(
                    tunerMode = tunerMode,
                    detectedHz = detectedHz,
                    inputEnabled = inputEnabled,
                    onEnableInput = { reconfigureAudioEngine(newInEnabled = true) },
                    onSelectMode = { mode ->
                        if (mode > 0 && !inputEnabled) {
                            reconfigureAudioEngine(newInEnabled = true)
                        }
                        tunerMode = mode
                        NativeAudioBridge.setTunerMode(mode)
                    }
                )

                // ==================== ABA 3: GRAVAÇÃO INTERATIVA DE ESTÚDIO ====================
                3 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isRecording) 1.5.dp else 0.dp,
                                color = if (isRecording) Color(0xFFFF5252) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("ESTÚDIO REC • 48kHz / 24-BIT", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                                Surface(
                                    color = if (isRecording) Color(0x33FF5252) else Color(0xFF21262D),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = if (isRecording) "● NO AR" else "PRONTO",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isRecording) Color(0xFFFF5252) else Color.Gray,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            // Painel Digital Grande com Cronômetro, Tamanho em MB e Capítulo
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF0D1117))
                                    .padding(12.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = formatTimeSec(recordingElapsedSec.toFloat()),
                                            fontSize = 34.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isRecording) Color(0xFFFF5252) else Color.White
                                        )
                                        Column(horizontalAlignment = Alignment.End) {
                                            val estMb = (recordingElapsedSec * 288000.0) / (1024.0 * 1024.0)
                                            Text(
                                                text = "${"%.1f".format(estMb)} MB",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF00E5FF)
                                            )
                                            Text(
                                                text = "Capítulo $currentChapter • Estéreo",
                                                fontSize = 11.sp,
                                                color = Color.Gray
                                            )
                                        }
                                    }

                                    // Barra de progresso do capítulo atual
                                    val chapterTotalSec = chapterMins * 60f
                                    val chapterPosSec = (recordingElapsedSec % (chapterMins * 60)).toFloat()
                                    LinearProgressIndicator(
                                        progress = { if (isRecording) (chapterPosSec / chapterTotalSec).coerceIn(0f, 1f) else 0f },
                                        color = Color(0xFFFF5252),
                                        trackColor = Color(0xFF21262D),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                    )
                                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text("Fonte: $activeInputLabel", fontSize = 10.sp, color = Color.Gray)
                                        Text("Corte automático: ${chapterMins} min", fontSize = 10.sp, color = Color.Gray)
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Dividir a cada:", fontSize = 12.sp)
                                listOf(10, 15, 30).forEach { mins ->
                                    FilterChip(
                                        selected = chapterMins == mins,
                                        onClick = { chapterMins = mins },
                                        label = { CompactPillText("${mins}m") }
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        if (!isRecording) {
                                            if (!inputEnabled) reconfigureAudioEngine(newInEnabled = true)
                                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                                            val safeBand = currentBand.name.replace(Regex("[^A-Za-z0-9]"), "_")
                                            val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                                            if (NativeAudioBridge.startRecording(dir, "${safeBand}_$stamp", chapterMins)) {
                                                isRecording = true
                                                recordingStartMs = System.currentTimeMillis()
                                                recordingElapsedSec = 0
                                            }
                                        } else {
                                            NativeAudioBridge.stopRecording()
                                            isRecording = false
                                            recordingsList = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRecording) Color(0xFFFF5252) else Color(0xFF00E676),
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(48.dp)
                                ) {
                                    CompactPillText(
                                        text = if (isRecording) "PARAR GRAVAÇÃO" else "● INICIAR REC",
                                        fontSizeSp = 13,
                                        bold = true,
                                        color = Color.Black
                                    )
                                }
                                if (isRecording) {
                                    OutlinedButton(
                                        onClick = { NativeAudioBridge.splitNewChapter() },
                                        modifier = Modifier
                                            .weight(0.9f)
                                            .height(48.dp)
                                    ) {
                                        CompactPillText("Virar Faixa", 12, bold = true)
                                    }
                                }
                            }
                        }
                    }

                    Text("Takes Gravados (${recordingsList.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.LightGray)

                    if (recordingsList.isEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Nenhuma gravação salva ainda. Toque em Iniciar REC acima.",
                                fontSize = 12.sp,
                                color = Color.Gray,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        recordingsList.forEach { file ->
                            val isPlayingThis = (playingFileName == file.name)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val sizeMb = "%.1f".format(file.length() / (1024.0 * 1024.0))
                                            val approxSec = (file.length() / 288000f)
                                            Text("$sizeMb MB • ${formatTimeSec(approxSec)} • WAV 48kHz", fontSize = 11.sp, color = Color.Gray)
                                        }
                                        TextButton(onClick = { fileToDelete = file }) {
                                            CompactPillText("Excluir", 11, bold = true, color = Color(0xFFFF5252))
                                        }
                                    }

                                    // Barra de progresso interativa durante reprodução do take
                                    if (isPlayingThis && previewDurMs > 0) {
                                        Slider(
                                            value = previewPosMs.coerceIn(0, previewDurMs).toFloat(),
                                            onValueChange = { targetMs ->
                                                previewPosMs = targetMs.toInt()
                                                previewPlayer?.seekTo(targetMs.toInt())
                                            },
                                            valueRange = 0f..previewDurMs.toFloat()
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = {
                                                if (isPlayingThis) {
                                                    previewPlayer?.stop()
                                                    previewPlayer?.release()
                                                    previewPlayer = null
                                                    playingFileName = null
                                                } else {
                                                    previewPlayer?.release()
                                                    previewPlayer = MediaPlayer().apply {
                                                        setDataSource(file.absolutePath)
                                                        prepare()
                                                        start()
                                                        previewDurMs = duration
                                                        previewPosMs = 0
                                                        setOnCompletionListener { playingFileName = null }
                                                    }
                                                    playingFileName = file.name
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 4.dp)
                                        ) {
                                            CompactPillText(if (isPlayingThis) "Parar" else "Ouvir", 11, bold = true)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                fileToRename = file
                                                renameInputText = file.nameWithoutExtension
                                            },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 4.dp)
                                        ) {
                                            CompactPillText("Renomear", 11)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                                val share = Intent(Intent.ACTION_SEND).apply {
                                                    type = "audio/wav"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(share, "Enviar Take"))
                                            },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 4.dp)
                                        ) {
                                            CompactPillText("Enviar", 11)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // --- DIÁLOGO RENOMEAR GRAVAÇÃO ---
    val targetRenameFile = fileToRename
    if (targetRenameFile != null) {
        AlertDialog(
            onDismissRequest = { fileToRename = null },
            title = { Text("Renomear Gravação") },
            text = {
                OutlinedTextField(
                    value = renameInputText,
                    onValueChange = { renameInputText = it },
                    label = { Text("Nome do arquivo (sem .wav)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val sanitized = renameInputText.trim().replace(Regex("[^A-Za-z0-9_\\- ]"), "_")
                    if (sanitized.isNotBlank() && targetRenameFile.parentFile != null) {
                        val dest = File(targetRenameFile.parentFile, "$sanitized.wav")
                        if (targetRenameFile.renameTo(dest)) {
                            recordingsList = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                            Toast.makeText(context, "Take renomeado!", Toast.LENGTH_SHORT).show()
                        }
                    }
                    fileToRename = null
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { fileToRename = null }) { Text("Cancelar") }
            }
        )
    }

    // --- DIÁLOGO EXCLUIR GRAVAÇÃO ---
    val targetDeleteFile = fileToDelete
    if (targetDeleteFile != null) {
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            title = { Text("Excluir Gravação?") },
            text = { Text("Tem certeza que deseja apagar permanentemente '${targetDeleteFile.name}'?") },
            confirmButton = {
                Button(
                    onClick = {
                        if (playingFileName == targetDeleteFile.name) {
                            previewPlayer?.stop()
                            previewPlayer?.release()
                            previewPlayer = null
                            playingFileName = null
                        }
                        if (targetDeleteFile.delete()) {
                            recordingsList = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                            Toast.makeText(context, "Arquivo excluído", Toast.LENGTH_SHORT).show()
                        }
                        fileToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252), contentColor = Color.White)
                ) { Text("Excluir") }
            },
            dismissButton = {
                TextButton(onClick = { fileToDelete = null }) { Text("Cancelar") }
            }
        )
    }

    // --- DIÁLOGO PERFIS DE BANDA ---
    if (showBandEditor) {
        BandEditorDialog(
            bands = bands,
            onDismiss = { showBandEditor = false },
            onSaveBands = { updated ->
                bands = updated
                saveBandProfiles(context, updated)
                if (updated.none { it.id == selectedBandId }) {
                    selectedBandId = updated.first().id
                }
                showBandEditor = false
            }
        )
    }
}

@Composable
fun StageCompactPanel(
    bpm: Float,
    onBpmChange: (Float) -> Unit,
    onTapTempo: () -> Unit,
    metroActive: Boolean,
    onToggleMetro: () -> Unit,
    beatsPerBar: Int,
    currentBeat: Int,
    nudgeOffsetMs: Int,
    onNudgeMs: (Int) -> Unit,
    onResetPhase: () -> Unit,
    vsTrackName: String,
    vsPlaying: Boolean,
    countingIn: Boolean,
    vsPosSec: Float,
    vsDurSec: Float,
    onToggleVsPlay: () -> Unit,
    isRecording: Boolean,
    currentChapter: Int,
    elapsedSec: Int,
    onToggleRec: () -> Unit,
    onSplitChapter: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("MODO PALCO • CLICK", fontSize = 12.sp, color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = onTapTempo) { CompactPillText("TAP TEMPO", 12, bold = true) }
                }

                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    for (b in 1..beatsPerBar) {
                        val lit = metroActive && currentBeat == b
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (lit) (if (b == 1) Color(0xFFFF5252) else Color(0xFF00E5FF)) else Color(0xFF21262D))
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(onClick = { onBpmChange(bpm - 1f) }) { CompactPillText("-1", 16, bold = true) }
                    Text("${"%.1f".format(bpm)} BPM", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    OutlinedButton(onClick = { onBpmChange(bpm + 1f) }) { CompactPillText("+1", 16, bold = true) }
                }

                Button(
                    onClick = onToggleMetro,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (metroActive) Color(0xFFFF5252) else Color(0xFF00E5FF),
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    CompactPillText(if (metroActive) "PARAR METRÔNOMO" else "INICIAR METRÔNOMO", 15, bold = true, color = Color.Black)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onNudgeMs(-10) }, modifier = Modifier.weight(1f)) { CompactPillText("-10ms", 12) }
                    OutlinedButton(onClick = onResetPhase, modifier = Modifier.weight(1.3f)) {
                        CompactPillText("Tempo 1 (${nudgeOffsetMs}ms)", 12)
                    }
                    OutlinedButton(onClick = { onNudgeMs(10) }, modifier = Modifier.weight(1f)) { CompactPillText("+10ms", 12) }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("VS: $vsTrackName", fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (vsDurSec > 0f) {
                    Text("${formatTimeSec(vsPosSec)} / ${formatTimeSec(vsDurSec)}", fontSize = 12.sp, color = Color.Gray)
                }
                Button(
                    onClick = onToggleVsPlay,
                    enabled = vsDurSec > 0f,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            countingIn -> Color(0xFF00E5FF)
                            vsPlaying -> Color(0xFFFFD740)
                            else -> Color(0xFF00E676)
                        },
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    CompactPillText(
                        text = when {
                            countingIn -> "CONTANDO 1..$beatsPerBar"
                            vsPlaying -> "PAUSAR VS"
                            else -> "SOLTAR VS"
                        },
                        fontSizeSp = 15,
                        bold = true,
                        color = Color.Black
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onToggleRec,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) Color(0xFFFF5252) else Color(0xFF21262D),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    CompactPillText(
                        text = if (isRecording) "● REC ${formatTimeSec(elapsedSec.toFloat())} (Parte $currentChapter) - PARAR" else "● GRAVAR SHOW",
                        fontSizeSp = 13,
                        bold = true,
                        color = Color.White
                    )
                }
                if (isRecording) {
                    OutlinedButton(onClick = onSplitChapter, modifier = Modifier.fillMaxWidth()) {
                        CompactPillText("Virar Música (Novo Capítulo)", 12)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TunerPanelComplete(
    tunerMode: Int,
    detectedHz: Float,
    inputEnabled: Boolean,
    onEnableInput: () -> Unit,
    onSelectMode: (Int) -> Unit
) {
    val noteNames = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    var noteText = "--"
    var centsDiff = 0
    if (detectedHz > 25f) {
        val midi = 69.0 + 12.0 * (ln(detectedHz / 440.0) / ln(2.0))
        val roundedMidi = midi.roundToInt()
        centsDiff = ((midi - roundedMidi) * 100.0).roundToInt()
        val noteIdx = ((roundedMidi % 12) + 12) % 12
        val octave = (roundedMidi / 12) - 1
        noteText = "${noteNames[noteIdx]}$octave"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text("AFINADOR CROMÁTICO & BATERIA", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tunerMode == 0, onClick = { onSelectMode(0) }, label = { CompactPillText("Desligado") })
                FilterChip(selected = tunerMode == 1, onClick = { onSelectMode(1) }, label = { CompactPillText("Cordas") })
                FilterChip(selected = tunerMode == 2, onClick = { onSelectMode(2) }, label = { CompactPillText("Bateria (Hz)") })
            }

            if (!inputEnabled && tunerMode > 0) {
                Button(onClick = onEnableInput) {
                    CompactPillText("Ligar Entrada de Áudio", 12, bold = true)
                }
            }

            val isInTune = detectedHz > 25f && abs(centsDiff) <= 5
            Text(
                text = if (tunerMode == 2) "${"%.1f".format(detectedHz)} Hz" else noteText,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    tunerMode == 0 -> Color.Gray
                    isInTune -> Color(0xFF00E676)
                    else -> Color(0xFF00E5FF)
                }
            )

            if (tunerMode == 1) {
                val needleNorm = ((centsDiff.coerceIn(-50, 50) + 50) / 100f)
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { if (detectedHz > 25f) needleNorm else 0.5f },
                        color = if (isInTune) Color(0xFF00E676) else Color(0xFFFFD740),
                        trackColor = Color(0xFF21262D),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                    )
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("-50 (Bemol)", fontSize = 10.sp, color = Color.Gray)
                        Text("0 (Afinado)", fontSize = 10.sp, color = Color(0xFF00E676))
                        Text("+50 (Sustenido)", fontSize = 10.sp, color = Color.Gray)
                    }
                }
            }

            if (detectedHz > 25f) {
                Text(
                    text = if (tunerMode == 2) "Nota mais próxima: $noteText (${"%.1f".format(detectedHz)} Hz)"
                    else "${"%.1f".format(detectedHz)} Hz  •  ${if (centsDiff >= 0) "+$centsDiff" else "$centsDiff"} cents",
                    fontSize = 14.sp,
                    color = Color.LightGray
                )
            } else {
                Text(
                    text = when (tunerMode) {
                        1 -> "Toque uma corda limpa por vez"
                        2 -> "Dê uma baquetada seca no centro da pele"
                        else -> "Selecione Cordas ou Bateria acima para iniciar"
                    },
                    fontSize = 12.sp,
                    color = Color.Gray,
                    textAlign = TextAlign.Center
                )
            }

            HorizontalDivider(color = Color(0xFF21262D))

            if (tunerMode == 2) {
                Text("Referência de Frequências Fundamentais (Rock/Metal):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.LightGray)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Bumbo 22\": 55–65 Hz",
                        "Caixa 14\": 175–210 Hz",
                        "Tom 10\": 130–150 Hz",
                        "Tom 12\": 105–120 Hz",
                        "Surdo 16\": 65–80 Hz"
                    ).forEach { ref ->
                        AssistChip(onClick = {}, label = { CompactPillText(ref, 10) })
                    }
                }
            } else {
                Text("Afinação Padrão Guitarra / Baixo:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.LightGray)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("E2 (82.4Hz)", "A2 (110Hz)", "D3 (146.8Hz)", "G3 (196Hz)", "B3 (246.9Hz)", "E4 (329.6Hz)").forEach { n ->
                        AssistChip(onClick = {}, label = { CompactPillText(n, 10) })
                    }
                }
            }
        }
    }
}

@Composable
fun BandEditorDialog(
    bands: List<BandProfile>,
    onDismiss: () -> Unit,
    onSaveBands: (List<BandProfile>) -> Unit
) {
    val context = LocalContext.current
    var editableBands by remember { mutableStateOf(bands) }
    var newBandName by remember { mutableStateOf("") }
    var newBandBpm by remember { mutableStateOf("120") }
    var pickingForBandId by remember { mutableStateOf<String?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val targetId = pickingForBandId
        if (uri != null && targetId != null) {
            val savedPath = copyBandImageToInternalStorage(context, uri, targetId)
            if (savedPath != null) {
                editableBands = editableBands.map {
                    if (it.id == targetId) it.copy(imagePath = savedPath) else it
                }
            }
        }
        pickingForBandId = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Perfis de Bandas & Fotos") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                editableBands.forEachIndexed { idx, band ->
                    val bmp = remember(band.imagePath) { loadScaledBitmap(band.imagePath, 120) }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF21262D)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0D1117))
                                        .border(1.5.dp, Color(0xFF00E5FF), CircleShape)
                                        .clickable {
                                            pickingForBandId = band.id
                                            imagePickerLauncher.launch("image/*")
                                        }
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = band.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text("Foto", fontSize = 11.sp, color = Color(0xFF00E5FF))
                                    }
                                }

                                OutlinedTextField(
                                    value = band.name,
                                    onValueChange = { txt ->
                                        editableBands = editableBands.toMutableList().also {
                                            it[idx] = band.copy(name = txt)
                                        }
                                    },
                                    label = { Text("Nome da Banda") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        pickingForBandId = band.id
                                        imagePickerLauncher.launch("image/*")
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    CompactPillText("Escolher Foto", 11)
                                }

                                if (editableBands.size > 1) {
                                    TextButton(onClick = {
                                        editableBands = editableBands.filterNot { it.id == band.id }
                                    }) {
                                        CompactPillText("Remover", 11, color = Color(0xFFFF5252))
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Adicionar Nova Banda", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newBandName,
                        onValueChange = { newBandName = it },
                        label = { Text("Nome") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = newBandBpm,
                        onValueChange = { newBandBpm = it },
                        label = { Text("BPM") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }
                Button(
                    onClick = {
                        if (newBandName.isNotBlank()) {
                            val parsedBpm = newBandBpm.toFloatOrNull()?.coerceIn(40f, 260f) ?: 120f
                            val id = "band_${System.currentTimeMillis()}"
                            editableBands = editableBands + BandProfile(id, newBandName.trim(), parsedBpm)
                            newBandName = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CompactPillText("+ Criar Perfil de Banda", 12, bold = true)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaveBands(editableBands) }) {
                CompactPillText("Salvar Tudo", 12, bold = true)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { CompactPillText("Cancelar", 12) }
        }
    )
}

private fun loadBandProfiles(context: Context): List<BandProfile> {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    val rawJson = prefs.getString("bands_v2", null)
    if (rawJson != null) {
        try {
            val arr = JSONArray(rawJson)
            val list = mutableListOf<BandProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val pObj = obj.optJSONObject("preset")
                val eqArr = pObj?.optJSONArray("eqGains")
                val eqList = if (eqArr != null && eqArr.length() == 5) {
                    List(5) { idx -> eqArr.optDouble(idx, 0.0).toFloat() }
                } else {
                    listOf(0f, 0f, 0f, 0f, 0f)
                }
                val preset = BandDspPreset(
                    inputGainDb = pObj?.optDouble("inputGainDb", 0.0)?.toFloat() ?: 0f,
                    phaseInvert = pObj?.optBoolean("phaseInvert", false) ?: false,
                    gateThreshDb = pObj?.optDouble("gateThreshDb", -65.0)?.toFloat() ?: -65f,
                    hpfFreq = pObj?.optDouble("hpfFreq", 45.0)?.toFloat() ?: 45f,
                    eqGains = eqList,
                    compThreshDb = pObj?.optDouble("compThreshDb", -14.0)?.toFloat() ?: -14f,
                    compRatio = pObj?.optDouble("compRatio", 4.0)?.toFloat() ?: 4f,
                    compMakeupDb = pObj?.optDouble("compMakeupDb", 2.0)?.toFloat() ?: 2f
                )
                list.add(
                    BandProfile(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        defaultBpm = obj.optDouble("defaultBpm", 120.0).toFloat(),
                        imagePath = obj.optString("imagePath", ""),
                        preset = preset
                    )
                )
            }
            if (list.isNotEmpty()) return list
        } catch (_: Exception) {
        }
    }
    return listOf(
        BandProfile("pieta", "Pietà Noir", 112f),
        BandProfile("lunna", "Lunna Rock", 124f),
        BandProfile("blackburn", "Blackburn", 128f),
        BandProfile("trinca", "Trinca do Rock", 118f)
    )
}

private fun saveBandProfiles(context: Context, bands: List<BandProfile>) {
    val arr = JSONArray()
    bands.forEach { b ->
        val eqArr = JSONArray()
        b.preset.eqGains.forEach { eqArr.put(it.toDouble()) }
        val pObj = JSONObject().apply {
            put("inputGainDb", b.preset.inputGainDb.toDouble())
            put("phaseInvert", b.preset.phaseInvert)
            put("gateThreshDb", b.preset.gateThreshDb.toDouble())
            put("hpfFreq", b.preset.hpfFreq.toDouble())
            put("eqGains", eqArr)
            put("compThreshDb", b.preset.compThreshDb.toDouble())
            put("compRatio", b.preset.compRatio.toDouble())
            put("compMakeupDb", b.preset.compMakeupDb.toDouble())
        }
        val obj = JSONObject().apply {
            put("id", b.id)
            put("name", b.name)
            put("defaultBpm", b.defaultBpm.toDouble())
            put("imagePath", b.imagePath)
            put("preset", pObj)
        }
        arr.put(obj)
    }
    context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
        .edit()
        .putString("bands_v2", arr.toString())
        .apply()
}

private fun copyBandImageToInternalStorage(context: Context, uri: Uri, bandId: String): String? {
    return try {
        val dir = File(context.filesDir, "band_avatars")
        if (!dir.exists()) dir.mkdirs()
        val dest = File(dir, "${bandId}_${System.currentTimeMillis()}.jpg")
        val input = context.contentResolver.openInputStream(uri) ?: return null
        val original = BitmapFactory.decodeStream(input)
        input.close()
        if (original == null) return null

        val maxDim = 320
        val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
        val w = (original.width * scale).roundToInt().coerceAtLeast(1)
        val h = (original.height * scale).roundToInt().coerceAtLeast(1)
        val resized = Bitmap.createScaledBitmap(original, w, h, true)

        FileOutputStream(dest).use { out ->
            resized.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        dest.absolutePath
    } catch (_: Exception) {
        null
    }
}

private fun loadScaledBitmap(path: String, reqSize: Int): ImageBitmap? {
    if (path.isBlank()) return null
    val file = File(path)
    if (!file.exists()) return null
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var inSample = 1
        while (opts.outWidth / inSample > reqSize * 2 || opts.outHeight / inSample > reqSize * 2) {
            inSample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = inSample }
        BitmapFactory.decodeFile(path, decodeOpts)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

private fun formatTimeSec(sec: Float): String {
    val total = sec.roundToInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%02d:%02d".format(m, s)
}

private suspend fun decodeAudioToStereoPcmFast(
    context: Context,
    uri: Uri
): Triple<ShortArray, Int, String>? = withContext(Dispatchers.IO) {
    var displayName = "VS_Track"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIdx >= 0 && cursor.moveToFirst()) {
            displayName = cursor.getString(nameIdx)
        }
    }

    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) return@withContext null

        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcmBytesStream = ByteArrayOutputStream(1024 * 1024)
        val bufferInfo = MediaCodec.BufferInfo()
        var sawInputEOS = false
        var sawOutputEOS = false

        while (!sawOutputEOS) {
            if (!sawInputEOS) {
                val inIdx = codec.dequeueInputBuffer(10000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)!!
                    val sampleSize = extractor.readSampleData(inBuf, 0)
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        sawInputEOS = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10000)
            if (outIdx >= 0) {
                val outBuf = codec.getOutputBuffer(outIdx)!!
                if (bufferInfo.size > 0) {
                    outBuf.position(bufferInfo.offset)
                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                    val chunk = ByteArray(bufferInfo.size)
                    outBuf.get(chunk)
                    pcmBytesStream.write(chunk)
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    sawOutputEOS = true
                }
            }
        }

        codec.stop()
        codec.release()
        codec = null
        extractor.release()

        val rawBytes = pcmBytesStream.toByteArray()
        val totalShorts = rawBytes.size / 2
        if (totalShorts <= 0) return@withContext null

        val shortBuf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val rawShorts = ShortArray(totalShorts)
        shortBuf.get(rawShorts)

        val stereoShorts = when (channelCount) {
            1 -> {
                val out = ShortArray(totalShorts * 2)
                for (i in 0 until totalShorts) {
                    val s = rawShorts[i]
                    out[i * 2] = s
                    out[i * 2 + 1] = s
                }
                out
            }
            2 -> rawShorts
            else -> {
                val frames = totalShorts / channelCount
                val out = ShortArray(frames * 2)
                for (f in 0 until frames) {
                    out[f * 2] = rawShorts[f * channelCount]
                    out[f * 2 + 1] = rawShorts[f * channelCount + 1]
                }
                out
            }
        }

        Triple(stereoShorts, sampleRate, displayName)
    } catch (_: Exception) {
        try { codec?.stop(); codec?.release() } catch (_: Exception) {}
        extractor.release()
        null
    }
}
