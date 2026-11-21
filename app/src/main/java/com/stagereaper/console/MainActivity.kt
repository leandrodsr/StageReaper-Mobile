package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

data class SongItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val bpm: Int,
    val beatsPerBar: Int = 4,
    val keyTone: String,
    val lyrics: String
)

data class VsTrackItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val uriString: String,
    val detectedBpm: Int = 120
)

data class BandProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val songs: List<SongItem>,
    val vsTracks: List<VsTrackItem> = emptyList()
)

object StageStorage {
    private const val PREFS_NAME = "stagereaper_bands_v3"
    private const val KEY_DATA = "bands_json"
    private const val KEY_MARKERS = "recording_markers_json"

    fun loadBands(context: Context): List<BandProfile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_DATA, null)
        if (raw.isNullOrBlank()) return defaultBands()

        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<BandProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val songsArr = obj.optJSONArray("songs") ?: JSONArray()
                val songs = mutableListOf<SongItem>()
                for (j in 0 until songsArr.length()) {
                    val s = songsArr.getJSONObject(j)
                    songs.add(
                        SongItem(
                            id = s.optString("id", UUID.randomUUID().toString()),
                            title = s.optString("title", "Música"),
                            bpm = s.optInt("bpm", 120),
                            beatsPerBar = s.optInt("beatsPerBar", 4),
                            keyTone = s.optString("keyTone", "Em"),
                            lyrics = s.optString("lyrics", "")
                        )
                    )
                }

                val vsArr = obj.optJSONArray("vsTracks") ?: JSONArray()
                val vsList = mutableListOf<VsTrackItem>()
                for (k in 0 until vsArr.length()) {
                    val v = vsArr.getJSONObject(k)
                    vsList.add(
                        VsTrackItem(
                            id = v.optString("id", UUID.randomUUID().toString()),
                            name = v.optString("name", "Faixa VS"),
                            uriString = v.optString("uriString", ""),
                            detectedBpm = v.optInt("detectedBpm", 120)
                        )
                    )
                }

                list.add(
                    BandProfile(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "Banda"),
                        songs = songs,
                        vsTracks = vsList
                    )
                )
            }
            if (list.isEmpty()) defaultBands() else list
        } catch (e: Exception) {
            defaultBands()
        }
    }

    fun saveBands(context: Context, bands: List<BandProfile>) {
        val arr = JSONArray()
        bands.forEach { band ->
            val obj = JSONObject()
            obj.put("id", band.id)
            obj.put("name", band.name)

            val songsArr = JSONArray()
            band.songs.forEach { song ->
                val s = JSONObject()
                s.put("id", song.id)
                s.put("title", song.title)
                s.put("bpm", song.bpm)
                s.put("beatsPerBar", song.beatsPerBar)
                s.put("keyTone", song.keyTone)
                s.put("lyrics", song.lyrics)
                songsArr.put(s)
            }
            obj.put("songs", songsArr)

            val vsArr = JSONArray()
            band.vsTracks.forEach { track ->
                val v = JSONObject()
                v.put("id", track.id)
                v.put("name", track.name)
                v.put("uriString", track.uriString)
                v.put("detectedBpm", track.detectedBpm)
                vsArr.put(v)
            }
            obj.put("vsTracks", vsArr)

            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DATA, arr.toString())
            .apply()
    }

    fun saveMarkersForPrefix(context: Context, prefix: String, markersSec: List<Int>) {
        if (markersSec.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = try {
            JSONObject(prefs.getString(KEY_MARKERS, "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        val arr = JSONArray()
        markersSec.forEach { sec: Int -> arr.put(sec) }
        root.put(prefix, arr)
        prefs.edit().putString(KEY_MARKERS, root.toString()).apply()
    }

    fun getMarkersForFile(context: Context, fileName: String): List<Int> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = try {
            JSONObject(prefs.getString(KEY_MARKERS, "{}") ?: "{}")
        } catch (_: Exception) {
            return emptyList()
        }
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (fileName.startsWith(key)) {
                val arr = root.optJSONArray(key) ?: return emptyList()
                val result = mutableListOf<Int>()
                for (i in 0 until arr.length()) {
                    result.add(arr.getInt(i))
                }
                return result
            }
        }
        return emptyList()
    }

    private fun defaultBands(): List<BandProfile> = listOf(
        BandProfile(
            name = "Pietà Noir",
            songs = listOf(
                SongItem(
                    title = "01. Torre de Paineira",
                    bpm = 112,
                    beatsPerBar = 4,
                    keyTone = "Em",
                    lyrics = "Intro: Bateria + Synth Strings\n\nRefrão:\nEm cada folha, uma alma reina...\n\n[Virada dupla antes do solo de guitarra]"
                ),
                SongItem(
                    title = "02. Ecos do Vale",
                    bpm = 128,
                    beatsPerBar = 4,
                    keyTone = "Am",
                    lyrics = "Entrada direta na bateria\nAtenção na parada do segundo refrão!"
                )
            )
        ),
        BandProfile(
            name = "Lunna Rock",
            songs = listOf(
                SongItem(
                    title = "01. Abertura Show",
                    bpm = 135,
                    beatsPerBar = 4,
                    keyTone = "E",
                    lyrics = "Contagem 4 tempos no fone antes de entrar."
                )
            )
        ),
        BandProfile(
            name = "Blackburn",
            songs = listOf(
                SongItem(
                    title = "01. Setlist Principal",
                    bpm = 120,
                    beatsPerBar = 4,
                    keyTone = "D",
                    lyrics = "Checar retorno de bateria antes da primeira música."
                )
            )
        ),
        BandProfile(
            name = "Trinca do Rock",
            songs = listOf(
                SongItem(
                    title = "01. Repertório Geral",
                    bpm = 124,
                    beatsPerBar = 4,
                    keyTone = "A",
                    lyrics = "Setlist show ao vivo."
                )
            )
        )
    )
}

fun formatDurationSeconds(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%02d:%02d".format(mins, secs)
}

fun queryFileNameFromUri(context: Context, uri: Uri): String {
    var result: String? = null
    if (uri.scheme == "content") {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) result = cursor.getString(idx)
            }
        }
    }
    return result ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Faixa_VS"
}

suspend fun estimateAudioBpm(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        var audioTrack = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrack = i
                format = f
                break
            }
        }
        if (audioTrack < 0 || format == null) return@withContext 120

        extractor.selectTrack(audioTrack)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext 120
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val envWindowSamples = (sampleRate * 0.02).toInt().coerceAtLeast(1)
        val envelopes = mutableListOf<Float>()
        var accEnergy = 0f
        var accCount = 0

        val info = MediaCodec.BufferInfo()
        var sawInputEos = false
        var sawOutputEos = false
        val maxEnvelopes = 900 // ~18 segundos de análise rápida

        while (!sawOutputEos && envelopes.size < maxEnvelopes) {
            if (!sawInputEos) {
                val inIdx = codec.dequeueInputBuffer(5000L)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        val size = extractor.readSampleData(inBuf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(info, 5000L)
            if (outIdx >= 0) {
                val outBuf = codec.getOutputBuffer(outIdx)
                if (outBuf != null && info.size > 0) {
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val shortBuf = outBuf.order(ByteOrder.nativeOrder()).asShortBuffer()
                    while (shortBuf.hasRemaining() && envelopes.size < maxEnvelopes) {
                        var mono = 0f
                        for (c in 0 until channels) {
                            if (shortBuf.hasRemaining()) {
                                mono += abs(shortBuf.get().toFloat())
                            }
                        }
                        accEnergy += mono / channels
                        accCount++
                        if (accCount >= envWindowSamples) {
                            envelopes.add(accEnergy / accCount)
                            accEnergy = 0f
                            accCount = 0
                        }
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    sawOutputEos = true
                }
            }
        }

        if (envelopes.size < 200) return@withContext 120

        // Função de onset (ataques de bumbo/caixa)
        val onset = FloatArray(envelopes.size)
        for (i in 1 until envelopes.size) {
            val diff = envelopes[i] - envelopes[i - 1]
            onset[i] = if (diff > 0f) diff else 0f
        }

        // Autocorrelação entre 70 BPM e 180 BPM (janela de 50 Hz = 20ms)
        val envRate = 50f
        val minLag = (envRate * 60f / 180f).toInt().coerceAtLeast(10)
        val maxLag = (envRate * 60f / 70f).toInt().coerceAtMost(onset.size / 2)

        var bestLag = 25
        var bestScore = -1f
        for (lag in minLag..maxLag) {
            var sum = 0f
            for (i in 0 until (onset.size - lag)) {
                sum += onset[i] * onset[i + lag]
            }
            if (sum > bestScore) {
                bestScore = sum
                bestLag = lag
            }
        }

        val rawBpm = (60f * envRate / bestLag).toInt()
        rawBpm.coerceIn(60, 200)
    } catch (_: Exception) {
        120
    } finally {
        try {
            codec?.stop()
            codec?.release()
        } catch (_: Exception) {
        }
        try {
            extractor.release()
        } catch (_: Exception) {
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _: Boolean -> }
        permLauncher.launch(Manifest.permission.RECORD_AUDIO)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF141414),
                    primary = Color(0xFF00E5FF)
                )
            ) {
                StageReaperApp()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StageReaperApp() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp

    var selectedTab by remember { mutableIntStateOf(0) }
    var stageFullscreenLyrics by remember { mutableStateOf(false) }

    // Estados do Motor e Tela
    var engineRunning by remember { mutableStateOf(false) }
    var fullStudioMode by remember { mutableStateOf(true) }
    var showVuMeter by remember { mutableStateOf(true) }
    var showGrMeter by remember { mutableStateOf(true) }
    var showRtaGraph by remember { mutableStateOf(true) }
    var showMetroFlash by remember { mutableStateOf(true) }
    var audioDeviceLabel by remember { mutableStateOf("Áudio: Microfone e Fone/Alto-falante do Celular") }

    // Bandas, Repertório e VS salvos no aparelho
    var bands by remember { mutableStateOf(StageStorage.loadBands(context)) }
    var selectedBandIndex by remember { mutableIntStateOf(0) }
    if (selectedBandIndex >= bands.size) selectedBandIndex = 0
    val currentBand = bands[selectedBandIndex]

    var showBandManager by remember { mutableStateOf(false) }

    // BPM, Compasso e Click compartilhados
    var sharedBpm by remember { mutableFloatStateOf(120f) }
    var sharedBeatsPerBar by remember { mutableIntStateOf(4) } // 0 = Sem Acento (Só BPM)
    var metroOn by remember { mutableStateOf(false) }

    // Medidores, Alerta CLIP e Gravador Interativo
    var peakDb by remember { mutableFloatStateOf(-96f) }
    var clipLatched by remember { mutableStateOf(false) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var currentChapter by remember { mutableIntStateOf(1) }
    var isRecording by remember { mutableStateOf(false) }
    var recordMode by remember { mutableStateOf("ENSAIO") }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var recBlink by remember { mutableStateOf(true) }
    var currentRecPrefix by remember { mutableStateOf("") }
    var currentRecMarkers by remember { mutableStateOf(listOf<Int>()) }

    fun startOrRestartAudio(): Boolean {
        context.startForegroundService(Intent(context, AudioEngineService::class.java))
        val (inId, outId) = NativeAudioBridge.findUsbAudioDevices(context)
        audioDeviceLabel = if (inId != 0 || outId != 0) {
            "Áudio: Interface USB Conectada (Entrada $inId / Saída $outId)"
        } else {
            "Áudio: Microfone e Fone/Alto-falante do Celular"
        }
        val ok = NativeAudioBridge.startEngine(inId, outId)
        engineRunning = ok
        return ok
    }

    fun applyClickState(active: Boolean, bpmVal: Float, beatsVal: Int) {
        if (active && !engineRunning) startOrRestartAudio()
        metroOn = active
        // Se beatsVal == 0 (Sem acento / Só BPM), envia 1 para o C++ para todas as batidas saírem iguais
        val engineBeats = if (beatsVal <= 0) 1 else beatsVal
        NativeAudioBridge.setMetronome(active, bpmVal, engineBeats)
    }

    LaunchedEffect(engineRunning, fullStudioMode) {
        while (engineRunning) {
            val currentPeak = NativeAudioBridge.getInputPeakDb()
            peakDb = currentPeak
            if (currentPeak > -0.5f) {
                clipLatched = true
            }
            grDb = NativeAudioBridge.getGainReductionDb()
            currentChapter = NativeAudioBridge.getCurrentChapter()
            delay(if (fullStudioMode) 25L else 120L)
        }
    }

    LaunchedEffect(isRecording) {
        if (!isRecording) {
            recordingSeconds = 0
            recBlink = true
            return@LaunchedEffect
        }
        while (isRecording) {
            delay(500L)
            recBlink = !recBlink
            delay(500L)
            recBlink = !recBlink
            recordingSeconds += 1
        }
    }

    val mainScrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(mainScrollState)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!stageFullscreenLyrics) {
            // 1. BARRA SUPERIOR RESPONSIVA
            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EnginePowerButton(
                        engineRunning = engineRunning,
                        onToggle = {
                            if (!engineRunning) {
                                startOrRestartAudio()
                            } else {
                                if (isRecording) {
                                    StageStorage.saveMarkersForPrefix(context, currentRecPrefix, currentRecMarkers)
                                    NativeAudioBridge.stopRecording()
                                    isRecording = false
                                }
                                NativeAudioBridge.stopEngine()
                                engineRunning = false
                                metroOn = false
                            }
                        }
                    )

                    BandSelectorBar(
                        bands = bands,
                        selectedIndex = selectedBandIndex,
                        onSelectIndex = { idx: Int -> selectedBandIndex = idx },
                        onOpenManager = { showBandManager = true }
                    )

                    BatteryModeChip(
                        fullStudioMode = fullStudioMode,
                        onToggle = {
                            fullStudioMode = !fullStudioMode
                            showVuMeter = fullStudioMode
                            showGrMeter = fullStudioMode
                            showRtaGraph = fullStudioMode
                            showMetroFlash = fullStudioMode
                        }
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EnginePowerButton(
                        engineRunning = engineRunning,
                        onToggle = {
                            if (!engineRunning) {
                                startOrRestartAudio()
                            } else {
                                if (isRecording) {
                                    StageStorage.saveMarkersForPrefix(context, currentRecPrefix, currentRecMarkers)
                                    NativeAudioBridge.stopRecording()
                                    isRecording = false
                                }
                                NativeAudioBridge.stopEngine()
                                engineRunning = false
                                metroOn = false
                            }
                        }
                    )
                    BatteryModeChip(
                        fullStudioMode = fullStudioMode,
                        onToggle = {
                            fullStudioMode = !fullStudioMode
                            showVuMeter = fullStudioMode
                            showGrMeter = fullStudioMode
                            showRtaGraph = fullStudioMode
                            showMetroFlash = fullStudioMode
                        }
                    )
                }
                BandSelectorBar(
                    bands = bands,
                    selectedIndex = selectedBandIndex,
                    onSelectIndex = { idx: Int -> selectedBandIndex = idx },
                    onOpenManager = { showBandManager = true }
                )
            }

            // 2. CARTÃO CLARO DE ENTRADA/SAÍDA DE ÁUDIO
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF101C22), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = audioDeviceLabel,
                    color = Color(0xFF80DEEA),
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        if (engineRunning) {
                            NativeAudioBridge.stopEngine()
                            startOrRestartAudio()
                        } else {
                            val (inId, outId) = NativeAudioBridge.findUsbAudioDevices(context)
                            audioDeviceLabel = if (inId != 0 || outId != 0) {
                                "Áudio: Interface USB Pronta (Entrada $inId / Saída $outId)"
                            } else {
                                "Áudio: Microfone e Fone/Alto-falante do Celular"
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("Detectar USB", fontSize = 11.sp, color = Color(0xFF00E5FF))
                }
            }

            // 3. CHAVES DE VISUALIZAÇÃO DA TELA
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                VisualToggleChip("Barra Volume", showVuMeter) { showVuMeter = it }
                VisualToggleChip("Barra Compressor", showGrMeter) { showGrMeter = it }
                VisualToggleChip("Frequências", showRtaGraph) { showRtaGraph = it }
                VisualToggleChip("Luz do Click", showMetroFlash) { showMetroFlash = it }
            }

            // 4. PAINEL DE GRAVAÇÃO INTERATIVO (ENSAIO VS. SHOW + MARCADORES REAPER)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isRecording) Color(0xFF2B1111) else Color(0xFF161616)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isRecording) 1.dp else 0.dp,
                        color = if (isRecording) Color.Red else Color.Transparent,
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                Column(
                    modifier = Modifier
                        .padding(10.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(
                                        color = if (isRecording && recBlink) Color.Red else if (isRecording) Color(0xFF660000) else Color.Gray,
                                        shape = CircleShape
                                    )
                            )
                            Text(
                                text = if (isRecording) "GRAVANDO $recordMode • Faixa #$currentChapter" else "GRAVADOR WAV 24-BIT (ENTRADA LIMPA)",
                                color = if (isRecording) Color(0xFFFF8A80) else Color.LightGray,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            text = formatDurationSeconds(recordingSeconds),
                            color = if (isRecording) Color(0xFFFFEA00) else Color.Gray,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tipo:", color = Color.Gray, fontSize = 12.sp)
                        FilterChip(
                            selected = recordMode == "ENSAIO",
                            onClick = { if (!isRecording) recordMode = "ENSAIO" },
                            label = { Text("Modo Ensaio", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = recordMode == "SHOW",
                            onClick = { if (!isRecording) recordMode = "SHOW" },
                            label = { Text("Modo Show ao Vivo", fontSize = 11.sp) }
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                if (!isRecording) {
                                    val ready = if (!engineRunning) startOrRestartAudio() else true
                                    if (ready) {
                                        val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                                        val stamp = SimpleDateFormat("dd-MM_HHh'm'mm", Locale.getDefault()).format(Date())
                                        val cleanBand = currentBand.name.replace(" ", "_")
                                        val prefix = "${recordMode}_${cleanBand}_$stamp"
                                        currentRecPrefix = prefix
                                        currentRecMarkers = emptyList()
                                        recordingSeconds = 0
                                        isRecording = NativeAudioBridge.startRecording(dir, prefix, 15)
                                    }
                                } else {
                                    StageStorage.saveMarkersForPrefix(context, currentRecPrefix, currentRecMarkers)
                                    NativeAudioBridge.stopRecording()
                                    isRecording = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecording) Color.Red else Color(0xFF00838F)
                            )
                        ) {
                            Text(
                                text = if (isRecording) "■ PARAR GRAVAÇÃO" else "● INICIAR GRAVAÇÃO ($recordMode)",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (isRecording) {
                            Button(
                                onClick = { NativeAudioBridge.splitNewChapter() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6D00))
                            ) {
                                Text("✂ NOVA FAIXA", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    currentRecMarkers = currentRecMarkers + recordingSeconds
                                }
                            ) {
                                Text(
                                    text = "📍 Marcar Ponto (${currentRecMarkers.size})",
                                    fontSize = 11.sp,
                                    color = Color(0xFFFFEA00),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // 5. MEDIDORES DE VOLUME (COM ALERTA CLIP TRAVADO) E COMPRESSOR
            if (showVuMeter || showGrMeter) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showVuMeter) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .background(Color(0xFF141414), RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "ENTRADA: ${"%.1f".format(peakDb)} dB",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (clipLatched) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color.Red, RoundedCornerShape(4.dp))
                                            .clickable { clipLatched = false }
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Text("CLIP! (Limpar)", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { ((peakDb + 60f) / 60f).coerceIn(0f, 1f) },
                                color = if (peakDb > -3f) Color.Red else Color(0xFF00E676),
                                trackColor = Color.DarkGray,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                            )
                        }
                    }
                    if (showGrMeter) {
                        MeterBar(
                            label = "SEGURANDO PICOS: -${"%.1f".format(grDb)} dB",
                            value = (grDb / 20f).coerceIn(0f, 1f),
                            color = Color(0xFFFFAB00),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 6. ABAS PRINCIPAIS
            val tabTitles: List<String> = listOf("SOM / EFEITOS", "CLICK / SAÍDAS", "PLAYER DE VS", "GRAVAÇÕES", "BANDAS / LETRAS")
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF101010),
                edgePadding = 4.dp
            ) {
                tabTitles.forEachIndexed { index: Int, title: String ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }
        }

        // 7. CONTEÚDO DA ABA SELECIONADA
        when (selectedTab) {
            0 -> MixerChannelStripTab(showRtaGraph)
            1 -> StageRoutingTab(
                showFlash = showMetroFlash,
                bpm = sharedBpm,
                beatsPerBar = sharedBeatsPerBar,
                metroOn = metroOn,
                onMetroToggle = { active: Boolean ->
                    applyClickState(active, sharedBpm, sharedBeatsPerBar)
                },
                onBpmChange = { newBpm: Float ->
                    sharedBpm = newBpm
                    if (metroOn) applyClickState(true, newBpm, sharedBeatsPerBar)
                },
                onBeatsChange = { newBeats: Int ->
                    sharedBeatsPerBar = newBeats
                    if (metroOn) applyClickState(true, sharedBpm, newBeats)
                }
            )
            2 -> VsPlayerTab(
                band = currentBand,
                beatsPerBar = sharedBeatsPerBar,
                onSyncStartClick = { targetBpm: Float ->
                    sharedBpm = targetBpm
                    applyClickState(true, targetBpm, sharedBeatsPerBar)
                },
                onSyncStopClick = {
                    applyClickState(false, sharedBpm, sharedBeatsPerBar)
                },
                onUpdateBand = { updatedBand: BandProfile ->
                    val newList = bands.toMutableList()
                    newList[selectedBandIndex] = updatedBand
                    bands = newList
                    StageStorage.saveBands(context, newList)
                }
            )
            3 -> RecordingsManagerTab()
            4 -> BandSetlistTab(
                band = currentBand,
                fullscreenMode = stageFullscreenLyrics,
                onToggleFullscreen = { full: Boolean -> stageFullscreenLyrics = full },
                metroOn = metroOn,
                sharedBpm = sharedBpm,
                onToggleClickFromStage = {
                    applyClickState(!metroOn, sharedBpm, sharedBeatsPerBar)
                },
                onUpdateBand = { updatedBand: BandProfile ->
                    val newList = bands.toMutableList()
                    newList[selectedBandIndex] = updatedBand
                    bands = newList
                    StageStorage.saveBands(context, newList)
                },
                onLoadSongClick = { songBpm: Int, songBeats: Int ->
                    sharedBpm = songBpm.toFloat()
                    sharedBeatsPerBar = songBeats
                    if (metroOn) applyClickState(true, sharedBpm, sharedBeatsPerBar)
                    selectedTab = 1
                }
            )
        }

        Spacer(modifier = Modifier.height(36.dp))
    }

    if (showBandManager) {
        BandManagerDialog(
            bands = bands,
            selectedIndex = selectedBandIndex,
            onDismiss = { showBandManager = false },
            onSaveAll = { updatedBands: List<BandProfile>, newSelectedIdx: Int ->
                bands = updatedBands
                selectedBandIndex = newSelectedIdx.coerceIn(0, updatedBands.lastIndex)
                StageStorage.saveBands(context, updatedBands)
                showBandManager = false
            }
        )
    }
}

@Composable
fun EnginePowerButton(engineRunning: Boolean, onToggle: () -> Unit) {
    Button(
        onClick = onToggle,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (engineRunning) Color(0xFF00C853) else Color(0xFFD50000)
        )
    ) {
        Text(
            text = if (engineRunning) "SOM LIGADO" else "LIGAR SOM",
            fontWeight = FontWeight.Bold,
            color = Color.White,
            fontSize = 13.sp
        )
    }
}

@Composable
fun BatteryModeChip(fullStudioMode: Boolean, onToggle: () -> Unit) {
    FilterChip(
        selected = fullStudioMode,
        onClick = onToggle,
        label = {
            Text(
                text = if (fullStudioMode) "Painel Completo" else "Modo Econômico",
                fontSize = 11.sp
            )
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BandSelectorBar(
    bands: List<BandProfile>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    onOpenManager: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(
                    text = "Banda: ${bands[selectedIndex].name} ▼",
                    color = Color(0xFF00E5FF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                bands.forEachIndexed { index: Int, band: BandProfile ->
                    DropdownMenuItem(
                        text = { Text(band.name) },
                        onClick = {
                            onSelectIndex(index)
                            expanded = false
                        }
                    )
                }
            }
        }
        OutlinedButton(onClick = onOpenManager) {
            Text("Editar Bandas", fontSize = 12.sp, color = Color.White)
        }
    }
}

@Composable
fun BandManagerDialog(
    bands: List<BandProfile>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    onSaveAll: (List<BandProfile>, Int) -> Unit
) {
    var editableBands by remember { mutableStateOf(bands) }
    var activeIdx by remember { mutableIntStateOf(selectedIndex.coerceIn(0, bands.lastIndex)) }
    var bandNameInput by remember { mutableStateOf(editableBands[activeIdx].name) }
    var newBandName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerenciar Bandas", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Toque em uma banda para renomear ou excluir:", fontSize = 12.sp, color = Color.LightGray)
                editableBands.forEachIndexed { idx: Int, band: BandProfile ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (idx == activeIdx) Color(0xFF1E3A44) else Color(0xFF1C1C1C),
                                RoundedCornerShape(6.dp)
                            )
                            .clickable {
                                activeIdx = idx
                                bandNameInput = band.name
                            }
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(band.name, color = Color.White, fontWeight = FontWeight.Bold)
                        if (editableBands.size > 1) {
                            TextButton(onClick = {
                                val updated = editableBands.toMutableList().apply { removeAt(idx) }
                                editableBands = updated
                                activeIdx = 0
                                bandNameInput = updated[0].name
                            }) {
                                Text("Excluir", color = Color(0xFFFF5252), fontSize = 12.sp)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = bandNameInput,
                    onValueChange = { bandNameInput = it },
                    label = { Text("Renomear banda selecionada") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (bandNameInput.isNotBlank()) {
                            val updated = editableBands.toMutableList()
                            updated[activeIdx] = updated[activeIdx].copy(name = bandNameInput.trim())
                            editableBands = updated
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Aplicar Novo Nome")
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = newBandName,
                    onValueChange = { newBandName = it },
                    label = { Text("Adicionar nova banda") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        if (newBandName.isNotBlank()) {
                            val updated = editableBands + BandProfile(
                                name = newBandName.trim(),
                                songs = listOf(
                                    SongItem(
                                        title = "01. Nova Música",
                                        bpm = 120,
                                        beatsPerBar = 4,
                                        keyTone = "Em",
                                        lyrics = "Digite aqui a letra ou observações da música..."
                                    )
                                )
                            )
                            editableBands = updated
                            activeIdx = updated.lastIndex
                            bandNameInput = newBandName.trim()
                            newBandName = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ Adicionar Banda")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaveAll(editableBands, activeIdx) }) {
                Text("Salvar Tudo")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun VisualToggleChip(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    FilterChip(
        selected = checked,
        onClick = { onToggle(!checked) },
        label = { Text(label, fontSize = 11.sp) }
    )
}

@Composable
fun MeterBar(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Color(0xFF141414), RoundedCornerShape(6.dp))
            .padding(8.dp)
    ) {
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { value },
            color = color,
            trackColor = Color.DarkGray,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        )
    }
}

@Composable
fun MixerChannelStripTab(showRta: Boolean) {
    var trimDb by remember { mutableFloatStateOf(0f) }
    var phaseInv by remember { mutableStateOf(false) }
    var hpfHz by remember { mutableFloatStateOf(45f) }
    var lowGain by remember { mutableFloatStateOf(0f) }
    var midGain by remember { mutableFloatStateOf(0f) }
    var highGain by remember { mutableFloatStateOf(0f) }
    var compThresh by remember { mutableFloatStateOf(-12f) }
    val compRatio = 4f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121212), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("VOLUME DE ENTRADA E LIMPEZA", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Ganho de Entrada: ${"%.1f".format(trimDb)} dB", color = Color.White, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Inverter Fase", color = Color.LightGray, fontSize = 12.sp)
                Spacer(modifier = Modifier.width(6.dp))
                Switch(
                    checked = phaseInv,
                    onCheckedChange = {
                        phaseInv = it
                        NativeAudioBridge.setPhaseInvert(it)
                    }
                )
            }
        }
        Slider(
            value = trimDb,
            onValueChange = {
                trimDb = it
                NativeAudioBridge.setInputTrimDb(it)
            },
            valueRange = -24f..24f
        )

        Text("Limpar Grave Embolado (Corte abaixo de ${hpfHz.toInt()} Hz)", color = Color.White, fontSize = 13.sp)
        Slider(
            value = hpfHz,
            onValueChange = {
                hpfHz = it
                NativeAudioBridge.setHpfFreq(it)
            },
            valueRange = 20f..400f
        )

        if (showRta) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(Color(0xFF101820), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("Monitor de Frequências Ativo (20Hz - 20kHz)", color = Color(0xFF00E5FF), fontSize = 11.sp)
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("EQUALIZADOR (GRAVE / MÉDIO / AGUDO)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)

        Text("Graves (Peso): ${"%.1f".format(lowGain)} dB", color = Color.White, fontSize = 13.sp)
        Slider(
            value = lowGain,
            onValueChange = {
                lowGain = it
                NativeAudioBridge.setEqBand(0, 80f, 1.2f, it)
            },
            valueRange = -12f..12f
        )

        Text("Médios (Clareza / Voz / Guitarra): ${"%.1f".format(midGain)} dB", color = Color.White, fontSize = 13.sp)
        Slider(
            value = midGain,
            onValueChange = {
                midGain = it
                NativeAudioBridge.setEqBand(2, 1000f, 1.4f, it)
            },
            valueRange = -12f..12f
        )

        Text("Agudos (Brilho / Pratos): ${"%.1f".format(highGain)} dB", color = Color.White, fontSize = 13.sp)
        Slider(
            value = highGain,
            onValueChange = {
                highGain = it
                NativeAudioBridge.setEqBand(4, 10000f, 1.0f, it)
            },
            valueRange = -12f..12f
        )

        HorizontalDivider(color = Color.DarkGray)
        Text("COMPRESSOR (SEGURAR ESTOUROS DE VOLUME)", color = Color(0xFFFFD600), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("Limite para começar a segurar: ${"%.1f".format(compThresh)} dB", color = Color.White, fontSize = 13.sp)
        Slider(
            value = compThresh,
            onValueChange = {
                compThresh = it
                NativeAudioBridge.setCompressor(it, compRatio, 2f)
            },
            valueRange = -40f..0f
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StageRoutingTab(
    showFlash: Boolean,
    bpm: Float,
    beatsPerBar: Int,
    metroOn: Boolean,
    onMetroToggle: (Boolean) -> Unit,
    onBpmChange: (Float) -> Unit,
    onBeatsChange: (Int) -> Unit
) {
    var clickRoute by remember { mutableIntStateOf(1) }
    var testTone by remember { mutableIntStateOf(0) }
    var tapTimes by remember { mutableStateOf(listOf<Long>()) }
    var currentBeat by remember { mutableIntStateOf(1) }

    val visualBeats = if (beatsPerBar <= 0) 4 else beatsPerBar

    LaunchedEffect(metroOn, bpm, beatsPerBar) {
        if (!metroOn) {
            currentBeat = 1
            return@LaunchedEffect
        }
        var beat = 1
        while (metroOn) {
            currentBeat = beat
            val intervalMs = (60000.0 / bpm.toDouble()).toLong().coerceAtLeast(150L)
            delay(intervalMs)
            beat = if (beat >= visualBeats) 1 else beat + 1
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121212), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("1. ONDE VAI SAIR O CLICK (METRÔNOMO)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("Isole o click na Esquerda (L) ou Direita (R) para não misturar com o VS:", color = Color.LightGray, fontSize = 12.sp)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val routes: List<Pair<Int, String>> = listOf(
                0 to "Mudo",
                1 to "Só Esquerda (L)",
                2 to "Só Direita (R)",
                3 to "Ambos (L + R)"
            )
            routes.forEach { item: Pair<Int, String> ->
                val id = item.first
                val label = item.second
                FilterChip(
                    selected = clickRoute == id,
                    onClick = {
                        clickRoute = id
                        NativeAudioBridge.setClickRoute(id)
                    },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
