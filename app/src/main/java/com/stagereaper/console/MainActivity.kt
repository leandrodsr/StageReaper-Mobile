package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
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
import kotlin.math.ln
import kotlin.math.roundToInt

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

data class DecodedVsData(
    val pcmStereo: ShortArray,
    val sampleRate: Int,
    val detectedBpm: Int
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

suspend fun decodeAudioForNativeVs(context: Context, uri: Uri): DecodedVsData? = withContext(Dispatchers.IO) {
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
        if (trackIdx < 0 || fmt == null) return@withContext null
        extractor.selectTrack(trackIdx)
        val sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

        codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!).apply {
            configure(fmt, null, null, 0); start()
        }

        val maxSamples = sampleRate * 2 * 360
        var pcmBuffer = ShortArray(sampleRate * 2 * 60)
        var totalWritten = 0
        var tempChunk = ShortArray(16384)

        val info = MediaCodec.BufferInfo()
        var inEos = false
        var outEos = false

        while (!outEos && totalWritten < maxSamples) {
            if (!inEos) {
                val idx = codec.dequeueInputBuffer(5000L)
                if (idx >= 0) {
                    val buf = codec.getInputBuffer(idx)!!
                    val sz = extractor.readSampleData(buf, 0)
                    if (sz < 0) {
                        codec.queueInputBuffer(idx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inEos = true
                    } else {
                        codec.queueInputBuffer(idx, 0, sz, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val oIdx = codec.dequeueOutputBuffer(info, 5000L)
            if (oIdx >= 0) {
                val oBuf = codec.getOutputBuffer(oIdx)
                if (oBuf != null && info.size > 0) {
                    oBuf.position(info.offset)
                    oBuf.limit(info.offset + info.size)
                    val sBuf = oBuf.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val count = sBuf.remaining()
                    if (count > 0) {
                        if (tempChunk.size < count) tempChunk = ShortArray(count)
                        sBuf.get(tempChunk, 0, count)

                        val framesInChunk = count / channels
                        val needed = totalWritten + framesInChunk * 2
                        if (needed > pcmBuffer.size) {
                            val newCap = maxOf(pcmBuffer.size * 2, needed).coerceAtMost(maxSamples)
                            pcmBuffer = pcmBuffer.copyOf(newCap)
                        }

                        var i = 0
                        while (i + channels <= count && totalWritten + 1 < pcmBuffer.size) {
                            val l = tempChunk[i]
                            val r = if (channels == 1) l else tempChunk[i + 1]
                            pcmBuffer[totalWritten++] = l
                            pcmBuffer[totalWritten++] = r
                            i += channels
                        }
                    }
                }
                codec.releaseOutputBuffer(oIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outEos = true
            }
        }

        val pcm = pcmBuffer.copyOf(totalWritten)
        val totalFrames = pcm.size / 2
        if (totalFrames < sampleRate) return@withContext DecodedVsData(pcm, sampleRate, 120)

        val win = (sampleRate * 0.02).toInt().coerceAtLeast(1)
        val maxFramesScan = minOf(totalFrames, sampleRate * 20)
        val env = FloatArray(maxFramesScan / win + 1)
        var envLen = 0
        var acc = 0f; var cnt = 0
        for (f in 0 until maxFramesScan) {
            val m = 0.5f * (abs(pcm[f * 2].toFloat()) + abs(pcm[f * 2 + 1].toFloat()))
            acc += m; cnt++
            if (cnt >= win && envLen < env.size) {
                env[envLen++] = acc / cnt; acc = 0f; cnt = 0
            }
        }
        var estBpm = 120
        if (envLen >= 180) {
            val onset = FloatArray(envLen) { i -> if (i > 0 && env[i] > env[i - 1]) env[i] - env[i - 1] else 0f }
            var bestLag = 25; var bestScore = -1f
            for (lag in 16..42) {
                var sum = 0f
                for (i in 0 until (envLen - lag)) sum += onset[i] * onset[i + lag]
                if (sum > bestScore) { bestScore = sum; bestLag = lag }
            }
            estBpm = (3000 / bestLag).coerceIn(65, 195)
        }
        DecodedVsData(pcm, sampleRate, estBpm)
    } catch (_: Throwable) {
        null
    } finally {
        try { codec?.stop(); codec?.release() } catch (_: Throwable) {}
        try { extractor.release() } catch (_: Throwable) {}
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Mantém a tela sempre acesa no ensaio/palco
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val permsLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
        val permsToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        permsLauncher.launch(permsToRequest)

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
    var stageLocked by remember { mutableStateOf(false) }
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
    var sharedBeats by remember { mutableIntStateOf(4) }
    var metroOn by remember { mutableStateOf(false) }

    var vsTrackIdx by remember(currentBand.id) { mutableIntStateOf(0) }
    var vsLoadedTrackId by remember { mutableStateOf<String?>(null) }

    var peakDb by remember { mutableFloatStateOf(-96f) }
    var clipLatched by remember { mutableStateOf(false) }
    var lastClipTimeMs by remember { mutableLongStateOf(0L) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var chapter by remember { mutableIntStateOf(1) }
    var isRecording by remember { mutableStateOf(false) }
    var recMode by remember { mutableStateOf("ENSAIO") }
    var recSeconds by remember { mutableIntStateOf(0) }
    var recBlink by remember { mutableStateOf(true) }
    var recPrefix by remember { mutableStateOf("") }
    var recMarkers by remember { mutableStateOf(listOf<Int>()) }

    fun startAudio(): Boolean {
        try {
            context.startForegroundService(Intent(context, AudioEngineService::class.java))
        } catch (_: Exception) {}
        val (inId, outId) = NativeAudioBridge.findUsbAudioDevices(context)
        audioDeviceLabel = if (inId != 0 || outId != 0) "Áudio: Interface USB Conectada (In $inId / Out $outId)" else "Áudio: Microfone e Fone/Alto-falante do Celular"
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
            val now = System.currentTimeMillis()
            if (p > -0.5f) {
                lastClipTimeMs = now
                clipLatched = true
            } else if (clipLatched && (now - lastClipTimeMs) > 2000L) {
                // Auto-reset do indicador CLIP! após 2 segundos
                clipLatched = false
            }
            grDb = NativeAudioBridge.getGainReductionDb()
            chapter = NativeAudioBridge.getCurrentChapter()
            delay(if (fullStudioMode) 25L else 120L)
        }
        clipLatched = false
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
                            DropdownMenuItem(text = { Text(b.name) }, onClick = {
                                if (idx != bandIdx) {
                                    NativeAudioBridge.setVsPlayback(false)
                                    NativeAudioBridge.seekVsSeconds(0f)
                                    vsLoadedTrackId = null
                                    bandIdx = idx
                                }
                                bandMenu = false
                            })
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
                        audioDeviceLabel = if (i != 0 || o != 0) "Áudio: Interface USB Pronta (In $i / Out $o)" else "Áudio: Microfone e Fone/Alto-falante do Celular"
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

            val tabs: List<String> = listOf("SOM / EFEITOS", "CLICK / SAÍDAS", "PLAYER DE VS", "AFINADORES", "GRAVAÇÕES", "BANDAS / LETRAS")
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
                trackIdx = vsTrackIdx,
                onTrackIdxChange = { vsTrackIdx = it },
                loadedTrackId = vsLoadedTrackId,
                onLoadedTrackIdChange = { vsLoadedTrackId = it },
                beatsPerBar = sharedBeats,
                engineRunning = engineRunning,
                onEnsureEngine = { if (!engineRunning) startAudio() else true },
                onSyncStartClick = { b: Float -> sharedBpm = b; applyClick(true, b, sharedBeats) },
                onSyncStopClick = { applyClick(false, sharedBpm, sharedBeats) },
                onUpdateBand = { upd: BandProfile ->
                    val nl = bands.toMutableList().apply { set(bandIdx, upd) }
                    bands = nl; StageStorage.saveBands(context, nl)
                }
            )
            3 -> TunerTab(
                engineRunning = engineRunning,
                onEnsureEngine = { if (!engineRunning) startAudio() else true }
            )
            4 -> RecordingsTab()
            5 -> SetlistTab(
                band = currentBand,
                fullscreen = fullscreenLyrics,
                stageLocked = stageLocked,
                onToggleLocked = { stageLocked = it },
                onToggleFullscreen = { full: Boolean -> fullscreenLyrics = full; if (!full) stageLocked = false },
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
    var gateDb by remember { mutableFloatStateOf(-80f) }
    var hpf by remember { mutableFloatStateOf(45f) }
    var low by remember { mutableFloatStateOf(0f) }
    var lowMid by remember { mutableFloatStateOf(0f) }
    var mid by remember { mutableFloatStateOf(0f) }
    var highMid by remember { mutableFloatStateOf(0f) }
    var high by remember { mutableFloatStateOf(0f) }
    var comp by remember { mutableFloatStateOf(-12f) }

    Column(Modifier.fillMaxWidth().background(Color(0xFF121212), RoundedCornerShape(8.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("ENTRADA, GATE, EQ 5 BANDAS E COMPRESSOR", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Ganho Entrada: ${"%.1f".format(trimDb)} dB", color = Color.White, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Inverter Fase", color = Color.LightGray, fontSize = 12.sp)
                Spacer(Modifier.width(6.dp))
                Switch(checked = phase, onCheckedChange = { phase = it; NativeAudioBridge.setPhaseInvert(it) })
            }
        }
        Slider(value = trimDb, onValueChange = { trimDb = it; NativeAudioBridge.setInputTrimDb(it) }, valueRange = -24f..24f)

        Text(if (gateDb <= -79f) "Noise Gate: Desligado (-80 dB)" else "Noise Gate (Corte Ruído): ${gateDb.toInt()} dB", color = Color(0xFF80DEEA), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Slider(value = gateDb, onValueChange = { gateDb = it; NativeAudioBridge.setNoiseGate(it, 150f) }, valueRange = -80f..-15f)

        Text("Corte de Graves (HPF): ${hpf.toInt()} Hz", color = Color.White, fontSize = 13.sp)
        Slider(value = hpf, onValueChange = { hpf = it; NativeAudioBridge.setHpfFreq(it) }, valueRange = 20f..400f)

        if (showRta) {
            Box(Modifier.fillMaxWidth().height(30.dp).background(Color(0xFF101820), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Text("Processamento DSP Nativo 48 kHz / 32-bit Float Ativo", color = Color(0xFF00E5FF), fontSize = 11.sp)
            }
        }
        HorizontalDivider(color = Color.DarkGray)
        Text("Sub / Graves (80Hz): ${"%.1f".format(low)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = low, onValueChange = { low = it; NativeAudioBridge.setEqBand(0, 80f, 1.2f, it) }, valueRange = -12f..12f)
        Text("Grave-Médio / Corpo (250Hz): ${"%.1f".format(lowMid)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = lowMid, onValueChange = { lowMid = it; NativeAudioBridge.setEqBand(1, 250f, 1.4f, it) }, valueRange = -12f..12f)
        Text("Médios (1kHz): ${"%.1f".format(mid)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = mid, onValueChange = { mid = it; NativeAudioBridge.setEqBand(2, 1000f, 1.4f, it) }, valueRange = -12f..12f)
        Text("Presença / Ataque (3.5kHz): ${"%.1f".format(highMid)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = highMid, onValueChange = { highMid = it; NativeAudioBridge.setEqBand(3, 3500f, 1.4f, it) }, valueRange = -12f..12f)
        Text("Agudos / Brilho (10kHz): ${"%.1f".format(high)} dB", color = Color.White, fontSize = 13.sp)
        Slider(value = high, onValueChange = { high = it; NativeAudioBridge.setEqBand(4, 10000f, 1.0f, it) }, valueRange = -12f..12f)
        HorizontalDivider(color = Color.DarkGray)
        Text("Compressor Limite: ${"%.1f".format(comp)} dB", color = Color(0xFFFFD600), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Slider(value = comp, onValueChange = { comp = it; NativeAudioBridge.setCompressor(it, 4f, 2f) }, valueRange = -40f..0f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClickRoutingTab(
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
        if (!metroOn) { currentBeat = 1; return@LaunchedEffect }
        var b = 1
        while (metroOn) {
            currentBeat = b
            delay((60000.0 / bpm.toDouble()).toLong().coerceAtLeast(150L))
            b = if (b >= visualBeats) 1 else b + 1
        }
    }

    Column(Modifier.fillMaxWidth().background(Color(0xFF121212), RoundedCornerShape(8.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("1. SAÍDA DO CLICK (ISOLADO DO VS)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val routes: List<Pair<Int, String>> = listOf(0 to "Mudo", 1 to "Só Esquerda (L)", 2 to "Só Direita (R)", 3 to "Ambos (L+R)")
            routes.forEach { p: Pair<Int, String> ->
                FilterChip(selected = clickRoute == p.first, onClick = { clickRoute = p.first; NativeAudioBridge.setClickRoute(p.first) }, label = { Text(p.second, fontSize = 12.sp) })
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("2. COMPASSO OU CLICK RETO (SÓ BPM)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val sigs: List<Pair<Int, String>> = listOf(0 to "Sem Acento (Só BPM)", 2 to "2/4", 3 to "3/4", 4 to "4/4", 5 to "5/4", 6 to "6/8", 7 to "7/8")
            sigs.forEach { s: Pair<Int, String> ->
                FilterChip(selected = beatsPerBar == s.first, onClick = { onBeatsChange(s.first) }, label = { Text(s.second, fontSize = 12.sp) })
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("3. ANDAMENTO (BPM) E TAP TEMPO", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { onMetroToggle(!metroOn) }, colors = ButtonDefaults.buttonColors(containerColor = if (metroOn) Color(0xFF00C853) else Color(0xFF2E2E2E))) {
                Text(if (metroOn) "PARAR CLICK" else "INICIAR CLICK", color = Color.White, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = {
                val now = System.currentTimeMillis()
                val rec = (tapTimes + now).filter { now - it < 2500L }.takeLast(4)
                tapTimes = rec
                if (rec.size >= 2) {
                    val avg = (rec.last() - rec.first()).toFloat() / (rec.size - 1)
                    onBpmChange((60000f / avg).coerceIn(40f, 260f))
                }
            }) { Text("TAP TEMPO", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onBpmChange((bpm - 1f).coerceAtLeast(40f)) }) { Text("-1 BPM", fontWeight = FontWeight.Bold) }
            Text("${bpm.toInt()} BPM", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 20.sp)
            OutlinedButton(onClick = { onBpmChange((bpm + 1f).coerceAtMost(260f)) }) { Text("+1 BPM", fontWeight = FontWeight.Bold) }
        }
        Slider(value = bpm, onValueChange = { onBpmChange(it) }, valueRange = 40f..260f)

        if (showFlash) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (b in 1..visualBeats) {
                    val active = metroOn && currentBeat == b
                    val col = if (b == 1 && beatsPerBar > 0) Color(0xFFFF6D00) else Color(0xFF00E676)
                    Box(Modifier.weight(1f).height(30.dp).background(if (active) col else Color(0xFF1E1E1E), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                        Text(if (beatsPerBar <= 0) "•" else "$b", color = if (active) Color.Black else Color.Gray, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("TESTE DE CABO E PA", color = Color(0xFFFF9100), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = testTone == 0, onClick = { testTone = 0; NativeAudioBridge.setTestTone(0) }, label = { Text("Desligado", fontSize = 12.sp) })
            FilterChip(selected = testTone == 1, onClick = { testTone = 1; NativeAudioBridge.setTestTone(1) }, label = { Text("Apito 1kHz", fontSize = 12.sp) })
            FilterChip(selected = testTone == 2, onClick = { testTone = 2; NativeAudioBridge.setTestTone(2) }, label = { Text("Chiado Rosa", fontSize = 12.sp) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VsPlayerTab(
    band: BandProfile,
    trackIdx: Int,
    onTrackIdxChange: (Int) -> Unit,
    loadedTrackId: String?,
    onLoadedTrackIdChange: (String?) -> Unit,
    beatsPerBar: Int,
    engineRunning: Boolean,
    onEnsureEngine: () -> Boolean,
    onSyncStartClick: (Float) -> Unit,
    onSyncStopClick: () -> Unit,
    onUpdateBand: (BandProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeTrackIdx = if (band.vsTracks.isEmpty()) 0 else trackIdx.coerceIn(0, band.vsTracks.lastIndex)

    var vsRoute by remember { mutableIntStateOf(2) }
    var vsVol by remember { mutableFloatStateOf(0.85f) }
    var autoPause by remember { mutableStateOf(true) }
    var syncClick by remember { mutableStateOf(true) }
    var autoBeatLock by remember { mutableStateOf(true) }
    var countIn by remember { mutableStateOf(false) }
    var countingNow by remember { mutableStateOf(false) }
    var decodingNow by remember { mutableStateOf(false) }

    var loopASec by remember(safeTrackIdx, band.id) { mutableStateOf<Float?>(null) }
    var loopBSec by remember(safeTrackIdx, band.id) { mutableStateOf<Float?>(null) }
    var speed by remember { mutableFloatStateOf(1.0f) }

    var isPlaying by remember { mutableStateOf(NativeAudioBridge.isVsPlaying()) }
    var posSec by remember { mutableFloatStateOf(NativeAudioBridge.getVsPositionSec()) }
    var durSec by remember { mutableFloatStateOf(NativeAudioBridge.getVsDurationSec().coerceAtLeast(1f)) }
    var err by remember { mutableStateOf<String?>(null) }

    fun stopVs(stopClick: Boolean = true) {
        countingNow = false
        NativeAudioBridge.setVsPlayback(false)
        NativeAudioBridge.seekVsSeconds(0f)
        isPlaying = false; posSec = 0f
        if (stopClick && syncClick) onSyncStopClick()
    }

    fun applyLoopPoints(a: Float?, b: Float?) {
        if (a != null && b != null) {
            val start = minOf(a, b)
            val end = maxOf(a, b)
            NativeAudioBridge.setVsLoop(true, start, end)
        } else {
            NativeAudioBridge.setVsLoop(false, 0f, 0f)
        }
    }

    fun startDecodedTrack(tr: VsTrackItem) {
        if (!onEnsureEngine()) return
        NativeAudioBridge.setVsRoute(vsRoute)
        NativeAudioBridge.setVsVolume(vsVol)
        NativeAudioBridge.setVsSpeed(speed)
        NativeAudioBridge.setVsBeatSync(autoBeatLock)
        durSec = NativeAudioBridge.getVsDurationSec().coerceAtLeast(1f)

        if (countIn) {
            countingNow = true
            val effBpm = tr.detectedBpm.toFloat() * speed
            val bars = if (beatsPerBar <= 0) 4 else beatsPerBar
            onSyncStartClick(effBpm)
            scope.launch {
                delay(((60000.0 / effBpm.toDouble()) * bars).toLong())
                if (countingNow) {
                    countingNow = false
                    NativeAudioBridge.resetClickPhase()
                    NativeAudioBridge.setVsPlayback(true)
                    isPlaying = true
                }
            }
        } else {
            if (syncClick) {
                onSyncStartClick(tr.detectedBpm.toFloat() * speed)
                NativeAudioBridge.resetClickPhase()
            }
            NativeAudioBridge.setVsPlayback(true)
            isPlaying = true
        }
    }

    fun loadAndPlayIndex(index: Int) {
        val tr = band.vsTracks.getOrNull(index) ?: return
        onTrackIdxChange(index); err = null
        stopVs(false)

        if (loadedTrackId == tr.id && NativeAudioBridge.getVsDurationSec() > 0.5f) {
            startDecodedTrack(tr)
            return
        }

        decodingNow = true
        scope.launch {
            val decoded = decodeAudioForNativeVs(context, Uri.parse(tr.uriString))
            decodingNow = false
            if (decoded == null) {
                err = "Erro ao decodificar VS. Reimporte o arquivo."
                return@launch
            }
            NativeAudioBridge.loadVsTrack(decoded.pcmStereo, decoded.sampleRate)
            onLoadedTrackIdChange(tr.id)
            startDecodedTrack(tr)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            val name = getUriDisplayName(context, uri)
            decodingNow = true; err = null
            scope.launch {
                val decoded = decodeAudioForNativeVs(context, uri)
                decodingNow = false
                if (decoded != null) {
                    val newItem = VsTrackItem(name = name, uriString = uri.toString(), detectedBpm = decoded.detectedBpm)
                    NativeAudioBridge.loadVsTrack(decoded.pcmStereo, decoded.sampleRate)
                    onLoadedTrackIdChange(newItem.id)
                    durSec = NativeAudioBridge.getVsDurationSec().coerceAtLeast(1f)
                    val upd = band.vsTracks + newItem
                    onUpdateBand(band.copy(vsTracks = upd))
                    onTrackIdxChange(upd.lastIndex)
                } else {
                    err = "Não foi possível ler esse arquivo de áudio."
                }
            }
        }
    }

    LaunchedEffect(isPlaying, engineRunning) {
        while (isPlaying && engineRunning) {
            posSec = NativeAudioBridge.getVsPositionSec()
            durSec = NativeAudioBridge.getVsDurationSec().coerceAtLeast(1f)
            if (!NativeAudioBridge.isVsPlaying()) {
                isPlaying = false; posSec = 0f
                if (autoPause) {
                    if (syncClick) onSyncStopClick()
                } else if (safeTrackIdx + 1 < band.vsTracks.size) {
                    loadAndPlayIndex(safeTrackIdx + 1)
                } else if (syncClick) {
                    onSyncStopClick()
                }
            }
            delay(100L)
        }
    }

    val activeTrack = band.vsTracks.getOrNull(safeTrackIdx)

    Column(Modifier.fillMaxWidth().background(Color(0xFF121212), RoundedCornerShape(8.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("PLAYER DE VS NATIVO C++: ${band.name.uppercase()}", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Button(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !decodingNow, modifier = Modifier.fillMaxWidth()) {
            Text(if (decodingNow) "Carregando VS no Motor C++..." else "+ Importar Arquivo de VS (MP3 / WAV)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Text("1. CANAL DE SAÍDA DO VS (ISOLADO DO CLICK):", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val opts: List<Pair<Int, String>> = listOf(2 to "Só Direita (R)", 1 to "Só Esquerda (L)", 3 to "Estéreo (L+R)")
            opts.forEach { o: Pair<Int, String> ->
                FilterChip(selected = vsRoute == o.first, onClick = { vsRoute = o.first; NativeAudioBridge.setVsRoute(o.first) }, label = { Text(o.second, fontSize = 12.sp) })
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Sincronizar Click ao tocar VS", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Switch(checked = syncClick, onCheckedChange = { syncClick = it })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Auto-Correção de Batida (Tempo Real)", color = Color(0xFF00E676), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Switch(checked = autoBeatLock, onCheckedChange = { autoBeatLock = it; NativeAudioBridge.setVsBeatSync(it) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Contagem 1 compasso antes", color = Color.White, fontSize = 12.sp)
            Switch(checked = countIn, onCheckedChange = { countIn = it })
        }

        Button(
            onClick = { NativeAudioBridge.resetClickPhase() },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6D00)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("🎯 TRAVAR TEMPO 1 AGORA (ALINHAR CLICK)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }

        if (activeTrack != null) {
            Row(Modifier.fillMaxWidth().background(Color(0xFF1A1A1A), RoundedCornerShape(6.dp)).padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("BPM do VS: ${activeTrack.detectedBpm}", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        val nb = (activeTrack.detectedBpm - 1).coerceAtLeast(40)
                        onUpdateBand(band.copy(vsTracks = band.vsTracks.toMutableList().apply { set(safeTrackIdx, activeTrack.copy(detectedBpm = nb)) }))
                        if (isPlaying && syncClick) onSyncStartClick(nb.toFloat() * speed)
                    }) { Text("-1", fontSize = 11.sp) }
                    OutlinedButton(onClick = {
                        val nb = (activeTrack.detectedBpm + 1).coerceAtMost(260)
                        onUpdateBand(band.copy(vsTracks = band.vsTracks.toMutableList().apply { set(safeTrackIdx, activeTrack.copy(detectedBpm = nb)) }))
                        if (isPlaying && syncClick) onSyncStartClick(nb.toFloat() * speed)
                    }) { Text("+1", fontSize = 11.sp) }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Volume VS: ${(vsVol * 100).toInt()}%", color = Color.White, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pausar ao fim", color = Color.LightGray, fontSize = 11.sp)
                Spacer(Modifier.width(6.dp))
                Switch(checked = autoPause, onCheckedChange = { autoPause = it })
            }
        }
        Slider(value = vsVol, onValueChange = { vsVol = it; NativeAudioBridge.setVsVolume(it) }, valueRange = 0f..1.2f)

        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1A242B)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (countingNow) "CONTANDO 1 COMPASSO..." else (activeTrack?.name ?: "Nenhum VS"), color = if (isPlaying) Color(0xFF00E676) else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Slider(value = posSec.coerceIn(0f, durSec), onValueChange = { posSec = it; NativeAudioBridge.seekVsSeconds(it) }, valueRange = 0f..durSec, enabled = activeTrack != null)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTimeSec(posSec.toInt()), color = Color.LightGray, fontSize = 11.sp)
                    Text(formatTimeSec(durSec.toInt()), color = Color.LightGray, fontSize = 11.sp)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { if (band.vsTracks.isNotEmpty()) loadAndPlayIndex(if (safeTrackIdx > 0) safeTrackIdx - 1 else band.vsTracks.lastIndex) }, enabled = band.vsTracks.isNotEmpty() && !decodingNow) { Text("⏮ Ant", fontSize = 12.sp) }
                    Button(
                        onClick = {
                            if (isPlaying) {
                                NativeAudioBridge.setVsPlayback(false); isPlaying = false
                                if (syncClick) onSyncStopClick()
                            } else {
                                loadAndPlayIndex(safeTrackIdx)
                            }
                        },
                        enabled = band.vsTracks.isNotEmpty() && !decodingNow,
                        colors = ButtonDefaults.buttonColors(containerColor = if (isPlaying) Color(0xFFFF9100) else Color(0xFF00C853))
                    ) { Text(if (isPlaying) "⏸ PAUSAR" else "▶ TOCAR VS", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    Button(onClick = { stopVs(true) }, enabled = isPlaying || countingNow || posSec > 0f, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("■ STOP", color = Color.White, fontSize = 12.sp) }
                    OutlinedButton(onClick = { if (band.vsTracks.isNotEmpty()) loadAndPlayIndex(if (safeTrackIdx + 1 < band.vsTracks.size) safeTrackIdx + 1 else 0) }, enabled = band.vsTracks.isNotEmpty() && !decodingNow) { Text("⏭ Próx", fontSize = 12.sp) }
                }

                HorizontalDivider(color = Color.DarkGray)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { loopASec = posSec; applyLoopPoints(posSec, loopBSec) }, enabled = activeTrack != null) { Text(if (loopASec != null) "A: ${formatTimeSec(loopASec!!.toInt())}" else "Marcar A", fontSize = 11.sp) }
                    OutlinedButton(onClick = { loopBSec = posSec; applyLoopPoints(loopASec, posSec) }, enabled = activeTrack != null && loopASec != null) { Text(if (loopBSec != null) "B: ${formatTimeSec(loopBSec!!.toInt())}" else "Marcar B", fontSize = 11.sp) }
                    if (loopASec != null || loopBSec != null) TextButton(onClick = { loopASec = null; loopBSec = null; applyLoopPoints(null, null) }) { Text("Limpar Loop", color = Color(0xFFFF5252), fontSize = 11.sp) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val spds: List<Pair<Float, String>> = listOf(0.75f to "75%", 0.85f to "85%", 1.0f to "100%")
                    spds.forEach { sp: Pair<Float, String> ->
                        FilterChip(selected = speed == sp.first, onClick = {
                            speed = sp.first; NativeAudioBridge.setVsSpeed(speed)
                            if (isPlaying && syncClick && activeTrack != null) onSyncStartClick(activeTrack.detectedBpm.toFloat() * speed)
                        }, label = { Text(sp.second, fontSize = 11.sp) })
                    }
                }
            }
        }
        if (err != null) Text(err!!, color = Color(0xFFFF5252), fontSize = 12.sp)

        band.vsTracks.forEachIndexed { idx: Int, tr: VsTrackItem ->
            val sel = idx == safeTrackIdx
            Row(
                Modifier.fillMaxWidth().background(if (sel) Color(0xFF1D353D) else Color(0xFF1A1A1A), RoundedCornerShape(6.dp)).clickable { loadAndPlayIndex(idx) }.padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${idx + 1}. ${tr.name}", color = if (sel) Color(0xFF00E5FF) else Color.White, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp)
                    Text("BPM: ${tr.detectedBpm}", color = Color.Gray, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    if (sel) { stopVs(true); NativeAudioBridge.unloadVsTrack(); onLoadedTrackIdChange(null) }
                    onUpdateBand(band.copy(vsTracks = band.vsTracks.toMutableList().apply { removeAt(idx) }))
                    onTrackIdxChange(0)
                }) { Text("Excluir", color = Color(0xFFFF5252), fontSize = 11.sp) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TunerTab(engineRunning: Boolean, onEnsureEngine: () -> Boolean) {
    var mode by remember { mutableIntStateOf(1) }
    var detectedHz by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(mode, engineRunning) {
        if (mode == 0) {
            NativeAudioBridge.setTunerMode(0)
            detectedHz = 0f
            return@LaunchedEffect
        }
        if (!engineRunning) onEnsureEngine()
        NativeAudioBridge.setTunerMode(mode)
        while (mode > 0) {
            detectedHz = NativeAudioBridge.getDetectedPitchHz()
            delay(65L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { NativeAudioBridge.setTunerMode(0) }
    }

    val noteNames = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    var noteLabel = "--"
    var octaveLabel = ""
    var cents = 0
    if (detectedHz > 25f) {
        val midi = 69.0 + 12.0 * ln(detectedHz / 440.0) / ln(2.0)
        val rounded = midi.roundToInt()
        cents = ((midi - rounded) * 100.0).roundToInt().coerceIn(-50, 50)
        noteLabel = noteNames[((rounded % 12) + 12) % 12]
        octaveLabel = "${(rounded / 12) - 1}"
    }
    val inTune = detectedHz > 25f && abs(cents) <= 5

    Column(Modifier.fillMaxWidth().background(Color(0xFF121212), RoundedCornerShape(8.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AFINADOR CROMÁTICO E DE BATERIA (HZ)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Cordas (Guitarra / Baixo / Violão)", fontSize = 12.sp) })
            FilterChip(selected = mode == 2, onClick = { mode = 2 }, label = { Text("Bateria (Casco / Pele em Hz)", fontSize = 12.sp) })
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = if (inTune && mode == 1) Color(0xFF0D2B18) else Color(0xFF1A1A1A)),
            modifier = Modifier.fillMaxWidth().border(1.dp, if (inTune && mode == 1) Color(0xFF00E676) else Color.DarkGray, RoundedCornerShape(12.dp))
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == 1) {
                    Text(if (detectedHz > 25f) "$noteLabel$octaveLabel" else "--", color = if (inTune) Color(0xFF00E676) else Color.White, fontSize = 54.sp, fontWeight = FontWeight.Bold)
                    Text(if (detectedHz > 25f) "${"%.1f".format(detectedHz)} Hz • ${if (cents > 0) "+$cents" else "$cents"} cents" else "Toque uma corda...", color = if (inTune) Color(0xFF00E676) else Color.LightGray, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    val norm = ((cents + 50) / 100f).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { norm },
                        color = if (inTune) Color(0xFF00E676) else Color(0xFFFFAB00),
                        trackColor = Color.DarkGray,
                        modifier = Modifier.fillMaxWidth().height(12.dp)
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("-50 (Baixo)", color = Color.Gray, fontSize = 10.sp)
                        Text("0 (Afinado)", color = Color(0xFF00E676), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text("+50 (Alto)", color = Color.Gray, fontSize = 10.sp)
                    }
                } else {
                    Text(if (detectedHz > 30f) "${"%.1f".format(detectedHz)} Hz" else "--- Hz", color = Color(0xFFFFEA00), fontSize = 46.sp, fontWeight = FontWeight.Bold)
                    Text(if (detectedHz > 30f) "Nota Fundamental: $noteLabel$octaveLabel (${if (cents > 0) "+$cents" else "$cents"} cents)" else "Dê uma baquetada firme no centro da pele...", color = Color(0xFF80DEEA), fontSize = 14.sp)
                    Text("Dica: Aproxime o microfone do celular ou interface da borda da pele para ler a ressonância fundamental limpa.", color = Color.Gray, fontSize = 11.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordingsTab() {
    val context = LocalContext.current
    var cat by remember { mutableStateOf("TODOS") }
    var files by remember { mutableStateOf(NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()) }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var paused by remember { mutableStateOf(false) }
    var mp by remember { mutableStateOf<MediaPlayer?>(null) }
    var posMs by remember { mutableIntStateOf(0) }
    var durMs by remember { mutableIntStateOf(1) }
    var renFile by remember { mutableStateOf<File?>(null) }
    var renText by remember { mutableStateOf("") }

    fun refresh() { files = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList() }

    fun playFile(f: File, seekSec: Int = 0) {
        mp?.release()
        mp = MediaPlayer().apply {
            setDataSource(f.absolutePath); prepare()
            if (seekSec > 0) seekTo((seekSec * 1000).coerceIn(0, duration))
            start()
            setOnCompletionListener { playingPath = null; paused = false }
        }
        durMs = mp?.duration?.coerceAtLeast(1) ?: 1
        posMs = (seekSec * 1000).coerceIn(0, durMs)
        paused = false; playingPath = f.absolutePath
    }

    LaunchedEffect(playingPath, paused) {
        while (playingPath != null && !paused) {
            val p = mp
            if (p != null && p.isPlaying) { posMs = p.currentPosition; durMs = p.duration.coerceAtLeast(1) }
            delay(250L)
        }
    }
    DisposableEffect(Unit) { onDispose { mp?.release() } }

    val shown = files.filter { f: File ->
        when (cat) {
            "ENSAIO" -> !f.name.startsWith("SHOW_", true)
            "SHOW" -> f.name.startsWith("SHOW_", true)
            else -> true
        }
    }

    Column(Modifier.fillMaxWidth().background(Color(0xFF121212), RoundedCornerShape(8.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("GRAVAÇÕES (ENSAIO / SHOW)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            OutlinedButton(onClick = { refresh() }) { Text("Atualizar", fontSize = 11.sp) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = cat == "TODOS", onClick = { cat = "TODOS" }, label = { Text("Todas (${files.size})", fontSize = 11.sp) })
            FilterChip(selected = cat == "ENSAIO", onClick = { cat = "ENSAIO" }, label = { Text("Ensaios", fontSize = 11.sp) })
            FilterChip(selected = cat == "SHOW", onClick = { cat = "SHOW" }, label = { Text("Shows", fontSize = 11.sp) })
        }

        if (playingPath != null) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1A282D)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ouvindo: ${File(playingPath!!).name}", color = Color(0xFF00E676), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Slider(value = posMs.toFloat().coerceIn(0f, durMs.toFloat()), onValueChange = { posMs = it.toInt(); mp?.seekTo(posMs) }, valueRange = 0f..durMs.toFloat())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${formatTimeSec(posMs / 1000)} / ${formatTimeSec(durMs / 1000)}", color = Color.LightGray, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { val p = mp; if (p != null) { if (p.isPlaying) { p.pause(); paused = true } else { p.start(); paused = false } } }) { Text(if (paused) "CONTINUAR" else "PAUSAR", fontSize = 11.sp) }
                            Button(onClick = { mp?.stop(); mp?.release(); mp = null; playingPath = null; paused = false }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("PARAR", fontSize = 11.sp, color = Color.White) }
                        }
                    }
                }
            }
        }

        shown.forEach { f: File ->
            val markers = remember(f.name) { StageStorage.getMarkersForFile(context, f.name) }
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1C1C)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(f.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("${"%.1f".format(f.length() / (1024.0 * 1024.0))} MB • WAV 24-bit", color = Color.Gray, fontSize = 10.sp)
                    if (markers.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            markers.forEachIndexed { idx: Int, sec: Int ->
                                AssistChip(onClick = { playFile(f, sec) }, label = { Text("📍 #${idx + 1} (${formatTimeSec(sec)})", fontSize = 10.sp) })
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { playFile(f, 0) }) { Text("▶ OUVIR", fontSize = 11.sp) }
                        OutlinedButton(onClick = {
                            try {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "audio/wav"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Enviar gravação"))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Erro ao compartilhar arquivo", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Enviar", fontSize = 11.sp, color = Color(0xFF00E676)) }
                        OutlinedButton(onClick = { renFile = f; renText = f.nameWithoutExtension }) { Text("Renomear", fontSize = 11.sp, color = Color(0xFF80DEEA)) }
                        OutlinedButton(onClick = { if (playingPath == f.absolutePath) { mp?.stop(); mp?.release(); mp = null; playingPath = null }; f.delete(); refresh() }) { Text("Apagar", fontSize = 11.sp, color = Color(0xFFFF5252)) }
                    }
                }
            }
        }
    }

    if (renFile != null) {
        val target = renFile!!
        AlertDialog(
            onDismissRequest = { renFile = null },
            title = { Text("Renomear Arquivo") },
            text = { OutlinedTextField(value = renText, onValueChange = { renText = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    val clean = renText.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    if (clean.isNotBlank()) { target.renameTo(File(target.parentFile, "$clean.wav")); refresh() }
                    renFile = null
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { renFile = null }) { Text("Cancelar") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetlistTab(
    band: BandProfile,
    fullscreen: Boolean,
    stageLocked: Boolean,
    onToggleLocked: (Boolean) -> Unit,
    onToggleFullscreen: (Boolean) -> Unit,
    metroOn: Boolean,
    sharedBpm: Float,
    onToggleClick: () -> Unit,
    onUpdateBand: (BandProfile) -> Unit,
    onLoadClick: (Int, Int) -> Unit
) {
    var songIdx by remember(band.id) { mutableIntStateOf(0) }
    if (songIdx >= band.songs.size) songIdx = 0
    var showEditor by remember { mutableStateOf(false) }
    var editSong by remember { mutableStateOf<SongItem?>(null) }
    var fontSp by remember { mutableFloatStateOf(20f) }
    val song = band.songs.getOrNull(songIdx)

    Column(Modifier.fillMaxWidth().background(if (fullscreen) Color.Black else Color(0xFF121212), RoundedCornerShape(8.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (fullscreen) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (stageLocked) {
                    Button(
                        onClick = { onToggleLocked(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6D00))
                    ) { Text("🔓 DESTRAVAR TELA", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                } else {
                    Button(onClick = { onToggleFullscreen(false) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E2E2E))) { Text("Sair Tela Cheia", fontSize = 12.sp, color = Color.White) }
                    Button(onClick = onToggleClick, colors = ButtonDefaults.buttonColors(containerColor = if (metroOn) Color(0xFF00C853) else Color(0xFF00838F))) {
                        Text(if (metroOn) "PARAR CLICK (${sharedBpm.toInt()})" else "CLICK (${sharedBpm.toInt()} BPM)", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = { if (band.songs.isNotEmpty()) songIdx = if (songIdx + 1 < band.songs.size) songIdx + 1 else 0 }) { Text("Próxima ⏭", fontSize = 12.sp) }
                    OutlinedButton(onClick = { onToggleLocked(true) }) { Text("🔒 Travar", fontSize = 12.sp, color = Color(0xFFFFEA00)) }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("REPERTÓRIO: ${band.name.uppercase()}", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Button(onClick = { editSong = null; showEditor = true }) { Text("+ Nova Música", fontSize = 12.sp) }
            }
            band.songs.forEachIndexed { idx: Int, s: SongItem ->
                val sel = idx == songIdx
                Column(
                    Modifier.fillMaxWidth().background(if (sel) Color(0xFF1D353D) else Color(0xFF1A1A1A), RoundedCornerShape(6.dp))
                        .border(if (sel) 1.dp else 0.dp, if (sel) Color(0xFF00E5FF) else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable { songIdx = idx }.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(s.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Tom: ${s.keyTone} • ${s.bpm} BPM • ${if (s.beatsPerBar <= 0) "Click Reto" else "${s.beatsPerBar}/4"}", color = Color(0xFFFFEA00), fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onLoadClick(s.bpm, s.beatsPerBar) }) { Text("Usar no Click", fontSize = 11.sp) }
                        TextButton(onClick = { editSong = s; showEditor = true }) { Text("Editar", fontSize = 12.sp, color = Color(0xFF80DEEA)) }
                        if (band.songs.size > 1) TextButton(onClick = { onUpdateBand(band.copy(songs = band.songs.toMutableList().apply { removeAt(idx) })); songIdx = 0 }) { Text("Excluir", fontSize = 12.sp, color = Color(0xFFFF5252)) }
                    }
                }
            }
        }

        if (song != null) {
            HorizontalDivider(color = Color.DarkGray)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${song.title} (${song.bpm} BPM)", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (!stageLocked) {
                    OutlinedButton(onClick = { fontSp = (fontSp - 2f).coerceAtLeast(14f) }) { Text("A-") }
                    OutlinedButton(onClick = { fontSp = (fontSp + 2f).coerceAtMost(38f) }) { Text("A+") }
                    if (!fullscreen) OutlinedButton(onClick = { onToggleFullscreen(true) }) { Text("Tela Cheia Show", fontSize = 11.sp, color = Color(0xFF00E5FF)) }
                }
            }
            Box(Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(6.dp)).border(1.dp, Color.DarkGray, RoundedCornerShape(6.dp)).padding(12.dp)) {
                Text(song.lyrics.ifBlank { "Sem letra cadastrada." }, color = Color.White, fontSize = fontSp.sp, lineHeight = (fontSp + 6f).sp)
            }
        }
    }

    if (showEditor) {
        var title by remember { mutableStateOf(editSong?.title ?: "") }
        var bpmTxt by remember { mutableStateOf((editSong?.bpm ?: 120).toString()) }
        var beats by remember { mutableIntStateOf(editSong?.beatsPerBar ?: 4) }
        var tone by remember { mutableStateOf(editSong?.keyTone ?: "Em") }
        var lyr by remember { mutableStateOf(editSong?.lyrics ?: "") }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (editSong == null) "Nova Música" else "Editar Música") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = bpmTxt, onValueChange = { bpmTxt = it.filter { c -> c.isDigit() } }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = tone, onValueChange = { tone = it }, label = { Text("Tom") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val opts: List<Pair<Int, String>> = listOf(0 to "Sem Acento", 2 to "2/4", 3 to "3/4", 4 to "4/4", 5 to "5/4", 6 to "6/8", 7 to "7/8")
                        opts.forEach { o: Pair<Int, String> ->
                            FilterChip(selected = beats == o.first, onClick = { beats = o.first }, label = { Text(o.second, fontSize = 11.sp) })
                        }
                    }
                    OutlinedTextField(value = lyr, onValueChange = { lyr = it }, label = { Text("Letra / Notas") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    val item = SongItem(editSong?.id ?: UUID.randomUUID().toString(), title.ifBlank { "Música" }, bpmTxt.toIntOrNull()?.coerceIn(40, 260) ?: 120, beats, tone.ifBlank { "-" }, lyr)
                    val upd = band.songs.toMutableList()
                    if (editSong == null) { upd.add(item); songIdx = upd.lastIndex } else { val i = upd.indexOfFirst { it.id == item.id }; if (i >= 0) upd[i] = item }
                    onUpdateBand(band.copy(songs = upd)); showEditor = false
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { showEditor = false }) { Text("Cancelar") } }
        )
    }
}
