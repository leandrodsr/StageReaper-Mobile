package com.stagereaper.console

import android.Manifest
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
        permLauncher.launch(Manifest.permission.RECORD_AUDIO)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF0D0D0D))) {
                StageReaperApp()
            }
        }
    }
}

@Composable
fun StageReaperApp() {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }

    // Estados do Motor & Bateria
    var engineRunning by remember { mutableStateOf(false) }
    var fullStudioMode by remember { mutableStateOf(true) } // Tudo ON por padrão
    var showVuMeter by remember { mutableStateOf(true) }
    var showGrMeter by remember { mutableStateOf(true) }
    var showRtaGraph by remember { mutableStateOf(true) }
    var showMetroFlash by remember { mutableStateOf(true) }

    // Perfil da Banda
    val bands = listOf("Pietà Noir", "Lunna Rock", "Blackburn", "Trinca do Rock")
    var selectedBand by remember { mutableStateOf(bands[0]) }

    // Telemetria em tempo real
    var peakDb by remember { mutableFloatStateOf(-96f) }
    var grDb by remember { mutableFloatStateOf(0f) }
    var currentChapter by remember { mutableIntStateOf(1) }
    var isRecording by remember { mutableStateOf(false) }

    // Loop de leitura dos medidores (60 FPS no Full Studio, 8 FPS no Economia)
    LaunchedEffect(engineRunning, fullStudioMode) {
        while (engineRunning) {
            peakDb = NativeAudioBridge.getInputPeakDb()
            grDb = NativeAudioBridge.getGainReductionDb()
            currentChapter = NativeAudioBridge.getCurrentChapter()
            delay(if (fullStudioMode) 16L else 125L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(10.dp)
    ) {
        // BARRA SUPERIOR: Status Motor + Seletor Banda + Modo Bateria/Full Studio
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    if (!engineRunning) {
                        context.startForegroundService(Intent(context, AudioEngineService::class.java))
                        val (inId, outId) = NativeAudioBridge.findUsbAudioDevices(context)
                        engineRunning = NativeAudioBridge.startEngine(inId, outId)
                    } else {
                        NativeAudioBridge.stopEngine()
                        engineRunning = false
                        isRecording = false
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (engineRunning) Color(0xFF00C853) else Color(0xFFD50000)
                )
            ) {
                Text(if (engineRunning) "MOTOR ON" else "LIGAR ÁUDIO", fontWeight = FontWeight.Bold, color = Color.White)
            }

            // Seletor Rápido de Banda
            var expandedBand by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { expandedBand = true }) {
                    Text(selectedBand, color = Color(0xFF00E5FF), fontSize = 12.sp)
                }
                DropdownMenu(expanded = expandedBand, onDismissRequest = { expandedBand = false }) {
                    bands.forEach { band ->
                        DropdownMenuItem(
                            text = { Text(band) },
                            onClick = { selectedBand = band; expandedBand = false }
                        )
                    }
                }
            }

            // Toggle Modo Full Studio vs Economia
            FilterChip(
                selected = fullStudioMode,
                onClick = {
                    fullStudioMode = !fullStudioMode
                    showVuMeter = fullStudioMode
                    showGrMeter = fullStudioMode
                    showRtaGraph = fullStudioMode
                    showMetroFlash = fullStudioMode
                },
                label = { Text(if (fullStudioMode) "TUDO ON" else "ECO BAT", fontSize = 11.sp) }
            )
        }

        // CHAVES INDIVIDUAIS DO QUE APARECE NO ECRÃ
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            VisualToggleChip("VU/Peak", showVuMeter) { showVuMeter = it }
            VisualToggleChip("Comp GR", showGrMeter) { showGrMeter = it }
            VisualToggleChip("RTA", showRtaGraph) { showRtaGraph = it }
            VisualToggleChip("Flash Click", showMetroFlash) { showMetroFlash = it }
        }

        // BARRA DE GRAVAÇÃO ESTILO GOPRO (CAPÍTULOS)
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF121212)),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(8.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (!isRecording && engineRunning) {
                            val dir = NativeAudioBridge.getRecordingsDir(context).absolutePath
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                            val cleanBand = selectedBand.replace(" ", "_")
                            isRecording = NativeAudioBridge.startRecording(dir, "${cleanBand}_$stamp", 15)
                        } else if (isRecording) {
                            NativeAudioBridge.stopRecording()
                            isRecording = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) Color.Red else Color(0xFF333333)
                    )
                ) {
                    Text(if (isRecording) "STOP REC (Pt.$currentChapter)" else "● REC WAV 24b", color = Color.White)
                }

                if (isRecording) {
                    Button(
                        onClick = { NativeAudioBridge.splitNewChapter() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6D00))
                    ) {
                        Text("NOVA MÚSICA (SPLIT)", fontSize = 11.sp, color = Color.White)
                    }
                }
            }
        }

        // MEDIDORES VISUAIS (Condicionais às chaves individuais)
        if (showVuMeter || showGrMeter) {
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showVuMeter) {
                    MeterBar(label = "IN PEAK: ${"%.1f".format(peakDb)} dBFS", value = ((peakDb + 60f) / 60f).coerceIn(0f, 1f), color = Color(0xFF00E676), modifier = Modifier.weight(1f))
                }
                if (showGrMeter) {
                    MeterBar(label = "COMP GR: -${"%.1f".format(grDb)} dB", value = (grDb / 20f).coerceIn(0f, 1f), color = Color(0xFFFF9100), modifier = Modifier.weight(1f))
                }
            }
        }

        // NAVEGAÇÃO ENTRE OS 4 MÓDULOS PRINCIPAIS
        TabRow(selectedTabIndex = selectedTab, containerColor = Color(0xFF0A0A0A)) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("MIXER/FX", fontSize = 11.sp) })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("PALCO/CLICK", fontSize = 11.sp) })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("PLAYER", fontSize = 11.sp) })
            Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("LETRAS/TAB", fontSize = 11.sp) })
        }

        Spacer(modifier = Modifier.height(6.dp))

        when (selectedTab) {
            0 -> MixerChannelStripTab(showRtaGraph)
            1 -> StageRoutingTab(showMetroFlash)
            2 -> InternalPlayerTab()
            3 -> TeleprompterTab(selectedBand)
        }
    }
}

@Composable
fun VisualToggleChip(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    FilterChip(
        selected = checked,
        onClick = { onToggle(!checked) },
        label = { Text(label, fontSize = 10.sp) }
    )
}

@Composable
fun MeterBar(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier.background(Color(0xFF141414), RoundedCornerShape(6.dp)).padding(6.dp)) {
        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(progress = { value }, color = color, trackColor = Color.DarkGray, modifier = Modifier.fillMaxWidth().height(8.dp))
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

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("PRÉ-AMP & FILTROS (BUS 2 XR12)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 13.sp)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Input Trim: ${"%.1f".format(trimDb)} dB", color = Color.White, fontSize = 12.sp)
            Switch(checked = phaseInv, onCheckedChange = {
                phaseInv = it
                NativeAudioBridge.setPhaseInvert(it)
            })
            Text("Fase Ø", color = Color.White, fontSize = 12.sp)
        }
        Slider(value = trimDb, onValueChange = { trimDb = it; NativeAudioBridge.setInputTrimDb(it) }, valueRange = -24f..24f)

        Text("HPF (Corte Graves): ${hpfHz.toInt()} Hz", color = Color.White, fontSize = 12.sp)
        Slider(value = hpfHz, onValueChange = { hpfHz = it; NativeAudioBridge.setHpfFreq(it) }, valueRange = 20f..400f)

        if (showRta) {
            Box(
                modifier = Modifier.fillMaxWidth().height(48.dp).background(Color(0xFF101820), RoundedCornerShape(6.dp)).border(1.dp, Color(0xFF00E5FF), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("RTA ESPECTRO ATIVO (20Hz - 20kHz)", color = Color(0xFF00E5FF), fontSize = 11.sp)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text("EQ PARAMÉTRICO", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text("Graves (80Hz): ${"%.1f".format(lowGain)} dB", color = Color.White, fontSize = 12.sp)
        Slider(value = lowGain, onValueChange = { lowGain = it; NativeAudioBridge.setEqBand(0, 80f, 1.2f, it) }, valueRange = -15f..15f)

        Text("Médios (1kHz): ${"%.1f".format(midGain)} dB", color = Color.White, fontSize = 12.sp)
        Slider(value = midGain, onValueChange = { midGain = it; NativeAudioBridge.setEqBand(2, 1000f, 1.4f, it) }, valueRange = -15f..15f)

        Text("Agudos (10kHz): ${"%.1f".format(highGain)} dB", color = Color.White, fontSize = 12.sp)
        Slider(value = highGain, onValueChange = { highGain = it; NativeAudioBridge.setEqBand(4, 10000f, 1.0f, it) }, valueRange = -15f..15f)

        Text("COMPRESSOR VCA", color = Color(0xFFFF9100), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text("Threshold: ${"%.1f".format(compThresh)} dB | Ratio: ${"%.1f".format(compRatio)}:1", color = Color.White, fontSize = 12.sp)
        Slider(value = compThresh, onValueChange = { compThresh = it; NativeAudioBridge.setCompressor(it, compRatio, 2f) }, valueRange = -40f..0f)
    }
}

@Composable
fun StageRoutingTab(showFlash: Boolean) {
    var clickRoute by remember { mutableIntStateOf(1) } // 1 = Só L (Fone)
    var metroOn by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(120f) }
    var testTone by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("MATRIZ DE ROTEAMENTO (HARD-MUTE L/R)", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text("Destino do Metrônomo (Click):", color = Color.White, fontSize = 12.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            val routes = listOf(0 to "MUDO", 1 to "SÓ L (FONE)", 2 to "SÓ R (PA)", 3 to "L + R")
            routes.forEach { (id, label) ->
                FilterChip(
                    selected = clickRoute == id,
                    onClick = { clickRoute = id; NativeAudioBridge.setClickRoute(id) },
                    label = { Text(label, fontSize = 10.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    metroOn = !metroOn
                    NativeAudioBridge.setMetronome(metroOn, bpm, 4)
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (metroOn) Color(0xFF00C853) else Color(0xFF222222))
            ) {
                Text(if (metroOn) "CLICK TOCANDO" else "INICIAR CLICK", color = Color.White)
            }
            Text("${bpm.toInt()} BPM", color = Color(0xFFFFEA00), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Slider(value = bpm, onValueChange = {
            bpm = it
            if (metroOn) NativeAudioBridge.setMetronome(true, bpm, 4)
        }, valueRange = 40f..260f)

        Spacer(modifier = Modifier.height(10.dp))
        Text("FERRAMENTAS DE TÉCNICO DE PA", color = Color(0xFFFF9100), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = testTone == 0, onClick = { testTone = 0; NativeAudioBridge.setTestTone(0) }, label = { Text("OFF") })
            FilterChip(selected = testTone == 1, onClick = { testTone = 1; NativeAudioBridge.setTestTone(1) }, label = { Text("Tom 1kHz") })
            FilterChip(selected = testTone == 2, onClick = { testTone = 2; NativeAudioBridge.setTestTone(2) }, label = { Text("Pink Noise") })
        }
    }
}

@Composable
fun InternalPlayerTab() {
    val context = LocalContext.current
    var files by remember { mutableStateOf(NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()) }
    var currentPlaying by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var importedUri by remember { mutableStateOf<Uri?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importedUri = uri
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer.create(context, uri).apply { start() }
            currentPlaying = "Áudio Importado"
        }
    }

    DisposableEffect(Unit) {
        onDispose { mediaPlayer?.release() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { importLauncher.launch(arrayOf("audio/*")) }) {
                Text("Importar MP3/WAV", fontSize = 12.sp)
            }
            OutlinedButton(onClick = {
                files = NativeAudioBridge.getRecordingsDir(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
            }) {
                Text("Atualizar Takes", fontSize = 12.sp)
            }
            if (mediaPlayer != null) {
                Button(onClick = { mediaPlayer?.stop(); mediaPlayer?.release(); mediaPlayer = null; currentPlaying = null }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) {
                    Text("STOP", fontSize = 12.sp)
                }
            }
        }

        if (currentPlaying != null) {
            Text("Tocando: $currentPlaying", color = Color(0xFF00E676), fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(files) { file ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF161616)),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${file.length() / (1024 * 1024)} MB • WAV 48kHz/24b", color = Color.Gray, fontSize = 10.sp)
                        }
                        Button(onClick = {
                            mediaPlayer?.release()
                            mediaPlayer = MediaPlayer().apply {
                                setDataSource(file.absolutePath)
                                prepare()
                                start()
                            }
                            currentPlaying = file.name
                        }) {
                            Text("PLAY", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TeleprompterTab(bandName: String) {
    var lyricsText by remember {
        mutableStateOf(
            "[$bandName - SETLIST / TELEPROMPTER]\n\n" +
            "01. Torre de Paineira (112 BPM - Em)\n" +
            "Intro: Bateria + Synth Strings\n" +
            "Refrão: Em cada folha, uma alma reina!\n\n" +
            "02. Ecos do Vale (Minor)\n" +
            "Virada dupla antes do solo de guitarra..."
        )
    }
    var fontSizeSp by remember { mutableFloatStateOf(20f) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Tamanho Letra: ${fontSizeSp.toInt()}", color = Color.White, fontSize = 12.sp)
            Slider(value = fontSizeSp, onValueChange = { fontSizeSp = it }, valueRange = 14f..36f, modifier = Modifier.width(180.dp))
        }
        OutlinedTextField(
            value = lyricsText,
            onValueChange = { lyricsText = it },
            modifier = Modifier.fillMaxSize(),
            textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = fontSizeSp.sp, lineHeight = (fontSizeSp + 6).sp)
        )
    }
}
