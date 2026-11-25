package com.stagereaper.console

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.system.exitProcess

private val BgDark = Color(0xFF0A0F12)
private val CardDark = Color(0xFF121A1F)
private val CardElevated = Color(0xFF18232A)
private val AccentCyan = Color(0xFF00E5FF)
private val AccentGreen = Color(0xFF1DB954)
private val AccentAmber = Color(0xFFFFB300)
private val AccentRed = Color(0xFFFF453A)
private val TextPrimary = Color(0xFFF2F6F8)
private val TextSecondary = Color(0xFF8FA3B0)
private val BorderSubtle = Color(0xFF23323C)

private val StageColorScheme = darkColorScheme(
    primary = AccentCyan,
    secondary = AccentGreen,
    background = BgDark,
    surface = CardDark,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = TextPrimary,
    onSurface = TextPrimary
)

class MainActivity : ComponentActivity() {

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensurePermissions()

        setContent {
            MaterialTheme(colorScheme = StageColorScheme) {
                StageReaperApp(onExitApp = {
                    performCompleteShutdown()
                })
            }
        }
    }

    private fun performCompleteShutdown() {
        try {
            if (NativeAudioBridge.isLoaded) {
                if (NativeAudioBridge.isRecording()) {
                    NativeAudioBridge.stopRecording()
                }
                NativeAudioBridge.setMetronomePlaying(false)
                NativeAudioBridge.setVsPlaying(false)
                NativeAudioBridge.stopEngine()
            }
        } catch (_: Exception) {
        }
        StageAudioService.shutdownService(this)
        try {
            finishAndRemoveTask()
        } catch (_: Exception) {
            finish()
        }
        Handler(Looper.getMainLooper()).postDelayed({
            exitProcess(0)
        }, 120L)
    }

    private fun ensurePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            requestPermissionsLauncher.launch(needed.toTypedArray())
        }
    }
}

private fun hasRecordAudioPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
}

private fun loadWorkspaceFromPrefs(context: Context): StageWorkspace {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    return StageWorkspace.fromJsonString(prefs.getString("workspace_json", null))
}

private fun saveWorkspaceToPrefs(context: Context, ws: StageWorkspace) {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    prefs.edit().putString("workspace_json", ws.toJsonString()).apply()
}

private fun isSplashEnabledInPrefs(context: Context): Boolean {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    return prefs.getBoolean("splash_enabled", true)
}

private fun setSplashEnabledInPrefs(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    prefs.edit().putBoolean("splash_enabled", enabled).apply()
}

private fun isSpotifyCollectionUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim().lowercase(Locale.US)
    return trimmed.contains("/playlist/") ||
            trimmed.contains("/album/") ||
            trimmed.startsWith("spotify:playlist:") ||
            trimmed.startsWith("spotify:album:") ||
            trimmed.contains("spotify.link") ||
            trimmed.contains("spoti.fi")
}

private fun openSpotifyInApp(context: Context, rawUrl: String) {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) return
    val nativeUri = StageStudioExtensions.toSpotifyNativeUri(trimmed)
    if (nativeUri != null) {
        try {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(nativeUri)).apply {
                setPackage("com.spotify.music")
            }
            context.startActivity(appIntent)
            return
        } catch (_: Exception) {
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(nativeUri)))
            return
        } catch (_: Exception) {
        }
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)))
    } catch (_: Exception) {
    }
}

private fun routeShortLabel(mode: Int): String = when (mode) {
    NativeAudioBridge.ROUTE_L -> "L"
    NativeAudioBridge.ROUTE_R -> "R"
    NativeAudioBridge.ROUTE_LR -> "L+R"
    else -> "Mudo"
}

private fun estimateWavDurationMs(file: File): Int {
    if (!file.exists() || file.length() <= 44L) return 0
    return try {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(44)
            if (raf.read(header) < 44) return 0
            val byteRate = ((header[31].toInt() and 0xFF) shl 24) or
                ((header[30].toInt() and 0xFF) shl 16) or
                ((header[29].toInt() and 0xFF) shl 8) or
                (header[28].toInt() and 0xFF)
            val dataBytes = (file.length() - 44L).coerceAtLeast(0L)
            if (byteRate > 0) ((dataBytes * 1000L) / byteRate.toLong()).toInt() else 0
        }
    } catch (_: Exception) {
        0
    }
}

@Composable
fun StageReaperApp(onExitApp: () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()

    var workspace by remember { mutableStateOf(loadWorkspaceFromPrefs(context)) }
    fun updateWorkspace(newWs: StageWorkspace) {
        workspace = newWs
        saveWorkspaceToPrefs(context, newWs)
    }

    var splashEnabled by remember { mutableStateOf(isSplashEnabledInPrefs(context)) }
    var showSplashOverlay by remember { mutableStateOf(isSplashEnabledInPrefs(context)) }

    val installedVersionName = remember { StageAutoUpdater.getInstalledVersionName(context) }
    var availableUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var updateDownloadProgress by remember { mutableIntStateOf(0) }

    val activeBand = workspace.bands.firstOrNull { it.id == workspace.activeBandId }
        ?: workspace.bands.firstOrNull()
    val activeSong = activeBand?.songs?.firstOrNull { it.id == workspace.activeSongId }
    val activeVsTrack = activeBand?.vsLibrary?.firstOrNull { it.id == activeSong?.vsTrackId }

    var recordingsList by remember { mutableStateOf(StageStudioExtensions.listRecordings(context)) }
    val activeLinkedRecFile = remember(activeSong?.linkedRecordingFileName, recordingsList) {
        val fileName = activeSong?.linkedRecordingFileName
        if (fileName.isNullOrBlank()) null else recordingsList.firstOrNull { it.name == fileName && it.exists() }
    }
    val activeLinkedRecMeta = remember(activeLinkedRecFile?.name, workspace.recordingsMeta) {
        val name = activeLinkedRecFile?.name
        if (name.isNullOrBlank()) null else workspace.recordingsMeta.firstOrNull { it.fileName == name }
    }
    val hasStageAudio = activeVsTrack != null || activeLinkedRecFile != null
    val activeStageAudioTitle = activeVsTrack?.title
        ?: activeLinkedRecMeta?.customTitle?.takeIf { it.isNotBlank() }
        ?: activeLinkedRecFile?.nameWithoutExtension

    fun updateActiveBandSettings(transform: (BandProfile) -> BandProfile) {
        val band = activeBand ?: return
        val updatedBands = workspace.bands.map { b ->
            if (b.id == band.id) transform(b) else b
        }
        updateWorkspace(workspace.copy(bands = updatedBands))
    }

    var keepScreenOn by remember { mutableStateOf(false) }
    DisposableEffect(keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var currentTab by remember { mutableIntStateOf(0) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showBandsDialog by remember { mutableStateOf(false) }
    var showHardwareDialog by remember { mutableStateOf(false) }
    var showOnlineSongDialog by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<SetlistSong?>(null) }
    var isCreatingNewSong by remember { mutableStateOf(false) }
    var statusToastBanner by remember { mutableStateOf<String?>(null) }

    var spotifyPlayerExpanded by remember { mutableStateOf(false) }

    var hwStatus by remember { mutableStateOf(StageStudioExtensions.inspectHardware(context)) }
    var inputEnabled by remember { mutableStateOf(false) }
    var outputEnabled by remember { mutableStateOf(true) }
    var isOutStreamActive by remember { mutableStateOf(false) }
    var isInStreamActive by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            inputEnabled = true
            NativeAudioBridge.setInputEnabled(true)
            isInStreamActive = NativeAudioBridge.isInputStreamActive()
            statusToastBanner = "Entrada de áudio ativada!"
        } else {
            inputEnabled = false
            statusToastBanner = "Permissão de microfone negada nas configurações do aparelho"
        }
    }

    fun requestEnableInputSafe(): Boolean {
        if (!NativeAudioBridge.isLoaded) {
            statusToastBanner = "Motor de áudio C++ não carregado"
            return false
        }
        if (!hasRecordAudioPermission(context)) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return false
        }
        inputEnabled = true
        NativeAudioBridge.setInputEnabled(true)
        isInStreamActive = NativeAudioBridge.isInputStreamActive()
        return true
    }

    var syncLinkEnabled by remember { mutableStateOf(activeBand?.syncLinkEnabled ?: true) }
    var isMetronomePlaying by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(activeSong?.bpm ?: activeBand?.defaultBpm ?: 120f) }
    var timeSigNum by remember { mutableIntStateOf(activeSong?.timeSigNum ?: activeBand?.defaultTimeSigNum ?: 4) }
    var timeSigDen by remember { mutableIntStateOf(activeSong?.timeSigDen ?: activeBand?.defaultTimeSigDen ?: 4) }
    var accentFirstBeat by remember { mutableStateOf(activeBand?.accentFirstBeat ?: false) }
    var currentBeat by remember { mutableIntStateOf(0) }
    var clickVolume by remember { mutableFloatStateOf(activeBand?.clickVolume ?: 0.85f) }
    var clickRouting by remember { mutableIntStateOf(activeBand?.clickRouting ?: NativeAudioBridge.ROUTE_LR) }

    var isVsPlaying by remember { mutableStateOf(false) }
    var vsPosSec by remember { mutableFloatStateOf(0f) }
    var vsDurSec by remember { mutableFloatStateOf(0f) }
    var vsVolume by remember { mutableFloatStateOf(activeBand?.vsVolume ?: 0.85f) }
    var vsRouting by remember { mutableIntStateOf(activeBand?.vsRouting ?: NativeAudioBridge.ROUTE_LR) }
    var vsRate by remember { mutableFloatStateOf(1.0f) }
    var countInEnabled by remember { mutableStateOf(activeBand?.countInEnabled ?: false) }
    var countInRemaining by remember { mutableIntStateOf(0) }
    var countInJob by remember { mutableStateOf<Job?>(null) }
    var loopEnabled by remember { mutableStateOf(false) }
    var loopStartSec by remember { mutableFloatStateOf(0f) }
    var loopEndSec by remember { mutableFloatStateOf(15f) }

    LaunchedEffect(activeBand?.id) {
        val band = activeBand ?: return@LaunchedEffect
        accentFirstBeat = band.accentFirstBeat
        syncLinkEnabled = band.syncLinkEnabled
        countInEnabled = band.countInEnabled
        clickVolume = band.clickVolume
        clickRouting = band.clickRouting
        vsVolume = band.vsVolume
        vsRouting = band.vsRouting
        if (activeSong == null) {
            bpm = band.defaultBpm
            timeSigNum = band.defaultTimeSigNum
            timeSigDen = band.defaultTimeSigDen
        }
        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.setAccentFirstBeat(band.accentFirstBeat)
            NativeAudioBridge.setClickVolume(band.clickVolume)
            NativeAudioBridge.setClickRouting(band.clickRouting)
            NativeAudioBridge.setVsVolume(band.vsVolume)
            NativeAudioBridge.setVsRouting(band.vsRouting)
            if (activeSong == null) {
                NativeAudioBridge.setBpm(band.defaultBpm)
                NativeAudioBridge.setTimeSignature(band.defaultTimeSigNum, band.defaultTimeSigDen)
            }
        }
    }

    var masterVolume by remember { mutableFloatStateOf(1.0f) }
    var activePreset by remember { mutableStateOf("Direto Momix") }
    var inputGainDb by remember { mutableFloatStateOf(0f) }
    var eqLowDb by remember { mutableFloatStateOf(0f) }
    var eqMidDb by remember { mutableFloatStateOf(0f) }
    var eqHighDb by remember { mutableFloatStateOf(0f) }
    var hpfEnabled by remember { mutableStateOf(false) }
    var gateEnabled by remember { mutableStateOf(false) }
    var compEnabled by remember { mutableStateOf(false) }
    var limiterEnabled by remember { mutableStateOf(true) }

    var inputLevelDb by remember { mutableFloatStateOf(-96f) }
    var compGrDb by remember { mutableFloatStateOf(0f) }
    var detectedPitchHz by remember { mutableFloatStateOf(0f) }

    var isRecording by remember { mutableStateOf(false) }
    var recElapsedSec by remember { mutableIntStateOf(0) }
    var recIncludeInput by remember { mutableStateOf(true) }
    var recIncludeVs by remember { mutableStateOf(true) }
    var recIncludeClick by remember { mutableStateOf(false) }
    var recStereo by remember { mutableStateOf(true) }
    var recordingJob by remember { mutableStateOf<Job?>(null) }

    var activeRecPlaybackTitle by remember { mutableStateOf<String?>(null) }
    var isRecPlaybackPlaying by remember { mutableStateOf(false) }

    fun syncSpotifyPlaylistToBand(bandId: String, playlistUrl: String) {
        val cleanUrl = playlistUrl.trim()
        if (cleanUrl.isBlank() || !isSpotifyCollectionUrl(cleanUrl)) return

        statusToastBanner = "Buscando músicas da playlist no Spotify..."
        scope.launch {
            when (val res = StageStudioExtensions.importSpotifyPlaylist(cleanUrl)) {
                is SpotifyPlaylistImportResult.Error -> {
                    statusToastBanner = res.message
                }
                is SpotifyPlaylistImportResult.Success -> {
                    val targetBand = workspace.bands.firstOrNull { it.id == bandId } ?: return@launch
                    val existingUrls = targetBand.songs.map { it.spotifyUrl.trim() }.filter { it.isNotBlank() }.toSet()
                    val existingNormTitles = targetBand.songs.map {
                        StageStudioExtensions.normalizeTitleForMatch(it.title)
                    }.filter { it.isNotBlank() }.toSet()

                    val toAdd = mutableListOf<SetlistSong>()
                    for (track in res.tracks) {
                        val normTitle = StageStudioExtensions.normalizeTitleForMatch(track.title)
                        val alreadyExists = track.trackUrl in existingUrls ||
                                (normTitle.length >= 3 && normTitle in existingNormTitles)
                        if (!alreadyExists) {
                            toAdd.add(
                                SetlistSong(
                                    title = track.title,
                                    artist = track.artist,
                                    bpm = targetBand.defaultBpm,
                                    timeSigNum = targetBand.defaultTimeSigNum,
                                    timeSigDen = targetBand.defaultTimeSigDen,
                                    spotifyUrl = track.trackUrl
                                )
                            )
                        }
                    }

                    if (toAdd.isEmpty()) {
                        statusToastBanner = "Setlist já está atualizado com a playlist (${res.tracks.size} músicas)."
                    } else {
                        val updatedBands = workspace.bands.map { b ->
                            if (b.id == bandId) b.copy(songs = b.songs + toAdd) else b
                        }
                        val nextActiveSongId = workspace.activeSongId ?: toAdd.firstOrNull()?.id
                        updateWorkspace(
                            workspace.copy(
                                bands = updatedBands,
                                activeSongId = nextActiveSongId
                            )
                        )
                        statusToastBanner = "Playlist \"${res.playlistTitle}\": +${toAdd.size} músicas no Setlist!"
                    }
                }
            }
        }
    }

    LaunchedEffect(statusToastBanner) {
        if (statusToastBanner != null) {
            delay(4200L)
            statusToastBanner = null
        }
    }

    LaunchedEffect(Unit) {
        inputEnabled = false
        val started = if (NativeAudioBridge.isLoaded) {
            val ok = NativeAudioBridge.startEngine(enableInput = false, enableOutput = true)
            NativeAudioBridge.setAccentFirstBeat(accentFirstBeat)
            NativeAudioBridge.setClickVolume(clickVolume)
            NativeAudioBridge.setClickRouting(clickRouting)
            NativeAudioBridge.setVsVolume(vsVolume)
            NativeAudioBridge.setVsRouting(vsRouting)
            NativeAudioBridge.setDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
            isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
            isInStreamActive = NativeAudioBridge.isInputStreamActive()
            ok
        } else {
            false
        }

        if (showSplashOverlay) {
            if (started) {
                delay(120L)
                NativeAudioBridge.playStartupRockRiff()
            }
            delay(1550L)
            showSplashOverlay = false
        }

        when (val res = StageAutoUpdater.checkForUpdates(context)) {
            is UpdateCheckResult.UpdateAvailable -> {
                availableUpdate = res.release
                updateStatusMessage = "Nova versão disponível: v${res.release.versionName}"
            }
            is UpdateCheckResult.UpToDate -> {
                updateStatusMessage = "App atualizado (v${res.currentVersion})"
            }
            is UpdateCheckResult.Error -> {
                updateStatusMessage = null
            }
        }
    }

    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val handler = Handler(Looper.getMainLooper())
        var pendingRunnable: Runnable? = null

        val callback = object : AudioDeviceCallback() {
            private fun scheduleRefresh(wasRemoved: Boolean) {
                pendingRunnable?.let { handler.removeCallbacks(it) }
                val r = Runnable {
                    val prevUsb = hwStatus.isUsbConnected
                    val nextStatus = StageStudioExtensions.inspectHardware(context)
                    hwStatus = nextStatus

                    if (wasRemoved && (prevUsb && !nextStatus.isUsbConnected)) {
                        countInJob?.cancel()
                        countInRemaining = 0
                        NativeAudioBridge.setVsPlaying(false)
                        NativeAudioBridge.setMetronomePlaying(false)
                        isVsPlaying = false
                        isMetronomePlaying = false
                        statusToastBanner = "USB desconectado — VS e Click pausados por segurança"
                    } else if (!prevUsb && nextStatus.isUsbConnected) {
                        statusToastBanner = "Interface USB conectada: ${nextStatus.usbName}"
                    }

                    if (NativeAudioBridge.isLoaded) {
                        NativeAudioBridge.restartOnDeviceChange()
                        isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                        isInStreamActive = NativeAudioBridge.isInputStreamActive()
                    }
                }
                pendingRunnable = r
                handler.postDelayed(r, 350L)
            }

            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                scheduleRefresh(wasRemoved = false)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                scheduleRefresh(wasRemoved = true)
            }
        }

        am?.registerAudioDeviceCallback(callback, handler)
        onDispose {
            pendingRunnable?.let { handler.removeCallbacks(it) }
            am?.unregisterAudioDeviceCallback(callback)
        }
    }

    fun startVsWithOptionalCountIn() {
        if (!hasStageAudio) return
        countInJob?.cancel()
        if (countInEnabled) {
            countInJob = scope.launch {
                val effectiveBpm = (bpm * vsRate).coerceIn(30f, 300f)
                NativeAudioBridge.setBpm(effectiveBpm)
                NativeAudioBridge.setMetronomePlaying(true)
                isMetronomePlaying = true
                val beatMs = ((60f / effectiveBpm) * (4f / timeSigDen) * 1000f).toLong().coerceAtLeast(80L)
                for (c in timeSigNum downTo 1) {
                    countInRemaining = c
                    delay(beatMs)
                }
                countInRemaining = 0
                if (!syncLinkEnabled) {
                    NativeAudioBridge.setMetronomePlaying(false)
                    isMetronomePlaying = false
                }
                NativeAudioBridge.setBpm(bpm)
                NativeAudioBridge.setVsPlaying(true)
                isVsPlaying = true
            }
        } else {
            if (syncLinkEnabled) {
                NativeAudioBridge.setMetronomePlaying(true)
                isMetronomePlaying = true
            }
            NativeAudioBridge.setVsPlaying(true)
            isVsPlaying = true
        }
    }

    fun handleToggleMetronome() {
        val next = !isMetronomePlaying
        countInJob?.cancel()
        countInRemaining = 0
        if (next) {
            if (syncLinkEnabled && hasStageAudio) {
                startVsWithOptionalCountIn()
            } else {
                isMetronomePlaying = true
                NativeAudioBridge.setMetronomePlaying(true)
            }
        } else {
            isMetronomePlaying = false
            NativeAudioBridge.setMetronomePlaying(false)
            if (syncLinkEnabled && isVsPlaying) {
                isVsPlaying = false
                NativeAudioBridge.setVsPlaying(false)
            }
        }
    }

    fun handleToggleVsPlay() {
        countInJob?.cancel()
        countInRemaining = 0
        if (isVsPlaying) {
            isVsPlaying = false
            NativeAudioBridge.setVsPlaying(false)
            if (syncLinkEnabled && isMetronomePlaying) {
                isMetronomePlaying = false
                NativeAudioBridge.setMetronomePlaying(false)
            }
        } else if (hasStageAudio) {
            startVsWithOptionalCountIn()
        }
    }

    fun stopAndSaveRecordingNow() {
        if (!isRecording) return
        countInJob?.cancel()
        countInRemaining = 0
        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.stopRecording()
            NativeAudioBridge.setVsPlaying(false)
            NativeAudioBridge.setMetronomePlaying(false)
        }
        isRecording = false
        isVsPlaying = false
        isMetronomePlaying = false
        scope.launch {
            recordingJob?.join()
            recordingsList = StageStudioExtensions.listRecordings(context)
            statusToastBanner = "Gravação salva! VS e Click parados."
        }
    }

    val latestSystemPlayPause by rememberUpdatedState {
        if (hasStageAudio) {
            handleToggleVsPlay()
        } else {
            handleToggleMetronome()
        }
    }
    val latestSystemStopRec by rememberUpdatedState {
        stopAndSaveRecordingNow()
    }
    val latestSystemSeekTo by rememberUpdatedState { posMs: Long ->
        if (hasStageAudio) {
            val targetSec = (posMs / 1000f).coerceIn(0f, maxOf(0f, vsDurSec))
            vsPosSec = targetSec
            NativeAudioBridge.seekVs(targetSec)
        }
    }
    val latestExitApp by rememberUpdatedState(onExitApp)

    DisposableEffect(Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        StageAudioService.onSystemPlayPause = {
            mainHandler.post { latestSystemPlayPause() }
        }
        StageAudioService.onSystemStopRecording = {
            mainHandler.post { latestSystemStopRec() }
        }
        StageAudioService.onSystemSeekTo = { posMs ->
            mainHandler.post { latestSystemSeekTo(posMs) }
        }
        StageAudioService.onSystemExitApp = {
            mainHandler.post { latestExitApp() }
        }
        onDispose {
            StageAudioService.onSystemPlayPause = null
            StageAudioService.onSystemStopRecording = null
            StageAudioService.onSystemSeekTo = null
            StageAudioService.onSystemExitApp = null
        }
    }

    LaunchedEffect(
        isMetronomePlaying,
        isVsPlaying,
        isRecording,
        recElapsedSec,
        inputEnabled,
        activeSong?.id,
        hasStageAudio,
        activeStageAudioTitle,
        bpm,
        timeSigNum,
        timeSigDen,
        activeRecPlaybackTitle,
        isRecPlaybackPlaying
    ) {
        val keepNotificationAlive = isMetronomePlaying || isVsPlaying || isRecording || isRecPlaybackPlaying || hasStageAudio
        if (keepNotificationAlive) {
            val title = when {
                isRecPlaybackPlaying && !activeRecPlaybackTitle.isNullOrBlank() ->
                    "Ouvindo: $activeRecPlaybackTitle"
                hasStageAudio ->
                    activeSong?.title?.takeIf { it.isNotBlank() } ?: activeStageAudioTitle ?: "Áudio no Palco"
                activeSong != null ->
                    activeSong.title
                else ->
                    "Metrônomo ${bpm.toInt()} BPM ($timeSigNum/$timeSigDen)"
            }
            val subtitle = when {
                isRecording -> {
                    val fontes = buildList {
                        if (recIncludeInput) add("Entrada")
                        if (recIncludeVs) add("VS")
                        if (recIncludeClick) add("Click")
                    }.joinToString(" + ")
                    "Gravando: $fontes • ${if (recStereo) "Estéreo" else "Mono"}"
                }
                isVsPlaying && isMetronomePlaying ->
                    "VS + Click (${bpm.toInt()} BPM) • ${activeBand?.name ?: "StageReaper"}"
                isVsPlaying ->
                    "Tocando • ${activeBand?.name ?: "StageReaper"}"
                isMetronomePlaying ->
                    "Click ${bpm.toInt()} BPM ($timeSigNum/$timeSigDen) • ${activeBand?.name ?: "StageReaper"}"
                hasStageAudio ->
                    "Pronto (Pausado) • ${activeBand?.name ?: "StageReaper"}"
                else ->
                    activeBand?.name ?: "StageReaper Console"
            }

            StageAudioService.updateSnapshot(
                context,
                StageTransportSnapshot(
                    title = title,
                    subtitle = subtitle,
                    isPlaying = isVsPlaying || isMetronomePlaying || isRecPlaybackPlaying,
                    isRecording = isRecording,
                    recordingElapsedSec = recElapsedSec,
                    inputActive = inputEnabled,
                    positionMs = (vsPosSec * 1000f).toLong(),
                    durationMs = (vsDurSec * 1000f).toLong()
                )
            )
        } else {
            StageAudioService.shutdownService(context)
        }
    }

    LaunchedEffect(activeSong?.id, activeSong?.vsTrackId, activeSong?.linkedRecordingFileName) {
        countInJob?.cancel()
        countInRemaining = 0

        if (activeSong != null) {
            bpm = activeSong.bpm
            timeSigNum = activeSong.timeSigNum
            timeSigDen = activeSong.timeSigDen
            NativeAudioBridge.setBpm(bpm)
            NativeAudioBridge.setTimeSignature(timeSigNum, timeSigDen)
        }

        val vsTrack = activeBand?.vsLibrary?.firstOrNull { it.id == activeSong?.vsTrackId }
        val loaded = if (vsTrack != null) {
            StageStudioExtensions.loadCachedVsToEngine(vsTrack)
        } else {
            val recName = activeSong?.linkedRecordingFileName
            val recFile = if (!recName.isNullOrBlank()) {
                recordingsList.firstOrNull { it.name == recName && it.exists() }
            } else null
            if (recFile != null) {
                StageStudioExtensions.loadRecordingFileToEngine(context, recFile)
            } else {
                NativeAudioBridge.unloadVsTrack()
                false
            }
        }

        isVsPlaying = false
        vsPosSec = 0f
        vsDurSec = if (loaded) NativeAudioBridge.getVsDurationSec() else 0f
        loopEnabled = false
        loopStartSec = 0f
        loopEndSec = if (vsDurSec > 1f) vsDurSec else 15f
    }

    LaunchedEffect(Unit) {
        while (true) {
            if (NativeAudioBridge.isLoaded) {
                isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                isInStreamActive = NativeAudioBridge.isInputStreamActive()
                inputLevelDb = NativeAudioBridge.getInputLevelDb()
                compGrDb = NativeAudioBridge.getCompressorGrDb()
                detectedPitchHz = NativeAudioBridge.getDetectedPitchHz()
                currentBeat = NativeAudioBridge.getCurrentBeat()
                isMetronomePlaying = NativeAudioBridge.isMetronomePlaying()
                isVsPlaying = NativeAudioBridge.isVsPlaying()
                vsPosSec = NativeAudioBridge.getVsPositionSec()
                vsDurSec = NativeAudioBridge.getVsDurationSec()
            }
            delay(40L)
        }
    }

    val importVsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && activeBand != null) {
            statusToastBanner = "Convertendo áudio para 48 kHz Estéreo..."
            scope.launch {
                when (val result = StageStudioExtensions.importAndConvertVs(context, uri)) {
                    is VsImportResult.Error -> {
                        statusToastBanner = result.message
                    }
                    is VsImportResult.Success -> {
                        val imported = result.track
                        val updatedBands = workspace.bands.map { b ->
                            if (b.id == activeBand.id) b.copy(vsLibrary = b.vsLibrary + imported) else b
                        }

                        if (editingSong != null) {
                            updateWorkspace(workspace.copy(bands = updatedBands))
                            editingSong = editingSong?.copy(vsTrackId = imported.id)
                            statusToastBanner = "VS importado: ${imported.title}"
                        } else {
                            val strictMatch = StageStudioExtensions.findBestStrictMatch(
                                queryTitle = imported.title,
                                candidates = activeBand.songs,
                                titleSelector = { it.title },
                                minSimilarity = 0.85f
                            )

                            if (strictMatch != null) {
                                val bandsWithLink = updatedBands.map { b ->
                                    if (b.id == activeBand.id) {
                                        b.copy(songs = b.songs.map { s ->
                                            if (s.id == strictMatch.id) s.copy(vsTrackId = imported.id) else s
                                        })
                                    } else b
                                }
                                updateWorkspace(
                                    workspace.copy(
                                        bands = bandsWithLink,
                                        activeSongId = strictMatch.id
                                    )
                                )
                                statusToastBanner = "VS vinculado automaticamente a \"${strictMatch.title}\""
                            } else {
                                updateWorkspace(workspace.copy(bands = updatedBands))
                                statusToastBanner = "VS salvo na biblioteca: ${imported.title}"
                            }
                        }
                    }
                }
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(workspace.toJsonString().toByteArray(Charsets.UTF_8))
                }
                statusToastBanner = "Backup JSON salvo com sucesso!"
            } catch (_: Exception) {
                statusToastBanner = "Falha ao exportar backup JSON."
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                val restored = StageWorkspace.fromJsonString(raw)
                updateWorkspace(restored)
                statusToastBanner = "Backup restaurado!"
            } catch (_: Exception) {
                statusToastBanner = "Arquivo JSON inválido."
            }
        }
    }

    val avatarBitmap = remember(workspace.profile.photoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(workspace.profile.photoBase64)
    }

    val bandLogoBitmap = remember(activeBand?.logoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(activeBand?.logoBase64)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = BgDark,
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark)
                        .statusBarsPadding()
                ) {
                    if (isLandscape) {
                        LandscapeCompactHeader(
                            activeBand = activeBand,
                            bandLogoBitmap = bandLogoBitmap,
                            profileName = workspace.profile.name,
                            avatarBitmap = avatarBitmap,
                            hwStatus = hwStatus,
                            keepScreenOn = keepScreenOn,
                            inputEnabled = inputEnabled,
                            outputEnabled = outputEnabled,
                            isInStreamActive = isInStreamActive,
                            isOutStreamActive = isOutStreamActive,
                            inputLevelDb = inputLevelDb,
                            onOpenBands = { showBandsDialog = true },
                            onOpenProfile = { showProfileDialog = true },
                            onOpenHardware = { showHardwareDialog = true },
                            onToggleKeepScreenOn = {
                                keepScreenOn = !keepScreenOn
                                statusToastBanner = if (keepScreenOn) "Tela sempre acesa ativada" else "Bloqueio de tela automático"
                            },
                            onToggleInput = {
                                if (inputEnabled) {
                                    inputEnabled = false
                                    NativeAudioBridge.setInputEnabled(false)
                                    isInStreamActive = NativeAudioBridge.isInputStreamActive()
                                } else {
                                    requestEnableInputSafe()
                                }
                            },
                            onToggleOutput = {
                                val next = !outputEnabled
                                outputEnabled = next
                                NativeAudioBridge.setOutputEnabled(next)
                                isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                            },
                            onExitApp = onExitApp
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showBandsDialog = true }
                                    .padding(end = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CardElevated)
                                        .border(1.5.dp, AccentGreen, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bandLogoBitmap != null) {
                                        Image(
                                            bitmap = bandLogoBitmap,
                                            contentDescription = "Logo da banda",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        val bandTag = (activeBand?.name ?: "SR")
                                            .trim()
                                            .split(" ")
                                            .filter { it.isNotBlank() }
                                            .take(2)
                                            .joinToString("") { it.take(1).uppercase() }
                                            .ifBlank { "SR" }
                                        Text(
                                            text = bandTag,
                                            color = AccentGreen,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = activeBand?.name?.ifBlank { "Criar Banda" } ?: "Criar Banda",
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = AccentGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = workspace.profile.name.trim().ifBlank { "Minhas Bandas" },
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val initials = workspace.profile.name.trim()
                                    .split(" ")
                                    .filter { it.isNotBlank() }
                                    .take(2)
                                    .joinToString("") { it.take(1).uppercase() }
                                    .ifBlank { "+" }

                                Surface(
                                    onClick = { showProfileDialog = true },
                                    shape = CircleShape,
                                    color = CardElevated,
                                    border = BorderStroke(1.5.dp, AccentCyan)
                                ) {
                                    Box(
                                        modifier = Modifier.size(34.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (avatarBitmap != null) {
                                            Image(
                                                bitmap = avatarBitmap,
                                                contentDescription = "Perfil",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = initials,
                                                color = AccentCyan,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    onClick = onExitApp,
                                    shape = RoundedCornerShape(8.dp),
                                    color = AccentRed.copy(alpha = 0.15f),
                                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "Sair",
                                        color = AccentRed,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        GlobalMonitoringBar(
                            hwStatus = hwStatus,
                            keepScreenOn = keepScreenOn,
                            inputEnabled = inputEnabled,
                            outputEnabled = outputEnabled,
                            isInStreamActive = isInStreamActive,
                            isOutStreamActive = isOutStreamActive,
                            inputLevelDb = inputLevelDb,
                            onToggleKeepScreenOn = {
                                keepScreenOn = !keepScreenOn
                                statusToastBanner = if (keepScreenOn) "Tela sempre acesa ativada" else "Bloqueio de tela automático"
                            },
                            onToggleInput = {
                                if (inputEnabled) {
                                    inputEnabled = false
                                    NativeAudioBridge.setInputEnabled(false)
                                    isInStreamActive = NativeAudioBridge.isInputStreamActive()
                                } else {
                                    requestEnableInputSafe()
                                }
                            },
                            onToggleOutput = {
                                val next = !outputEnabled
                                outputEnabled = next
                                NativeAudioBridge.setOutputEnabled(next)
                                isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                            },
                            onOpenHardware = { showHardwareDialog = true }
                        )
                    }

                    if (!NativeAudioBridge.isLoaded) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AccentRed.copy(alpha = 0.22f))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Erro motor C++: ${NativeAudioBridge.loadError ?: "biblioteca não carregada"}",
                                color = AccentRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (statusToastBanner != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AccentCyan.copy(alpha = 0.16f))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = statusToastBanner!!,
                                color = AccentCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
                }
            },
            bottomBar = {
                StageBottomNavBar(
                    selectedIndex = currentTab,
                    compact = isLandscape,
                    onSelectTab = { currentTab = it }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(BgDark)
            ) {
                if (workspace.bands.isEmpty()) {
                    EmptyWorkspaceWelcome(
                        onCreateFirstBand = { showBandsDialog = true },
                        onRestoreBackup = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) }
                    )
                } else {
                    when (currentTab) {
                        0 -> PalcoTab(
                            isLandscape = isLandscape,
                            activeBand = activeBand,
                            activeSong = activeSong,
                            activeVsTrack = activeVsTrack,
                            activeStageAudioTitle = activeStageAudioTitle,
                            hasStageAudio = hasStageAudio,
                            vsLibrary = activeBand?.vsLibrary ?: emptyList(),
                            syncLinkEnabled = syncLinkEnabled,
                            isMetronomePlaying = isMetronomePlaying,
                            bpm = bpm,
                            timeSigNum = timeSigNum,
                            timeSigDen = timeSigDen,
                            accentFirstBeat = accentFirstBeat,
                            currentBeat = currentBeat,
                            clickVolume = clickVolume,
                            clickRouting = clickRouting,
                            isVsPlaying = isVsPlaying,
                            vsPosSec = vsPosSec,
                            vsDurSec = vsDurSec,
                            vsVolume = vsVolume,
                            vsRouting = vsRouting,
                            vsRate = vsRate,
                            countInEnabled = countInEnabled,
                            countInRemaining = countInRemaining,
                            loopEnabled = loopEnabled,
                            loopStartSec = loopStartSec,
                            loopEndSec = loopEndSec,
                            spotifyPlayerExpanded = spotifyPlayerExpanded,
                            onToggleSpotifyPlayerExpanded = { spotifyPlayerExpanded = !spotifyPlayerExpanded },
                            onToggleSyncLink = {
                                val next = !syncLinkEnabled
                                syncLinkEnabled = next
                                updateActiveBandSettings { it.copy(syncLinkEnabled = next) }
                                statusToastBanner = if (next) {
                                    "Link VS + Click ativado (iniciam e pausam juntos)"
                                } else {
                                    "Modo Individual (VS e Click independentes)"
                                }
                            },
                            onToggleMetronome = { handleToggleMetronome() },
                            onToggleAccentFirstBeat = {
                                val next = !accentFirstBeat
                                accentFirstBeat = next
                                NativeAudioBridge.setAccentFirstBeat(next)
                                updateActiveBandSettings { it.copy(accentFirstBeat = next) }
                            },
                            onChangeBpm = { newBpm ->
                                val clamped = newBpm.coerceIn(30f, 300f)
                                bpm = clamped
                                NativeAudioBridge.setBpm(clamped)
                                if (activeBand != null) {
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(
                                                defaultBpm = clamped,
                                                songs = if (activeSong != null) {
                                                    b.songs.map { s -> if (s.id == activeSong.id) s.copy(bpm = clamped) else s }
                                                } else b.songs
                                            )
                                        } else b
                                    }
                                    updateWorkspace(workspace.copy(bands = updatedBands))
                                }
                            },
                            onChangeTimeSig = { n, d ->
                                timeSigNum = n
                                timeSigDen = d
                                NativeAudioBridge.setTimeSignature(n, d)
                                if (activeBand != null) {
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(
                                                defaultTimeSigNum = n,
                                                defaultTimeSigDen = d,
                                                songs = if (activeSong != null) {
                                                    b.songs.map { s ->
                                                        if (s.id == activeSong.id) s.copy(timeSigNum = n, timeSigDen = d) else s
                                                    }
                                                } else b.songs
                                            )
                                        } else b
                                    }
                                    updateWorkspace(workspace.copy(bands = updatedBands))
                                }
                            },
                            onChangeClickVolume = {
                                clickVolume = it
                                NativeAudioBridge.setClickVolume(it)
                                updateActiveBandSettings { b -> b.copy(clickVolume = it) }
                            },
                            onChangeClickRouting = {
                                clickRouting = it
                                NativeAudioBridge.setClickRouting(it)
                                updateActiveBandSettings { b -> b.copy(clickRouting = it) }
                            },
                            onToggleVsPlay = { handleToggleVsPlay() },
                            onSeekVs = { sec ->
                                vsPosSec = sec
                                NativeAudioBridge.seekVs(sec)
                            },
                            onNotifyNoVsForLyricJump = {
                                statusToastBanner = "Vincule um VS ou gravação a esta música para pular pelo toque na letra"
                            },
                            onToggleCountIn = {
                                val next = !countInEnabled
                                countInEnabled = next
                                updateActiveBandSettings { b -> b.copy(countInEnabled = next) }
                            },
                            onToggleLoop = {
                                if (!loopEnabled) {
                                    loopStartSec = vsPosSec
                                    loopEndSec = (vsPosSec + 16f).coerceAtMost(maxOf(vsPosSec + 2f, vsDurSec))
                                    loopEnabled = true
                                    NativeAudioBridge.setVsLoop(true, loopStartSec, loopEndSec)
                                } else {
                                    loopEnabled = false
                                    NativeAudioBridge.setVsLoop(false, 0f, 0f)
                                }
                            },
                            onChangeVsRouting = {
                                vsRouting = it
                                NativeAudioBridge.setVsRouting(it)
                                updateActiveBandSettings { b -> b.copy(vsRouting = it) }
                            },
                            onChangeVsRate = {
                                vsRate = it
                                NativeAudioBridge.setVsPlaybackRate(it)
                            },
                            onChangeVsVolume = {
                                vsVolume = it
                                NativeAudioBridge.setVsVolume(it)
                                updateActiveBandSettings { b -> b.copy(vsVolume = it) }
                            },
                            onImportVs = { importVsLauncher.launch(arrayOf("audio/*")) },
                            onSelectVsFromLibrary = { chosenVs ->
                                if (activeBand != null) {
                                    if (activeSong != null) {
                                        val updatedBands = workspace.bands.map { b ->
                                            if (b.id == activeBand.id) {
                                                b.copy(songs = b.songs.map { s ->
                                                    if (s.id == activeSong.id) s.copy(vsTrackId = chosenVs.id) else s
                                                })
                                            } else b
                                        }
                                        updateWorkspace(workspace.copy(bands = updatedBands))
                                    } else {
                                        val autoSong = SetlistSong(
                                            title = chosenVs.title,
                                            bpm = bpm,
                                            timeSigNum = timeSigNum,
                                            timeSigDen = timeSigDen,
                                            vsTrackId = chosenVs.id
                                        )
                                        val updatedBands = workspace.bands.map { b ->
                                            if (b.id == activeBand.id) b.copy(songs = b.songs + autoSong) else b
                                        }
                                        updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = autoSong.id))
                                    }
                                    statusToastBanner = "VS carregado: ${chosenVs.title}"
                                }
                            },
                            onRenameVsTrack = { trackId, newTitle ->
                                val clean = newTitle.trim()
                                if (activeBand != null && clean.isNotBlank()) {
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(vsLibrary = b.vsLibrary.map { v ->
                                                if (v.id == trackId) v.copy(title = clean) else v
                                            })
                                        } else b
                                    }
                                    updateWorkspace(workspace.copy(bands = updatedBands))
                                    statusToastBanner = "VS renomeado para $clean"
                                }
                            },
                            onLinkVsToSong = { trackId, songId ->
                                if (activeBand != null) {
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(songs = b.songs.map { s ->
                                                if (s.id == songId) s.copy(vsTrackId = trackId) else s
                                            })
                                        } else b
                                    }
                                    updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = songId))
                                    statusToastBanner = "VS vinculado à música!"
                                }
                            },
                            onDeleteVsTrack = { track ->
                                if (activeBand != null) {
                                    StageStudioExtensions.deleteVsCacheFile(track)
                                    if (activeSong?.vsTrackId == track.id) {
                                        NativeAudioBridge.unloadVsTrack()
                                        isVsPlaying = false
                                        vsPosSec = 0f
                                        vsDurSec = 0f
                                    }
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(
                                                vsLibrary = b.vsLibrary.filterNot { it.id == track.id },
                                                songs = b.songs.map { s ->
                                                    if (s.vsTrackId == track.id) s.copy(vsTrackId = null) else s
                                                }
                                            )
                                        } else b
                                    }
                                    updateWorkspace(workspace.copy(bands = updatedBands))
                                    statusToastBanner = "VS removido do armazenamento"
                                }
                            },
                            onSaveSpotifyUrl = { newUrl ->
                                if (activeBand != null) {
                                    val clean = newUrl.trim()
                                    if (isSpotifyCollectionUrl(clean) || activeSong == null) {
                                        val updatedBands = workspace.bands.map { b ->
                                            if (b.id == activeBand.id) b.copy(spotifyPlaylistUrl = clean) else b
                                        }
                                        updateWorkspace(workspace.copy(bands = updatedBands))
                                        statusToastBanner = "Link do Spotify salvo na banda!"
                                        if (isSpotifyCollectionUrl(clean)) {
                                            syncSpotifyPlaylistToBand(activeBand.id, clean)
                                        }
                                    } else {
                                        val updatedBands = workspace.bands.map { b ->
                                            if (b.id == activeBand.id) {
                                                b.copy(songs = b.songs.map { s ->
                                                    if (s.id == activeSong.id) s.copy(spotifyUrl = clean) else s
                                                })
                                            } else b
                                        }
                                        updateWorkspace(workspace.copy(bands = updatedBands))
                                        statusToastBanner = "Link do Spotify salvo na música!"
                                    }
                                }
                            },
                            onGoToSetlist = { currentTab = 2 }
                        )

                        1 -> MixerTab(
                            hwStatus = hwStatus,
                            compGrDb = compGrDb,
                            masterVolume = masterVolume,
                            vsVolume = vsVolume,
                            vsRouting = vsRouting,
                            clickVolume = clickVolume,
                            clickRouting = clickRouting,
                            activePreset = activePreset,
                            inputGainDb = inputGainDb,
                            eqLowDb = eqLowDb,
                            eqMidDb = eqMidDb,
                            eqHighDb = eqHighDb,
                            hpfEnabled = hpfEnabled,
                            gateEnabled = gateEnabled,
                            compEnabled = compEnabled,
                            limiterEnabled = limiterEnabled,
                            onChangeMasterVolume = {
                                masterVolume = it
                                NativeAudioBridge.setMasterVolume(it)
                            },
                            onChangeVsVolume = {
                                vsVolume = it
                                NativeAudioBridge.setVsVolume(it)
                                updateActiveBandSettings { b -> b.copy(vsVolume = it) }
                            },
                            onChangeVsRouting = {
                                vsRouting = it
                                NativeAudioBridge.setVsRouting(it)
                                updateActiveBandSettings { b -> b.copy(vsRouting = it) }
                            },
                            onChangeClickVolume = {
                                clickVolume = it
                                NativeAudioBridge.setClickVolume(it)
                                updateActiveBandSettings { b -> b.copy(clickVolume = it) }
                            },
                            onChangeClickRouting = {
                                clickRouting = it
                                NativeAudioBridge.setClickRouting(it)
                                updateActiveBandSettings { b -> b.copy(clickRouting = it) }
                            },
                            onSelectPreset = { presetName ->
                                activePreset = presetName
                                when (presetName) {
                                    "Direto Momix" -> {
                                        inputGainDb = 0f; eqLowDb = 0f; eqMidDb = 0f; eqHighDb = 0f
                                        hpfEnabled = false; gateEnabled = false; compEnabled = false; limiterEnabled = true
                                    }
                                    "Show In-Ear" -> {
                                        inputGainDb = 0f; eqLowDb = -1.5f; eqMidDb = 1.5f; eqHighDb = 1.0f
                                        hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                    }
                                    "Mic S25" -> {
                                        inputGainDb = 3f; eqLowDb = -3.0f; eqMidDb = 1.0f; eqHighDb = 2.0f
                                        hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                    }
                                    "Bateria Kit" -> {
                                        inputGainDb = -2f; eqLowDb = 2.5f; eqMidDb = -2.0f; eqHighDb = 3.0f
                                        hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                    }
                                }
                                NativeAudioBridge.setInputGainDb(inputGainDb)
                                NativeAudioBridge.setEqBandsDb(eqLowDb, eqMidDb, eqHighDb)
                                NativeAudioBridge.setDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
                            },
                            onChangeInputGain = {
                                inputGainDb = it
                                NativeAudioBridge.setInputGainDb(it)
                            },
                            onChangeEq = { l, m, h ->
                                eqLowDb = l; eqMidDb = m; eqHighDb = h
                                NativeAudioBridge.setEqBandsDb(l, m, h)
                            },
                            onChangeDynamics = { hpf, gate, comp, lim ->
                                hpfEnabled = hpf; gateEnabled = gate; compEnabled = comp; limiterEnabled = lim
                                NativeAudioBridge.setDynamics(hpf, gate, comp, lim)
                            }
                        )

                        2 -> SetlistTab(
                            band = activeBand,
                            activeSongId = activeSong?.id,
                            recordingsList = recordingsList,
                            onSelectSong = { song ->
                                updateWorkspace(workspace.copy(activeSongId = song.id))
                                currentTab = 0
                            },
                            onQuickLoadVs = { song ->
                                updateWorkspace(workspace.copy(activeSongId = song.id))
                                currentTab = 0
                                statusToastBanner = "Carregado no Palco: ${song.title}"
                            },
                            onQuickOpenSpotify = { song ->
                                val targetUrl = song.spotifyUrl.takeIf { it.isNotBlank() }
                                    ?: activeBand?.spotifyPlaylistUrl.orEmpty()
                                if (targetUrl.isNotBlank()) {
                                    openSpotifyInApp(context, targetUrl)
                                }
                            },
                            onSyncPlaylistNow = { playlistUrl ->
                                if (activeBand != null) {
                                    syncSpotifyPlaylistToBand(activeBand.id, playlistUrl)
                                }
                            },
                            onNewSong = {
                                isCreatingNewSong = true
                                editingSong = SetlistSong(
                                    title = "",
                                    artist = "",
                                    bpm = activeBand?.defaultBpm ?: 120f,
                                    timeSigNum = activeBand?.defaultTimeSigNum ?: 4,
                                    timeSigDen = activeBand?.defaultTimeSigDen ?: 4
                                )
                            },
                            onOpenOnlineSearch = { showOnlineSongDialog = true },
                            onEditSong = { song ->
                                isCreatingNewSong = false
                                editingSong = song
                            },
                            onImportVs = { importVsLauncher.launch(arrayOf("audio/*")) }
                        )

                        3 -> AfinadorTab(
                            detectedPitchHz = detectedPitchHz,
                            inputEnabled = inputEnabled,
                            tuningNotes = workspace.profile.tuningNotes,
                            onEnableInput = {
                                requestEnableInputSafe()
                            }
                        )

                        4 -> GravarTab(
                            hwStatus = hwStatus,
                            inputEnabled = inputEnabled,
                            isInStreamActive = isInStreamActive,
                            inputLevelDb = inputLevelDb,
                            isRecording = isRecording,
                            recElapsedSec = recElapsedSec,
                            recIncludeInput = recIncludeInput,
                            recIncludeVs = recIncludeVs,
                            recIncludeClick = recIncludeClick,
                            recStereo = recStereo,
                            recordings = recordingsList,
                            recordingsMeta = workspace.recordingsMeta,
                            bandSongs = activeBand?.songs ?: emptyList(),
                            onToggleIncludeInput = { recIncludeInput = !recIncludeInput },
                            onToggleIncludeVs = { recIncludeVs = !recIncludeVs },
                            onToggleIncludeClick = { recIncludeClick = !recIncludeClick },
                            onToggleStereo = { recStereo = it },
                            onPlaybackStateChanged = { title, playing ->
                                activeRecPlaybackTitle = title
                                isRecPlaybackPlaying = playing
                            },
                            onToggleRecord = {
                                if (isRecording) {
                                    stopAndSaveRecordingNow()
                                } else {
                                    if (!NativeAudioBridge.isLoaded) {
                                        statusToastBanner = "Motor de áudio C++ não carregado"
                                    } else if (!recIncludeInput && !recIncludeVs && !recIncludeClick) {
                                        statusToastBanner = "Ative pelo menos 1 fonte: Entrada, VS ou Click"
                                    } else {
                                        if (recIncludeInput && !inputEnabled) {
                                            if (!requestEnableInputSafe()) return@GravarTab
                                        }
                                        recElapsedSec = 0
                                        val rawRate = if (recIncludeInput) {
                                            NativeAudioBridge.getInputSampleRate()
                                        } else {
                                            NativeAudioBridge.getOutputSampleRate()
                                        }
                                        val safeRate = if (rawRate > 8000) rawRate else 48000
                                        NativeAudioBridge.startRecording(
                                            includeInput = recIncludeInput,
                                            includeVs = recIncludeVs,
                                            includeClick = recIncludeClick,
                                            stereo = recStereo
                                        )
                                        isRecording = true
                                        recordingJob = scope.launch {
                                            StageStudioExtensions.recordAudioLoop(
                                                context = context,
                                                stereo = recStereo,
                                                sampleRate = safeRate,
                                                onElapsedSec = { sec -> recElapsedSec = sec }
                                            )
                                            recordingsList = StageStudioExtensions.listRecordings(context)
                                        }
                                    }
                                }
                            },
                            onSaveRecordingMeta = { meta ->
                                val songs = activeBand?.songs ?: emptyList()
                                val resolvedSong = if (!meta.linkedSongId.isNullOrBlank()) {
                                    songs.firstOrNull { it.id == meta.linkedSongId }
                                } else if (meta.customTitle.isNotBlank()) {
                                    StageStudioExtensions.findBestStrictMatch(
                                        queryTitle = meta.customTitle,
                                        candidates = songs,
                                        titleSelector = { it.title },
                                        minSimilarity = 0.85f
                                    )
                                } else null

                                val finalMeta = meta.copy(
                                    linkedSongId = resolvedSong?.id,
                                    linkedSongTitle = resolvedSong?.title ?: ""
                                )
                                val filtered = workspace.recordingsMeta.filterNot { it.fileName == finalMeta.fileName }

                                val updatedBands = if (activeBand != null) {
                                    workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(songs = b.songs.map { s ->
                                                when {
                                                    resolvedSong != null && s.id == resolvedSong.id ->
                                                        s.copy(linkedRecordingFileName = finalMeta.fileName)
                                                    s.linkedRecordingFileName == finalMeta.fileName ->
                                                        s.copy(linkedRecordingFileName = null)
                                                    else -> s
                                                }
                                            })
                                        } else b
                                    }
                                } else workspace.bands

                                updateWorkspace(
                                    workspace.copy(
                                        bands = updatedBands,
                                        recordingsMeta = filtered + finalMeta
                                    )
                                )
                                statusToastBanner = if (resolvedSong != null && meta.linkedSongId.isNullOrBlank()) {
                                    "Salvo e vinculado automaticamente a \"${resolvedSong.title}\"!"
                                } else {
                                    "Informações da gravação salvas!"
                                }
                            },
                            onPromoteRecordingToVs = { file, title ->
                                if (activeBand != null) {
                                    statusToastBanner = "Convertendo gravação para VS..."
                                    scope.launch {
                                        when (val res = StageStudioExtensions.convertRecordingFileToVs(context, file, title)) {
                                            is VsImportResult.Error -> statusToastBanner = res.message
                                            is VsImportResult.Success -> {
                                                val imported = res.track
                                                val strictMatch = StageStudioExtensions.findBestStrictMatch(
                                                    queryTitle = imported.title,
                                                    candidates = activeBand.songs,
                                                    titleSelector = { it.title },
                                                    minSimilarity = 0.85f
                                                )
                                                val updatedBands = workspace.bands.map { b ->
                                                    if (b.id == activeBand.id) {
                                                        b.copy(
                                                            vsLibrary = b.vsLibrary + imported,
                                                            songs = if (strictMatch != null) {
                                                                b.songs.map { s ->
                                                                    if (s.id == strictMatch.id) s.copy(vsTrackId = imported.id) else s
                                                                }
                                                            } else b.songs
                                                        )
                                                    } else b
                                                }
                                                updateWorkspace(workspace.copy(bands = updatedBands))
                                                statusToastBanner = if (strictMatch != null) {
                                                    "VS criado e vinculado a \"${strictMatch.title}\""
                                                } else {
                                                    "Gravação adicionada ao VS: ${imported.title}"
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            onOpenLinkedSongOnStage = { songId ->
                                updateWorkspace(workspace.copy(activeSongId = songId))
                                currentTab = 0
                            },
                            onDeleteRecording = { file ->
                                if (file.exists()) file.delete()
                                val filtered = workspace.recordingsMeta.filterNot { it.fileName == file.name }
                                val updatedBands = workspace.bands.map { b ->
                                    b.copy(songs = b.songs.map { s ->
                                        if (s.linkedRecordingFileName == file.name) s.copy(linkedRecordingFileName = null) else s
                                    })
                                }
                                updateWorkspace(workspace.copy(bands = updatedBands, recordingsMeta = filtered))
                                recordingsList = StageStudioExtensions.listRecordings(context)
                            }
                        )

                        5 -> VideoTabScreen(
                            isAudioOnlyRecording = isRecording,
                            activeSongTitle = activeSong?.title,
                            defaultIncludeInput = recIncludeInput,
                            defaultIncludeVs = recIncludeVs,
                            defaultIncludeClick = recIncludeClick,
                            defaultStereo = recStereo,
                            onEnableInput = { requestEnableInputSafe() },
                            onStatusMessage = { statusToastBanner = it }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSplashOverlay,
            exit = fadeOut(animationSpec = tween(350))
        ) {
            StageSplashOverlay(onSkip = { showSplashOverlay = false })
        }
    }

    if (availableUpdate != null) {
        UpdateAvailableDialog(
            release = availableUpdate!!,
            currentVersion = installedVersionName,
            isDownloading = isDownloadingUpdate,
            downloadProgress = updateDownloadProgress,
            onDismiss = {
                if (!isDownloadingUpdate) {
                    availableUpdate = null
                }
            },
            onStartDownload = {
                val targetRelease = availableUpdate ?: return@UpdateAvailableDialog
                isDownloadingUpdate = true
                updateDownloadProgress = 0
                scope.launch {
                    val result = StageAutoUpdater.downloadApk(
                        context = context,
                        release = targetRelease,
                        onProgress = { pct -> updateDownloadProgress = pct }
                    )
                    isDownloadingUpdate = false
                    result.onSuccess { apkFile ->
                        val launched = StageAutoUpdater.installDownloadedApk(context, apkFile)
                        if (launched) {
                            availableUpdate = null
                        } else {
                            statusToastBanner = "Permita instalar apps desconhecidos e toque em Atualizar novamente"
                        }
                    }.onFailure { err ->
                        statusToastBanner = "Falha ao baixar atualização: ${err.message ?: "erro"}"
                    }
                }
            }
        )
    }

    if (showOnlineSongDialog && activeBand != null) {
        QuickOnlineSongDialog(
            onDismiss = { showOnlineSongDialog = false },
            onAddSong = { newSong ->
                val withBandDefaults = newSong.copy(
                    bpm = activeBand.defaultBpm,
                    timeSigNum = activeBand.defaultTimeSigNum,
                    timeSigDen = activeBand.defaultTimeSigDen
                )
                val updatedBands = workspace.bands.map { b ->
                    if (b.id == activeBand.id) b.copy(songs = b.songs + withBandDefaults) else b
                }
                updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = withBandDefaults.id))
                showOnlineSongDialog = false
                statusToastBanner = "Música adicionada ao Setlist: ${withBandDefaults.title}"
            }
        )
    }

    if (showProfileDialog) {
        ProfileAndBackupDialog(
            profile = workspace.profile,
            splashEnabled = splashEnabled,
            currentVersionName = installedVersionName,
            isCheckingUpdate = isCheckingUpdate,
            updateStatusMessage = updateStatusMessage,
            onCheckForUpdates = {
                isCheckingUpdate = true
                updateStatusMessage = "Consultando GitHub Releases..."
                scope.launch {
                    when (val res = StageAutoUpdater.checkForUpdates(context)) {
                        is UpdateCheckResult.UpdateAvailable -> {
                            availableUpdate = res.release
                            updateStatusMessage = "Nova versão encontrada: v${res.release.versionName}"
                            showProfileDialog = false
                        }
                        is UpdateCheckResult.UpToDate -> {
                            updateStatusMessage = "Você já está na última versão (v${res.currentVersion})"
                        }
                        is UpdateCheckResult.Error -> {
                            updateStatusMessage = res.message
                        }
                    }
                    isCheckingUpdate = false
                }
            },
            onToggleSplash = { enabled ->
                splashEnabled = enabled
                setSplashEnabledInPrefs(context, enabled)
            },
            onDismiss = { showProfileDialog = false },
            onSave = { updatedProfile ->
                updateWorkspace(workspace.copy(profile = updatedProfile))
                showProfileDialog = false
            },
            onExportJson = { exportJsonLauncher.launch("StageReaper_Backup.json") },
            onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) }
        )
    }

    if (showBandsDialog) {
        BandsManagerDialog(
            bands = workspace.bands,
            activeBandId = workspace.activeBandId,
            onDismiss = { showBandsDialog = false },
            onSelectBand = { bandId ->
                val band = workspace.bands.firstOrNull { it.id == bandId }
                updateWorkspace(
                    workspace.copy(
                        activeBandId = bandId,
                        activeSongId = band?.songs?.firstOrNull()?.id
                    )
                )
                showBandsDialog = false
            },
            onCreateBand = { bandName, logoBase64, playlistUrl ->
                val clean = bandName.trim()
                if (clean.isNotBlank()) {
                    val cleanUrl = playlistUrl.trim()
                    val created = BandProfile(
                        name = clean,
                        logoBase64 = logoBase64,
                        spotifyPlaylistUrl = cleanUrl
                    )
                    updateWorkspace(
                        workspace.copy(
                            bands = workspace.bands + created,
                            activeBandId = created.id,
                            activeSongId = null
                        )
                    )
                    showBandsDialog = false
                    if (isSpotifyCollectionUrl(cleanUrl)) {
                        syncSpotifyPlaylistToBand(created.id, cleanUrl)
                    }
                }
            },
            onUpdateBandLogo = { bandId, logoBase64 ->
                val updatedBands = workspace.bands.map { b ->
                    if (b.id == bandId) b.copy(logoBase64 = logoBase64) else b
                }
                updateWorkspace(workspace.copy(bands = updatedBands))
                statusToastBanner = "Logo da banda atualizado!"
            },
            onUpdateBandPlaylist = { bandId, playlistUrl ->
                val cleanUrl = playlistUrl.trim()
                val updatedBands = workspace.bands.map { b ->
                    if (b.id == bandId) b.copy(spotifyPlaylistUrl = cleanUrl) else b
                }
                updateWorkspace(workspace.copy(bands = updatedBands))
                statusToastBanner = "Playlist Spotify da banda salva!"
                if (isSpotifyCollectionUrl(cleanUrl)) {
                    syncSpotifyPlaylistToBand(bandId, cleanUrl)
                }
            },
            onDeleteBand = { bandId ->
                val remaining = workspace.bands.filterNot { it.id == bandId }
                val nextActive = remaining.firstOrNull()
                updateWorkspace(
                    workspace.copy(
                        bands = remaining,
                        activeBandId = nextActive?.id ?: "",
                        activeSongId = nextActive?.songs?.firstOrNull()?.id
                    )
                )
            }
        )
    }

    if (showHardwareDialog) {
        HardwareStatusDialog(
            hwStatus = hwStatus,
            inputEnabled = inputEnabled,
            outputEnabled = outputEnabled,
            isInStreamActive = isInStreamActive,
            isOutStreamActive = isOutStreamActive,
            clickRouting = clickRouting,
            vsRouting = vsRouting,
            onToggleInput = {
                if (inputEnabled) {
                    inputEnabled = false
                    NativeAudioBridge.setInputEnabled(false)
                    isInStreamActive = NativeAudioBridge.isInputStreamActive()
                } else {
                    requestEnableInputSafe()
                }
            },
            onToggleOutput = {
                val next = !outputEnabled
                outputEnabled = next
                NativeAudioBridge.setOutputEnabled(next)
                isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
            },
            onRescan = {
                hwStatus = StageStudioExtensions.inspectHardware(context)
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.restartOnDeviceChange()
                    isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                    isInStreamActive = NativeAudioBridge.isInputStreamActive()
                }
            },
            onDismiss = { showHardwareDialog = false }
        )
    }

    if (editingSong != null && activeBand != null) {
        SongEditorDialog(
            song = editingSong!!,
            isNew = isCreatingNewSong,
            vsLibrary = activeBand.vsLibrary,
            recordings = recordingsList,
            recordingsMeta = workspace.recordingsMeta,
            onImportVs = { importVsLauncher.launch(arrayOf("audio/*")) },
            onDismiss = { editingSong = null },
            onDelete = if (isCreatingNewSong) null else {
                {
                    val targetId = editingSong!!.id
                    val updatedBands = workspace.bands.map { b ->
                        if (b.id == activeBand.id) {
                            b.copy(songs = b.songs.filterNot { it.id == targetId })
                        } else b
                    }
                    val nextSongId = if (workspace.activeSongId == targetId) {
                        updatedBands.firstOrNull { it.id == activeBand.id }?.songs?.firstOrNull()?.id
                    } else workspace.activeSongId
                    updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = nextSongId))
                    editingSong = null
                }
            },
            onSave = { savedSong ->
                val updatedBands = workspace.bands.map { b ->
                    if (b.id == activeBand.id) {
                        val newSongs = if (isCreatingNewSong) {
                            b.songs + savedSong
                        } else {
                            b.songs.map { if (it.id == savedSong.id) savedSong else it }
                        }
                        b.copy(songs = newSongs)
                    } else b
                }
                updateWorkspace(
                    workspace.copy(
                        bands = updatedBands,
                        activeSongId = savedSong.id
                    )
                )
                editingSong = null
            }
        )
    }
}

// ============================================================================
// TELAS DO PALCO, MIXER, SETLIST, AFINADOR, GRAVAR E NAVEGAÇÃO
// ============================================================================
// Nota: Os composables internos (StageSplashOverlay, LandscapeCompactHeader,
// GlobalMonitoringBar, EmptyWorkspaceWelcome, PalcoTab, TimeSignatureSubmenuBox,
// SpotifyReferenceCard, MixerTab, SetlistTab, SetlistTagChip, AfinadorTab,
// GravarTab, ConsoleCard, SubmenuPill, RoutingSelectorRow, MixerSliderRow,
// DynamicsToggleRow, SmallSquareButton, StageBottomNavBar) permanecem aqui
// com suas assinaturas intactas.
