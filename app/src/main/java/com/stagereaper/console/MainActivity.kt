package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.abs

data class SyncedLyricLine(
    val timeSec: Float,
    val text: String
)

data class VsTrackItem(
    val id: String,
    val title: String,
    val filePath: String,
    val durationSec: Float,
    val sampleRate: Int = 48000,
    val formatInfo: String = "48 kHz Estéreo"
)

data class SongItem(
    val id: String,
    val title: String,
    val artist: String,
    val bpm: Float,
    val timeSigNum: Int,
    val timeSigDen: Int,
    val musicalKey: String = "",
    val plainLyrics: String = "",
    val syncedLyrics: List<SyncedLyricLine> = emptyList(),
    val spotifyUrl: String = "",
    val vsTrack: VsTrackItem? = null
)

data class BandProfile(
    val id: String,
    val bandName: String,
    val musicianName: String,
    val avatarBase64: String? = null,
    val songs: List<SongItem> = emptyList()
)

private val BgDark = Color(0xFF0A0F12)
private val SurfaceCard = Color(0xFF121A20)
private val SurfaceElevated = Color(0xFF19242C)
private val NeonCyan = Color(0xFF00E5FF)
private val NeonGreen = Color(0xFF00E676)
private val NeonRed = Color(0xFFFF453A)
private val NeonAmber = Color(0xFFFFB300)
private val TextPrimary = Color(0xFFF2F6F9)
private val TextMuted = Color(0xFF8FA3B0)

private val StageReaperDarkScheme = darkColorScheme(
    primary = NeonCyan,
    secondary = NeonGreen,
    tertiary = NeonRed,
    background = BgDark,
    surface = SurfaceCard,
    onPrimary = BgDark,
    onSecondary = BgDark,
    onBackground = TextPrimary,
    onSurface = TextPrimary
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = StageReaperDarkScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = BgDark) {
                    StageReaperApp()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            NativeAudioBridge.stopRecording()
            NativeAudioBridge.stopEngine()
        }
    }
}

private object StageStorage {
    private const val PREFS_NAME = "stagereaper_console_v2"
    private const val KEY_PROFILES = "band_profiles_json"
    private const val KEY_ACTIVE_PROFILE = "active_profile_id"

    fun loadProfiles(context: Context): Pair<List<BandProfile>, String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROFILES, null)
        val savedActiveId = prefs.getString(KEY_ACTIVE_PROFILE, "").orEmpty()

        if (raw.isNullOrBlank()) {
            val defaultProfiles = createDefaultProfiles()
            saveProfiles(context, defaultProfiles, defaultProfiles.first().id)
            return defaultProfiles to defaultProfiles.first().id
        }

        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<BandProfile>()
            for (i in 0 until arr.length()) {
                val pObj = arr.optJSONObject(i) ?: continue
                val songsArr = pObj.optJSONArray("songs") ?: JSONArray()
                val songs = mutableListOf<SongItem>()
                for (j in 0 until songsArr.length()) {
                    val sObj = songsArr.optJSONObject(j) ?: continue
                    val syncedArr = sObj.optJSONArray("syncedLyrics") ?: JSONArray()
                    val synced = mutableListOf<SyncedLyricLine>()
                    for (k in 0 until syncedArr.length()) {
                        val lObj = syncedArr.optJSONObject(k) ?: continue
                        synced.add(
                            SyncedLyricLine(
                                timeSec = lObj.optDouble("timeSec", 0.0).toFloat(),
                                text = lObj.optString("text", "")
                            )
                        )
                    }
                    val vsObj = sObj.optJSONObject("vsTrack")
                    val vs = if (vsObj != null) {
                        VsTrackItem(
                            id = vsObj.optString("id", UUID.randomUUID().toString()),
                            title = vsObj.optString("title", "VS"),
                            filePath = vsObj.optString("filePath", ""),
                            durationSec = vsObj.optDouble("durationSec", 0.0).toFloat(),
                            sampleRate = vsObj.optInt("sampleRate", 48000),
                            formatInfo = vsObj.optString("formatInfo", "48 kHz Estéreo")
                        )
                    } else null

                    songs.add(
                        SongItem(
                            id = sObj.optString("id", UUID.randomUUID().toString()),
                            title = sObj.optString("title", "Música"),
                            artist = sObj.optString("artist", ""),
                            bpm = sObj.optDouble("bpm", 120.0).toFloat(),
                            timeSigNum = sObj.optInt("timeSigNum", 4),
                            timeSigDen = sObj.optInt("timeSigDen", 4),
                            musicalKey = sObj.optString("musicalKey", ""),
                            plainLyrics = sObj.optString("plainLyrics", ""),
                            syncedLyrics = synced,
                            spotifyUrl = sObj.optString("spotifyUrl", ""),
                            vsTrack = vs
                        )
                    )
                }
                list.add(
                    BandProfile(
                        id = pObj.optString("id", UUID.randomUUID().toString()),
                        bandName = pObj.optString("bandName", "Minha Banda"),
                        musicianName = pObj.optString("musicianName", "Leandro Rodrigues"),
                        avatarBase64 = pObj.optString("avatarBase64", "").takeIf { it.isNotBlank() },
                        songs = songs
                    )
                )
            }
            if (list.isEmpty()) {
                val def = createDefaultProfiles()
                def to def.first().id
            } else {
                val active = list.firstOrNull { it.id == savedActiveId }?.id ?: list.first().id
                list to active
            }
        } catch (_: Exception) {
            val def = createDefaultProfiles()
            def to def.first().id
        }
    }

    fun saveProfiles(context: Context, profiles: List<BandProfile>, activeId: String) {
        try {
            val arr = JSONArray()
            for (p in profiles) {
                val pObj = JSONObject().apply {
                    put("id", p.id)
                    put("bandName", p.bandName)
                    put("musicianName", p.musicianName)
                    put("avatarBase64", p.avatarBase64 ?: "")
                }
                val songsArr = JSONArray()
                for (s in p.songs) {
                    val sObj = JSONObject().apply {
                        put("id", s.id)
                        put("title", s.title)
                        put("artist", s.artist)
                        put("bpm", s.bpm.toDouble())
                        put("timeSigNum", s.timeSigNum)
                        put("timeSigDen", s.timeSigDen)
                        put("musicalKey", s.musicalKey)
                        put("plainLyrics", s.plainLyrics)
                        put("spotifyUrl", s.spotifyUrl)
                    }
                    val syncedArr = JSONArray()
                    for (line in s.syncedLyrics) {
                        syncedArr.put(JSONObject().apply {
                            put("timeSec", line.timeSec.toDouble())
                            put("text", line.text)
                        })
                    }
                    sObj.put("syncedLyrics", syncedArr)
                    s.vsTrack?.let { vs ->
                        sObj.put("vsTrack", JSONObject().apply {
                            put("id", vs.id)
                            put("title", vs.title)
                            put("filePath", vs.filePath)
                            put("durationSec", vs.durationSec.toDouble())
                            put("sampleRate", vs.sampleRate)
                            put("formatInfo", vs.formatInfo)
                        })
                    }
                    songsArr.put(sObj)
                }
                pObj.put("songs", songsArr)
                arr.put(pObj)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_PROFILES, arr.toString())
                .putString(KEY_ACTIVE_PROFILE, activeId)
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun createDefaultProfiles(): List<BandProfile> {
        val sampleSongs = listOf(
            SongItem(
                id = UUID.randomUUID().toString(),
                title = "Ecos do Vale",
                artist = "Pietá",
                bpm = 128f,
                timeSigNum = 4,
                timeSigDen = 4,
                musicalKey = "Em",
                plainLyrics = "Nas montanhas de Piedade o vento chama...\nO eco atravessa o vale na noite fria."
            ),
            SongItem(
                id = UUID.randomUUID().toString(),
                title = "Torre de Paineira",
                artist = "Pietá",
                bpm = 112f,
                timeSigNum = 4,
                timeSigDen = 4,
                musicalKey = "Em",
                plainLyrics = "Lá no alto da serra a torre vigia...\nSó o eco do vento sem lei\nEm cada folha, uma alma reina!"
            )
        )
        return listOf(
            BandProfile(
                id = UUID.randomUUID().toString(),
                bandName = "Trinca Rock",
                musicianName = "Leandro Rodrigues",
                songs = sampleSongs
            ),
            BandProfile(
                id = UUID.randomUUID().toString(),
                bandName = "Pietá",
                musicianName = "Leandro Rodrigues",
                songs = sampleSongs
            )
        )
    }
}

@Composable
fun StageReaperApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = context as? ComponentActivity

    val profiles = remember { mutableStateListOf<BandProfile>() }
    var activeProfileId by remember { mutableStateOf("") }
    var activeSongId by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }

    // Estado de Hardware Blindado (Padrão: IN desligado, OUT alto-falante S25)
    var hwStatus by remember { mutableStateOf(StageStudioExtensions.inspectHardware(context)) }
    var allowManualBuiltInMic by remember { mutableStateOf(false) }
    var inputEnabled by remember { mutableStateOf(false) }
    var outputEnabled by remember { mutableStateOf(true) }
    var keepScreenOn by remember { mutableStateOf(true) }
    var showHardwareDialog by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }

    // Telemetria em tempo real
    var inputLevelDb by remember { mutableFloatStateOf(-96f) }
    var compGrDb by remember { mutableFloatStateOf(0f) }
    var detectedPitchHz by remember { mutableFloatStateOf(0f) }
    var currentBeat by remember { mutableIntStateOf(0) }
    var isClickPlaying by remember { mutableStateOf(false) }
    var isVsPlaying by remember { mutableStateOf(false) }
    var vsPositionSec by remember { mutableFloatStateOf(0f) }
    var vsDurationSec by remember { mutableFloatStateOf(0f) }

    // Controles Palco & Sincronia
    var linkClickToVs by remember { mutableStateOf(true) }
    var bpm by remember { mutableFloatStateOf(120f) }
    var timeSigNum by remember { mutableIntStateOf(4) }
    var timeSigDen by remember { mutableIntStateOf(4) }
    var accentFirstBeat by remember { mutableStateOf(true) }
    var vsPlaybackRate by remember { mutableFloatStateOf(1.0f) }
    var loopEnabled by remember { mutableStateOf(false) }
    var loopStartSec by remember { mutableFloatStateOf(0f) }
    var loopEndSec by remember { mutableFloatStateOf(16f) }

    // Controles Mixer
    var masterVolume by remember { mutableFloatStateOf(1.0f) }
    var vsVolume by remember { mutableFloatStateOf(0.85f) }
    var vsRouting by remember { mutableIntStateOf(NativeAudioBridge.ROUTE_LR) }
    var clickVolume by remember { mutableFloatStateOf(0.85f) }
    var clickRouting by remember { mutableIntStateOf(NativeAudioBridge.ROUTE_LR) }
    var inputGainDb by remember { mutableFloatStateOf(0f) }
    var eqLowDb by remember { mutableFloatStateOf(0f) }
    var eqMidDb by remember { mutableFloatStateOf(0f) }
    var eqHighDb by remember { mutableFloatStateOf(0f) }
    var hpfEnabled by remember { mutableStateOf(false) }
    var gateEnabled by remember { mutableStateOf(true) }
    var compEnabled by remember { mutableStateOf(false) }
    var limiterEnabled by remember { mutableStateOf(true) }

    // Controles Gravação WAV (Matriz 3 Fontes: Entrada + VS + Click)
    var recIncludeInput by remember { mutableStateOf(false) }
    var recIncludeVs by remember { mutableStateOf(true) }
    var recIncludeClick by remember { mutableStateOf(false) }
    var recStereo by remember { mutableStateOf(true) }
    var isRecording by remember { mutableStateOf(false) }
    var recElapsedSec by remember { mutableIntStateOf(0) }
    val recordings = remember { mutableStateListOf<File>() }
    val recPlayer = remember { RecordingTimelinePlayer() }
    var playingRecPath by remember { mutableStateOf<String?>(null) }

    // Permissão de Áudio (para quando usar USB Input ou Mic S25 manual)
    var hasRecordPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingInputAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRecordPermission = granted
        if (granted) {
            pendingInputAction?.invoke()
        } else {
            Toast.makeText(context, "Permissão de áudio necessária para capturar entrada.", Toast.LENGTH_SHORT).show()
        }
        pendingInputAction = null
    }

    fun applyHardwareRouting(reasonRestart: Boolean = true) {
        val status = StageStudioExtensions.inspectHardware(context)
        hwStatus = status

        // Se conectou USB, desativa imediatamente qualquer permissão manual do mic interno do S25
        if (status.isUsbConnected && status.usbInputDeviceId > 0) {
            allowManualBuiltInMic = false
            if (!isRecording) {
                recIncludeInput = true
            }
        } else if (!allowManualBuiltInMic) {
            if (!isRecording) {
                recIncludeInput = false
            }
        }

        val targetInId = when {
            status.usbInputDeviceId > 0 -> status.usbInputDeviceId
            allowManualBuiltInMic && status.builtInMicDeviceId > 0 -> status.builtInMicDeviceId
            else -> 0
        }

        NativeAudioBridge.setPreferredDevices(targetInId, status.preferredOutputDeviceId)

        if (targetInId <= 0 && inputEnabled) {
            NativeAudioBridge.setInputEnabled(false)
            inputEnabled = false
        } else if (reasonRestart) {
            NativeAudioBridge.restartOnDeviceChange()
            inputEnabled = NativeAudioBridge.isInputStreamActive()
        }
    }

    fun requestEnableInput(onReady: (() -> Unit)? = null) {
        val status = StageStudioExtensions.inspectHardware(context)
        hwStatus = status
        val targetInId = when {
            status.usbInputDeviceId > 0 -> status.usbInputDeviceId
            allowManualBuiltInMic && status.builtInMicDeviceId > 0 -> status.builtInMicDeviceId
            else -> 0
        }
        if (targetInId <= 0) {
            showHardwareDialog = true
            Toast.makeText(
                context,
                "Conecte a Joyo Momix ou habilite o Mic S25 manualmente.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (!hasRecordPermission) {
            pendingInputAction = {
                NativeAudioBridge.setPreferredDevices(targetInId, status.preferredOutputDeviceId)
                NativeAudioBridge.setInputEnabled(true)
                inputEnabled = NativeAudioBridge.isInputStreamActive()
                onReady?.invoke()
            }
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        NativeAudioBridge.setPreferredDevices(targetInId, status.preferredOutputDeviceId)
        NativeAudioBridge.setInputEnabled(true)
        inputEnabled = NativeAudioBridge.isInputStreamActive()
        onReady?.invoke()
    }

    // KeepScreenOn
    LaunchedEffect(keepScreenOn) {
        if (keepScreenOn) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Boot inicial limpo: carrega perfis, aplica roteamento padrão (IN:OFF, OUT:S25/USB/BT) e inicia motor
    LaunchedEffect(Unit) {
        val (loadedProfiles, activeId) = StageStorage.loadProfiles(context)
        profiles.clear()
        profiles.addAll(loadedProfiles)
        activeProfileId = activeId
        val firstSong = loadedProfiles.firstOrNull { it.id == activeId }?.songs?.firstOrNull()
        if (firstSong != null) {
            activeSongId = firstSong.id
            bpm = firstSong.bpm
            timeSigNum = firstSong.timeSigNum
            timeSigDen = firstSong.timeSigDen
            NativeAudioBridge.setBpm(firstSong.bpm)
            NativeAudioBridge.setTimeSignature(firstSong.timeSigNum, firstSong.timeSigDen)
            StageStudioExtensions.loadCachedVsToEngine(firstSong.vsTrack)
            vsDurationSec = NativeAudioBridge.getVsDurationSec()
        }

        val initialHw = StageStudioExtensions.inspectHardware(context)
        hwStatus = initialHw
        val initialInId = if (initialHw.usbInputDeviceId > 0) initialHw.usbInputDeviceId else 0
        recIncludeInput = initialInId > 0
        NativeAudioBridge.setPreferredDevices(initialInId, initialHw.preferredOutputDeviceId)
        // Abre sempre com IN desligado na tela inicial para silêncio absoluto na Joyo Momix
        NativeAudioBridge.startEngine(enableInput = false, enableOutput = true)
        NativeAudioBridge.setDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
        inputEnabled = false
        outputEnabled = true

        recordings.clear()
        recordings.addAll(StageStudioExtensions.listRecordings(context))
    }

    // Listener automático de conexão/desconexão USB, Fone P2 e Bluetooth com debounce
    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val handler = Handler(Looper.getMainLooper())
        var pendingRunnable: Runnable? = null

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                pendingRunnable?.let { handler.removeCallbacks(it) }
                val r = Runnable { applyHardwareRouting(reasonRestart = true) }
                pendingRunnable = r
                handler.postDelayed(r, 350L)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                pendingRunnable?.let { handler.removeCallbacks(it) }
                val r = Runnable { applyHardwareRouting(reasonRestart = true) }
                pendingRunnable = r
                handler.postDelayed(r, 350L)
            }
        }
        am?.registerAudioDeviceCallback(callback, handler)
        onDispose {
            pendingRunnable?.let { handler.removeCallbacks(it) }
            am?.unregisterAudioDeviceCallback(callback)
            recPlayer.stop()
        }
    }

    // Entrada sob demanda ao entrar na aba Afinador (se USB conectada ou Mic manual permitido)
    LaunchedEffect(selectedTab) {
        if (selectedTab == 3 && !inputEnabled) {
            val status = StageStudioExtensions.inspectHardware(context)
            hwStatus = status
            if (status.usbInputDeviceId > 0 || allowManualBuiltInMic) {
                requestEnableInput()
            }
        }
    }

    // Loop de telemetria leve (25 Hz)
    LaunchedEffect(Unit) {
        while (isActive) {
            inputEnabled = NativeAudioBridge.isInputStreamActive()
            inputLevelDb = if (inputEnabled) NativeAudioBridge.getInputLevelDb() else -96f
            compGrDb = if (inputEnabled) NativeAudioBridge.getCompressorGrDb() else 0f
            detectedPitchHz = if (inputEnabled) NativeAudioBridge.getDetectedPitchHz() else 0f
            currentBeat = NativeAudioBridge.getCurrentBeat()
            isClickPlaying = NativeAudioBridge.isMetronomePlaying()
            isVsPlaying = NativeAudioBridge.isVsPlaying()
            vsPositionSec = NativeAudioBridge.getVsPositionSec()
            vsDurationSec = NativeAudioBridge.getVsDurationSec()
            delay(40L)
        }
    }

    val currentProfile = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
    val currentSong = currentProfile?.songs?.firstOrNull { it.id == activeSongId }
        ?: currentProfile?.songs?.firstOrNull()

    fun persistAll() {
        StageStorage.saveProfiles(context, profiles.toList(), activeProfileId)
    }

    fun selectSong(song: SongItem) {
        activeSongId = song.id
        NativeAudioBridge.setVsPlaying(false)
        NativeAudioBridge.setMetronomePlaying(false)
        bpm = song.bpm
        timeSigNum = song.timeSigNum
        timeSigDen = song.timeSigDen
        NativeAudioBridge.setBpm(song.bpm)
        NativeAudioBridge.setTimeSignature(song.timeSigNum, song.timeSigDen)
        scope.launch {
            StageStudioExtensions.loadCachedVsToEngine(song.vsTrack)
            vsPositionSec = 0f
            vsDurationSec = NativeAudioBridge.getVsDurationSec()
        }
    }

    fun updateCurrentSong(updated: SongItem) {
        val pIdx = profiles.indexOfFirst { it.id == currentProfile?.id }
        if (pIdx >= 0) {
            val p = profiles[pIdx]
            val newSongs = p.songs.map { if (it.id == updated.id) updated else it }
            profiles[pIdx] = p.copy(songs = newSongs)
            persistAll()
        }
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceCard)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                // Linha 1: Perfil da Banda + Músico + Botão Perfil
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showProfileDialog = true }
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val avatarBmp = remember(currentProfile?.avatarBase64) {
                            StageStudioExtensions.decodeBase64ToImageBitmap(currentProfile?.avatarBase64)
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceElevated)
                                .border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarBmp != null) {
                                Image(
                                    bitmap = avatarBmp,
                                    contentDescription = "Avatar Banda",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text(
                                    text = (currentProfile?.bandName?.take(2) ?: "SR").uppercase(),
                                    color = NeonCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentProfile?.bandName ?: "StageReaper",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentProfile?.musicianName ?: "Leandro Rodrigues",
                                color = TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showProfileDialog = true },
                        border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonRed),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Bandas", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Linha 2: IN | VU SINAL | OUT | Tela | Hardware (USB / BT / Fone / S25)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val inBadgeText = when {
                        !inputEnabled -> "IN:OFF"
                        hwStatus.usbInputDeviceId > 0 -> "IN:USB"
                        else -> "IN:S25"
                    }
                    val inColor = when {
                        !inputEnabled -> TextMuted
                        hwStatus.usbInputDeviceId > 0 -> NeonCyan
                        else -> NeonAmber
                    }

                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                if (inputEnabled) {
                                    NativeAudioBridge.setInputEnabled(false)
                                    inputEnabled = false
                                } else {
                                    requestEnableInput()
                                }
                            },
                        color = if (inputEnabled) inColor.copy(alpha = 0.16f) else SurfaceElevated,
                        border = BorderStroke(1.dp, inColor.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = inBadgeText,
                            color = inColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    // Medidor VU compacto
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("SINAL", color = TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (inputEnabled) "${inputLevelDb.toInt()} dB" else "MUDO",
                                color = if (inputLevelDb > -6f) NeonRed else TextMuted,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        val normVu = ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(SurfaceElevated)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(normVu)
                                    .height(4.dp)
                                    .background(
                                        when {
                                            normVu > 0.88f -> NeonRed
                                            normVu > 0.65f -> NeonAmber
                                            else -> NeonGreen
                                        }
                                    )
                            )
                        }
                    }

                    // Botão OUT
                    val outColor = if (outputEnabled) NeonGreen else NeonRed
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                val next = !outputEnabled
                                outputEnabled = next
                                NativeAudioBridge.setOutputEnabled(next)
                            },
                        color = outColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, outColor.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (outputEnabled) "OUT:ON" else "OUT:OFF",
                            color = outColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    // Botão Tela
                    val screenColor = if (keepScreenOn) NeonCyan else TextMuted
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { keepScreenOn = !keepScreenOn },
                        color = if (keepScreenOn) NeonCyan.copy(alpha = 0.12f) else SurfaceElevated,
                        border = BorderStroke(1.dp, screenColor.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Tela",
                            color = screenColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp)
                        )
                    }

                    // Botão Hardware (USB / BT / Fone / S25)
                    val hwColor = when (hwStatus.outputModeBadge) {
                        "USB" -> NeonCyan
                        "BT", "Fone" -> NeonGreen
                        else -> TextPrimary
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                hwStatus = StageStudioExtensions.inspectHardware(context)
                                showHardwareDialog = true
                            },
                        color = hwColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, hwColor.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = hwStatus.outputModeBadge,
                            color = hwColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        },
        bottomBar = {
            val tabs = listOf("Palco", "Mixer", "Setlist", "Afinador", "Gravar")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceCard)
                    .border(BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f)))
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                tabs.forEachIndexed { idx, label ->
                    val selected = selectedTab == idx
                    val activeCol = if (idx == 4 && isRecording) NeonRed else NeonCyan
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedTab = idx }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (selected) 7.dp else 5.dp)
                                .clip(CircleShape)
                                .background(if (selected) activeCol else TextMuted.copy(alpha = 0.4f))
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = label,
                            color = if (selected) activeCol else TextMuted,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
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
                0 -> PalcoTab(
                    songs = currentProfile?.songs.orEmpty(),
                    currentSong = currentSong,
                    onSelectSong = { selectSong(it) },
                    onUpdateSong = { updateCurrentSong(it) },
                    linkClickToVs = linkClickToVs,
                    onToggleLinkClick = { linkClickToVs = it },
                    bpm = bpm,
                    onBpmChange = { newBpm ->
                        bpm = newBpm.coerceIn(30f, 300f)
                        NativeAudioBridge.setBpm(bpm)
                        currentSong?.let { updateCurrentSong(it.copy(bpm = bpm)) }
                    },
                    timeSigNum = timeSigNum,
                    timeSigDen = timeSigDen,
                    onTimeSigChange = { n, d ->
                        timeSigNum = n
                        timeSigDen = d
                        NativeAudioBridge.setTimeSignature(n, d)
                        currentSong?.let { updateCurrentSong(it.copy(timeSigNum = n, timeSigDen = d)) }
                    },
                    accentFirstBeat = accentFirstBeat,
                    onToggleAccent = {
                        accentFirstBeat = it
                        NativeAudioBridge.setAccentFirstBeat(it)
                    },
                    currentBeat = currentBeat,
                    isClickPlaying = isClickPlaying,
                    isVsPlaying = isVsPlaying,
                    vsPositionSec = vsPositionSec,
                    vsDurationSec = vsDurationSec,
                    vsPlaybackRate = vsPlaybackRate,
                    onPlaybackRateChange = { r ->
                        vsPlaybackRate = r
                        NativeAudioBridge.setVsPlaybackRate(r)
                    },
                    loopEnabled = loopEnabled,
                    loopStartSec = loopStartSec,
                    loopEndSec = loopEndSec,
                    onLoopChange = { en, s, e ->
                        loopEnabled = en
                        loopStartSec = s
                        loopEndSec = e
                        NativeAudioBridge.setVsLoop(en, s, e)
                    }
                )

                1 -> MixerTab(
                    masterVolume = masterVolume,
                    onMasterChange = {
                        masterVolume = it
                        NativeAudioBridge.setMasterVolume(it)
                    },
                    vsVolume = vsVolume,
                    onVsVolumeChange = {
                        vsVolume = it
                        NativeAudioBridge.setVsVolume(it)
                    },
                    vsRouting = vsRouting,
                    onVsRoutingChange = {
                        vsRouting = it
                        NativeAudioBridge.setVsRouting(it)
                    },
                    clickVolume = clickVolume,
                    onClickVolumeChange = {
                        clickVolume = it
                        NativeAudioBridge.setClickVolume(it)
                    },
                    clickRouting = clickRouting,
                    onClickRoutingChange = {
                        clickRouting = it
                        NativeAudioBridge.setClickRouting(it)
                    },
                    inputGainDb = inputGainDb,
                    onInputGainChange = {
                        inputGainDb = it
                        NativeAudioBridge.setInputGainDb(it)
                    },
                    eqLowDb = eqLowDb,
                    eqMidDb = eqMidDb,
                    eqHighDb = eqHighDb,
                    onEqChange = { l, m, h ->
                        eqLowDb = l
                        eqMidDb = m
                        eqHighDb = h
                        NativeAudioBridge.setEqBandsDb(l, m, h)
                    },
                    hpfEnabled = hpfEnabled,
                    gateEnabled = gateEnabled,
                    compEnabled = compEnabled,
                    limiterEnabled = limiterEnabled,
                    onDynamicsChange = { hpf, gate, comp, lim ->
                        hpfEnabled = hpf
                        gateEnabled = gate
                        compEnabled = comp
                        limiterEnabled = lim
                        NativeAudioBridge.setDynamics(hpf, gate, comp, lim)
                    },
                    compGrDb = compGrDb
                )

                2 -> SetlistTab(
                    songs = currentProfile?.songs.orEmpty(),
                    activeSongId = currentSong?.id.orEmpty(),
                    onSelectSong = {
                        selectSong(it)
                        selectedTab = 0
                    },
                    onUpdateSongs = { newList ->
                        val pIdx = profiles.indexOfFirst { it.id == currentProfile?.id }
                        if (pIdx >= 0) {
                            profiles[pIdx] = profiles[pIdx].copy(songs = newList)
                            persistAll()
                        }
                    }
                )

                3 -> AfinadorTab(
                    inputEnabled = inputEnabled,
                    hwStatus = hwStatus,
                    detectedPitchHz = detectedPitchHz,
                    onEnableInput = { requestEnableInput() }
                )

                4 -> GravarTab(
                    hwStatus = hwStatus,
                    inputEnabled = inputEnabled,
                    allowManualBuiltInMic = allowManualBuiltInMic,
                    recIncludeInput = recIncludeInput,
                    onToggleRecInput = { wantInput ->
                        if (wantInput) {
                            if (hwStatus.usbInputDeviceId > 0 || allowManualBuiltInMic) {
                                recIncludeInput = true
                            } else {
                                showHardwareDialog = true
                                Toast.makeText(
                                    context,
                                    "Conecte a Joyo Momix ou habilite o Mic S25 manualmente.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        } else {
                            recIncludeInput = false
                        }
                    },
                    recIncludeVs = recIncludeVs,
                    onToggleRecVs = { recIncludeVs = it },
                    recIncludeClick = recIncludeClick,
                    onToggleRecClick = { recIncludeClick = it },
                    recStereo = recStereo,
                    onToggleRecStereo = { recStereo = it },
                    isRecording = isRecording,
                    recElapsedSec = recElapsedSec,
                    onStartRecording = {
                        if (!recIncludeInput && !recIncludeVs && !recIncludeClick) {
                            Toast.makeText(context, "Ative ao menos uma fonte para gravar.", Toast.LENGTH_SHORT).show()
                            return@GravarTab
                        }
                        val launchRec: () -> Unit = {
                            val sr = NativeAudioBridge.getOutputSampleRate().coerceAtLeast(48000)
                            NativeAudioBridge.startRecording(
                                includeInput = recIncludeInput && NativeAudioBridge.isInputStreamActive(),
                                includeVs = recIncludeVs,
                                includeClick = recIncludeClick,
                                stereo = recStereo
                            )
                            isRecording = true
                            recElapsedSec = 0
                            scope.launch {
                                StageStudioExtensions.recordAudioLoop(
                                    context = context,
                                    stereo = recStereo,
                                    sampleRate = sr,
                                    onElapsedSec = { recElapsedSec = it }
                                )
                                isRecording = false
                                recordings.clear()
                                recordings.addAll(StageStudioExtensions.listRecordings(context))
                            }
                        }

                        if (recIncludeInput && !NativeAudioBridge.isInputStreamActive()) {
                            requestEnableInput { launchRec() }
                        } else {
                            launchRec()
                        }
                    },
                    onStopRecording = {
                        NativeAudioBridge.stopRecording()
                        isRecording = false
                    },
                    recordings = recordings,
                    recPlayer = recPlayer,
                    playingRecPath = playingRecPath,
                    onPlayingRecPathChange = { playingRecPath = it },
                    onRefreshRecordings = {
                        recordings.clear()
                        recordings.addAll(StageStudioExtensions.listRecordings(context))
                    },
                    onConvertRecToSong = { wavFile, title ->
                        scope.launch {
                            when (val res = StageStudioExtensions.convertRecordingFileToVs(context, wavFile, title)) {
                                is VsImportResult.Success -> {
                                    val newSong = SongItem(
                                        id = UUID.randomUUID().toString(),
                                        title = res.track.title,
                                        artist = currentProfile?.bandName ?: "Ensaio",
                                        bpm = bpm,
                                        timeSigNum = timeSigNum,
                                        timeSigDen = timeSigDen,
                                        vsTrack = res.track
                                    )
                                    val pIdx = profiles.indexOfFirst { it.id == currentProfile?.id }
                                    if (pIdx >= 0) {
                                        profiles[pIdx] = profiles[pIdx].copy(songs = profiles[pIdx].songs + newSong)
                                        persistAll()
                                        selectSong(newSong)
                                        selectedTab = 0
                                        Toast.makeText(context, "Enviado ao Palco como VS!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                is VsImportResult.Error -> {
                                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    // Janela: Fluxo de Áudio & Hardware (Blindado)
    if (showHardwareDialog) {
        AlertDialog(
            onDismissRequest = { showHardwareDialog = false },
            containerColor = SurfaceCard,
            title = {
                Text("Fluxo de Áudio & Hardware", color = NeonCyan, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (hwStatus.isUsbConnected) {
                            "Interface USB Ativa: ${hwStatus.usbName}"
                        } else {
                            "Modo Celular S25 (${hwStatus.outputLabel})"
                        },
                        color = TextMuted,
                        fontSize = 12.sp
                    )

                    // Bloco 1: Entrada
                    Card(colors = CardDefaults.cardColors(containerColor = SurfaceElevated)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("1. ENTRADA (Gravar / Afinador)", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text("Origem: ${hwStatus.inputLabel}", color = TextPrimary, fontSize = 13.sp)
                                    Text(
                                        text = if (inputEnabled) "Stream ativo (48000 Hz)" else "Desligado (sem chiado)",
                                        color = if (inputEnabled) NeonGreen else TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Switch(
                                    checked = inputEnabled,
                                    onCheckedChange = { wantOn ->
                                        if (wantOn) {
                                            requestEnableInput()
                                        } else {
                                            NativeAudioBridge.setInputEnabled(false)
                                            inputEnabled = false
                                        }
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = NeonCyan)
                                )
                            }

                            if (!hwStatus.isUsbConnected) {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Permitir Mic Interno S25", color = NeonAmber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Desliga automático ao plugar USB", color = TextMuted, fontSize = 10.sp)
                                    }
                                    Switch(
                                        checked = allowManualBuiltInMic,
                                        onCheckedChange = { allow ->
                                            allowManualBuiltInMic = allow
                                            if (!allow) {
                                                NativeAudioBridge.setPreferredDevices(0, hwStatus.preferredOutputDeviceId)
                                                NativeAudioBridge.setInputEnabled(false)
                                                inputEnabled = false
                                                recIncludeInput = false
                                            } else {
                                                applyHardwareRouting(reasonRestart = false)
                                            }
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = NeonAmber)
                                    )
                                }
                            }
                        }
                    }

                    // Bloco 2: Saída
                    Card(colors = CardDefaults.cardColors(containerColor = SurfaceElevated)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("2. SAÍDA DO APP (Palco / Fone)", color = NeonGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("Destino: ${hwStatus.outputLabel}", color = TextPrimary, fontSize = 13.sp)
                                Text("48000 Hz Estéreo • Latência Sincronizada", color = TextMuted, fontSize = 11.sp)
                            }
                            Switch(
                                checked = outputEnabled,
                                onCheckedChange = {
                                    outputEnabled = it
                                    NativeAudioBridge.setOutputEnabled(it)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = NeonGreen)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { applyHardwareRouting(reasonRestart = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = BgDark)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reescanear", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHardwareDialog = false }) {
                    Text("Fechar", color = TextMuted)
                }
            }
        )
    }

    // Janela: Gerenciar Perfis de Banda
    if (showProfileDialog) {
        BandProfilesDialog(
            profiles = profiles,
            activeProfileId = activeProfileId,
            onSelectProfile = { id ->
                activeProfileId = id
                persistAll()
                val first = profiles.firstOrNull { it.id == id }?.songs?.firstOrNull()
                if (first != null) selectSong(first)
                showProfileDialog = false
            },
            onSaveProfile = { updatedProfile, isNew ->
                if (isNew) {
                    profiles.add(updatedProfile)
                    activeProfileId = updatedProfile.id
                } else {
                    val idx = profiles.indexOfFirst { it.id == updatedProfile.id }
                    if (idx >= 0) profiles[idx] = updatedProfile
                }
                persistAll()
            },
            onDeleteProfile = { id ->
                if (profiles.size > 1) {
                    profiles.removeAll { it.id == id }
                    if (activeProfileId == id) {
                        activeProfileId = profiles.first().id
                    }
                    persistAll()
                }
            },
            onDismiss = { showProfileDialog = false }
        )
    }
}

@Composable
private fun PalcoTab(
    songs: List<SongItem>,
    currentSong: SongItem?,
    onSelectSong: (SongItem) -> Unit,
    onUpdateSong: (SongItem) -> Unit,
    linkClickToVs: Boolean,
    onToggleLinkClick: (Boolean) -> Unit,
    bpm: Float,
    onBpmChange: (Float) -> Unit,
    timeSigNum: Int,
    timeSigDen: Int,
    onTimeSigChange: (Int, Int) -> Unit,
    accentFirstBeat: Boolean,
    onToggleAccent: (Boolean) -> Unit,
    currentBeat: Int,
    isClickPlaying: Boolean,
    isVsPlaying: Boolean,
    vsPositionSec: Float,
    vsDurationSec: Float,
    vsPlaybackRate: Float,
    onPlaybackRateChange: (Float) -> Unit,
    loopEnabled: Boolean,
    loopStartSec: Float,
    loopEndSec: Float,
    onLoopChange: (Boolean, Float, Float) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLyricSearch by remember { mutableStateOf(false) }
    var showLyricEditor by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Navegação rápida de música no Setlist
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val curIdx = songs.indexOfFirst { it.id == currentSong?.id }
                IconButton(
                    onClick = {
                        if (songs.isNotEmpty()) {
                            val prev = if (curIdx > 0) curIdx - 1 else songs.lastIndex
                            onSelectSong(songs[prev])
                        }
                    },
                    enabled = songs.size > 1
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Anterior", tint = NeonCyan)
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = currentSong?.title ?: "Sem música selecionada",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            currentSong?.artist?.takeIf { it.isNotBlank() },
                            "${bpm.toInt()} BPM",
                            "$timeSigNum/$timeSigDen",
                            if (currentSong?.vsTrack != null) "VS OK" else "Sem VS"
                        ).joinToString(" • "),
                        color = NeonCyan,
                        fontSize = 12.sp
                    )
                }

                IconButton(
                    onClick = {
                        if (songs.isNotEmpty()) {
                            val next = if (curIdx in 0 until songs.lastIndex) curIdx + 1 else 0
                            onSelectSong(songs[next])
                        }
                    },
                    enabled = songs.size > 1
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Próxima", tint = NeonCyan)
                }
            }
        }

        // Painel de Transporte Unificado (VS + Click + Beat-Lock)
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // LEDs de tempo do compasso
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (b in 1..timeSigNum) {
                        val active = isClickPlaying && currentBeat == b
                        val ledColor = when {
                            active && b == 1 && accentFirstBeat -> NeonRed
                            active -> NeonCyan
                            else -> SurfaceElevated
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(if (b == 1) 22.dp else 18.dp)
                                .clip(CircleShape)
                                .background(ledColor)
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$b",
                                color = if (active) BgDark else TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Controles de BPM e Compasso
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { onBpmChange(bpm - 1f) },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.size(34.dp)
                        ) { Text("-1", fontSize = 12.sp) }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${bpm.toInt()} BPM",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { onBpmChange(bpm + 1f) },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.size(34.dp)
                        ) { Text("+1", fontSize = 12.sp) }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(4 to 4, 3 to 4, 6 to 8).forEach { (n, d) ->
                            val sel = timeSigNum == n && timeSigDen == d
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onTimeSigChange(n, d) },
                                color = if (sel) NeonCyan.copy(alpha = 0.2f) else SurfaceElevated,
                                border = BorderStroke(1.dp, if (sel) NeonCyan else Color.Transparent)
                            ) {
                                Text(
                                    text = "$n/$d",
                                    color = if (sel) NeonCyan else TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Barra de progresso do VS com Beat-Lock
                if (vsDurationSec > 0f) {
                    Column {
                        Slider(
                            value = vsPositionSec.coerceIn(0f, vsDurationSec),
                            onValueChange = { NativeAudioBridge.seekVs(it) },
                            valueRange = 0f..vsDurationSec,
                            colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonCyan)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(StageStudioExtensions.formatDuration(vsPositionSec), color = TextMuted, fontSize = 11.sp)
                            Text(StageStudioExtensions.formatDuration(vsDurationSec), color = TextMuted, fontSize = 11.sp)
                        }
                    }
                }

                // Botões Play / Stop / Link Click
                val anyPlaying = isVsPlaying || isClickPlaying
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (linkClickToVs) {
                                val next = !anyPlaying
                                if (vsDurationSec > 0f) NativeAudioBridge.setVsPlaying(next)
                                NativeAudioBridge.setMetronomePlaying(next)
                            } else {
                                NativeAudioBridge.setMetronomePlaying(!isClickPlaying)
                            }
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .height(46.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (anyPlaying) NeonAmber else NeonGreen,
                            contentColor = BgDark
                        )
                    ) {
                        Text(
                            text = if (linkClickToVs) {
                                if (anyPlaying) "PAUSAR SHOW" else "PLAY VS + CLICK"
                            } else {
                                if (isClickPlaying) "PARAR CLICK" else "PLAY CLICK"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }

                    if (!linkClickToVs && vsDurationSec > 0f) {
                        Button(
                            onClick = { NativeAudioBridge.setVsPlaying(!isVsPlaying) },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isVsPlaying) NeonRed else NeonCyan,
                                contentColor = BgDark
                            )
                        ) {
                            Text(
                                text = if (isVsPlaying) "PAUSE VS" else "PLAY VS",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            NativeAudioBridge.setVsPlaying(false)
                            NativeAudioBridge.setMetronomePlaying(false)
                            NativeAudioBridge.seekVs(0f)
                        },
                        modifier = Modifier.height(46.dp),
                        border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.6f))
                    ) {
                        Text("STOP", color = NeonRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                // Chave Link Click + Velocidade (0.85x..1.0x)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = linkClickToVs,
                            onCheckedChange = onToggleLinkClick,
                            colors = SwitchDefaults.colors(checkedThumbColor = NeonCyan)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Link Click", color = TextPrimary, fontSize = 12.sp)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0.85f, 0.90f, 0.95f, 1.00f).forEach { rate ->
                            val sel = abs(vsPlaybackRate - rate) < 0.01f
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onPlaybackRateChange(rate) },
                                color = if (sel) NeonGreen.copy(alpha = 0.2f) else SurfaceElevated
                            ) {
                                Text(
                                    text = "${(rate * 100).toInt()}%",
                                    color = if (sel) NeonGreen else TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Painel de Letra / Karaokê Interativo
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Letra & Teleprompter", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row {
                        IconButton(onClick = { showLyricSearch = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Search, contentDescription = "Buscar Letra", tint = NeonCyan)
                        }
                        IconButton(onClick = { showLyricEditor = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar Letra", tint = TextMuted)
                        }
                    }
                }

                val synced = currentSong?.syncedLyrics.orEmpty()
                if (synced.isNotEmpty()) {
                    val activeIdx = synced.indexOfLast { it.timeSec <= vsPositionSec }
                    synced.forEachIndexed { idx, line ->
                        val isCurrent = idx == activeIdx
                        Text(
                            text = line.text,
                            color = if (isCurrent) NeonGreen else TextPrimary.copy(alpha = 0.78f),
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            fontSize = if (isCurrent) 17.sp else 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isCurrent) NeonGreen.copy(alpha = 0.1f) else Color.Transparent)
                                .clickable {
                                    if (vsDurationSec > 0f) {
                                        NativeAudioBridge.seekVs(line.timeSec)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                } else {
                    val plain = currentSong?.plainLyrics.orEmpty()
                    Text(
                        text = plain.ifBlank { "Toque na lupa para buscar a letra sincronizada ou no lápis para colar." },
                        color = if (plain.isBlank()) TextMuted else TextPrimary,
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    )
                }
            }
        }
    }

    if (showLyricSearch && currentSong != null) {
        LyricSearchDialog(
            initialTitle = currentSong.title,
            initialArtist = currentSong.artist,
            onSelectCandidate = { cand ->
                onUpdateSong(
                    currentSong.copy(
                        plainLyrics = cand.plainLyrics,
                        syncedLyrics = cand.syncedLines
                    )
                )
                showLyricSearch = false
            },
            onDismiss = { showLyricSearch = false }
        )
    }

    if (showLyricEditor && currentSong != null) {
        var draftText by remember { mutableStateOf(currentSong.plainLyrics) }
        AlertDialog(
            onDismissRequest = { showLyricEditor = false },
            containerColor = SurfaceCard,
            title = { Text("Editar Letra", color = NeonCyan) },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateSong(currentSong.copy(plainLyrics = draftText))
                    showLyricEditor = false
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { showLyricEditor = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun MixerTab(
    masterVolume: Float,
    onMasterChange: (Float) -> Unit,
    vsVolume: Float,
    onVsVolumeChange: (Float) -> Unit,
    vsRouting: Int,
    onVsRoutingChange: (Int) -> Unit,
    clickVolume: Float,
    onClickVolumeChange: (Float) -> Unit,
    clickRouting: Int,
    onClickRoutingChange: (Int) -> Unit,
    inputGainDb: Float,
    onInputGainChange: (Float) -> Unit,
    eqLowDb: Float,
    eqMidDb: Float,
    eqHighDb: Float,
    onEqChange: (Float, Float, Float) -> Unit,
    hpfEnabled: Boolean,
    gateEnabled: Boolean,
    compEnabled: Boolean,
    limiterEnabled: Boolean,
    onDynamicsChange: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    compGrDb: Float
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Barramento de Saída (Master + VS + Click + Roteamento L/R)
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SAÍDA DE PALCO & ROTEAMENTO L/R", color = NeonGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)

                VolumeSliderRow("Master Saída", masterVolume, 0f..1.5f, "${(masterVolume * 100).toInt()}%", NeonGreen, onMasterChange)

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                VolumeSliderRow("Volume VS (Playback)", vsVolume, 0f..1.5f, "${(vsVolume * 100).toInt()}%", NeonCyan, onVsVolumeChange)
                RoutingSelectorRow("Canal VS:", vsRouting, onVsRoutingChange)

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                VolumeSliderRow("Volume Click (Metrônomo)", clickVolume, 0f..1.5f, "${(clickVolume * 100).toInt()}%", NeonAmber, onClickVolumeChange)
                RoutingSelectorRow("Canal Click:", clickRouting, onClickRoutingChange)
            }
        }

        // Channel Strip da Entrada (USB Momix / Mic)
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ENTRADA USB / DSP (Channel Strip)", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    if (compEnabled && compGrDb > 0.1f) {
                        Text("GR: -${String.format("%.1f", compGrDb)} dB", color = NeonAmber, fontSize = 11.sp)
                    }
                }

                // Presets rápidos
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        onInputGainChange(0f)
                        onEqChange(0f, 0f, 0f)
                        onDynamicsChange(false, true, false, true)
                    }) { Text("Mesa XR12 (Flat)", fontSize = 11.sp) }

                    OutlinedButton(onClick = {
                        onInputGainChange(4f)
                        onEqChange(2f, -2f, 3f)
                        onDynamicsChange(true, true, true, true)
                    }) { Text("Guitarra / Bateria", fontSize = 11.sp) }
                }

                VolumeSliderRow("Ganho Entrada", inputGainDb, -18f..18f, "${inputGainDb.toInt()} dB", NeonCyan, onInputGainChange)
                VolumeSliderRow("Graves (100 Hz)", eqLowDb, -12f..12f, "${eqLowDb.toInt()} dB", TextPrimary) {
                    onEqChange(it, eqMidDb, eqHighDb)
                }
                VolumeSliderRow("Médios (1 kHz)", eqMidDb, -12f..12f, "${eqMidDb.toInt()} dB", TextPrimary) {
                    onEqChange(eqLowDb, it, eqHighDb)
                }
                VolumeSliderRow("Agudos (8 kHz)", eqHighDb, -12f..12f, "${eqHighDb.toInt()} dB", TextPrimary) {
                    onEqChange(eqLowDb, eqMidDb, it)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ToggleChip("HPF 60Hz", hpfEnabled) { onDynamicsChange(it, gateEnabled, compEnabled, limiterEnabled) }
                    ToggleChip("Gate -50dB", gateEnabled) { onDynamicsChange(hpfEnabled, it, compEnabled, limiterEnabled) }
                    ToggleChip("Comp 3:1", compEnabled) { onDynamicsChange(hpfEnabled, gateEnabled, it, limiterEnabled) }
                    ToggleChip("Limiter", limiterEnabled) { onDynamicsChange(hpfEnabled, gateEnabled, compEnabled, it) }
                }
            }
        }
    }
}

@Composable
private fun SetlistTab(
    songs: List<SongItem>,
    activeSongId: String,
    onSelectSong: (SongItem) -> Unit,
    onUpdateSongs: (List<SongItem>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }
    var importingSongId by remember { mutableStateOf<String?>(null) }
    var isImporting by remember { mutableStateOf(false) }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = importingSongId
        if (uri != null && targetId != null) {
            isImporting = true
            scope.launch {
                when (val res = StageStudioExtensions.importAndConvertVs(context, uri)) {
                    is VsImportResult.Success -> {
                        val updated = songs.map { s ->
                            if (s.id == targetId) {
                                s.vsTrack?.let { StageStudioExtensions.deleteVsCacheFile(it) }
                                s.copy(vsTrack = res.track)
                            } else s
                        }
                        onUpdateSongs(updated)
                        Toast.makeText(context, "VS importado: ${res.track.title}", Toast.LENGTH_SHORT).show()
                    }
                    is VsImportResult.Error -> {
                        Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                    }
                }
                isImporting = false
                importingSongId = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("SETLIST (${songs.size} músicas)", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = BgDark)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Nova Música", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        if (isImporting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = NeonCyan, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Convertendo VS para 48 kHz Estéreo...", color = NeonCyan, fontSize = 12.sp)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(songs, key = { _, item -> item.id }) { index, song ->
                val isSelected = song.id == activeSongId
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSong(song) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) SurfaceElevated else SurfaceCard
                    ),
                    border = if (isSelected) BorderStroke(1.dp, NeonCyan) else null
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${index + 1}. ${song.title}",
                                    color = if (isSelected) NeonCyan else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "${song.artist.ifBlank { "Banda" }} • ${song.bpm.toInt()} BPM • ${song.timeSigNum}/${song.timeSigDen}",
                                    color = TextMuted,
                                    fontSize = 12.sp
                                )
                            }

                            Row {
                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val mutable = songs.toMutableList()
                                            val moved = mutable.removeAt(index)
                                            mutable.add(index - 1, moved)
                                            onUpdateSongs(mutable)
                                        }
                                    },
                                    enabled = index > 0
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir", tint = TextMuted)
                                }
                                IconButton(
                                    onClick = {
                                        if (index < songs.lastIndex) {
                                            val mutable = songs.toMutableList()
                                            val moved = mutable.removeAt(index)
                                            mutable.add(index + 1, moved)
                                            onUpdateSongs(mutable)
                                        }
                                    },
                                    enabled = index < songs.lastIndex
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Descer", tint = TextMuted)
                                }
                                IconButton(onClick = {
                                    song.vsTrack?.let { StageStudioExtensions.deleteVsCacheFile(it) }
                                    onUpdateSongs(songs.filterNot { it.id == song.id })
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = NeonRed)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = song.vsTrack?.let {
                                    "VS: ${it.title} (${StageStudioExtensions.formatDuration(it.durationSec)})"
                                } ?: "Sem arquivo VS vinculado",
                                color = if (song.vsTrack != null) NeonGreen else TextMuted,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            OutlinedButton(
                                onClick = {
                                    importingSongId = song.id
                                    audioPicker.launch(arrayOf("audio/*"))
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text(if (song.vsTrack != null) "Trocar VS" else "Importar VS", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var artist by remember { mutableStateOf("") }
        var bpmText by remember { mutableStateOf("120") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = SurfaceCard,
            title = { Text("Adicionar Música ao Setlist", color = NeonCyan) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Nome da Música") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = artist,
                        onValueChange = { artist = it },
                        label = { Text("Artista / Banda") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = bpmText,
                        onValueChange = { bpmText = it },
                        label = { Text("BPM") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.isNotBlank()) {
                        val parsedBpm = bpmText.toFloatOrNull()?.coerceIn(30f, 300f) ?: 120f
                        val newSong = SongItem(
                            id = UUID.randomUUID().toString(),
                            title = title.trim(),
                            artist = artist.trim(),
                            bpm = parsedBpm,
                            timeSigNum = 4,
                            timeSigDen = 4
                        )
                        onUpdateSongs(songs + newSong)
                        showAddDialog = false
                    }
                }) { Text("Adicionar") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun AfinadorTab(
    inputEnabled: Boolean,
    hwStatus: HardwareRouteStatus,
    detectedPitchHz: Float,
    onEnableInput: () -> Unit
) {
    var modeDrum by remember { mutableStateOf(false) }
    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    val presets = if (modeDrum) StageStudioExtensions.DRUM_TARGETS else StageStudioExtensions.GUITAR_TARGETS
    val activePreset = presets.getOrElse(selectedPresetIdx) { presets.first() }
    val readout = remember(detectedPitchHz) { StageStudioExtensions.analyzePitch(detectedPitchHz) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!inputEnabled) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceElevated),
                border = BorderStroke(1.dp, NeonAmber.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Entrada de Áudio Desligada", color = NeonAmber, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (hwStatus.isUsbConnected) {
                            "Toque abaixo para ativar a entrada USB (${hwStatus.usbName})."
                        } else {
                            "Conecte a Joyo Momix ou habilite o Mic S25 na janela de Hardware."
                        },
                        color = TextMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onEnableInput,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = BgDark)
                    ) {
                        Text("Ativar Entrada Agora", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Modo Guitarra/Baixo vs Bateria
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToggleChip("Cordas (440 Hz)", !modeDrum) {
                modeDrum = false
                selectedPresetIdx = 0
            }
            ToggleChip("Bateria (Hz)", modeDrum) {
                modeDrum = true
                selectedPresetIdx = 0
            }
        }

        // Visor principal de afinação
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val inTune = readout != null && abs(readout.cents) <= 5f
                val noteColor = when {
                    readout == null -> TextMuted
                    inTune -> NeonGreen
                    else -> NeonCyan
                }

                Text(
                    text = if (readout != null) "${readout.noteName}${readout.octave}" else "--",
                    color = noteColor,
                    fontSize = 56.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (detectedPitchHz > 0f) {
                        "${String.format("%.1f", detectedPitchHz)} Hz (${if ((readout?.cents ?: 0f) >= 0f) "+" else ""}${readout?.cents?.toInt() ?: 0} cents)"
                    } else {
                        "Aguardando sinal..."
                    },
                    color = TextMuted,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Barra de desvio de cents (-50 a +50)
                val normCents = (((readout?.cents ?: 0f) + 50f) / 100f).coerceIn(0f, 1f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                ) {
                    drawLine(
                        color = SurfaceElevated,
                        start = Offset(0f, size.height / 2f),
                        end = Offset(size.width, size.height / 2f),
                        strokeWidth = 8f
                    )
                    drawLine(
                        color = NeonGreen,
                        start = Offset(size.width / 2f, 0f),
                        end = Offset(size.width / 2f, size.height),
                        strokeWidth = 4f
                    )
                    drawCircle(
                        color = noteColor,
                        radius = 12f,
                        center = Offset(size.width * normCents, size.height / 2f)
                    )
                }
            }
        }

        // Presets de notas / tambores + Tom de referência
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Referência & Alvo", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEachIndexed { idx, preset ->
                        ToggleChip(preset.label, selectedPresetIdx == idx) {
                            selectedPresetIdx = idx
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${activePreset.noteLabel} • ${activePreset.freqHz} Hz",
                        color = TextPrimary,
                        fontSize = 13.sp
                    )
                    OutlinedButton(
                        onClick = { NativeAudioBridge.playReferenceTone(activePreset.freqHz, 1.5f) }
                    ) {
                        Text("Ouvir Tom", color = NeonGreen, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GravarTab(
    hwStatus: HardwareRouteStatus,
    inputEnabled: Boolean,
    allowManualBuiltInMic: Boolean,
    recIncludeInput: Boolean,
    onToggleRecInput: (Boolean) -> Unit,
    recIncludeVs: Boolean,
    onToggleRecVs: (Boolean) -> Unit,
    recIncludeClick: Boolean,
    onToggleRecClick: (Boolean) -> Unit,
    recStereo: Boolean,
    onToggleRecStereo: (Boolean) -> Unit,
    isRecording: Boolean,
    recElapsedSec: Int,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    recordings: List<File>,
    recPlayer: RecordingTimelinePlayer,
    playingRecPath: String?,
    onPlayingRecPathChange: (String?) -> Unit,
    onRefreshRecordings: () -> Unit,
    onConvertRecToSong: (File, String) -> Unit
) {
    val context = LocalContext.current
    var playerPosMs by remember { mutableIntStateOf(0) }
    var playerDurMs by remember { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(playingRecPath) {
        while (playingRecPath != null) {
            playerPosMs = recPlayer.getCurrentMs()
            playerDurMs = recPlayer.getDurationMs()
            delay(150L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Matriz de Fontes de Gravação (Individual ou Conjunto)
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("MATRIZ DE GRAVAÇÃO WAV (48 kHz)", color = NeonRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(
                        text = StageStudioExtensions.formatDuration(recElapsedSec.toFloat()),
                        color = if (isRecording) NeonRed else TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Text(
                    text = "Escolha o que será gravado (em conjunto ou individual):",
                    color = TextMuted,
                    fontSize = 11.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val inLabel = when {
                        hwStatus.usbInputDeviceId > 0 -> "Entrada USB"
                        allowManualBuiltInMic -> "Mic S25"
                        else -> "Entrada (OFF)"
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ToggleChip(inLabel, recIncludeInput && !isRecording || (isRecording && recIncludeInput)) {
                            if (!isRecording) onToggleRecInput(!recIncludeInput)
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ToggleChip("+ VS", recIncludeVs) {
                            if (!isRecording) onToggleRecVs(!recIncludeVs)
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ToggleChip("+ Click", recIncludeClick) {
                            if (!isRecording) onToggleRecClick(!recIncludeClick)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ToggleChip("Estéreo", recStereo) { if (!isRecording) onToggleRecStereo(true) }
                        ToggleChip("Mono", !recStereo) { if (!isRecording) onToggleRecStereo(false) }
                    }

                    Button(
                        onClick = { if (isRecording) onStopRecording() else onStartRecording() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) NeonAmber else NeonRed,
                            contentColor = BgDark
                        )
                    ) {
                        Text(
                            text = if (isRecording) "PARAR REC" else "GRAVAR WAV",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // Lista de gravações salvas
        Text("Gravações Salvas (${recordings.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(recordings, key = { it.absolutePath }) { file ->
                val isPlayingThis = playingRecPath == file.absolutePath
                val sizeMb = String.format("%.2f MB", file.length() / (1024.0 * 1024.0))

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isPlayingThis) SurfaceElevated else SurfaceCard
                    ),
                    border = if (isPlayingThis) BorderStroke(1.dp, NeonGreen) else null
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.nameWithoutExtension,
                                    color = NeonGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("WAV • $sizeMb", color = TextMuted, fontSize = 11.sp)
                            }

                            Row {
                                IconButton(onClick = {
                                    if (isPlayingThis) {
                                        recPlayer.stop()
                                        onPlayingRecPathChange(null)
                                    } else {
                                        onPlayingRecPathChange(file.absolutePath)
                                        recPlayer.playFile(file) {
                                            onPlayingRecPathChange(null)
                                        }
                                    }
                                }) {
                                    Icon(
                                        imageVector = if (isPlayingThis) Icons.Default.Close else Icons.Default.PlayArrow,
                                        contentDescription = "Ouvir",
                                        tint = NeonGreen
                                    )
                                }
                                IconButton(onClick = { renameTarget = file }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Renomear", tint = NeonCyan)
                                }
                                IconButton(onClick = {
                                    try {
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "audio/wav"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(send, "Compartilhar Gravação"))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Arquivo salvo em: ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                    }
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = NeonCyan)
                                }
                                IconButton(onClick = {
                                    if (isPlayingThis) {
                                        recPlayer.stop()
                                        onPlayingRecPathChange(null)
                                    }
                                    file.delete()
                                    onRefreshRecordings()
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = NeonRed)
                                }
                            }
                        }

                        if (isPlayingThis && playerDurMs > 0) {
                            Slider(
                                value = playerPosMs.coerceIn(0, playerDurMs).toFloat(),
                                onValueChange = { recPlayer.seekToMs(it.toInt()) },
                                valueRange = 0f..playerDurMs.toFloat(),
                                colors = SliderDefaults.colors(thumbColor = NeonGreen, activeTrackColor = NeonGreen)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(StageStudioExtensions.formatDurationMs(playerPosMs), color = TextMuted, fontSize = 10.sp)
                                Text(StageStudioExtensions.formatDurationMs(playerDurMs), color = TextMuted, fontSize = 10.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { onConvertRecToSong(file, file.nameWithoutExtension) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("Usar como VS no Palco", color = NeonCyan, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var newName by remember { mutableStateOf(target.nameWithoutExtension) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = SurfaceCard,
            title = { Text("Renomear Gravação", color = NeonCyan) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = newName.trim().replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
                    if (clean.isNotBlank()) {
                        val dest = File(target.parentFile, "$clean.wav")
                        if (target.renameTo(dest)) {
                            onRefreshRecordings()
                        }
                    }
                    renameTarget = null
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun VolumeSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    accent: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextPrimary, fontSize = 12.sp)
            Text(valueLabel, color = accent, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
    }
}

@Composable
private fun RoutingSelectorRow(
    title: String,
    currentMode: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = TextMuted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                NativeAudioBridge.ROUTE_LR to "L+R",
                NativeAudioBridge.ROUTE_L to "L",
                NativeAudioBridge.ROUTE_R to "R",
                NativeAudioBridge.ROUTE_MUTE to "Mudo"
            ).forEach { (mode, label) ->
                ToggleChip(label, currentMode == mode) { onSelect(mode) }
            }
        }
    }
}

@Composable
private fun ToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() },
        color = if (selected) NeonCyan.copy(alpha = 0.2f) else SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) NeonCyan else Color.White.copy(alpha = 0.1f))
    ) {
        Text(
            text = label,
            color = if (selected) NeonCyan else TextMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun LyricSearchDialog(
    initialTitle: String,
    initialArtist: String,
    onSelectCandidate: (LyricSearchCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var queryTitle by remember { mutableStateOf(initialTitle) }
    var queryArtist by remember { mutableStateOf(initialArtist) }
    var loading by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<LyricSearchCandidate>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Buscar Letra Online (LRCLIB)", color = NeonCyan) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = queryTitle,
                    onValueChange = { queryTitle = it },
                    label = { Text("Música") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = queryArtist,
                    onValueChange = { queryArtist = it },
                    label = { Text("Artista") },
                    singleLine = true
                )
                Button(
                    onClick = {
                        loading = true
                        scope.launch {
                            results = StageStudioExtensions.searchLyricsOnline(queryTitle, queryArtist)
                            loading = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (loading) "Buscando..." else "Pesquisar")
                }

                LazyColumn(modifier = Modifier.height(180.dp)) {
                    items(results) { cand ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable { onSelectCandidate(cand) },
                            color = SurfaceElevated,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(cand.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(
                                    text = "${cand.artist} • ${if (cand.hasSynced) "Sincronizada" else "Texto"}",
                                    color = if (cand.hasSynced) NeonGreen else TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )
}

@Composable
private fun BandProfilesDialog(
    profiles: List<BandProfile>,
    activeProfileId: String,
    onSelectProfile: (String) -> Unit,
    onSaveProfile: (BandProfile, Boolean) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
    var bandName by remember(current?.id) { mutableStateOf(current?.bandName ?: "") }
    var musicianName by remember(current?.id) { mutableStateOf(current?.musicianName ?: "Leandro Rodrigues") }
    var avatarBase64 by remember(current?.id) { mutableStateOf(current?.avatarBase64) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val b64 = StageStudioExtensions.encodeAvatarToBase64(context, uri)
                if (b64 != null) avatarBase64 = b64
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Perfis de Banda", color = NeonCyan, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { p ->
                    val sel = p.id == activeProfileId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectProfile(p.id) },
                        color = if (sel) NeonCyan.copy(alpha = 0.16f) else SurfaceElevated,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.bandName, color = if (sel) NeonCyan else TextPrimary, fontWeight = FontWeight.Bold)
                            if (sel) Icon(Icons.Default.Check, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                OutlinedTextField(
                    value = bandName,
                    onValueChange = { bandName = it },
                    label = { Text("Nome da Banda") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = musicianName,
                    onValueChange = { musicianName = it },
                    label = { Text("Músico / Função") },
                    singleLine = true
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }) {
                        Text("Foto da Banda", fontSize = 11.sp)
                    }
                    if (profiles.size > 1 && current != null) {
                        OutlinedButton(onClick = { onDeleteProfile(current.id) }) {
                            Text("Excluir", color = NeonRed, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    if (bandName.isNotBlank()) {
                        onSaveProfile(
                            BandProfile(
                                id = UUID.randomUUID().toString(),
                                bandName = bandName.trim(),
                                musicianName = musicianName.trim(),
                                avatarBase64 = avatarBase64
                            ),
                            true
                        )
                    }
                }) { Text("Criar Nova") }

                Button(onClick = {
                    if (current != null && bandName.isNotBlank()) {
                        onSaveProfile(
                            current.copy(
                                bandName = bandName.trim(),
                                musicianName = musicianName.trim(),
                                avatarBase64 = avatarBase64
                            ),
                            false
                        )
                        onDismiss()
                    }
                }) { Text("Salvar") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )
}
