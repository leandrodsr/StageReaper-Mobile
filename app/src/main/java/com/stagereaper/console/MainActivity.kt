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
import android.view.View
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        .relinkMissingFiles(context)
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
            scope.launch {
                try {
                    val restored = withContext(Dispatchers.IO) {
                        val raw = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()?.use { it.readText() }
                        StageWorkspace.fromJsonString(raw).relinkMissingFiles(context)
                    }
                    updateWorkspace(restored)
                    val totalSongs = restored.bands.sumOf { it.songs.size }
                    val totalVs = restored.bands.sumOf { it.vsLibrary.size }
                    statusToastBanner = "Backup restaurado: ${restored.bands.size} banda(s), $totalSongs músicas, $totalVs VS!"
                } catch (_: Exception) {
                    statusToastBanner = "Arquivo JSON inválido."
                }
            }
        }
    }

    val startRecAction = {
        val started = StageStudioExtensions.startRecording(
            context = context,
            includeInput = recIncludeInput,
            includeVs = recIncludeVs,
            includeClick = recIncludeClick,
            stereo = recStereo,
            bandName = activeBand?.name,
            songTitle = activeSong?.title
        )
        if (started != null) {
            isRecording = true
            recElapsedSec = 0
            recordingJob = scope.launch {
                while (isRecording) {
                    delay(1000L)
                    recElapsedSec++
                }
            }
            statusToastBanner = "Gravando áudio ao vivo..."
        } else {
            statusToastBanner = "Falha ao iniciar gravação WAV."
        }
    }

    val stopRecAction = {
        stopAndSaveRecordingNow()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = BgDark,
            topBar = {
                StageHeaderBar(
                    bandName = activeBand?.name ?: "Sem Banda",
                    userName = workspace.userProfile.displayName,
                    isUsb = hwStatus.isUsbConnected,
                    isOutActive = isOutStreamActive,
                    isInActive = isInStreamActive,
                    keepScreenOn = keepScreenOn,
                    onToggleKeepScreenOn = {
                        keepScreenOn = !keepScreenOn
                        statusToastBanner = if (keepScreenOn) {
                            "Modo Palco: tela sempre acesa"
                        } else {
                            "Modo Palco desativado"
                        }
                    },
                    onOpenProfile = { showProfileDialog = true },
                    onOpenBands = { showBandsDialog = true },
                    onOpenHardware = {
                        hwStatus = StageStudioExtensions.inspectHardware(context)
                        showHardwareDialog = true
                    },
                    onExitApp = onExitApp
                )
            },
            bottomBar = {
                StageBottomNavBar(
                    currentTab = currentTab,
                    isRecording = isRecording,
                    isVideoRecording = isVideoRecordingActive,
                    onSelectTab = { currentTab = it }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (availableUpdate != null) {
                    val rel = availableUpdate!!
                    Surface(
                        color = AccentAmber.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Atualização v${rel.versionName} disponível!",
                                    color = AccentAmber,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = if (isDownloadingUpdate) {
                                        "Baixando APK... $updateDownloadProgress%"
                                    } else {
                                        "Toque para baixar e instalar sem perder suas bandas"
                                    },
                                    color = TextPrimary,
                                    fontSize = 11.sp
                                )
                            }
                            if (!isDownloadingUpdate) {
                                Button(
                                    onClick = {
                                        isDownloadingUpdate = true
                                        updateDownloadProgress = 0
                                        scope.launch {
                                            val err = StageAutoUpdater.downloadAndInstallApk(
                                                context = context,
                                                release = rel,
                                                onProgress = { pct -> updateDownloadProgress = pct }
                                            )
                                            isDownloadingUpdate = false
                                            if (err != null) {
                                                statusToastBanner = err
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AccentAmber,
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Atualizar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                if (statusToastBanner != null) {
                    Surface(
                        color = AccentCyan.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = statusToastBanner!!,
                                color = AccentCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "OK",
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { statusToastBanner = null }
                                    .padding(start = 8.dp)
                            )
                        }
                    }
                }

                when (currentTab) {
                    0 -> PalcoTabScreen(
                        activeBand = activeBand,
                        activeSong = activeSong,
                        activeVsTrack = activeVsTrack,
                        activeLinkedRecFile = activeLinkedRecFile,
                        activeLinkedRecMeta = activeLinkedRecMeta,
                        syncLinkEnabled = syncLinkEnabled,
                        onToggleSyncLink = {
                            syncLinkEnabled = !syncLinkEnabled
                            updateActiveBandSettings { it.copy(syncLinkEnabled = syncLinkEnabled) }
                        },
                        isMetronomePlaying = isMetronomePlaying,
                        onToggleMetronome = { handleToggleMetronome() },
                        bpm = bpm,
                        onBpmChange = { newBpm ->
                            val clamped = newBpm.coerceIn(30f, 300f)
                            bpm = clamped
                            NativeAudioBridge.setBpm(clamped)
                            if (activeSong != null && activeBand != null) {
                                val updatedBands = workspace.bands.map { b ->
                                    if (b.id == activeBand.id) {
                                        b.copy(songs = b.songs.map { s ->
                                            if (s.id == activeSong.id) s.copy(bpm = clamped) else s
                                        })
                                    } else b
                                }
                                updateWorkspace(workspace.copy(bands = updatedBands))
                            } else {
                                updateActiveBandSettings { it.copy(defaultBpm = clamped) }
                            }
                        },
                        timeSigNum = timeSigNum,
                        timeSigDen = timeSigDen,
                        onTimeSigChange = { n, d ->
                            timeSigNum = n
                            timeSigDen = d
                            NativeAudioBridge.setTimeSignature(n, d)
                            if (activeSong != null && activeBand != null) {
                                val updatedBands = workspace.bands.map { b ->
                                    if (b.id == activeBand.id) {
                                        b.copy(songs = b.songs.map { s ->
                                            if (s.id == activeSong.id) s.copy(timeSigNum = n, timeSigDen = d) else s
                                        })
                                    } else b
                                }
                                updateWorkspace(workspace.copy(bands = updatedBands))
                            } else {
                                updateActiveBandSettings { it.copy(defaultTimeSigNum = n, defaultTimeSigDen = d) }
                            }
                        },
                        accentFirstBeat = accentFirstBeat,
                        onToggleAccentFirstBeat = {
                            accentFirstBeat = !accentFirstBeat
                            NativeAudioBridge.setAccentFirstBeat(accentFirstBeat)
                            updateActiveBandSettings { it.copy(accentFirstBeat = accentFirstBeat) }
                        },
                        currentBeat = currentBeat,
                        clickVolume = clickVolume,
                        onClickVolumeChange = {
                            clickVolume = it
                            NativeAudioBridge.setClickVolume(it)
                            updateActiveBandSettings { b -> b.copy(clickVolume = it) }
                        },
                        clickRouting = clickRouting,
                        onClickRoutingChange = {
                            clickRouting = it
                            NativeAudioBridge.setClickRouting(it)
                            updateActiveBandSettings { b -> b.copy(clickRouting = it) }
                        },
                        isVsPlaying = isVsPlaying,
                        onToggleVsPlay = { handleToggleVsPlay() },
                        onStopVs = {
                            countInJob?.cancel()
                            countInRemaining = 0
                            isVsPlaying = false
                            NativeAudioBridge.setVsPlaying(false)
                            NativeAudioBridge.seekVs(0f)
                            vsPosSec = 0f
                            if (syncLinkEnabled) {
                                isMetronomePlaying = false
                                NativeAudioBridge.setMetronomePlaying(false)
                            }
                        },
                        vsPosSec = vsPosSec,
                        vsDurSec = vsDurSec,
                        onSeekVs = {
                            vsPosSec = it
                            NativeAudioBridge.seekVs(it)
                        },
                        vsVolume = vsVolume,
                        onVsVolumeChange = {
                            vsVolume = it
                            NativeAudioBridge.setVsVolume(it)
                            updateActiveBandSettings { b -> b.copy(vsVolume = it) }
                        },
                        vsRouting = vsRouting,
                        onVsRoutingChange = {
                            vsRouting = it
                            NativeAudioBridge.setVsRouting(it)
                            updateActiveBandSettings { b -> b.copy(vsRouting = it) }
                        },
                        vsRate = vsRate,
                        onVsRateChange = {
                            vsRate = it
                            NativeAudioBridge.setVsPlaybackRate(it)
                        },
                        countInEnabled = countInEnabled,
                        onToggleCountIn = {
                            countInEnabled = !countInEnabled
                            updateActiveBandSettings { it.copy(countInEnabled = countInEnabled) }
                        },
                        countInRemaining = countInRemaining,
                        loopEnabled = loopEnabled,
                        loopStartSec = loopStartSec,
                        loopEndSec = loopEndSec,
                        onSetLoopA = { loopStartSec = vsPosSec },
                        onSetLoopB = {
                            loopEndSec = maxOf(vsPosSec, loopStartSec + 0.5f)
                            loopEnabled = true
                            NativeAudioBridge.setVsLoop(true, loopStartSec, loopEndSec)
                        },
                        onToggleLoop = {
                            loopEnabled = !loopEnabled
                            NativeAudioBridge.setVsLoop(loopEnabled, loopStartSec, loopEndSec)
                        },
                        spotifyPlayerExpanded = spotifyPlayerExpanded,
                        onToggleSpotifyPlayer = { spotifyPlayerExpanded = !spotifyPlayerExpanded },
                        onSaveSongSpotifyUrl = { url ->
                            if (activeBand != null && activeSong != null) {
                                val updatedBands = workspace.bands.map { b ->
                                    if (b.id == activeBand.id) {
                                        b.copy(songs = b.songs.map { s ->
                                            if (s.id == activeSong.id) s.copy(spotifyUrl = url.trim()) else s
                                        })
                                    } else b
                                }
                                updateWorkspace(workspace.copy(bands = updatedBands))
                                statusToastBanner = "Link Spotify salvo na música!"
                            }
                        },
                        onSaveBandSpotifyUrl = { url ->
                            if (activeBand != null) {
                                val trimmed = url.trim()
                                val updatedBands = workspace.bands.map { b ->
                                    if (b.id == activeBand.id) b.copy(spotifyPlaylistUrl = trimmed) else b
                                }
                                updateWorkspace(workspace.copy(bands = updatedBands))
                                if (isSpotifyCollectionUrl(trimmed)) {
                                    syncSpotifyPlaylistToBand(activeBand.id, trimmed)
                                } else {
                                    statusToastBanner = "Link Spotify da banda salvo!"
                                }
                            }
                        },
                        onImportVs = {
                            importVsLauncher.launch(arrayOf("audio/*", "*/*"))
                        },
                        onSelectSong = { song ->
                            updateWorkspace(workspace.copy(activeSongId = song.id))
                        },
                        onDeselectSong = {
                            updateWorkspace(workspace.copy(activeSongId = null))
                        },
                        onMoveSongUp = { song ->
                            if (activeBand != null) {
                                val idx = activeBand.songs.indexOfFirst { it.id == song.id }
                                if (idx > 0) {
                                    val mutable = activeBand.songs.toMutableList()
                                    val item = mutable.removeAt(idx)
                                    mutable.add(idx - 1, item)
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) b.copy(songs = mutable) else b
                                    }
                                    updateWorkspace(workspace.copy(bands = updatedBands))
                                }
                            }
                        },
                        onMoveSongDown = { song ->
                            if (activeBand != null) {
                                val idx = activeBand.songs.indexOfFirst { it.id == song.id }
                                if (idx >= 0 && idx < activeBand.songs.lastIndex) {
                                    val mutable = activeBand.songs.toMutableList()
                                    val item = mutable.removeAt(idx)
                                    mutable.add(idx + 1, item)
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) b.copy(songs = mutable) else b
                                    }
                                    updateWorkspace(workspace.copy(bands = updatedBands))
                                }
                            }
                        },
                        onAddSong = {
                            isCreatingNewSong = true
                            editingSong = SetlistSong(
                                title = "",
                                artist = "",
                                bpm = activeBand?.defaultBpm ?: 120f,
                                timeSigNum = activeBand?.defaultTimeSigNum ?: 4,
                                timeSigDen = activeBand?.defaultTimeSigDen ?: 4
                            )
                        },
                        onSearchOnlineSong = { showOnlineSongDialog = true },
                        onEditSong = { song ->
                            isCreatingNewSong = false
                            editingSong = song
                        },
                        onDeleteSong = { song ->
                            if (activeBand != null) {
                                val updatedBands = workspace.bands.map { b ->
                                    if (b.id == activeBand.id) {
                                        b.copy(songs = b.songs.filterNot { it.id == song.id })
                                    } else b
                                }
                                val nextActiveSong = if (workspace.activeSongId == song.id) {
                                    updatedBands.firstOrNull { it.id == activeBand.id }?.songs?.firstOrNull()?.id
                                } else workspace.activeSongId
                                updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = nextActiveSong))
                            }
                        }
                    )

                    1 -> MixerTabScreen(
                        isLandscape = isLandscape,
                        inputEnabled = inputEnabled,
                        onToggleInput = { enabled ->
                            if (enabled) {
                                requestEnableInputSafe()
                            } else {
                                inputEnabled = false
                                NativeAudioBridge.setInputEnabled(false)
                                isInStreamActive = NativeAudioBridge.isInputStreamActive()
                            }
                        },
                        outputEnabled = outputEnabled,
                        onToggleOutput = {
                            outputEnabled = it
                            NativeAudioBridge.setOutputEnabled(it)
                            isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                        },
                        masterVolume = masterVolume,
                        onMasterVolumeChange = {
                            masterVolume = it
                            NativeAudioBridge.setMasterVolume(it)
                        },
                        inputLevelDb = inputLevelDb,
                        compGrDb = compGrDb,
                        activePreset = activePreset,
                        onSelectPreset = { presetName ->
                            activePreset = presetName
                            when (presetName) {
                                "Direto Momix" -> {
                                    inputGainDb = 0f; eqLowDb = 0f; eqMidDb = 0f; eqHighDb = 0f
                                    hpfEnabled = false; gateEnabled = false; compEnabled = false; limiterEnabled = true
                                }
                                "Ensaio Limpo" -> {
                                    inputGainDb = 2f; eqLowDb = -2f; eqMidDb = 1.5f; eqHighDb = 2f
                                    hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                }
                                "Voz Palco" -> {
                                    inputGainDb = 4f; eqLowDb = -4f; eqMidDb = 2.5f; eqHighDb = 3.5f
                                    hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                }
                                "Violão / Guitarra" -> {
                                    inputGainDb = 1.5f; eqLowDb = -1.5f; eqMidDb = 2f; eqHighDb = 3f
                                    hpfEnabled = true; gateEnabled = false; compEnabled = true; limiterEnabled = true
                                }
                                "Bateria / Kit" -> {
                                    inputGainDb = 0f; eqLowDb = 3.5f; eqMidDb = -2f; eqHighDb = 4f
                                    hpfEnabled = false; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                }
                            }
                            NativeAudioBridge.setInputGainDb(inputGainDb)
                            NativeAudioBridge.setEq3Band(eqLowDb, eqMidDb, eqHighDb)
                            NativeAudioBridge.setDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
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
                            eqLowDb = l; eqMidDb = m; eqHighDb = h
                            NativeAudioBridge.setEq3Band(l, m, h)
                        },
                        hpfEnabled = hpfEnabled,
                        gateEnabled = gateEnabled,
                        compEnabled = compEnabled,
                        limiterEnabled = limiterEnabled,
                        onDynamicsChange = { hpf, gate, comp, lim ->
                            hpfEnabled = hpf; gateEnabled = gate; compEnabled = comp; limiterEnabled = lim
                            NativeAudioBridge.setDynamics(hpf, gate, comp, lim)
                        },
                        clickVolume = clickVolume,
                        onClickVolumeChange = {
                            clickVolume = it
                            NativeAudioBridge.setClickVolume(it)
                            updateActiveBandSettings { b -> b.copy(clickVolume = it) }
                        },
                        clickRouting = clickRouting,
                        onClickRoutingChange = {
                            clickRouting = it
                            NativeAudioBridge.setClickRouting(it)
                            updateActiveBandSettings { b -> b.copy(clickRouting = it) }
                        },
                        vsVolume = vsVolume,
                        onVsVolumeChange = {
                            vsVolume = it
                            NativeAudioBridge.setVsVolume(it)
                            updateActiveBandSettings { b -> b.copy(vsVolume = it) }
                        },
                        vsRouting = vsRouting,
                        onVsRoutingChange = {
                            vsRouting = it
                            NativeAudioBridge.setVsRouting(it)
                            updateActiveBandSettings { b -> b.copy(vsRouting = it) }
                        }
                    )

                    2 -> AfinadorTabScreen(
                        inputEnabled = inputEnabled,
                        onEnableInput = { requestEnableInputSafe() },
                        detectedPitchHz = detectedPitchHz,
                        onPlayTone = { freq ->
                            NativeAudioBridge.playReferenceTone(freq, 1200)
                        }
                    )

                    3 -> GravacoesTabScreen(
                        isRecording = isRecording,
                        recElapsedSec = recElapsedSec,
                        recIncludeInput = recIncludeInput,
                        onToggleRecInput = { recIncludeInput = it },
                        recIncludeVs = recIncludeVs,
                        onToggleRecVs = { recIncludeVs = it },
                        recIncludeClick = recIncludeClick,
                        onToggleRecClick = { recIncludeClick = it },
                        recStereo = recStereo,
                        onToggleRecStereo = { recStereo = it },
                        onStartRec = startRecAction,
                        onStopRec = stopRecAction,
                        recordings = recordingsList,
                        recordingsMeta = workspace.recordingsMeta,
                        bands = workspace.bands,
                        onRefreshRecordings = {
                            recordingsList = StageStudioExtensions.listRecordings(context)
                        },
                        onPlaybackStateChanged = { title, playing ->
                            activeRecPlaybackTitle = title
                            isRecPlaybackPlaying = playing
                        },
                        onUpdateRecordingMeta = { fileName, customTitle, bandName, notes ->
                            val existing = workspace.recordingsMeta.filterNot { it.fileName == fileName }
                            val updatedMeta = existing + RecordingMetadata(
                                fileName = fileName,
                                customTitle = customTitle.trim(),
                                bandName = bandName.trim(),
                                notes = notes.trim()
                            )
                            updateWorkspace(workspace.copy(recordingsMeta = updatedMeta))
                            statusToastBanner = "Detalhes da gravação salvos!"
                        },
                        onPromoteRecordingToSetlist = { file, meta, targetBandId, customSongTitle, detectedBpm ->
                            val targetBand = workspace.bands.firstOrNull { it.id == targetBandId } ?: activeBand
                            if (targetBand != null) {
                                val title = customSongTitle.trim().ifBlank {
                                    meta?.customTitle?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
                                }
                                val newSong = SetlistSong(
                                    title = title,
                                    artist = targetBand.name,
                                    bpm = detectedBpm.coerceIn(30f, 300f),
                                    timeSigNum = targetBand.defaultTimeSigNum,
                                    timeSigDen = targetBand.defaultTimeSigDen,
                                    linkedRecordingFileName = file.name,
                                    notes = meta?.notes ?: ""
                                )
                                val updatedBands = workspace.bands.map { b ->
                                    if (b.id == targetBand.id) b.copy(songs = b.songs + newSong) else b
                                }
                                updateWorkspace(
                                    workspace.copy(
                                        bands = updatedBands,
                                        activeBandId = targetBand.id,
                                        activeSongId = newSong.id
                                    )
                                )
                                currentTab = 0
                                statusToastBanner = "\"$title\" adicionada ao Setlist de ${targetBand.name} (${detectedBpm.toInt()} BPM)!"
                            }
                        },
                        onDeleteRecording = { file ->
                            val cleanedBands = workspace.bands.map { b ->
                                b.copy(songs = b.songs.map { s ->
                                    if (s.linkedRecordingFileName == file.name) s.copy(linkedRecordingFileName = null) else s
                                })
                            }
                            updateWorkspace(
                                workspace.copy(
                                    bands = cleanedBands,
                                    recordingsMeta = workspace.recordingsMeta.filterNot { it.fileName == file.name }
                                )
                            )
                            StageStudioExtensions.deleteRecording(file)
                            recordingsList = StageStudioExtensions.listRecordings(context)
                        }
                    )

                    4 -> VideoTabScreen(
                        activeBand = activeBand,
                        activeSong = activeSong,
                        activeVsTrack = activeVsTrack,
                        activeLinkedRecFile = activeLinkedRecFile,
                        activeLinkedRecMeta = activeLinkedRecMeta,
                        isMetronomePlaying = isMetronomePlaying,
                        isVsPlaying = isVsPlaying,
                        bpm = bpm,
                        timeSigNum = timeSigNum,
                        timeSigDen = timeSigDen,
                        currentBeat = currentBeat,
                        vsPosSec = vsPosSec,
                        vsDurSec = vsDurSec,
                        onToggleMetronome = { handleToggleMetronome() },
                        onToggleVsPlay = { handleToggleVsPlay() },
                        onStopClickAndVs = { latestStopClickAndVs() },
                        onStatusMessage = { msg -> statusToastBanner = msg },
                        onVideoRecordingStateChanged = { recActive ->
                            isVideoRecordingActive = recActive
                        },
                        onSelectSong = { song ->
                            updateWorkspace(workspace.copy(activeSongId = song.id))
                        },
                        onDeselectSong = {
                            updateWorkspace(workspace.copy(activeSongId = null))
                        }
                    )
                }
            }
        }

        if (showProfileDialog) {
            ProfileDialog(
                profile = workspace.userProfile,
                splashEnabled = splashEnabled,
                onToggleSplash = { enabled ->
                    splashEnabled = enabled
                    setSplashEnabledInPrefs(context, enabled)
                },
                installedVersion = installedVersionName,
                availableUpdate = availableUpdate,
                isCheckingUpdate = isCheckingUpdate,
                isDownloadingUpdate = isDownloadingUpdate,
                updateDownloadProgress = updateDownloadProgress,
                updateStatusMessage = updateStatusMessage,
                onCheckUpdatesNow = {
                    isCheckingUpdate = true
                    updateStatusMessage = "Verificando no GitHub..."
                    scope.launch {
                        when (val res = StageAutoUpdater.checkForUpdates(context)) {
                            is UpdateCheckResult.UpdateAvailable -> {
                                availableUpdate = res.release
                                updateStatusMessage = "Nova versão v${res.release.versionName} pronta para baixar!"
                            }
                            is UpdateCheckResult.UpToDate -> {
                                availableUpdate = null
                                updateStatusMessage = "Você já está na última versão (v${res.currentVersion})."
                            }
                            is UpdateCheckResult.Error -> {
                                updateStatusMessage = res.message
                            }
                        }
                        isCheckingUpdate = false
                    }
                },
                onInstallUpdateNow = {
                    val rel = availableUpdate ?: return@ProfileDialog
                    isDownloadingUpdate = true
                    updateDownloadProgress = 0
                    scope.launch {
                        val err = StageAutoUpdater.downloadAndInstallApk(
                            context = context,
                            release = rel,
                            onProgress = { pct -> updateDownloadProgress = pct }
                        )
                        isDownloadingUpdate = false
                        if (err != null) {
                            updateStatusMessage = err
                        }
                    }
                },
                onDismiss = { showProfileDialog = false },
                onSave = { updated ->
                    updateWorkspace(workspace.copy(userProfile = updated))
                    showProfileDialog = false
                },
                onExportBackup = {
                    exportJsonLauncher.launch("StageReaper_Backup.json")
                },
                onImportBackup = {
                    importJsonLauncher.launch(arrayOf("application/json", "*/*"))
                }
            )
        }

        if (showBandsDialog) {
            BandsManagerDialog(
                bands = workspace.bands,
                activeBandId = workspace.activeBandId,
                onDismiss = { showBandsDialog = false },
                onSelectBand = { band ->
                    updateWorkspace(
                        workspace.copy(
                            activeBandId = band.id,
                            activeSongId = band.songs.firstOrNull()?.id
                        )
                    )
                    showBandsDialog = false
                },
                onCreateBand = { name, genre, playlistUrl ->
                    val newBand = BandProfile(
                        name = name.ifBlank { "Nova Banda" },
                        genre = genre.ifBlank { "Rock" },
                        spotifyPlaylistUrl = playlistUrl.trim()
                    )
                    updateWorkspace(
                        workspace.copy(
                            bands = workspace.bands + newBand,
                            activeBandId = newBand.id,
                            activeSongId = null
                        )
                    )
                    showBandsDialog = false
                    if (isSpotifyCollectionUrl(playlistUrl)) {
                        syncSpotifyPlaylistToBand(newBand.id, playlistUrl)
                    }
                },
                onUpdateBand = { updatedBand ->
                    val oldBand = workspace.bands.firstOrNull { it.id == updatedBand.id }
                    val updatedList = workspace.bands.map { b ->
                        if (b.id == updatedBand.id) updatedBand else b
                    }
                    updateWorkspace(workspace.copy(bands = updatedList))
                    val newUrl = updatedBand.spotifyPlaylistUrl.trim()
                    if (newUrl.isNotBlank() &&
                        newUrl != (oldBand?.spotifyPlaylistUrl?.trim() ?: "") &&
                        isSpotifyCollectionUrl(newUrl)
                    ) {
                        syncSpotifyPlaylistToBand(updatedBand.id, newUrl)
                    }
                },
                onDeleteBand = { bandId ->
                    if (workspace.bands.size > 1) {
                        val remaining = workspace.bands.filterNot { it.id == bandId }
                        val nextActive = if (workspace.activeBandId == bandId) remaining.first() else activeBand!!
                        updateWorkspace(
                            workspace.copy(
                                bands = remaining,
                                activeBandId = nextActive.id,
                                activeSongId = nextActive.songs.firstOrNull()?.id
                            )
                        )
                    }
                }
            )
        }

        if (showHardwareDialog) {
            HardwareDialog(
                hwStatus = hwStatus,
                isOutActive = isOutStreamActive,
                isInActive = isInStreamActive,
                onRefresh = {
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

        if (showOnlineSongDialog && activeBand != null) {
            OnlineSongSearchDialog(
                defaultArtist = activeBand.name,
                defaultBpm = activeBand.defaultBpm,
                defaultTimeSigNum = activeBand.defaultTimeSigNum,
                defaultTimeSigDen = activeBand.defaultTimeSigDen,
                onDismiss = { showOnlineSongDialog = false },
                onImportSong = { importedSong ->
                    val updatedBands = workspace.bands.map { b ->
                        if (b.id == activeBand.id) {
                            b.copy(songs = b.songs + importedSong)
                        } else b
                    }
                    updateWorkspace(
                        workspace.copy(
                            bands = updatedBands,
                            activeSongId = importedSong.id
                        )
                    )
                    showOnlineSongDialog = false
                    statusToastBanner = "Música \"${importedSong.title}\" adicionada ao Setlist!"
                }
            )
        }

        if (editingSong != null && activeBand != null) {
            SongEditorDialog(
                song = editingSong!!,
                isNew = isCreatingNewSong,
                vsLibrary = activeBand.vsLibrary,
                recordings = recordingsList,
                recordingsMeta = workspace.recordingsMeta,
                onImportVs = {
                    importVsLauncher.launch(arrayOf("audio/*", "*/*"))
                },
                onDeleteVs = { vsId ->
                    val targetVs = activeBand.vsLibrary.firstOrNull { it.id == vsId }
                    if (targetVs != null) {
                        runCatching { File(targetVs.cachedPcmPath).delete() }
                    }
                    val updatedBands = workspace.bands.map { b ->
                        if (b.id == activeBand.id) {
                            b.copy(
                                vsLibrary = b.vsLibrary.filterNot { it.id == vsId },
                                songs = b.songs.map { s ->
                                    if (s.vsTrackId == vsId) s.copy(vsTrackId = null) else s
                                }
                            )
                        } else b
                    }
                    updateWorkspace(workspace.copy(bands = updatedBands))
                    if (editingSong?.vsTrackId == vsId) {
                        editingSong = editingSong?.copy(vsTrackId = null)
                    }
                    statusToastBanner = "VS removido da biblioteca da banda"
                },
                onDismiss = { editingSong = null },
                onSave = { savedSong ->
                    val cleanSong = savedSong.copy(
                        title = savedSong.title.ifBlank { "Música Sem Título" }
                    )
                    val updatedBands = workspace.bands.map { b ->
                        if (b.id == activeBand.id) {
                            val newSongs = if (isCreatingNewSong) {
                                b.songs + cleanSong
                            } else {
                                b.songs.map { if (it.id == cleanSong.id) cleanSong else it }
                            }
                            b.copy(songs = newSongs)
                        } else b
                    }
                    updateWorkspace(
                        workspace.copy(
                            bands = updatedBands,
                            activeSongId = cleanSong.id
                        )
                    )
                    editingSong = null
                }
            )
        }

        AnimatedVisibility(
            visible = showSplashOverlay,
            exit = fadeOut(animationSpec = tween(durationMillis = 420))
        ) {
            StageStartupSplashOverlay()
        }
    }
}

@Composable
private fun StageStartupSplashOverlay() {
    val pulseTransition = rememberInfiniteTransition(label = "splash_pulse")
    val glowAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )
    val logoScale by animateFloatAsState(
        targetValue = 1.0f,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "logo_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF060A0D),
                        Color(0xFF0D171E),
                        Color(0xFF060A0D)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(164.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(156.dp)
                        .alpha(glowAlpha)
                        .clip(RoundedCornerShape(38.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    AccentCyan.copy(alpha = 0.55f),
                                    AccentAmber.copy(alpha = 0.22f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    border = BorderStroke(1.5.dp, AccentCyan.copy(alpha = 0.65f)),
                    color = Color(0xFF0E161C),
                    modifier = Modifier
                        .size(132.dp)
                        .scale(logoScale)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground),
                        contentDescription = "StageReaper Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "STAGEREAPER",
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 3.sp
            )
            Text(
                text = "CONSOLE • LIVE STAGE & DAW",
                color = AccentCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(26.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(24.dp)
            ) {
                val barHeights = listOf(10.dp, 20.dp, 14.dp, 24.dp, 16.dp, 22.dp, 11.dp)
                barHeights.forEachIndexed { idx, h ->
                    val barColor = if (idx % 2 == 0) AccentCyan else AccentAmber
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(h)
                            .clip(RoundedCornerShape(2.dp))
                            .background(barColor.copy(alpha = 0.85f))
                    )
                }
            }
        }
    }
}

@Composable
private fun StageHeaderBar(
    bandName: String,
    userName: String,
    isUsb: Boolean,
    isOutActive: Boolean,
    isInActive: Boolean,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenBands: () -> Unit,
    onOpenHardware: () -> Unit,
    onExitApp: () -> Unit
) {
    Surface(
        color = CardDark,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        onClick = onOpenProfile,
                        shape = RoundedCornerShape(8.dp),
                        color = CardElevated,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = userName,
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        onClick = onOpenBands,
                        shape = RoundedCornerShape(8.dp),
                        color = CardElevated,
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bandName,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Trocar Banda",
                                tint = AccentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        onClick = onToggleKeepScreenOn,
                        shape = RoundedCornerShape(8.dp),
                        color = if (keepScreenOn) AccentAmber.copy(alpha = 0.22f) else CardElevated,
                        border = BorderStroke(1.dp, if (keepScreenOn) AccentAmber else BorderSubtle)
                    ) {
                        Text(
                            text = if (keepScreenOn) "TELA ON" else "TELA",
                            color = if (keepScreenOn) AccentAmber else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp)
                        )
                    }

                    Surface(
                        onClick = onOpenHardware,
                        shape = RoundedCornerShape(8.dp),
                        color = if (isUsb) AccentGreen.copy(alpha = 0.18f) else CardElevated,
                        border = BorderStroke(1.dp, if (isUsb) AccentGreen else BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isOutActive) AccentGreen else AccentRed)
                            )
                            Text(
                                text = if (isUsb) "USB" else "S25",
                                color = if (isUsb) AccentGreen else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            if (isInActive) {
                                Text(
                                    text = "IN",
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onExitApp,
                        shape = RoundedCornerShape(8.dp),
                        color = AccentRed.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "SAIR",
                            color = AccentRed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PalcoTabScreen(
    activeBand: BandProfile?,
    activeSong: SetlistSong?,
    activeVsTrack: VsTrackItem?,
    activeLinkedRecFile: File?,
    activeLinkedRecMeta: RecordingMetadata?,
    syncLinkEnabled: Boolean,
    onToggleSyncLink: () -> Unit,
    isMetronomePlaying: Boolean,
    onToggleMetronome: () -> Unit,
    bpm: Float,
    onBpmChange: (Float) -> Unit,
    timeSigNum: Int,
    timeSigDen: Int,
    onTimeSigChange: (Int, Int) -> Unit,
    accentFirstBeat: Boolean,
    onToggleAccentFirstBeat: () -> Unit,
    currentBeat: Int,
    clickVolume: Float,
    onClickVolumeChange: (Float) -> Unit,
    clickRouting: Int,
    onClickRoutingChange: (Int) -> Unit,
    isVsPlaying: Boolean,
    onToggleVsPlay: () -> Unit,
    onStopVs: () -> Unit,
    vsPosSec: Float,
    vsDurSec: Float,
    onSeekVs: (Float) -> Unit,
    vsVolume: Float,
    onVsVolumeChange: (Float) -> Unit,
    vsRouting: Int,
    onVsRoutingChange: (Int) -> Unit,
    vsRate: Float,
    onVsRateChange: (Float) -> Unit,
    countInEnabled: Boolean,
    onToggleCountIn: () -> Unit,
    countInRemaining: Int,
    loopEnabled: Boolean,
    loopStartSec: Float,
    loopEndSec: Float,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onToggleLoop: () -> Unit,
    spotifyPlayerExpanded: Boolean,
    onToggleSpotifyPlayer: () -> Unit,
    onSaveSongSpotifyUrl: (String) -> Unit,
    onSaveBandSpotifyUrl: (String) -> Unit,
    onImportVs: () -> Unit,
    onSelectSong: (SetlistSong) -> Unit,
    onDeselectSong: () -> Unit,
    onMoveSongUp: (SetlistSong) -> Unit,
    onMoveSongDown: (SetlistSong) -> Unit,
    onAddSong: () -> Unit,
    onSearchOnlineSong: () -> Unit,
    onEditSong: (SetlistSong) -> Unit,
    onDeleteSong: (SetlistSong) -> Unit
) {
    val tapTimes = remember { mutableListOf<Long>() }
    val scrollState = rememberScrollState()
    var lyricsExpanded by remember { mutableStateOf(false) }

    val effectiveSpotifyUrl = when {
        activeSong != null && activeSong.spotifyUrl.isNotBlank() -> activeSong.spotifyUrl
        activeBand != null && activeBand.spotifyPlaylistUrl.isNotBlank() -> activeBand.spotifyPlaylistUrl
        else -> ""
    }
    val spotifySourceLabel = when {
        activeSong != null && activeSong.spotifyUrl.isNotBlank() -> "Música: ${activeSong.title}"
        activeBand != null && activeBand.spotifyPlaylistUrl.isNotBlank() -> "Playlist da Banda: ${activeBand.name}"
        activeSong != null -> "Sem link Spotify na música"
        else -> "Sem playlist vinculada à banda"
    }

    val hasAnyStageAudio = activeVsTrack != null || activeLinkedRecFile != null
    val stageAudioTitle = activeVsTrack?.title
        ?: activeLinkedRecMeta?.customTitle?.takeIf { it.isNotBlank() }
        ?: activeLinkedRecFile?.nameWithoutExtension
    val stageAudioBadge = if (activeVsTrack != null) "VS" else if (activeLinkedRecFile != null) "REC" else ""

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeSong != null) "MÚSICA ATIVA" else "MODO LIVRE (SEM MÚSICA)",
                        color = if (activeSong != null) AccentCyan else AccentAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = activeSong?.title ?: "Metrônomo / Tempo Avulso",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        if (activeSong != null) {
                            if (activeSong.artist.isNotBlank()) append(activeSong.artist)
                            if (activeSong.musicalKey.isNotBlank()) {
                                if (isNotEmpty()) append(" • ")
                                append("Tom: ${activeSong.musicalKey}")
                            }
                            if (activeSong.tuning.isNotBlank()) {
                                if (isNotEmpty()) append(" • ")
                                append(activeSong.tuning)
                            }
                        } else {
                            append("Ajuste BPM e Compasso livremente")
                        }
                    }
                    if (subtitle.isNotBlank()) {
                        Text(text = subtitle, color = TextSecondary, fontSize = 12.sp)
                    }
                }

                if (activeSong != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = { onEditSong(activeSong) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = AccentCyan)
                        }
                        Surface(
                            onClick = onDeselectSong,
                            shape = RoundedCornerShape(8.dp),
                            color = CardElevated,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = "Livre",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (activeSong != null && activeSong.notes.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Nota: ${activeSong.notes}",
                    color = AccentAmber,
                    fontSize = 12.sp
                )
            }

            if (activeSong != null && activeSong.lyrics.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    onClick = { lyricsExpanded = !lyricsExpanded },
                    shape = RoundedCornerShape(8.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LETRA / CIFRA DA MÚSICA",
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            Text(
                                text = if (lyricsExpanded) "Recolher ▲" else "Expandir ▼",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        if (lyricsExpanded) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = activeSong.lyrics,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }
            }
        }

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "METRÔNOMO & CLICK",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        onClick = onToggleAccentFirstBeat,
                        shape = RoundedCornerShape(8.dp),
                        color = if (accentFirstBeat) AccentAmber.copy(alpha = 0.2f) else CardElevated,
                        border = BorderStroke(1.dp, if (accentFirstBeat) AccentAmber else BorderSubtle)
                    ) {
                        Text(
                            text = if (accentFirstBeat) "1º Forte: ON" else "1º Forte: OFF",
                            color = if (accentFirstBeat) AccentAmber else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Surface(
                        onClick = onToggleSyncLink,
                        shape = RoundedCornerShape(8.dp),
                        color = if (syncLinkEnabled) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                        border = BorderStroke(1.dp, if (syncLinkEnabled) AccentCyan else BorderSubtle)
                    ) {
                        Text(
                            text = if (syncLinkEnabled) "Sync VS: ON" else "Sync VS: OFF",
                            color = if (syncLinkEnabled) AccentCyan else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(timeSigNum.coerceIn(1, 12)) { idx ->
                    val isLit = isMetronomePlaying && currentBeat == idx
                    val isFirst = idx == 0
                    val activeColor = when {
                        !isLit -> CardElevated
                        isFirst && accentFirstBeat -> AccentAmber
                        else -> AccentCyan
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(activeColor)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            color = if (isLit) Color.Black else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallStepButton("-5") { onBpmChange(bpm - 5f) }
                    Spacer(modifier = Modifier.width(4.dp))
                    SmallStepButton("-1") { onBpmChange(bpm - 1f) }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${bpm.toInt()}",
                        color = TextPrimary,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(text = "BPM", color = TextSecondary, fontSize = 11.sp)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallStepButton("+1") { onBpmChange(bpm + 1f) }
                    Spacer(modifier = Modifier.width(4.dp))
                    SmallStepButton("+5") { onBpmChange(bpm + 5f) }
                }
            }

            Slider(
                value = bpm,
                onValueChange = { onBpmChange(it) },
                valueRange = 30f..300f,
                colors = SliderDefaults.colors(
                    thumbColor = AccentCyan,
                    activeTrackColor = AccentCyan
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onToggleMetronome,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isMetronomePlaying) AccentRed else AccentCyan,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(46.dp)
                ) {
                    Text(
                        text = if (isMetronomePlaying) "PARAR CLICK" else "INICIAR CLICK",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        val now = System.currentTimeMillis()
                        if (tapTimes.isNotEmpty() && now - tapTimes.last() > 2500L) {
                            tapTimes.clear()
                        }
                        tapTimes.add(now)
                        if (tapTimes.size > 6) tapTimes.removeAt(0)
                        if (tapTimes.size >= 2) {
                            val intervals = tapTimes.zipWithNext { a, b -> b - a }
                            val avgMs = intervals.average()
                            if (avgMs > 0.0) {
                                onBpmChange((60000.0 / avgMs).toFloat())
                            }
                        }
                    },
                    border = BorderStroke(1.dp, AccentAmber),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(46.dp)
                ) {
                    Text("TAP", color = AccentAmber, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val sigs = listOf(2 to 4, 3 to 4, 4 to 4, 5 to 4, 6 to 8, 7 to 8, 9 to 8, 12 to 8)
                sigs.forEach { (n, d) ->
                    val selected = timeSigNum == n && timeSigDen == d
                    Surface(
                        onClick = { onTimeSigChange(n, d) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) AccentCyan else CardElevated,
                        border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                    ) {
                        Text(
                            text = "$n/$d",
                            color = if (selected) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Vol Click", color = TextSecondary, fontSize = 12.sp)
                Slider(
                    value = clickVolume,
                    onValueChange = onClickVolumeChange,
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
                )
                RoutingSelector(selected = clickRouting, onSelect = onClickRoutingChange)
            }
        }

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "BACKING TRACK (VS) / ÁUDIO",
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        if (stageAudioBadge.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (stageAudioBadge == "VS") AccentGreen.copy(alpha = 0.2f) else AccentAmber.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = stageAudioBadge,
                                    color = if (stageAudioBadge == "VS") AccentGreen else AccentAmber,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = stageAudioTitle ?: "Nenhum VS ou Gravação vinculada",
                        color = if (hasAnyStageAudio) TextPrimary else TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onImportVs,
                    border = BorderStroke(1.dp, AccentGreen),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("+ Importar VS", color = AccentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (hasAnyStageAudio) {
                Spacer(modifier = Modifier.height(10.dp))

                if (countInRemaining > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AccentAmber.copy(alpha = 0.22f))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "CONTAGEM: $countInRemaining...",
                            color = AccentAmber,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Slider(
                    value = if (vsDurSec > 0f) vsPosSec.coerceIn(0f, vsDurSec) else 0f,
                    onValueChange = { onSeekVs(it) },
                    valueRange = 0f..maxOf(0.1f, vsDurSec),
                    colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = StageStudioExtensions.formatSeconds(vsPosSec),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = StageStudioExtensions.formatSeconds(vsDurSec),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onToggleVsPlay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isVsPlaying) AccentAmber else AccentGreen,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(44.dp)
                    ) {
                        Text(
                            text = if (isVsPlaying) "PAUSAR" else "TOCAR",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    OutlinedButton(
                        onClick = onStopVs,
                        border = BorderStroke(1.dp, AccentRed),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(0.8f)
                            .height(44.dp)
                    ) {
                        Text("STOP", color = AccentRed, fontWeight = FontWeight.Bold)
                    }

                    Surface(
                        onClick = onToggleCountIn,
                        shape = RoundedCornerShape(10.dp),
                        color = if (countInEnabled) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                        border = BorderStroke(1.dp, if (countInEnabled) AccentCyan else BorderSubtle),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = "1-2-3-4",
                                color = if (countInEnabled) AccentCyan else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Vol", color = TextSecondary, fontSize = 12.sp)
                    Slider(
                        value = vsVolume,
                        onValueChange = onVsVolumeChange,
                        valueRange = 0f..1.5f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen)
                    )
                    RoutingSelector(selected = vsRouting, onSelect = onVsRoutingChange)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0.75f, 0.9f, 1.0f, 1.1f).forEach { r ->
                            val sel = abs(vsRate - r) < 0.01f
                            Surface(
                                onClick = { onVsRateChange(r) },
                                shape = RoundedCornerShape(6.dp),
                                color = if (sel) AccentCyan else CardElevated
                            ) {
                                Text(
                                    text = "${(r * 100).toInt()}%",
                                    color = if (sel) Color.Black else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SmallStepButton("A: ${StageStudioExtensions.formatSeconds(loopStartSec)}") { onSetLoopA() }
                        SmallStepButton("B: ${StageStudioExtensions.formatSeconds(loopEndSec)}") { onSetLoopB() }
                        Surface(
                            onClick = onToggleLoop,
                            shape = RoundedCornerShape(6.dp),
                            color = if (loopEnabled) AccentAmber else CardElevated
                        ) {
                            Text(
                                text = "LOOP",
                                color = if (loopEnabled) Color.Black else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        SpotifyReferenceCard(
            spotifyUrl = effectiveSpotifyUrl,
            sourceLabel = spotifySourceLabel,
            playerExpanded = spotifyPlayerExpanded,
            onTogglePlayerExpanded = onToggleSpotifyPlayer,
            onSaveSpotifyUrl = { newUrl ->
                if (activeSong != null) {
                    onSaveSongSpotifyUrl(newUrl)
                } else {
                    onSaveBandSpotifyUrl(newUrl)
                }
            }
        )

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SETLIST DA BANDA (${activeBand?.songs?.size ?: 0})",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onSearchOnlineSong,
                        border = BorderStroke(1.dp, AccentAmber),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Buscar", color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = onAddSong,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Música", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val songs = activeBand?.songs.orEmpty()
            if (songs.isEmpty()) {
                Text(
                    text = "Nenhuma música neste setlist ainda. Toque em \"Buscar\" para importar do Deezer/iTunes/Letras ou \"+ Música\" para criar manualmente.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            } else {
                songs.forEachIndexed { index, song ->
                    val isSelected = song.id == activeSong?.id
                    val hasVs = activeBand?.vsLibrary?.any { it.id == song.vsTrackId } == true
                    val hasRec = !song.linkedRecordingFileName.isNullOrBlank()
                    val hasSpotify = song.spotifyUrl.isNotBlank()
                    val hasLyrics = song.lyrics.isNotBlank()

                    Surface(
                        onClick = { onSelectSong(song) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) AccentCyan.copy(alpha = 0.14f) else CardElevated,
                        border = BorderStroke(1.dp, if (isSelected) AccentCyan else BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${index + 1}. ${song.title}",
                                        color = if (isSelected) AccentCyan else TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (hasVs) {
                                        Spacer(modifier = Modifier.width(5.dp))
                                        MiniBadge("VS", AccentGreen)
                                    }
                                    if (hasRec) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        MiniBadge("REC", AccentAmber)
                                    }
                                    if (hasSpotify) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        MiniBadge("SP", AccentGreen)
                                    }
                                    if (hasLyrics) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        MiniBadge("LETRA", AccentCyan)
                                    }
                                }
                                Text(
                                    text = "${song.bpm.toInt()} BPM • ${song.timeSigNum}/${song.timeSigDen}" +
                                            (if (song.musicalKey.isNotBlank()) " • ${song.musicalKey}" else ""),
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onMoveSongUp(song) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.KeyboardArrowUp,
                                        contentDescription = "Subir",
                                        tint = if (index > 0) TextSecondary else BorderSubtle,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveSongDown(song) },
                                    enabled = index < songs.lastIndex,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Descer",
                                        tint = if (index < songs.lastIndex) TextSecondary else BorderSubtle,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onEditSong(song) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Editar", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteSong(song) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = AccentRed, modifier = Modifier.size(16.dp))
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
private fun MiniBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = color.copy(alpha = 0.2f)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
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
    val embedUrl = remember(spotifyUrl) { StageStudioExtensions.toSpotifyEmbedUrl(spotifyUrl) }
    val isCollection = remember(spotifyUrl) { isSpotifyCollectionUrl(spotifyUrl) }
    var editingLink by remember { mutableStateOf(false) }
    var draftUrl by remember(spotifyUrl) { mutableStateOf(spotifyUrl) }

    ConsoleCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SPOTIFY REFERÊNCIA",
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
                Surface(
                    onClick = { editingLink = !editingLink },
                    shape = RoundedCornerShape(8.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, AccentCyan)
                ) {
                    Text(
                        text = if (spotifyUrl.isBlank()) "+ Link" else "Link",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }

                if (embedUrl != null) {
                    Surface(
                        onClick = onTogglePlayerExpanded,
                        shape = RoundedCornerShape(8.dp),
                        color = if (playerExpanded) AccentRed.copy(alpha = 0.18f) else CardElevated,
                        border = BorderStroke(1.dp, if (playerExpanded) AccentRed else BorderSubtle)
                    ) {
                        Text(
                            text = if (playerExpanded) "Ocultar" else "Prévia",
                            color = if (playerExpanded) AccentRed else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                }

                if (spotifyUrl.isNotBlank()) {
                    Surface(
                        onClick = { openSpotifyInApp(context, spotifyUrl) },
                        shape = RoundedCornerShape(8.dp),
                        color = AccentGreen
                    ) {
                        Text(
                            text = "Abrir Completo",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (editingLink) {
            Spacer(modifier = Modifier.height(10.dp))
            StageTextField(
                value = draftUrl,
                onValueChange = { draftUrl = it },
                label = "URL do Spotify (música, álbum ou playlist)",
                placeholder = "https://open.spotify.com/playlist/..."
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { editingLink = false }) {
                    Text("Cancelar", color = TextSecondary, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = {
                        onSaveSpotifyUrl(draftUrl)
                        editingLink = false
                        if (!playerExpanded) onTogglePlayerExpanded()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("Salvar Link", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        if (playerExpanded && embedUrl != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isCollection) 232.dp else 152.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF121212))
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#121212"))
                            isHorizontalScrollBarEnabled = false
                            overScrollMode = View.OVER_SCROLL_NEVER
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = false
                            settings.loadWithOverviewMode = false
                            settings.textZoom = 100
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = WebViewClient()
                            webChromeClient = object : WebChromeClient() {
                                override fun onPermissionRequest(request: PermissionRequest?) {
                                    request?.grant(request.resources)
                                }
                            }
                            loadUrl(embedUrl)
                        }
                    },
                    update = { webView ->
                        if (webView.url != embedUrl) {
                            webView.loadUrl(embedUrl)
                        }
                    },
                    onRelease = { webView ->
                        runCatching {
                            webView.stopLoading()
                            webView.loadUrl("about:blank")
                            webView.destroy()
                        }
                    },
                    modifier = Modifier.matchParentSize()
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MixerTabScreen(
    isLandscape: Boolean,
    inputEnabled: Boolean,
    onToggleInput: (Boolean) -> Unit,
    outputEnabled: Boolean,
    onToggleOutput: (Boolean) -> Unit,
    masterVolume: Float,
    onMasterVolumeChange: (Float) -> Unit,
    inputLevelDb: Float,
    compGrDb: Float,
    activePreset: String,
    onSelectPreset: (String) -> Unit,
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
    clickVolume: Float,
    onClickVolumeChange: (Float) -> Unit,
    clickRouting: Int,
    onClickRoutingChange: (Int) -> Unit,
    vsVolume: Float,
    onVsVolumeChange: (Float) -> Unit,
    vsRouting: Int,
    onVsRoutingChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            Text("BARRAMENTOS & MONITORAÇÃO", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { onToggleInput(!inputEnabled) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (inputEnabled) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                    border = BorderStroke(1.dp, if (inputEnabled) AccentCyan else BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("ENTRADA (MIC / USB)", color = TextSecondary, fontSize = 10.sp)
                        Text(
                            text = if (inputEnabled) "ATIVA" else "DESLIGADA",
                            color = if (inputEnabled) AccentCyan else TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                }

                Surface(
                    onClick = { onToggleOutput(!outputEnabled) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (outputEnabled) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                    border = BorderStroke(1.dp, if (outputEnabled) AccentGreen else BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("SAÍDA (FONE / PA)", color = TextSecondary, fontSize = 10.sp)
                        Text(
                            text = if (outputEnabled) "ATIVA" else "MUDA",
                            color = if (outputEnabled) AccentGreen else AccentRed,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val normLevel = ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Nível Entrada", color = TextSecondary, fontSize = 11.sp)
                Text(
                    text = String.format(Locale.US, "%.1f dBFS  |  GR: %.1f dB", inputLevelDb, compGrDb),
                    color = if (inputLevelDb > -3f) AccentRed else AccentCyan,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { normLevel },
                color = when {
                    normLevel > 0.92f -> AccentRed
                    normLevel > 0.72f -> AccentAmber
                    else -> AccentGreen
                },
                trackColor = CardElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Master", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(modifier = Modifier.width(10.dp))
                Slider(
                    value = masterVolume,
                    onValueChange = onMasterVolumeChange,
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
                )
                Text(
                    text = "${(masterVolume * 100).toInt()}%",
                    color = AccentCyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    modifier = Modifier.width(44.dp)
                )
            }
        }

        ConsoleCard {
            Text("ROTEAMENTO DE CANAIS (L / R / L+R)", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("CLICK", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(46.dp))
                Slider(
                    value = clickVolume,
                    onValueChange = onClickVolumeChange,
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
                )
                RoutingSelector(selected = clickRouting, onSelect = onClickRoutingChange)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("VS", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.width(46.dp))
                Slider(
                    value = vsVolume,
                    onValueChange = onVsVolumeChange,
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen)
                )
                RoutingSelector(selected = vsRouting, onSelect = onVsRoutingChange)
            }
        }

        ConsoleCard {
            Text("CHANNEL STRIP & PRESETS DSP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Direto Momix", "Ensaio Limpo", "Voz Palco", "Violão / Guitarra", "Bateria / Kit").forEach { preset ->
                    val sel = activePreset == preset
                    Surface(
                        onClick = { onSelectPreset(preset) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) AccentCyan else CardElevated,
                        border = BorderStroke(1.dp, if (sel) AccentCyan else BorderSubtle)
                    ) {
                        Text(
                            text = preset,
                            color = if (sel) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LabeledDbSlider("Ganho Entrada", inputGainDb, -18f..24f) { onInputGainChange(it) }
            LabeledDbSlider("EQ Graves (Low)", eqLowDb, -12f..12f) { onEqChange(it, eqMidDb, eqHighDb) }
            LabeledDbSlider("EQ Médios (Mid)", eqMidDb, -12f..12f) { onEqChange(eqLowDb, it, eqHighDb) }
            LabeledDbSlider("EQ Agudos (High)", eqHighDb, -12f..12f) { onEqChange(eqLowDb, eqMidDb, it) }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToggleChip("HPF 80Hz", hpfEnabled, Modifier.weight(1f)) {
                    onDynamicsChange(!hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
                }
                ToggleChip("Gate", gateEnabled, Modifier.weight(1f)) {
                    onDynamicsChange(hpfEnabled, !gateEnabled, compEnabled, limiterEnabled)
                }
                ToggleChip("Comp", compEnabled, Modifier.weight(1f)) {
                    onDynamicsChange(hpfEnabled, gateEnabled, !compEnabled, limiterEnabled)
                }
                ToggleChip("Limiter", limiterEnabled, Modifier.weight(1f)) {
                    onDynamicsChange(hpfEnabled, gateEnabled, compEnabled, !limiterEnabled)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AfinadorTabScreen(
    inputEnabled: Boolean,
    onEnableInput: () -> Unit,
    detectedPitchHz: Float,
    onPlayTone: (Float) -> Unit
) {
    var mode by remember { mutableIntStateOf(0) }
    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    var drumPresetIdx by remember { mutableIntStateOf(0) }

    val presets = listOf(
        "Guitarra Padrão" to listOf("E2" to 82.41f, "A2" to 110.00f, "D3" to 146.83f, "G3" to 196.00f, "B3" to 246.94f, "E4" to 329.63f),
        "Drop D" to listOf("D2" to 73.42f, "A2" to 110.00f, "D3" to 146.83f, "G3" to 196.00f, "B3" to 246.94f, "E4" to 329.63f),
        "Half Step Down (Eb)" to listOf("Eb2" to 77.78f, "Ab2" to 103.83f, "Db3" to 138.59f, "Gb3" to 185.00f, "Bb3" to 233.08f, "Eb4" to 311.13f),
        "Baixo 4 Cordas" to listOf("E1" to 41.20f, "A1" to 55.00f, "D2" to 73.42f, "G2" to 98.00f),
        "Baixo 5 Cordas" to listOf("B0" to 30.87f, "E1" to 41.20f, "A1" to 55.00f, "D2" to 73.42f, "G2" to 98.00f)
    )

    val drumPresets = listOf(
        "Rock / Hard Rock" to listOf(
            "Bumbo 22\"" to 61.74f,
            "Caixa 14\"" to 196.00f,
            "Tom 10\"" to 164.81f,
            "Tom 12\"" to 130.81f,
            "Surdo 16\"" to 82.41f
        ),
        "Metal / Punch" to listOf(
            "Bumbo 22\"" to 55.00f,
            "Caixa 14\"" to 220.00f,
            "Tom 10\"" to 174.61f,
            "Tom 12\"" to 146.83f,
            "Surdo 16\"" to 73.42f
        ),
        "Pop / Studio" to listOf(
            "Bumbo 20\"" to 65.41f,
            "Caixa 14\"" to 185.00f,
            "Tom 10\"" to 155.56f,
            "Tom 12\"" to 123.47f,
            "Surdo 14\"" to 92.50f
        )
    )

    val noteInfo = remember(detectedPitchHz) {
        StageStudioExtensions.analyzeFrequency(detectedPitchHz)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Cromático", "Cordas", "Bateria").forEachIndexed { idx, label ->
                val sel = mode == idx
                Surface(
                    onClick = { mode = idx },
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) AccentCyan else CardDark,
                    border = BorderStroke(1.dp, if (sel) AccentCyan else BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                        Text(
                            text = label,
                            color = if (sel) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        if (!inputEnabled) {
            ConsoleCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ative a entrada de áudio para afinar pelo microfone/USB",
                        color = AccentAmber,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = onEnableInput,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                    ) {
                        Text("Ativar IN", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        ConsoleCard {
            val isInTune = noteInfo != null && abs(noteInfo.cents) <= 5f
            val needleColor = when {
                noteInfo == null -> TextSecondary
                isInTune -> AccentGreen
                abs(noteInfo.cents) <= 15f -> AccentAmber
                else -> AccentRed
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = noteInfo?.noteName ?: "--",
                    color = needleColor,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (noteInfo != null) {
                        String.format(Locale.US, "%.1f Hz  •  %+.1f cents", noteInfo.detectedHz, noteInfo.cents)
                    } else {
                        "Toque uma nota ou pele..."
                    },
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(modifier = Modifier.height(12.dp))

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                ) {
                    val center = Offset(size.width / 2f, size.height * 0.9f)
                    val radius = minOf(size.width * 0.42f, size.height * 0.8f)

                    drawArc(
                        color = BorderSubtle,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 12f, cap = StrokeCap.Round)
                    )

                    drawArc(
                        color = AccentGreen.copy(alpha = 0.45f),
                        startAngle = 262f,
                        sweepAngle = 16f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 14f, cap = StrokeCap.Round)
                    )

                    val centsClamped = (noteInfo?.cents ?: 0f).coerceIn(-50f, 50f)
                    val angleDeg = -90f + (centsClamped / 50f) * 80f
                    val angleRad = Math.toRadians(angleDeg.toDouble())
                    val tip = Offset(
                        x = center.x + (radius * 0.88f * sin(angleRad)).toFloat(),
                        y = center.y - (radius * 0.88f * cos(angleRad)).toFloat()
                    )

                    drawLine(
                        color = needleColor,
                        start = center,
                        end = tip,
                        strokeWidth = 8f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = needleColor, radius = 10f, center = center)
                }
            }
        }

        if (mode == 1) {
            ConsoleCard {
                Text("AFINAÇÕES & TONS DE REFERÊNCIA", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEachIndexed { idx, (name, _) ->
                        val sel = selectedPresetIdx == idx
                        Surface(
                            onClick = { selectedPresetIdx = idx },
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) AccentCyan else CardElevated
                        ) {
                            Text(
                                text = name,
                                color = if (sel) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val strings = presets[selectedPresetIdx].second
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    strings.forEach { (note, freq) ->
                        Surface(
                            onClick = { onPlayTone(freq) },
                            shape = RoundedCornerShape(10.dp),
                            color = CardElevated,
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 10.dp)
                            ) {
                                Text(note, color = AccentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                Text("${freq.toInt()}Hz", color = TextSecondary, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }

        if (mode == 2) {
            ConsoleCard {
                Text("AFINAÇÃO DE BATERIA (FREQUÊNCIA FUNDAMENTAL)", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    drumPresets.forEachIndexed { idx, (name, _) ->
                        val sel = drumPresetIdx == idx
                        Surface(
                            onClick = { drumPresetIdx = idx },
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) AccentAmber else CardElevated
                        ) {
                            Text(
                                text = name,
                                color = if (sel) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val pieces = drumPresets[drumPresetIdx].second
                pieces.forEach { (pieceName, targetHz) ->
                    val diffHz = if (detectedPitchHz > 20f) detectedPitchHz - targetHz else null
                    Surface(
                        onClick = { onPlayTone(targetHz) },
                        shape = RoundedCornerShape(10.dp),
                        color = CardElevated,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(pieceName, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    text = "Alvo: ${String.format(Locale.US, "%.1f Hz", targetHz)}  (Toque para ouvir tom)",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }

                            if (diffHz != null && abs(diffHz) < 35f) {
                                val statusColor = if (abs(diffHz) <= 2.5f) AccentGreen else AccentAmber
                                Text(
                                    text = String.format(Locale.US, "%+.1f Hz", diffHz),
                                    color = statusColor,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace
                                )
                            } else {
                                Text("Ouvir", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GravacoesTabScreen(
    isRecording: Boolean,
    recElapsedSec: Int,
    recIncludeInput: Boolean,
    onToggleRecInput: (Boolean) -> Unit,
    recIncludeVs: Boolean,
    onToggleRecVs: (Boolean) -> Unit,
    recIncludeClick: Boolean,
    onToggleRecClick: (Boolean) -> Unit,
    recStereo: Boolean,
    onToggleRecStereo: (Boolean) -> Unit,
    onStartRec: () -> Unit,
    onStopRec: () -> Unit,
    recordings: List<File>,
    recordingsMeta: List<RecordingMetadata>,
    bands: List<BandProfile>,
    onRefreshRecordings: () -> Unit,
    onPlaybackStateChanged: (title: String?, playing: Boolean) -> Unit,
    onUpdateRecordingMeta: (fileName: String, customTitle: String, bandName: String, notes: String) -> Unit,
    onPromoteRecordingToSetlist: (file: File, meta: RecordingMetadata?, targetBandId: String, customSongTitle: String, detectedBpm: Float) -> Unit,
    onDeleteRecording: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var playingFilePath by remember { mutableStateOf<String?>(null) }
    var isPlaybackPaused by remember { mutableStateOf(false) }
    var playbackPosMs by remember { mutableIntStateOf(0) }
    var playbackDurMs by remember { mutableIntStateOf(0) }

    var editingRecordingFile by remember { mutableStateOf<File?>(null) }
    var promotingRecordingFile by remember { mutableStateOf<File?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedBandFilter by remember { mutableStateOf("Todas") }

    val metaByFileName = remember(recordingsMeta) {
        recordingsMeta.associateBy { it.fileName }
    }

    val availableFilterBands = remember(recordings, recordingsMeta, bands) {
        val fromBands = bands.map { it.name.trim() }.filter { it.isNotBlank() }
        val fromMeta = recordingsMeta.map { it.bandName.trim() }.filter { it.isNotBlank() }
        (listOf("Todas") + (fromBands + fromMeta).distinct())
    }

    val filteredRecordings = remember(recordings, metaByFileName, searchQuery, selectedBandFilter) {
        val q = searchQuery.trim().lowercase(Locale.getDefault())
        recordings.filter { file ->
            val meta = metaByFileName[file.name]
            val matchesBand = if (selectedBandFilter == "Todas") {
                true
            } else {
                (meta?.bandName ?: "").equals(selectedBandFilter, ignoreCase = true) ||
                    file.name.contains(selectedBandFilter.replace(" ", "_"), ignoreCase = true)
            }
            val matchesQuery = if (q.isEmpty()) {
                true
            } else {
                file.name.lowercase(Locale.getDefault()).contains(q) ||
                    (meta?.customTitle?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                    (meta?.bandName?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                    (meta?.notes?.lowercase(Locale.getDefault())?.contains(q) == true)
            }
            matchesBand && matchesQuery
        }
    }

    val latestRecPlaybackTitle by rememberUpdatedState(
        playingFilePath?.let { path ->
            val file = recordings.firstOrNull { it.absolutePath == path }
            val meta = file?.let { metaByFileName[it.name] }
            meta?.customTitle?.takeIf { it.isNotBlank() } ?: file?.nameWithoutExtension ?: "Gravação WAV"
        }
    )

    LaunchedEffect(playingFilePath, isPlaybackPaused) {
        val active = playingFilePath != null && !isPlaybackPaused
        onPlaybackStateChanged(latestRecPlaybackTitle, active)
        while (playingFilePath != null && !isPlaybackPaused) {
            if (NativeAudioBridge.isLoaded) {
                playbackPosMs = (NativeAudioBridge.getVsPositionSec() * 1000f).toInt()
                val dur = (NativeAudioBridge.getVsDurationSec() * 1000f).toInt()
                if (dur > 0) playbackDurMs = dur
                if (!NativeAudioBridge.isVsPlaying()) {
                    playingFilePath = null
                    isPlaybackPaused = false
                    playbackPosMs = 0
                    break
                }
            }
            delay(120L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onPlaybackStateChanged(null, false)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ConsoleCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("GRAVADOR AO VIVO (WAV 48 kHz)", color = AccentRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    if (isRecording) {
                        Text(
                            text = "REC ${StageStudioExtensions.formatSeconds(recElapsedSec.toFloat())}",
                            color = AccentRed,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToggleChip("Entrada", recIncludeInput, Modifier.weight(1f)) { onToggleRecInput(!recIncludeInput) }
                    ToggleChip("VS", recIncludeVs, Modifier.weight(1f)) { onToggleRecVs(!recIncludeVs) }
                    ToggleChip("Click", recIncludeClick, Modifier.weight(1f)) { onToggleRecClick(!recIncludeClick) }
                    ToggleChip(if (recStereo) "Estéreo" else "Mono", recStereo, Modifier.weight(1f)) {
                        onToggleRecStereo(!recStereo)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = { if (isRecording) onStopRec() else onStartRec() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) AccentAmber else AccentRed,
                        contentColor = if (isRecording) Color.Black else Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = if (isRecording) "PARAR E SALVAR GRAVAÇÃO (PARA VS/CLICK)" else "INICIAR GRAVAÇÃO WAV",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        item {
            ConsoleCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GRAVAÇÕES SALVAS (${filteredRecordings.size}/${recordings.size})",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    IconButton(onClick = onRefreshRecordings) {
                        Icon(Icons.Default.Refresh, contentDescription = "Atualizar", tint = AccentCyan)
                    }
                }

                if (recordings.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Buscar por nome, banda ou anotação...", color = TextSecondary, fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Limpar", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (availableFilterBands.size > 1) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableFilterBands.forEach { bandFilter ->
                                val selected = selectedBandFilter.equals(bandFilter, ignoreCase = true)
                                Surface(
                                    onClick = { selectedBandFilter = bandFilter },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) AccentCyan else CardElevated,
                                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                                ) {
                                    Text(
                                        text = bandFilter,
                                        color = if (selected) Color.Black else TextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (filteredRecordings.isEmpty()) {
            item {
                ConsoleCard {
                    Text(
                        text = if (recordings.isEmpty()) {
                            "Nenhuma gravação encontrada ainda."
                        } else {
                            "Nenhuma gravação corresponde ao filtro atual."
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(filteredRecordings, key = { it.absolutePath }) { file ->
                val isThisPlaying = playingFilePath == file.absolutePath
                val meta = metaByFileName[file.name]
                val displayTitle = meta?.customTitle?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
                val sizeKb = file.length() / 1024L
                val estimatedDurMs = remember(file.absolutePath, file.length()) { estimateWavDurationMs(file) }
                val durLabel = if (estimatedDurMs > 0) {
                    StageStudioExtensions.formatSeconds(estimatedDurMs / 1000f)
                } else {
                    ""
                }

                ConsoleCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayTitle,
                                    color = if (isThisPlaying) AccentGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitleParts = buildList {
                                    if (!meta?.bandName.isNullOrBlank()) add(meta!!.bandName)
                                    if (durLabel.isNotEmpty()) add(durLabel)
                                    add("$sizeKb KB")
                                }
                                Text(
                                    text = subtitleParts.joinToString(" • "),
                                    color = if (!meta?.bandName.isNullOrBlank()) AccentCyan else TextSecondary,
                                    fontSize = 11.sp
                                )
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
                                IconButton(
                                    onClick = {
                                        if (isThisPlaying) {
                                            if (isPlaybackPaused) {
                                                NativeAudioBridge.setVsPlaying(true)
                                                isPlaybackPaused = false
                                            } else {
                                                NativeAudioBridge.setVsPlaying(false)
                                                isPlaybackPaused = true
                                            }
                                        } else {
                                            scope.launch {
                                                NativeAudioBridge.setVsPlaying(false)
                                                val ok = StageStudioExtensions.loadRecordingFileToEngine(context, file)
                                                if (ok) {
                                                    NativeAudioBridge.setVsRouting(NativeAudioBridge.ROUTE_LR)
                                                    NativeAudioBridge.setVsVolume(1.0f)
                                                    NativeAudioBridge.seekVs(0f)
                                                    NativeAudioBridge.setVsPlaying(true)
                                                    playingFilePath = file.absolutePath
                                                    isPlaybackPaused = false
                                                    playbackPosMs = 0
                                                    val dur = (NativeAudioBridge.getVsDurationSec() * 1000f).toInt()
                                                    playbackDurMs = if (dur > 0) dur else estimatedDurMs
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Ouvir",
                                        tint = if (isThisPlaying && !isPlaybackPaused) AccentAmber else AccentGreen
                                    )
                                }

                                IconButton(onClick = { editingRecordingFile = file }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Renomear / Detalhes", tint = AccentCyan)
                                }

                                IconButton(
                                    onClick = {
                                        try {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file
                                            )
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "audio/wav"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(sendIntent, "Compartilhar Gravação"))
                                        } catch (_: Exception) {
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = AccentCyan)
                                }

                                IconButton(
                                    onClick = {
                                        if (isThisPlaying) {
                                            NativeAudioBridge.setVsPlaying(false)
                                            playingFilePath = null
                                            isPlaybackPaused = false
                                        }
                                        onDeleteRecording(file)
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = AccentRed)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                onClick = { promotingRecordingFile = file },
                                shape = RoundedCornerShape(8.dp),
                                color = AccentAmber.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.75f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "Enviar para Setlist (Auto BPM)",
                                        color = AccentAmber,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        if (isThisPlaying && playbackDurMs > 0) {
                            Column {
                                Slider(
                                    value = playbackPosMs.coerceIn(0, playbackDurMs).toFloat(),
                                    onValueChange = { newPos ->
                                        playbackPosMs = newPos.toInt()
                                        NativeAudioBridge.seekVs(newPos / 1000f)
                                    },
                                    valueRange = 0f..playbackDurMs.toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentGreen,
                                        activeTrackColor = AccentGreen
                                    ),
                                    modifier = Modifier.height(26.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = StageStudioExtensions.formatSeconds(playbackPosMs / 1000f),
                                        color = TextSecondary,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = if (isPlaybackPaused) "PAUSADO (Toque Play para continuar)" else "TOCANDO (Motor C++ 48kHz)",
                                        color = if (isPlaybackPaused) AccentAmber else AccentGreen,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = StageStudioExtensions.formatSeconds(playbackDurMs / 1000f),
                                        color = TextSecondary,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingRecordingFile != null) {
        val targetFile = editingRecordingFile!!
        val existingMeta = metaByFileName[targetFile.name]
        RecordingMetaDialog(
            file = targetFile,
            initialMeta = existingMeta,
            bands = bands,
            onDismiss = { editingRecordingFile = null },
            onSave = { title, bandName, notes ->
                onUpdateRecordingMeta(targetFile.name, title, bandName, notes)
                editingRecordingFile = null
            }
        )
    }

    if (promotingRecordingFile != null) {
        val targetFile = promotingRecordingFile!!
        val existingMeta = metaByFileName[targetFile.name]
        PromoteRecordingToSetlistDialog(
            file = targetFile,
            meta = existingMeta,
            bands = bands,
            onDismiss = { promotingRecordingFile = null },
            onConfirm = { targetBandId, customSongTitle, detectedBpm ->
                onPromoteRecordingToSetlist(targetFile, existingMeta, targetBandId, customSongTitle, detectedBpm)
                promotingRecordingFile = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PromoteRecordingToSetlistDialog(
    file: File,
    meta: RecordingMetadata?,
    bands: List<BandProfile>,
    onDismiss: () -> Unit,
    onConfirm: (targetBandId: String, customSongTitle: String, detectedBpm: Float) -> Unit
) {
    val initialBand = remember(bands, meta) {
        bands.firstOrNull { it.name.equals(meta?.bandName, ignoreCase = true) } ?: bands.firstOrNull()
    }
    var selectedBandId by remember { mutableStateOf(initialBand?.id ?: "") }
    var songTitle by remember {
        mutableStateOf(
            meta?.customTitle?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
        )
    }
    var detectedBpm by remember { mutableFloatStateOf(initialBand?.defaultBpm ?: 120f) }
    var isAnalyzingBpm by remember { mutableStateOf(true) }
    var bpmStatusText by remember { mutableStateOf("Analisando batidas e transientes do WAV...") }

    LaunchedEffect(file.absolutePath) {
        isAnalyzingBpm = true
        val estimated = StageStudioExtensions.detectWavBpm(file)
        if (estimated != null && estimated > 0f) {
            detectedBpm = estimated
            bpmStatusText = "BPM detectado automaticamente pelo áudio (${estimated.toInt()} BPM)"
        } else {
            bpmStatusText = "Não foi possível detectar batida nítida — ajuste manualmente se desejar"
        }
        isAnalyzingBpm = false
    }

    Dialog(onDismissRequest = onDismiss) {
        ConsoleCard {
            Text(
                text = "ENVIAR GRAVAÇÃO PARA SETLIST",
                color = AccentAmber,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "A gravação ficará vinculada no Palco para tocar junto com o metrônomo e o gravador de vídeo.",
                color = TextSecondary,
                fontSize = 11.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            StageTextField(
                value = songTitle,
                onValueChange = { songTitle = it },
                label = "Nome da Música no Setlist"
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text("Banda de destino", color = TextSecondary, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                bands.forEach { band ->
                    val sel = band.id == selectedBandId
                    Surface(
                        onClick = { selectedBandId = band.id },
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) AccentCyan else CardElevated,
                        border = BorderStroke(1.dp, if (sel) AccentCyan else BorderSubtle)
                    ) {
                        Text(
                            text = band.name,
                            color = if (sel) Color.Black else TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardElevated,
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ANDAMENTO (BPM)",
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SmallStepButton("-1") { detectedBpm = (detectedBpm - 1f).coerceIn(30f, 300f) }
                            Text(
                                text = "${detectedBpm.toInt()}",
                                color = TextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            SmallStepButton("+1") { detectedBpm = (detectedBpm + 1f).coerceIn(30f, 300f) }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = bpmStatusText,
                        color = if (isAnalyzingBpm) AccentAmber else AccentGreen,
                        fontSize = 11.sp
                    )
                    if (!isAnalyzingBpm) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallStepButton("÷ 2 (${(detectedBpm / 2f).toInt()})") {
                                val half = detectedBpm / 2f
                                if (half >= 30f) detectedBpm = half
                            }
                            SmallStepButton("× 2 (${(detectedBpm * 2f).toInt()})") {
                                val dbl = detectedBpm * 2f
                                if (dbl <= 300f) detectedBpm = dbl
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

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
                        if (selectedBandId.isNotBlank()) {
                            onConfirm(selectedBandId, songTitle, detectedBpm)
                        }
                    },
                    enabled = !isAnalyzingBpm && selectedBandId.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = Color.Black)
                ) {
                    Text("Adicionar ao Setlist", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingMetaDialog(
    file: File,
    initialMeta: RecordingMetadata?,
    bands: List<BandProfile>,
    onDismiss: () -> Unit,
    onSave: (customTitle: String, bandName: String, notes: String) -> Unit
) {
    var title by remember { mutableStateOf(initialMeta?.customTitle?.ifBlank { file.nameWithoutExtension } ?: file.nameWithoutExtension) }
    var bandName by remember { mutableStateOf(initialMeta?.bandName ?: "") }
    var notes by remember { mutableStateOf(initialMeta?.notes ?: "") }

    Dialog(onDismissRequest = onDismiss) {
        ConsoleCard {
            Text("DETALHES DA GRAVAÇÃO", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Arquivo: ${file.name}",
                color = TextSecondary,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            StageTextField(
                value = title,
                onValueChange = { title = it },
                label = "Título da gravação (ex: Ensaio Torre de Paineira)"
            )
            Spacer(modifier = Modifier.height(8.dp))
            StageTextField(
                value = bandName,
                onValueChange = { bandName = it },
                label = "Banda / Projeto"
            )

            if (bands.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bands.forEach { b ->
                        val selected = bandName.equals(b.name, ignoreCase = true)
                        Surface(
                            onClick = { bandName = b.name },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) AccentCyan else CardElevated,
                            border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                        ) {
                            Text(
                                text = b.name,
                                color = if (selected) Color.Black else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            StageTextField(
                value = notes,
                onValueChange = { notes = it },
                label = "Anotações (take, andamento, ajustes)"
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancelar", color = TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSave(title, bandName, notes) },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                ) {
                    Text("Salvar", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun OnlineSongSearchDialog(
    defaultArtist: String,
    defaultBpm: Float,
    defaultTimeSigNum: Int,
    defaultTimeSigDen: Int,
    onDismiss: () -> Unit,
    onImportSong: (SetlistSong) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isFetchingDetails by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OnlineSongCandidate>>(emptyList()) }

    fun triggerSearch() {
        val clean = query.trim()
        if (clean.isEmpty()) return
        isSearching = true
        errorMessage = null
        scope.launch {
            when (val res = StageStudioExtensions.searchOnlineSongs(clean)) {
                is OnlineSongSearchResult.Success -> {
                    results = res.results
                    if (res.results.isEmpty()) {
                        errorMessage = "Nenhuma música encontrada para \"$clean\"."
                    }
                }
                is OnlineSongSearchResult.Error -> {
                    errorMessage = res.message
                    results = emptyList()
                }
            }
            isSearching = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ConsoleCard(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BUSCAR MÚSICA ONLINE",
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Importa título, artista, BPM real e letra automaticamente",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Fechar", color = TextSecondary)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Ex: Iron Maiden The Trooper...", color = TextSecondary, fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentAmber,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )

                Button(
                    onClick = { triggerSearch() },
                    enabled = !isSearching && !isFetchingDetails,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Buscar")
                }
            }

            if (isSearching || isFetchingDetails) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    color = AccentAmber,
                    trackColor = CardElevated,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (isFetchingDetails) "Buscando BPM e letra da música..." else "Pesquisando catálogo...",
                    color = AccentAmber,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(errorMessage!!, color = AccentRed, fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(results) { item ->
                    Surface(
                        onClick = {
                            if (!isFetchingDetails) {
                                isFetchingDetails = true
                                scope.launch {
                                    val resolved = StageStudioExtensions.enrichOnlineSongCandidate(
                                        candidate = item,
                                        fallbackBpm = defaultBpm
                                    )
                                    isFetchingDetails = false
                                    onImportSong(
                                        SetlistSong(
                                            title = resolved.title,
                                            artist = resolved.artist.ifBlank { defaultArtist },
                                            bpm = resolved.bpm,
                                            timeSigNum = defaultTimeSigNum,
                                            timeSigDen = defaultTimeSigDen,
                                            lyrics = resolved.lyrics,
                                            notes = if (resolved.album.isNotBlank()) "Álbum: ${resolved.album}" else ""
                                        )
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = CardElevated,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(item.artist)
                                        if (item.album.isNotBlank()) append(" • ${item.album}")
                                    },
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = AccentCyan.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = if (item.bpm > 0f) "${item.bpm.toInt()} BPM" else "+ Importar",
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileDialog(
    profile: UserProfile,
    splashEnabled: Boolean,
    onToggleSplash: (Boolean) -> Unit,
    installedVersion: String,
    availableUpdate: AppReleaseInfo?,
    isCheckingUpdate: Boolean,
    isDownloadingUpdate: Boolean,
    updateDownloadProgress: Int,
    updateStatusMessage: String?,
    onCheckUpdatesNow: () -> Unit,
    onInstallUpdateNow: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (UserProfile) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    var name by remember { mutableStateOf(profile.displayName) }
    var instrument by remember { mutableStateOf(profile.instrument) }
    var rigNotes by remember { mutableStateOf(profile.rigNotes) }

    Dialog(onDismissRequest = onDismiss) {
        ConsoleCard(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Text("PERFIL DO MÚSICO & BACKUP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(10.dp))

            StageTextField(value = name, onValueChange = { name = it }, label = "Nome / Apelido")
            Spacer(modifier = Modifier.height(8.dp))
            StageTextField(value = instrument, onValueChange = { instrument = it }, label = "Instrumento Principal")
            Spacer(modifier = Modifier.height(8.dp))
            StageTextField(value = rigNotes, onValueChange = { rigNotes = it }, label = "Equipamento / Rig")

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardElevated,
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tela de Abertura & Riff",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "Exibe logo animado com riff ao abrir o app",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = splashEnabled,
                        onCheckedChange = onToggleSplash,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = AccentCyan
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardElevated,
                border = BorderStroke(1.dp, if (availableUpdate != null) AccentAmber else BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ATUALIZAÇÃO DO APP (v$installedVersion)",
                                color = AccentAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = updateStatusMessage ?: "Verifica releases automáticas no GitHub",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        if (availableUpdate != null && !isDownloadingUpdate) {
                            Button(
                                onClick = onInstallUpdateNow,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AccentAmber,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Baixar v${availableUpdate.versionName}", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        } else if (!isDownloadingUpdate) {
                            OutlinedButton(
                                onClick = onCheckUpdatesNow,
                                enabled = !isCheckingUpdate,
                                border = BorderStroke(1.dp, AccentCyan),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isCheckingUpdate) "Buscando..." else "Verificar",
                                    color = AccentCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (isDownloadingUpdate) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (updateDownloadProgress / 100f).coerceIn(0f, 1f) },
                            color = AccentAmber,
                            trackColor = BgDark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            text = "Baixando instalador APK... $updateDownloadProgress%",
                            color = AccentAmber,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onExportBackup,
                    border = BorderStroke(1.dp, AccentCyan),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Exportar JSON", color = AccentCyan, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onImportBackup,
                    border = BorderStroke(1.dp, AccentGreen),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Importar JSON", color = AccentGreen, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        onSave(
                            profile.copy(
                                displayName = name.ifBlank { "Músico" },
                                instrument = instrument,
                                rigNotes = rigNotes
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                ) {
                    Text("Salvar", fontWeight = FontWeight.Bold)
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
    onSelectBand: (BandProfile) -> Unit,
    onCreateBand: (String, String, String) -> Unit,
    onUpdateBand: (BandProfile) -> Unit,
    onDeleteBand: (String) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var newGenre by remember { mutableStateOf("") }
    var newPlaylistUrl by remember { mutableStateOf("") }
    var editingBand by remember { mutableStateOf<BandProfile?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        ConsoleCard(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Text("GERENCIAR BANDAS & PLAYLISTS", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))

            bands.forEach { band ->
                val active = band.id == activeBandId
                val isEditingThis = editingBand?.id == band.id
                Surface(
                    onClick = { if (!isEditingThis) onSelectBand(band) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) AccentCyan.copy(alpha = 0.16f) else CardElevated,
                    border = BorderStroke(1.dp, if (active) AccentCyan else BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    if (isEditingThis) {
                        var editName by remember(band.id) { mutableStateOf(band.name) }
                        var editGenre by remember(band.id) { mutableStateOf(band.genre) }
                        var editPlaylist by remember(band.id) { mutableStateOf(band.spotifyPlaylistUrl) }

                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Editando Banda", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            StageTextField(value = editName, onValueChange = { editName = it }, label = "Nome da Banda")
                            Spacer(modifier = Modifier.height(6.dp))
                            StageTextField(value = editGenre, onValueChange = { editGenre = it }, label = "Estilo")
                            Spacer(modifier = Modifier.height(6.dp))
                            StageTextField(
                                value = editPlaylist,
                                onValueChange = { editPlaylist = it },
                                label = "Playlist Spotify da Banda (URL)",
                                placeholder = "https://open.spotify.com/playlist/..."
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { editingBand = null }) {
                                    Text("Cancelar", color = TextSecondary, fontSize = 12.sp)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(
                                    onClick = {
                                        onUpdateBand(
                                            band.copy(
                                                name = editName.ifBlank { band.name },
                                                genre = editGenre,
                                                spotifyPlaylistUrl = editPlaylist.trim()
                                            )
                                        )
                                        editingBand = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                                ) {
                                    Text("Salvar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = band.name,
                                        color = if (active) AccentCyan else TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (band.spotifyPlaylistUrl.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        MiniBadge("SPOTIFY", AccentGreen)
                                    }
                                }
                                Text(
                                    text = "${band.genre} • ${band.songs.size} músicas",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { editingBand = band },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Editar Banda", tint = AccentCyan, modifier = Modifier.size(16.dp))
                                }
                                if (bands.size > 1) {
                                    IconButton(
                                        onClick = { onDeleteBand(band.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remover", tint = AccentRed, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = BorderSubtle)
            Spacer(modifier = Modifier.height(10.dp))

            Text("NOVA BANDA", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            StageTextField(value = newName, onValueChange = { newName = it }, label = "Nome da Banda")
            Spacer(modifier = Modifier.height(6.dp))
            StageTextField(value = newGenre, onValueChange = { newGenre = it }, label = "Estilo (ex: Hard Rock / Heavy Metal)")
            Spacer(modifier = Modifier.height(6.dp))
            StageTextField(
                value = newPlaylistUrl,
                onValueChange = { newPlaylistUrl = it },
                label = "Playlist Spotify da Banda (opcional)",
                placeholder = "https://open.spotify.com/playlist/..."
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    if (newName.isNotBlank()) {
                        onCreateBand(newName.trim(), newGenre.trim(), newPlaylistUrl.trim())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Criar e Ativar Banda", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HardwareDialog(
    hwStatus: HardwareAudioStatus,
    isOutActive: Boolean,
    isInActive: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        ConsoleCard {
            Text("HARDWARE DE ÁUDIO (OBOE 48 kHz)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(10.dp))

            Text("Saída Ativa: ${hwStatus.outputLabel}", color = TextPrimary, fontSize = 13.sp)
            Text("Entrada Ativa: ${hwStatus.inputLabel}", color = TextPrimary, fontSize = 13.sp)
            Text(
                text = "Interface USB: ${if (hwStatus.isUsbConnected) "Conectada (${hwStatus.usbName})" else "Não conectada"}",
                color = if (hwStatus.isUsbConnected) AccentGreen else TextSecondary,
                fontSize = 13.sp
            )
            Text(
                text = "Stream Saída: ${if (isOutActive) "Rodando" else "Parado"}  |  Entrada: ${if (isInActive) "Rodando" else "Desligada"}",
                color = TextSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(onClick = onRefresh) {
                    Text("Reiniciar Streams", color = AccentCyan)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                ) {
                    Text("Fechar", fontWeight = FontWeight.Bold)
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
    recordingsMeta: List<RecordingMetadata>,
    onImportVs: () -> Unit,
    onDeleteVs: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (SetlistSong) -> Unit
) {
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var bpmText by remember { mutableStateOf(song.bpm.toInt().toString()) }
    var num by remember { mutableIntStateOf(song.timeSigNum) }
    var den by remember { mutableIntStateOf(song.timeSigDen) }
    var key by remember { mutableStateOf(song.musicalKey) }
    var tuning by remember { mutableStateOf(song.tuning) }
    var spotifyUrl by remember { mutableStateOf(song.spotifyUrl) }
    var notes by remember { mutableStateOf(song.notes) }
    var lyrics by remember { mutableStateOf(song.lyrics) }
    var selectedVsId by remember(song.vsTrackId) { mutableStateOf(song.vsTrackId) }
    var selectedRecFileName by remember(song.linkedRecordingFileName) { mutableStateOf(song.linkedRecordingFileName) }

    val metaByFileName = remember(recordingsMeta) { recordingsMeta.associateBy { it.fileName } }

    Dialog(onDismissRequest = onDismiss) {
        ConsoleCard(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = if (isNew) "NOVA MÚSICA NO SETLIST" else "EDITAR MÚSICA",
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            StageTextField(value = title, onValueChange = { title = it }, label = "Nome da Música")
            Spacer(modifier = Modifier.height(6.dp))
            StageTextField(value = artist, onValueChange = { artist = it }, label = "Artista / Banda")
            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StageTextField(
                    value = bpmText,
                    onValueChange = { bpmText = it.filter { c -> c.isDigit() } },
                    label = "BPM",
                    modifier = Modifier.weight(1f)
                )
                StageTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = "Tom (ex: Em)",
                    modifier = Modifier.weight(1f)
                )
                StageTextField(
                    value = tuning,
                    onValueChange = { tuning = it },
                    label = "Afinação",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("Compasso", color = TextSecondary, fontSize = 11.sp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(2 to 4, 3 to 4, 4 to 4, 5 to 4, 6 to 8, 7 to 8, 12 to 8).forEach { (n, d) ->
                    val sel = num == n && den == d
                    Surface(
                        onClick = { num = n; den = d },
                        shape = RoundedCornerShape(6.dp),
                        color = if (sel) AccentCyan else CardElevated
                    ) {
                        Text(
                            text = "$n/$d",
                            color = if (sel) Color.Black else TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            StageTextField(
                value = spotifyUrl,
                onValueChange = { spotifyUrl = it },
                label = "Link Spotify da Música (opcional)",
                placeholder = "https://open.spotify.com/track/..."
            )
            Spacer(modifier = Modifier.height(6.dp))
            StageTextField(value = notes, onValueChange = { notes = it }, label = "Anotações de Palco")
            Spacer(modifier = Modifier.height(6.dp))
            StageTextField(
                value = lyrics,
                onValueChange = { lyrics = it },
                label = "Letra / Cifra (opcional)",
                placeholder = "Cole ou edite a letra da música aqui..."
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("VS Vinculado (${vsLibrary.size})", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                TextButton(onClick = onImportVs) {
                    Text("+ Importar Áudio", color = AccentGreen, fontSize = 12.sp)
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
                        color = if (selectedVsId == null) Color.Black else TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }

                vsLibrary.forEach { vs ->
                    val sel = selectedVsId == vs.id
                    Surface(
                        onClick = {
                            selectedVsId = vs.id
                            selectedRecFileName = null
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) AccentGreen else CardElevated
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp)
                        ) {
                            Text(
                                text = vs.title,
                                color = if (sel) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Remover VS",
                                tint = if (sel) Color.Black else AccentRed,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        if (selectedVsId == vs.id) selectedVsId = null
                                        onDeleteVs(vs.id)
                                    }
                            )
                        }
                    }
                }
            }

            if (recordings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Ou vincular Gravação do App (${recordings.size})",
                    color = AccentAmber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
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
                            color = if (selectedRecFileName == null) Color.Black else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    recordings.forEach { recFile ->
                        val sel = selectedRecFileName == recFile.name
                        val label = metaByFileName[recFile.name]?.customTitle?.takeIf { it.isNotBlank() }
                            ?: recFile.nameWithoutExtension
                        Surface(
                            onClick = {
                                selectedRecFileName = recFile.name
                                selectedVsId = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) AccentAmber else CardElevated
                        ) {
                            Text(
                                text = label,
                                color = if (sel) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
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
                                title = title.trim(),
                                artist = artist.trim(),
                                bpm = parsedBpm,
                                timeSigNum = num,
                                timeSigDen = den,
                                musicalKey = key.trim(),
                                tuning = tuning.trim(),
                                spotifyUrl = spotifyUrl.trim(),
                                notes = notes.trim(),
                                lyrics = lyrics.trim(),
                                vsTrackId = selectedVsId,
                                linkedRecordingFileName = selectedRecFileName
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                ) {
                    Text("Salvar Música", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ConsoleCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = CardDark,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            content = content
        )
    }
}

@Composable
private fun SmallStepButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = CardElevated,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Text(
            text = label,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun RoutingSelector(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val options = listOf(
            NativeAudioBridge.ROUTE_L to "L",
            NativeAudioBridge.ROUTE_R to "R",
            NativeAudioBridge.ROUTE_LR to "L+R"
        )
        options.forEach { (mode, label) ->
            val active = selected == mode
            Surface(
                onClick = { onSelect(mode) },
                shape = RoundedCornerShape(6.dp),
                color = if (active) AccentCyan else CardElevated,
                border = BorderStroke(1.dp, if (active) AccentCyan else BorderSubtle)
            ) {
                Text(
                    text = label,
                    color = if (active) Color.Black else TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun LabeledDbSlider(
    label: String,
    valueDb: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextSecondary, fontSize = 11.sp)
            Text(
                text = String.format(Locale.US, "%+.1f dB", valueDb),
                color = AccentCyan,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = valueDb,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
        )
    }
}

@Composable
private fun ToggleChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) AccentCyan.copy(alpha = 0.22f) else CardElevated,
        border = BorderStroke(1.dp, if (active) AccentCyan else BorderSubtle),
        modifier = modifier
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = label,
                color = if (active) AccentCyan else TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun StageTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = ""
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = if (placeholder.isNotEmpty()) {
            { Text(placeholder, fontSize = 12.sp, color = TextSecondary) }
        } else null,
        singleLine = label != "Letra / Cifra (opcional)",
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentCyan,
            unfocusedBorderColor = BorderSubtle,
            focusedLabelColor = AccentCyan,
            unfocusedLabelColor = TextSecondary,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun StageBottomNavBar(
    currentTab: Int,
    isRecording: Boolean,
    isVideoRecording: Boolean,
    onSelectTab: (Int) -> Unit
) {
    val tabs = listOf("Palco", "Mixer", "Afinador", "Gravador", "Vídeo")
    Surface(
        color = CardDark,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Column {
            HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    val selected = currentTab == idx
                    Surface(
                        onClick = { onSelectTab(idx) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentCyan.copy(alpha = 0.2f) else Color.Transparent,
                        border = BorderStroke(1.dp, if (selected) AccentCyan else Color.Transparent),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 10.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) AccentCyan else TextSecondary,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                            if (idx == 3 && isRecording) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(AccentRed)
                                )
                            }
                            if (idx == 4 && isVideoRecording) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(AccentRed)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
