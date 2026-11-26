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
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    ) { _ -> }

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
        runCatching {
            if (NativeAudioBridge.isLoaded) {
                if (NativeAudioBridge.isRecording()) {
                    NativeAudioBridge.stopRecording()
                }
                NativeAudioBridge.setMetronomePlaying(false)
                NativeAudioBridge.setVsPlaying(false)
                NativeAudioBridge.stopEngine()
            }
        }
        runCatching { StageAudioService.shutdownService(this) }
        runCatching {
            finishAndRemoveTask()
        }.onFailure {
            runCatching { finish() }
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
    var isVideoRecordingActive by remember { mutableStateOf(false) }
    val effectiveKeepScreenOn = keepScreenOn || isVideoRecordingActive
    DisposableEffect(effectiveKeepScreenOn) {
        val window = (context as? Activity)?.window
        if (effectiveKeepScreenOn) {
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

    fun stopClickAndVsOnly() {
        countInJob?.cancel()
        countInRemaining = 0
        runCatching {
            if (NativeAudioBridge.isLoaded) {
                NativeAudioBridge.setVsPlaying(false)
                NativeAudioBridge.setMetronomePlaying(false)
            }
        }
        isVsPlaying = false
        isMetronomePlaying = false
    }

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
                runCatching { NativeAudioBridge.playStartupRockRiff() }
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
    val latestStopClickAndVs by rememberUpdatedState { stopClickAndVsOnly() }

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
                            keepScreenOn = effectiveKeepScreenOn,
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
                            keepScreenOn = effectiveKeepScreenOn,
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
                                } else if (isVideoRecordingActive) {
                                    statusToastBanner = "Pare a gravação de vídeo na aba Vídeo antes de gravar só áudio."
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
                            onStopClickAndVs = { latestStopClickAndVs() },
                            onStatusMessage = { statusToastBanner = it },
                            onVideoRecordingStateChanged = { recording ->
                                isVideoRecordingActive = recording
                            }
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

@Composable
private fun StageSplashOverlay(onSkip: () -> Unit) {
    var startAnim by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { startAnim = true }

    val logoScale by animateFloatAsState(
        targetValue = if (startAnim) 1f else 0.72f,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "splash_scale"
    )
    val logoAlpha by animateFloatAsState(
        targetValue = if (startAnim) 1f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "splash_alpha"
    )

    val waveTransition = rememberInfiniteTransition(label = "splash_wave")
    val wavePhase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF060A0D), BgDark, Color(0xFF081217))
                )
            )
            .clickable { onSkip() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .scale(logoScale)
                .alpha(logoAlpha)
                .padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(CardElevated)
                    .border(2.dp, AccentCyan, RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_stagereaper),
                    contentDescription = "StageReaper",
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "STAGEREAPER",
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp
                )
                Text(
                    text = "LIVE CONSOLE • 48 kHz OBOE",
                    color = AccentCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Created by Leandro Rodrigues",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(34.dp)
            ) {
                for (bar in 0 until 11) {
                    val hFrac = (0.25f + 0.75f * abs(sin(wavePhase + bar * 0.65f))).coerceIn(0.2f, 1f)
                    val barColor = if (bar % 2 == 0) AccentCyan else AccentGreen
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .fillMaxHeight(hFrac)
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor)
                    )
                }
            }

            Text(
                text = "Toque para entrar direto",
                color = TextSecondary.copy(alpha = 0.75f),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun LandscapeCompactHeader(
    activeBand: BandProfile?,
    bandLogoBitmap: ImageBitmap?,
    profileName: String,
    avatarBitmap: ImageBitmap?,
    hwStatus: HardwareRouteStatus,
    keepScreenOn: Boolean,
    inputEnabled: Boolean,
    outputEnabled: Boolean,
    isInStreamActive: Boolean,
    isOutStreamActive: Boolean,
    inputLevelDb: Float,
    onOpenBands: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenHardware: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onToggleInput: () -> Unit,
    onToggleOutput: () -> Unit,
    onExitApp: () -> Unit
) {
    val normLevel = ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f)
    val barColor = when {
        !inputEnabled || !isInStreamActive -> TextSecondary.copy(alpha = 0.3f)
        inputLevelDb > -3f -> AccentRed
        inputLevelDb > -12f -> AccentAmber
        else -> AccentGreen
    }
    val inButtonColor = when {
        !inputEnabled -> TextSecondary
        isInStreamActive -> AccentCyan
        else -> AccentAmber
    }
    val outButtonColor = when {
        !outputEnabled -> AccentRed
        isOutStreamActive -> AccentGreen
        else -> AccentAmber
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenBands() }
                .padding(end = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(CardElevated)
                    .border(1.dp, AccentGreen, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (bandLogoBitmap != null) {
                    Image(
                        bitmap = bandLogoBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = (activeBand?.name ?: "SR").take(2).uppercase(),
                        color = AccentGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = activeBand?.name?.ifBlank { "Banda" } ?: "Banda",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = AccentGreen,
                modifier = Modifier.size(16.dp)
            )
        }

        Surface(
            onClick = onToggleInput,
            shape = RoundedCornerShape(6.dp),
            color = if (inputEnabled) inButtonColor.copy(alpha = 0.16f) else CardElevated,
            border = BorderStroke(1.dp, if (inputEnabled) inButtonColor else BorderSubtle)
        ) {
            Text(
                text = if (!inputEnabled) "IN:OFF" else if (!isInStreamActive) "IN:Erro" else "IN",
                color = inButtonColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(CardElevated)
                .clickable { onOpenHardware() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (inputEnabled && isInStreamActive) normLevel else 0f)
                    .fillMaxHeight()
                    .background(barColor)
            )
        }

        Surface(
            onClick = onToggleOutput,
            shape = RoundedCornerShape(6.dp),
            color = outButtonColor.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, outButtonColor)
        ) {
            Text(
                text = if (!outputEnabled) "MUDO" else if (!isOutStreamActive) "OUT:OFF" else "OUT",
                color = outButtonColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        Surface(
            onClick = onOpenProfile,
            shape = RoundedCornerShape(14.dp),
            color = CardElevated,
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                if (avatarBitmap != null) {
                    Image(
                        bitmap = avatarBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = profileName.trim().substringBefore(" ").ifBlank { "Perfil" },
                    color = TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        Surface(
            onClick = onToggleKeepScreenOn,
            shape = RoundedCornerShape(6.dp),
            color = if (keepScreenOn) AccentAmber.copy(alpha = 0.2f) else CardElevated,
            border = BorderStroke(1.dp, if (keepScreenOn) AccentAmber else BorderSubtle)
        ) {
            Text(
                text = if (keepScreenOn) "Tela:ON" else "Tela",
                color = if (keepScreenOn) AccentAmber else TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        Surface(
            onClick = onOpenHardware,
            shape = RoundedCornerShape(6.dp),
            color = if (hwStatus.isUsbConnected) AccentGreen.copy(alpha = 0.18f) else CardElevated,
            border = BorderStroke(1.dp, if (hwStatus.isUsbConnected) AccentGreen else BorderSubtle)
        ) {
            Text(
                text = if (hwStatus.isUsbConnected) "USB" else "S25",
                color = if (hwStatus.isUsbConnected) AccentGreen else TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        Surface(
            onClick = onExitApp,
            shape = RoundedCornerShape(6.dp),
            color = AccentRed.copy(alpha = 0.15f),
            border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f))
        ) {
            Text(
                text = "Sair",
                color = AccentRed,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun GlobalMonitoringBar(
    hwStatus: HardwareRouteStatus,
    keepScreenOn: Boolean,
    inputEnabled: Boolean,
    outputEnabled: Boolean,
    isInStreamActive: Boolean,
    isOutStreamActive: Boolean,
    inputLevelDb: Float,
    onToggleKeepScreenOn: () -> Unit,
    onToggleInput: () -> Unit,
    onToggleOutput: () -> Unit,
    onOpenHardware: () -> Unit
) {
    val normLevel = ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f)
    val barColor = when {
        !inputEnabled || !isInStreamActive -> TextSecondary.copy(alpha = 0.3f)
        inputLevelDb > -3f -> AccentRed
        inputLevelDb > -12f -> AccentAmber
        else -> AccentGreen
    }

    val inButtonColor = when {
        !inputEnabled -> TextSecondary
        isInStreamActive -> AccentCyan
        else -> AccentAmber
    }

    val outButtonColor = when {
        !outputEnabled -> AccentRed
        isOutStreamActive -> AccentGreen
        else -> AccentAmber
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0D1418))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            onClick = onToggleInput,
            shape = RoundedCornerShape(6.dp),
            color = if (inputEnabled) inButtonColor.copy(alpha = 0.16f) else CardElevated,
            border = BorderStroke(1.dp, if (inputEnabled) inButtonColor else BorderSubtle)
        ) {
            Text(
                text = when {
                    !inputEnabled -> "IN:OFF"
                    !isInStreamActive -> "IN:Erro"
                    else -> "IN:${hwStatus.inputLabel}"
                },
                color = inButtonColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clickable { onOpenHardware() }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        !inputEnabled -> "ENTRADA OFF"
                        !isInStreamActive -> "REESCANEAR"
                        else -> "SINAL"
                    },
                    color = TextSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = if (inputEnabled && isInStreamActive) {
                        String.format(Locale.US, "%.0f dB", inputLevelDb)
                    } else "--",
                    color = if (inputEnabled && isInStreamActive) barColor else TextSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(CardElevated)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (inputEnabled && isInStreamActive) normLevel else 0f)
                        .fillMaxHeight()
                        .background(barColor)
                )
            }
        }

        Surface(
            onClick = onToggleOutput,
            shape = RoundedCornerShape(6.dp),
            color = outButtonColor.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, outButtonColor)
        ) {
            Text(
                text = when {
                    !outputEnabled -> "MUDO"
                    !isOutStreamActive -> "OUT:OFF"
                    else -> "OUT:ON"
                },
                color = outButtonColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
            )
        }

        Surface(
            onClick = onToggleKeepScreenOn,
            shape = RoundedCornerShape(6.dp),
            color = if (keepScreenOn) AccentAmber.copy(alpha = 0.2f) else CardElevated,
            border = BorderStroke(1.dp, if (keepScreenOn) AccentAmber else BorderSubtle)
        ) {
            Text(
                text = if (keepScreenOn) "Tela:ON" else "Tela",
                color = if (keepScreenOn) AccentAmber else TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
            )
        }

        Surface(
            onClick = onOpenHardware,
            shape = RoundedCornerShape(6.dp),
            color = if (hwStatus.isUsbConnected) AccentGreen.copy(alpha = 0.18f) else CardElevated,
            border = BorderStroke(1.dp, if (hwStatus.isUsbConnected) AccentGreen else BorderSubtle)
        ) {
            Text(
                text = if (hwStatus.isUsbConnected) "USB" else "S25",
                color = if (hwStatus.isUsbConnected) AccentGreen else TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun EmptyWorkspaceWelcome(
    onCreateFirstBand: () -> Unit,
    onRestoreBackup: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "StageReaper Console",
            color = AccentCyan,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Nenhum dado pré-cadastrado. Crie sua primeira banda para montar o setlist, importar VS e configurar o metrônomo.",
            color = TextSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onCreateFirstBand,
            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Criar Primeira Banda", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onRestoreBackup,
            border = BorderStroke(1.dp, AccentCyan),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("Restaurar Backup (.JSON)", color = AccentCyan, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PalcoTab(
    isLandscape: Boolean,
    activeBand: BandProfile?,
    activeSong: SetlistSong?,
    activeVsTrack: VsTrackItem?,
    activeStageAudioTitle: String?,
    hasStageAudio: Boolean,
    vsLibrary: List<VsTrackItem>,
    syncLinkEnabled: Boolean,
    isMetronomePlaying: Boolean,
    bpm: Float,
    timeSigNum: Int,
    timeSigDen: Int,
    accentFirstBeat: Boolean,
    currentBeat: Int,
    clickVolume: Float,
    clickRouting: Int,
    isVsPlaying: Boolean,
    vsPosSec: Float,
    vsDurSec: Float,
    vsVolume: Float,
    vsRouting: Int,
    vsRate: Float,
    countInEnabled: Boolean,
    countInRemaining: Int,
    loopEnabled: Boolean,
    loopStartSec: Float,
    loopEndSec: Float,
    spotifyPlayerExpanded: Boolean,
    onToggleSpotifyPlayerExpanded: () -> Unit,
    onToggleSyncLink: () -> Unit,
    onToggleMetronome: () -> Unit,
    onToggleAccentFirstBeat: () -> Unit,
    onChangeBpm: (Float) -> Unit,
    onChangeTimeSig: (Int, Int) -> Unit,
    onChangeClickVolume: (Float) -> Unit,
    onChangeClickRouting: (Int) -> Unit,
    onToggleVsPlay: () -> Unit,
    onSeekVs: (Float) -> Unit,
    onNotifyNoVsForLyricJump: () -> Unit,
    onToggleCountIn: () -> Unit,
    onToggleLoop: () -> Unit,
    onChangeVsRouting: (Int) -> Unit,
    onChangeVsRate: (Float) -> Unit,
    onChangeVsVolume: (Float) -> Unit,
    onImportVs: () -> Unit,
    onSelectVsFromLibrary: (VsTrackItem) -> Unit,
    onRenameVsTrack: (String, String) -> Unit,
    onLinkVsToSong: (String, String) -> Unit,
    onDeleteVsTrack: (VsTrackItem) -> Unit,
    onSaveSpotifyUrl: (String) -> Unit,
    onGoToSetlist: () -> Unit
) {
    var tapTimes by remember { mutableStateOf(listOf<Long>()) }
    var karaokeMode by remember { mutableStateOf(true) }
    var showTimeSigSubmenu by remember { mutableStateOf(false) }
    var showClickRouteSubmenu by remember { mutableStateOf(false) }

    var showVsManagerSubmenu by remember { mutableStateOf(false) }
    var showVsOptionsSubmenu by remember { mutableStateOf(false) }
    var renamingVsId by remember { mutableStateOf<String?>(null) }
    var renameVsDraft by remember { mutableStateOf("") }
    var linkingVsId by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()

    val effectiveSpotifyUrl = activeSong?.spotifyUrl?.takeIf { it.isNotBlank() }
        ?: activeBand?.spotifyPlaylistUrl?.takeIf { it.isNotBlank() }
        ?: ""
    val spotifySourceLabel = when {
        !activeSong?.spotifyUrl.isNullOrBlank() -> "Música: ${activeSong?.title}"
        !activeBand?.spotifyPlaylistUrl.isNullOrBlank() -> "Playlist da Banda: ${activeBand?.name}"
        else -> "Cole um link de música ou playlist do Spotify"
    }

    val isKaraokeEligible = activeSong != null && activeSong.syncedLines.isNotEmpty() && hasStageAudio

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1.1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (b in 1..timeSigNum) {
                                val active = isMetronomePlaying && currentBeat == b
                                val isAccentedBeat1 = b == 1 && accentFirstBeat
                                val ledColor = when {
                                    active && isAccentedBeat1 -> AccentAmber
                                    active -> AccentGreen
                                    else -> CardElevated
                                }
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(ledColor)
                                        .border(
                                            1.5.dp,
                                            if (isAccentedBeat1) AccentAmber.copy(alpha = 0.7f) else BorderSubtle,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$b",
                                        color = if (active) Color.Black else TextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SmallSquareButton("-1") { onChangeBpm(bpm - 1f) }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = String.format(Locale.US, "%.0f", bpm),
                                    color = TextPrimary,
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text("BPM", color = TextSecondary, fontSize = 10.sp)
                            }
                            SmallSquareButton("+1") { onChangeBpm(bpm + 1f) }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    val recent = (tapTimes + now).filter { now - it < 2500L }.takeLast(4)
                                    tapTimes = recent
                                    if (recent.size >= 2) {
                                        val avgMs = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
                                        if (avgMs > 180f) onChangeBpm(60000f / avgMs)
                                    }
                                },
                                border = BorderStroke(1.dp, AccentCyan),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("TAP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }

                            Button(
                                onClick = onToggleMetronome,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isMetronomePlaying) AccentRed else AccentGreen,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.2f)
                            ) {
                                Text(
                                    text = if (isMetronomePlaying) "PARAR" else "CLICK",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SubmenuPill(
                                text = if (accentFirstBeat) "Acento 1: ON" else "Acento 1: OFF",
                                active = accentFirstBeat,
                                activeColor = AccentAmber,
                                onClick = onToggleAccentFirstBeat
                            )
                            SubmenuPill(
                                text = "Compasso: $timeSigNum/$timeSigDen",
                                active = showTimeSigSubmenu,
                                activeColor = AccentCyan,
                                showArrow = true,
                                onClick = {
                                    showTimeSigSubmenu = !showTimeSigSubmenu
                                    showClickRouteSubmenu = false
                                }
                            )
                            SubmenuPill(
                                text = "Saída: ${routeShortLabel(clickRouting)}",
                                active = showClickRouteSubmenu,
                                activeColor = AccentGreen,
                                showArrow = true,
                                onClick = {
                                    showClickRouteSubmenu = !showClickRouteSubmenu
                                    showTimeSigSubmenu = false
                                }
                            )
                        }

                        if (showTimeSigSubmenu) {
                            TimeSignatureSubmenuBox(
                                timeSigNum = timeSigNum,
                                timeSigDen = timeSigDen,
                                onSelect = { n, d ->
                                    onChangeTimeSig(n, d)
                                    showTimeSigSubmenu = false
                                }
                            )
                        }

                        if (showClickRouteSubmenu) {
                            RoutingSelectorRow(
                                label = "Canal:",
                                selectedMode = clickRouting,
                                onSelectMode = {
                                    onChangeClickRouting(it)
                                    showClickRouteSubmenu = false
                                }
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Vol", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(30.dp))
                            Slider(
                                value = clickVolume,
                                onValueChange = onChangeClickVolume,
                                valueRange = 0f..1.3f,
                                colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(clickVolume * 100).toInt()}%",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.width(38.dp),
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "METRÔNOMO",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SubmenuPill(
                            text = if (accentFirstBeat) "Acento 1: ON" else "Acento 1: OFF",
                            active = accentFirstBeat,
                            activeColor = AccentAmber,
                            onClick = onToggleAccentFirstBeat
                        )
                        SubmenuPill(
                            text = "$timeSigNum/$timeSigDen",
                            active = showTimeSigSubmenu,
                            activeColor = AccentCyan,
                            showArrow = true,
                            onClick = {
                                showTimeSigSubmenu = !showTimeSigSubmenu
                                showClickRouteSubmenu = false
                            }
                        )
                        SubmenuPill(
                            text = "Saída: ${routeShortLabel(clickRouting)}",
                            active = showClickRouteSubmenu,
                            activeColor = AccentGreen,
                            showArrow = true,
                            onClick = {
                                showClickRouteSubmenu = !showClickRouteSubmenu
                                showTimeSigSubmenu = false
                            }
                        )
                    }
                }

                if (showTimeSigSubmenu) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TimeSignatureSubmenuBox(
                        timeSigNum = timeSigNum,
                        timeSigDen = timeSigDen,
                        onSelect = { n, d ->
                            onChangeTimeSig(n, d)
                            showTimeSigSubmenu = false
                        }
                    )
                }

                if (showClickRouteSubmenu) {
                    Spacer(modifier = Modifier.height(8.dp))
                    RoutingSelectorRow(
                        label = "Saída Click:",
                        selectedMode = clickRouting,
                        onSelectMode = {
                            onChangeClickRouting(it)
                            showClickRouteSubmenu = false
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (b in 1..timeSigNum) {
                        val active = isMetronomePlaying && currentBeat == b
                        val isAccentedBeat1 = b == 1 && accentFirstBeat
                        val ledColor = when {
                            active && isAccentedBeat1 -> AccentAmber
                            active -> AccentGreen
                            else -> CardElevated
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(ledColor)
                                .border(
                                    1.5.dp,
                                    if (isAccentedBeat1) AccentAmber.copy(alpha = 0.7f) else BorderSubtle,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$b",
                                color = if (active) Color.Black else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallSquareButton("-1") { onChangeBpm(bpm - 1f) }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = String.format(Locale.US, "%.0f", bpm),
                                color = TextPrimary,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text("BPM", color = TextSecondary, fontSize = 10.sp)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        SmallSquareButton("+1") { onChangeBpm(bpm + 1f) }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val now = System.currentTimeMillis()
                                val recent = (tapTimes + now).filter { now - it < 2500L }.takeLast(4)
                                tapTimes = recent
                                if (recent.size >= 2) {
                                    val avgMs = (recent.last() - recent.first()).toFloat() / (recent.size - 1)
                                    if (avgMs > 180f) onChangeBpm(60000f / avgMs)
                                }
                            },
                            border = BorderStroke(1.dp, AccentCyan),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text("TAP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        Button(
                            onClick = onToggleMetronome,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isMetronomePlaying) AccentRed else AccentGreen,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (isMetronomePlaying) "PARAR" else "CLICK",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Vol. Click", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(68.dp))
                    Slider(
                        value = clickVolume,
                        onValueChange = onChangeClickVolume,
                        valueRange = 0f..1.3f,
                        colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(clickVolume * 100).toInt()}%",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.width(42.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showVsManagerSubmenu = !showVsManagerSubmenu }
                ) {
                    Text(
                        text = if (activeVsTrack == null && hasStageAudio) {
                            "GRAVAÇÃO VINCULADA NO PALCO"
                        } else {
                            "BACKING TRACK / VS"
                        },
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = activeStageAudioTitle ?: if (vsLibrary.isNotEmpty()) {
                            "Toque para escolher na lista (${vsLibrary.size})"
                        } else {
                            "Nenhum VS importado"
                        },
                        color = if (hasStageAudio) TextPrimary else AccentAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SubmenuPill(
                        text = "Lista (${vsLibrary.size})",
                        active = showVsManagerSubmenu,
                        activeColor = AccentGreen,
                        showArrow = true,
                        onClick = {
                            showVsManagerSubmenu = !showVsManagerSubmenu
                            showVsOptionsSubmenu = false
                        }
                    )
                    SubmenuPill(
                        text = "+ Importar",
                        active = false,
                        activeColor = AccentCyan,
                        onClick = onImportVs
                    )
                }
            }

            if (showVsManagerSubmenu) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B1115))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Biblioteca de VS (${vsLibrary.size})",
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Toque para carregar no Palco",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }

                    if (vsLibrary.isEmpty()) {
                        Text(
                            text = "Nenhum áudio importado ainda. Toque em + Importar acima.",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    } else {
                        val songsList = activeBand?.songs ?: emptyList()
                        vsLibrary.forEach { track ->
                            val isCurrent = track.id == activeVsTrack?.id
                            val isRenaming = renamingVsId == track.id
                            val isLinking = linkingVsId == track.id

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isCurrent) AccentGreen.copy(alpha = 0.14f) else CardElevated)
                                    .border(1.dp, if (isCurrent) AccentGreen else BorderSubtle, RoundedCornerShape(8.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                onSelectVsFromLibrary(track)
                                                showVsManagerSubmenu = false
                                            }
                                    ) {
                                        Text(
                                            text = track.title,
                                            color = if (isCurrent) AccentGreen else TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${StageStudioExtensions.formatDuration(track.durationSec)} • ${track.formatInfo}",
                                            color = TextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SubmenuPill(
                                            text = "Nome",
                                            active = isRenaming,
                                            activeColor = AccentCyan,
                                            onClick = {
                                                if (isRenaming) {
                                                    renamingVsId = null
                                                } else {
                                                    renamingVsId = track.id
                                                    renameVsDraft = track.title
                                                    linkingVsId = null
                                                }
                                            }
                                        )
                                        if (songsList.isNotEmpty()) {
                                            SubmenuPill(
                                                text = "Vincular",
                                                active = isLinking,
                                                activeColor = AccentAmber,
                                                onClick = {
                                                    linkingVsId = if (isLinking) null else track.id
                                                    renamingVsId = null
                                                }
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteVsTrack(track) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Excluir VS",
                                                tint = AccentRed,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                if (isRenaming) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = renameVsDraft,
                                            onValueChange = { renameVsDraft = it },
                                            singleLine = true,
                                            label = { Text("Novo nome do VS", fontSize = 11.sp) },
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = AccentCyan,
                                                unfocusedBorderColor = BorderSubtle,
                                                focusedTextColor = TextPrimary,
                                                unfocusedTextColor = TextPrimary
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Button(
                                            onClick = {
                                                onRenameVsTrack(track.id, renameVsDraft)
                                                renamingVsId = null
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text("OK", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }

                                if (isLinking) {
                                    Text("Vincular este VS a qual música?", color = AccentAmber, fontSize = 11.sp)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        songsList.forEach { s ->
                                            Surface(
                                                onClick = {
                                                    onLinkVsToSong(track.id, s.id)
                                                    linkingVsId = null
                                                    showVsManagerSubmenu = false
                                                },
                                                shape = RoundedCornerShape(6.dp),
                                                color = CardDark,
                                                border = BorderStroke(1.dp, AccentAmber)
                                            ) {
                                                Text(
                                                    text = s.title,
                                                    color = TextPrimary,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Slider(
                value = if (vsDurSec > 0f) vsPosSec.coerceIn(0f, vsDurSec) else 0f,
                onValueChange = { if (vsDurSec > 0f) onSeekVs(it) },
                valueRange = 0f..maxOf(1f, vsDurSec),
                enabled = hasStageAudio,
                colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(StageStudioExtensions.formatDuration(vsPosSec), color = TextSecondary, fontSize = 11.sp)
                if (countInRemaining > 0) {
                    Text(
                        text = "Contagem: $countInRemaining...",
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                Text(StageStudioExtensions.formatDuration(vsDurSec), color = TextSecondary, fontSize = 11.sp)
            }

            Spacer(modifier = Modifier.height(6.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onToggleVsPlay,
                    enabled = hasStageAudio,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isVsPlaying) AccentRed else AccentGreen,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (isVsPlaying) "PAUSAR VS" else "TOCAR VS",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                SubmenuPill(
                    text = if (syncLinkEnabled) "Link Click: ON" else "Link Click: OFF",
                    active = syncLinkEnabled,
                    activeColor = AccentCyan,
                    onClick = onToggleSyncLink
                )

                SubmenuPill(
                    text = "Count-In",
                    active = countInEnabled,
                    activeColor = AccentGreen,
                    onClick = onToggleCountIn
                )

                SubmenuPill(
                    text = if (loopEnabled) {
                        "Loop ${StageStudioExtensions.formatDuration(loopStartSec)}-${StageStudioExtensions.formatDuration(loopEndSec)}"
                    } else {
                        "Loop A-B"
                    },
                    active = loopEnabled,
                    activeColor = AccentAmber,
                    onClick = { if (hasStageAudio) onToggleLoop() }
                )

                val rateTag = String.format(Locale.US, "%.2fx", vsRate).replace(".00x", ".0x")
                SubmenuPill(
                    text = "${routeShortLabel(vsRouting)} • $rateTag",
                    active = showVsOptionsSubmenu,
                    activeColor = AccentCyan,
                    showArrow = true,
                    onClick = {
                        showVsOptionsSubmenu = !showVsOptionsSubmenu
                        showVsManagerSubmenu = false
                    }
                )
            }

            if (showVsOptionsSubmenu) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B1115))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RoutingSelectorRow(
                        label = "Saída VS:",
                        selectedMode = vsRouting,
                        onSelectMode = onChangeVsRouting
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Velocidade:", color = TextSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.85f, 0.90f, 0.95f, 1.0f).forEach { r ->
                                val selected = abs(vsRate - r) < 0.01f
                                Surface(
                                    onClick = { onChangeVsRate(r) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (selected) AccentCyan else CardElevated,
                                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%.2fx", r).replace(".00x", ".0x"),
                                        color = if (selected) Color.Black else TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vol. VS", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(68.dp))
                Slider(
                    value = vsVolume,
                    onValueChange = onChangeVsVolume,
                    valueRange = 0f..1.3f,
                    colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(vsVolume * 100).toInt()}%",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.width(42.dp),
                    textAlign = TextAlign.End
                )
            }
        }

        SpotifyReferenceCard(
            spotifyUrl = effectiveSpotifyUrl,
            sourceLabel = spotifySourceLabel,
            playerExpanded = spotifyPlayerExpanded,
            onTogglePlayerExpanded = onToggleSpotifyPlayerExpanded,
            onSaveSpotifyUrl = onSaveSpotifyUrl
        )

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LETRA & DEIXAS NO PALCO",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = activeSong?.title ?: "Nenhuma música selecionada",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isKaraokeEligible) {
                    Surface(
                        onClick = { karaokeMode = !karaokeMode },
                        shape = RoundedCornerShape(8.dp),
                        color = if (karaokeMode) AccentGreen else CardElevated
                    ) {
                        Text(
                            text = if (karaokeMode) "Karaokê ON" else "Texto Livre",
                            color = if (karaokeMode) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (activeSong == null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onGoToSetlist,
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Abrir Setlist para escolher ou criar música", color = AccentCyan)
                }
            } else {
                val sections = remember(activeSong.lyricsAndChords) {
                    StageParsers.extractSections(activeSong.lyricsAndChords)
                }
                if (sections.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sections.forEach { sec ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = AccentCyan.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = sec.label,
                                    color = AccentCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isKaraokeEligible && karaokeMode) {
                    val activeIdx = activeSong.syncedLines.indexOfLast { it.timeSec <= vsPosSec }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B1115))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Toque em qualquer verso para pular o áudio e o Click na hora:",
                            color = TextSecondary,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        activeSong.syncedLines.forEachIndexed { idx, line ->
                            val isCurrent = idx == activeIdx
                            Surface(
                                onClick = { onSeekVs(line.timeSec) },
                                shape = RoundedCornerShape(6.dp),
                                color = if (isCurrent) AccentGreen.copy(alpha = 0.16f) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = line.text,
                                        color = if (isCurrent) AccentGreen else TextPrimary.copy(alpha = 0.85f),
                                        fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Normal,
                                        fontSize = if (isCurrent) 16.sp else 14.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = StageStudioExtensions.formatDuration(line.timeSec),
                                        color = if (isCurrent) AccentGreen else TextSecondary.copy(alpha = 0.6f),
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val plainLines = remember(activeSong.lyricsAndChords) {
                        activeSong.lyricsAndChords.lines().filter { it.isNotBlank() }
                    }
                    if (plainLines.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B1115))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Sem letra cadastrada. Edite esta música no Setlist para buscar a letra online.",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B1115))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (hasStageAudio && vsDurSec > 1f) {
                                Text(
                                    text = "Toque em qualquer linha para pular proporcionalmente no áudio:",
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            } else if (activeSong.syncedLines.isNotEmpty()) {
                                Text(
                                    text = "Vincule um VS ou gravação para ativar o Karaokê sincronizado:",
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            plainLines.forEachIndexed { idx, lineText ->
                                val targetRatio = idx.toFloat() / maxOf(1, plainLines.size - 1).toFloat()
                                val targetSec = targetRatio * vsDurSec
                                Text(
                                    text = lineText,
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable {
                                            if (hasStageAudio && vsDurSec > 1f) {
                                                onSeekVs(targetSec)
                                            } else {
                                                onNotifyNoVsForLyricJump()
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SpotifyReferenceCard(
    spotifyUrl: String,
    sourceLabel: String,
    playerExpanded: Boolean,
    onTogglePlayerExpanded: () -> Unit,
    onSaveSpotifyUrl: (String) -> Unit
) {
    val context = LocalContext.current
    var editingUrl by remember { mutableStateOf(false) }
    var urlDraft by remember(spotifyUrl) { mutableStateOf(spotifyUrl) }

    val embedUrl = remember(spotifyUrl) { StageStudioExtensions.toSpotifyEmbedUrl(spotifyUrl) }
    val isCollection = remember(spotifyUrl) { isSpotifyCollectionUrl(spotifyUrl) }

    ConsoleCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SPOTIFY PLAYER & REFERÊNCIA",
                    color = AccentGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = sourceLabel,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (spotifyUrl.isNotBlank()) {
                    Surface(
                        onClick = { openSpotifyInApp(context, spotifyUrl) },
                        shape = RoundedCornerShape(8.dp),
                        color = AccentGreen.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AccentGreen)
                    ) {
                        Text(
                            text = "App Spotify",
                            color = AccentGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                SubmenuPill(
                    text = if (editingUrl) "Fechar" else if (spotifyUrl.isBlank()) "+ Link" else "Editar",
                    active = editingUrl,
                    activeColor = AccentCyan,
                    onClick = {
                        urlDraft = spotifyUrl
                        editingUrl = !editingUrl
                    }
                )
            }
        }

        if (editingUrl) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = urlDraft,
                onValueChange = { urlDraft = it },
                singleLine = true,
                label = { Text("Link da Música ou Playlist do Spotify", fontSize = 11.sp) },
                placeholder = { Text("https://open.spotify.com/playlist/... ou /track/...", fontSize = 11.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentGreen,
                    unfocusedBorderColor = BorderSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = {
                        onSaveSpotifyUrl(urlDraft)
                        editingUrl = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Salvar Link", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        if (embedUrl != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SubmenuPill(
                    text = if (playerExpanded) "Ocultar Player Embutido" else "Mostrar Player Aqui",
                    active = playerExpanded,
                    activeColor = AccentGreen,
                    showArrow = true,
                    onClick = onTogglePlayerExpanded
                )
                Text(
                    text = "Áudio de referência",
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }

            if (playerExpanded) {
                Spacer(modifier = Modifier.height(8.dp))
                val playerHeightDp = if (isCollection) 260.dp else 152.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(playerHeightDp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0A0F12))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                settings.userAgentString = settings.userAgentString + " StageReaper/1.0"
                                webChromeClient = object : WebChromeClient() {
                                    override fun onPermissionRequest(request: PermissionRequest?) {
                                        request?.grant(request.resources)
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: android.webkit.WebResourceRequest?
                                    ): Boolean {
                                        val target = request?.url?.toString() ?: return false
                                        if (target.startsWith("https://open.spotify.com/embed/")) {
                                            return false
                                        }
                                        openSpotifyInApp(ctx, target)
                                        return true
                                    }
                                }
                                tag = embedUrl
                                loadUrl(embedUrl)
                            }
                        },
                        update = { webView ->
                            if (webView.tag != embedUrl) {
                                webView.tag = embedUrl
                                webView.loadUrl(embedUrl)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeSignatureSubmenuBox(
    timeSigNum: Int,
    timeSigDen: Int,
    onSelect: (Int, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B1115))
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Fórmula de Compasso", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Tempos (1–16):", color = TextSecondary, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallSquareButton("-") { if (timeSigNum > 1) onSelect(timeSigNum - 1, timeSigDen) }
                Text("$timeSigNum", color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                SmallSquareButton("+") { if (timeSigNum < 16) onSelect(timeSigNum + 1, timeSigDen) }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Subdivisão:", color = TextSecondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(2, 4, 8, 16).forEach { den ->
                    val selected = timeSigDen == den
                    Surface(
                        onClick = { onSelect(timeSigNum, den) },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selected) AccentCyan else CardElevated,
                        border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                    ) {
                        Text(
                            text = "/$den",
                            color = if (selected) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MixerTab(
    hwStatus: HardwareRouteStatus,
    compGrDb: Float,
    masterVolume: Float,
    vsVolume: Float,
    vsRouting: Int,
    clickVolume: Float,
    clickRouting: Int,
    activePreset: String,
    inputGainDb: Float,
    eqLowDb: Float,
    eqMidDb: Float,
    eqHighDb: Float,
    hpfEnabled: Boolean,
    gateEnabled: Boolean,
    compEnabled: Boolean,
    limiterEnabled: Boolean,
    onChangeMasterVolume: (Float) -> Unit,
    onChangeVsVolume: (Float) -> Unit,
    onChangeVsRouting: (Int) -> Unit,
    onChangeClickVolume: (Float) -> Unit,
    onChangeClickRouting: (Int) -> Unit,
    onSelectPreset: (String) -> Unit,
    onChangeInputGain: (Float) -> Unit,
    onChangeEq: (Float, Float, Float) -> Unit,
    onChangeDynamics: (Boolean, Boolean, Boolean, Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("MIXER & ROTEAMENTO ESTÉREO", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    text = if (hwStatus.isUsbConnected) hwStatus.usbName else "Saída S25",
                    color = if (hwStatus.isUsbConnected) AccentGreen else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            VolumeSliderRow("Volume Master", masterVolume, AccentCyan, onChangeMasterVolume)
            VolumeSliderRow("Volume VS", vsVolume, AccentGreen, onChangeVsVolume)
            RoutingSelectorRow("Saída VS:", vsRouting, onChangeVsRouting)

            Spacer(modifier = Modifier.height(8.dp))

            VolumeSliderRow("Volume Click", clickVolume, AccentAmber, onChangeClickVolume)
            RoutingSelectorRow("Saída Click:", clickRouting, onChangeClickRouting)
        }

        ConsoleCard {
            Text("PRESETS DE ENTRADA", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Direto Momix", "Show In-Ear", "Mic S25", "Bateria Kit").forEach { preset ->
                    val selected = activePreset == preset
                    Surface(
                        onClick = { onSelectPreset(preset) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) AccentCyan else CardElevated,
                        border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                    ) {
                        Text(
                            text = preset,
                            color = if (selected) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            DbSliderRow("Ganho Entrada", inputGainDb, -18f..24f, AccentCyan, onChangeInputGain)
            DbSliderRow("Graves (100Hz)", eqLowDb, -12f..12f, AccentGreen) { onChangeEq(it, eqMidDb, eqHighDb) }
            DbSliderRow("Médios (1kHz)", eqMidDb, -12f..12f, AccentGreen) { onChangeEq(eqLowDb, it, eqHighDb) }
            DbSliderRow("Agudos (6kHz)", eqHighDb, -12f..12f, AccentGreen) { onChangeEq(eqLowDb, eqMidDb, it) }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("DINÂMICA & PROTEÇÃO", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (compEnabled) {
                    Text(
                        text = String.format(Locale.US, "GR: %.1f dB", compGrDb),
                        color = AccentAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToggleChip("HPF 80Hz", hpfEnabled, AccentCyan) {
                    onChangeDynamics(!hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
                }
                ToggleChip("Noise Gate", gateEnabled, AccentCyan) {
                    onChangeDynamics(hpfEnabled, !gateEnabled, compEnabled, limiterEnabled)
                }
                ToggleChip("Compressor", compEnabled, AccentAmber) {
                    onChangeDynamics(hpfEnabled, gateEnabled, !compEnabled, limiterEnabled)
                }
                ToggleChip("Limiter", limiterEnabled, AccentRed) {
                    onChangeDynamics(hpfEnabled, gateEnabled, compEnabled, !limiterEnabled)
                }
            }
        }
    }
}

@Composable
private fun SetlistTab(
    band: BandProfile?,
    activeSongId: String?,
    recordingsList: List<File>,
    onSelectSong: (SetlistSong) -> Unit,
    onQuickLoadVs: (SetlistSong) -> Unit,
    onQuickOpenSpotify: (SetlistSong) -> Unit,
    onSyncPlaylistNow: (String) -> Unit,
    onNewSong: () -> Unit,
    onOpenOnlineSearch: () -> Unit,
    onEditSong: (SetlistSong) -> Unit,
    onImportVs: () -> Unit
) {
    val context = LocalContext.current
    val songs = band?.songs ?: emptyList()
    val vsMap = remember(band?.vsLibrary) { (band?.vsLibrary ?: emptyList()).associateBy { it.id } }
    val recNamesSet = remember(recordingsList) { recordingsList.map { it.name }.toSet() }
    val bandPlaylistUrl = band?.spotifyPlaylistUrl?.trim().orEmpty()
    val hasBandCollection = isSpotifyCollectionUrl(bandPlaylistUrl)

    var searchQuery by remember { mutableStateOf("") }
    val filteredSongs = remember(songs, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) songs
        else songs.filter {
            it.title.lowercase(Locale.getDefault()).contains(q) ||
                it.artist.lowercase(Locale.getDefault()).contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SETLIST • ${band?.name ?: ""}",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${songs.size} músicas cadastradas",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onOpenOnlineSearch,
                    border = BorderStroke(1.dp, AccentGreen),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Online", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = onImportVs,
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    Text("+ VS", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }

                Button(
                    onClick = onNewSong,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Música", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }

        if (bandPlaylistUrl.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AccentGreen.copy(alpha = 0.12f))
                    .border(1.dp, AccentGreen.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Playlist Spotify da Banda vinculada",
                    color = AccentGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasBandCollection) {
                        Surface(
                            onClick = { onSyncPlaylistNow(bandPlaylistUrl) },
                            shape = RoundedCornerShape(6.dp),
                            color = AccentCyan.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, AccentCyan)
                        ) {
                            Text(
                                text = "Sincronizar",
                                color = AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = { openSpotifyInApp(context, bandPlaylistUrl) },
                        shape = RoundedCornerShape(6.dp),
                        color = AccentGreen
                    ) {
                        Text(
                            text = "Abrir Playlist",
                            color = Color.Black,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (songs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                placeholder = { Text("Filtrar músicas por nome ou artista...", color = TextSecondary, fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Limpar", tint = TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = BorderSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = CardDark,
                    unfocusedContainerColor = CardDark
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (songs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardDark)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Nenhuma música nesta banda ainda.",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Toque em \"Online\" para buscar uma música com letra automática, ou \"+ Música\" para criar do zero.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (filteredSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardDark)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Nenhuma música encontrada para \"$searchQuery\".", color = TextSecondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filteredSongs, key = { it.id }) { song ->
                    val isSelected = song.id == activeSongId
                    val linkedVs = song.vsTrackId?.let { vsMap[it] }
                    val hasLinkedRec = !song.linkedRecordingFileName.isNullOrBlank() &&
                        song.linkedRecordingFileName in recNamesSet
                    val hasSpotify = song.spotifyUrl.isNotBlank() || bandPlaylistUrl.isNotBlank()

                    Surface(
                        onClick = { onSelectSong(song) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) CardElevated else CardDark,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) AccentGreen else BorderSubtle
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.title.ifBlank { "Sem título" },
                                    color = if (isSelected) AccentGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = buildString {
                                    if (song.artist.isNotBlank()) append("${song.artist} • ")
                                    append("${song.bpm.toInt()} BPM (${song.timeSigNum}/${song.timeSigDen})")
                                    if (song.musicalKey.isNotBlank()) append(" • Tom ${song.musicalKey}")
                                }
                                Text(
                                    text = subtitle,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (linkedVs != null || hasLinkedRec || song.syncedLines.isNotEmpty() || song.spotifyUrl.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        if (linkedVs != null) {
                                            MiniBadge("VS: ${linkedVs.title}", AccentCyan)
                                        }
                                        if (hasLinkedRec) {
                                            MiniBadge("REC Vinculada", AccentAmber)
                                        }
                                        if (song.syncedLines.isNotEmpty()) {
                                            MiniBadge("Karaokê", AccentGreen)
                                        }
                                        if (song.spotifyUrl.isNotBlank()) {
                                            MiniBadge("Spotify", AccentGreen)
                                        }
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (linkedVs != null || hasLinkedRec) {
                                    IconButton(
                                        onClick = { onQuickLoadVs(song) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = "Carregar no Palco",
                                            tint = if (linkedVs != null) AccentCyan else AccentAmber,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (hasSpotify) {
                                    Surface(
                                        onClick = { onQuickOpenSpotify(song) },
                                        shape = RoundedCornerShape(6.dp),
                                        color = AccentGreen.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.6f))
                                    ) {
                                        Text(
                                            text = "S",
                                            color = AccentGreen,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = { onEditSong(song) }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Editar", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickOnlineSongDialog(
    onDismiss: () -> Unit,
    onAddSong: (SetlistSong) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<OnlineLyricsCandidate>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Adicionar Música Online", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    text = "Pesquise por nome da música ou artista para importar direto com letra e tempo Karaokê.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Ex: Iron Maiden The Trooper", fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentGreen,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (query.isNotBlank()) {
                                isSearching = true
                                errorMsg = null
                                scope.launch {
                                    when (val res = StageStudioExtensions.searchOnlineLyrics(query, "")) {
                                        is LyricsSearchResult.Error -> {
                                            errorMsg = res.message
                                            results = emptyList()
                                        }
                                        is LyricsSearchResult.Success -> {
                                            results = res.candidates
                                        }
                                    }
                                    isSearching = false
                                }
                            }
                        },
                        enabled = !isSearching && query.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (isSearching) "..." else "Buscar", fontWeight = FontWeight.Bold)
                    }
                }

                if (errorMsg != null) {
                    Text(errorMsg!!, color = AccentAmber, fontSize = 12.sp)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    results.forEach { cand ->
                        val synced = StageParsers.parseLrc(cand.syncedLyrics)
                        Surface(
                            onClick = {
                                val textBody = if (synced.isNotEmpty()) {
                                    synced.joinToString("\n") { it.text }
                                } else {
                                    cand.plainLyrics
                                }
                                onAddSong(
                                    SetlistSong(
                                        title = cand.trackName,
                                        artist = cand.artistName,
                                        lyricsAndChords = textBody,
                                        syncedLines = synced
                                    )
                                )
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = CardElevated,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cand.trackName, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(cand.artistName, color = TextSecondary, fontSize = 12.sp)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    if (synced.isNotEmpty()) {
                                        MiniBadge("Karaokê LRC", AccentGreen)
                                    } else {
                                        MiniBadge("Letra", AccentCyan)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("+ Adicionar", color = AccentGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AfinadorTab(
    detectedPitchHz: Float,
    inputEnabled: Boolean,
    tuningNotes: String,
    onEnableInput: () -> Unit
) {
    val pitchInfo = remember(detectedPitchHz) { StageParsers.analyzePitch(detectedPitchHz) }
    val inTune = pitchInfo != null && abs(pitchInfo.centsOff) <= 5f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("AFINADOR CROMÁTICO & BATERIA", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("A4 = 440 Hz", color = TextSecondary, fontSize = 11.sp)
            }

            if (!inputEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    onClick = onEnableInput,
                    shape = RoundedCornerShape(10.dp),
                    color = AccentAmber.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, AccentAmber)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Entrada de áudio está desligada",
                            color = AccentAmber,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "ATIVAR AGORA",
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AccentAmber)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height * 0.85f)
                    val radius = minOf(size.width * 0.42f, size.height * 0.72f)

                    drawArc(
                        color = BorderSubtle,
                        startAngle = 195f,
                        sweepAngle = 150f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
                    )

                    drawArc(
                        color = AccentGreen.copy(alpha = 0.45f),
                        startAngle = 262f,
                        sweepAngle = 16f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val cents = (pitchInfo?.centsOff ?: 0f).coerceIn(-50f, 50f)
                    val angleDeg = 270f + (cents / 50f) * 70f
                    val angleRad = Math.toRadians(angleDeg.toDouble())
                    val tip = Offset(
                        x = center.x + (radius * 0.88f * cos(angleRad)).toFloat(),
                        y = center.y + (radius * 0.88f * sin(angleRad)).toFloat()
                    )

                    drawLine(
                        color = when {
                            pitchInfo == null -> TextSecondary
                            inTune -> AccentGreen
                            else -> AccentAmber
                        },
                        start = center,
                        end = tip,
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 18.dp)
                ) {
                    Text(
                        text = pitchInfo?.noteName ?: "--",
                        color = when {
                            pitchInfo == null -> TextSecondary
                            inTune -> AccentGreen
                            else -> TextPrimary
                        },
                        fontSize = 46.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (pitchInfo != null) {
                            String.format(Locale.US, "%.1f Hz (%+.0f cents)", pitchInfo.frequencyHz, pitchInfo.centsOff)
                        } else {
                            if (inputEnabled) "Toque uma corda ou tambor..." else "Ative IN no topo para afinar"
                        },
                        color = if (inTune) AccentGreen else TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        ConsoleCard {
            Text("REFERÊNCIA DE AFINAÇÃO DE BATERIA", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(8.dp))
            val drumRefs = listOf(
                "Bumbo 22\"" to "55 - 65 Hz (A1 - C2)",
                "Surdo 16\"" to "73 - 87 Hz (D2 - F2)",
                "Tom 12\"" to "110 - 130 Hz (A2 - C3)",
                "Tom 10\"" to "146 - 174 Hz (D3 - F3)",
                "Caixa 14\"" to "185 - 220 Hz (F#3 - A3)"
            )
            drumRefs.forEach { (piece, freq) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(piece, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(freq, color = AccentGreen, fontSize = 13.sp)
                }
            }
            if (tuningNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Notas do Perfil: $tuningNotes", color = AccentAmber, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GravarTab(
    hwStatus: HardwareRouteStatus,
    inputEnabled: Boolean,
    isInStreamActive: Boolean,
    inputLevelDb: Float,
    isRecording: Boolean,
    recElapsedSec: Int,
    recIncludeInput: Boolean,
    recIncludeVs: Boolean,
    recIncludeClick: Boolean,
    recStereo: Boolean,
    recordings: List<File>,
    recordingsMeta: List<RecordingMeta>,
    bandSongs: List<SetlistSong>,
    onToggleIncludeInput: () -> Unit,
    onToggleIncludeVs: () -> Unit,
    onToggleIncludeClick: () -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onPlaybackStateChanged: (String?, Boolean) -> Unit,
    onToggleRecord: () -> Unit,
    onSaveRecordingMeta: (RecordingMeta) -> Unit,
    onPromoteRecordingToVs: (File, String) -> Unit,
    onOpenLinkedSongOnStage: (String) -> Unit,
    onDeleteRecording: (File) -> Unit
) {
    val context = LocalContext.current
    var playingFile by remember { mutableStateOf<File?>(null) }
    var isPlaybackPaused by remember { mutableStateOf(false) }
    var playbackPosMs by remember { mutableIntStateOf(0) }
    var playbackDurMs by remember { mutableIntStateOf(0) }
    var mediaPlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var editingMetaFile by remember { mutableStateOf<File?>(null) }

    val metaMap = remember(recordingsMeta) { recordingsMeta.associateBy { it.fileName } }

    fun releasePlayer() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        playingFile = null
        isPlaybackPaused = false
        playbackPosMs = 0
        playbackDurMs = 0
        onPlaybackStateChanged(null, false)
    }

    DisposableEffect(Unit) {
        onDispose {
            releasePlayer()
        }
    }

    LaunchedEffect(playingFile, isPlaybackPaused) {
        while (playingFile != null && !isPlaybackPaused) {
            val mp = mediaPlayer
            if (mp != null) {
                runCatching {
                    if (mp.isPlaying) {
                        playbackPosMs = mp.currentPosition
                        if (mp.duration > 0) playbackDurMs = mp.duration
                    }
                }
            }
            delay(80L)
        }
    }

    fun startOrTogglePlayback(file: File, displayTitle: String) {
        if (playingFile?.absolutePath == file.absolutePath && mediaPlayer != null) {
            val mp = mediaPlayer!!
            if (isPlaybackPaused) {
                mp.start()
                isPlaybackPaused = false
                onPlaybackStateChanged(displayTitle, true)
            } else {
                mp.pause()
                isPlaybackPaused = true
                onPlaybackStateChanged(displayTitle, false)
            }
            return
        }

        releasePlayer()
        try {
            val mp = android.media.MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
                setOnCompletionListener {
                    releasePlayer()
                }
            }
            mediaPlayer = mp
            playingFile = file
            isPlaybackPaused = false
            playbackPosMs = 0
            playbackDurMs = if (mp.duration > 0) mp.duration else estimateWavDurationMs(file)
            onPlaybackStateChanged(displayTitle, true)
        } catch (_: Exception) {
            releasePlayer()
        }
    }

    val normLevel = ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f)
    val signalColor = when {
        !inputEnabled || !isInStreamActive -> TextSecondary
        inputLevelDb > -3f -> AccentRed
        inputLevelDb > -12f -> AccentAmber
        else -> AccentGreen
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("GRAVADOR MULTIFONTE WAV", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    text = if (hwStatus.isUsbConnected) "USB: ${hwStatus.usbName}" else "Mic S25",
                    color = if (hwStatus.isUsbConnected) AccentGreen else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0B1115))
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (inputEnabled && isInStreamActive) "Sinal de Entrada (Live)" else "Entrada desligada (será ligada ao gravar se marcada)",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = if (inputEnabled && isInStreamActive) String.format(Locale.US, "%.1f dB", inputLevelDb) else "--",
                        color = signalColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CardElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (inputEnabled && isInStreamActive) normLevel else 0f)
                            .fillMaxHeight()
                            .background(signalColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text("Fontes de Áudio na Gravação:", color = TextSecondary, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToggleChip("Entrada (Momix/Mic)", recIncludeInput, AccentCyan) {
                    if (!isRecording) onToggleIncludeInput()
                }
                ToggleChip("Backing Track (VS)", recIncludeVs, AccentGreen) {
                    if (!isRecording) onToggleIncludeVs()
                }
                ToggleChip("Metrônomo (Click)", recIncludeClick, AccentAmber) {
                    if (!isRecording) onToggleIncludeClick()
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleChip("Estéreo 48kHz", recStereo, AccentCyan) { if (!isRecording) onToggleStereo(true) }
                ToggleChip("Mono 48kHz", !recStereo, AccentCyan) { if (!isRecording) onToggleStereo(false) }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = StageStudioExtensions.formatDuration(recElapsedSec.toFloat()),
                        color = if (isRecording) AccentRed else TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (isRecording) "GRAVANDO AO VIVO..." else "Pronto para gravar",
                        color = if (isRecording) AccentRed else TextSecondary,
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = onToggleRecord,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) AccentRed else AccentGreen,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = if (isRecording) "PARAR E SALVAR" else "GRAVAR",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        ConsoleCard {
            Text("GRAVAÇÕES SALVAS (${recordings.size})", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(8.dp))
            if (recordings.isEmpty()) {
                Text("Nenhuma gravação ainda.", color = TextSecondary, fontSize = 13.sp)
            } else {
                recordings.forEach { file ->
                    val meta = metaMap[file.name]
                    val displayTitle = meta?.customTitle?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
                    val isCurrent = playingFile?.absolutePath == file.absolutePath
                    val isActivelyPlaying = isCurrent && !isPlaybackPaused
                    val fileDurMs = remember(file.absolutePath, file.length()) { estimateWavDurationMs(file) }
                    val currentDurMs = if (isCurrent && playbackDurMs > 0) playbackDurMs else fileDurMs
                    val currentPosMs = if (isCurrent) playbackPosMs.coerceIn(0, maxOf(1, currentDurMs)) else 0

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardElevated)
                            .border(
                                1.dp,
                                if (isCurrent) AccentGreen else BorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayTitle,
                                    color = if (isCurrent) AccentGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sizeKb = file.length() / 1024L
                                Text(
                                    text = "${StageStudioExtensions.formatDuration(currentDurMs / 1000f)} • ${sizeKb} KB • ${file.name}",
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!meta?.linkedSongTitle.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    MiniBadge("Vinculada: ${meta!!.linkedSongTitle}", AccentGreen)
                                }
                                if (!meta?.notes.isNullOrBlank()) {
                                    Text(
                                        text = meta!!.notes,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { editingMetaFile = file }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Editar info", tint = AccentCyan)
                                }
                                IconButton(onClick = {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/wav"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Compartilhar Gravação WAV"))
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = AccentGreen)
                                }
                                IconButton(onClick = {
                                    if (isCurrent) releasePlayer()
                                    onDeleteRecording(file)
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = AccentRed)
                                }
                            }
                        }

                        if (currentDurMs > 0) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Slider(
                                    value = currentPosMs.toFloat(),
                                    onValueChange = { newMs ->
                                        if (isCurrent && mediaPlayer != null) {
                                            playbackPosMs = newMs.toInt()
                                            runCatching { mediaPlayer?.seekTo(newMs.toInt()) }
                                        }
                                    },
                                    valueRange = 0f..maxOf(1f, currentDurMs.toFloat()),
                                    enabled = isCurrent,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentGreen,
                                        activeTrackColor = AccentGreen,
                                        inactiveTrackColor = BorderSubtle
                                    ),
                                    modifier = Modifier.height(24.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = StageStudioExtensions.formatDuration(currentPosMs / 1000f),
                                        color = if (isCurrent) AccentGreen else TextSecondary,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = StageStudioExtensions.formatDuration(currentDurMs / 1000f),
                                        color = TextSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = { startOrTogglePlayback(file, displayTitle) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isActivelyPlaying) AccentAmber.copy(alpha = 0.2f) else AccentCyan.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, if (isActivelyPlaying) AccentAmber else AccentCyan)
                            ) {
                                Text(
                                    text = when {
                                        isActivelyPlaying -> "Pausar"
                                        isCurrent && isPlaybackPaused -> "Continuar"
                                        else -> "Ouvir"
                                    },
                                    color = if (isActivelyPlaying) AccentAmber else AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }

                            if (isCurrent) {
                                Surface(
                                    onClick = { releasePlayer() },
                                    shape = RoundedCornerShape(8.dp),
                                    color = AccentRed.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = "Parar",
                                        color = AccentRed,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = { onPromoteRecordingToVs(file, displayTitle) },
                                shape = RoundedCornerShape(8.dp),
                                color = AccentGreen.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, AccentGreen)
                            ) {
                                Text(
                                    text = "Usar como VS",
                                    color = AccentGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }

                            if (!meta?.linkedSongId.isNullOrBlank()) {
                                Surface(
                                    onClick = { onOpenLinkedSongOnStage(meta!!.linkedSongId!!) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = AccentAmber.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, AccentAmber)
                                ) {
                                    Text(
                                        text = "Abrir no Palco",
                                        color = AccentAmber,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingMetaFile != null) {
        val targetFile = editingMetaFile!!
        val existingMeta = metaMap[targetFile.name]
        RecordingMetaEditorDialog(
            file = targetFile,
            initialMeta = existingMeta,
            bandSongs = bandSongs,
            onDismiss = { editingMetaFile = null },
            onSave = { updatedMeta ->
                onSaveRecordingMeta(updatedMeta)
                editingMetaFile = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingMetaEditorDialog(
    file: File,
    initialMeta: RecordingMeta?,
    bandSongs: List<SetlistSong>,
    onDismiss: () -> Unit,
    onSave: (RecordingMeta) -> Unit
) {
    var customTitle by remember { mutableStateOf(initialMeta?.customTitle ?: file.nameWithoutExtension) }
    var notes by remember { mutableStateOf(initialMeta?.notes ?: "") }
    var linkedSongId by remember { mutableStateOf(initialMeta?.linkedSongId) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Detalhes da Gravação", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Arquivo: ${file.name}", color = TextSecondary, fontSize = 11.sp)

                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text("Título da Gravação / Take") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (bandSongs.isNotEmpty()) {
                    Text("Vincular à Música do Setlist (ou deixe em Auto):", color = TextSecondary, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = { linkedSongId = null },
                            shape = RoundedCornerShape(8.dp),
                            color = if (linkedSongId == null) AccentCyan else CardElevated,
                            border = BorderStroke(1.dp, if (linkedSongId == null) AccentCyan else BorderSubtle)
                        ) {
                            Text(
                                text = "Auto pelo nome",
                                color = if (linkedSongId == null) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        bandSongs.forEach { song ->
                            val selected = linkedSongId == song.id
                            Surface(
                                onClick = { linkedSongId = song.id },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) AccentGreen else CardElevated,
                                border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                            ) {
                                Text(
                                    text = song.title,
                                    color = if (selected) Color.Black else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Anotações (ex: Ensaio 26/11, ajustar prato, take 2)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancelar", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val chosenSong = bandSongs.firstOrNull { it.id == linkedSongId }
                            onSave(
                                RecordingMeta(
                                    fileName = file.name,
                                    customTitle = customTitle.trim().ifBlank { file.nameWithoutExtension },
                                    notes = notes.trim(),
                                    linkedSongId = chosenSong?.id,
                                    linkedSongTitle = chosenSong?.title ?: ""
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black)
                    ) {
                        Text("Salvar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableDialog(
    release: AppReleaseInfo,
    currentVersion: String,
    isDownloading: Boolean,
    downloadProgress: Int,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.5.dp, AccentGreen),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Atualização Disponível!",
                    color = AccentGreen,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Versão instalada: v$currentVersion  →  Nova: v${release.versionName}",
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (release.releaseNotes.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0B1115))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = release.releaseNotes,
                            color = TextPrimary,
                            fontSize = 12.sp
                        )
                    }
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                            color = AccentGreen,
                            trackColor = CardElevated,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Baixando APK: $downloadProgress%",
                            color = AccentCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (!isDownloading) {
                        TextButton(onClick = onDismiss) {
                            Text("Depois", color = TextSecondary)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onStartDownload,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black)
                        ) {
                            Text("Baixar e Instalar", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileAndBackupDialog(
    profile: UserProfile,
    splashEnabled: Boolean,
    currentVersionName: String,
    isCheckingUpdate: Boolean,
    updateStatusMessage: String?,
    onCheckForUpdates: () -> Unit,
    onToggleSplash: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (UserProfile) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(profile.name) }
    var instrument by remember { mutableStateOf(profile.instrument) }
    var tuningNotes by remember { mutableStateOf(profile.tuningNotes) }
    var photoBase64 by remember { mutableStateOf(profile.photoBase64) }

    val avatarPreview = remember(photoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(photoBase64)
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val encoded = StageStudioExtensions.encodeUriImageToBase64(context, uri)
            if (encoded != null) {
                photoBase64 = encoded
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Perfil & Backup", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 18.sp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(CardElevated)
                            .border(1.5.dp, AccentCyan, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarPreview != null) {
                            Image(
                                bitmap = avatarPreview,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("FOTO", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { pickPhotoLauncher.launch("image/*") },
                            border = BorderStroke(1.dp, AccentCyan),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Escolher Foto de Perfil", color = AccentCyan, fontSize = 12.sp)
                        }
                        if (photoBase64 != null) {
                            Text(
                                text = "Remover foto",
                                color = AccentRed,
                                fontSize = 11.sp,
                                modifier = Modifier.clickable { photoBase64 = null }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Seu Nome (Opcional)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instrument,
                    onValueChange = { instrument = it },
                    label = { Text("Instrumento (ex: Bateria / Voz / Guitarra)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tuningNotes,
                    onValueChange = { tuningNotes = it },
                    label = { Text("Notas de Afinação / Kit") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardElevated)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Abertura Animada & Riff", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Exibir logo e som de guitarra ao abrir", color = TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = splashEnabled,
                        onCheckedChange = onToggleSplash,
                        colors = SwitchDefaults.colors(checkedThumbColor = AccentGreen, checkedTrackColor = AccentGreen.copy(alpha = 0.4f))
                    )
                }

                HorizontalDivider(color = BorderSubtle)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Atualização do App (v$currentVersionName)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        if (updateStatusMessage != null) {
                            Text(updateStatusMessage, color = AccentCyan, fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        enabled = !isCheckingUpdate,
                        border = BorderStroke(1.dp, AccentGreen),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isCheckingUpdate) "..." else "Verificar", color = AccentGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                HorizontalDivider(color = BorderSubtle)
                Text("Backup Completo (.JSON)", color = TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onExportJson,
                        border = BorderStroke(1.dp, AccentCyan),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Exportar", color = AccentCyan, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onImportJson,
                        border = BorderStroke(1.dp, AccentGreen),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Restaurar", color = AccentGreen, fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                UserProfile(
                                    name = name.trim(),
                                    instrument = instrument.trim(),
                                    tuningNotes = tuningNotes.trim(),
                                    photoBase64 = photoBase64
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black)
                    ) {
                        Text("Salvar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BandsManagerDialog(
    bands: List<BandProfile>,
    activeBandId: String,
    onDismiss: () -> Unit,
    onSelectBand: (String) -> Unit,
    onCreateBand: (String, String?, String) -> Unit,
    onUpdateBandLogo: (String, String?) -> Unit,
    onUpdateBandPlaylist: (String, String) -> Unit,
    onDeleteBand: (String) -> Unit
) {
    val context = LocalContext.current
    var newBandName by remember { mutableStateOf("") }
    var newBandLogoBase64 by remember { mutableStateOf<String?>(null) }
    var newBandPlaylistUrl by remember { mutableStateOf("") }
    var targetLogoBandId by remember { mutableStateOf<String?>(null) }
    var editingPlaylistBandId by remember { mutableStateOf<String?>(null) }
    var playlistDraft by remember { mutableStateOf("") }

    val newLogoPreview = remember(newBandLogoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(newBandLogoBase64)
    }

    val pickNewBandLogoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val encoded = StageStudioExtensions.encodeUriImageToBase64(context, uri)
            if (encoded != null) {
                newBandLogoBase64 = encoded
            }
        }
    }

    val pickExistingBandLogoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val bandId = targetLogoBandId
        if (uri != null && bandId != null) {
            val encoded = StageStudioExtensions.encodeUriImageToBase64(context, uri)
            if (encoded != null) {
                onUpdateBandLogo(bandId, encoded)
            }
        }
        targetLogoBandId = null
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Minhas Bandas", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 18.sp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardElevated)
                            .border(1.dp, AccentGreen, RoundedCornerShape(10.dp))
                            .clickable { pickNewBandLogoLauncher.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        if (newLogoPreview != null) {
                            Image(
                                bitmap = newLogoPreview,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("LOGO", color = AccentGreen, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedTextField(
                        value = newBandName,
                        onValueChange = { newBandName = it },
                        placeholder = { Text("Nome da nova banda...") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentGreen,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newBandName.isNotBlank()) {
                                onCreateBand(newBandName, newBandLogoBase64, newBandPlaylistUrl)
                                newBandName = ""
                                newBandLogoBase64 = null
                                newBandPlaylistUrl = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Criar", fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedTextField(
                    value = newBandPlaylistUrl,
                    onValueChange = { newBandPlaylistUrl = it },
                    label = { Text("Link da Playlist Spotify da Banda (Opcional)", fontSize = 11.sp) },
                    placeholder = { Text("https://open.spotify.com/playlist/...", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentGreen,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                bands.forEach { band ->
                    val selected = band.id == activeBandId
                    val logoBmp = remember(band.logoBase64) {
                        StageStudioExtensions.decodeBase64ToImageBitmap(band.logoBase64)
                    }
                    val isEditingPlaylist = editingPlaylistBandId == band.id

                    Surface(
                        onClick = { onSelectBand(band.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) CardElevated else BgDark,
                        border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(CardDark)
                                            .border(1.dp, AccentGreen.copy(alpha = 0.7f), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (logoBmp != null) {
                                            Image(
                                                bitmap = logoBmp,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = band.name.take(2).uppercase(),
                                                color = AccentGreen,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = band.name,
                                            color = if (selected) AccentGreen else TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = "${band.songs.size} músicas • ${band.vsLibrary.size} VS",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        onClick = {
                                            if (isEditingPlaylist) {
                                                editingPlaylistBandId = null
                                            } else {
                                                editingPlaylistBandId = band.id
                                                playlistDraft = band.spotifyPlaylistUrl
                                            }
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (band.spotifyPlaylistUrl.isNotBlank()) AccentGreen.copy(alpha = 0.16f) else CardDark,
                                        border = BorderStroke(1.dp, if (band.spotifyPlaylistUrl.isNotBlank()) AccentGreen else BorderSubtle)
                                    ) {
                                        Text(
                                            text = "Spotify",
                                            color = if (band.spotifyPlaylistUrl.isNotBlank()) AccentGreen else TextSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            targetLogoBandId = band.id
                                            pickExistingBandLogoLauncher.launch("image/*")
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        color = CardDark,
                                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = "Logo",
                                            color = AccentCyan,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteBand(band.id) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remover banda", tint = AccentRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            if (isEditingPlaylist) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = playlistDraft,
                                        onValueChange = { playlistDraft = it },
                                        singleLine = true,
                                        label = { Text("Link Playlist Spotify", fontSize = 11.sp) },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = AccentGreen,
                                            unfocusedBorderColor = BorderSubtle,
                                            focusedTextColor = TextPrimary,
                                            unfocusedTextColor = TextPrimary
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            onUpdateBandPlaylist(band.id, playlistDraft)
                                            editingPlaylistBandId = null
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text("OK", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Fechar", color = TextSecondary) }
                }
            }
        }
    }
}

@Composable
private fun HardwareStatusDialog(
    hwStatus: HardwareRouteStatus,
    inputEnabled: Boolean,
    outputEnabled: Boolean,
    isInStreamActive: Boolean,
    isOutStreamActive: Boolean,
    clickRouting: Int,
    vsRouting: Int,
    onToggleInput: () -> Unit,
    onToggleOutput: () -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit
) {
    val inRate = if (NativeAudioBridge.isLoaded) NativeAudioBridge.getInputSampleRate() else 0
    val outRate = if (NativeAudioBridge.isLoaded) NativeAudioBridge.getOutputSampleRate() else 0

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Áudio & Hardware (Oboe C++)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 17.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onToggleInput,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (inputEnabled) AccentCyan else CardElevated,
                            contentColor = if (inputEnabled) Color.Black else TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (inputEnabled) "Entrada: ON" else "Entrada: OFF", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = onToggleOutput,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (outputEnabled) AccentGreen else AccentRed,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (outputEnabled) "Saída: ON" else "Saída: MUDO", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Text(
                    text = "Stream Entrada: ${if (!inputEnabled) "Desligado" else if (isInStreamActive) "ATIVO ($inRate Hz)" else "Inativo — toque em Reescanear"}",
                    color = if (!inputEnabled) TextSecondary else if (isInStreamActive) AccentCyan else AccentAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Stream Saída: ${if (!outputEnabled) "Mutado" else if (isOutStreamActive) "ATIVO ($outRate Hz)" else "Inativo — toque em Reescanear"}",
                    color = if (!outputEnabled) AccentRed else if (isOutStreamActive) AccentGreen else AccentAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    text = if (hwStatus.isUsbConnected) "Interface USB: ${hwStatus.usbName}" else "Usando Microfone / Saída do Galaxy S25",
                    color = if (hwStatus.isUsbConnected) AccentGreen else AccentAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text("Rota Entrada: ${hwStatus.inputLabel}", color = TextPrimary, fontSize = 13.sp)
                Text("Rota Saída: ${hwStatus.outputLabel}", color = TextPrimary, fontSize = 13.sp)
                Text("Click: ${routeShortLabel(clickRouting)} | VS: ${routeShortLabel(vsRouting)}", color = TextSecondary, fontSize = 12.sp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = onRescan,
                        border = BorderStroke(1.dp, AccentCyan)
                    ) {
                        Text("Reescanear", color = AccentCyan)
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black)
                    ) {
                        Text("OK", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongEditorDialog(
    song: SetlistSong,
    isNew: Boolean,
    vsLibrary: List<VsTrackItem>,
    recordings: List<File>,
    recordingsMeta: List<RecordingMeta>,
    onImportVs: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (SetlistSong) -> Unit
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var bpmText by remember { mutableStateOf(song.bpm.toInt().toString()) }
    var timeSigNum by remember { mutableIntStateOf(song.timeSigNum) }
    var timeSigDen by remember { mutableIntStateOf(song.timeSigDen) }
    var musicalKey by remember { mutableStateOf(song.musicalKey) }
    var spotifyUrl by remember { mutableStateOf(song.spotifyUrl) }
    var selectedVsId by remember(song.vsTrackId) { mutableStateOf(song.vsTrackId) }
    var selectedRecFileName by remember(song.linkedRecordingFileName) { mutableStateOf(song.linkedRecordingFileName) }
    var lyrics by remember { mutableStateOf(song.lyricsAndChords) }
    var syncedLines by remember { mutableStateOf(song.syncedLines) }

    val metaMap = remember(recordingsMeta) { recordingsMeta.associateBy { it.fileName } }

    var isSearchingLyrics by remember { mutableStateOf(false) }
    var lyricsCandidates by remember { mutableStateOf<List<OnlineLyricsCandidate>>(emptyList()) }
    var lyricsStatusMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isNew) "Nova Música" else "Editar Música",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    if (onDelete != null) {
                        TextButton(onClick = onDelete) {
                            Text("Excluir", color = AccentRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nome da Música") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Artista / Banda Original") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bpmText,
                        onValueChange = { bpmText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("BPM") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = musicalKey,
                        onValueChange = { musicalKey = it },
                        label = { Text("Tom (ex: Am)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Compasso:", color = TextSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2 to 4, 3 to 4, 4 to 4, 5 to 4, 6 to 8, 7 to 8).forEach { (n, d) ->
                            val selected = timeSigNum == n && timeSigDen == d
                            Surface(
                                onClick = { timeSigNum = n; timeSigDen = d },
                                shape = RoundedCornerShape(6.dp),
                                color = if (selected) AccentCyan else CardElevated
                            ) {
                                Text(
                                    text = "$n/$d",
                                    color = if (selected) Color.Black else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = spotifyUrl,
                    onValueChange = { spotifyUrl = it },
                    label = { Text("Link da Música no Spotify (Opcional)") },
                    placeholder = { Text("https://open.spotify.com/track/...", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentGreen,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Backing Track / VS:", color = TextSecondary, fontSize = 13.sp)
                    OutlinedButton(
                        onClick = onImportVs,
                        border = BorderStroke(1.dp, AccentCyan),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("+ Importar Áudio", color = AccentCyan, fontSize = 11.sp)
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = { selectedVsId = null },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selectedVsId == null) AccentCyan else CardElevated
                    ) {
                        Text(
                            text = "Sem VS",
                            color = if (selectedVsId == null) Color.Black else TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    vsLibrary.forEach { vs ->
                        val selected = selectedVsId == vs.id
                        Surface(
                            onClick = {
                                selectedVsId = vs.id
                                selectedRecFileName = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) AccentGreen else CardElevated
                        ) {
                            Text(
                                text = vs.title,
                                color = if (selected) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                if (recordings.isNotEmpty()) {
                    Text("Ou vincular Gravação WAV:", color = TextSecondary, fontSize = 13.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = { selectedRecFileName = null },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedRecFileName == null) AccentCyan else CardElevated
                        ) {
                            Text(
                                text = "Nenhuma REC",
                                color = if (selectedRecFileName == null) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        recordings.forEach { recFile ->
                            val selected = selectedRecFileName == recFile.name
                            val label = metaMap[recFile.name]?.customTitle?.takeIf { it.isNotBlank() }
                                ?: recFile.nameWithoutExtension
                            Surface(
                                onClick = {
                                    selectedRecFileName = recFile.name
                                    selectedVsId = null
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) AccentAmber else CardElevated
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.Black else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Letra & Deixas:", color = TextSecondary, fontSize = 13.sp)
                    Button(
                        onClick = {
                            if (title.isNotBlank()) {
                                isSearchingLyrics = true
                                lyricsStatusMsg = null
                                scope.launch {
                                    when (val res = StageStudioExtensions.searchOnlineLyrics(title, artist)) {
                                        is LyricsSearchResult.Error -> {
                                            lyricsStatusMsg = res.message
                                            lyricsCandidates = emptyList()
                                        }
                                        is LyricsSearchResult.Success -> {
                                            lyricsCandidates = res.candidates
                                            lyricsStatusMsg = "Toque em uma opção abaixo:"
                                        }
                                    }
                                    isSearchingLyrics = false
                                }
                            }
                        },
                        enabled = !isSearchingLyrics && title.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isSearchingLyrics) "Buscando..." else "Buscar Letra Online",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }

                if (lyricsStatusMsg != null) {
                    Text(lyricsStatusMsg!!, color = AccentAmber, fontSize = 11.sp)
                }

                if (lyricsCandidates.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgDark)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        lyricsCandidates.forEach { cand ->
                            val parsedLrc = StageParsers.parseLrc(cand.syncedLyrics)
                            Surface(
                                onClick = {
                                    if (parsedLrc.isNotEmpty()) {
                                        syncedLines = parsedLrc
                                        lyrics = parsedLrc.joinToString("\n") { it.text }
                                    } else {
                                        syncedLines = emptyList()
                                        lyrics = cand.plainLyrics
                                    }
                                    if (artist.isBlank()) artist = cand.artistName
                                    lyricsCandidates = emptyList()
                                    lyricsStatusMsg = if (parsedLrc.isNotEmpty()) {
                                        "Letra Karaokê sincronizada aplicada!"
                                    } else {
                                        "Letra aplicada!"
                                    }
                                },
                                shape = RoundedCornerShape(6.dp),
                                color = CardElevated
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${cand.trackName} - ${cand.artistName}",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (parsedLrc.isNotEmpty()) {
                                        MiniBadge("Karaokê LRC", AccentGreen)
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = lyrics,
                    onValueChange = {
                        lyrics = it
                        if (syncedLines.isNotEmpty()) {
                            val newRawLines = it.lines()
                            if (newRawLines.size == syncedLines.size) {
                                syncedLines = syncedLines.mapIndexed { idx, oldLine ->
                                    oldLine.copy(text = newRawLines[idx])
                                }
                            } else {
                                syncedLines = emptyList()
                            }
                        }
                    },
                    label = { Text("Letra / Cifra / Estrutura ([Intro], [Refrão], etc.)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val parsedBpm = (bpmText.toFloatOrNull() ?: 120f).coerceIn(30f, 300f)
                            onSave(
                                song.copy(
                                    title = title.trim().ifBlank { "Nova Música" },
                                    artist = artist.trim(),
                                    bpm = parsedBpm,
                                    timeSigNum = timeSigNum,
                                    timeSigDen = timeSigDen,
                                    musicalKey = musicalKey.trim(),
                                    spotifyUrl = spotifyUrl.trim(),
                                    vsTrackId = selectedVsId,
                                    linkedRecordingFileName = selectedRecFileName,
                                    lyricsAndChords = lyrics,
                                    syncedLines = syncedLines
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black)
                    ) {
                        Text("Salvar Música", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp),
        content = content
    )
}

@Composable
private fun SubmenuPill(
    text: String,
    active: Boolean,
    activeColor: Color,
    showArrow: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) activeColor.copy(alpha = 0.2f) else CardElevated,
        border = BorderStroke(1.dp, if (active) activeColor else BorderSubtle)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Text(
                text = text,
                color = if (active) activeColor else TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
            if (showArrow) {
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = if (active) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (active) activeColor else TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun SmallSquareButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = CardElevated,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Box(
            modifier = Modifier.size(36.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(label, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun RoutingSelectorRow(
    label: String,
    selectedMode: Int,
    onSelectMode: (Int) -> Unit
) {
    val options = listOf(
        NativeAudioBridge.ROUTE_L to "L (Esq)",
        NativeAudioBridge.ROUTE_R to "R (Dir)",
        NativeAudioBridge.ROUTE_LR to "L+R",
        NativeAudioBridge.ROUTE_MUTE to "Mudo"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextSecondary, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            options.forEach { (mode, title) ->
                val selected = selectedMode == mode
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) AccentCyan else CardElevated,
                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                ) {
                    Text(
                        text = title,
                        color = if (selected) Color.Black else TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VolumeSliderRow(
    label: String,
    value: Float,
    color: Color,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(96.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1.4f,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${(value * 100).toInt()}%",
            color = TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.width(42.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun DbSliderRow(
    label: String,
    valueDb: Float,
    range: ClosedFloatingPointRange<Float>,
    color: Color,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(96.dp))
        Slider(
            value = valueDb,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = String.format(Locale.US, "%+.0fdB", valueDb),
            color = TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.width(44.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun ToggleChip(
    label: String,
    active: Boolean,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) color.copy(alpha = 0.2f) else CardElevated,
        border = BorderStroke(1.dp, if (active) color else BorderSubtle)
    ) {
        Text(
            text = label,
            color = if (active) color else TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.16f)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun StageBottomNavBar(
    selectedIndex: Int,
    compact: Boolean,
    onSelectTab: (Int) -> Unit
) {
    val tabs = listOf("Palco", "Mixer", "Setlist", "Afinador", "Gravar", "Vídeo")
    Surface(
        color = CardDark,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 6.dp, vertical = if (compact) 4.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    val selected = idx == selectedIndex
                    Surface(
                        onClick = { onSelectTab(idx) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) AccentCyan.copy(alpha = 0.18f) else Color.Transparent,
                        border = BorderStroke(1.dp, if (selected) AccentCyan else Color.Transparent),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = if (compact) 6.dp else 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (selected) AccentCyan else TextSecondary,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                fontSize = if (compact) 11.sp else 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
