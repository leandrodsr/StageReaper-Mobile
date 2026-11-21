package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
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
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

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
    val uriString: String
)

data class BandProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val songs: List<SongItem>,
    val vsTracks: List<VsTrackItem> = emptyList()
)

object StageStorage {
    private const val PREFS_NAME = "stagereaper_bands_v2"
    private const val KEY_DATA = "bands_json"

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
                            uriString = v.optString("uriString", "")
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
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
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

    // BPM e Compasso compartilhados entre Repertório e Click
    var sharedBpm by remember { mutableFloatStateOf(120f) }
    var sharedBeatsPerBar by remember { mutableIntStateOf(4) }
    var metroOn by remember { mutableStateOf(false) }

    // Medidores e Gravador Interativo
    var peakDb by remember { mutableFloatStateOf(-96f) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var currentChapter by remember { mutableIntStateOf(1) }
    var isRecording by remember { mutableStateOf(false) }
    var recordMode by remember { mutableStateOf("ENSAIO") }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var recBlink by remember { mutableStateOf(true) }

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

    LaunchedEffect(engineRunning, fullStudioMode) {
        while (engineRunning) {
            peakDb = NativeAudioBridge.getInputPeakDb()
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

            // 4. PAINEL DE GRAVAÇÃO INTERATIVO (ENSAIO VS. SHOW)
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
                                        recordingSeconds = 0
                                        isRecording = NativeAudioBridge.startRecording(dir, prefix, 15)
                                    }
                                } else {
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
                                Text("✂ NOVA FAIXA / MÚSICA", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 5. MEDIDORES DE VOLUME E COMPRESSOR
            if (showVuMeter || showGrMeter) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showVuMeter) {
                        MeterBar(
                            label = "SINAL ENTRADA: ${"%.1f".format(peakDb)} dB",
                            value = ((peakDb + 60f) / 60f).coerceIn(0f, 1f),
                            color = if (peakDb > -3f) Color.Red else Color(0xFF00E676),
                            modifier = Modifier.weight(1f)
                        )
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
                    if (active && !engineRunning) startOrRestartAudio()
                    metroOn = active
                    NativeAudioBridge.setMetronome(active, sharedBpm, sharedBeatsPerBar)
                },
                onBpmChange = { newBpm: Float -> sharedBpm = newBpm },
                onBeatsChange = { newBeats: Int -> sharedBeatsPerBar = newBeats }
            )
            2 -> VsPlayerTab(
                band = currentBand,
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
                    if (!metroOn && !engineRunning) startOrRestartAudio()
                    metroOn = !metroOn
                    NativeAudioBridge.setMetronome(metroOn, sharedBpm, sharedBeatsPerBar)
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
                    if (metroOn) NativeAudioBridge.setMetronome(true, sharedBpm, sharedBeatsPerBar)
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
            beat = if (beat >= beatsPerBar) 1 else beat + 1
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
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("2. COMPASSO DO CLICK (ACENTO NO TEMPO 1)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val signatures: List<Pair<Int, String>> = listOf(
                2 to "2/4 (Marcha)",
                3 to "3/4 (Valsa)",
                4 to "4/4 (Padrão)",
                5 to "5/4 (Ímpar)",
                6 to "6/8 (Composto)",
                7 to "7/8 (Prog/Metal)"
            )
            signatures.forEach { item: Pair<Int, String> ->
                val beats = item.first
                val label = item.second
                FilterChip(
                    selected = beatsPerBar == beats,
                    onClick = {
                        onBeatsChange(beats)
                        if (metroOn) NativeAudioBridge.setMetronome(true, bpm, beats)
                    },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("3. VELOCIDADE DO CLICK (BPM) E TAP TEMPO", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = { onMetroToggle(!metroOn) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (metroOn) Color(0xFF00C853) else Color(0xFF2E2E2E)
                )
            ) {
                Text(
                    text = if (metroOn) "PARAR CLICK" else "INICIAR CLICK",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = {
                    val now = System.currentTimeMillis()
                    val recent = (tapTimes + now).filter { now - it < 2500L }.takeLast(4)
                    tapTimes = recent
                    if (recent.size >= 2) {
                        val avgMs = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
                        val tappedBpm = (60000f / avgMs).coerceIn(40f, 260f)
                        onBpmChange(tappedBpm)
                        if (metroOn) NativeAudioBridge.setMetronome(true, tappedBpm, beatsPerBar)
                    }
                }
            ) {
                Text("TAP TEMPO", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(onClick = {
                val next = (bpm - 1f).coerceAtLeast(40f)
                onBpmChange(next)
                if (metroOn) NativeAudioBridge.setMetronome(true, next, beatsPerBar)
            }) { Text("-1 BPM", fontWeight = FontWeight.Bold) }

            Text("${bpm.toInt()} BPM", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 20.sp)

            OutlinedButton(onClick = {
                val next = (bpm + 1f).coerceAtMost(260f)
                onBpmChange(next)
                if (metroOn) NativeAudioBridge.setMetronome(true, next, beatsPerBar)
            }) { Text("+1 BPM", fontWeight = FontWeight.Bold) }
        }

        Slider(
            value = bpm,
            onValueChange = {
                onBpmChange(it)
                if (metroOn) NativeAudioBridge.setMetronome(true, it, beatsPerBar)
            },
            valueRange = 40f..260f
        )

        if (showFlash) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (b in 1..beatsPerBar) {
                    val isActive = metroOn && currentBeat == b
                    val activeColor = if (b == 1) Color(0xFFFF6D00) else Color(0xFF00E676)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .background(
                                if (isActive) activeColor else Color(0xFF1E1E1E),
                                RoundedCornerShape(6.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$b",
                            color = if (isActive) Color.Black else Color.Gray,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("FERRAMENTAS PARA TESTAR CABOS E CAIXAS", color = Color(0xFFFF9100), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = testTone == 0,
                onClick = { testTone = 0; NativeAudioBridge.setTestTone(0) },
                label = { Text("Desligado", fontSize = 12.sp) }
            )
            FilterChip(
                selected = testTone == 1,
                onClick = { testTone = 1; NativeAudioBridge.setTestTone(1) },
                label = { Text("Apito 1kHz (Testar Cabo)", fontSize = 12.sp) }
            )
            FilterChip(
                selected = testTone == 2,
                onClick = { testTone = 2; NativeAudioBridge.setTestTone(2) },
                label = { Text("Chiado Rosa (Testar PA)", fontSize = 12.sp) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VsPlayerTab(
    band: BandProfile,
    onUpdateBand: (BandProfile) -> Unit
) {
    val context = LocalContext.current
    var selectedTrackIndex by remember(band.id) { mutableIntStateOf(0) }
    if (selectedTrackIndex >= band.vsTracks.size) selectedTrackIndex = 0

    // Roteamento exclusivo do VS: 0 = Estéreo (L+R), 1 = Só Esquerda (L), 2 = Só Direita (R)
    var vsChannelRoute by remember { mutableIntStateOf(2) }
    var vsVolume by remember { mutableFloatStateOf(0.85f) }
    var autoPauseAtEnd by remember { mutableStateOf(true) }

    var isPlaying by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var totalDurationMs by remember { mutableIntStateOf(1) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun applyStereoBalance(mp: MediaPlayer?, route: Int, vol: Float) {
        if (mp == null) return
        val left = when (route) {
            1 -> vol
            2 -> 0f
            else -> vol
        }
        val right = when (route) {
            1 -> 0f
            2 -> vol
            else -> vol
        }
        mp.setVolume(left, right)
    }

    fun stopVsPlayer() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        isPlaying = false
        isPaused = false
        currentPosMs = 0
    }

    fun playTrackAtIndex(index: Int) {
        val track = band.vsTracks.getOrNull(index) ?: return
        selectedTrackIndex = index
        stopVsPlayer()
        errorMsg = null
        try {
            val uri = Uri.parse(track.uriString)
            val mp = MediaPlayer().apply {
                setDataSource(context, uri)
                prepare()
                applyStereoBalance(this, vsChannelRoute, vsVolume)
                start()
                setOnCompletionListener {
                    if (autoPauseAtEnd) {
                        isPlaying = false
                        isPaused = false
                        currentPosMs = 0
                    } else if (index + 1 < band.vsTracks.size) {
                        playTrackAtIndex(index + 1)
                    } else {
                        isPlaying = false
                        isPaused = false
                        currentPosMs = 0
                    }
                }
            }
            mediaPlayer = mp
            totalDurationMs = mp.duration.coerceAtLeast(1)
            currentPosMs = 0
            isPlaying = true
            isPaused = false
        } catch (e: Exception) {
            errorMsg = "Não foi possível abrir este arquivo. Reimporte o VS da pasta do celular."
            stopVsPlayer()
        }
    }

    val importVsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            val trackName = queryFileNameFromUri(context, uri)
            val updatedTracks = band.vsTracks + VsTrackItem(
                name = trackName,
                uriString = uri.toString()
            )
            onUpdateBand(band.copy(vsTracks = updatedTracks))
            selectedTrackIndex = updatedTracks.lastIndex
        }
    }

    LaunchedEffect(isPlaying, isPaused) {
        while (isPlaying && !isPaused) {
            val mp = mediaPlayer
            if (mp != null && mp.isPlaying) {
                currentPosMs = mp.currentPosition
                totalDurationMs = mp.duration.coerceAtLeast(1)
            }
            delay(200L)
        }
    }

    DisposableEffect(band.id) {
        onDispose { stopVsPlayer() }
    }

    val activeTrack = band.vsTracks.getOrNull(selectedTrackIndex)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121212), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("PLAYER DE VS: ${band.name.uppercase()}", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Button(onClick = { importVsLauncher.launch(arrayOf("audio/*")) }) {
                Text("+ Adicionar VS", fontSize = 12.sp)
            }
        }

        // 1. Direcionamento de Canal do VS (Para separar do Click e evitar loop)
        Text("1. CANAL DE SAÍDA DO VS (ISOLADO DO CLICK):", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val channelOptions: List<Pair<Int, String>> = listOf(
                2 to "Só Direita (R)",
                1 to "Só Esquerda (L)",
                0 to "Estéreo (L + R)"
            )
            channelOptions.forEach { item: Pair<Int, String> ->
                val id = item.first
                val label = item.second
                FilterChip(
                    selected = vsChannelRoute == id,
                    onClick = {
                        vsChannelRoute = id
                        applyStereoBalance(mediaPlayer, vsChannelRoute, vsVolume)
                    },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }

        // 2. Volume do VS e Trava de Palco (Auto-Pause)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Volume do VS: ${(vsVolume * 100).toInt()}%", color = Color.White, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pausar ao terminar", color = Color.LightGray, fontSize = 11.sp)
                Spacer(modifier = Modifier.width(6.dp))
                Switch(
                    checked = autoPauseAtEnd,
                    onCheckedChange = { autoPauseAtEnd = it }
                )
            }
        }
        Slider(
            value = vsVolume,
            onValueChange = {
                vsVolume = it
                applyStereoBalance(mediaPlayer, vsChannelRoute, vsVolume)
            },
            valueRange = 0f..1f
        )

        // 3. Painel de Transporte do Player de VS
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A242B)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = activeTrack?.name ?: "Nenhum VS selecionado",
                    color = if (isPlaying) Color(0xFF00E676) else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )

                Slider(
                    value = currentPosMs.toFloat().coerceIn(0f, totalDurationMs.toFloat()),
                    onValueChange = { newPos ->
                        currentPosMs = newPos.toInt()
                        mediaPlayer?.seekTo(currentPosMs)
                    },
                    valueRange = 0f..totalDurationMs.toFloat(),
                    enabled = activeTrack != null && mediaPlayer != null
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatDurationSeconds(currentPosMs / 1000), color = Color.LightGray, fontSize = 11.sp)
                    Text(formatDurationSeconds(totalDurationMs / 1000), color = Color.LightGray, fontSize = 11.sp)
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            if (band.vsTracks.isNotEmpty()) {
                                val prev = if (selectedTrackIndex > 0) selectedTrackIndex - 1 else band.vsTracks.lastIndex
                                playTrackAtIndex(prev)
                            }
                        },
                        enabled = band.vsTracks.isNotEmpty()
                    ) {
                        Text("⏮ Anterior", fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            if (band.vsTracks.isEmpty()) return@Button
                            val mp = mediaPlayer
                            if (mp == null) {
                                playTrackAtIndex(selectedTrackIndex)
                            } else if (mp.isPlaying) {
                                mp.pause()
                                isPaused = true
                            } else {
                                mp.start()
                                isPaused = false
                            }
                        },
                        enabled = band.vsTracks.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlaying && !isPaused) Color(0xFFFF9100) else Color(0xFF00C853)
                        )
                    ) {
                        Text(
                            text = if (isPlaying && !isPaused) "⏸ PAUSAR" else "▶ TOCAR VS",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    Button(
                        onClick = { stopVsPlayer() },
                        enabled = isPlaying || isPaused,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                    ) {
                        Text("■ STOP", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            if (band.vsTracks.isNotEmpty()) {
                                val next = if (selectedTrackIndex + 1 < band.vsTracks.size) selectedTrackIndex + 1 else 0
                                playTrackAtIndex(next)
                            }
                        },
                        enabled = band.vsTracks.isNotEmpty()
                    ) {
                        Text("⏭ Próximo", fontSize = 12.sp)
                    }
                }
            }
        }

        if (errorMsg != null) {
            Text(errorMsg!!, color = Color(0xFFFF5252), fontSize = 12.sp)
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("PLAYLIST DE VS DA BANDA (${band.vsTracks.size})", color = Color.LightGray, fontWeight = FontWeight.Bold, fontSize = 12.sp)

        if (band.vsTracks.isEmpty()) {
            Text(
                text = "Nenhum VS cadastrado para ${band.name}. Toque em '+ Adicionar VS' acima para importar faixas MP3/WAV.",
                color = Color.Gray,
                fontSize = 12.sp
            )
        } else {
            band.vsTracks.forEachIndexed { idx: Int, track: VsTrackItem ->
                val isSelected = idx == selectedTrackIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) Color(0xFF1D353D) else Color(0xFF1A1A1A),
                            RoundedCornerShape(6.dp)
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) Color(0xFF00E5FF) else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .clickable { playTrackAtIndex(idx) }
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${idx + 1}. ${track.name}",
                        color = if (isSelected) Color(0xFF00E5FF) else Color.White,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        if (isSelected) stopVsPlayer()
                        val updated = band.vsTracks.toMutableList().apply { removeAt(idx) }
                        onUpdateBand(band.copy(vsTracks = updated))
                        selectedTrackIndex = 0
                    }) {
                        Text("Excluir", color = Color(0xFFFF5252), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordingsManagerTab() {
    val context = LocalContext.current
    var filterCategory by remember { mutableStateOf("TODOS") }
    var files by remember {
        mutableStateOf(
            NativeAudioBridge.getRecordingsDir(context)
                .listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?: emptyList()
        )
    }

    var currentPlayingPath by remember { mutableStateOf<String?>(null) }
    var isPaused by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var totalDurationMs by remember { mutableIntStateOf(1) }

    var renamingFile by remember { mutableStateOf<File?>(null) }
    var renameText by remember { mutableStateOf("") }

    fun refreshFiles() {
        files = NativeAudioBridge.getRecordingsDir(context)
            .listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    LaunchedEffect(currentPlayingPath, isPaused) {
        while (currentPlayingPath != null && !isPaused) {
            val mp = mediaPlayer
            if (mp != null && mp.isPlaying) {
                currentPosMs = mp.currentPosition
                totalDurationMs = mp.duration.coerceAtLeast(1)
            }
            delay(250L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { mediaPlayer?.release() }
    }

    val filteredFiles = files.filter { file: File ->
        when (filterCategory) {
            "ENSAIO" -> file.name.startsWith("ENSAIO_", ignoreCase = true) || !file.name.startsWith("SHOW_", ignoreCase = true)
            "SHOW" -> file.name.startsWith("SHOW_", ignoreCase = true)
            else -> true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121212), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("GRAVAÇÕES (ENSAIO E SHOW)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            OutlinedButton(onClick = { refreshFiles() }) {
                Text("Atualizar", fontSize = 11.sp)
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = filterCategory == "TODOS",
                onClick = { filterCategory = "TODOS" },
                label = { Text("Todas (${files.size})", fontSize = 11.sp) }
            )
            FilterChip(
                selected = filterCategory == "ENSAIO",
                onClick = { filterCategory = "ENSAIO" },
                label = { Text("Ensaios", fontSize = 11.sp) }
            )
            FilterChip(
                selected = filterCategory == "SHOW",
                onClick = { filterCategory = "SHOW" },
                label = { Text("Shows ao Vivo", fontSize = 11.sp) }
            )
        }

        if (currentPlayingPath != null) {
            val activeName = File(currentPlayingPath!!).name
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A282D)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Ouvindo Gravação: $activeName", color = Color(0xFF00E676), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Slider(
                        value = currentPosMs.toFloat().coerceIn(0f, totalDurationMs.toFloat()),
                        onValueChange = { newPos ->
                            currentPosMs = newPos.toInt()
                            mediaPlayer?.seekTo(currentPosMs)
                        },
                        valueRange = 0f..totalDurationMs.toFloat()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatDurationSeconds(currentPosMs / 1000)} / ${formatDurationSeconds(totalDurationMs / 1000)}",
                            color = Color.LightGray,
                            fontSize = 11.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                val mp = mediaPlayer
                                if (mp != null) {
                                    if (mp.isPlaying) {
                                        mp.pause()
                                        isPaused = true
                                    } else {
                                        mp.start()
                                        isPaused = false
                                    }
                                }
                            }) {
                                Text(if (isPaused) "CONTINUAR" else "PAUSAR", fontSize = 11.sp)
                            }
                            Button(
                                onClick = {
                                    mediaPlayer?.stop()
                                    mediaPlayer?.release()
                                    mediaPlayer = null
                                    currentPlayingPath = null
                                    isPaused = false
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                            ) {
                                Text("PARAR", fontSize = 11.sp, color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        if (filteredFiles.isEmpty()) {
            Text(
                text = "Nenhuma gravação encontrada nesta categoria. Use o gravador lá no topo!",
                color = Color.Gray,
                fontSize = 12.sp
            )
        } else {
            filteredFiles.forEach { file: File ->
                val isShow = file.name.startsWith("SHOW_", ignoreCase = true)
                val sizeMb = file.length() / (1024.0 * 1024.0)
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1C1C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .padding(10.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isShow) Color(0xFFFF6D00) else Color(0xFF00838F),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isShow) "SHOW" else "ENSAIO",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = file.name,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text("${"%.1f".format(sizeMb)} MB • WAV 24-bit", color = Color.Gray, fontSize = 10.sp)

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Button(onClick = {
                                mediaPlayer?.release()
                                mediaPlayer = MediaPlayer().apply {
                                    setDataSource(file.absolutePath)
                                    prepare()
                                    start()
                                    setOnCompletionListener {
                                        currentPlayingPath = null
                                        isPaused = false
                                    }
                                }
                                totalDurationMs = mediaPlayer?.duration?.coerceAtLeast(1) ?: 1
                                currentPosMs = 0
                                isPaused = false
                                currentPlayingPath = file.absolutePath
                            }) {
                                Text("▶ OUVIR", fontSize = 11.sp)
                            }

                            OutlinedButton(onClick = {
                                renamingFile = file
                                renameText = file.nameWithoutExtension
                            }) {
                                Text("Renomear", fontSize = 11.sp, color = Color(0xFF80DEEA))
                            }

                            OutlinedButton(onClick = {
                                if (currentPlayingPath == file.absolutePath) {
                                    mediaPlayer?.stop()
                                    mediaPlayer?.release()
                                    mediaPlayer = null
                                    currentPlayingPath = null
                                }
                                file.delete()
                                refreshFiles()
                            }) {
                                Text("Apagar", fontSize = 11.sp, color = Color(0xFFFF5252))
                            }
                        }
                    }
                }
            }
        }
    }

    if (renamingFile != null) {
        val target = renamingFile!!
        AlertDialog(
            onDismissRequest = { renamingFile = null },
            title = { Text("Renomear Gravação") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Novo nome do arquivo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = renameText.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    if (clean.isNotBlank()) {
                        val dest = File(target.parentFile, "$clean.wav")
                        if (!dest.exists()) {
                            target.renameTo(dest)
                            refreshFiles()
                        }
                    }
                    renamingFile = null
                }) {
                    Text("Salvar Nome")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingFile = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BandSetlistTab(
    band: BandProfile,
    fullscreenMode: Boolean,
    onToggleFullscreen: (Boolean) -> Unit,
    metroOn: Boolean,
    sharedBpm: Float,
    onToggleClickFromStage: () -> Unit,
    onUpdateBand: (BandProfile) -> Unit,
    onLoadSongClick: (Int, Int) -> Unit
) {
    var selectedSongIndex by remember(band.id) { mutableIntStateOf(0) }
    if (selectedSongIndex >= band.songs.size) selectedSongIndex = 0

    var showSongEditor by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<SongItem?>(null) }
    var fontSizeSp by remember { mutableFloatStateOf(20f) }

    val currentSong = band.songs.getOrNull(selectedSongIndex)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121212), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (fullscreenMode) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = { onToggleFullscreen(false) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E2E2E))
                ) {
                    Text("Sair Tela Cheia", fontSize = 12.sp, color = Color.White)
                }

                Button(
                    onClick = onToggleClickFromStage,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (metroOn) Color(0xFF00C853) else Color(0xFF00838F)
                    )
                ) {
                    Text(
                        text = if (metroOn) "PARAR CLICK (${sharedBpm.toInt()})" else "CLICK (${sharedBpm.toInt()} BPM)",
                        fontSize = 12.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(onClick = {
                    if (band.songs.isNotEmpty()) {
                        selectedSongIndex = if (selectedSongIndex + 1 < band.songs.size) selectedSongIndex + 1 else 0
                    }
                }) {
                    Text("Próxima Música ⏭", fontSize = 12.sp)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("REPERTÓRIO: ${band.name.uppercase()}", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Button(onClick = {
                    editingSong = null
                    showSongEditor = true
                }) {
                    Text("+ Nova Música", fontSize = 12.sp)
                }
            }

            band.songs.forEachIndexed { idx: Int, song: SongItem ->
                val isSelected = idx == selectedSongIndex
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) Color(0xFF1D353D) else Color(0xFF1A1A1A),
                            RoundedCornerShape(6.dp)
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) Color(0xFF00E5FF) else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .clickable { selectedSongIndex = idx }
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Tom: ${song.keyTone} • ${song.bpm} BPM • Compasso ${song.beatsPerBar}/4", color = Color(0xFFFFEA00), fontSize = 12.sp)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedButton(onClick = { onLoadSongClick(song.bpm, song.beatsPerBar) }) {
                            Text("Usar no Click", fontSize = 11.sp)
                        }
                        TextButton(onClick = {
                            editingSong = song
                            showSongEditor = true
                        }) {
                            Text("Editar", fontSize = 12.sp, color = Color(0xFF80DEEA))
                        }
                        if (band.songs.size > 1) {
                            TextButton(onClick = {
                                val updatedSongs = band.songs.toMutableList().apply { removeAt(idx) }
                                onUpdateBand(band.copy(songs = updatedSongs))
                                selectedSongIndex = 0
                            }) {
                                Text("Excluir", fontSize = 12.sp, color = Color(0xFFFF5252))
                            }
                        }
                    }
                }
            }
        }

        if (currentSong != null) {
            HorizontalDivider(color = Color.DarkGray)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${currentSong.title} (${currentSong.bpm} BPM)",
                    color = Color(0xFFFFEA00),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                OutlinedButton(onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(14f) }) { Text("A-") }
                OutlinedButton(onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(38f) }) { Text("A+") }
                if (!fullscreenMode) {
                    OutlinedButton(onClick = { onToggleFullscreen(true) }) {
                        Text("Tela Cheia Show", fontSize = 11.sp, color = Color(0xFF00E5FF))
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black, RoundedCornerShape(6.dp))
                    .border(1.dp, Color.DarkGray, RoundedCornerShape(6.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = currentSong.lyrics.ifBlank { "Sem letra cadastrada. Toque em 'Editar' na música acima para escrever." },
                    color = Color.White,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp + 6f).sp
                )
            }
        }
    }

    if (showSongEditor) {
        SongEditorDialog(
            existingSong = editingSong,
            onDismiss = { showSongEditor = false },
            onSave = { savedSong: SongItem ->
                val updatedSongs = band.songs.toMutableList()
                if (editingSong == null) {
                    updatedSongs.add(savedSong)
                    selectedSongIndex = updatedSongs.lastIndex
                } else {
                    val idx = updatedSongs.indexOfFirst { it.id == savedSong.id }
                    if (idx >= 0) updatedSongs[idx] = savedSong
                }
                onUpdateBand(band.copy(songs = updatedSongs))
                showSongEditor = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongEditorDialog(
    existingSong: SongItem?,
    onDismiss: () -> Unit,
    onSave: (SongItem) -> Unit
) {
    var title by remember { mutableStateOf(existingSong?.title ?: "") }
    var bpmText by remember { mutableStateOf((existingSong?.bpm ?: 120).toString()) }
    var beatsPerBar by remember { mutableIntStateOf(existingSong?.beatsPerBar ?: 4) }
    var keyTone by remember { mutableStateOf(existingSong?.keyTone ?: "Em") }
    var lyrics by remember { mutableStateOf(existingSong?.lyrics ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existingSong == null) "Adicionar Música" else "Editar Música") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nome da Música") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bpmText,
                        onValueChange = { bpmText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("BPM") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = keyTone,
                        onValueChange = { keyTone = it },
                        label = { Text("Tom (ex: Em)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Compasso da música:", fontSize = 12.sp, color = Color.LightGray)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 3, 4, 5, 6, 7).forEach { b: Int ->
                        FilterChip(
                            selected = beatsPerBar == b,
                            onClick = { beatsPerBar = b },
                            label = { Text("$b tempos", fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = lyrics,
                    onValueChange = { lyrics = it },
                    label = { Text("Letra, Cifra ou Anotações de Palco") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val cleanTitle = title.ifBlank { "Música Sem Nome" }
                val parsedBpm = bpmText.toIntOrNull()?.coerceIn(40, 260) ?: 120
                onSave(
                    SongItem(
                        id = existingSong?.id ?: UUID.randomUUID().toString(),
                        title = cleanTitle,
                        bpm = parsedBpm,
                        beatsPerBar = beatsPerBar,
                        keyTone = keyTone.ifBlank { "-" },
                        lyrics = lyrics
                    )
                )
            }) {
                Text("Salvar Música")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
