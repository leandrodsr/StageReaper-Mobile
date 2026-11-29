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
import androidx.compose.runtime.mutableLongStateOf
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
import android.os.Environment
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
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

private data class SavedMixerPrefs(
    val masterVolume: Float = 1.0f,
    val activePreset: String = "Direto Momix",
    val inputGainDb: Float = 0f,
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
    val hpfEnabled: Boolean = false,
    val gateEnabled: Boolean = false,
    val compEnabled: Boolean = false,
    val limiterEnabled: Boolean = true
)

private fun loadMixerPrefs(context: Context): SavedMixerPrefs {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    return SavedMixerPrefs(
        masterVolume = prefs.getFloat("mixer_master_vol", 1.0f).coerceIn(0f, 1.3f),
        activePreset = prefs.getString("mixer_preset", "Direto Momix") ?: "Direto Momix",
        inputGainDb = prefs.getFloat("mixer_gain_db", 0f).coerceIn(-18f, 18f),
        eqLowDb = prefs.getFloat("mixer_eq_low", 0f).coerceIn(-12f, 12f),
        eqMidDb = prefs.getFloat("mixer_eq_mid", 0f).coerceIn(-12f, 12f),
        eqHighDb = prefs.getFloat("mixer_eq_high", 0f).coerceIn(-12f, 12f),
        hpfEnabled = prefs.getBoolean("mixer_hpf", false),
        gateEnabled = prefs.getBoolean("mixer_gate", false),
        compEnabled = prefs.getBoolean("mixer_comp", false),
        limiterEnabled = prefs.getBoolean("mixer_limiter", true)
    )
}

private fun saveMixerPrefs(context: Context, m: SavedMixerPrefs) {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    prefs.edit()
        .putFloat("mixer_master_vol", m.masterVolume)
        .putString("mixer_preset", m.activePreset)
        .putFloat("mixer_gain_db", m.inputGainDb)
        .putFloat("mixer_eq_low", m.eqLowDb)
        .putFloat("mixer_eq_mid", m.eqMidDb)
        .putFloat("mixer_eq_high", m.eqHighDb)
        .putBoolean("mixer_hpf", m.hpfEnabled)
        .putBoolean("mixer_gate", m.gateEnabled)
        .putBoolean("mixer_comp", m.compEnabled)
        .putBoolean("mixer_limiter", m.limiterEnabled)
        .apply()
}

private fun loadWorkspaceFromPrefs(context: Context): StageWorkspace {
    val prefs = context.getSharedPreferences("stagereaper_prefs", Context.MODE_PRIVATE)
    val raw = prefs.getString("workspace_json", null)
    val parsed = StageWorkspace.fromJsonString(raw)
    if (raw.isNullOrBlank()) return parsed
    val relinked = parsed.relinkMissingFiles(context)
    if (relinked != parsed) {
        saveWorkspaceToPrefs(context, relinked)
    }
    return relinked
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

private suspend fun exportCompleteWorkspaceZip(
    context: Context,
    destUri: Uri,
    workspace: StageWorkspace
): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
        var packagedFiles = 0
        val rawOut = context.contentResolver.openOutputStream(destUri)
            ?: throw IllegalStateException("Não foi possível abrir destino para salvar o ZIP")

        ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
            // 1. Workspace JSON (bandas, setlists, letras, vínculos, perfil)
            val wsBytes = workspace.toJsonString().toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("workspace.json"))
            zos.write(wsBytes)
            zos.closeEntry()
            packagedFiles++

            // 2. Mixer & App Preferences JSON
            val m = loadMixerPrefs(context)
            val mixerJson = JSONObject().apply {
                put("masterVolume", m.masterVolume.toDouble())
                put("activePreset", m.activePreset)
                put("inputGainDb", m.inputGainDb.toDouble())
                put("eqLowDb", m.eqLowDb.toDouble())
                put("eqMidDb", m.eqMidDb.toDouble())
                put("eqHighDb", m.eqHighDb.toDouble())
                put("hpfEnabled", m.hpfEnabled)
                put("gateEnabled", m.gateEnabled)
                put("compEnabled", m.compEnabled)
                put("limiterEnabled", m.limiterEnabled)
                put("splashEnabled", isSplashEnabledInPrefs(context))
            }.toString(2).toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("mixer_prefs.json"))
            zos.write(mixerJson)
            zos.closeEntry()
            packagedFiles++

            val addedEntryNames = HashSet<String>()
            fun addFileToZip(entryPath: String, file: File) {
                if (!file.exists() || !file.isFile || file.length() <= 0L) return
                if (!addedEntryNames.add(entryPath)) return
                zos.putNextEntry(ZipEntry(entryPath))
                FileInputStream(file).use { fis ->
                    BufferedInputStream(fis).copyTo(zos, bufferSize = 16 * 1024)
                }
                zos.closeEntry()
                packagedFiles++
            }

            // 3. Backing Tracks / VS em cache
            workspace.bands.forEach { band ->
                band.vsLibrary.forEach { vs ->
                    val f = File(vs.filePath)
                    if (f.exists()) {
                        addFileToZip("vs_cache/${f.name}", f)
                    }
                }
            }
            File(context.filesDir, "vs_cache").listFiles()?.forEach { f ->
                addFileToZip("vs_cache/${f.name}", f)
            }

            // 4. Gravações WAV
            StageStudioExtensions.listRecordings(context).forEach { wav ->
                addFileToZip("recordings/${wav.name}", wav)
            }

            // 5. Vídeos MP4 gravados pelo app
            val videoDirs = listOfNotNull(
                File(context.filesDir, "videos"),
                context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                File(context.getExternalFilesDir(null), "videos")
            )
            videoDirs.forEach { dir ->
                if (dir.exists() && dir.isDirectory) {
                    dir.listFiles()?.forEach { vf ->
                        if (vf.extension.equals("mp4", ignoreCase = true)) {
                            addFileToZip("videos/${vf.name}", vf)
                        }
                    }
                }
            }
        }
        packagedFiles
    }
}

private data class ZipRestoreSummary(
    val workspace: StageWorkspace,
    val mixerPrefs: SavedMixerPrefs?,
    val restoredMediaCount: Int
)

private suspend fun importCompleteWorkspaceZip(
    context: Context,
    srcUri: Uri
): Result<ZipRestoreSummary> = withContext(Dispatchers.IO) {
    runCatching {
        val rawIn = context.contentResolver.openInputStream(srcUri)
            ?: throw IllegalStateException("Não foi possível ler o arquivo selecionado")

        var workspaceJsonRaw: String? = null
        var mixerJsonRaw: String? = null
        var restoredMedia = 0

        val vsCacheDir = File(context.filesDir, "vs_cache").apply { mkdirs() }
        val recDir = StageStudioExtensions.listRecordings(context).firstOrNull()?.parentFile
            ?: File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "StageReaper_Recordings").apply { mkdirs() }
        val moviesDir = (context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: File(context.filesDir, "videos")).apply { mkdirs() }

        ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val safeName = File(entry.name).name
                    when {
                        entry.name == "workspace.json" -> {
                            workspaceJsonRaw = zis.readBytes().toString(Charsets.UTF_8)
                        }
                        entry.name == "mixer_prefs.json" -> {
                            mixerJsonRaw = zis.readBytes().toString(Charsets.UTF_8)
                        }
                        entry.name.startsWith("vs_cache/") && safeName.isNotBlank() -> {
                            val target = File(vsCacheDir, safeName)
                            FileOutputStream(target).use { fos ->
                                zis.copyTo(fos, bufferSize = 16 * 1024)
                            }
                            restoredMedia++
                        }
                        entry.name.startsWith("recordings/") && safeName.isNotBlank() -> {
                            val target = File(recDir, safeName)
                            FileOutputStream(target).use { fos ->
                                zis.copyTo(fos, bufferSize = 16 * 1024)
                            }
                            restoredMedia++
                        }
                        entry.name.startsWith("videos/") && safeName.isNotBlank() -> {
                            val target = File(moviesDir, safeName)
                            FileOutputStream(target).use { fos ->
                                zis.copyTo(fos, bufferSize = 16 * 1024)
                            }
                            restoredMedia++
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val rawWs = workspaceJsonRaw
            ?: throw IllegalStateException("Arquivo ZIP inválido: workspace.json não encontrado")

        val restoredWorkspace = StageWorkspace.fromJsonString(rawWs).relinkMissingFiles(context)

        val parsedMixer = mixerJsonRaw?.let { raw ->
            runCatching {
                val obj = JSONObject(raw)
                if (obj.has("splashEnabled")) {
                    setSplashEnabledInPrefs(context, obj.optBoolean("splashEnabled", true))
                }
                SavedMixerPrefs(
                    masterVolume = obj.optDouble("masterVolume", 1.0).toFloat().coerceIn(0f, 1.3f),
                    activePreset = obj.optString("activePreset", "Direto Momix"),
                    inputGainDb = obj.optDouble("inputGainDb", 0.0).toFloat().coerceIn(-18f, 18f),
                    eqLowDb = obj.optDouble("eqLowDb", 0.0).toFloat().coerceIn(-12f, 12f),
                    eqMidDb = obj.optDouble("eqMidDb", 0.0).toFloat().coerceIn(-12f, 12f),
                    eqHighDb = obj.optDouble("eqHighDb", 0.0).toFloat().coerceIn(-12f, 12f),
                    hpfEnabled = obj.optBoolean("hpfEnabled", false),
                    gateEnabled = obj.optBoolean("gateEnabled", false),
                    compEnabled = obj.optBoolean("compEnabled", false),
                    limiterEnabled = obj.optBoolean("limiterEnabled", true)
                )
            }.getOrNull()
        }

        ZipRestoreSummary(
            workspace = restoredWorkspace,
            mixerPrefs = parsedMixer,
            restoredMediaCount = restoredMedia
        )
    }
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

private fun prevWiredLabelEquals(prevLabel: String, nextLabel: String): Boolean {
    return prevLabel.trim().equals(nextLabel.trim(), ignoreCase = true)
}

@Composable
fun StageReaperApp(onExitApp: () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()

    var workspace by remember { mutableStateOf(loadWorkspaceFromPrefs(context)) }
    var saveWorkspaceJob by remember { mutableStateOf<Job?>(null) }
    var hasPendingWorkspaceSave by remember { mutableStateOf(false) }
    val latestWorkspace by rememberUpdatedState(workspace)

    fun updateWorkspace(newWs: StageWorkspace, debounce: Boolean = false) {
        workspace = newWs
        hasPendingWorkspaceSave = true
        saveWorkspaceJob?.cancel()
        saveWorkspaceJob = scope.launch {
            if (debounce) {
                delay(350L)
            }
            withContext(Dispatchers.IO) {
                saveWorkspaceToPrefs(context, newWs)
            }
            hasPendingWorkspaceSave = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (hasPendingWorkspaceSave) {
                saveWorkspaceJob?.cancel()
                runCatching { saveWorkspaceToPrefs(context, latestWorkspace) }
            }
        }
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

    fun updateActiveBandSettings(debounce: Boolean = false, transform: (BandProfile) -> BandProfile) {
        val band = activeBand ?: return
        val updatedBands = workspace.bands.map { b ->
            if (b.id == band.id) transform(b) else b
        }
        updateWorkspace(workspace.copy(bands = updatedBands), debounce = debounce)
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
    var autoSyncBpmEnabled by remember { mutableStateOf(false) }
    var detectedBpm by remember { mutableFloatStateOf(0f) }
    var detectedBeatCounter by remember { mutableIntStateOf(0) }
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

    val initialMixer = remember { loadMixerPrefs(context) }
    var masterVolume by remember { mutableFloatStateOf(initialMixer.masterVolume) }
    var activePreset by remember { mutableStateOf(initialMixer.activePreset) }
    var inputGainDb by remember { mutableFloatStateOf(initialMixer.inputGainDb) }
    var eqLowDb by remember { mutableFloatStateOf(initialMixer.eqLowDb) }
    var eqMidDb by remember { mutableFloatStateOf(initialMixer.eqMidDb) }
    var eqHighDb by remember { mutableFloatStateOf(initialMixer.eqHighDb) }
    var hpfEnabled by remember { mutableStateOf(initialMixer.hpfEnabled) }
    var gateEnabled by remember { mutableStateOf(initialMixer.gateEnabled) }
    var compEnabled by remember { mutableStateOf(initialMixer.compEnabled) }
    var limiterEnabled by remember { mutableStateOf(initialMixer.limiterEnabled) }

    fun persistMixerState(
        mVol: Float = masterVolume,
        preset: String = activePreset,
        gain: Float = inputGainDb,
        low: Float = eqLowDb,
        mid: Float = eqMidDb,
        high: Float = eqHighDb,
        hpf: Boolean = hpfEnabled,
        gate: Boolean = gateEnabled,
        comp: Boolean = compEnabled,
        lim: Boolean = limiterEnabled
    ) {
        saveMixerPrefs(
            context,
            SavedMixerPrefs(
                masterVolume = mVol,
                activePreset = preset,
                inputGainDb = gain,
                eqLowDb = low,
                eqMidDb = mid,
                eqHighDb = high,
                hpfEnabled = hpf,
                gateEnabled = gate,
                compEnabled = comp,
                limiterEnabled = lim
            )
        )
    }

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
            NativeAudioBridge.setMasterVolume(masterVolume)
            NativeAudioBridge.setInputGainDb(inputGainDb)
            NativeAudioBridge.setEqBandsDb(eqLowDb, eqMidDb, eqHighDb)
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
                    val prevOutLabel = hwStatus.outputLabel
                    val nextStatus = StageStudioExtensions.inspectHardware(context)
                    hwStatus = nextStatus

                    val usbDisconnected = wasRemoved && prevUsb && !nextStatus.isUsbConnected
                    val wiredDisconnected = wasRemoved &&
                        prevOutLabel != nextStatus.outputLabel &&
                        nextStatus.outputLabel.contains("Alto-falante", ignoreCase = true)

                    if (usbDisconnected || wiredDisconnected) {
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
                        statusToastBanner = if (usbDisconnected) {
                            "USB desconectado — VS e Click pausados por segurança"
                        } else {
                            "Fone / Cabo P2 desconectado — VS e Click pausados por segurança"
                        }
                    } else if (!prevUsb && nextStatus.isUsbConnected) {
                        statusToastBanner = "Interface USB conectada: ${nextStatus.usbName}"
                    } else if (!prevWiredLabelEquals(prevOutLabel, nextStatus.outputLabel)) {
                        statusToastBanner = "Saída de áudio alterada: ${nextStatus.outputLabel}"
                    }

                    if (NativeAudioBridge.isLoaded) {
                        runCatching {
                            NativeAudioBridge.restartOnDeviceChange()
                            isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                            isInStreamActive = NativeAudioBridge.isInputStreamActive()
                        }.onFailure {
                            statusToastBanner = "Aviso: falha ao reiniciar stream de áudio"
                        }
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

    fun startVsWithOptionalCountIn(forceClickWithVs: Boolean = false) {
        if (!hasStageAudio) {
            if (forceClickWithVs && !isMetronomePlaying) {
                if (countInEnabled) {
                    NativeAudioBridge.startCountIn(bars = 1, startVsAfter = false, keepClickAfter = true)
                    countInRemaining = NativeAudioBridge.getCountInBeatsRemaining()
                } else {
                    NativeAudioBridge.setMetronomePlaying(true)
                }
                isMetronomePlaying = true
            }
            return
        }
        countInJob?.cancel()
        val keepClickRunning = syncLinkEnabled || forceClickWithVs
        if (countInEnabled) {
            NativeAudioBridge.setBpm(bpm)
            NativeAudioBridge.startCountIn(bars = 1, startVsAfter = true, keepClickAfter = keepClickRunning)
            countInRemaining = NativeAudioBridge.getCountInBeatsRemaining()
            isMetronomePlaying = true
        } else {
            if (keepClickRunning) {
                NativeAudioBridge.setMetronomePlaying(true)
                isMetronomePlaying = true
            }
            NativeAudioBridge.setVsPlaying(true)
            isVsPlaying = true
        }
    }

    fun startClickAndVsForRecording(wantVs: Boolean = true, wantClick: Boolean = true) {
        if (isVsPlaying || isMetronomePlaying) return
        if (wantVs && hasStageAudio) {
            startVsWithOptionalCountIn(forceClickWithVs = wantClick)
        } else if (wantClick) {
            if (countInEnabled) {
                NativeAudioBridge.startCountIn(bars = 1, startVsAfter = false, keepClickAfter = true)
                countInRemaining = NativeAudioBridge.getCountInBeatsRemaining()
            } else {
                NativeAudioBridge.setMetronomePlaying(true)
            }
            isMetronomePlaying = true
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
    val latestStartClickAndVs by rememberUpdatedState {
        val wantVsVideo = StageVideoPrefs.loadIncludeVs(context, recIncludeVs)
        val wantClickVideo = StageVideoPrefs.loadIncludeClick(context, recIncludeClick)
        startClickAndVsForRecording(wantVs = wantVsVideo, wantClick = wantClickVideo)
    }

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
                countInRemaining = NativeAudioBridge.getCountInBeatsRemaining()
                isMetronomePlaying = NativeAudioBridge.isMetronomePlaying()
                isVsPlaying = NativeAudioBridge.isVsPlaying()
                vsPosSec = NativeAudioBridge.getVsPositionSec()
                vsDurSec = NativeAudioBridge.getVsDurationSec()
                val nativeAutoSync = NativeAudioBridge.isAutoSyncBpmEnabled()
                autoSyncBpmEnabled = nativeAutoSync
                detectedBpm = NativeAudioBridge.getDetectedBpm()
                detectedBeatCounter = NativeAudioBridge.getDetectedBeatCounter()
                if (nativeAutoSync) {
                    val liveBpm = NativeAudioBridge.getBpm()
                    if (liveBpm in 30f..300f) {
                        bpm = liveBpm
                    }
                }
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
                val restored = StageWorkspace.fromJsonString(raw).relinkMissingFiles(context)
                updateWorkspace(restored)
                statusToastBanner = "Backup restaurado (caminhos de VS re-vinculados)!"
            } catch (_: Exception) {
                statusToastBanner = "Arquivo JSON inválido."
            }
        }
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            statusToastBanner = "Gerando backup completo (.ZIP)..."
            scope.launch {
                val res = exportCompleteWorkspaceZip(context, uri, workspace)
                res.onSuccess { totalFiles ->
                    statusToastBanner = "Backup completo (.ZIP) salvo ($totalFiles itens empacotados)!"
                }.onFailure { err ->
                    statusToastBanner = "Falha ao gerar ZIP: ${err.message ?: "erro"}"
                }
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            statusToastBanner = "Restaurando backup completo (.ZIP)..."
            scope.launch {
                val res = importCompleteWorkspaceZip(context, uri)
                res.onSuccess { summary ->
                    updateWorkspace(summary.workspace)
                    summary.mixerPrefs?.let { m ->
                        masterVolume = m.masterVolume
                        activePreset = m.activePreset
                        inputGainDb = m.inputGainDb
                        eqLowDb = m.eqLowDb
                        eqMidDb = m.eqMidDb
                        eqHighDb = m.eqHighDb
                        hpfEnabled = m.hpfEnabled
                        gateEnabled = m.gateEnabled
                        compEnabled = m.compEnabled
                        limiterEnabled = m.limiterEnabled
                        persistMixerState(
                            mVol = m.masterVolume,
                            preset = m.activePreset,
                            gain = m.inputGainDb,
                            low = m.eqLowDb,
                            mid = m.eqMidDb,
                            high = m.eqHighDb,
                            hpf = m.hpfEnabled,
                            gate = m.gateEnabled,
                            comp = m.compEnabled,
                            lim = m.limiterEnabled
                        )
                        if (NativeAudioBridge.isLoaded) {
                            NativeAudioBridge.setMasterVolume(m.masterVolume)
                            NativeAudioBridge.setInputGainDb(m.inputGainDb)
                            NativeAudioBridge.setEqBandsDb(m.eqLowDb, m.eqMidDb, m.eqHighDb)
                            NativeAudioBridge.setDynamics(m.hpfEnabled, m.gateEnabled, m.compEnabled, m.limiterEnabled)
                        }
                    }
                    splashEnabled = isSplashEnabledInPrefs(context)
                    recordingsList = StageStudioExtensions.listRecordings(context)
                    statusToastBanner = "Backup completo restaurado (${summary.restoredMediaCount} arquivos de mídia)!"
                }.onFailure { err ->
                    statusToastBanner = "Falha ao restaurar ZIP: ${err.message ?: "arquivo inválido"}"
                }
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
                        onRestoreZipBackup = { importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                        onRestoreJsonBackup = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) }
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
                            autoSyncBpmEnabled = autoSyncBpmEnabled,
                            detectedBpm = detectedBpm,
                            detectedBeatCounter = detectedBeatCounter,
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
                            onToggleAutoSyncBpm = {
                                val next = !autoSyncBpmEnabled
                                if (next && !inputEnabled) {
                                    requestEnableInputSafe()
                                }
                                if (next) {
                                    NativeAudioBridge.resetBeatDetector()
                                }
                                NativeAudioBridge.setAutoSyncBpmEnabled(next)
                                autoSyncBpmEnabled = next
                                statusToastBanner = if (next) {
                                    "Auto-Sync BPM ativado (escutando pulso da banda/VS)"
                                } else {
                                    "Auto-Sync BPM desativado (tempo manual)"
                                }
                            },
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
                                autoSyncBpmEnabled = false
                                NativeAudioBridge.setManualBpm(clamped)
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
                                    updateWorkspace(workspace.copy(bands = updatedBands), debounce = true)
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
                                updateActiveBandSettings(debounce = true) { b -> b.copy(clickVolume = it) }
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
                                updateActiveBandSettings(debounce = true) { b -> b.copy(vsVolume = it) }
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
                                persistMixerState(mVol = it)
                            },
                            onChangeVsVolume = {
                                vsVolume = it
                                NativeAudioBridge.setVsVolume(it)
                                updateActiveBandSettings(debounce = true) { b -> b.copy(vsVolume = it) }
                            },
                            onChangeVsRouting = {
                                vsRouting = it
                                NativeAudioBridge.setVsRouting(it)
                                updateActiveBandSettings { b -> b.copy(vsRouting = it) }
                            },
                            onChangeClickVolume = {
                                clickVolume = it
                                NativeAudioBridge.setClickVolume(it)
                                updateActiveBandSettings(debounce = true) { b -> b.copy(clickVolume = it) }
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
                                persistMixerState(
                                    preset = presetName,
                                    gain = inputGainDb,
                                    low = eqLowDb,
                                    mid = eqMidDb,
                                    high = eqHighDb,
                                    hpf = hpfEnabled,
                                    gate = gateEnabled,
                                    comp = compEnabled,
                                    lim = limiterEnabled
                                )
                            },
                            onChangeInputGain = {
                                inputGainDb = it
                                NativeAudioBridge.setInputGainDb(it)
                                persistMixerState(gain = it)
                            },
                            onChangeEq = { l, m, h ->
                                eqLowDb = l; eqMidDb = m; eqHighDb = h
                                NativeAudioBridge.setEqBandsDb(l, m, h)
                                persistMixerState(low = l, mid = m, high = h)
                            },
                            onChangeDynamics = { hpf, gate, comp, lim ->
                                hpfEnabled = hpf; gateEnabled = gate; compEnabled = comp; limiterEnabled = lim
                                NativeAudioBridge.setDynamics(hpf, gate, comp, lim)
                                persistMixerState(hpf = hpf, gate = gate, comp = comp, lim = lim)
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
                                        if (recIncludeVs || recIncludeClick) {
                                            startClickAndVsForRecording(
                                                wantVs = recIncludeVs,
                                                wantClick = recIncludeClick
                                            )
                                        }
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
                            onStartClickAndVs = { latestStartClickAndVs() },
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
            onExportZip = { exportZipLauncher.launch("StageReaper_Backup_Completo.zip") },
            onImportZip = { importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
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
    onRestoreZipBackup: () -> Unit,
    onRestoreJsonBackup: () -> Unit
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
            onClick = onRestoreZipBackup,
            border = BorderStroke(1.5.dp, AccentCyan),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("Restaurar Backup Completo (.ZIP)", color = AccentCyan, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onRestoreJsonBackup) {
            Text("Ou restaurar apenas configurações (.JSON)", color = TextSecondary, fontSize = 12.sp)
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
    autoSyncBpmEnabled: Boolean,
    detectedBpm: Float,
    detectedBeatCounter: Int,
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
    onToggleAutoSyncBpm: () -> Unit,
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
    val safeToggleMetronome = rememberDebouncedAction(350L, onToggleMetronome)
    val safeToggleVsPlay = rememberDebouncedAction(350L, onToggleVsPlay)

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
                                onClick = safeToggleMetronome,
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
                                text = if (autoSyncBpmEnabled) "Auto-Sync: ON" else "Auto-Sync",
                                active = autoSyncBpmEnabled,
                                activeColor = AccentCyan,
                                onClick = onToggleAutoSyncBpm
                            )
                            if (detectedBpm >= 45f) {
                                val beatPulse = (detectedBeatCounter % 2) == 1
                                SubmenuPill(
                                    text = String.format(Locale.US, "Det: %.0f", detectedBpm),
                                    active = beatPulse || autoSyncBpmEnabled,
                                    activeColor = AccentGreen,
                                    onClick = { onChangeBpm(detectedBpm) }
                                )
                            }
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

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SubmenuPill(
                            text = if (autoSyncBpmEnabled) "Auto-Sync: ON" else "Auto-Sync",
                            active = autoSyncBpmEnabled,
                            activeColor = AccentCyan,
                            onClick = onToggleAutoSyncBpm
                        )
                        if (detectedBpm >= 45f) {
                            val beatPulse = (detectedBeatCounter % 2) == 1
                            SubmenuPill(
                                text = String.format(Locale.US, "Det: %.0f", detectedBpm),
                                active = beatPulse || autoSyncBpmEnabled,
                                activeColor = AccentGreen,
                                onClick = { onChangeBpm(detectedBpm) }
                            )
                        }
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
                            onClick = safeToggleMetronome,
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
                    onClick = safeToggleVsPlay,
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

@OptIn(ExperimentalLayoutApi::class)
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
        Text("Compassos Simples", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(2 to 4, 3 to 4, 4 to 4, 5 to 4, 7 to 4).forEach { (n, d) ->
                val selected = timeSigNum == n && timeSigDen == d
                Surface(
                    onClick = { onSelect(n, d) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) AccentCyan else CardElevated,
                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle)
                ) {
                    Text(
                        text = "$n/$d",
                        color = if (selected) Color.Black else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Text("Compassos Compostos & Ímpares", color = AccentGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(6 to 8, 9 to 8, 12 to 8, 5 to 8, 7 to 8).forEach { (n, d) ->
                val selected = timeSigNum == n && timeSigDen == d
                Surface(
                    onClick = { onSelect(n, d) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) AccentGreen else CardElevated,
                    border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                ) {
                    Text(
                        text = "$n/$d",
                        color = if (selected) Color.Black else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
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
    val embedUrl = remember(spotifyUrl) { StageStudioExtensions.toSpotifyEmbedUrl(spotifyUrl) }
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
                    .height(80.dp)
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
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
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
            Text(
                text = "SAÍDA DO APP (CABO Y / FONE)",
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            Text(
                text = "Monitoramento direto feito pela ${hwStatus.outputLabel}. Ajuste aqui o que sai do celular:",
                color = TextSecondary,
                fontSize = 11.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            MixerSliderRow(
                label = "Master Saída",
                valueText = "${(masterVolume * 100).toInt()}%",
                value = masterVolume,
                range = 0f..1.3f,
                accent = AccentCyan,
                onValueChange = onChangeMasterVolume
            )

            HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))

            MixerSliderRow(
                label = "Backing Track (VS)",
                valueText = "${(vsVolume * 100).toInt()}%",
                value = vsVolume,
                range = 0f..1.3f,
                accent = AccentCyan,
                onValueChange = onChangeVsVolume
            )
            RoutingSelectorRow(
                label = "Canal VS:",
                selectedMode = vsRouting,
                onSelectMode = onChangeVsRouting
            )

            HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))

            MixerSliderRow(
                label = "Metrônomo (Click)",
                valueText = "${(clickVolume * 100).toInt()}%",
                value = clickVolume,
                range = 0f..1.3f,
                accent = AccentGreen,
                onValueChange = onChangeClickVolume
            )
            RoutingSelectorRow(
                label = "Canal Click:",
                selectedMode = clickRouting,
                onSelectMode = onChangeClickRouting
            )
        }

        ConsoleCard {
            var openInputSection by remember { mutableStateOf("presets") }
            val activeDynamicsCount = listOf(hpfEnabled, gateEnabled, compEnabled, limiterEnabled).count { it }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ENTRADA (GRAVAÇÃO & AFINADOR)",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Preset: $activePreset",
                        color = AccentGreen,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                }
                BadgePill(
                    text = String.format(Locale.US, "GR: %.1f dB", compGrDb),
                    color = if (compGrDb < -0.5f) AccentAmber else TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SubmenuPill(
                    text = "Presets",
                    active = openInputSection == "presets",
                    activeColor = AccentGreen,
                    showArrow = true,
                    onClick = { openInputSection = if (openInputSection == "presets") "" else "presets" }
                )
                SubmenuPill(
                    text = "Ganho & EQ",
                    active = openInputSection == "eq",
                    activeColor = AccentCyan,
                    showArrow = true,
                    onClick = { openInputSection = if (openInputSection == "eq") "" else "eq" }
                )
                SubmenuPill(
                    text = "Dinâmica ($activeDynamicsCount/4)",
                    active = openInputSection == "dynamics",
                    activeColor = AccentAmber,
                    showArrow = true,
                    onClick = { openInputSection = if (openInputSection == "dynamics") "" else "dynamics" }
                )
            }

            if (openInputSection == "presets") {
                Spacer(modifier = Modifier.height(10.dp))
                val presets = listOf("Direto Momix", "Show In-Ear", "Mic S25", "Bateria Kit")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { p ->
                        val selected = activePreset == p
                        Surface(
                            onClick = { onSelectPreset(p) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                        ) {
                            Text(
                                text = p,
                                color = if (selected) AccentGreen else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            if (openInputSection == "eq") {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("GANHO & EQ DE 3 BANDAS", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = {
                            onChangeInputGain(0f)
                            onChangeEq(0f, 0f, 0f)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Zerar EQ", color = AccentGreen, fontSize = 12.sp)
                    }
                }

                MixerSliderRow(
                    label = "Ganho (Trim)",
                    valueText = String.format(Locale.US, "%+.1f dB", inputGainDb),
                    value = inputGainDb,
                    range = -18f..18f,
                    accent = AccentCyan,
                    onValueChange = onChangeInputGain
                )
                MixerSliderRow(
                    label = "Grave (100 Hz)",
                    valueText = String.format(Locale.US, "%+.1f dB", eqLowDb),
                    value = eqLowDb,
                    range = -12f..12f,
                    accent = AccentCyan,
                    onValueChange = { onChangeEq(it, eqMidDb, eqHighDb) }
                )
                MixerSliderRow(
                    label = "Médio (1 kHz)",
                    valueText = String.format(Locale.US, "%+.1f dB", eqMidDb),
                    value = eqMidDb,
                    range = -12f..12f,
                    accent = AccentCyan,
                    onValueChange = { onChangeEq(eqLowDb, it, eqHighDb) }
                )
                MixerSliderRow(
                    label = "Agudo (8 kHz)",
                    valueText = String.format(Locale.US, "%+.1f dB", eqHighDb),
                    value = eqHighDb,
                    range = -12f..12f,
                    accent = AccentCyan,
                    onValueChange = { onChangeEq(eqLowDb, eqMidDb, it) }
                )
            }

            if (openInputSection == "dynamics") {
                Spacer(modifier = Modifier.height(10.dp))
                Text("DINÂMICA & PROTEÇÃO DA GRAVAÇÃO", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))

                DynamicsToggleRow(
                    title = "Corte de Grave (HPF 60 Hz)",
                    subtitle = "Remove ronco de palco e vibração de pedestal",
                    checked = hpfEnabled,
                    onCheckedChange = { onChangeDynamics(it, gateEnabled, compEnabled, limiterEnabled) }
                )
                DynamicsToggleRow(
                    title = "Noise Gate (-50 dB)",
                    subtitle = "Silencia chiado de fundo nas pausas",
                    checked = gateEnabled,
                    onCheckedChange = { onChangeDynamics(hpfEnabled, it, compEnabled, limiterEnabled) }
                )
                DynamicsToggleRow(
                    title = "Compressor (3.0:1)",
                    subtitle = "Equilibra picos de caixa e ataque na gravação",
                    checked = compEnabled,
                    onCheckedChange = { onChangeDynamics(hpfEnabled, gateEnabled, it, limiterEnabled) }
                )
                DynamicsToggleRow(
                    title = "Limiter de Proteção (-1.5 dB)",
                    subtitle = "Evita distorção digital (clipping) no arquivo WAV",
                    checked = limiterEnabled,
                    onCheckedChange = { onChangeDynamics(hpfEnabled, gateEnabled, compEnabled, it) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    if (band == null) return
    var searchQuery by remember { mutableStateOf("") }

    val filteredSongs = remember(band.songs, searchQuery) {
        if (searchQuery.isBlank()) {
            band.songs
        } else {
            val q = searchQuery.trim().lowercase(Locale.getDefault())
            band.songs.filter {
                it.title.lowercase(Locale.getDefault()).contains(q) ||
                        it.artist.lowercase(Locale.getDefault()).contains(q)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "SETLIST • ${band.name.uppercase()} (${band.songs.size})",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Toque na música para abrir no Palco",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isSpotifyCollectionUrl(band.spotifyPlaylistUrl)) {
                        OutlinedButton(
                            onClick = { onSyncPlaylistNow(band.spotifyPlaylistUrl) },
                            border = BorderStroke(1.dp, AccentGreen),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Playlist", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenOnlineSearch,
                        border = BorderStroke(1.dp, AccentCyan),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Online", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = onNewSong,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Música", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                if (band.songs.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "Filtrar músicas já salvas neste setlist...",
                                color = TextSecondary.copy(alpha = 0.7f),
                                fontSize = 12.sp
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Limpar", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        } else null,
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (band.songs.isEmpty()) {
            item {
                ConsoleCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Nenhuma música neste setlist ainda.",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Use \"Online\" para buscar letras/karaokê da internet, vincule uma playlist do Spotify ou toque em \"+ Música\".",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = onImportVs,
                            border = BorderStroke(1.dp, AccentCyan),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Importar Backing Track (.MP3 / .WAV)", color = AccentCyan)
                        }
                    }
                }
            }
        } else if (filteredSongs.isEmpty()) {
            item {
                ConsoleCard {
                    Text(
                        text = "Nenhuma música salva encontrada para \"$searchQuery\". Toque em \"Online\" acima para buscar na internet.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(filteredSongs, key = { it.id }) { song ->
                val isSelected = song.id == activeSongId
                val linkedVs = band.vsLibrary.firstOrNull { it.id == song.vsTrackId }
                val linkedRec = song.linkedRecordingFileName?.let { fn ->
                    recordingsList.firstOrNull { it.name == fn && it.exists() }
                }
                val hasPlayableAudio = linkedVs != null || linkedRec != null
                val hasSpotify = song.spotifyUrl.isNotBlank() || band.spotifyPlaylistUrl.isNotBlank()

                Surface(
                    onClick = { onSelectSong(song) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) CardElevated else CardDark,
                    border = BorderStroke(1.5.dp, if (isSelected) AccentGreen else BorderSubtle)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.title.ifBlank { "Sem título" },
                                    color = if (isSelected) AccentGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = listOfNotNull(
                                    song.artist.takeIf { it.isNotBlank() },
                                    "${song.bpm.toInt()} BPM",
                                    "${song.timeSigNum}/${song.timeSigDen}",
                                    song.keySignature.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                Text(text = meta, color = TextSecondary, fontSize = 12.sp)
                            }

                            Surface(
                                onClick = { onEditSong(song) },
                                shape = CircleShape,
                                color = CardElevated,
                                border = BorderStroke(1.dp, BorderSubtle)
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Editar",
                                    tint = AccentCyan,
                                    modifier = Modifier
                                        .padding(7.dp)
                                        .size(16.dp)
                                )
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (linkedVs != null) {
                                SetlistTagChip(
                                    text = "▶ VS: ${linkedVs.title}",
                                    color = AccentCyan,
                                    onClick = { onQuickLoadVs(song) }
                                )
                            } else if (linkedRec != null) {
                                SetlistTagChip(
                                    text = "▶ Gravação Vinculada",
                                    color = AccentCyan,
                                    onClick = { onQuickLoadVs(song) }
                                )
                            }
                            if (hasSpotify) {
                                SetlistTagChip(
                                    text = "Spotify",
                                    color = AccentGreen,
                                    onClick = { onQuickOpenSpotify(song) }
                                )
                            }
                            if (song.syncedLines.isNotEmpty() && hasPlayableAudio) {
                                SetlistTagChip(
                                    text = "Karaokê",
                                    color = AccentAmber,
                                    onClick = { onSelectSong(song) }
                                )
                            } else if (song.lyricsAndChords.isNotBlank()) {
                                SetlistTagChip(
                                    text = "Letra",
                                    color = TextSecondary,
                                    onClick = { onSelectSong(song) }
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
private fun SetlistTagChip(
    text: String,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.7f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun AfinadorTab(
    detectedPitchHz: Float,
    inputEnabled: Boolean,
    tuningNotes: String,
    onEnableInput: () -> Unit
) {
    var tunerMode by remember { mutableIntStateOf(0) }
    var selectedTarget by remember { mutableStateOf(StageStudioExtensions.GUITAR_TARGETS.first()) }
    var customDrumHz by remember { mutableFloatStateOf(196f) }

    val readout = remember(detectedPitchHz) { StageStudioExtensions.analyzePitch(detectedPitchHz) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            if (!inputEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Entrada de áudio desligada", color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    SubmenuPill(
                        text = "Ligar Entrada",
                        active = true,
                        activeColor = AccentCyan,
                        onClick = onEnableInput
                    )
                }
            }

            val isInTune = readout != null && abs(readout.cents) <= 5f
            val needleColor = when {
                readout == null -> TextSecondary
                isInTune -> AccentGreen
                abs(readout.cents) <= 15f -> AccentAmber
                else -> AccentRed
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerX = size.width / 2f
                    val centerY = size.height - 20.dp.toPx()
                    val radius = minOf(size.width * 0.42f, size.height - 34.dp.toPx())

                    drawArc(
                        color = BorderSubtle,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(centerX - radius, centerY - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                    )

                    drawArc(
                        color = AccentGreen.copy(alpha = 0.45f),
                        startAngle = 261f,
                        sweepAngle = 18f,
                        useCenter = false,
                        topLeft = Offset(centerX - radius, centerY - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val centsClamped = (readout?.cents ?: 0f).coerceIn(-50f, 50f)
                    val angleDeg = 270f + (centsClamped / 50f) * 80f
                    val angleRad = Math.toRadians(angleDeg.toDouble())
                    val tipX = centerX + (radius - 12.dp.toPx()) * cos(angleRad).toFloat()
                    val tipY = centerY + (radius - 12.dp.toPx()) * sin(angleRad).toFloat()

                    drawLine(
                        color = needleColor,
                        start = Offset(centerX, centerY),
                        end = Offset(tipX, tipY),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = needleColor, radius = 8.dp.toPx(), center = Offset(centerX, centerY))
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 36.dp)
                ) {
                    Text(
                        text = if (readout != null) "${readout.noteName}${readout.octave}" else "--",
                        color = needleColor,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (readout != null) {
                            String.format(Locale.US, "%.1f Hz • %+.0f cents", detectedPitchHz, readout.cents)
                        } else {
                            "Toque uma nota ou peça da bateria"
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val modes = listOf("Cromático / Cordas", "Bateria (Hz)")
                modes.forEachIndexed { idx, label ->
                    val selected = tunerMode == idx
                    Surface(
                        onClick = {
                            tunerMode = idx
                            selectedTarget = if (idx == 0) {
                                StageStudioExtensions.GUITAR_TARGETS.first()
                            } else {
                                StageStudioExtensions.DRUM_TARGETS.last()
                            }
                            customDrumHz = selectedTarget.freqHz
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentCyan else CardElevated,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val targets = if (tunerMode == 0) {
                StageStudioExtensions.GUITAR_TARGETS
            } else {
                StageStudioExtensions.DRUM_TARGETS
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                targets.forEach { preset ->
                    val selected = selectedTarget.label == preset.label
                    Surface(
                        onClick = {
                            selectedTarget = preset
                            customDrumHz = preset.freqHz
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                        border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = preset.label,
                                color = if (selected) AccentGreen else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = preset.noteLabel,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            if (tunerMode == 1) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Alvo de Frequência:", color = TextSecondary, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallSquareButton("-1") { customDrumHz = (customDrumHz - 1f).coerceIn(40f, 500f) }
                        Text(
                            text = String.format(Locale.US, " %.0f Hz ", customDrumHz),
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        SmallSquareButton("+1") { customDrumHz = (customDrumHz + 1f).coerceIn(40f, 500f) }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val toneFreq = if (tunerMode == 0) selectedTarget.freqHz else customDrumHz
            Button(
                onClick = { NativeAudioBridge.playReferenceTone(toneFreq, 1.8f) },
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = String.format(Locale.US, "Ouvir Tom Alvo (%.1f Hz)", toneFreq),
                    fontWeight = FontWeight.Bold
                )
            }

            if (tuningNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Minhas notas de afinação: $tuningNotes",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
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
    recordingsMeta: List<RecordingMetadata>,
    bandSongs: List<SetlistSong>,
    onToggleIncludeInput: () -> Unit,
    onToggleIncludeVs: () -> Unit,
    onToggleIncludeClick: () -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onPlaybackStateChanged: (String?, Boolean) -> Unit,
    onToggleRecord: () -> Unit,
    onSaveRecordingMeta: (RecordingMetadata) -> Unit,
    onPromoteRecordingToVs: (File, String) -> Unit,
    onOpenLinkedSongOnStage: (String) -> Unit,
    onDeleteRecording: (File) -> Unit
) {
    val context = LocalContext.current
    val player = remember { RecordingTimelinePlayer() }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var playingTitle by remember { mutableStateOf<String?>(null) }
    var isPlayerPlaying by remember { mutableStateOf(false) }
    var playerPosMs by remember { mutableIntStateOf(0) }
    var playerDurMs by remember { mutableIntStateOf(0) }

    var expandedEditFileName by remember { mutableStateOf<String?>(null) }
    var draftCustomTitle by remember { mutableStateOf("") }
    var draftNotes by remember { mutableStateOf("") }
    var draftLinkedSongId by remember { mutableStateOf<String?>(null) }

    val pulseTransition = rememberInfiniteTransition(label = "tally_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_alpha"
    )

    val normLevel = ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f)
    val meterColor = when {
        !inputEnabled || !isInStreamActive -> TextSecondary.copy(alpha = 0.3f)
        inputLevelDb > -3f -> AccentRed
        inputLevelDb > -12f -> AccentAmber
        else -> AccentGreen
    }

    val hours = recElapsedSec / 3600
    val mins = (recElapsedSec % 3600) / 60
    val secs = recElapsedSec % 60
    val studioClock = String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)

    DisposableEffect(Unit) {
        onDispose {
            runCatching { player.stop() }
            onPlaybackStateChanged(null, false)
        }
    }

    LaunchedEffect(playingTitle, isPlayerPlaying) {
        onPlaybackStateChanged(playingTitle, isPlayerPlaying)
    }

    LaunchedEffect(playingPath, isPlayerPlaying) {
        while (playingPath != null && isPlayerPlaying) {
            playerPosMs = player.getCurrentMs()
            playerDurMs = player.getDurationMs()
            isPlayerPlaying = player.isPlaying()
            delay(100L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(
                width = if (isRecording) 2.dp else 1.dp,
                color = if (isRecording) AccentRed else BorderSubtle
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .alpha(if (isRecording) pulseAlpha else 0.4f)
                                .clip(CircleShape)
                                .background(if (isRecording) AccentRed else TextSecondary)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRecording) "NO AR • GRAVANDO" else "CABINE PRONTA",
                            color = if (isRecording) AccentRed else AccentCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }

                    BadgePill(
                        text = "${hwStatus.inputLabel} • ${if (recStereo) "ESTÉREO" else "MONO"}",
                        color = if (isRecording) AccentRed else AccentGreen
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF080C0F))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = studioClock,
                        color = if (isRecording) AccentRed else TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 34.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("NÍVEL DE ENTRADA", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (inputEnabled && isInStreamActive) {
                                String.format(Locale.US, "%.1f dB", inputLevelDb)
                            } else "ENTRADA OFF",
                            color = meterColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(CardElevated)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (inputEnabled && isInStreamActive) normLevel else 0f)
                                .fillMaxHeight()
                                .background(meterColor)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(true to "Estéreo (L/R)", false to "Rascunho Mono").forEach { (st, label) ->
                        val selected = recStereo == st
                        Surface(
                            onClick = { if (!isRecording) onToggleStereo(st) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) AccentCyan else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "FONTES NA GRAVAÇÃO (COMBINE LIVREMENTE):",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = { if (!isRecording) onToggleIncludeInput() },
                            shape = RoundedCornerShape(8.dp),
                            color = if (recIncludeInput) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (recIncludeInput) AccentCyan else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (recIncludeInput) "✓ Entrada" else "Entrada",
                                color = if (recIncludeInput) AccentCyan else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }

                        Surface(
                            onClick = { if (!isRecording) onToggleIncludeVs() },
                            shape = RoundedCornerShape(8.dp),
                            color = if (recIncludeVs) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (recIncludeVs) AccentGreen else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (recIncludeVs) "✓ VS" else "VS",
                                color = if (recIncludeVs) AccentGreen else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }

                        Surface(
                            onClick = { if (!isRecording) onToggleIncludeClick() },
                            shape = RoundedCornerShape(8.dp),
                            color = if (recIncludeClick) AccentAmber.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (recIncludeClick) AccentAmber else BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (recIncludeClick) "✓ Click" else "Click",
                                color = if (recIncludeClick) AccentAmber else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                val safeToggleRecord = rememberDebouncedAction(400L, onToggleRecord)
                Surface(
                    onClick = safeToggleRecord,
                    shape = RoundedCornerShape(14.dp),
                    color = if (isRecording) AccentRed else AccentGreen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .alpha(if (isRecording) pulseAlpha else 1f)
                                .clip(if (isRecording) RoundedCornerShape(3.dp) else CircleShape)
                                .background(Color.Black)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isRecording) "PARAR E SALVAR WAV" else "GRAVAR AGORA (REC)",
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }

        Text(
            text = "GRAVAÇÕES SALVAS (${recordings.size})",
            color = AccentCyan,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )

        if (recordings.isEmpty()) {
            ConsoleCard {
                Text(
                    text = "Nenhuma gravação salva ainda.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            recordings.forEach { file ->
                val isThisFile = playingPath == file.absolutePath
                val meta = recordingsMeta.firstOrNull { it.fileName == file.name }
                val displayTitle = meta?.customTitle?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
                val linkedSong = bandSongs.firstOrNull { it.id == meta?.linkedSongId }
                val isEditingThis = expandedEditFileName == file.name

                ConsoleCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayTitle,
                                color = if (isThisFile) AccentGreen else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sizeMb = file.length() / (1024f * 1024f)
                            Text(
                                text = String.format(Locale.US, "WAV • %.2f MB", sizeMb),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        Row {
                            IconButton(onClick = {
                                if (isEditingThis) {
                                    expandedEditFileName = null
                                } else {
                                    expandedEditFileName = file.name
                                    draftCustomTitle = meta?.customTitle?.ifBlank { file.nameWithoutExtension }
                                        ?: file.nameWithoutExtension
                                    draftNotes = meta?.qualityLabel ?: ""
                                    draftLinkedSongId = meta?.linkedSongId
                                }
                            }) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Editar informações",
                                    tint = if (isEditingThis) AccentAmber else AccentCyan
                                )
                            }

                            IconButton(onClick = {
                                try {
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
                                    context.startActivity(Intent.createChooser(shareIntent, "Compartilhar áudio"))
                                } catch (_: Exception) {
                                }
                            }) {
                                Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = AccentCyan)
                            }

                            IconButton(onClick = {
                                if (isThisFile) {
                                    player.stop()
                                    playingPath = null
                                    playingTitle = null
                                    isPlayerPlaying = false
                                }
                                onDeleteRecording(file)
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = AccentRed)
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (linkedSong != null) {
                            Surface(
                                onClick = { onOpenLinkedSongOnStage(linkedSong.id) },
                                shape = RoundedCornerShape(6.dp),
                                color = AccentGreen.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, AccentGreen)
                            ) {
                                Text(
                                    text = "Abrir no Palco: ${linkedSong.title}",
                                    color = AccentGreen,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        } else if (!meta?.linkedSongTitle.isNullOrBlank()) {
                            BadgePill("Música: ${meta!!.linkedSongTitle}", AccentGreen)
                        }

                        if (!meta?.qualityLabel.isNullOrBlank() && meta?.qualityLabel != "Estéreo 48 kHz") {
                            BadgePill(meta!!.qualityLabel, AccentAmber)
                        }

                        Surface(
                            onClick = { onPromoteRecordingToVs(file, displayTitle) },
                            shape = RoundedCornerShape(6.dp),
                            color = AccentCyan.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, AccentCyan)
                        ) {
                            Text(
                                text = "+ Usar como VS",
                                color = AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (isEditingThis) {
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
                            Text(
                                text = "Editar Detalhes & Vínculos",
                                color = AccentAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )

                            StageTextField(
                                value = draftCustomTitle,
                                onValueChange = { draftCustomTitle = it },
                                label = "Nome da Gravação",
                                placeholder = "Ex: Ensaio Trinca - Primeiros Erros"
                            )

                            StageTextField(
                                value = draftNotes,
                                onValueChange = { draftNotes = it },
                                label = "Anotações / Deixas de Ensaio",
                                placeholder = "Ex: Virada no refrão + click em L"
                            )

                            if (bandSongs.isNotEmpty()) {
                                Text(
                                    text = "Vincular a uma Música / Letra do Setlist:",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        onClick = { draftLinkedSongId = null },
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (draftLinkedSongId == null) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                                        border = BorderStroke(1.dp, if (draftLinkedSongId == null) AccentCyan else BorderSubtle)
                                    ) {
                                        Text(
                                            text = "Sem vínculo",
                                            color = if (draftLinkedSongId == null) AccentCyan else TextSecondary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }

                                    bandSongs.forEach { s ->
                                        val selected = draftLinkedSongId == s.id
                                        Surface(
                                            onClick = { draftLinkedSongId = s.id },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                                            border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                                        ) {
                                            Text(
                                                text = s.title,
                                                color = if (selected) AccentGreen else TextPrimary,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { expandedEditFileName = null }) {
                                    Text("Cancelar", color = TextSecondary, fontSize = 12.sp)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(
                                    onClick = {
                                        val chosenSong = bandSongs.firstOrNull { it.id == draftLinkedSongId }
                                        onSaveRecordingMeta(
                                            RecordingMetadata(
                                                fileName = file.name,
                                                customTitle = draftCustomTitle.trim(),
                                                linkedSongId = chosenSong?.id,
                                                linkedSongTitle = chosenSong?.title ?: "",
                                                qualityLabel = draftNotes.trim()
                                            )
                                        )
                                        expandedEditFileName = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text("Salvar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    val estimatedMs = remember(file.absolutePath, file.length()) {
                        estimateWavDurationMs(file)
                    }
                    val curMs = if (isThisFile) playerPosMs else 0
                    val durMs = when {
                        isThisFile && playerDurMs > 0 -> playerDurMs
                        estimatedMs > 0 -> estimatedMs
                        else -> 1
                    }

                    Slider(
                        value = curMs.toFloat().coerceIn(0f, durMs.toFloat()),
                        onValueChange = { targetMs ->
                            if (!isThisFile) {
                                player.playFile(file) {
                                    isPlayerPlaying = false
                                    playerPosMs = 0
                                }
                                playingPath = file.absolutePath
                                playingTitle = displayTitle
                                playerDurMs = player.getDurationMs().takeIf { it > 0 } ?: estimatedMs
                                isPlayerPlaying = true
                            }
                            player.seekToMs(targetMs.toInt())
                            playerPosMs = targetMs.toInt()
                        },
                        valueRange = 0f..durMs.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isThisFile) StageStudioExtensions.formatDurationMs(curMs) else "00:00",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (isThisFile) {
                                        player.skipByMs(-10_000)
                                        playerPosMs = player.getCurrentMs()
                                    }
                                },
                                border = BorderStroke(1.dp, BorderSubtle),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("-10s", color = TextPrimary, fontSize = 12.sp)
                            }

                            Button(
                                onClick = {
                                    if (isThisFile && isPlayerPlaying) {
                                        player.pause()
                                        isPlayerPlaying = false
                                    } else {
                                        player.playFile(file) {
                                            isPlayerPlaying = false
                                            playerPosMs = 0
                                        }
                                        playingPath = file.absolutePath
                                        playingTitle = displayTitle
                                        playerDurMs = player.getDurationMs().takeIf { it > 0 } ?: estimatedMs
                                        isPlayerPlaying = true
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isThisFile && isPlayerPlaying) AccentAmber else AccentGreen,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (isThisFile && isPlayerPlaying) "Pausar" else "Ouvir",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    if (isThisFile) {
                                        player.skipByMs(10_000)
                                        playerPosMs = player.getCurrentMs()
                                    }
                                },
                                border = BorderStroke(1.dp, BorderSubtle),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("+10s", color = TextPrimary, fontSize = 12.sp)
                            }
                        }

                        Text(
                            text = when {
                                isThisFile && playerDurMs > 0 -> StageStudioExtensions.formatDurationMs(playerDurMs)
                                estimatedMs > 0 -> StageStudioExtensions.formatDurationMs(estimatedMs)
                                else -> "--:--"
                            },
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// DIÁLOGOS LARGOS E ROLÁVEIS
// ============================================================================

@Composable
private fun UpdateAvailableDialog(
    release: AppReleaseInfo,
    currentVersion: String,
    isDownloading: Boolean,
    downloadProgress: Int,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.5.dp, AccentCyan),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Atualização Disponível • v${release.versionName}",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Versão instalada: v$currentVersion",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(
                        text = release.releaseNotes,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Baixando APK: $downloadProgress%",
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        LinearProgressIndicator(
                            progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                            color = AccentGreen,
                            trackColor = CardElevated,
                            modifier = Modifier.fillMaxWidth()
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
                    }
                    Button(
                        onClick = onStartDownload,
                        enabled = !isDownloading,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (isDownloading) "Baixando..." else "Atualizar Agora",
                            fontWeight = FontWeight.Bold
                        )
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
    var queryTitle by remember { mutableStateOf("") }
    var queryArtist by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<LyricSearchCandidate>>(emptyList()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Buscar Música Online (+ Karaokê)",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "Pesquise no catálogo online e adicione direto ao Setlist com letra sincronizada:",
                    color = TextSecondary,
                    fontSize = 12.sp
                )

                StageTextField(
                    value = queryTitle,
                    onValueChange = { queryTitle = it },
                    label = "Nome da Música",
                    placeholder = "Ex: Tempo Perdido, Paranoid..."
                )
                StageTextField(
                    value = queryArtist,
                    onValueChange = { queryArtist = it },
                    label = "Banda / Artista (opcional)",
                    placeholder = "Ex: Legião Urbana, Black Sabbath..."
                )

                Button(
                    onClick = {
                        if (queryTitle.isBlank()) {
                            statusText = "Digite o nome da música para buscar."
                        } else {
                            isSearching = true
                            statusText = "Buscando no catálogo online..."
                            results = emptyList()
                            scope.launch {
                                val found = StageStudioExtensions.searchLyricsOnline(queryTitle, queryArtist)
                                isSearching = false
                                if (found.isEmpty()) {
                                    statusText = "Nenhuma letra encontrada para \"${queryTitle.trim()}\"."
                                } else {
                                    statusText = "Toque em uma versão para adicionar ao Setlist:"
                                    results = found
                                }
                            }
                        }
                    },
                    enabled = !isSearching,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSearching) "Buscando..." else "Pesquisar Agora",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (statusText != null) {
                    Text(text = statusText!!, color = AccentCyan, fontSize = 12.sp)
                }

                results.take(8).forEach { item ->
                    Surface(
                        onClick = {
                            onAddSong(
                                SetlistSong(
                                    title = item.title,
                                    artist = item.artist,
                                    lyricsAndChords = item.plainLyrics,
                                    syncedLines = item.syncedLines
                                )
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = CardElevated,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(item.artist, color = TextSecondary, fontSize = 12.sp)
                            }
                            BadgePill(
                                text = if (item.hasSynced) "+ Karaokê" else "+ Letra",
                                color = if (item.hasSynced) AccentGreen else AccentCyan
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SongEditorDialog(
    song: SetlistSong,
    isNew: Boolean,
    vsLibrary: List<VsTrackItem>,
    recordings: List<File>,
    recordingsMeta: List<RecordingMetadata>,
    onImportVs: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (SetlistSong) -> Unit
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var bpmText by remember { mutableStateOf(song.bpm.toInt().toString()) }
    var keySig by remember { mutableStateOf(song.keySignature) }
    var spotifyUrl by remember { mutableStateOf(song.spotifyUrl) }
    var selectedVsId by remember(song.vsTrackId) { mutableStateOf(song.vsTrackId) }
    var selectedRecFileName by remember(song.linkedRecordingFileName) { mutableStateOf(song.linkedRecordingFileName) }
    var lyrics by remember { mutableStateOf(song.lyricsAndChords) }
    var syncedLines by remember { mutableStateOf(song.syncedLines) }

    var isSearchingLyrics by remember { mutableStateOf(false) }
    var searchStatus by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<LyricSearchCandidate>>(emptyList()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isNew) "Nova Música & Vínculo VS" else "Editar Música & Vínculo VS",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                StageTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = "Nome da Música",
                    placeholder = "Ex: Have You Ever Seen The Rain"
                )

                StageTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = "Artista Original (opcional para busca)",
                    placeholder = "Ex: Creedence Clearwater Revival"
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StageTextField(
                        value = bpmText,
                        onValueChange = { bpmText = it.filter { ch -> ch.isDigit() } },
                        label = "BPM",
                        placeholder = "120",
                        modifier = Modifier.weight(1f)
                    )
                    StageTextField(
                        value = keySig,
                        onValueChange = { keySig = it },
                        label = "Tom",
                        placeholder = "Ex: Em, G, Am",
                        modifier = Modifier.weight(1f)
                    )
                }

                StageTextField(
                    value = spotifyUrl,
                    onValueChange = { spotifyUrl = it },
                    label = "Link do Spotify (opcional)",
                    placeholder = "Cole aqui o link da música ou playlist"
                )

                Text("VS Associado a esta Música:", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { selectedVsId = null },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selectedVsId == null) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                        border = BorderStroke(1.dp, if (selectedVsId == null) AccentCyan else BorderSubtle)
                    ) {
                        Text(
                            text = "Nenhum VS",
                            color = if (selectedVsId == null) AccentCyan else TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }

                    vsLibrary.forEach { vs ->
                        val selected = selectedVsId == vs.id
                        Surface(
                            onClick = { selectedVsId = vs.id },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                        ) {
                            Text(
                                text = vs.title,
                                color = if (selected) AccentGreen else TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onImportVs,
                        shape = RoundedCornerShape(8.dp),
                        color = CardElevated,
                        border = BorderStroke(1.dp, AccentCyan)
                    ) {
                        Text(
                            text = "+ Novo Áudio",
                            color = AccentCyan,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                if (recordings.isNotEmpty()) {
                    Text("Ou Vincular Gravação Salva (para Palco/Karaokê):", color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { selectedRecFileName = null },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedRecFileName == null) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                            border = BorderStroke(1.dp, if (selectedRecFileName == null) AccentCyan else BorderSubtle)
                        ) {
                            Text(
                                text = "Nenhuma Gravação",
                                color = if (selectedRecFileName == null) AccentCyan else TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }

                        recordings.forEach { recFile ->
                            val selected = selectedRecFileName == recFile.name
                            val recTitle = recordingsMeta.firstOrNull { it.fileName == recFile.name }
                                ?.customTitle?.takeIf { it.isNotBlank() } ?: recFile.nameWithoutExtension
                            Surface(
                                onClick = { selectedRecFileName = recFile.name },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) AccentAmber.copy(alpha = 0.2f) else CardElevated,
                                border = BorderStroke(1.dp, if (selected) AccentAmber else BorderSubtle)
                            ) {
                                Text(
                                    text = recTitle,
                                    color = if (selected) AccentAmber else TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        if (title.isBlank()) {
                            searchStatus = "Digite o nome da música antes de buscar."
                        } else {
                            isSearchingLyrics = true
                            searchStatus = "Buscando letras online..."
                            candidates = emptyList()
                            scope.launch {
                                val found = StageStudioExtensions.searchLyricsOnline(title, artist)
                                isSearchingLyrics = false
                                if (found.isEmpty()) {
                                    searchStatus = "Nenhuma letra encontrada para \"${title.trim()}\"."
                                } else {
                                    searchStatus = "Toque em uma versão abaixo para importar:"
                                    candidates = found
                                }
                            }
                        }
                    },
                    enabled = !isSearchingLyrics,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSearchingLyrics) "Buscando..." else "Buscar Letra Online (+ Karaokê)",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (searchStatus != null) {
                    Text(text = searchStatus!!, color = AccentCyan, fontSize = 12.sp)
                }

                if (candidates.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B1115))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidates.take(6).forEach { item ->
                            Surface(
                                onClick = {
                                    lyrics = item.plainLyrics
                                    syncedLines = item.syncedLines
                                    if (artist.isBlank() && item.artist.isNotBlank()) {
                                        artist = item.artist
                                    }
                                    candidates = emptyList()
                                    searchStatus = if (item.hasSynced) {
                                        "Importado com Karaokê Sincronizado (${item.artist})!"
                                    } else {
                                        "Letra importada (${item.artist})!"
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = CardElevated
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
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = item.artist,
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    BadgePill(
                                        text = if (item.hasSynced) "Karaokê" else "Letra",
                                        color = if (item.hasSynced) AccentGreen else AccentCyan
                                    )
                                }
                            }
                        }
                    }
                }

                StageTextField(
                    value = lyrics,
                    onValueChange = { lyrics = it },
                    label = "Letra / Cifra / Deixas",
                    placeholder = "[Intro]\nEm  C  G  D\n\nCole ou edite a letra aqui...",
                    singleLine = false,
                    minLines = 4
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onDelete != null) {
                        TextButton(onClick = onDelete) {
                            Text("Excluir", color = AccentRed, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancelar", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                val parsedBpm = bpmText.toFloatOrNull()?.coerceIn(30f, 300f) ?: 120f
                                onSave(
                                    song.copy(
                                        title = title.trim().ifBlank { "Música sem título" },
                                        artist = artist.trim(),
                                        bpm = parsedBpm,
                                        keySignature = keySig.trim(),
                                        spotifyUrl = spotifyUrl.trim(),
                                        vsTrackId = selectedVsId,
                                        linkedRecordingFileName = selectedRecFileName,
                                        lyricsAndChords = lyrics,
                                        syncedLines = syncedLines
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Salvar", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileAndBackupDialog(
    profile: MusicianProfile,
    splashEnabled: Boolean,
    currentVersionName: String,
    isCheckingUpdate: Boolean,
    updateStatusMessage: String?,
    onCheckForUpdates: () -> Unit,
    onToggleSplash: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (MusicianProfile) -> Unit,
    onExportZip: () -> Unit,
    onImportZip: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.name) }
    var instrument by remember { mutableStateOf(profile.instrument) }
    var tuningNotes by remember { mutableStateOf(profile.tuningNotes) }
    var photoBase64 by remember { mutableStateOf(profile.photoBase64) }

    val previewBitmap = remember(photoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(photoBase64)
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val encoded = StageStudioExtensions.encodeAvatarToBase64(context, uri)
                if (encoded != null) {
                    photoBase64 = encoded
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Perfil & Backup Completo",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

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
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("Foto", color = TextSecondary, fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { pickPhotoLauncher.launch("image/*") },
                        border = BorderStroke(1.dp, AccentCyan),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Escolher Foto da Galeria", color = AccentCyan, fontSize = 12.sp)
                    }
                }

                StageTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Nome do Músico",
                    placeholder = "Ex: Seu nome"
                )
                StageTextField(
                    value = instrument,
                    onValueChange = { instrument = it },
                    label = "Instrumento",
                    placeholder = "Ex: Bateria, Guitarra, Voz"
                )
                StageTextField(
                    value = tuningNotes,
                    onValueChange = { tuningNotes = it },
                    label = "Notas de Afinação (opcional)",
                    placeholder = "Ex: Caixa 196 Hz • Bumbo 60 Hz",
                    singleLine = false,
                    minLines = 2
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Abertura Animada + Riff Rock",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Exibe vinheta rápida ao abrir o app",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = splashEnabled,
                            onCheckedChange = onToggleSplash,
                            colors = SwitchDefaults.colors(checkedTrackColor = AccentCyan)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Versão Instalada: v$currentVersionName",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = updateStatusMessage ?: "Atualizações diretas via GitHub Releases",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            OutlinedButton(
                                onClick = onCheckForUpdates,
                                enabled = !isCheckingUpdate,
                                border = BorderStroke(1.dp, AccentCyan),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isCheckingUpdate) "Buscando..." else "Verificar",
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Backup Completo (.ZIP — Configs, VS, WAV e Vídeos)",
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onExportZip,
                                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Exportar .ZIP", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onImportZip,
                                border = BorderStroke(1.dp, AccentCyan),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Restaurar .ZIP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onExportJson,
                                border = BorderStroke(1.dp, BorderSubtle),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Exportar .JSON", color = TextSecondary, fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = onImportJson,
                                border = BorderStroke(1.dp, BorderSubtle),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Restaurar .JSON", color = TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }

                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 2.dp))

                Text(
                    text = "StageReaper Console • Created by Leandro Rodrigues",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                profile.copy(
                                    name = name.trim(),
                                    instrument = instrument.trim(),
                                    tuningNotes = tuningNotes.trim(),
                                    photoBase64 = photoBase64
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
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
    onUpdateBandLogo: (String, String) -> Unit,
    onUpdateBandPlaylist: (String, String) -> Unit,
    onDeleteBand: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var newBandName by remember { mutableStateOf("") }
    var newBandLogoBase64 by remember { mutableStateOf<String?>(null) }
    var newBandPlaylistUrl by remember { mutableStateOf("") }
    var targetBandIdForLogo by remember { mutableStateOf<String?>(null) }

    val activeBand = bands.firstOrNull { it.id == activeBandId }
    var activePlaylistDraft by remember(activeBand?.id, activeBand?.spotifyPlaylistUrl) {
        mutableStateOf(activeBand?.spotifyPlaylistUrl ?: "")
    }

    val newLogoPreview = remember(newBandLogoBase64) {
        StageStudioExtensions.decodeBase64ToImageBitmap(newBandLogoBase64)
    }

    val pickLogoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val targetId = targetBandIdForLogo
            scope.launch {
                val encoded = StageStudioExtensions.encodeAvatarToBase64(context, uri)
                if (encoded != null) {
                    if (targetId != null) {
                        onUpdateBandLogo(targetId, encoded)
                    } else {
                        newBandLogoBase64 = encoded
                    }
                }
                targetBandIdForLogo = null
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Minhas Bandas",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                bands.forEach { band ->
                    val isCurrent = band.id == activeBandId
                    val logoBmp = remember(band.logoBase64) {
                        StageStudioExtensions.decodeBase64ToImageBitmap(band.logoBase64)
                    }
                    Surface(
                        onClick = { onSelectBand(band.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isCurrent) AccentGreen.copy(alpha = 0.18f) else CardElevated,
                        border = BorderStroke(1.dp, if (isCurrent) AccentGreen else BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(CardDark)
                                        .border(1.dp, if (isCurrent) AccentGreen else BorderSubtle, RoundedCornerShape(8.dp)),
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
                                            color = if (isCurrent) AccentGreen else TextSecondary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Text(
                                    text = band.name,
                                    color = if (isCurrent) AccentGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    onClick = {
                                        targetBandIdForLogo = band.id
                                        pickLogoLauncher.launch("image/*")
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = CardDark,
                                    border = BorderStroke(1.dp, AccentCyan)
                                ) {
                                    Text(
                                        text = if (band.logoBase64 == null) "+ Logo" else "Logo",
                                        color = AccentCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onDeleteBand(band.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Remover",
                                        tint = AccentRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeBand != null) {
                    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
                    Text(
                        text = "Playlist Spotify da Banda (${activeBand.name})",
                        color = AccentGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Ao salvar o link de uma playlist pública, as músicas são importadas automaticamente para o Setlist.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StageTextField(
                            value = activePlaylistDraft,
                            onValueChange = { activePlaylistDraft = it },
                            label = "Link da Playlist / Álbum",
                            placeholder = "https://open.spotify.com/playlist/...",
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onUpdateBandPlaylist(activeBand.id, activePlaylistDraft) },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Text("Salvar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "Criar Nova Banda",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardElevated)
                            .border(1.dp, AccentCyan, RoundedCornerShape(10.dp))
                            .clickable {
                                targetBandIdForLogo = null
                                pickLogoLauncher.launch("image/*")
                            },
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
                            Text("+Logo", color = AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    StageTextField(
                        value = newBandName,
                        onValueChange = { newBandName = it },
                        label = "Nome da Banda",
                        placeholder = "Digite o nome da banda",
                        modifier = Modifier.weight(1f)
                    )
                }

                StageTextField(
                    value = newBandPlaylistUrl,
                    onValueChange = { newBandPlaylistUrl = it },
                    label = "Playlist Spotify da Banda (opcional)",
                    placeholder = "https://open.spotify.com/playlist/..."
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
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Criar Banda", fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = AccentCyan, fontWeight = FontWeight.Bold)
                    }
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
    fun routeText(mode: Int): String = when (mode) {
        NativeAudioBridge.ROUTE_LR -> "Estéreo (L + R)"
        NativeAudioBridge.ROUTE_L -> "Canal Esquerdo (L)"
        NativeAudioBridge.ROUTE_R -> "Canal Direito (R)"
        else -> "Mudo"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Fluxo de Áudio & Hardware",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Text(
                    text = if (hwStatus.isUsbConnected) {
                        "Interface USB detectada: ${hwStatus.usbName}"
                    } else {
                        "Modo Celular S25 (${hwStatus.outputLabel})"
                    },
                    color = if (hwStatus.isUsbConnected) AccentGreen else TextSecondary,
                    fontSize = 12.sp
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("1. ENTRADA (VU, Afinador, Gravar)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Origem: ${hwStatus.usbName.takeIf { hwStatus.isUsbConnected } ?: hwStatus.inputLabel}", color = TextPrimary, fontSize = 13.sp)
                            Text(
                                text = if (isInStreamActive) {
                                    "Stream ativo (${NativeAudioBridge.getInputSampleRate()} Hz)"
                                } else {
                                    "Stream parado — toque em Reescanear"
                                },
                                color = if (isInStreamActive) AccentGreen else AccentAmber,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = inputEnabled,
                            onCheckedChange = { onToggleInput() },
                            colors = SwitchDefaults.colors(checkedTrackColor = AccentCyan)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("2. SAÍDA DO APP (Cabo Y / Fone)", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Destino: ${hwStatus.usbName.takeIf { hwStatus.isUsbConnected } ?: hwStatus.outputLabel}", color = TextPrimary, fontSize = 13.sp)
                            Text(
                                text = if (isOutStreamActive) {
                                    "Click: ${routeText(clickRouting)} • VS: ${routeText(vsRouting)}"
                                } else {
                                    "Saída parada — toque em Reescanear"
                                },
                                color = if (isOutStreamActive) TextSecondary else AccentAmber,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = outputEnabled,
                            onCheckedChange = { onToggleOutput() },
                            colors = SwitchDefaults.colors(checkedTrackColor = AccentGreen)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = TextSecondary)
                    }
                    Button(
                        onClick = onRescan,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reescanear Hardware", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ============================================================================
// COMPONENTES REUTILIZÁVEIS DE INTERFACE
// ============================================================================

@Composable
private fun rememberDebouncedAction(cooldownMs: Long = 350L, onClick: () -> Unit): () -> Unit {
    val latestOnClick by rememberUpdatedState(onClick)
    var lastClickMs by remember { mutableLongStateOf(0L) }
    return remember(cooldownMs) {
        {
            val now = System.currentTimeMillis()
            if (now - lastClickMs >= cooldownMs) {
                lastClickMs = now
                latestOnClick()
            }
        }
    }
}

@Composable
private fun ConsoleCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            content = content
        )
    }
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
        shape = RoundedCornerShape(6.dp),
        color = if (active) activeColor.copy(alpha = 0.22f) else CardElevated,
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
                maxLines = 1
            )
            if (showArrow) {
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
private fun RoutingSelectorRow(
    label: String,
    selectedMode: Int,
    onSelectMode: (Int) -> Unit
) {
    val options = listOf(
        NativeAudioBridge.ROUTE_L to "L",
        NativeAudioBridge.ROUTE_R to "R",
        NativeAudioBridge.ROUTE_LR to "L+R",
        NativeAudioBridge.ROUTE_MUTE to "Mudo"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = TextSecondary, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (mode, text) ->
                val selected = selectedMode == mode
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(6.dp),
                    color = when {
                        selected && mode == NativeAudioBridge.ROUTE_MUTE -> AccentRed
                        selected -> AccentCyan
                        else -> CardElevated
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            selected && mode == NativeAudioBridge.ROUTE_MUTE -> AccentRed
                            selected -> AccentCyan
                            else -> BorderSubtle
                        }
                    )
                ) {
                    Text(
                        text = text,
                        color = if (selected) Color.Black else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MixerSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = TextPrimary, fontSize = 13.sp)
            Text(text = valueText, color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
    }
}

@Composable
private fun DynamicsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, color = if (checked) AccentGreen else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(text = subtitle, color = TextSecondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = AccentGreen)
        )
    }
}

@Composable
private fun SmallSquareButton(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = CardElevated,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Text(
            text = text,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun BadgePill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun StageTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, color = TextSecondary.copy(alpha = 0.6f), fontSize = 13.sp) },
        singleLine = singleLine,
        minLines = minLines,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentGreen,
            unfocusedBorderColor = BorderSubtle,
            focusedLabelColor = AccentGreen,
            unfocusedLabelColor = TextSecondary,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    )
}

@Composable
private fun StageBottomNavBar(
    selectedIndex: Int,
    compact: Boolean = false,
    onSelectTab: (Int) -> Unit
) {
    val items = listOf("Palco", "Mixer", "Setlist", "Afinador", "Gravar", "Vídeo")
    Surface(
        color = CardDark,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = if (compact) 3.dp else 6.dp, horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { idx, label ->
                val selected = selectedIndex == idx
                val tint = if (selected) AccentCyan else TextSecondary
                if (compact) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { onSelectTab(idx) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = label,
                            color = tint,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectTab(idx) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(18.dp)) {
                                when (idx) {
                                    0 -> {
                                        val path = androidx.compose.ui.graphics.Path().apply {
                                            moveTo(size.width * 0.25f, size.height * 0.15f)
                                            lineTo(size.width * 0.85f, size.height * 0.5f)
                                            lineTo(size.width * 0.25f, size.height * 0.85f)
                                            close()
                                        }
                                        drawPath(path, color = tint)
                                    }
                                    1 -> {
                                        val xs = listOf(0.25f, 0.5f, 0.75f)
                                        val knobs = listOf(0.35f, 0.7f, 0.45f)
                                        xs.forEachIndexed { i, xFrac ->
                                            val x = size.width * xFrac
                                            drawLine(tint, Offset(x, size.height * 0.15f), Offset(x, size.height * 0.85f), strokeWidth = 2.dp.toPx())
                                            drawCircle(tint, radius = 2.5.dp.toPx(), center = Offset(x, size.height * knobs[i]))
                                        }
                                    }
                                    2 -> {
                                        listOf(0.28f, 0.5f, 0.72f).forEach { yFrac ->
                                            val y = size.height * yFrac
                                            drawLine(tint, Offset(size.width * 0.2f, y), Offset(size.width * 0.85f, y), strokeWidth = 2.dp.toPx())
                                        }
                                    }
                                    3 -> {
                                        drawArc(
                                            color = tint,
                                            startAngle = 180f,
                                            sweepAngle = 180f,
                                            useCenter = false,
                                            style = Stroke(width = 2.dp.toPx())
                                        )
                                        drawLine(
                                            tint,
                                            Offset(size.width * 0.5f, size.height * 0.75f),
                                            Offset(size.width * 0.65f, size.height * 0.3f),
                                            strokeWidth = 2.dp.toPx()
                                        )
                                    }
                                    4 -> {
                                        drawCircle(
                                            color = if (selected) AccentRed else tint,
                                            radius = size.minDimension * 0.32f
                                        )
                                    }
                                    5 -> {
                                        drawRoundRect(
                                            color = tint,
                                            topLeft = Offset(size.width * 0.12f, size.height * 0.22f),
                                            size = Size(size.width * 0.52f, size.height * 0.56f),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                                        )
                                        val camPath = androidx.compose.ui.graphics.Path().apply {
                                            moveTo(size.width * 0.66f, size.height * 0.36f)
                                            lineTo(size.width * 0.90f, size.height * 0.24f)
                                            lineTo(size.width * 0.90f, size.height * 0.76f)
                                            lineTo(size.width * 0.66f, size.height * 0.64f)
                                            close()
                                        }
                                        drawPath(camPath, color = tint)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = tint,
                            fontSize = 10.sp,
                            maxLines = 1,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}
