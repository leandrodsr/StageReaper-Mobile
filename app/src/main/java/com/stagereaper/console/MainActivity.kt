package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

private val BgDark = Color(0xFF0D1015)
private val CardDark = Color(0xFF161B22)
private val CardElevated = Color(0xFF1F2630)
private val AccentCyan = Color(0xFF00E5FF)
private val AccentGreen = Color(0xFF00E676)
private val AccentRed = Color(0xFFFF3D57)
private val AccentAmber = Color(0xFFFFB300)
private val TextPrimary = Color(0xFFF0F4F8)
private val TextMuted = Color(0xFF8B949E)

class MainActivity : ComponentActivity() {

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestAudioPermissions()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentCyan,
                    secondary = AccentGreen,
                    background = BgDark,
                    surface = CardDark,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                StageReaperMainScreen()
            }
        }
    }

    private fun requestAudioPermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StageReaperMainScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ==================== PERFIS (MÚSICO + BANDAS ZERADAS) ====================
    var musician by remember { mutableStateOf(StageRepository.loadMusicianProfile(context)) }
    var bands by remember { mutableStateOf(StageRepository.loadBands(context)) }
    var selectedBandId by remember { mutableStateOf(StageRepository.getSelectedBandId(context)) }
    val activeBand = remember(bands, selectedBandId) {
        bands.find { it.id == selectedBandId } ?: bands.firstOrNull()
    }

    // ==================== NAVEGAÇÃO & SUBMENUS ====================
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Palco/Click, 1=Mixer, 2=Setlist, 3=Afinador, 4=Gravar
    var showMusicianSheet by remember { mutableStateOf(false) }
    var showBandSheet by remember { mutableStateOf(false) }
    var showTimeSigSheet by remember { mutableStateOf(false) }
    var showVsLibrarySheet by remember { mutableStateOf(false) }
    var showMixerPresetSheet by remember { mutableStateOf(false) }
    var activeSongDetail by remember { mutableStateOf<SongItem?>(null) }

    // ==================== ÁUDIO & DISPOSITIVOS ====================
    var engineRunning by remember { mutableStateOf(false) }
    var isUsbConnected by remember { mutableStateOf(false) }
    var activeInName by remember { mutableStateOf("Mic Interno") }
    var activeOutName by remember { mutableStateOf("Alto-falante") }
    var inputPeakDb by remember { mutableFloatStateOf(-96f) }
    var gainReductionDb by remember { mutableFloatStateOf(0f) }

    // ==================== METRÔNOMO & COMPASSO ====================
    var clickActive by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(120f) }
    var timeSigNum by remember { mutableIntStateOf(4) }
    var timeSigDen by remember { mutableIntStateOf(4) }
    var subdivision by remember { mutableIntStateOf(1) }
    var clickVolume by remember { mutableFloatStateOf(0.85f) }
    var clickRoute by remember { mutableIntStateOf(3) } // 0=Mudo, 1=L, 2=R, 3=L+R
    var currentBeat by remember { mutableIntStateOf(1) }
    var beatAccents by remember { mutableStateOf(List(32) { if (it == 0) 2 else 1 }) }
    var tapTimes by remember { mutableStateOf(listOf<Long>()) }

    // ==================== VS / BACKING TRACK ====================
    var vsLibrary by remember { mutableStateOf(StageStudioExtensions.loadVsLibrary(context)) }
    var activeVsTrack by remember { mutableStateOf<SavedVsTrack?>(null) }
    var vsPlaying by remember { mutableStateOf(false) }
    var vsDurationSec by remember { mutableFloatStateOf(0f) }
    var vsPositionSec by remember { mutableFloatStateOf(0f) }
    var vsVolume by remember { mutableFloatStateOf(0.85f) }
    var vsSpeed by remember { mutableFloatStateOf(1.0f) }
    var vsRoute by remember { mutableIntStateOf(3) }
    var vsLoopEnabled by remember { mutableStateOf(false) }
    var vsLoopA by remember { mutableFloatStateOf(0f) }
    var vsLoopB by remember { mutableFloatStateOf(0f) }
    var isDecodingVs by remember { mutableStateOf(false) }

    // ==================== MIXER / CHANNEL STRIP ====================
    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    var trimDb by remember { mutableFloatStateOf(0f) }
    var hpfEnabled by remember { mutableStateOf(true) }
    var hpfHz by remember { mutableFloatStateOf(60f) }
    var gateEnabled by remember { mutableStateOf(false) }
    var gateThreshDb by remember { mutableFloatStateOf(-45f) }
    var compEnabled by remember { mutableStateOf(false) }
    var compThreshDb by remember { mutableFloatStateOf(-16f) }
    var compRatio by remember { mutableFloatStateOf(3.0f) }
    var compMakeupDb by remember { mutableFloatStateOf(0f) }
    var monitorEnabled by remember { mutableStateOf(false) }
    var monitorGain by remember { mutableFloatStateOf(0.6f) }

    // ==================== AFINADOR & DIAPASÃO ====================
    var tunerMode by remember { mutableIntStateOf(1) } // 1=Cordas, 2=Bateria
    var detectedHz by remember { mutableFloatStateOf(0f) }
    var refToneActive by remember { mutableStateOf(false) }
    var refToneHz by remember { mutableFloatStateOf(440f) }
    var refToneLabel by remember { mutableStateOf("A4 (440 Hz)") }

    // ==================== GRAVAÇÃO "NO AR" ====================
    var isRecording by remember { mutableStateOf(false) }
    var recElapsedSec by remember { mutableIntStateOf(0) }
    var currentChapter by remember { mutableIntStateOf(1) }
    var recFormatMode by remember { mutableIntStateOf(StageRepository.getRecFormatMode(context)) }
    var recInput by remember { mutableStateOf(true) }
    var recVs by remember { mutableStateOf(false) }
    var recClick by remember { mutableStateOf(false) }
    var recordingsList by remember { mutableStateOf(listRecordings(context)) }
    var playingRecFile by remember { mutableStateOf<File?>(null) }
    var recPlayerPosMs by remember { mutableIntStateOf(0) }
    var recPlayerDurMs by remember { mutableIntStateOf(0) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun syncMetronomeToNative(active: Boolean = clickActive) {
        NativeAudioBridge.setTimeSignatureDenominator(timeSigDen)
        NativeAudioBridge.setMetronome(
            active = active,
            bpm = bpm,
            beatsPerBar = timeSigNum,
            subdivision = subdivision,
            accentFirst = beatAccents.firstOrNull() == 2,
            volume = clickVolume
        )
        for (i in 0 until timeSigNum.coerceAtMost(32)) {
            NativeAudioBridge.setBeatAccent(i, beatAccents[i])
        }
    }

    fun applyMixerPreset(idx: Int) {
        val p = StageStudioExtensions.MIXER_PRESETS.getOrElse(idx) { StageStudioExtensions.MIXER_PRESETS.first() }
        selectedPresetIdx = idx
        trimDb = p.trimDb
        hpfEnabled = p.hpfEnabled
        hpfHz = p.hpfHz
        gateEnabled = p.gateEnabled
        gateThreshDb = p.gateThreshDb
        compEnabled = p.compEnabled
        compThreshDb = p.compThreshDb
        compRatio = p.compRatio
        compMakeupDb = p.compMakeupDb

        NativeAudioBridge.setInputTrimDb(trimDb)
        NativeAudioBridge.setHpf(hpfEnabled, hpfHz)
        NativeAudioBridge.setNoiseGate(gateEnabled, gateThreshDb, 80f)
        NativeAudioBridge.setCompressor(compEnabled, compThreshDb, compRatio, compMakeupDb)
    }

    fun refreshAudioRoutingAndStart() {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val inputs = am.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val usbIn = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val wiredIn = inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
        val chosenIn = usbIn ?: wiredIn

        val usbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val wiredOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
        val btOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
        val chosenOut = usbOut ?: wiredOut ?: btOut

        isUsbConnected = (usbIn != null || usbOut != null)
        activeInName = chosenIn?.productName?.toString()?.takeIf { it.isNotBlank() }
            ?: if (usbIn != null) "Interface USB" else "Mic S25"
        activeOutName = chosenOut?.productName?.toString()?.takeIf { it.isNotBlank() }
            ?: when {
                usbOut != null -> "Saída USB"
                wiredOut != null -> "Fone P2/USB-C"
                btOut != null -> "Bluetooth"
                else -> "Alto-falante"
            }

        // Trava de segurança: muta retorno direto se estiver no alto-falante ou Bluetooth
        val safeWiredOrUsb = (usbOut != null || wiredOut != null)
        if (!safeWiredOrUsb && monitorEnabled) {
            monitorEnabled = false
            NativeAudioBridge.setMonitorInputMute(true)
        }

        val ok = NativeAudioBridge.startEngine(
            inDeviceId = chosenIn?.id ?: 0,
            inEnabled = true,
            outDeviceId = chosenOut?.id ?: 0,
            outEnabled = true,
            isOutputUsb = isUsbConnected
        )
        engineRunning = ok
        if (ok) {
            applyMixerPreset(selectedPresetIdx)
            NativeAudioBridge.setClickRoute(clickRoute)
            NativeAudioBridge.setVsRoute(vsRoute)
            NativeAudioBridge.setVsVolume(vsVolume)
            NativeAudioBridge.setVsSpeed(vsSpeed)
            syncMetronomeToNative(clickActive)
        }
    }

    fun loadSavedVsIntoEngine(track: SavedVsTrack) {
        val file = StageStudioExtensions.getVsFile(context, track)
        if (!file.exists()) return
        isDecodingVs = true
        scope.launch {
            val decoded = decodeAudioFileToStereoFloat(file)
            isDecodingVs = false
            if (decoded != null) {
                NativeAudioBridge.loadVsTrack(decoded.pcmStereo, decoded.numFrames, decoded.sampleRate)
                activeVsTrack = track
                vsDurationSec = NativeAudioBridge.getVsDurationSec()
                vsPositionSec = 0f
                vsPlaying = false
                vsLoopEnabled = false
                vsLoopA = 0f
                vsLoopB = vsDurationSec
                NativeAudioBridge.setVsLoop(false, 0f, vsDurationSec)
                Toast.makeText(context, "VS carregado: ${track.title}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Não foi possível decodificar o áudio.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun selectAndApplySong(song: SongItem) {
        val linkCfg = StageStudioExtensions.getSongLinkConfig(context, song.id)
        if (linkCfg.linkEnabled) {
            bpm = song.bpm
            timeSigNum = linkCfg.timeSigNumerator.coerceIn(1, 32)
            timeSigDen = linkCfg.timeSigDenominator.coerceIn(1, 32)
            beatAccents = List(32) { if (it == 0) 2 else 1 }
            syncMetronomeToNative(clickActive)
            applyMixerPreset(linkCfg.mixerPresetIndex)

            if (linkCfg.savedVsId.isNotEmpty()) {
                val foundVs = vsLibrary.find { it.id == linkCfg.savedVsId }
                if (foundVs != null && foundVs.id != activeVsTrack?.id) {
                    loadSavedVsIntoEngine(foundVs)
                }
            }
            Toast.makeText(context, "🔗 Sincronizado: ${song.title}", Toast.LENGTH_SHORT).show()
        }
        activeSongDetail = song
    }

    // Inicializa motor ao abrir e atualiza telemetria em tempo real
    LaunchedEffect(Unit) {
        refreshAudioRoutingAndStart()
        while (true) {
            delay(80L)
            if (engineRunning) {
                inputPeakDb = NativeAudioBridge.getInputPeakDb()
                gainReductionDb = NativeAudioBridge.getGainReductionDb()
                currentBeat = NativeAudioBridge.getCurrentBeat()
                vsPlaying = NativeAudioBridge.isVsPlaying()
                vsPositionSec = NativeAudioBridge.getVsPositionSec()
                if (selectedTab == 3) {
                    detectedHz = NativeAudioBridge.getDetectedPitchHz()
                }
                if (isRecording) {
                    currentChapter = NativeAudioBridge.getCurrentChapter()
                }
            }
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    recPlayerPosMs = mp.currentPosition
                }
            }
        }
    }

    // Cronômetro de gravação
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recElapsedSec = 0
            while (isRecording) {
                delay(1000L)
                recElapsedSec++
            }
        }
    }

    // Seletor de VS da galeria/arquivos do S25
    val vsPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val saved = StageStudioExtensions.importUriToVsLibrary(context, uri)
            if (saved != null) {
                vsLibrary = StageStudioExtensions.loadVsLibrary(context)
                loadSavedVsIntoEngine(saved)
            } else {
                Toast.makeText(context, "Falha ao importar VS.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Seletor de backup JSON
    val backupImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (!text.isNullOrBlank()) {
                val res = StageRepository.importFullBackupJson(context, text)
                res.onSuccess { count ->
                    musician = StageRepository.loadMusicianProfile(context)
                    bands = StageRepository.loadBands(context)
                    selectedBandId = StageRepository.getSelectedBandId(context)
                    Toast.makeText(context, "Backup restaurado ($count bandas).", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Erro no backup.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            // ==================== CABEÇALHO DUPLO (MÚSICO + BANDA) ====================
            Surface(color = CardDark, tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        // Avatar do Músico (abre submenu Perfil Pessoal)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(CardElevated)
                                .border(2.dp, AccentCyan, CircleShape)
                                .clickable { showMusicianSheet = true },
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = remember(musician.avatarBase64) { decodeBase64Bitmap(musician.avatarBase64) }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Perfil do Músico",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text(
                                    text = musician.name.take(2).uppercase(),
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        // Seletor da Banda Ativa (abre submenu Bandas)
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showBandSheet = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = activeBand?.name ?: "Criar Banda",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = "Trocar Banda",
                                    tint = AccentCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = "${musician.name} • ${musician.instrument}",
                                color = TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Status USB / NO AR
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isRecording) {
                            Surface(
                                color = AccentRed,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.clickable { selectedTab = 4 }
                            ) {
                                Text(
                                    text = "● NO AR ${formatSeconds(recElapsedSec)}",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }

                        Surface(
                            color = if (isUsbConnected) AccentGreen.copy(alpha = 0.18f) else CardElevated,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (isUsbConnected) AccentGreen else TextMuted.copy(alpha = 0.3f)),
                            modifier = Modifier.clickable {
                                refreshAudioRoutingAndStart()
                                Toast.makeText(context, "Roteamento atualizado: $activeInName", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    Icons.Default.Usb,
                                    contentDescription = "USB",
                                    tint = if (isUsbConnected) AccentGreen else TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isUsbConnected) "USB" else "S25",
                                    color = if (isUsbConnected) AccentGreen else TextMuted,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = CardDark, tonalElevation = 8.dp) {
                val items = listOf(
                    Triple("Palco & VS", Icons.Default.PlayCircle, 0),
                    Triple("Mixer", Icons.Default.Tune, 1),
                    Triple("Setlist", Icons.Default.QueueMusic, 2),
                    Triple("Afinador", Icons.Default.GraphicEq, 3),
                    Triple("Gravar", Icons.Default.FiberManualRecord, 4)
                )
                items.forEach { (label, icon, idx) ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = when {
                                    idx == 4 && isRecording -> AccentRed
                                    selectedTab == idx -> AccentCyan
                                    else -> TextMuted
                                }
                            )
                        },
                        label = {
                            Text(
                                label,
                                fontSize = 11.sp,
                                color = if (selectedTab == idx) AccentCyan else TextMuted
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = CardElevated)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                // ==================== ABA 0: PALCO, CLICK, SPOTIFY & VS ====================
                0 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // CARD DO METRÔNOMO & NUDGE
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("METRÔNOMO & COMPASSO", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Surface(
                                        color = CardElevated,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f)),
                                        modifier = Modifier.clickable { showTimeSigSheet = true }
                                    ) {
                                        Text(
                                            text = "Compasso $timeSigNum/$timeSigDen ▾",
                                            color = AccentCyan,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                // Bolinhas de pulso clicáveis (Acento / Normal / Mudo)
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(timeSigNum.coerceAtMost(16)) { idx ->
                                        val isCurrent = clickActive && (currentBeat == idx + 1)
                                        val acc = beatAccents[idx]
                                        val dotColor = when {
                                            isCurrent -> AccentGreen
                                            acc == 2 -> AccentCyan
                                            acc == 1 -> TextMuted
                                            else -> CardElevated
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(dotColor.copy(alpha = if (isCurrent) 0.9f else 0.25f))
                                                .border(2.dp, dotColor, CircleShape)
                                                .clickable {
                                                    val next = (acc + 1) % 3
                                                    beatAccents = beatAccents.toMutableList().also { it[idx] = next }
                                                    NativeAudioBridge.setBeatAccent(idx, next)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${idx + 1}",
                                                color = if (isCurrent) BgDark else TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                // BPM + Tap Tempo + Nudge << / >>
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                bpm = (bpm - 1f).coerceIn(30f, 300f)
                                                syncMetronomeToNative()
                                            },
                                            modifier = Modifier.background(CardElevated, CircleShape)
                                        ) {
                                            Icon(Icons.Default.Remove, "Menos BPM", tint = TextPrimary)
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        ) {
                                            Text(
                                                text = "${bpm.roundToInt()}",
                                                color = TextPrimary,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 34.sp
                                            )
                                            Text("BPM", color = TextMuted, fontSize = 11.sp)
                                        }
                                        IconButton(
                                            onClick = {
                                                bpm = (bpm + 1f).coerceIn(30f, 300f)
                                                syncMetronomeToNative()
                                            },
                                            modifier = Modifier.background(CardElevated, CircleShape)
                                        ) {
                                            Icon(Icons.Default.Add, "Mais BPM", tint = TextPrimary)
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                val now = System.currentTimeMillis()
                                                val recent = (tapTimes + now).filter { now - it < 3000L }.takeLast(5)
                                                tapTimes = recent
                                                if (recent.size >= 2) {
                                                    val avgDiff = recent.zipWithNext { a, b -> b - a }.average()
                                                    if (avgDiff > 0) {
                                                        bpm = (60000.0 / avgDiff).toFloat().coerceIn(30f, 300f)
                                                        syncMetronomeToNative()
                                                    }
                                                }
                                            },
                                            border = BorderStroke(1.dp, AccentCyan)
                                        ) {
                                            Text("TAP", color = AccentCyan, fontWeight = FontWeight.Bold)
                                        }

                                        Button(
                                            onClick = {
                                                clickActive = !clickActive
                                                syncMetronomeToNative(clickActive)
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (clickActive) AccentGreen else AccentCyan
                                            )
                                        ) {
                                            Text(
                                                text = if (clickActive) "PARAR" else "CLICK",
                                                color = BgDark,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                // Botões Nudge << / >> + Subdivisão + Roteamento L/R
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilledTonalButton(
                                            onClick = { NativeAudioBridge.nudgeMetronomeMs(15f) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("<< Atrasa", fontSize = 11.sp)
                                        }
                                        FilledTonalButton(
                                            onClick = { NativeAudioBridge.nudgeMetronomeMs(-15f) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("Adianta >>", fontSize = 11.sp)
                                        }
                                    }

                                    val routeLabels = listOf("Mudo", "L", "R", "L+R")
                                    FilledTonalButton(
                                        onClick = {
                                            clickRoute = (clickRoute + 1) % 4
                                            NativeAudioBridge.setClickRoute(clickRoute)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Saída: ${routeLabels[clickRoute]}", fontSize = 11.sp, color = AccentCyan)
                                    }
                                }
                            }
                        }

                        // BARRA DE SINCRONIA COM MÍDIA EXTERNA (SPOTIFY EM 2º PLANO)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SpotifyVectorIcon(modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Spotify / Áudio Externo", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text("Toca junto com o Click + Nudge", color = TextMuted, fontSize = 11.sp)
                                    }
                                }
                                Row {
                                    IconButton(onClick = {
                                        StageStudioExtensions.sendExternalMediaCommand(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                                    }) {
                                        Icon(Icons.Default.SkipPrevious, "Reiniciar Faixa", tint = TextPrimary)
                                    }
                                    IconButton(onClick = {
                                        StageStudioExtensions.sendExternalMediaCommand(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                                    }) {
                                        Icon(Icons.Default.PlayArrow, "Play/Pause Spotify", tint = AccentGreen)
                                    }
                                    IconButton(onClick = {
                                        StageStudioExtensions.sendExternalMediaCommand(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                                    }) {
                                        Icon(Icons.Default.SkipNext, "Próxima", tint = TextPrimary)
                                    }
                                }
                            }
                        }

                        // CARD DO BACKING TRACK / VS COM LINHA DO TEMPO & LOOP A-B
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("BACKING TRACK / VS", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(
                                            text = if (isDecodingVs) "Convertendo para 48 kHz..."
                                            else activeVsTrack?.title ?: "Nenhum VS selecionado",
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    FilledTonalButton(onClick = { showVsLibrarySheet = true }) {
                                        Icon(Icons.Default.LibraryMusic, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Biblioteca (${vsLibrary.size})", fontSize = 12.sp)
                                    }
                                }

                                Spacer(Modifier.height(8.dp))

                                // Linha do tempo interativa do VS
                                Slider(
                                    value = if (vsDurationSec > 0f) (vsPositionSec / vsDurationSec).coerceIn(0f, 1f) else 0f,
                                    onValueChange = { frac ->
                                        if (vsDurationSec > 0f) {
                                            val target = frac * vsDurationSec
                                            vsPositionSec = target
                                            NativeAudioBridge.seekVsSeconds(target)
                                        }
                                    },
                                    enabled = vsDurationSec > 0f,
                                    colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(formatSeconds(vsPositionSec.toInt()), color = TextMuted, fontSize = 11.sp)
                                    Text(formatSeconds(vsDurationSec.toInt()), color = TextMuted, fontSize = 11.sp)
                                }

                                Spacer(Modifier.height(8.dp))

                                // Controles Play / Count-In / Loop A-B
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = {
                                            val next = !vsPlaying
                                            NativeAudioBridge.setVsPlayback(next)
                                            vsPlaying = next
                                        },
                                        enabled = vsDurationSec > 0f,
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(if (vsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = BgDark)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (vsPlaying) "PAUSAR" else "TOCAR VS", color = BgDark, fontWeight = FontWeight.Bold)
                                    }

                                    OutlinedButton(
                                        onClick = { NativeAudioBridge.startVsWithCountIn() },
                                        enabled = vsDurationSec > 0f,
                                        border = BorderStroke(1.dp, AccentGreen)
                                    ) {
                                        Text("Count-In", color = AccentGreen, fontSize = 12.sp)
                                    }

                                    FilterChip(
                                        selected = vsLoopEnabled,
                                        onClick = {
                                            if (!vsLoopEnabled && vsDurationSec > 2f) {
                                                if (vsLoopB <= vsLoopA + 1f) {
                                                    vsLoopA = vsPositionSec
                                                    vsLoopB = (vsPositionSec + 15f).coerceAtMost(vsDurationSec)
                                                }
                                                vsLoopEnabled = true
                                                NativeAudioBridge.setVsLoop(true, vsLoopA, vsLoopB)
                                            } else {
                                                vsLoopEnabled = false
                                                NativeAudioBridge.setVsLoop(false, 0f, vsDurationSec)
                                            }
                                        },
                                        label = { Text("Loop A-B", fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }

                // ==================== ABA 1: MIXER / CHANNEL STRIP ====================
                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("ENTRADA & PRESET", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text("$activeInName → $activeOutName", color = TextMuted, fontSize = 12.sp)
                                    }
                                    FilledTonalButton(onClick = { showMixerPresetSheet = true }) {
                                        Text(StageStudioExtensions.MIXER_PRESETS[selectedPresetIdx].name.substringBefore(" ("), fontSize = 12.sp)
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                // Medidor VU de Pico
                                val meterNorm = ((inputPeakDb + 60f) / 60f).coerceIn(0f, 1f)
                                Text(
                                    text = "Nível Entrada: ${if (inputPeakDb <= -90f) "-∞" else "${inputPeakDb.roundToInt()} dB"}  |  GR: -${gainReductionDb.roundToInt()} dB",
                                    color = if (inputPeakDb > -3f) AccentRed else TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { meterNorm },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = when {
                                        inputPeakDb > -3f -> AccentRed
                                        inputPeakDb > -12f -> AccentAmber
                                        else -> AccentGreen
                                    },
                                    trackColor = CardElevated
                                )

                                Spacer(Modifier.height(12.dp))
                                Text("Ganho de Entrada (Trim): ${trimDb.roundToInt()} dB", color = TextPrimary, fontSize = 13.sp)
                                Slider(
                                    value = trimDb,
                                    onValueChange = {
                                        trimDb = it
                                        NativeAudioBridge.setInputTrimDb(it)
                                    },
                                    valueRange = -12f..18f
                                )

                                // Retorno Direto no Fone
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Retorno Direto no Fone", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                        Text("Ativo apenas com USB ou fone com fio", color = TextMuted, fontSize = 11.sp)
                                    }
                                    Switch(
                                        checked = monitorEnabled,
                                        onCheckedChange = { enable ->
                                            monitorEnabled = enable
                                            NativeAudioBridge.setMonitorInputMute(!enable)
                                            NativeAudioBridge.setMonitorGain(if (enable) monitorGain else 0f)
                                        }
                                    )
                                }
                            }
                        }

                        // HPF, GATE & COMPRESSOR
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Corte de Grave (HPF ${hpfHz.roundToInt()} Hz)", color = TextPrimary)
                                    Switch(checked = hpfEnabled, onCheckedChange = {
                                        hpfEnabled = it
                                        NativeAudioBridge.setHpf(it, hpfHz)
                                    })
                                }
                                if (hpfEnabled) {
                                    Slider(
                                        value = hpfHz,
                                        onValueChange = {
                                            hpfHz = it
                                            NativeAudioBridge.setHpf(true, it)
                                        },
                                        valueRange = 30f..220f
                                    )
                                }

                                HorizontalDivider(color = CardElevated)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Noise Gate (${gateThreshDb.roundToInt()} dB)", color = TextPrimary)
                                    Switch(checked = gateEnabled, onCheckedChange = {
                                        gateEnabled = it
                                        NativeAudioBridge.setNoiseGate(it, gateThreshDb, 80f)
                                    })
                                }
                                if (gateEnabled) {
                                    Slider(
                                        value = gateThreshDb,
                                        onValueChange = {
                                            gateThreshDb = it
                                            NativeAudioBridge.setNoiseGate(true, it, 80f)
                                        },
                                        valueRange = -70f..-15f
                                    )
                                }

                                HorizontalDivider(color = CardElevated)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Compressor (${compRatio} : 1)", color = TextPrimary)
                                    Switch(checked = compEnabled, onCheckedChange = {
                                        compEnabled = it
                                        NativeAudioBridge.setCompressor(it, compThreshDb, compRatio, compMakeupDb)
                                    })
                                }
                            }
                        }
                    }
                }

                // ==================== ABA 2: SETLIST, LETRAS ONLINE & VÍNCULOS ====================
                2 -> {
                    var newSongTitle by remember { mutableStateOf("") }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                    ) {
                        if (activeBand == null) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = CardDark),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Nenhuma banda cadastrada", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text("Crie sua primeira banda para montar o setlist, buscar letras online e vincular VS.", color = TextMuted, fontSize = 13.sp)
                                    Spacer(Modifier.height(14.dp))
                                    Button(onClick = { showBandSheet = true }) {
                                        Text("Criar Primeira Banda")
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = newSongTitle,
                                    onValueChange = { newSongTitle = it },
                                    placeholder = { Text("Nome da música...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        val clean = newSongTitle.trim()
                                        if (clean.isNotEmpty()) {
                                            val created = SongItem(title = clean, bpm = bpm, beatsPerBar = timeSigNum)
                                            val updatedBands = bands.map { b ->
                                                if (b.id == activeBand.id) b.copy(songs = b.songs + created) else b
                                            }
                                            bands = updatedBands
                                            StageRepository.saveBands(context, updatedBands)
                                            newSongTitle = ""
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                                ) {
                                    Icon(Icons.Default.Add, "Adicionar", tint = BgDark)
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(activeBand.songs, key = { it.id }) { song ->
                                    val cfg = StageStudioExtensions.getSongLinkConfig(context, song.id)
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = CardDark),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectAndApplySong(song) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(song.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                                    if (cfg.linkEnabled) {
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("🔗", fontSize = 13.sp)
                                                    }
                                                }
                                                Text(
                                                    text = "${song.bpm.roundToInt()} BPM • ${cfg.timeSigNumerator}/${cfg.timeSigDenominator} • Tom ${song.musicalKey}" +
                                                            if (song.lyricsAndChords.isNotBlank()) " • Letra OK" else "",
                                                    color = TextMuted,
                                                    fontSize = 12.sp
                                                )
                                            }
                                            Icon(Icons.Default.ChevronRight, null, tint = AccentCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ==================== ABA 3: AFINADOR & DIAPASÃO (SOM) ====================
                3 -> {
                    val noteInfo = remember(detectedHz) { hzToNoteInfo(detectedHz) }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = tunerMode == 1,
                                        onClick = {
                                            tunerMode = 1
                                            NativeAudioBridge.setTunerMode(1)
                                        },
                                        label = { Text("Cordas / Cromático") }
                                    )
                                    FilterChip(
                                        selected = tunerMode == 2,
                                        onClick = {
                                            tunerMode = 2
                                            NativeAudioBridge.setTunerMode(2)
                                        },
                                        label = { Text("Bateria (Hz)") }
                                    )
                                }

                                Spacer(Modifier.height(16.dp))

                                val inTune = detectedHz > 20f && kotlin.math.abs(noteInfo.cents) <= 5
                                val displayColor = when {
                                    detectedHz <= 20f -> TextMuted
                                    inTune -> AccentGreen
                                    else -> AccentAmber
                                }

                                Text(
                                    text = if (detectedHz > 20f) noteInfo.noteName else "--",
                                    color = displayColor,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 52.sp
                                )
                                Text(
                                    text = if (detectedHz > 20f) "${String.format(Locale.US, "%.1f", detectedHz)} Hz  (${if (noteInfo.cents >= 0) "+" else ""}${noteInfo.cents} cents)"
                                    else "Toque uma nota ou bata na pele...",
                                    color = TextMuted,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        // DIAPASÃO SONORO (GERADOR DE NOTAS DE REFERÊNCIA)
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("DIAPASÃO / GERADOR DE NOTA", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(
                                            text = if (refToneActive) "Tocando: $refToneLabel" else "Toque para ouvir a nota de referência",
                                            color = TextPrimary,
                                            fontSize = 13.sp
                                        )
                                    }
                                    if (refToneActive) {
                                        Button(
                                            onClick = {
                                                refToneActive = false
                                                NativeAudioBridge.setReferenceTone(false, refToneHz)
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
                                        ) {
                                            Text("PARAR SOM", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Text("Cordas Padrão (Guitarra / Baixo):", color = TextMuted, fontSize = 11.sp)
                                Spacer(Modifier.height(6.dp))
                                val stringNotes = listOf(
                                    "E2 (82Hz)" to 82.41f,
                                    "A2 (110Hz)" to 110.0f,
                                    "D3 (147Hz)" to 146.83f,
                                    "G3 (196Hz)" to 196.0f,
                                    "B3 (247Hz)" to 246.94f,
                                    "E4 (330Hz)" to 329.63f
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(stringNotes) { (label, hz) ->
                                        val selected = refToneActive && refToneLabel == label
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                if (selected) {
                                                    refToneActive = false
                                                    NativeAudioBridge.setReferenceTone(false, hz)
                                                } else {
                                                    refToneLabel = label
                                                    refToneHz = hz
                                                    refToneActive = true
                                                    NativeAudioBridge.setReferenceTone(true, hz)
                                                }
                                            },
                                            label = { Text(label, fontSize = 12.sp) }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Text("Frequências de Bateria:", color = TextMuted, fontSize = 11.sp)
                                Spacer(Modifier.height(6.dp))
                                val drumNotes = listOf(
                                    "Bumbo 60Hz" to 60.0f,
                                    "Surdo 85Hz" to 85.0f,
                                    "Tom 2 110Hz" to 110.0f,
                                    "Tom 1 145Hz" to 145.0f,
                                    "Caixa G3 196Hz" to 196.0f
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(drumNotes) { (label, hz) ->
                                        val selected = refToneActive && refToneLabel == label
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                if (selected) {
                                                    refToneActive = false
                                                    NativeAudioBridge.setReferenceTone(false, hz)
                                                } else {
                                                    refToneLabel = label
                                                    refToneHz = hz
                                                    refToneActive = true
                                                    NativeAudioBridge.setReferenceTone(true, hz)
                                                }
                                            },
                                            label = { Text(label, fontSize = 12.sp) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ==================== ABA 4: GRAVAÇÃO "NO AR" & TAKES ====================
                4 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Painel NO AR
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isRecording) AccentRed.copy(alpha = 0.16f) else CardDark
                            ),
                            border = BorderStroke(1.dp, if (isRecording) AccentRed else CardElevated)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = if (isRecording) "● NO AR • CAPÍTULO $currentChapter" else "GRAVADOR WAV (2º PLANO)",
                                            color = if (isRecording) AccentRed else AccentCyan,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = if (isRecording) "Pode bloquear a tela para economizar bateria"
                                            else "Continua gravando mesmo com a tela apagada",
                                            color = TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Text(
                                        text = formatSeconds(recElapsedSec),
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 22.sp
                                    )
                                }

                                Spacer(Modifier.height(10.dp))

                                // Matriz o que entra na gravação
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = recInput,
                                        onClick = {
                                            recInput = !recInput
                                            NativeAudioBridge.setRecordMatrix(recInput, 1.0f, recVs, 0.75f, recClick, 0.35f)
                                        },
                                        label = { Text("Entrada/USB") }
                                    )
                                    FilterChip(
                                        selected = recVs,
                                        onClick = {
                                            recVs = !recVs
                                            NativeAudioBridge.setRecordMatrix(recInput, 1.0f, recVs, 0.75f, recClick, 0.35f)
                                        },
                                        label = { Text("+ VS") }
                                    )
                                    FilterChip(
                                        selected = recClick,
                                        onClick = {
                                            recClick = !recClick
                                            NativeAudioBridge.setRecordMatrix(recInput, 1.0f, recVs, 0.75f, recClick, 0.35f)
                                        },
                                        label = { Text("+ Click") }
                                    )
                                }

                                Spacer(Modifier.height(10.dp))

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            if (!isRecording) {
                                                val recDir = getRecordingsDir(context)
                                                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                                val bandSlug = (activeBand?.name ?: "Stage").replace("[^A-Za-z0-9]".toRegex(), "")
                                                val baseName = "${bandSlug}_$stamp"

                                                NativeAudioBridge.setRecordMatrix(recInput, 1.0f, recVs, 0.75f, recClick, 0.35f)
                                                val started = NativeAudioBridge.startRecording(recDir.absolutePath, baseName, 30, recFormatMode)
                                                if (started) {
                                                    isRecording = true
                                                    val svcIntent = Intent(context, StageAudioService::class.java)
                                                    ContextCompat.startForegroundService(context, svcIntent)
                                                }
                                            } else {
                                                NativeAudioBridge.stopRecording()
                                                isRecording = false
                                                context.stopService(Intent(context, StageAudioService::class.java))
                                                recordingsList = listRecordings(context)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isRecording) AccentRed else AccentGreen
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = if (isRecording) "ENCERRAR GRAVAÇÃO" else "INICIAR GRAVAÇÃO",
                                            color = if (isRecording) Color.White else BgDark,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }

                                    if (isRecording) {
                                        OutlinedButton(onClick = { NativeAudioBridge.splitNewChapter() }) {
                                            Text("Novo Cap.", color = AccentCyan)
                                        }
                                    }
                                }
                            }
                        }

                        // Player da Gravação selecionada com Linha do Tempo
                        playingRecFile?.let { file ->
                            Card(colors = CardDefaults.cardColors(containerColor = CardElevated)) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("Ouvindo: ${file.name}", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Slider(
                                        value = if (recPlayerDurMs > 0) (recPlayerPosMs.toFloat() / recPlayerDurMs).coerceIn(0f, 1f) else 0f,
                                        onValueChange = { frac ->
                                            mediaPlayer?.let { mp ->
                                                val target = (frac * recPlayerDurMs).toInt()
                                                mp.seekTo(target)
                                                recPlayerPosMs = target
                                            }
                                        }
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(formatSeconds(recPlayerPosMs / 1000), color = TextMuted, fontSize = 11.sp)
                                        TextButton(onClick = {
                                            mediaPlayer?.stop()
                                            mediaPlayer?.release()
                                            mediaPlayer = null
                                            playingRecFile = null
                                        }) {
                                            Text("Fechar Player", color = AccentRed)
                                        }
                                        Text(formatSeconds(recPlayerDurMs / 1000), color = TextMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        // Lista de Takes Gravados
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(recordingsList, key = { it.absolutePath }) { file ->
                                Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text("${file.length() / 1024} KB", color = TextMuted, fontSize = 11.sp)
                                        }
                                        Row {
                                            IconButton(onClick = {
                                                mediaPlayer?.release()
                                                val mp = MediaPlayer().apply {
                                                    setDataSource(file.absolutePath)
                                                    prepare()
                                                    start()
                                                }
                                                recPlayerDurMs = mp.duration
                                                recPlayerPosMs = 0
                                                mediaPlayer = mp
                                                playingRecFile = file
                                            }) {
                                                Icon(Icons.Default.PlayArrow, "Ouvir", tint = AccentGreen)
                                            }
                                            IconButton(onClick = {
                                                val imported = StageStudioExtensions.importRecordedFileToVsLibrary(
                                                    context, file, "Take ${file.nameWithoutExtension}"
                                                )
                                                if (imported != null) {
                                                    vsLibrary = StageStudioExtensions.loadVsLibrary(context)
                                                    Toast.makeText(context, "Enviado para Biblioteca de VS!", Toast.LENGTH_SHORT).show()
                                                }
                                            }) {
                                                Icon(Icons.Default.LibraryAdd, "Usar como VS", tint = AccentCyan)
                                            }
                                            IconButton(onClick = { shareFileViaIntent(context, file, "audio/wav") }) {
                                                WhatsAppVectorIcon(modifier = Modifier.size(20.dp))
                                            }
                                            IconButton(onClick = {
                                                file.delete()
                                                recordingsList = listRecordings(context)
                                            }) {
                                                Icon(Icons.Default.Delete, "Excluir", tint = AccentRed)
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
    }

    // ==================== SUBMENU 1: PERFIL DO MÚSICO & BACKUP ====================
    if (showMusicianSheet) {
        var editName by remember { mutableStateOf(musician.name) }
        var editInst by remember { mutableStateOf(musician.instrument) }
        var editTunings by remember { mutableStateOf(musician.drumTuningsNote) }
        var editAvatarB64 by remember { mutableStateOf(musician.avatarBase64) }

        val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                editAvatarB64 = encodeUriToSmallBase64(context, uri)
            }
        }

        ModalBottomSheet(onDismissRequest = { showMusicianSheet = false }, containerColor = CardDark) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("PERFIL DO MÚSICO", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(CardElevated)
                            .border(2.dp, AccentCyan, CircleShape)
                            .clickable { avatarPicker.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = remember(editAvatarB64) { decodeBase64Bitmap(editAvatarB64) }
                        if (bmp != null) {
                            Image(bmp.asImageBitmap(), null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Icon(Icons.Default.CameraAlt, "Foto", tint = AccentCyan)
                        }
                    }
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Seu Nome") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = editInst,
                    onValueChange = { editInst = it },
                    label = { Text("Instrumento Principal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = editTunings,
                    onValueChange = { editTunings = it },
                    label = { Text("Minhas Afinações / Notas Técnicas") },
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        val updated = MusicianProfile(editName.trim(), editInst.trim(), editAvatarB64, editTunings.trim())
                        musician = updated
                        StageRepository.saveMusicianProfile(context, updated)
                        showMusicianSheet = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                ) {
                    Text("SALVAR PERFIL", color = BgDark, fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = CardElevated)
                Text("BACKUP COMPLETO (BANDAS, LETRAS E PERFIL)", color = TextMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val json = StageRepository.exportFullBackupJson(context)
                            val backupFile = File(context.cacheDir, "StageReaper_Backup.json")
                            backupFile.writeText(json)
                            shareFileViaIntent(context, backupFile, "application/json")
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Exportar .JSON", color = AccentGreen, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { backupImportLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Restaurar .JSON", color = AccentCyan, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // ==================== SUBMENU 2: GERENCIAR BANDAS (ZERADAS POR PADRÃO) ====================
    if (showBandSheet) {
        var newBandName by remember { mutableStateOf("") }
        var newBandStyle by remember { mutableStateOf("Rock / Heavy Metal") }

        ModalBottomSheet(onDismissRequest = { showBandSheet = false }, containerColor = CardDark) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("MINHAS BANDAS", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)

                bands.forEach { b ->
                    val isSel = b.id == activeBand?.id
                    Surface(
                        color = if (isSel) AccentCyan.copy(alpha = 0.15f) else CardElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedBandId = b.id
                                StageRepository.setSelectedBandId(context, b.id)
                                showBandSheet = false
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(b.name, color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text("${b.styleTag} • ${b.songs.size} músicas", color = TextMuted, fontSize = 12.sp)
                            }
                            IconButton(onClick = {
                                val filtered = bands.filterNot { it.id == b.id }
                                bands = filtered
                                StageRepository.saveBands(context, filtered)
                                if (selectedBandId == b.id) {
                                    val nextId = filtered.firstOrNull()?.id ?: ""
                                    selectedBandId = nextId
                                    StageRepository.setSelectedBandId(context, nextId)
                                }
                            }) {
                                Icon(Icons.Default.Delete, "Remover Banda", tint = AccentRed)
                            }
                        }
                    }
                }

                HorizontalDivider(color = CardElevated)
                Text("NOVA BANDA", color = TextMuted, fontSize = 11.sp)
                OutlinedTextField(
                    value = newBandName,
                    onValueChange = { newBandName = it },
                    label = { Text("Nome da Banda") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newBandStyle,
                    onValueChange = { newBandStyle = it },
                    label = { Text("Estilo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val clean = newBandName.trim()
                        if (clean.isNotEmpty()) {
                            val created = BandProfile(name = clean, styleTag = newBandStyle.trim())
                            val updated = bands + created
                            bands = updated
                            StageRepository.saveBands(context, updated)
                            selectedBandId = created.id
                            StageRepository.setSelectedBandId(context, created.id)
                            showBandSheet = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                ) {
                    Text("ADICIONAR BANDA", color = BgDark, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // ==================== SUBMENU 3: COMPASSOS (INCLUINDO IRRACIONAIS) ====================
    if (showTimeSigSheet) {
        ModalBottomSheet(onDismissRequest = { showTimeSigSheet = false }, containerColor = CardDark) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("ESCOLHER COMPASSO (PADRÃO, ÍMPAR & IRRACIONAL)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                val grouped = StageStudioExtensions.TIME_SIGNATURES.groupBy { it.category }
                grouped.forEach { (cat, list) ->
                    Text(cat, color = TextMuted, fontSize = 12.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list) { opt ->
                            FilterChip(
                                selected = (timeSigNum == opt.numerator && timeSigDen == opt.denominator),
                                onClick = {
                                    timeSigNum = opt.numerator
                                    timeSigDen = opt.denominator
                                    beatAccents = List(32) { if (it == 0) 2 else 1 }
                                    syncMetronomeToNative()
                                    showTimeSigSheet = false
                                },
                                label = { Text(opt.label, fontWeight = FontWeight.Bold) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // ==================== SUBMENU 4: BIBLIOTECA DE VS SALVOS ====================
    if (showVsLibrarySheet) {
        ModalBottomSheet(onDismissRequest = { showVsLibrarySheet = false }, containerColor = CardDark) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("BIBLIOTECA DE VS SALVOS", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Button(
                        onClick = { vsPickerLauncher.launch(arrayOf("audio/*")) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                    ) {
                        Text("+ Importar Áudio", color = BgDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                if (vsLibrary.isEmpty()) {
                    Text("Nenhum VS importado ainda. Toque em '+ Importar Áudio' para salvar um arquivo WAV/MP3 aqui.", color = TextMuted, fontSize = 13.sp)
                } else {
                    vsLibrary.forEach { item ->
                        Surface(
                            color = if (item.id == activeVsTrack?.id) AccentCyan.copy(alpha = 0.16f) else CardElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    loadSavedVsIntoEngine(item)
                                    showVsLibrarySheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    StageStudioExtensions.deleteVsTrack(context, item.id)
                                    vsLibrary = StageStudioExtensions.loadVsLibrary(context)
                                }) {
                                    Icon(Icons.Default.Delete, "Excluir VS", tint = AccentRed)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // ==================== SUBMENU 5: PRESETS DO MIXER ====================
    if (showMixerPresetSheet) {
        ModalBottomSheet(onDismissRequest = { showMixerPresetSheet = false }, containerColor = CardDark) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("PRESETS DE ENTRADA / CHANNEL STRIP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                StageStudioExtensions.MIXER_PRESETS.forEachIndexed { idx, preset ->
                    Surface(
                        color = if (selectedPresetIdx == idx) AccentCyan.copy(alpha = 0.18f) else CardElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                applyMixerPreset(idx)
                                showMixerPresetSheet = false
                            }
                    ) {
                        Text(
                            text = preset.name,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // ==================== SUBMENU 6: FICHA DA MÚSICA, LETRA ONLINE & VÍNCULO 🔗 ====================
    activeSongDetail?.let { song ->
        var editBpm by remember(song.id) { mutableStateOf(song.bpm.roundToInt().toString()) }
        var editKey by remember(song.id) { mutableStateOf(song.musicalKey) }
        var editLyrics by remember(song.id) { mutableStateOf(song.lyricsAndChords) }
        var artistSearch by remember(song.id) { mutableStateOf("") }
        var isFetchingLyrics by remember(song.id) { mutableStateOf(false) }
        var linkCfg by remember(song.id) { mutableStateOf(StageStudioExtensions.getSongLinkConfig(context, song.id)) }

        ModalBottomSheet(onDismissRequest = { activeSongDetail = null }, containerColor = CardDark) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(song.title, color = AccentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editBpm,
                        onValueChange = { editBpm = it },
                        label = { Text("BPM") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = editKey,
                        onValueChange = { editKey = it },
                        label = { Text("Tom") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Vínculo Opcional 🔗
                Surface(color = CardElevated, shape = RoundedCornerShape(10.dp)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🔗 Vincular VS + BPM + Compasso", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Switch(
                                checked = linkCfg.linkEnabled,
                                onCheckedChange = {
                                    linkCfg = linkCfg.copy(
                                        linkEnabled = it,
                                        timeSigNumerator = timeSigNum,
                                        timeSigDenominator = timeSigDen,
                                        mixerPresetIndex = selectedPresetIdx
                                    )
                                }
                            )
                        }
                        if (linkCfg.linkEnabled && vsLibrary.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("VS Vinculado:", color = TextMuted, fontSize = 11.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(vsLibrary) { vs ->
                                    FilterChip(
                                        selected = linkCfg.savedVsId == vs.id,
                                        onClick = { linkCfg = linkCfg.copy(savedVsId = vs.id) },
                                        label = { Text(vs.title, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Busca Online de Letras
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = artistSearch,
                        onValueChange = { artistSearch = it },
                        placeholder = { Text("Artista (opcional)...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            isFetchingLyrics = true
                            scope.launch {
                                val res = StageStudioExtensions.fetchOnlineLyrics(song.title, artistSearch)
                                isFetchingLyrics = false
                                res.onSuccess { fetched ->
                                    editLyrics = fetched
                                    Toast.makeText(context, "Letra baixada!", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Não encontrada", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isFetchingLyrics
                    ) {
                        Text(if (isFetchingLyrics) "..." else "Buscar Letra", fontSize = 12.sp)
                    }
                }

                OutlinedTextField(
                    value = editLyrics,
                    onValueChange = { editLyrics = it },
                    label = { Text("Letra / Cifra / Anotações") },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val band = activeBand ?: return@OutlinedButton
                            val updatedBands = bands.map { b ->
                                if (b.id == band.id) b.copy(songs = b.songs.filterNot { it.id == song.id }) else b
                            }
                            bands = updatedBands
                            StageRepository.saveBands(context, updatedBands)
                            activeSongDetail = null
                        },
                        border = BorderStroke(1.dp, AccentRed)
                    ) {
                        Text("Excluir", color = AccentRed)
                    }

                    Button(
                        onClick = {
                            val band = activeBand ?: return@Button
                            val parsedBpm = editBpm.toFloatOrNull()?.coerceIn(30f, 300f) ?: song.bpm
                            val updatedSong = song.copy(
                                bpm = parsedBpm,
                                musicalKey = editKey.trim().ifEmpty { "Em" },
                                lyricsAndChords = editLyrics
                            )
                            val updatedBands = bands.map { b ->
                                if (b.id == band.id) {
                                    b.copy(songs = b.songs.map { if (it.id == song.id) updatedSong else it })
                                } else b
                            }
                            bands = updatedBands
                            StageRepository.saveBands(context, updatedBands)
                            StageStudioExtensions.saveSongLinkConfig(context, linkCfg)
                            activeSongDetail = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("SALVAR MÚSICA", color = BgDark, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// ==================== ÍCONES VETORIAIS (SPOTIFY & WHATSAPP) ====================
@Composable
private fun SpotifyVectorIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawCircle(color = Color(0xFF1DB954))
        val w = size.width
        val h = size.height
        drawLine(Color.Black, Offset(w * 0.25f, h * 0.38f), Offset(w * 0.75f, h * 0.42f), strokeWidth = w * 0.08f)
        drawLine(Color.Black, Offset(w * 0.28f, h * 0.54f), Offset(w * 0.70f, h * 0.57f), strokeWidth = w * 0.07f)
        drawLine(Color.Black, Offset(w * 0.32f, h * 0.69f), Offset(w * 0.65f, h * 0.71f), strokeWidth = w * 0.06f)
    }
}

@Composable
private fun WhatsAppVectorIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawCircle(color = Color(0xFF25D366))
        val w = size.width
        val h = size.height
        drawCircle(color = Color.White, radius = w * 0.24f, center = Offset(w * 0.5f, h * 0.5f))
    }
}

// ==================== DECODIFICADOR DE ÁUDIO PARA VS (MP3/WAV/M4A -> PCM STEREO) ====================
private data class DecodedAudioPcm(
    val pcmStereo: FloatArray,
    val numFrames: Int,
    val sampleRate: Int
)

private suspend fun decodeAudioFileToStereoFloat(file: File): DecodedAudioPcm? = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(file.absolutePath)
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
        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val outSamples = ArrayList<Float>(sampleRate * 2 * 30)
        val bufferInfo = MediaCodec.BufferInfo()
        var sawInputEOS = false
        var sawOutputEOS = false

        while (!sawOutputEOS) {
            if (!sawInputEOS) {
                val inIdx = codec.dequeueInputBuffer(10_000)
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

            val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
            if (outIdx >= 0) {
                val outBuf = codec.getOutputBuffer(outIdx)
                if (outBuf != null && bufferInfo.size > 0) {
                    outBuf.position(bufferInfo.offset)
                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                    val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val count = shortBuf.remaining()
                    var i = 0
                    while (i < count) {
                        if (channels == 1) {
                            val s = shortBuf.get(i) / 32768f
                            outSamples.add(s)
                            outSamples.add(s)
                            i += 1
                        } else {
                            val l = shortBuf.get(i) / 32768f
                            val r = if (i + 1 < count) shortBuf.get(i + 1) / 32768f else l
                            outSamples.add(l)
                            outSamples.add(r)
                            i += channels
                        }
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    sawOutputEOS = true
                }
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val newFmt = codec.outputFormat
                if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                }
                if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    channels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
        }

        val floatArr = FloatArray(outSamples.size) { outSamples[it] }
        DecodedAudioPcm(floatArr, floatArr.size / 2, sampleRate)
    } catch (_: Throwable) {
        null
    } finally {
        try { codec?.stop(); codec?.release() } catch (_: Throwable) {}
        try { extractor.release() } catch (_: Throwable) {}
    }
}

// ==================== HELPERS GERAIS ====================
private data class NoteReadout(val noteName: String, val cents: Int)

private fun hzToNoteInfo(hz: Float): NoteReadout {
    if (hz <= 20f) return NoteReadout("--", 0)
    val noteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val midiFloat = 69.0 + 12.0 * (ln(hz / 440.0) / ln(2.0))
    val midiInt = midiFloat.roundToInt()
    val cents = ((midiFloat - midiInt) * 100.0).roundToInt()
    val noteIdx = ((midiInt % 12) + 12) % 12
    val octave = (midiInt / 12) - 1
    return NoteReadout("${noteNames[noteIdx]}$octave", cents)
}

private fun formatSeconds(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    val m = s / 60
    val rem = s % 60
    return String.format(Locale.US, "%02d:%02d", m, rem)
}

private fun getRecordingsDir(context: Context): File {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "Recordings")
    if (!dir.exists()) dir.mkdirs()
    return dir
}

private fun listRecordings(context: Context): List<File> {
    return getRecordingsDir(context)
        .listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()
}

private fun shareFileViaIntent(context: Context, file: File, mimeType: String) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar"))
    } catch (t: Throwable) {
        Toast.makeText(context, "Erro ao compartilhar: ${t.message}", Toast.LENGTH_SHORT).show()
    }
}

private fun encodeUriToSmallBase64(context: Context, uri: Uri): String {
    return try {
        val rawBmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return ""
        val scaled = Bitmap.createScaledBitmap(rawBmp, 160, 160, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (_: Throwable) {
        ""
    }
}

private fun decodeBase64Bitmap(b64: String): Bitmap? {
    if (b64.isBlank()) return null
    return try {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Throwable) {
        null
    }
}
