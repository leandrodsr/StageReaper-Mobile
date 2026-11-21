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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import java.io.File
import java.io.FileOutputStream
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StageReaperApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bands by remember { mutableStateOf(loadBandProfiles(context)) }
    var selectedBandId by remember { mutableStateOf(bands.firstOrNull()?.id ?: "pieta") }
    val currentBand = bands.find { it.id == selectedBandId } ?: bands.first()

    var stageCompactMode by remember { mutableStateOf(false) }

    var engineRunning by remember { mutableStateOf(false) }
    var outputMode by remember { mutableIntStateOf(0) }
    var activeOutputLabel by remember { mutableStateOf("USB (Padrão)") }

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

    var clickRoute by remember { mutableIntStateOf(1) }
    var vsRoute by remember { mutableIntStateOf(2) }
    var metroActive by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(currentBand.defaultBpm) }
    var beatsPerBar by remember { mutableIntStateOf(4) }
    var subdivision by remember { mutableIntStateOf(1) }
    var clickVolume by remember { mutableFloatStateOf(0.80f) }
    var nudgeOffsetMs by remember { mutableIntStateOf(0) }
    val tapTimestamps = remember { mutableStateListOf<Long>() }

    var vsTrackName by remember { mutableStateOf("Nenhuma faixa carregada") }
    var vsLoading by remember { mutableStateOf(false) }
    var vsPlaying by remember { mutableStateOf(false) }
    var vsPosSec by remember { mutableFloatStateOf(0f) }
    var vsDurSec by remember { mutableFloatStateOf(0f) }
    var vsVolume by remember { mutableFloatStateOf(0.85f) }
    var vsSpeed by remember { mutableFloatStateOf(1.0f) }
    var vsBeatSync by remember { mutableStateOf(false) }
    var countInEnabled by remember { mutableStateOf(false) }
    var countingIn by remember { mutableStateOf(false) }
    var countInJob by remember { mutableStateOf<Job?>(null) }
    var vsMarkers by remember { mutableStateOf<List<VsCueMarker>>(emptyList()) }

    var tunerMode by remember { mutableIntStateOf(0) }
    var detectedHz by remember { mutableFloatStateOf(0f) }

    var isRecording by remember { mutableStateOf(false) }
    var chapterMins by remember { mutableIntStateOf(15) }
    var currentChapter by remember { mutableIntStateOf(1) }
    var inputPeakDb by remember { mutableFloatStateOf(-96f) }
    var gainReductionDb by remember { mutableFloatStateOf(0f) }
    var clipHoldFrames by remember { mutableIntStateOf(0) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showBandEditor by remember { mutableStateOf(false) }
    var recordingsList by remember { mutableStateOf(listOf<File>()) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingFileName by remember { mutableStateOf<String?>(null) }
    var fileToRename by remember { mutableStateOf<File?>(null) }
    var renameInputText by remember { mutableStateOf("") }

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

    fun startOrSwitchAudioEngine(targetOutMode: Int) {
        outputMode = targetOutMode
        val usbIn = NativeAudioBridge.findUsbInputDevice(context)
        val outRoute = NativeAudioBridge.resolveOutputDevice(context, targetOutMode)
        activeOutputLabel = outRoute.label

        val ok = NativeAudioBridge.startEngine(usbIn, outRoute.deviceId, outRoute.isUsb)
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
            NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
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
                NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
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
            NativeAudioBridge.setMetronome(true, bpm, beatsPerBar, subdivision, clickVolume)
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

    // Auto-detecção ao plugar ou desplugar a Joyo Momix USB
    DisposableEffect(Unit) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                val hasUsb = addedDevices.any {
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (hasUsb && !isRecording) {
                    startOrSwitchAudioEngine(0)
                    Toast.makeText(context, "Interface USB detectada!", Toast.LENGTH_SHORT).show()
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                val hadUsb = removedDevices.any {
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (hadUsb && !isRecording) {
                    startOrSwitchAudioEngine(outputMode)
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
            vsTrackName = "Decodificando faixa..."
            scope.launch {
                val decoded = decodeAudioToStereoPcm(context, uri)
                if (decoded != null) {
                    val (pcm, sampleRate, displayName) = decoded
                    NativeAudioBridge.loadVsTrack(pcm, sampleRate)
                    val dur = NativeAudioBridge.getVsDurationSec()
                    vsDurSec = dur
                    vsPosSec = 0f
                    nudgeOffsetMs = 0
                    vsMarkers = listOf(VsCueMarker("start", "Início", 0f))
                    vsTrackName = displayName
                    Toast.makeText(context, "VS pronto (silêncio inicial cortado)", Toast.LENGTH_SHORT).show()
                } else {
                    vsTrackName = "Erro ao decodificar arquivo"
                }
                vsLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        recordingsList = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        startOrSwitchAudioEngine(0)
    }

    LaunchedEffect(engineRunning) {
        while (engineRunning) {
            val peak = NativeAudioBridge.getInputPeakDb()
            inputPeakDb = peak
            if (peak >= -1.0f) {
                clipHoldFrames = 30
            } else if (clipHoldFrames > 0) {
                clipHoldFrames--
            }
            gainReductionDb = NativeAudioBridge.getGainReductionDb()
            currentChapter = NativeAudioBridge.getCurrentChapter()
            vsPosSec = NativeAudioBridge.getVsPositionSec()
            vsPlaying = NativeAudioBridge.isVsPlaying()
            if (tunerMode > 0) {
                detectedHz = NativeAudioBridge.getDetectedPitchHz()
            }
            delay(50)
        }
    }

    val bandAvatarBitmap = remember(currentBand.imagePath) {
        loadScaledBitmap(currentBand.imagePath, 160)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        // --- CABEÇALHO ---
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF21262D))
                                .border(1.5.dp, Color(0xFF00E5FF), CircleShape)
                                .clickable { showBandEditor = true }
                        ) {
                            if (bandAvatarBitmap != null) {
                                Image(
                                    bitmap = bandAvatarBitmap,
                                    contentDescription = currentBand.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = currentBand.name.take(2).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF00E5FF),
                                    fontSize = 15.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Column {
                            Text(
                                text = currentBand.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (engineRunning) "● $activeOutputLabel" else "○ Motor Desligado",
                                fontSize = 11.sp,
                                color = if (engineRunning) Color(0xFF00E676) else Color(0xFFFF5252),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilledTonalButton(
                            onClick = { stageCompactMode = !stageCompactMode },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(if (stageCompactMode) "Estúdio" else "Palco", fontSize = 11.sp)
                        }
                        FilledTonalButton(
                            onClick = { showBandEditor = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Bandas", fontSize = 11.sp)
                        }
                        Button(
                            onClick = { shutdownAppCompletely() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFF5252),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Sair", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bands.forEach { band ->
                        FilterChip(
                            selected = band.id == selectedBandId,
                            onClick = {
                                persistCurrentBandPreset()
                                selectedBandId = band.id
                                bpm = band.defaultBpm
                                nudgeOffsetMs = 0
                                applyPresetToEngine(band.preset)
                                NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                            },
                            label = { Text(band.name, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Saída:", fontSize = 11.sp, color = Color.Gray)
                    listOf(0 to "USB Momix", 1 to "Bluetooth", 2 to "Celular").forEach { (mode, label) ->
                        FilterChip(
                            selected = outputMode == mode,
                            onClick = { startOrSwitchAudioEngine(mode) },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // --- MEDIDOR VU DE ENTRADA ---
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
                        text = "IN: ${inputPeakDb.roundToInt()} dBFS  |  Limiter: ${"%.1f".format(outputLimiterDb)} dB",
                        fontSize = 11.sp,
                        color = Color.LightGray
                    )
                    if (clipHoldFrames > 0) {
                        Text("CLIP!", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF5252))
                    } else {
                        Text("GR: -${gainReductionDb.roundToInt()} dB", fontSize = 11.sp, color = Color(0xFF00E5FF))
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                val normPeak = ((inputPeakDb + 60f) / 60f).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { normPeak },
                    color = when {
                        clipHoldFrames > 0 || inputPeakDb > -3f -> Color(0xFFFF5252)
                        inputPeakDb > -12f -> Color(0xFFFFD740)
                        else -> Color(0xFF00E676)
                    },
                    trackColor = Color(0xFF21262D),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (stageCompactMode) {
            StageCompactPanel(
                bpm = bpm,
                onBpmChange = { newBpm ->
                    bpm = newBpm.coerceIn(40f, 260f)
                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                },
                onTapTempo = { handleTapTempo() },
                metroActive = metroActive,
                onToggleMetro = {
                    metroActive = !metroActive
                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                },
                nudgeOffsetMs = nudgeOffsetMs,
                onNudgeMs = { delta ->
                    nudgeOffsetMs += delta
                    NativeAudioBridge.nudgeClickPhaseMs(delta.toFloat())
                },
                vsTrackName = vsTrackName,
                vsPlaying = vsPlaying,
                countingIn = countingIn,
                vsPosSec = vsPosSec,
                vsDurSec = vsDurSec,
                onToggleVsPlay = { toggleVsPlaybackWithOptionalCountIn() },
                isRecording = isRecording,
                currentChapter = currentChapter,
                onToggleRec = {
                    if (!isRecording) {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                        val safeBand = currentBand.name.replace(Regex("[^A-Za-z0-9]"), "_")
                        val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                        if (NativeAudioBridge.startRecording(dir, "${safeBand}_$stamp", chapterMins)) {
                            isRecording = true
                        }
                    } else {
                        NativeAudioBridge.stopRecording()
                        isRecording = false
                        recordingsList = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                    }
                },
                onSplitChapter = { NativeAudioBridge.splitNewChapter() }
            )
            return@Column
        }

        TabRow(selectedTabIndex = selectedTab) {
            listOf("VS & Click", "Mixer", "Afinador", "Gravar").forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title, fontSize = 12.sp, maxLines = 1) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab) {
                0 -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("METRÔNOMO & SINCRONIA", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = { handleTapTempo() },
                                        contentPadding = PaddingValues(horizontal = 10.dp)
                                    ) {
                                        Text("TAP", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            metroActive = !metroActive
                                            NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (metroActive) Color(0xFFFF5252) else Color(0xFF00E5FF),
                                            contentColor = Color.Black
                                        )
                                    ) {
                                        Text(if (metroActive) "PARAR" else "CLICK", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(onClick = {
                                    bpm = (bpm - 1f).coerceIn(40f, 260f)
                                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                                }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("-1") }

                                OutlinedButton(onClick = {
                                    bpm = ((bpm - 0.1f) * 10f).roundToInt() / 10f
                                    bpm = bpm.coerceIn(40f, 260f)
                                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                                }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("-0.1") }

                                Text(
                                    text = "${"%.1f".format(bpm)} BPM",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )

                                OutlinedButton(onClick = {
                                    bpm = ((bpm + 0.1f) * 10f).roundToInt() / 10f
                                    bpm = bpm.coerceIn(40f, 260f)
                                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                                }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("+0.1") }

                                OutlinedButton(onClick = {
                                    bpm = (bpm + 1f).coerceIn(40f, 260f)
                                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                                }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("+1") }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Subdivisão:", fontSize = 12.sp, color = Color.LightGray)
                                listOf(1 to "1/4", 2 to "1/8", 3 to "Tercina", 4 to "1/16").forEach { (sub, lbl) ->
                                    FilterChip(
                                        selected = subdivision == sub,
                                        onClick = {
                                            subdivision = sub
                                            NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                                        },
                                        label = { Text(lbl, fontSize = 11.sp) }
                                    )
                                }
                            }

                            Text("Volume do Click: ${(clickVolume * 100).roundToInt()}%", fontSize = 12.sp, color = Color.LightGray)
                            Slider(
                                value = clickVolume,
                                onValueChange = {
                                    clickVolume = it
                                    NativeAudioBridge.setMetronome(metroActive, bpm, beatsPerBar, subdivision, clickVolume)
                                },
                                valueRange = 0f..1.4f
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        nudgeOffsetMs -= 10
                                        NativeAudioBridge.nudgeClickPhaseMs(-10f)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { Text("⏪ -10ms", fontSize = 11.sp) }

                                Button(
                                    onClick = {
                                        nudgeOffsetMs = 0
                                        NativeAudioBridge.resetClickPhase()
                                    },
                                    modifier = Modifier.weight(1.2f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { Text("Tempo 1 (${nudgeOffsetMs}ms)", fontSize = 11.sp) }

                                OutlinedButton(
                                    onClick = {
                                        nudgeOffsetMs += 10
                                        NativeAudioBridge.nudgeClickPhaseMs(10f)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) { Text("+10ms ⏩", fontSize = 11.sp) }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Saída Click:", fontSize = 12.sp, color = Color.LightGray)
                                listOf(1 to "Só L (Fone)", 2 to "Só R", 3 to "L+R", 0 to "Mudo").forEach { (r, lbl) ->
                                    FilterChip(
                                        selected = clickRoute == r,
                                        onClick = {
                                            clickRoute = r
                                            NativeAudioBridge.setClickRoute(r)
                                        },
                                        label = { Text(lbl, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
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
                                    Text(if (vsLoading) "Carregando..." else "Abrir Faixa")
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
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(formatTimeSec(vsPosSec), fontSize = 11.sp, color = Color.Gray)
                                    Text(formatTimeSec(vsDurSec), fontSize = 11.sp, color = Color.Gray)
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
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
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = when {
                                                countingIn -> "CONTANDO 1..4"
                                                vsPlaying -> "PAUSAR VS"
                                                else -> "PLAY VS"
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            countInJob?.cancel()
                                            countingIn = false
                                            NativeAudioBridge.setVsPlayback(false)
                                            NativeAudioBridge.seekVsSeconds(0f)
                                            vsPlaying = false
                                            vsPosSec = 0f
                                        }
                                    ) {
                                        Text("Stop")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val idx = vsMarkers.size + 1
                                            vsMarkers = vsMarkers + VsCueMarker(
                                                id = "m_$idx",
                                                label = "Parte $idx (${formatTimeSec(vsPosSec)})",
                                                timeSec = vsPosSec
                                            )
                                        }
                                    ) {
                                        Text("+ Marcar")
                                    }
                                }

                                if (vsMarkers.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        vsMarkers.forEach { marker ->
                                            AssistChip(
                                                onClick = {
                                                    NativeAudioBridge.seekVsSeconds(marker.timeSec)
                                                    vsPosSec = marker.timeSec
                                                },
                                                label = { Text(marker.label, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Volume VS: ${(vsVolume * 100).roundToInt()}%", fontSize = 12.sp, color = Color.LightGray)
                                Slider(
                                    value = vsVolume,
                                    onValueChange = {
                                        vsVolume = it
                                        NativeAudioBridge.setVsVolume(it)
                                    },
                                    valueRange = 0f..1.4f
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pré-Count (1 compasso antes do VS)", fontSize = 12.sp, color = Color.White)
                                    Text("Toca 4 batidas no fone antes de soltar o VS", fontSize = 10.sp, color = Color.Gray)
                                }
                                Switch(
                                    checked = countInEnabled,
                                    onCheckedChange = { countInEnabled = it }
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Correção de Batida (PLL)", fontSize = 12.sp, color = Color.White)
                                    Text("Puxa o click pelo grave do VS (desligue se houver contratempo)", fontSize = 10.sp, color = Color.Gray)
                                }
                                Switch(
                                    checked = vsBeatSync,
                                    onCheckedChange = {
                                        vsBeatSync = it
                                        NativeAudioBridge.setVsBeatSync(it)
                                    }
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Saída VS:", fontSize = 12.sp, color = Color.LightGray)
                                listOf(2 to "Só R (Mesa)", 1 to "Só L", 3 to "L+R", 0 to "Mudo").forEach { (r, lbl) ->
                                    FilterChip(
                                        selected = vsRoute == r,
                                        onClick = {
                                            vsRoute = r
                                            NativeAudioBridge.setVsRoute(r)
                                        },
                                        label = { Text(lbl, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("PRÉ, GATE & PROTEÇÃO NO FONE", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                                Button(
                                    onClick = {
                                        persistCurrentBandPreset()
                                        Toast.makeText(context, "Preset salvo para ${currentBand.name}", Toast.LENGTH_SHORT).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Salvar na Banda", fontSize = 11.sp)
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Ganho Entrada (Momix): ${"%.1f".format(inputGainDb)} dB", fontSize = 12.sp)
                            Slider(
                                value = inputGainDb,
                                onValueChange = {
                                    inputGainDb = it
                                    NativeAudioBridge.setInputTrimDb(it)
                                },
                                valueRange = -24f..24f
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = phaseInvert,
                                    onClick = {
                                        phaseInvert = !phaseInvert
                                        NativeAudioBridge.setPhaseInvert(phaseInvert)
                                    },
                                    label = { Text("Inverter Fase Ø") }
                                )
                                FilterChip(
                                    selected = monitorInput,
                                    onClick = {
                                        monitorInput = !monitorInput
                                        NativeAudioBridge.setMonitorInputMute(!monitorInput)
                                    },
                                    label = { Text("Ouvir Retorno Mic") }
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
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
                        Column(modifier = Modifier.padding(12.dp)) {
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
                        Column(modifier = Modifier.padding(12.dp)) {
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

                2 -> TunerPanel(
                    tunerMode = tunerMode,
                    detectedHz = detectedHz,
                    onSelectMode = { mode ->
                        tunerMode = mode
                        NativeAudioBridge.setTunerMode(mode)
                    }
                )

                3 -> Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("GRAVAÇÃO WAV 48kHz / 24-BIT", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF), fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Dividir a cada:", fontSize = 12.sp)
                                listOf(10, 15, 30).forEach { mins ->
                                    FilterChip(
                                        selected = chapterMins == mins,
                                        onClick = { chapterMins = mins },
                                        label = { Text("${mins}m") }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        if (!isRecording) {
                                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                                            val safeBand = currentBand.name.replace(Regex("[^A-Za-z0-9]"), "_")
                                            val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                                            if (NativeAudioBridge.startRecording(dir, "${safeBand}_$stamp", chapterMins)) {
                                                isRecording = true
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
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isRecording) "PARAR (Parte $currentChapter)" else "INICIAR GRAVAÇÃO", fontWeight = FontWeight.Bold)
                                }
                                if (isRecording) {
                                    OutlinedButton(onClick = { NativeAudioBridge.splitNewChapter() }) {
                                        Text("Novo Capítulo")
                                    }
                                }
                            }
                        }
                    }

                    Text("Takes Gravados (${recordingsList.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.LightGray)

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(recordingsList, key = { it.absolutePath }) { file ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(file.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${file.length() / (1024 * 1024)} MB", fontSize = 11.sp, color = Color.Gray)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                if (playingFileName == file.name) {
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
                                                        setOnCompletionListener {
                                                            playingFileName = null
                                                        }
                                                    }
                                                    playingFileName = file.name
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text(if (playingFileName == file.name) "Stop" else "Ouvir", fontSize = 11.sp)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                fileToRename = file
                                                renameInputText = file.nameWithoutExtension
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text("Renomear", fontSize = 11.sp)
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
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text("Enviar", fontSize = 11.sp)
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

    // Diálogo para Renomear Gravação WAV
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
                            Toast.makeText(context, "Arquivo renomeado!", Toast.LENGTH_SHORT).show()
                        }
                    }
                    fileToRename = null
                }) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { fileToRename = null }) { Text("Cancelar") }
            }
        )
    }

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
    nudgeOffsetMs: Int,
    onNudgeMs: (Int) -> Unit,
    vsTrackName: String,
    vsPlaying: Boolean,
    countingIn: Boolean,
    vsPosSec: Float,
    vsDurSec: Float,
    onToggleVsPlay: () -> Unit,
    isRecording: Boolean,
    currentChapter: Int,
    onToggleRec: () -> Unit,
    onSplitChapter: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("CLICK AO VIVO", fontSize = 12.sp, color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = onTapTempo) { Text("TAP TEMPO", fontWeight = FontWeight.Bold) }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(onClick = { onBpmChange(bpm - 1f) }) { Text("-1", fontSize = 18.sp) }
                    Text("${"%.1f".format(bpm)} BPM", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    OutlinedButton(onClick = { onBpmChange(bpm + 1f) }) { Text("+1", fontSize = 18.sp) }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onToggleMetro,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (metroActive) Color(0xFFFF5252) else Color(0xFF00E5FF),
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    Text(if (metroActive) "PARAR METRÔNOMO" else "INICIAR METRÔNOMO", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onNudgeMs(-10) }, modifier = Modifier.weight(1f)) { Text("⏪ -10ms") }
                    OutlinedButton(onClick = { NativeAudioBridge.resetClickPhase() }, modifier = Modifier.weight(1.2f)) {
                        Text("Tempo 1 (${nudgeOffsetMs}ms)")
                    }
                    OutlinedButton(onClick = { onNudgeMs(10) }, modifier = Modifier.weight(1f)) { Text("+10ms ⏩") }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("VS: $vsTrackName", fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (vsDurSec > 0f) {
                    Text("${formatTimeSec(vsPosSec)} / ${formatTimeSec(vsDurSec)}", fontSize = 12.sp, color = Color.Gray)
                }
                Spacer(modifier = Modifier.height(8.dp))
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
                        .height(54.dp)
                ) {
                    Text(
                        text = when {
                            countingIn -> "CONTANDO 1..4"
                            vsPlaying -> "PAUSAR VS"
                            else -> "SOLTAR VS"
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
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
                    Text(if (isRecording) "● GRAVANDO (Parte $currentChapter) - PARAR" else "● GRAVAR SHOW", fontWeight = FontWeight.Bold)
                }
                if (isRecording) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(onClick = onSplitChapter, modifier = Modifier.fillMaxWidth()) {
                        Text("Virar Música (Novo Capítulo)")
                    }
                }
            }
        }
    }
}

@Composable
fun TunerPanel(
    tunerMode: Int,
    detectedHz: Float,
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
            modifier = Modifier.padding(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tunerMode == 0, onClick = { onSelectMode(0) }, label = { Text("Desligado") })
                FilterChip(selected = tunerMode == 1, onClick = { onSelectMode(1) }, label = { Text("Cordas") })
                FilterChip(selected = tunerMode == 2, onClick = { onSelectMode(2) }, label = { Text("Bateria (Hz)") })
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = if (tunerMode == 2) "${"%.1f".format(detectedHz)} Hz" else noteText,
                fontSize = 46.sp,
                fontWeight = FontWeight.Bold,
                color = if (detectedHz > 25f && abs(centsDiff) <= 5) Color(0xFF00E676) else Color(0xFF00E5FF)
            )
            if (detectedHz > 25f) {
                Text(
                    text = "${"%.1f".format(detectedHz)} Hz  (${if (centsDiff >= 0) "+$centsDiff" else "$centsDiff"} cents)",
                    fontSize = 14.sp,
                    color = Color.LightGray
                )
            } else {
                Text(
                    text = if (tunerMode == 2) "Dê uma baquetada na pele para medir" else "Toque uma nota limpa",
                    fontSize = 13.sp,
                    color = Color.Gray
                )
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
        title = { Text("Gerenciar Bandas & Fotos") },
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
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0D1117))
                                        .border(1.dp, Color(0xFF00E5FF), CircleShape)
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
                                        Text("📷", fontSize = 18.sp)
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
                                    Text("📷 Foto da Galeria", fontSize = 11.sp)
                                }

                                if (editableBands.size > 1) {
                                    TextButton(onClick = {
                                        editableBands = editableBands.filterNot { it.id == band.id }
                                    }) {
                                        Text("Remover", color = Color(0xFFFF5252), fontSize = 11.sp)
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
                    Text("+ Incluir Banda")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaveBands(editableBands) }) {
                Text("Salvar Tudo")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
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

private suspend fun decodeAudioToStereoPcm(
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
        val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val outSamples = ArrayList<Short>(sampleRate * 2 * 60)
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
                    val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val temp = ShortArray(shortBuf.remaining())
                    shortBuf.get(temp)

                    if (channelCount == 1) {
                        for (s in temp) {
                            outSamples.add(s)
                            outSamples.add(s)
                        }
                    } else {
                        var i = 0
                        while (i + channelCount - 1 < temp.size) {
                            outSamples.add(temp[i])
                            outSamples.add(temp[i + 1])
                            i += channelCount
                        }
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    sawOutputEOS = true
                }
            }
        }

        codec.stop()
        codec.release()
        extractor.release()

        val result = ShortArray(outSamples.size)
        for (i in outSamples.indices) result[i] = outSamples[i]
        Triple(result, sampleRate, displayName)
    } catch (_: Exception) {
        extractor.release()
        null
    }
}
