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
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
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
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_DATA, null)
        if (raw.isNullOrBlank()) return defaultBands()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<BandProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val sArr = obj.optJSONArray("songs") ?: JSONArray()
                val songs = (0 until sArr.length()).map { j ->
                    val s = sArr.getJSONObject(j)
                    SongItem(
                        s.optString("id", UUID.randomUUID().toString()),
                        s.optString("title", "Música"),
                        s.optInt("bpm", 120),
                        s.optInt("beatsPerBar", 4),
                        s.optString("keyTone", "Em"),
                        s.optString("lyrics", "")
                    )
                }
                val vArr = obj.optJSONArray("vsTracks") ?: JSONArray()
                val vsList = (0 until vArr.length()).map { k ->
                    val v = vArr.getJSONObject(k)
                    VsTrackItem(
                        v.optString("id", UUID.randomUUID().toString()),
                        v.optString("name", "Faixa VS"),
                        v.optString("uriString", ""),
                        v.optInt("detectedBpm", 120)
                    )
                }
                list.add(BandProfile(obj.optString("id", UUID.randomUUID().toString()), obj.optString("name", "Banda"), songs, vsList))
            }
            list.ifEmpty { defaultBands() }
        } catch (_: Exception) {
            defaultBands()
        }
    }

    fun saveBands(context: Context, bands: List<BandProfile>) {
        val arr = JSONArray()
        bands.forEach { band ->
            val obj = JSONObject().put("id", band.id).put("name", band.name)
            val sArr = JSONArray()
            band.songs.forEach { s ->
                sArr.put(JSONObject().put("id", s.id).put("title", s.title).put("bpm", s.bpm).put("beatsPerBar", s.beatsPerBar).put("keyTone", s.keyTone).put("lyrics", s.lyrics))
            }
            val vArr = JSONArray()
            band.vsTracks.forEach { v ->
                vArr.put(JSONObject().put("id", v.id).put("name", v.name).put("uriString", v.uriString).put("detectedBpm", v.detectedBpm))
            }
            arr.put(obj.put("songs", sArr).put("vsTracks", vArr))
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_DATA, arr.toString()).apply()
    }

    fun saveMarkersForPrefix(context: Context, prefix: String, markersSec: List<Int>) {
        if (markersSec.isEmpty() || prefix.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = try { JSONObject(prefs.getString(KEY_MARKERS, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        val arr = JSONArray()
        markersSec.forEach { arr.put(it) }
        root.put(prefix, arr)
        prefs.edit().putString(KEY_MARKERS, root.toString()).apply()
    }

    fun getMarkersForFile(context: Context, fileName: String): List<Int> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = try { JSONObject(prefs.getString(KEY_MARKERS, "{}") ?: "{}") } catch (_: Exception) { return emptyList() }
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (fileName.startsWith(key)) {
                val arr = root.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).map { arr.getInt(it) }
            }
        }
        return emptyList()
    }

    private fun defaultBands(): List<BandProfile> = listOf(
        BandProfile(
            name = "Pietà Noir",
            songs = listOf(
                SongItem(title = "01. Torre de Paineira", bpm = 112, beatsPerBar = 4, keyTone = "Em", lyrics = "Intro: Bateria + Synth Strings\n\nRefrão:\nEm cada folha, uma alma reina...\n\n[Virada dupla antes do solo de guitarra]"),
                SongItem(title = "02. Ecos do Vale", bpm = 128, beatsPerBar = 4, keyTone = "Am", lyrics = "Entrada direta na bateria\nAtenção na parada do segundo refrão!")
            )
        ),
        BandProfile(name = "Lunna Rock", songs = listOf(SongItem(title = "01. Abertura Show", bpm = 135, beatsPerBar = 4, keyTone = "E", lyrics = "Contagem 4 tempos no fone antes de entrar."))),
        BandProfile(name = "Blackburn", songs = listOf(SongItem(title = "01. Setlist Principal", bpm = 120, beatsPerBar = 4, keyTone = "D", lyrics = "Checar retorno de bateria antes da primeira música."))),
        BandProfile(name = "Trinca do Rock", songs = listOf(SongItem(title = "01. Repertório Geral", bpm = 124, beatsPerBar = 4, keyTone = "A", lyrics = "Setlist show ao vivo.")))
    )
}

fun formatTimeSec(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}

fun getUriDisplayName(context: Context, uri: Uri): String {
    if (uri.scheme == "content") {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "Faixa_VS"
}

suspend fun estimateAudioBpm(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        var trackIdx = -1
        var fmt: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                trackIdx = i; fmt = f; break
            }
        }
        if (trackIdx < 0 || fmt == null) return@withContext 120
        extractor.selectTrack(trackIdx)
        val sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!).apply {
            configure(fmt, null, null, 0); start()
        }
        val winSamples = (sampleRate * 0.02).toInt().coerceAtLeast(1)
        val env = mutableListOf<Float>()
        var acc = 0f; var cnt = 0
        val info = MediaCodec.BufferInfo()
        var inEos = false; var outEos = false
        while (!outEos && env.size < 800) {
            if (!inEos) {
                val idx = codec.dequeueInputBuffer(4000L)
                if (idx >= 0) {
                    val buf = codec.getInputBuffer(idx)!!
                    val sz = extractor.readSampleData(buf, 0)
                    if (sz < 0) { codec.queueInputBuffer(idx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inEos = true }
                    else { codec.queueInputBuffer(idx, 0, sz, extractor.sampleTime, 0); extractor.advance() }
                }
            }
            val oIdx = codec.dequeueOutputBuffer(info, 4000L)
            if (oIdx >= 0) {
                val oBuf = codec.getOutputBuffer(oIdx)
                if (oBuf != null && info.size > 0) {
                    oBuf.position(info.offset); oBuf.limit(info.offset + info.size)
                    val sBuf = oBuf.order(ByteOrder.nativeOrder()).asShortBuffer()
                    while (sBuf.hasRemaining() && env.size < 800) {
                        var m = 0f
                        for (c in 0 until channels) if (sBuf.hasRemaining()) m += abs(sBuf.get().toFloat())
                        acc += m / channels; cnt++
                        if (cnt >= winSamples) { env.add(acc / cnt); acc = 0f; cnt = 0 }
                    }
                }
                codec.releaseOutputBuffer(oIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outEos = true
            }
        }
        if (env.size < 180) return@withContext 120
        val onset = FloatArray(env.size) { i -> if (i > 0 && env[i] > env[i - 1]) env[i] - env[i - 1] else 0f }
        var bestLag = 25; var bestScore = -1f
        for (lag in 16..42) {
            var sum = 0f
            for (i in 0 until (onset.size - lag)) sum += onset[i] * onset[i + lag]
            if (sum > bestScore) { bestScore = sum; bestLag = lag }
        }
        (3000 / bestLag).coerceIn(65, 195)
    } catch (_: Exception) {
        120
    } finally {
        try { codec?.stop(); codec?.release() } catch (_: Exception) {}
        try { extractor.release() } catch (_: Exception) {}
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val perm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _: Boolean -> }
        perm.launch(Manifest.permission.RECORD_AUDIO)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF141414), primary = Color(0xFF00E5FF))) {
                StageReaperApp()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StageReaperApp() {
    val context = LocalContext.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var fullscreenLyrics by remember { mutableStateOf(false) }
    var engineRunning by remember { mutableStateOf(false) }
    var fullStudioMode by remember { mutableStateOf(true) }
    var showVu by remember { mutableStateOf(true) }
    var showGr by remember { mutableStateOf(true) }
    var showRta by remember { mutableStateOf(true) }
    var showFlash by remember { mutableStateOf(true) }
    var audioDeviceLabel by remember { mutableStateOf("Áudio: Microfone e Fone/Alto-falante do Celular") }

    var bands by remember { mutableStateOf(StageStorage.loadBands(context)) }
    var bandIdx by remember { mutableIntStateOf(0) }
    if (bandIdx >= bands.size) bandIdx = 0
    val currentBand = bands[bandIdx]
    var showBandDialog by remember { mutableStateOf(false) }

    var sharedBpm by remember { mutableFloatStateOf(120f) }
    var sharedBeats by remember { mutableIntStateOf(4) } // 0 = Sem Acento (Só BPM)
    var metroOn by remember { mutableStateOf(false) }

    var peakDb by remember { mutableFloatStateOf(-96f) }
    var clipLatched by remember { mutableStateOf(false) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var chapter by remember { mutableIntStateOf(1) }
    var isRecording by remember { mutableStateOf(false) }
    var recMode by remember { mutableStateOf("ENSAIO") }
    var recSeconds by remember { mutableIntStateOf(0) }
    var recBlink by remember { mutableStateOf(true) }
    var recPrefix by remember { mutableStateOf("") }
    var recMarkers by remember { mutableStateOf(listOf<Int>()) }

    fun startAudio(): Boolean {
        context.startForegroundService(Intent(context, AudioEngineService::class.java))
        val (inId, outId) = NativeAudioBridge.findUsbAudioDevices(context)
        audioDeviceLabel = if (inId != 0 || outId != 0) "Áudio: Interface USB Conectada (In $inId / Out$outId)" else "Áudio: Microfone e Fone/Alto-falante do Celular"
        engineRunning = NativeAudioBridge.startEngine(inId, outId)
        return engineRunning
    }

    fun applyClick(active: Boolean, bpm: Float, beats: Int) {
        if (active && !engineRunning) startAudio()
        metroOn = active
        NativeAudioBridge.setMetronome(active, bpm, if (beats <= 0) 1 else beats)
    }

    LaunchedEffect(engineRunning, fullStudioMode) {
        while (engineRunning) {
            val p = NativeAudioBridge.getInputPeakDb()
            peakDb = p
            if (p > -0.5f) clipLatched = true
            grDb = NativeAudioBridge.getGainReductionDb()
            chapter = NativeAudioBridge.getCurrentChapter()
            delay(if (fullStudioMode) 25L else 120L)
        }
    }

    LaunchedEffect(isRecording) {
        if (!isRecording) { recSeconds = 0; recBlink = true; return@LaunchedEffect }
        while (isRecording) {
            delay(500L); recBlink = !recBlink
            delay(500L); recBlink = !recBlink
            recSeconds += 1
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!fullscreenLyrics) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        if (!engineRunning) startAudio()
                        else {
                            if (isRecording) {
                                StageStorage.saveMarkersForPrefix(context, recPrefix, recMarkers)
                                NativeAudioBridge.stopRecording(); isRecording = false
                            }
                            NativeAudioBridge.stopEngine(); engineRunning = false; metroOn = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (engineRunning) Color(0xFF00C853) else Color(0xFFD50000))
                ) {
                    Text(if (engineRunning) "SOM LIGADO" else "LIGAR SOM", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
                }

                FilterChip(
                    selected = fullStudioMode,
                    onClick = {
                        fullStudioMode = !fullStudioMode
                        showVu = fullStudioMode; showGr = fullStudioMode; showRta = fullStudioMode; showFlash = fullStudioMode
                    },
                    label = { Text(if (fullStudioMode) "Painel Completo" else "Modo Econômico", fontSize = 11.sp) }
                )

                var bandMenu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { bandMenu = true }) {
                        Text("Banda: ${currentBand.name} ▼", color = Color(0xFF00E5FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    DropdownMenu(expanded = bandMenu, onDismissRequest = { bandMenu = false }) {
                        bands.forEachIndexed { idx: Int, b: BandProfile ->
                            DropdownMenuItem(text = { Text(b.name) }, onClick = { bandIdx = idx; bandMenu = false })
                        }
                    }
                }
                OutlinedButton(onClick = { showBandDialog = true }) { Text("Editar Bandas", fontSize = 12.sp, color = Color.White) }
            }

            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF101C22), RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(audioDeviceLabel, color = Color(0xFF80DEEA), fontSize = 11.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    if (engineRunning) { NativeAudioBridge.stopEngine(); startAudio() }
                    else {
                        val (i, o) = NativeAudioBridge.findUsbAudioDevices(context)
                        audioDeviceLabel = if (i != 0 || o != 0) "Áudio: Interface USB Pronta (In $i / Out$o)" else "Áudio: Microfone e Fone/Alto-falante do Celular"
                    }
                }) { Text("Detectar USB", fontSize = 11.sp, color = Color(0xFF00E5FF)) }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = showVu, onClick = { showVu = !showVu }, label = { Text("Barra Volume", fontSize = 11.sp) })
                FilterChip(selected = showGr, onClick = { showGr = !showGr }, label = { Text("Compressor", fontSize = 11.sp) })
                FilterChip(selected = showRta, onClick = { showRta = !showRta }, label = { Text("Frequências", fontSize = 11.sp) })
                FilterChip(selected = showFlash, onClick = { showFlash = !showFlash }, label = { Text("Luz Click", fontSize = 11.sp) })
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = if (isRecording) Color(0xFF2B1111) else Color(0xFF161616)),
                modifier = Modifier.fillMaxWidth().border(if (isRecording) 1.dp else 0.dp, if (isRecording) Color.Red else Color.Transparent, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(10.dp).background(if (isRecording && recBlink) Color.Red else if (isRecording) Color(0xFF660000) else Color.Gray, CircleShape))
                            Text(if (isRecording) "GRAVANDO $recMode • Faixa #$chapter" else "GRAVADOR WAV 24-BIT (ENTRADA LIMPA)", color = if (isRecording) Color(0xFFFF8A80) else Color.LightGray, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Text(formatTimeSec(recSeconds), color = if (isRecording) Color(0xFFFFEA00) else Color.Gray, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = recMode == "ENSAIO", onClick = { if (!isRecording) recMode = "ENSAIO" }, label = { Text("Modo Ensaio", fontSize = 11.sp) })
                        FilterChip(selected = recMode == "SHOW", onClick = { if (!isRecording) recMode = "SHOW" }, label = { Text("Modo Show", fontSize = 11.sp) })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = {
                                if (!isRecording) {
                                    if (if (!engineRunning) startAudio() else true) {
                                        val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                                        val stamp = SimpleDateFormat("dd-MM_HHh'm'mm", Locale.getDefault()).format(Date())
                                        val prefix = "${recMode}_${currentBand.name.replace(" ", "_")}_$stamp"
                                        recPrefix = prefix; recMarkers = emptyList(); recSeconds = 0
                                        isRecording = NativeAudioBridge.startRecording(dir, prefix, 15)
                                    }
                                } else {
                                    StageStorage.saveMarkersForPrefix(context, recPrefix, recMarkers)
                                    NativeAudioBridge.stopRecording(); isRecording = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = if (isRecording) Color.Red else Color(0xFF00838F))
                        ) {
                            Text(if (isRecording) "■ PARAR" else "● GRAVAR ($recMode)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        if (isRecording) {
                            Button(onClick = { NativeAudioBridge.splitNewChapter() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6D00))) {
                                Text("✂ NOVA FAIXA", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = { recMarkers = recMarkers + recSeconds }) {
                                Text("📍 Marcar (${recMarkers.size})", fontSize = 11.sp, color = Color(0xFFFFEA00))
                            }
                        }
                    }
                }
            }

            if (showVu || showGr) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showVu) {
                        Column(Modifier.weight(1f).background(Color(0xFF141414), RoundedCornerShape(6.dp)).padding(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("ENTRADA: ${"%.1f".format(peakDb)} dB", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                if (clipLatched) {
                                    Box(Modifier.background(Color.Red, RoundedCornerShape(4.dp)).clickable { clipLatched = false }.padding(horizontal = 5.dp, vertical = 1.dp)) {
                                        Text("CLIP!", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(progress = { ((peakDb + 60f) / 60f).coerceIn(0f, 1f) }, color = if (peakDb > -3f) Color.Red else Color(0xFF00E676), trackColor = Color.DarkGray, modifier = Modifier.fillMaxWidth().height(8.dp))
                        }
                    }
                    if (showGr) {
                        Column(Modifier.weight(1f).background(Color(0xFF141414), RoundedCornerShape(6.dp)).padding(8.dp)) {
                            Text("COMPRESSOR: -${"%.1f".format(grDb)} dB", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(progress = { (grDb / 20f).coerceIn(0f, 1f) }, color = Color(0xFFFFAB00), trackColor = Color.DarkGray, modifier = Modifier.fillMaxWidth().height(8.dp))
                        }
                    }
                }
            }

            val tabs: List<String> = listOf("SOM / EFEITOS", "CLICK / SAÍDAS", "PLAYER DE VS", "GRAVAÇÕES", "BANDAS / LETRAS")
            ScrollableTabRow(selectedTabIndex = selectedTab, containerColor = Color(0xFF101010), edgePadding = 4.dp) {
                tabs.forEachIndexed { idx: Int, title: String ->
                    Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(title, fontSize = 12.sp, fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal) })
                }
            }
        }

        when (selectedTab) {
            0 -> MixerTab(showRta)
            1 -> ClickRoutingTab(
                showFlash = showFlash,
                bpm = sharedBpm,
                beatsPerBar = sharedBeats,
                metroOn = metroOn,
                onMetroToggle = { active: Boolean -> applyClick(active, sharedBpm, sharedBeats) },
                onBpmChange = { b: Float -> sharedBpm = b; if (metroOn) applyClick(true, b, sharedBeats) },
                onBeatsChange = { bt: Int -> sharedBeats = bt; if (metroOn) applyClick(true, sharedBpm, bt) }
            )
            2 -> VsPlayerTab(
                band = currentBand,
                beatsPerBar = sharedBeats,
                onSyncStartClick = { b: Float -> sharedBpm = b; applyClick(true, b, sharedBeats) },
                onSyncStopClick = { applyClick(false, sharedBpm, sharedBeats) },
                onUpdateBand = { upd: BandProfile ->
                    val nl = bands.toMutableList().apply { set(bandIdx, upd) }
                    bands = nl; StageStorage.saveBands(context, nl)
                }
            )
            3 -> RecordingsTab()
            4 -> SetlistTab(
                band = currentBand,
                fullscreen = fullscreenLyrics,
                onToggleFullscreen = { fullscreenLyrics = it },
                metroOn = metroOn,
                sharedBpm = sharedBpm,
                onToggleClick = { applyClick(!metroOn, sharedBpm, sharedBeats) },
                onUpdateBand = { upd: BandProfile ->
                    val nl = bands.toMutableList().apply { set(bandIdx, upd) }
                    bands = nl; StageStorage.saveBands(context, nl)
                },
                onLoadClick = { b: Int, bt: Int ->
                    sharedBpm = b.toFloat(); sharedBeats = bt
                    if (metroOn) applyClick(true, sharedBpm, sharedBeats)
                    selectedTab = 1
                }
            )
        }
        Spacer(Modifier.height(36.dp))
    }

    if (showBandDialog) {
        BandManagerDialog(bands, bandIdx, { showBandDialog = false }) { upd: List<BandProfile>, nIdx: Int ->
            bands = upd; bandIdx = nIdx.coerceIn(0, upd.lastIndex); StageStorage.saveBands(context, upd); showBandDialog = false
        }
    }
}

@Composable
fun BandManagerDialog(bands: List<BandProfile>, selectedIndex: Int, onDismiss: () -> Unit, onSave: (List<BandProfile>, Int) -> Unit) {
    var list by remember { mutableStateOf(bands) }
    var activeIdx by remember { mutableIntStateOf(selectedIndex.coerceIn(0, bands.lastIndex)) }
    var renameInput by remember { mutableStateOf(list[activeIdx].name) }
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerenciar Bandas", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEachIndexed { idx: Int, b: BandProfile ->
                    Row(
                        Modifier.fillMaxWidth().background(if (idx == activeIdx) Color(0xFF1E3A44) else Color(0xFF1C1C1C), RoundedCornerShape(6.dp))
                            .clickable { activeIdx = idx; renameInput = b.name }.padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(b.name, color = Color.White, fontWeight = FontWeight.Bold)
                        if (list.size > 1) {
                            TextButton(onClick = { list = list.toMutableList().apply { removeAt(idx) }; activeIdx = 0; renameInput = list[0].name }) {
                                Text("Excluir", color = Color(0xFFFF5252), fontSize = 11.sp)
                            }
                        }
                    }
                }
                OutlinedTextField(value = renameInput, onValueChange = { renameInput = it }, label = { Text("Renomear banda") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = { if (renameInput.isNotBlank()) list = list.toMutableList().apply { set(activeIdx, get(activeIdx).copy(name = renameInput.trim())) } }, modifier = Modifier.fillMaxWidth()) { Text("Aplicar Nome") }
                HorizontalDivider()
                OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Nova banda") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = {
                    if (newName.isNotBlank()) {
                        list = list + BandProfile(name = newName.trim(), songs = listOf(SongItem(title = "01. Nova Música", bpm = 120, keyTone = "Em", lyrics = "")))
                        activeIdx = list.lastIndex; renameInput = newName.trim(); newName = ""
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("+ Adicionar Banda") }
            }
        },
        confirmButton = { Button(onClick = { onSave(list, activeIdx) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun MixerTab(showRta: Boolean) {
    var trimDb by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableStateOf(false) }
    var hpf by remember { mutableFloatStateOf(45f) }
    var low by remember { mutableFloatStateOf(0f) }
    var mid by remember { mutableFloatStateOf(0f) }
    var high by remember { mutableFloatStateOf(0f) }
    var comp by remember { mutableFloatStateOf(-12f) }

    Column(Modifier.fillMaxWidth().background(Color(0xFF121212), RoundedCornerShape(8.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("ENTRADA, EQUALIZADOR E COMPRESSOR", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Ganho Entrada: ${"%.1f".format(trimDb)} dB", color = Color.White, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Inverter Fase", color = Color.LightGray, fontSize = 12.sp)
                Spacer(Modifier.width(6.dp))
                Switch(checked = phase, onCheckedChange = { phase = it; NativeAudioBridge.setPhaseInvert(it) })
            }
        }
        Slider(value = trimDb, onValueChange = { trimDb = it; NativeAudioBridge.setInputTrimDb(it) }, valueRange = -24f..24f)
        Text("Corte de Graves (HPF): ${hpf.toInt()} Hz", color = Color.White, fontSize = 13.sp)
        Slider(value = hpf, onValueChange = { hpf = it; NativeAudioBridge.setHpfFreq(it) }, valueRange = 20f..400f)
        if (showRta) {
            Box(Modifier.fillMaxWidth().height(32.dp).background(Color(0xFF101820), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Text("Analisador de Espectro Ativo (20Hz - 20kHz)", color = Color(0xFF00E5FF), fontSize = 11.sp)
            }
        }
        HorizontalDivider(color = Color.DarkGray)
        Text("Graves (80Hz): ${"%.1f".format(low)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = low, onValueChange = { low = it; NativeAudioBridge.setEqBand(0, 80f, 1.2f, it) }, valueRange = -12f..12f)
        Text("Médios (1kHz): ${"%.1f".format(mid)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = mid, onValueChange = { mid = it; NativeAudioBridge.setEqBand(2, 1000f, 1.4f, it) }, valueRange = -12f..12f)
        Text("Agudos (10kHz): ${"%.1f".format(high)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = high, onValueChange = { high = it; NativeAudioBridge.setEqBand(4, 10000f, 1.0f, it) }, valueRange = -12f..12f)
        HorizontalDivider(color = Color.DarkGray)
        Text("Compressor Limite: ${
