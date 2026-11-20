package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
    val keyTone: String,
    val lyrics: String
)

data class BandProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val songs: List<SongItem>
)

object StageStorage {
    private const val PREFS_NAME = "stagereaper_bands_v1"
    private const val KEY_DATA = "bands_json"

    fun loadBands(context: Context): List<BandProfile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_DATA, null)
        if (raw.isNullOrBlank()) {
            return defaultBands()
        }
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
                            keyTone = s.optString("keyTone", "Em"),
                            lyrics = s.optString("lyrics", "")
                        )
                    )
                }
                list.add(
                    BandProfile(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "Banda"),
                        songs = songs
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
                s.put("keyTone", song.keyTone)
                s.put("lyrics", song.lyrics)
                songsArr.put(s)
            }
            obj.put("songs", songsArr)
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
                    keyTone = "Em",
                    lyrics = "Intro: Bateria + Synth Strings\n\nRefrão:\nEm cada folha, uma alma reina...\n\n[Virada dupla antes do solo de guitarra]"
                ),
                SongItem(
                    title = "02. Ecos do Vale",
                    bpm = 128,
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
                    keyTone = "D",
                    lyrics = "Checar retorno de bateria antes da primeira música."
                )
            )
        )
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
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

@Composable
fun StageReaperApp() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp

    var selectedTab by remember { mutableIntStateOf(0) }

    // Estados do Motor e Tela
    var engineRunning by remember { mutableStateOf(false) }
    var fullStudioMode by remember { mutableStateOf(true) }
    var showVuMeter by remember { mutableStateOf(true) }
    var showGrMeter by remember { mutableStateOf(true) }
    var showRtaGraph by remember { mutableStateOf(true) }
    var showMetroFlash by remember { mutableStateOf(true) }
    var usbStatusText by remember { mutableStateOf("Áudio: Celular / Placa USB Auto") }

    // Bandas e Repertório salvos no aparelho
    var bands by remember { mutableStateOf(StageStorage.loadBands(context)) }
    var selectedBandIndex by remember { mutableIntStateOf(0) }
    if (selectedBandIndex >= bands.size) selectedBandIndex = 0
    val currentBand = bands[selectedBandIndex]

    var showBandManager by remember { mutableStateOf(false) }

    // BPM compartilhado entre Repertório e Click
    var sharedBpm by remember { mutableFloatStateOf(120f) }

    // Medidores em tempo real
    var peakDb by remember { mutableFloatStateOf(-96f) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var currentChapter by remember { mutableIntStateOf(1) }
    var isRecording by remember { mutableStateOf(false) }

    LaunchedEffect(engineRunning, fullStudioMode) {
        while (engineRunning) {
            peakDb = NativeAudioBridge.getInputPeakDb()
            grDb = NativeAudioBridge.getGainReductionDb()
            currentChapter = NativeAudioBridge.getCurrentChapter()
            delay(if (fullStudioMode) 25L else 120L)
        }
    }

    val mainScrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(mainScrollState)
            .padding(12.dp)
    ) {
        // 1. BARRA SUPERIOR: Ligar Som + Escolher Banda + Economia de Bateria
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
                            context.startForegroundService(Intent(context, AudioEngineService::class.java))
                            val (inId, outId) = NativeAudioBridge.findUsbAudioDevices(context)
                            usbStatusText = if (inId != 0 || outId != 0) {
                                "Placa USB Conectada (ID $inId/$outId)"
                            } else {
                                "Usando Microfone/Fone do Celular"
                            }
                            engineRunning = NativeAudioBridge.startEngine(inId, outId)
                        } else {
                            NativeAudioBridge.stopEngine()
                            engineRunning = false
                            isRecording = false
                        }
                    }
                )

                BandSelectorBar(
                    bands = bands,
                    selectedIndex = selectedBandIndex,
                    onSelectIndex = { selectedBandIndex = it },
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
            // Layout adaptado para celular em pé (Retrato)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                EnginePowerButton(
                    engineRunning = engineRunning,
                    onToggle = {
                        if (!engineRunning) {
                            context.startForegroundService(Intent(context, AudioEngineService::class.java))
                            val (inId, outId) = NativeAudioBridge.findUsbAudioDevices(context)
                            usbStatusText = if (inId != 0 || outId != 0) {
                                "Placa USB Conectada (ID $inId/$outId)"
                            } else {
                                "Usando Microfone/Fone do Celular"
                            }
                            engineRunning = NativeAudioBridge.startEngine(inId, outId)
                        } else {
                            NativeAudioBridge.stopEngine()
                            engineRunning = false
                            isRecording = false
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
            Spacer(modifier = Modifier.height(8.dp))
            BandSelectorBar(
                bands = bands,
                selectedIndex = selectedBandIndex,
                onSelectIndex = { selectedBandIndex = it },
                onOpenManager = { showBandManager = true }
            )
        }

        Text(
            text = usbStatusText,
            color = Color(0xFF80DEEA),
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
        )

        // 2. BOTÕES RÁPIDOS DE TELA (Linguagem Simples)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VisualToggleChip("Nível Entrada", showVuMeter, Modifier.weight(1f)) { showVuMeter = it }
            VisualToggleChip("Compressor", showGrMeter, Modifier.weight(1f)) { showGrMeter = it }
            VisualToggleChip("Frequências", showRtaGraph, Modifier.weight(1f)) { showRtaGraph = it }
            VisualToggleChip("Luz do Click", showMetroFlash, Modifier.weight(1f)) { showMetroFlash = it }
        }

        // 3. GRAVADOR DO ENSAIO / SHOW
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161616)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .padding(10.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (!isRecording && engineRunning) {
                            val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                            val cleanBand = currentBand.name.replace(" ", "_")
                            isRecording = NativeAudioBridge.startRecording(dir, "${cleanBand}_$stamp", 15)
                        } else if (isRecording) {
                            NativeAudioBridge.stopRecording()
                            isRecording = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) Color.Red else Color(0xFF2E2E2E)
                    )
                ) {
                    Text(
                        text = if (isRecording) "PARAR GRAVAÇÃO (Parte $currentChapter)" else "● GRAVAR ENSAIO (WAV)",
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
                        Text("PRÓXIMA MÚSICA", fontSize = 11.sp, color = Color.White)
                    }
                }
            }
        }

        // 4. MEDIDORES DE VOLUME E COMPRESSOR
        if (showVuMeter || showGrMeter) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showVuMeter) {
                    MeterBar(
                        label = "SINAL DE ENTRADA: ${"%.1f".format(peakDb)} dB",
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

        // 5. ABAS PRINCIPAIS EM PORTUGUÊS CLARO
        val tabTitles = listOf("SOM / EFEITOS", "CLICK / SAÍDAS", "GRAVAÇÕES", "BANDAS / LETRAS")
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color(0xFF101010),
            edgePadding = 4.dp
        ) {
            tabTitles.forEachIndexed { index, title ->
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

        Spacer(modifier = Modifier.height(10.dp))

        // 6. CONTEÚDO DA ABA SELECIONADA
        when (selectedTab) {
            0 -> MixerChannelStripTab(showRtaGraph)
            1 -> StageRoutingTab(
                showFlash = showMetroFlash,
                bpm = sharedBpm,
                onBpmChange = { sharedBpm = it }
            )
            2 -> InternalPlayerTab()
            3 -> BandSetlistTab(
                band = currentBand,
                onUpdateBand = { updatedBand ->
                    val newList = bands.toMutableList()
                    newList[selectedBandIndex] = updatedBand
                    bands = newList
                    StageStorage.saveBands(context, newList)
                },
                onLoadSongBpm = { songBpm ->
                    sharedBpm = songBpm.toFloat()
                    selectedTab = 1
                }
            )
        }

        Spacer(modifier = Modifier.height(36.dp))
    }

    // DIÁLOGO PARA CRIAR, RENOMEAR OU EXCLUIR BANDAS
    if (showBandManager) {
        BandManagerDialog(
            bands = bands,
            selectedIndex = selectedBandIndex,
            onDismiss = { showBandManager = false },
            onSaveAll = { updatedBands, newSelectedIdx ->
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

@Composable
fun BandSelectorBar(
    bands: List<BandProfile>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    onOpenManager: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                bands.forEachIndexed { index, band ->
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
            Text("Editar Bandas", fontSize = 11.sp, color = Color.White)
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
                Text("Selecione uma banda para renomear ou excluir:", fontSize = 12.sp, color = Color.LightGray)
                editableBands.forEachIndexed { idx, band ->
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
fun VisualToggleChip(label: String, checked: Boolean, modifier: Modifier = Modifier, onToggle: (Boolean) -> Unit) {
    FilterChip(
        selected = checked,
        onClick = { onToggle(!checked) },
        modifier = modifier,
        label = { Text(label, fontSize = 10.sp, maxLines = 1) }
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
    var compRatio by remember { mutableFloatStateOf(4f) }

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

@Composable
fun StageRoutingTab(
    showFlash: Boolean,
    bpm: Float,
    onBpmChange: (Float) -> Unit
) {
    var clickRoute by remember { mutableIntStateOf(1) }
    var metroOn by remember { mutableStateOf(false) }
    var testTone by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121212), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("ONDE VAI SAIR O CLICK (METRÔNOMO)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text("Escolha se o click vai só para o seu fone (L) ou para ambos os lados:", color = Color.LightGray, fontSize = 12.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val routes = listOf(0 to "Mudo", 1 to "Só Fone (L)", 2 to "Só Mesa (R)", 3 to "Fone + Mesa")
            routes.forEach { (id, label) ->
                FilterChip(
                    selected = clickRoute == id,
                    onClick = {
                        clickRoute = id
                        NativeAudioBridge.setClickRoute(id)
                    },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("CONTROLE DO CLICK (ANDAMENTO)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = {
                    metroOn = !metroOn
                    NativeAudioBridge.setMetronome(metroOn, bpm, 4)
                },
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

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    val next = (bpm - 1f).coerceAtLeast(40f)
                    onBpmChange(next)
                    if (metroOn) NativeAudioBridge.setMetronome(true, next, 4)
                }) { Text("-1") }

                Text("${bpm.toInt()} BPM", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 18.sp)

                OutlinedButton(onClick = {
                    val next = (bpm + 1f).coerceAtMost(260f)
                    onBpmChange(next)
                    if (metroOn) NativeAudioBridge.setMetronome(true, next, 4)
                }) { Text("+1") }
            }
        }

        Slider(
            value = bpm,
            onValueChange = {
                onBpmChange(it)
                if (metroOn) NativeAudioBridge.setMetronome(true, it, 4)
            },
            valueRange = 40f..260f
        )

        if (showFlash && metroOn) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(Color(0xFF1B5E20), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("Click Ativo em ${bpm.toInt()} BPM", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text("FERRAMENTAS PARA TESTAR CABOS E CAIXAS", color = Color(0xFFFF9100), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = testTone == 0,
                onClick = { testTone = 0; NativeAudioBridge.setTestTone(0) },
                label = { Text("Desligado", fontSize = 11.sp) }
            )
            FilterChip(
                selected = testTone == 1,
                onClick = { testTone = 1; NativeAudioBridge.setTestTone(1) },
                label = { Text("Apito 1kHz (Testar Cabo)", fontSize = 11.sp) }
            )
            FilterChip(
                selected = testTone == 2,
                onClick = { testTone = 2; NativeAudioBridge.setTestTone(2) },
                label = { Text("Chiado Rosa (Testar PA)", fontSize = 11.sp) }
            )
        }
    }
}

@Composable
fun InternalPlayerTab() {
    val context = LocalContext.current
    var files by remember {
        mutableStateOf(
            NativeAudioBridge.getRecordingsDir(context)
                .listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?: emptyList()
        )
    }
    var currentPlaying by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer.create(context, uri).apply { start() }
            currentPlaying = "Música / VS Importado"
        }
    }

    DisposableEffect(Unit) {
        onDispose { mediaPlayer?.release() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121212), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("PLAYER DE VS E ENSAIOS GRAVADOS", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 14.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { importLauncher.launch(arrayOf("audio/*")) }) {
                Text("Abrir MP3 / WAV do Celular", fontSize = 12.sp)
            }
            OutlinedButton(onClick = {
                files = NativeAudioBridge.getRecordingsDir(context)
                    .listFiles()
                    ?.sortedByDescending { it.lastModified() }
                    ?: emptyList()
            }) {
                Text("Atualizar Lista", fontSize = 12.sp)
            }
            if (mediaPlayer != null) {
                Button(
                    onClick = {
                        mediaPlayer?.stop()
                        mediaPlayer?.release()
                        mediaPlayer = null
                        currentPlaying = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("PARAR", fontSize = 12.sp, color = Color.White)
                }
            }
        }

        if (currentPlaying != null) {
            Text("Tocando agora: $currentPlaying", color = Color(0xFF00E676), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        if (files.isEmpty()) {
            Text("Nenhuma gravação salva ainda. Use o botão 'GRAVAR ENSAIO' lá em cima.", color = Color.Gray, fontSize = 12.sp)
        } else {
            files.forEach { file ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1C1C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .padding(10.dp)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${file.length() / (1024 * 1024)} MB • WAV 24-bit", color = Color.Gray, fontSize = 10.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = {
                                mediaPlayer?.release()
                                mediaPlayer = MediaPlayer().apply {
                                    setDataSource(file.absolutePath)
                                    prepare()
                                    start()
                                }
                                currentPlaying = file.name
                            }) {
                                Text("TOCAR", fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = {
                                if (currentPlaying == file.name) {
                                    mediaPlayer?.stop()
                                    mediaPlayer?.release()
                                    mediaPlayer = null
                                    currentPlaying = null
                                }
                                file.delete()
                                files = NativeAudioBridge.getRecordingsDir(context)
                                    .listFiles()
                                    ?.sortedByDescending { it.lastModified() }
                                    ?: emptyList()
                            }) {
                                Text("Apagar", fontSize = 11.sp, color = Color(0xFFFF5252))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BandSetlistTab(
    band: BandProfile,
    onUpdateBand: (BandProfile) -> Unit,
    onLoadSongBpm: (Int) -> Unit
) {
    var selectedSongIndex by remember { mutableIntStateOf(0) }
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

        // Lista de músicas da banda para selecionar, editar ou excluir
        band.songs.forEachIndexed { idx, song ->
            val isSelected = idx == selectedSongIndex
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
                    .clickable { selectedSongIndex = idx }
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("Tom: ${song.keyTone} • ${song.bpm} BPM", color = Color(0xFFFFEA00), fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { onLoadSongBpm(song.bpm) }) {
                        Text("Usar BPM", fontSize = 10.sp)
                    }
                    TextButton(onClick = {
                        editingSong = song
                        showSongEditor = true
                    }) {
                        Text("Editar", fontSize = 11.sp, color = Color(0xFF80DEEA))
                    }
                    if (band.songs.size > 1) {
                        TextButton(onClick = {
                            val updatedSongs = band.songs.toMutableList().apply { removeAt(idx) }
                            onUpdateBand(band.copy(songs = updatedSongs))
                            selectedSongIndex = 0
                        }) {
                            Text("Excluir", fontSize = 11.sp, color = Color(0xFFFF5252))
                        }
                    }
                }
            }
        }

        if (currentSong != null) {
            HorizontalDivider(color = Color.DarkGray)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Letra / Notas da Música", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tamanho: ${fontSizeSp.toInt()}", color = Color.LightGray, fontSize = 11.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedButton(onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(14f) }) { Text("A-") }
                    Spacer(modifier = Modifier.width(4.dp))
                    OutlinedButton(onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(36f) }) { Text("A+") }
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
            onSave = { savedSong ->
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

@Composable
fun SongEditorDialog(
    existingSong: SongItem?,
    onDismiss: () -> Unit,
    onSave: (SongItem) -> Unit
) {
    var title by remember { mutableStateOf(existingSong?.title ?: "") }
    var bpmText by remember { mutableStateOf((existingSong?.bpm ?: 120).toString()) }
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
                        label = { Text("BPM (Andamento)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = keyTone,
                        onValueChange = { keyTone = it },
                        label = { Text("Tom (ex: Em, G)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = lyrics,
                    onValueChange = { lyrics = it },
                    label = { Text("Letra, Cifra ou Anotações de Palco") },
                    minLines = 5,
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
