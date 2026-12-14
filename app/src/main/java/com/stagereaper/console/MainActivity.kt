package com.stagereaper.console

import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.Manifest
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
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.sin
import kotlin.system.exitProcess

private fun prevWiredLabelEquals(prevLabel: String, nextLabel: String): Boolean {
    return prevLabel.trim().equals(nextLabel.trim(), ignoreCase = true)
}

class MainActivity : ComponentActivity() {

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v6.1: perfil de desempenho (detecção na primeira abertura; escolha manual fica salva)
        DevicePerformanceProfile.init(this)
        // v7.5: grade unificada do Palco (mesma cadeia do Estúdio) precisa dos pacotes de modelo
        StageGridUnifier.attach(this)
        // v6.3: monitor de hardware (HUD) — só lê /proc quando ligado no Perfil
        HardwareTelemetryMonitor.init(this)
        ensurePermissions()
        // Etapa 5.2: skin e estilo de botão salvos no aparelho, aplicados antes do primeiro quadro.
        StageSkinState.load(this)
        // v7.1.9 (M1): registro local de falha + modo seguro na abertura seguinte a uma queda
        StageCrashGuard.install(this)
        val startupCrash = runCatching { StageCrashGuard.consume(this) }.getOrNull()
        if (startupCrash != null) HardwareTelemetryMonitor.suspendForSession()

        setContent {
            MaterialTheme(colorScheme = stageColorScheme()) {
                // v7.1 (Frente 5): classe da janela disponível para qualquer tela (LocalStageWindow.current)
                androidx.compose.runtime.CompositionLocalProvider(LocalStageWindow provides rememberStageWindow()) {
                    StageReaperApp(onExitApp = {
                        performCompleteShutdown()
                    }, startupCrash = startupCrash)
                }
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
    val activePreset: String = MixerPresetNames.DIRECT,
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
        // v7.1: nomes antigos ("Direto Momix", "Mic S25") convertidos para os rótulos neutros
        activePreset = MixerPresetNames.migrate(prefs.getString("mixer_preset", MixerPresetNames.DIRECT)),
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
            val wsBytes = workspace.toJsonString().toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("workspace.json"))
            zos.write(wsBytes)
            zos.closeEntry()
            packagedFiles++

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
                put("recCapture", StageRecPrefs.load(context).toJson()) // v7.1: Áudio Puro/Mixado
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

            StageStudioExtensions.listRecordings(context).forEach { wav ->
                addFileToZip("recordings/${wav.name}", wav)
            }

            // v7.0 Estúdio: projetos de partitura (fonte importada + score.meta.json)
            ScoreStorage.backupEntries(context).forEach { (entryPath, file) ->
                addFileToZip(entryPath, file)
            }
            // v7.0 (7.5): SoundFont .sf2 importada pelo usuário
            StudioNativeBridge.backupSoundFontFile(context)?.let { addFileToZip(StudioNativeBridge.BACKUP_SF2_ENTRY, it) }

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
        val vsCacheDir = File(context.filesDir, "vs_cache").apply { mkdirs() }
        val recDir = StageStudioExtensions.listRecordings(context).firstOrNull()?.parentFile
            ?: File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "StageReaper_Recordings").apply { mkdirs() }
        val moviesDir = (context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: File(context.filesDir, "videos")).apply { mkdirs() }

        // v7.1.9 (A3): restauração em duas fases — copia o .ZIP, valida (diretório central, workspace.json, CRC,
        // espaço) numa pasta temporária e SÓ DEPOIS troca os arquivos. Backup truncado não apaga nada da biblioteca.
        val staging = File(context.cacheDir, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        val zipCopy = File(staging, "backup.zip")
        try {
            val rawIn = context.contentResolver.openInputStream(srcUri)
                ?: throw IllegalStateException("Não foi possível ler o arquivo selecionado")
            rawIn.use { input -> FileOutputStream(zipCopy).use { out -> input.copyTo(out, 64 * 1024) } }
        } catch (e: java.io.IOException) {
            staging.deleteRecursively()
            throw IllegalStateException("Não foi possível copiar o Backup (espaço cheio ou arquivo ilegível). Nada foi alterado.", e)
        }
        val staged = try {
            BackupRestore.stage(zipCopy, File(staging, "x")) { minOf(context.filesDir.usableSpace, recDir.usableSpace) }
        } finally {
            zipCopy.delete()
        }
        val workspaceJsonRaw: String? = staged.workspaceJson
        val mixerJsonRaw: String? = staged.mixerJson
        val restoredMedia = try {
            BackupRestore.commit(staged) { name, file ->
                val safeName = File(name).name
                when {
                    name.startsWith("vs_cache/") && safeName.isNotBlank() -> BackupRestore.place(file, File(vsCacheDir, safeName))
                    name.startsWith("recordings/") && safeName.isNotBlank() -> BackupRestore.place(file, File(recDir, safeName))
                    name == StudioNativeBridge.BACKUP_SF2_ENTRY -> file.inputStream().use { StudioNativeBridge.restoreSoundFont(context, it) }
                    name.startsWith("${ScoreStorage.ROOT_DIR}/") && safeName.isNotBlank() ->
                        file.inputStream().use { ScoreStorage.restoreBackupEntry(context, name, it) }
                    name.startsWith("videos/") && safeName.isNotBlank() -> BackupRestore.place(file, File(moviesDir, safeName))
                    else -> false
                }
            }
        } finally {
            staging.deleteRecursively()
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
                obj.optJSONObject("recCapture")?.let { StageRecPrefs.save(context, StageRecPrefs.Settings.fromJson(it)) }
                SavedMixerPrefs(
                    masterVolume = obj.optDouble("masterVolume", 1.0).toFloat().coerceIn(0f, 1.3f),
                    activePreset = MixerPresetNames.migrate(obj.optString("activePreset", MixerPresetNames.DIRECT)),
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

/**
 * Etapa 3 — Revisão manual do beatmap montada em Kotlin sobre o payload canônico v4 (samples a 48 kHz).
 *
 * O JSON gerado é reimportado no motor (`NativeAudioBridge.importVsBeatMapJson`), que recusa mapas de
 * outra faixa (`trackFrames`) e reconstrói os metadados de compasso. A detecção automática original nunca
 * é alterada: ela segue no bloco `autoDetection` e no `VsTrackItem.autoBeatMapPayload`.
 *
 * Ordem das chaves controlada de propósito: o leitor JSON nativo pega a PRIMEIRA ocorrência de cada chave,
 * então os escalares de topo vêm antes dos objetos aninhados (`autoDetection`, `manualEdit`, candidatos).
 */
internal object BeatMapReviewEditor {
    /** Faixa de BPM aceita pelo import do motor nativo (fora dela o valor seria grampeado e desalinharia). */
    const val ENGINE_MIN_BPM = 45f
    const val ENGINE_MAX_BPM = 240f
    private const val SR = 48000.0
    private const val MAX_BEATS = 100_000

    fun isCandidateUsable(candidate: BeatMapTempoCandidate): Boolean =
        candidate.bpm in ENGINE_MIN_BPM..ENGINE_MAX_BPM

    /**
     * Etapa 4 — semântica única (igual ao motor nativo `meterPulseOf`): o BPM é SEMPRE em semínimas
     * (convenção de DAW/VST). Duração de um pulso do clique em semínimas:
     *  x/4 → 1; x/8 simples → 1/2 (colcheia); 6/8, 9/8, 12/8 → 1/2 em colcheias (padrão do app) ou
     *  3/2 (semínima pontuada) quando a sensação TWO_DOTTED foi escolhida.
     */
    fun pulseUnitQuarters(timeSigNum: Int, timeSigDen: Int, sixEightFeel: Int): Double {
        val num = timeSigNum.coerceIn(1, 16)
        return when {
            timeSigDen != 8 -> 1.0
            num >= 6 && num % 3 == 0 && sixEightFeel == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED -> 1.5
            else -> 0.5
        }
    }

    /** Duração (frames 48 kHz) de um pulso do clique para este BPM (em semínimas) e compasso. */
    fun periodFrames(
        bpm: Float,
        timeSigNum: Int = 4,
        timeSigDen: Int = 4,
        sixEightFeel: Int = NativeAudioBridge.SIX_EIGHT_SIX_EIGHTHS
    ): Double = if (bpm > 0f) (60.0 / bpm.toDouble()) * pulseUnitQuarters(timeSigNum, timeSigDen, sixEightFeel) * SR else 0.0

    /** Pulsos do clique por compasso (= numeração da grade). 6/8 em colcheias: 6; pontuado: 2. */
    fun beatsPerBar(timeSigNum: Int, timeSigDen: Int, sixEightFeel: Int): Int {
        val num = timeSigNum.coerceIn(1, 16)
        return if (timeSigDen == 8 && num >= 6 && num % 3 == 0 && sixEightFeel == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED) {
            (num / 3).coerceAtLeast(1)
        } else {
            num
        }
    }

    /**
     * Escolhe um candidato de andamento. Mantém o Tempo 1 marcado pelo músico (se houver); senão usa a fase
     * do próprio candidato ou o Tempo 1 atual. A grade resultante é fixa (pulso estável).
     */
    fun withTempoCandidate(
        base: BeatMapPayload,
        auto: BeatMapPayload?,
        candidate: BeatMapTempoCandidate,
        trackFrames: Long
    ): String? {
        if (!isCandidateUsable(candidate)) return null
        // Etapa 4 — mapa variável (banda ao vivo / deriva de andamento): 1×, 2× e ½× continuam seguindo
        // as batidas reais. Só as relações 1,5× / ⅔× caem na grade fixa (não há batida real para seguir).
        if (base.lockMode == NativeAudioBridge.MAP_MODE_VARIABLE_MAP && base.bpm > 0f) {
            val ratio = candidate.bpm / base.bpm
            val factor = when {
                kotlin.math.abs(ratio - 1f) <= 0.02f -> 1
                kotlin.math.abs(ratio - 2f) <= 0.04f -> 2
                kotlin.math.abs(ratio - 0.5f) <= 0.01f -> -2
                else -> 0
            }
            if (factor != 0) {
                rescaleVariableMap(base, auto, factor, candidate, trackFrames)?.let { return it }
            }
        }
        val keepUserDownbeat = base.isManual && base.manualLastAction.contains("downbeat", ignoreCase = true)
        val period = periodFrames(candidate.bpm, base.timeSigNumerator, base.timeSigDenominator, base.compoundSixEightFeel)
        val downbeat = when {
            keepUserDownbeat -> base.downbeatSample
            // Batida da grade do candidato mais próxima do Tempo 1 atual (não a 1ª batida/anacruse da grade).
            candidate.phaseSample > 0L && period > 1.0 -> {
                val k = Math.round((base.downbeatSample - candidate.phaseSample).toDouble() / period)
                Math.round(candidate.phaseSample + k * period).coerceAtLeast(0L)
            }
            else -> base.downbeatSample
        }
        return buildLockedGrid(
            base = base,
            auto = auto,
            bpm = candidate.bpm,
            downbeatRaw = downbeat,
            trackFrames = trackFrames,
            action = if (keepUserDownbeat) "candidate+downbeat" else "candidate",
            stats = candidate
        )
    }

    /** Reposiciona o Tempo 1 sem alterar o BPM escolhido. */
    fun withDownbeat(base: BeatMapPayload, auto: BeatMapPayload?, downbeatSample: Long, trackFrames: Long): String? {
        val action = if (base.manualLastAction.startsWith("candidate")) "candidate+downbeat" else "downbeatTimeline"
        return if (base.lockMode == NativeAudioBridge.MAP_MODE_VARIABLE_MAP) {
            shiftVariableMap(base, auto, downbeatSample, trackFrames, action)
        } else {
            // v7.6.2: grade reta desliza inteira (batidas, BPM em 3 casas, trechos 12/8 e Virada Composta preservados);
            // a reconstrução antiga (barArrays = null) só fica de reserva
            BeatgridOps.crave(base.rawJson, downbeatSample, resolveTotalFrames(base, trackFrames))
                ?: buildLockedGrid(base, auto, base.bpm, downbeatSample, trackFrames, action, stats = null)
        }
    }

    private fun resolveTotalFrames(base: BeatMapPayload, trackFrames: Long): Long = when {
        trackFrames > 0L -> trackFrames
        base.trackFrames > 0L -> base.trackFrames
        else -> 0L
    }

    private fun buildLockedGrid(
        base: BeatMapPayload,
        auto: BeatMapPayload?,
        bpm: Float,
        downbeatRaw: Long,
        trackFrames: Long,
        action: String,
        stats: BeatMapTempoCandidate?
    ): String? {
        val total = resolveTotalFrames(base, trackFrames)
        val raw = runCatching { JSONObject(base.rawJson) }.getOrNull() ?: JSONObject()
        val feel = base.compoundSixEightFeel
        // Pulso do clique (não a semínima): no 6/8 em colcheias a grade tem 6 batidas por compasso.
        val period = periodFrames(bpm, base.timeSigNumerator, base.timeSigDenominator, feel)
        if (total <= 0L || period <= 1.0 || bpm !in ENGINE_MIN_BPM..ENGINE_MAX_BPM) return null
        val downbeat = downbeatRaw.coerceIn(0L, total - 1L)

        // A grade começa no primeiro compasso inteiro dentro da faixa, para a numeração de compassos
        // (reconstruída pelo motor a partir da 1ª batida) cair exatamente no Tempo 1 escolhido.
        val barFrames = period * beatsPerBar(base.timeSigNumerator, base.timeSigDenominator, feel)
        val barsBack = kotlin.math.floor(downbeat.toDouble() / barFrames)
        val gridStart = downbeat.toDouble() - barsBack * barFrames

        val beats = JSONArray()
        val localBpms = JSONArray()
        var k = 0
        while (k < MAX_BEATS) {
            val pos = gridStart + k * period
            if (pos >= total.toDouble()) break
            beats.put(Math.round(pos))
            localBpms.put(bpm.toDouble())
            k++
        }
        if (beats.length() < 4) return null

        return writePayload(
            raw = raw,
            base = base,
            auto = auto,
            bpm = bpm,
            downbeat = downbeat,
            gridAnchor = Math.round(gridStart),
            totalFrames = total,
            lockMode = NativeAudioBridge.MAP_MODE_LOCKED_GRID,
            regularity = 1.0,
            outlierRatio = 0.0,
            action = action,
            stats = stats,
            beatFrames = beats,
            localBpms = localBpms,
            barArrays = null
        )
    }

    /**
     * Mapa variável com outro pulso: 1 = mantém as batidas, 2 = insere o ponto médio (dobro), -2 = uma a
     * cada duas a partir do Tempo 1 (metade). A grade começa num Tempo 1 (o motor numera a partir dali).
     */
    private fun rescaleVariableMap(
        base: BeatMapPayload,
        auto: BeatMapPayload?,
        factor: Int,
        candidate: BeatMapTempoCandidate,
        trackFrames: Long
    ): String? {
        val total = resolveTotalFrames(base, trackFrames)
        if (total <= 0L) return null
        val raw = runCatching { JSONObject(base.rawJson) }.getOrNull() ?: return null
        val src = raw.optJSONArray("beatFrames") ?: return null
        val frames = ArrayList<Double>(src.length())
        for (i in 0 until src.length()) {
            val v = src.optDouble(i, Double.NaN)
            if (v.isFinite() && v >= 0.0 && v < total.toDouble()) frames.add(v)
        }
        if (frames.size < 4) return null
        val scaled: List<Double> = when (factor) {
            2 -> buildList {
                for (i in frames.indices) {
                    add(frames[i])
                    if (i + 1 < frames.size) add((frames[i] + frames[i + 1]) / 2.0)
                }
            }
            -2 -> {
                val dIdx = frames.indices.minByOrNull { kotlin.math.abs(frames[it] - base.downbeatSample.toDouble()) } ?: 0
                frames.filterIndexed { i, _ -> Math.floorMod(i - dIdx, 2) == 0 }
            }
            else -> frames
        }
        // Primeira batida = um Tempo 1 (compassos inteiros antes do Tempo 1 marcado)
        // Mesmo compasso no pulso novo: 4/4 a 2x continua com 4 pulsos por compasso (compassos mais curtos)
        val bpb = beatsPerBar(base.timeSigNumerator, base.timeSigDenominator, base.compoundSixEightFeel)
        val dIdx = scaled.indices.minByOrNull { kotlin.math.abs(scaled[it] - base.downbeatSample.toDouble()) } ?: 0
        val start = Math.floorMod(dIdx, bpb.coerceAtLeast(1))
        val kept = scaled.drop(start)
        if (kept.size < 4) return null
        val unit = pulseUnitQuarters(base.timeSigNumerator, base.timeSigDenominator, base.compoundSixEightFeel)
        val beats = JSONArray()
        val localBpms = JSONArray()
        for (i in kept.indices) {
            beats.put(Math.round(kept[i]))
            val dt = if (i + 1 < kept.size) kept[i + 1] - kept[i] else kept[i] - kept[i - 1]
            // BPM local em semínimas a partir do intervalo real entre pulsos (já no pulso novo)
            val local = if (dt > 1.0) 60.0 * unit * SR / dt else candidate.bpm.toDouble()
            localBpms.put(if (local.isFinite()) local.coerceIn(30.0, 300.0) else candidate.bpm.toDouble())
        }
        return writePayload(
            raw = raw,
            base = base,
            auto = auto,
            bpm = candidate.bpm,
            downbeat = base.downbeatSample.coerceIn(0L, total - 1L),
            gridAnchor = beats.optLong(0, base.downbeatSample),
            totalFrames = total,
            lockMode = NativeAudioBridge.MAP_MODE_VARIABLE_MAP,
            regularity = raw.optDouble("regularityScore", base.regularityScore.toDouble()),
            outlierRatio = raw.optDouble("intervalOutlierRatio", 0.0),
            action = "candidate",
            stats = candidate,
            beatFrames = beats,
            localBpms = localBpms,
            barArrays = null
        )
    }

    /** Mapa variável (rubato): desloca todas as batidas pelo mesmo delta, preservando a curva de andamento. */
    private fun shiftVariableMap(
        base: BeatMapPayload,
        auto: BeatMapPayload?,
        downbeatRaw: Long,
        trackFrames: Long,
        action: String
    ): String? {
        val total = resolveTotalFrames(base, trackFrames)
        if (total <= 0L) return null
        val raw = runCatching { JSONObject(base.rawJson) }.getOrNull() ?: return null
        val srcBeats = raw.optJSONArray("beatFrames") ?: return null
        val downbeat = downbeatRaw.coerceIn(0L, total - 1L)
        val delta = (downbeat - base.downbeatSample).toDouble()

        val perBeatKeys = listOf("localBpms", "barNumbers", "beatInBars", "timeSigNumerators", "timeSigDenominators", "localSubdivisions")
        val srcArrays = perBeatKeys.associateWith { key ->
            raw.optJSONArray(key)?.takeIf { it.length() == srcBeats.length() }
        }
        val beats = JSONArray()
        val outArrays = perBeatKeys.associateWith { JSONArray() }
        for (i in 0 until srcBeats.length()) {
            val pos = srcBeats.optDouble(i, Double.NaN) + delta
            if (!pos.isFinite() || pos < 0.0 || pos >= total.toDouble()) continue
            beats.put(Math.round(pos))
            perBeatKeys.forEach { key ->
                val src = srcArrays[key]
                if (src != null) outArrays.getValue(key).put(src.get(i))
            }
        }
        if (beats.length() < 4) return null

        val localBpms = outArrays.getValue("localBpms").takeIf { it.length() == beats.length() } ?: JSONArray().apply {
            repeat(beats.length()) { put(base.bpm.toDouble()) }
        }
        val barArrays = perBeatKeys.drop(1)
            .associateWith { outArrays.getValue(it) }
            .takeIf { m -> m.values.all { it.length() == beats.length() } }

        return writePayload(
            raw = raw,
            base = base,
            auto = auto,
            bpm = base.bpm,
            downbeat = downbeat,
            gridAnchor = beats.optLong(0, downbeat),
            totalFrames = total,
            lockMode = NativeAudioBridge.MAP_MODE_VARIABLE_MAP,
            regularity = raw.optDouble("regularityScore", base.regularityScore.toDouble()),
            outlierRatio = raw.optDouble("intervalOutlierRatio", 0.0),
            action = action,
            stats = null,
            beatFrames = beats,
            localBpms = localBpms,
            barArrays = barArrays
        )
    }

    private fun safe(v: Double, fallback: Double = 0.0): Double = if (v.isFinite()) v else fallback

    private fun writePayload(
        raw: JSONObject,
        base: BeatMapPayload,
        auto: BeatMapPayload?,
        bpm: Float,
        downbeat: Long,
        gridAnchor: Long,
        totalFrames: Long,
        lockMode: Int,
        regularity: Double,
        outlierRatio: Double,
        action: String,
        stats: BeatMapTempoCandidate?,
        beatFrames: JSONArray,
        localBpms: JSONArray,
        barArrays: Map<String, JSONArray>?
    ): String {
        val autoRef = auto ?: base
        val autoBpm = if (autoRef.autoBpm > 0f) autoRef.autoBpm else autoRef.bpm
        val autoDownbeat = autoRef.autoDownbeatSample
        val candidates = base.candidates.ifEmpty { auto?.candidates ?: emptyList() }

        val out = JSONObject()
        // 1) Escalares de topo (lidos pelo motor nativo pela primeira ocorrência)
        out.put("schema", "stagereaper.beatmap")
        out.put("version", BeatMapPayload.CURRENT_VERSION)
        out.put("sampleRate", BeatMapPayload.SAMPLE_RATE_48K)
        out.put("timeUnit", "samples48k")
        out.put("trackFrames", totalFrames)
        out.put("source", BeatMapSource.MANUAL.wireName)
        out.put("primaryBpm", safe(bpm.toDouble(), 120.0))
        out.put("firstBeatSample", downbeat)
        out.put("detectedSubdivision", base.subdivision)
        out.put("primaryTimeSigNumerator", base.timeSigNumerator)
        out.put("primaryTimeSigDenominator", base.timeSigDenominator)
        out.put("lockMode", lockMode)
        out.put("compoundSixEightFeel", base.compoundSixEightFeel)
        out.put("bpmUnit", "quarter")
        out.put("regularityScore", safe(regularity, 1.0).coerceIn(0.0, 1.0))
        out.put("intervalOutlierRatio", safe(outlierRatio).coerceIn(0.0, 1.0))
        out.put("isUserVerified", true)
        out.put("hasMeterChanges", base.hasMeterChanges)
        out.put("hasSubdivisionChanges", raw.optBoolean("hasSubdivisionChanges", false))
        out.put("rhythmicConfidenceHigh", true)
        out.put("ternaryGroup", raw.optBoolean("ternaryGroup", false))
        out.put("firstAudibleSample", base.firstAudibleSample)
        out.put("gridAnchorSample", gridAnchor.coerceAtLeast(0L))
        out.put("downbeatSample", downbeat)
        out.put("noiseFloorDb", safe(raw.optDouble("noiseFloorDb", -96.0), -96.0))
        out.put("signalFloorDb", safe(raw.optDouble("signalFloorDb", -60.0), -60.0))
        out.put("adherencePct", (stats?.adherencePct ?: base.adherencePct).toDouble())
        out.put("stabilityPct", (stats?.stabilityPct ?: base.stabilityPct).toDouble())
        out.put("confidencePct", (stats?.confidencePct ?: base.confidencePct).toDouble())
        out.put("firstHalfBpm", (stats?.firstHalfBpm ?: base.firstHalfBpm).toDouble())
        out.put("secondHalfBpm", (stats?.secondHalfBpm ?: base.secondHalfBpm).toDouble())
        out.put("tempoChangeCount", base.tempoChangeCount)
        out.put("meterChangeCount", base.meterChangeCount)
        out.put("tempoDriftMs", safe(base.tempoDriftMs.toDouble()))
        out.put("autoFollowsDrift", lockMode == NativeAudioBridge.MAP_MODE_VARIABLE_MAP && base.autoFollowsDrift)
        out.put("phaseLockRatio", safe(base.phaseLockRatio.toDouble()))

        // 2) Detecção automática preservada (nunca sobrescrita pela revisão)
        val rawAuto = runCatching { JSONObject(autoRef.rawJson).optJSONObject("autoDetection") }.getOrNull()
        val autoObj = if (rawAuto != null && rawAuto.optBoolean("available", false)) {
            rawAuto
        } else {
            JSONObject().apply {
                put("available", true)
                put("bpm", safe(autoBpm.toDouble()))
                put("downbeatSample", autoDownbeat)
                put("timeSigNumerator", autoRef.timeSigNumerator)
                put("timeSigDenominator", autoRef.timeSigDenominator)
                put("subdivision", autoRef.subdivision)
                put("confidencePct", autoRef.confidencePct.toDouble())
            }
        }
        out.put("autoDetection", autoObj)

        // 3) Registro da edição manual
        out.put("manualEdit", JSONObject().apply {
            put("edited", true)
            put("lastAction", action)
            put("bpm", safe(bpm.toDouble()))
            put("downbeatSample", downbeat)
            put("phaseShiftMs", safe((downbeat - autoDownbeat).toDouble() * 1000.0 / SR))
            put("tempoFactor", if (autoBpm > 0f) safe(bpm.toDouble() / autoBpm.toDouble(), 1.0) else 1.0)
        })

        // 4) Candidatos (marca o escolhido) e arrays por batida
        val candArr = JSONArray()
        candidates.forEach { c ->
            candArr.put(c.copy(selected = abs(c.bpm - bpm) < 0.05f).toJson())
        }
        out.put("tempoCandidates", candArr)
        out.put("beatFrames", beatFrames)
        out.put("localBpms", localBpms)
        if (barArrays != null) {
            for (entry in barArrays.entries) out.put(entry.key, entry.value)
        }
        return out.toString()
    }
}

@Composable
fun StageReaperApp(onExitApp: () -> Unit, startupCrash: StageCrashGuard.CrashInfo? = null) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    // v7.1 (Frente 5): classe da janela (Compacta/Média/Expandida) para todas as telas
    val stageWindow = rememberStageWindow()
    // v7.2.3: orientação lida da mesma classe de janela (uma fonte só para todas as decisões de layout)
    val isLandscape = stageWindow.landscape
    val scope = rememberCoroutineScope()

    var workspace by remember { mutableStateOf(loadWorkspaceFromPrefs(context)) }
    // v7.1 (Frente 4): apelidos do "Meu Equipamento / Setup" nos rótulos de hardware (sem marcas fixas)
    LaunchedEffect(workspace.profile.setup) { GearLabels.setup = workspace.profile.setup }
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
    // v7.1.9 (M1): depois de uma queda, abre direto (sem a abertura animada) e mostra o aviso do modo seguro
    var showSplashOverlay by remember { mutableStateOf(startupCrash == null && isSplashEnabledInPrefs(context)) }
    var crashNotice by remember { mutableStateOf(startupCrash) }
    // v7.2.3: confirmação única para ações destrutivas (excluir VS, remover banda)
    var pendingConfirm by remember { mutableStateOf<StageConfirm?>(null) }

    val installedVersionName = remember { StageAutoUpdater.getInstalledVersionName(context) }
    var availableUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var updateDownloadProgress by remember { mutableIntStateOf(0) }
    // v6.0: true quando a API do GitHub não deu acesso (repo privado/sem Token) — o Perfil oferece abrir as Releases
    var updateNeedsBrowser by remember { mutableStateOf(false) }
    var githubToken by remember { mutableStateOf(StageAutoUpdater.loadGithubToken(context)) }

    val activeBand = workspace.bands.firstOrNull { it.id == workspace.activeBandId }
        ?: workspace.bands.firstOrNull()
    val activeSong = activeBand?.songs?.firstOrNull { it.id == workspace.activeSongId }
    // VS escolhido direto na biblioteca do Palco: só carrega/toca no motor, NUNCA é gravado na música do
    // Setlist (vínculo só pelo botão "Vincular VS" do modal). Vale enquanto a mesma música estiver ativa.
    var stageVsOverride by remember { mutableStateOf<Pair<String?, String>?>(null) }
    val songLinkedVsTrack = activeBand?.vsLibrary?.firstOrNull { it.id == activeSong?.vsTrackId }
    val stageOverrideTrack = stageVsOverride
        ?.takeIf { it.first == activeSong?.id }
        ?.let { pick -> activeBand?.vsLibrary?.firstOrNull { it.id == pick.second } }
        ?.takeIf { it.id != songLinkedVsTrack?.id }
    val isStageVsOverride = stageOverrideTrack != null
    val activeVsTrack = stageOverrideTrack ?: songLinkedVsTrack

    var recordingsList by remember { mutableStateOf(StageStudioExtensions.listRecordings(context)) }
    val activeLinkedRecFile = remember(activeSong?.linkedRecordingFileName, recordingsList) {
        val fileName = activeSong?.linkedRecordingFileName
        if (fileName.isNullOrBlank()) null else recordingsList.firstOrNull { it.name == fileName && it.exists() }
    }
    val activeLinkedRecMeta = remember(activeLinkedRecFile?.name, workspace.recordingsMeta) {
        val name = activeLinkedRecFile?.name
        if (name.isNullOrBlank()) null else workspace.recordingsMeta.firstOrNull { it.fileName == name }
    }
    val hasStageAudio = activeVsTrack != null || (!isStageVsOverride && activeLinkedRecFile != null)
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
    // v7.3: trabalho pesado do Estúdio (transcrição/stems) e Modo OLED decidem a flag junto com "Tela" e o vídeo
    val heavyJob by TranscriptionJobs.state.collectAsState()
    val oledActive by OledMode.active.collectAsState()
    val oledAuto by OledMode.auto.collectAsState()
    val heavyRunning = heavyJob?.running == true
    var playingForScreen by remember { mutableStateOf(false) }
    val effectiveKeepScreenOn = OledRules.keepScreenOn(keepScreenOn, isVideoRecordingActive, heavyRunning, playingForScreen, oledActive)
    LaunchedEffect(heavyRunning, oledAuto) {
        OledMode.touched(android.os.SystemClock.uptimeMillis())
        while (heavyRunning && oledAuto) {
            delay(1000)
            if (OledRules.shouldAutoEnter(heavyRunning, oledAuto, OledMode.active.value, OledMode.lastTouchMs,
                    android.os.SystemClock.uptimeMillis())) OledMode.enter()
        }
    }
    LaunchedEffect(heavyRunning, oledActive) {
        // terminou com a tela preta: mostra o resultado por 30 s e devolve a tela normal (sem segurar a tela acesa)
        if (oledActive && !heavyRunning) { delay(30_000); OledMode.exit() }
    }
    BackHandler(enabled = oledActive) { OledMode.exit() }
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
    // v7.3: barras globais completas abertas no Estúdio (padrão: modo foco na partitura)
    var studioBarsExpanded by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showSkinDialog by remember { mutableStateOf(false) }
    var showBandsDialog by remember { mutableStateOf(false) }
    var showHardwareDialog by remember { mutableStateOf(false) }
    var showOnlineSongDialog by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<SetlistSong?>(null) }
    var isCreatingNewSong by remember { mutableStateOf(false) }
    var statusToastBanner by remember { mutableStateOf<String?>(null) }
    // v7.1: mensagens do instalador (confirmação do Android, erro, cancelamento)
    val installerMessage by StageApkInstaller.status.collectAsState()
    LaunchedEffect(installerMessage) { installerMessage?.let { statusToastBanner = it } }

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
            if (NativeAudioBridge.isLoaded) {
                NativeAudioBridge.setInputEnabled(true)
                isInStreamActive = NativeAudioBridge.isInputStreamActive()
            }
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
    // Estado do MOTOR (clique): precisa de um valor. Metadado vazio da música cai no padrão da banda,
    // mas esse padrão nunca é gravado de volta no Setlist.
    var bpm by remember { mutableFloatStateOf(StageGridCache.initialBpm(activeSong, activeBand, activeVsTrack)) }
    var timeSigNum by remember { mutableIntStateOf(activeSong?.manualTimeSigNum ?: activeBand?.defaultTimeSigNum ?: 4) }
    var timeSigDen by remember { mutableIntStateOf(activeSong?.manualTimeSigDen ?: activeBand?.defaultTimeSigDen ?: 4) }
    // Semínima padrão (1x) ao abrir o app; só o seletor "Sub" da UI muda a subdivisão do clique
    var clickSubdivision by remember { mutableIntStateOf(NativeAudioBridge.SUBDIV_QUARTER) }
    var autoSyncBandMode by remember { mutableIntStateOf(0) }
    var accentFirstBeat by remember { mutableStateOf(activeBand?.accentFirstBeat ?: false) }
    var currentBeat by remember { mutableIntStateOf(0) }
    var clickVolume by remember { mutableFloatStateOf(activeBand?.clickVolume ?: 0.85f) }
    var clickRouting by remember { mutableIntStateOf(activeBand?.clickRouting ?: NativeAudioBridge.ROUTE_LR) }

    var isVsPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(isVsPlaying) { playingForScreen = isVsPlaying }
    var isVsStartPending by remember { mutableStateOf(false) }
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

    // ------------------------------------------------------------------------
    // Etapa 3: revisão do mapa do VS (auto x manual vinculado ao fingerprint)
    // ------------------------------------------------------------------------
    var activeVsFingerprint by remember { mutableStateOf("") }
    var activeVsFingerprintTrackId by remember { mutableStateOf<String?>(null) }

    val beatMapReviewState: BeatMapReviewUiState? = remember(activeVsTrack, activeVsFingerprint, activeVsFingerprintTrackId) {
        activeVsTrack?.let { track ->
            val fp = if (activeVsFingerprintTrackId == track.id) activeVsFingerprint else ""
            buildBeatMapReviewUiState(track, fp)
        }
    }
    val latestBeatMapReview by rememberUpdatedState(beatMapReviewState)

    /** Atualiza um VS da biblioteca lendo SEMPRE o workspace atual (seguro dentro de corrotinas). */
    fun updateVsTrackInWorkspace(trackId: String, transform: (VsTrackItem) -> VsTrackItem) {
        val ws = workspace
        if (ws.bands.none { b -> b.vsLibrary.any { it.id == trackId } }) return
        updateWorkspace(
            ws.copy(
                bands = ws.bands.map { b ->
                    if (b.vsLibrary.none { it.id == trackId }) b
                    else b.copy(vsLibrary = b.vsLibrary.map { v -> if (v.id == trackId) transform(v) else v })
                }
            )
        )
    }

    /**
     * Revisão do .beatmap do VS VINCULADO à música. Se a música não tem BPM manual, não grava nada:
     * a exibição já vem do .beatmap vinculado. Se tem, atualiza para não ficar em conflito com o mapa.
     * VS escolhido só no Palco (sem vínculo) nunca escreve na música.
     */
    fun updateSongTempoInWorkspace(songId: String?, newBpm: Float) {
        if (songId.isNullOrBlank() || newBpm !in 30f..300f || isStageVsOverride) return
        val ws = workspace
        val target = ws.bands.firstNotNullOfOrNull { b -> b.songs.firstOrNull { it.id == songId } } ?: return
        if (target.manualBpm == null || target.vsTrackId != activeVsTrack?.id) return
        updateWorkspace(
            ws.copy(
                bands = ws.bands.map { b ->
                    if (b.songs.none { it.id == songId }) b
                    else b.copy(songs = b.songs.map { s -> if (s.id == songId) s.copy(bpm = newBpm) else s })
                }
            )
        )
    }

    fun findVsTrackInWorkspace(trackId: String): VsTrackItem? =
        workspace.bands.firstNotNullOfOrNull { b -> b.vsLibrary.firstOrNull { it.id == trackId } }

    /**
     * Guarda a detecção AUTOMÁTICA publicada pelo motor (inclusive de baixa confiança, para manter os
     * candidatos). Nunca toca na revisão manual: se o motor publicou o mapa manual importado, só registra
     * o fingerprint.
     */
    fun persistAutoDetectionIfNeeded(trackId: String, fingerprint: String) {
        val track = findVsTrackInWorkspace(trackId) ?: return
        val exported = NativeAudioBridge.exportVsBeatMapJson()
        val parsed = BeatMapPayload.parse(exported)
        val fpChanged = fingerprint.isNotBlank() && track.audioFingerprint != fingerprint
        if (parsed == null || parsed.isManual) {
            if (fpChanged) updateVsTrackInWorkspace(trackId) { it.copy(audioFingerprint = fingerprint) }
            return
        }
        val expectedFrames = VsTrackFingerprint.framesOf(fingerprint) ?: -1L
        if (!parsed.matchesTrackFrames(expectedFrames)) return // o motor está com outro áudio
        val storedAuto = track.autoBeatMap
        // v7.5.1: salva só o que a carga publicou de propósito (grade unificada / análise nova) ou o que substitui um
        // automático corrompido. A v7.5 salvava QUALQUER mapa diferente e deixava o forçado sobrescrever o bom.
        val healed = StageGridUnifier.consumeHealed(track.filePath)
        val published = StageGridUnifier.consumePublished(track.filePath) && storedAuto?.rawJson != exported
        val needsSave = storedAuto == null ||
            storedAuto.version < BeatMapPayload.CURRENT_VERSION ||
            fpChanged ||
            !storedAuto.matchesTrackFrames(parsed.trackFrames) ||
            published || healed ||
            (StageGridHeal.isCorrupted(storedAuto) && !StageGridHeal.isCorrupted(parsed))
        if (needsSave) {
            // auto-cura: a revisão herdada do mapa corrompido sai junto (sem edição intencional do músico)
            updateVsTrackInWorkspace(trackId) { t -> (if (healed) t.clearManualBeatMap() else t).withAutoBeatMap(exported, fingerprint) }
        }
    }

    /**
     * Monta a revisão, importa no motor (que recusa mapa de outra faixa) e só então salva com
     * [VsTrackItem.withManualBeatMap] vinculado ao fingerprint. Nada é salvo se o motor recusar.
     */
    fun applyManualBeatMapEdit(
        failureMessage: String,
        build: (base: BeatMapPayload, auto: BeatMapPayload?, trackFrames: Long) -> String?
    ): BeatMapPayload? {
        val track = activeVsTrack
        val review = beatMapReviewState
        if (track == null || review == null) {
            statusToastBanner = "Vincule um VS a esta música para revisar o mapa."
            return null
        }
        if (!NativeAudioBridge.isLoaded || !NativeAudioBridge.hasVsTrack()) {
            statusToastBanner = "O VS ainda não está carregado no motor de áudio."
            return null
        }
        val base = review.effective ?: BeatMapPayload.parse(NativeAudioBridge.exportVsBeatMapJson())
        if (base == null) {
            statusToastBanner = "O mapa do VS ainda não está pronto para revisão."
            return null
        }
        val fp = (if (activeVsFingerprintTrackId == track.id) activeVsFingerprint else "").ifBlank { track.audioFingerprint }
        val frames = VsTrackFingerprint.framesOf(fp)
            ?: base.trackFrames.takeIf { it > 0L }
            ?: Math.round(NativeAudioBridge.getVsDurationSec().toDouble() * BeatMapPayload.SAMPLE_RATE_48K)
        val json = build(base, review.auto, frames)
        if (json == null) {
            statusToastBanner = failureMessage
            return null
        }
        if (!NativeAudioBridge.importVsBeatMapJson(json)) {
            statusToastBanner = "O motor recusou o mapa revisado (faixa diferente ou grade inválida). Nada foi salvo."
            return null
        }
        val engineJson = NativeAudioBridge.exportVsBeatMapJson()
        val canonical = engineJson.takeIf { BeatMapPayload.parse(it)?.isManual == true } ?: json
        updateVsTrackInWorkspace(track.id) { it.withManualBeatMap(canonical, fp) }
        return BeatMapPayload.parse(canonical)
    }

    /** Revisão do mapa = tempo manual: desliga o Auto-Sync (mesma regra de -1 / +1 / TAP). */
    fun lockTempoAfterMapReview(mapBpm: Float, forceBpm: Boolean): Boolean {
        val wasAutoSync = autoSyncBpmEnabled || NativeAudioBridge.isAutoSyncBpmEnabled()
        autoSyncBpmEnabled = false
        if (NativeAudioBridge.isLoaded) NativeAudioBridge.setAutoSyncBpmEnabled(false)
        if ((forceBpm || wasAutoSync) && mapBpm in 30f..300f) {
            bpm = mapBpm
            if (NativeAudioBridge.isLoaded) NativeAudioBridge.setManualBpm(mapBpm)
        }
        return wasAutoSync
    }

    /** v7.5: candidato, BPM digitado, Andamento Fixo × Mapa Variável e compasso — tudo vira revisão manual soberana. */
    fun applyMapEdit(edit: StageMapEdit) {
        if (edit is StageMapEdit.Candidate && !BeatMapReviewEditor.isCandidateUsable(edit.candidate)) {
            statusToastBanner = "Candidato fora da faixa do motor (45–240 BPM)."
            return
        }
        val applied = applyManualBeatMapEdit(failureMessage = StageMapEditText.failure(edit)) { base, auto, frames ->
            StageMapEdits.build(edit, base, auto, frames)
        } ?: return
        val wasAutoSync = lockTempoAfterMapReview(applied.bpm, forceBpm = true)
        updateSongTempoInWorkspace(activeSong?.id, applied.bpm)
        statusToastBanner = StageMapEditText.done(edit, applied) + if (wasAutoSync) " • Auto-Sync desligado" else ""
    }

    fun saveBeatMapDownbeat(downbeatSample: Long) {
        val applied = applyManualBeatMapEdit("Não foi possível posicionar o Tempo 1 nesse ponto.") { base, auto, frames ->
            BeatMapReviewEditor.withDownbeat(base, auto, downbeatSample, frames)
        } ?: return
        // v7.6.2: toda edição do Tempo 1 realinha o BPM do motor ao mapa (antes o ajuste fino deixava um BPM antigo valendo)
        val wasAutoSync = lockTempoAfterMapReview(applied.bpm, forceBpm = true)
        statusToastBanner = "Tempo 1 salvo em ${formatSecWithMs(applied.downbeatSec)} (BPM mantido)" +
            if (wasAutoSync) " • Auto-Sync desligado" else ""
    }

    fun resetBeatMapToAuto() {
        val track = activeVsTrack ?: return
        val auto = track.autoBeatMap
        val fp = (if (activeVsFingerprintTrackId == track.id) activeVsFingerprint else "").ifBlank { track.audioFingerprint }
        // v7.5: o automático é a grade unificada (Beat This! + ADTOF) quando ela já foi calculada para este áudio
        val recalc = StageGridUnifier.consumeRecalc(track.filePath)
        val unified = if (recalc) null else StageGridUnifier.cached(track.filePath)
        updateVsTrackInWorkspace(track.id) { t -> t.clearManualBeatMap().let { if (unified != null) it.withAutoBeatMap(unified, fp) else it } }
        if (NativeAudioBridge.isLoaded && NativeAudioBridge.hasVsTrack()) {
            // v7.5.1: nunca restaura um automático corrompido (142,85 do modo variável vazado)
            val restored = !recalc && ((unified != null && NativeAudioBridge.importVsBeatMapJson(unified)) ||
                (auto != null && !StageGridHeal.isCorrupted(auto) && NativeAudioBridge.importVsBeatMapJson(auto.rawJson)))
            if (!restored) {
                // Recalcular: análise nativa nova (sem forçar) + grade unificada, e guarda quando ficar pronta.
                NativeAudioBridge.reanalyzeCurrentVs(false)
                val trackId = track.id
                val path = track.filePath
                scope.launch {
                    StageStudioExtensions.awaitVsBeatMapReady(waitForCurrentAnalysis = true).analysisOrNull ?: return@launch
                    StageGridUnifier.ensure(path)
                    StageGridUnifier.markPublished(path)
                    persistAutoDetectionIfNeeded(trackId, fp)
                    BeatMapPayload.parse(NativeAudioBridge.exportVsBeatMapJson())?.takeIf { it.isTrusted && it.bpm in 30f..300f }?.let { m ->
                        bpm = m.bpm
                        NativeAudioBridge.setManualBpm(m.bpm)
                        updateSongTempoInWorkspace(activeSong?.id, m.bpm)
                    }
                }
            }
        }
        val autoMap = BeatMapPayload.parse(unified) ?: auto?.takeIf { !recalc && !StageGridHeal.isCorrupted(it) }
        if (autoMap != null && autoMap.isTrusted && autoMap.bpm in 30f..300f) {
            bpm = autoMap.bpm
            if (NativeAudioBridge.isLoaded) NativeAudioBridge.setManualBpm(autoMap.bpm)
            updateSongTempoInWorkspace(activeSong?.id, autoMap.bpm)
        }
        statusToastBanner = if (recalc) "Recalculando a grade (análise nova + Beat This! + ADTOF)…"
            else "Revisão manual descartada: usando a detecção automática original."
    }

    LaunchedEffect(activeBand?.id) {
        val band = activeBand ?: return@LaunchedEffect
        // Trocar de banda volta o clique para semínima (1x)
        clickSubdivision = NativeAudioBridge.SUBDIV_QUARTER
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
            NativeAudioBridge.setManualSubdivision(clickSubdivision)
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
    var usbLostWhileRecording by remember { mutableStateOf(false) } // v7.1.9 (A1)
    val recordNote = remember { arrayOfNulls<String>(1) } // v7.1.9: nota da gravação (M2 partes / M7 cabeçalho)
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

                    val newTracks = res.tracks.filter { track ->
                        val normTitle = StageStudioExtensions.normalizeTitleForMatch(track.title)
                        val alreadyExists = track.trackUrl in existingUrls ||
                            (normTitle.length >= 3 && normTitle in existingNormTitles)
                        !alreadyExists
                    }
                    // Setlist zerado: importação entra com bpm = null, compasso "" e tom "" (sem defaults da banda).
                    val toAdd = StageStudioExtensions.createSetlistSongsFromSpotify(newTracks)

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
        // v7.1.9 (A2): WAV que ficou aberto numa queda do app (cabeçalho com tamanho 0) é reparado na abertura
        scope.launch {
            val repaired = withContext(Dispatchers.IO) { StageStudioExtensions.repairOrphanRecordings(context) }
            if (repaired > 0) {
                recordingsList = StageStudioExtensions.listRecordings(context)
                statusToastBanner = "$repaired gravação(ões) interrompida(s) por queda do app foram reparadas e salvas."
            }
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
            NativeAudioBridge.setManualSubdivision(clickSubdivision)
            NativeAudioBridge.setMasterVolume(masterVolume)
            NativeAudioBridge.setInputGainDb(inputGainDb)
            // Etapa 4: compensação de latência USB também vale para a aba Gravar (sem abrir a aba Vídeo)
            NativeAudioBridge.setRecordingLatencyTrimMs(StageVideoPrefs.loadRecLatencyTrimMs(context).toFloat())
            StageRecPrefs.applyToEngine(context) // v7.1: Áudio Puro/Mixado da gravação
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
                updateNeedsBrowser = false
                updateStatusMessage = "Nova versão disponível: v${res.release.versionName}"
            }
            is UpdateCheckResult.UpToDate -> {
                updateNeedsBrowser = false
                updateStatusMessage = "App atualizado (v${res.currentVersion} • Release ${res.latestTag})"
            }
            is UpdateCheckResult.NoApiAccess -> {
                // Abertura do app: sem popup; o aviso fica no card de versão do Perfil
                updateNeedsBrowser = true
                updateStatusMessage = res.message
            }
            is UpdateCheckResult.NoReleases -> {
                updateNeedsBrowser = false
                updateStatusMessage = "Nenhuma Release publicada no GitHub ainda"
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
        // v7.1.9 (A7): um "removido" seguido de "adicionado" dentro da espera não se perde
        var removedPending = false

        val callback = object : AudioDeviceCallback() {
            private fun scheduleRefresh(wasRemovedNow: Boolean) {
                pendingRunnable?.let { handler.removeCallbacks(it) }
                if (wasRemovedNow) removedPending = true
                val r = Runnable {
                    val wasRemoved = removedPending
                    removedPending = false
                    val prevUsb = hwStatus.isUsbConnected
                    val prevOutLabel = hwStatus.outputLabel
                    val nextStatus = StageStudioExtensions.inspectHardware(context)
                    hwStatus = nextStatus

                    val usbDisconnected = wasRemoved && prevUsb && !nextStatus.isUsbConnected
                    val wiredDisconnected = wasRemoved &&
                        prevOutLabel != nextStatus.outputLabel &&
                        nextStatus.outputLabel.contains("Alto-falante", ignoreCase = true)

                    // v7.1.9 (A1): interface USB caiu gravando a entrada — para e salva o WAV (nada de seguir pelo
                    // microfone do aparelho sem aviso). Tratado no LaunchedEffect logo após stopAndSaveRecordingNow().
                    if (usbDisconnected && isRecording && recIncludeInput) usbLostWhileRecording = true
                    if (usbDisconnected && isVideoRecordingActive)
                        statusToastBanner = "ATENÇÃO: interface USB desconectada durante o vídeo — o áudio agora vem do microfone do aparelho."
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
                        // v7.1.9 (A7): reabrir streams leva 100–300 ms — fora da thread da tela (o motor tem trava própria)
                        scope.launch {
                            val ok = withContext(Dispatchers.Default) {
                                runCatching {
                                    NativeAudioBridge.restartOnDeviceChange()
                                    NativeAudioBridge.isOutputStreamActive() to NativeAudioBridge.isInputStreamActive()
                                }
                            }
                            ok.onSuccess { (outOn, inOn) ->
                                isOutStreamActive = outOn
                                isInStreamActive = inOn
                            }.onFailure {
                                statusToastBanner = "Aviso: falha ao reiniciar stream de áudio"
                            }
                        }
                    }
                }
                pendingRunnable = r
                handler.postDelayed(r, 350L)
            }

            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                scheduleRefresh(wasRemovedNow = false)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                // v7.1.9 (A1): sem esperar os 350 ms — cada décimo de segundo seria microfone do aparelho no WAV
                val usbGone = removedDevices.orEmpty().any {
                    it.isSource && (it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY)
                }
                if (usbGone && isRecording && recIncludeInput) usbLostWhileRecording = true
                scheduleRefresh(wasRemovedNow = true)
            }
        }

        am?.registerAudioDeviceCallback(callback, handler)
        onDispose {
            pendingRunnable?.let { handler.removeCallbacks(it) }
            am?.unregisterAudioDeviceCallback(callback)
        }
    }

    /**
     * Etapa 4: Sincronia fina no Play.
     * Garante que BPM e fórmula de compasso estejam travados antes do disparo,
     * posiciona o VS exatamente no Ponto Zero (downbeat da Etapa 3) se estiver no início,
     * e alinha o Count-In ou o arranque simultâneo VS + Click no Tempo 1.
     */
    fun zeroPointSeekFailureMessage(result: VsZeroPointSeekResult): String = when (result) {
        VsZeroPointSeekResult.SUCCESS -> ""
        VsZeroPointSeekResult.ENGINE_UNAVAILABLE -> "motor de áudio indisponível"
        VsZeroPointSeekResult.NO_TRACK -> "nenhum VS carregado no motor"
        VsZeroPointSeekResult.MAP_PENDING -> "mapa de batidas do VS ainda em análise"
        VsZeroPointSeekResult.MAP_UNAVAILABLE -> "a análise do VS não gerou mapa de batidas"
        VsZeroPointSeekResult.OUT_OF_RANGE -> "primeiro tempo fora da duração do VS"
        VsZeroPointSeekResult.SEEK_FAILED -> "o motor não confirmou a nova posição"
    }

    /**
     * @param clickOverride quando informado (ex.: gravação com Click marcado/desmarcado), decide
     * explicitamente se o Click acompanha o VS, sem depender do Link VS + Click.
     */
    fun startVsWithOptionalCountIn(forceClickWithVs: Boolean = false, clickOverride: Boolean? = null) {
        if (!NativeAudioBridge.isLoaded) return

        if (!hasStageAudio) {
            NativeAudioBridge.setBpm(bpm)
            NativeAudioBridge.setTimeSignature(timeSigNum, timeSigDen)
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

        if (isVsStartPending) return
        countInJob?.cancel()
        val keepClickRunning = clickOverride ?: (syncLinkEnabled || forceClickWithVs)
        isVsStartPending = true
        countInJob = scope.launch {
            try {
                val map = if (keepClickRunning) {
                    // Aguarda a prontidão real do mapa fora da UI thread (IO), com timeout e cancelamento.
                    when (val awaited = StageStudioExtensions.awaitVsBeatMapReady(timeoutMs = 60_000L)) {
                        is VsBeatMapAwaitResult.Ready -> awaited.analysis
                        VsBeatMapAwaitResult.TimedOut -> {
                            statusToastBanner = "Metrônomo não iniciado: mapa de batidas do VS ainda não está pronto. Tente novamente."
                            return@launch
                        }
                        VsBeatMapAwaitResult.AnalysisFailed -> {
                            statusToastBanner = "Metrônomo não iniciado: a análise do VS não gerou mapa de batidas. Ajuste o BPM manualmente."
                            return@launch
                        }
                        VsBeatMapAwaitResult.NoTrack, VsBeatMapAwaitResult.EngineUnavailable -> {
                            statusToastBanner = "Metrônomo não iniciado: VS não está carregado no motor de áudio."
                            return@launch
                        }
                    }
                } else {
                    NativeAudioBridge.getVsBeatMapAnalysis()
                }
                val trustedMap = map?.takeIf { it.isConfidenceHigh || it.isUserVerified }

                if (trustedMap != null) {
                    // v7.6.3: durante a análise da grade o motor está no nativo (85); vale o BPM do mapa salvo
                    bpm = StageGridUnifier.bpmDuringAnalysis(trustedMap.bpm)
                    timeSigNum = trustedMap.timeSigNumerator
                    timeSigDen = trustedMap.timeSigDenominator
                } else if (keepClickRunning) {
                    if (map != null) {
                        statusToastBanner = "Aviso: confiança baixa no mapa do VS; confira a sincronia antes de gravar (Palco → Mapa)."
                    }
                }
                // Revisão de segurança (Etapa 3): mudança grande de BPM/compasso só gera aviso, nunca trava o Play.
                val safetyWarning = latestBeatMapReview?.safetyWarning
                if (keepClickRunning && trustedMap != null && safetyWarning != null) {
                    statusToastBanner = safetyWarning
                }
                NativeAudioBridge.setBpm(bpm)
                NativeAudioBridge.setTimeSignature(timeSigNum, timeSigDen)

                // v7.4: o VS SEMPRE toca desde 0 ms (a introdução nunca é cortada). O relógio do mapa já conta as
                // batidas antes do Tempo 1 (anacruse/intro), então o clique continua alinhado sem pular para o Tempo 1.
                // O Count-In só é usado quando não come áudio: se houver som antes de onde a contagem faria o VS
                // começar, toca-se desde 0 ms e o próprio clique da intro faz a contagem.
                val atStart = NativeAudioBridge.getVsPositionSec() <= 0.05f
                var useCountIn = countInEnabled
                if (useCountIn && atStart && trustedMap != null) {
                    val payload = BeatMapPayload.parse(runCatching { NativeAudioBridge.exportVsBeatMapJson() }.getOrDefault(""))
                    if (payload != null) {
                        val barSec = trustedMap.timeSigNumerator * (4.0 / trustedMap.timeSigDenominator) * 60.0 /
                            trustedMap.bpm.coerceIn(30f, 300f)
                        val beat0Sec = payload.gridAnchorSample / BeatMapPayload.SAMPLE_RATE_48K.toDouble()
                        val audibleSec = payload.firstAudibleSec.toDouble().coerceAtLeast(0.0)
                        if (beat0Sec - barSec - audibleSec > 0.3) {
                            useCountIn = false
                            statusToastBanner = "Introdução preservada: o VS toca desde 0:00 e o clique conta a intro até o Tempo 1."
                        }
                    }
                }

                if (useCountIn) {
                    NativeAudioBridge.startCountIn(
                        bars = 1,
                        startVsAfter = true,
                        keepClickAfter = keepClickRunning
                    )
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
            } finally {
                isVsStartPending = false
            }
        }
    }

    fun startClickAndVsForRecording(wantVs: Boolean = true, wantClick: Boolean = true) {
        if (!NativeAudioBridge.isLoaded) return
        if (isVsPlaying || isMetronomePlaying) return
        if (wantVs && hasStageAudio) {
            // Repassa exatamente a escolha de Click da gravação (marcado/desmarcado).
            startVsWithOptionalCountIn(forceClickWithVs = wantClick, clickOverride = wantClick)
        } else if (wantClick) {
            NativeAudioBridge.setBpm(bpm)
            NativeAudioBridge.setTimeSignature(timeSigNum, timeSigDen)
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
        if (!NativeAudioBridge.isLoaded) return
        if (isVsStartPending) {
            countInJob?.cancel()
            countInJob = null
            isVsStartPending = false
            NativeAudioBridge.setVsPlaying(false)
            NativeAudioBridge.setMetronomePlaying(false)
            return
        }
        val next = !isMetronomePlaying
        countInJob?.cancel()
        countInRemaining = 0
        if (next) {
            if (syncLinkEnabled && hasStageAudio) {
                startVsWithOptionalCountIn()
            } else {
                NativeAudioBridge.setBpm(bpm)
                NativeAudioBridge.setTimeSignature(timeSigNum, timeSigDen)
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
        if (!NativeAudioBridge.isLoaded) return
        if (isVsStartPending) {
            countInJob?.cancel()
            countInJob = null
            isVsStartPending = false
            NativeAudioBridge.setVsPlaying(false)
            NativeAudioBridge.setMetronomePlaying(false)
            return
        }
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

    fun stopAndSaveRecordingNow(savedMessage: String = "Gravação salva! VS e Click parados.") {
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
            statusToastBanner = recordNote[0]?.let { "$savedMessage $it" } ?: savedMessage
            recordNote[0] = null
        }
    }

    // v7.1.9 (A1): interface USB caiu no meio da gravação → para e salva o que foi gravado pela interface
    LaunchedEffect(usbLostWhileRecording) {
        if (usbLostWhileRecording) {
            usbLostWhileRecording = false
            stopAndSaveRecordingNow("ATENÇÃO: interface USB desconectada — gravação PARADA e SALVA até o ponto da queda.")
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
        // Etapa 3: seek vindo do sistema nunca interfere na gravação nem no Count-In / arranque pendente.
        val transportBusy = isRecording || countInRemaining > 0 || isVsStartPending
        if (hasStageAudio && NativeAudioBridge.isLoaded && !transportBusy) {
            val targetSec = (posMs / 1000f).coerceIn(0f, maxOf(0f, vsDurSec))
            vsPosSec = targetSec
            NativeAudioBridge.seekVs(targetSec)
        }
    }
    val latestExitApp by rememberUpdatedState(onExitApp)
    val latestStopClickAndVs by rememberUpdatedState { stopClickAndVsOnly() }
    val latestStartClickAndVs by rememberUpdatedState { wantVsVideo: Boolean, wantClickVideo: Boolean ->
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
        isRecPlaybackPlaying,
        vsRate,
        countInRemaining > 0,
        // Posição: ressincroniza a cada 15 s tocando (o sistema extrapola) e a cada 0,25 s parado (seek).
        if (isVsPlaying || isMetronomePlaying) (vsPosSec / 15f).toInt() else (vsPosSec * 4f).toInt()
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
                    durationMs = (vsDurSec * 1000f).toLong(),
                    playbackSpeed = if (isVsPlaying) vsRate else 1.0f,
                    isCountingIn = countInRemaining > 0
                )
            )
        } else {
            StageAudioService.shutdownService(context)
        }
    }

    LaunchedEffect(activeSong?.id, activeSong?.vsTrackId, activeSong?.linkedRecordingFileName, activeVsTrack?.id) {
        countInJob?.cancel()
        countInRemaining = 0

        // VS do Palco (override) ou o vinculado manualmente à música; o override nunca é salvo na música.
        val storedVsTrack = activeVsTrack
        // Metadados da música só valem para o próprio VS vinculado (ou para música sem VS no Palco).
        val songMeta = activeSong?.takeIf { !isStageVsOverride }
        // Etapa 3: fingerprint do PCM em cache (fora da UI thread). A revisão manual só é restaurada
        // no motor se pertencer a ESTE áudio; senão vale a detecção automática.
        val vsFingerprint = if (storedVsTrack != null) {
            withContext(Dispatchers.IO) { VsTrackFingerprint.compute(storedVsTrack.filePath) }.orEmpty()
        } else {
            ""
        }
        activeVsFingerprint = vsFingerprint
        activeVsFingerprintTrackId = storedVsTrack?.id
        val vsTrack = storedVsTrack?.let { t ->
            t.copy(beatMapPayload = t.resolveEffectiveBeatMapPayload(vsFingerprint.ifBlank { t.audioFingerprint }))
        }
        val loaded = if (vsTrack != null) {
            StageStudioExtensions.loadCachedVsToEngine(vsTrack)
        } else {
            val recName = songMeta?.linkedRecordingFileName
            val recFile = if (!recName.isNullOrBlank()) {
                recordingsList.firstOrNull { it.name == recName && it.exists() }
            } else null
            if (recFile != null) {
                StageStudioExtensions.loadRecordingFileToEngine(context, recFile)
            } else {
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.unloadVsTrack()
                }
                false
            }
        }

        val threePass = if (loaded && NativeAudioBridge.isLoaded) {
            StageStudioExtensions.awaitVsBeatMapAnalysis()
        } else {
            null
        }
        val trustedThreePass = threePass?.takeIf { it.isConfidenceHigh || it.isUserVerified }
        if (storedVsTrack != null && loaded && threePass != null) {
            // Guarda a detecção automática (com candidatos, mesmo de baixa confiança) sem tocar na revisão manual.
            persistAutoDetectionIfNeeded(storedVsTrack.id, vsFingerprint)
        }
        val savedTrackTempoTrusted = vsTrack?.let { track ->
            if (track.beatMapPayload.isBlank()) false else runCatching {
                val savedMap = JSONObject(track.beatMapPayload)
                savedMap.optBoolean("isUserVerified", false) || savedMap.optBoolean("rhythmicConfidenceHigh", false)
            }.getOrDefault(false)
        } == true
        val savedTrackBpm = vsTrack?.detectedBpm?.takeIf {
            savedTrackTempoTrusted && it in 30f..300f
        }

        // v7.6.2: o .beatmap confiável do VS vence o BPM antigo salvo na música (StageTempoResolve); compasso manual
        // da música continua valendo. Metadado vazio (null / "") pula para a próxima fonte.
        val songManualNum = songMeta?.manualTimeSigNum
        val songManualDen = songMeta?.manualTimeSigDen
        val resolvedBpm = StageTempoResolve.resolve(songMeta?.manualBpm, trustedThreePass?.bpm, savedTrackBpm, activeBand?.defaultBpm)

        val resolvedNum = songManualNum
            ?: trustedThreePass?.timeSigNumerator?.takeIf { it in 1..16 }
            ?: vsTrack?.detectedTimeSigNum?.takeIf { savedTrackTempoTrusted && it in 1..16 }
            ?: activeBand?.defaultTimeSigNum
            ?: 4

        val resolvedDen = songManualDen
            ?: trustedThreePass?.timeSigDenominator?.takeIf { it == 4 || it == 8 }
            ?: vsTrack?.detectedTimeSigDen?.takeIf { savedTrackTempoTrusted && (it == 4 || it == 8) }
            ?: activeBand?.defaultTimeSigDen
            ?: 4

        // Carregar/importar/trocar VS: clique sempre em semínima (1x). A subdivisão detectada no mapa
        // (colcheia/semicolcheia do dedilhado) é só informativa e nunca é aplicada automaticamente.
        val resolvedSub = NativeAudioBridge.SUBDIV_QUARTER

        bpm = resolvedBpm
        timeSigNum = resolvedNum
        timeSigDen = resolvedDen
        clickSubdivision = resolvedSub

        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.setBpm(resolvedBpm)
            NativeAudioBridge.setTimeSignature(resolvedNum, resolvedDen)
            NativeAudioBridge.setManualSubdivision(resolvedSub)
            // v7.4: o VS carregado fica em 0 ms (antes ia para o Tempo 1 e a introdução era pulada no Play)
            if (loaded) NativeAudioBridge.seekVs(0f)
        }

        isVsPlaying = false
        vsPosSec = if (loaded && NativeAudioBridge.isLoaded) NativeAudioBridge.getVsPositionSec() else 0f
        vsDurSec = if (loaded && NativeAudioBridge.isLoaded) NativeAudioBridge.getVsDurationSec() else 0f
        loopEnabled = false
        loopStartSec = vsPosSec
        loopEndSec = if (vsDurSec > vsPosSec + 1f) vsDurSec else (vsPosSec + 15f)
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
                // v7.5: com VS tocando o Auto-Sync segue o MAPA (microfone fora); sem VS ouve a entrada ao vivo
                AutoSyncSourceGuard.tick(nativeAutoSync, NativeAudioBridge.isVsPlaying())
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

    // v7.1.9 (A4): uma importação de VS por vez — o motor tem UMA análise de .beatmap; duas importações juntas
    // poderiam ler o mapa uma da outra
    var vsImportBusy by remember { mutableStateOf(false) }
    val importVsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && activeBand != null && vsImportBusy) {
            statusToastBanner = "Aguarde: outro VS ainda está sendo convertido e analisado."
        } else if (uri != null && activeBand != null) {
            vsImportBusy = true
            statusToastBanner = "Convertendo e analisando áudio em 3 passadas..."
            scope.launch {
              try {
                when (val result = StageStudioExtensions.importAndConvertVs(context, uri)) {
                    is VsImportResult.Error -> {
                        statusToastBanner = result.message
                    }
                    is VsImportResult.Success -> {
                        // Etapa 3: vincula o mapa ao fingerprint e guarda a detecção automática completa
                        // (inclusive de baixa confiança, para que os candidatos fiquem disponíveis na revisão).
                        val importedFp = withContext(Dispatchers.IO) {
                            VsTrackFingerprint.compute(result.track.filePath)
                        }.orEmpty()
                        val engineAutoJson = NativeAudioBridge.exportVsBeatMapJson()
                        val engineAuto = BeatMapPayload.parse(engineAutoJson)
                        val importedFrames = VsTrackFingerprint.framesOf(importedFp) ?: -1L
                        val imported = if (engineAuto != null && !engineAuto.isManual && engineAuto.matchesTrackFrames(importedFrames)) {
                            result.track.withAutoBeatMap(engineAutoJson, importedFp)
                        } else {
                            val legacy = result.track.beatMapPayload
                            val withAuto = if (BeatMapPayload.parse(legacy) != null) {
                                result.track.withAutoBeatMap(legacy, importedFp)
                            } else {
                                result.track
                            }
                            withAuto.copy(audioFingerprint = importedFp)
                        }
                        val updatedBands = workspace.bands.map { b ->
                            if (b.id == activeBand.id) b.copy(vsLibrary = b.vsLibrary + imported) else b
                        }
                        updateWorkspace(workspace.copy(bands = updatedBands))
                        if (editingSong != null) {
                            // "+ Novo Áudio" foi tocado dentro do painel "Vincular VS" do modal: só pré-seleciona
                            // o VS no modal (vale ao tocar em Salvar). BPM/compasso/tom da música não são tocados;
                            // o tempo passa a ser exibido a partir do .beatmap vinculado.
                            editingSong = editingSong?.copy(vsTrackId = imported.id)
                        }
                        val bpmLabel = if (imported.detectedBpm in 30f..300f) {
                            String.format(Locale.US, "%.1f BPM (%d/%d)", imported.detectedBpm, imported.detectedTimeSigNum, imported.detectedTimeSigDen)
                        } else {
                            "pronto"
                        }
                        statusToastBanner = "VS importado: ${imported.title} • $bpmLabel"
                    }
                }
              } finally {
                vsImportBusy = false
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
                    // v7.1: o modo de gravação (Puro/Mixado) vai junto; o Setup já está dentro do perfil
                    val json = JSONObject(workspace.toJsonString()).put("recCapture", StageRecPrefs.load(context).toJson())
                    out.write(json.toString(2).toByteArray(Charsets.UTF_8))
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
                runCatching { JSONObject(raw ?: "").optJSONObject("recCapture") }.getOrNull()
                    ?.let { StageRecPrefs.save(context, StageRecPrefs.Settings.fromJson(it)) }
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

    val studioFocus = currentTab == STUDIO_TAB_INDEX && workspace.bands.isNotEmpty() && !studioBarsExpanded
    Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) {
        // v7.3: último toque (Modo OLED automático após 15 s sem toque) — só observa, não consome
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            OledMode.touched(android.os.SystemClock.uptimeMillis())
        }
    }) {
      // v7.3: a barra lateral ocupa a altura INTEIRA da tela (ao lado do cabeçalho) — antes ficava abaixo das barras
      // globais e, no S25 deitado, Palco e Mixer saíam cortados no topo
      Row(Modifier.fillMaxSize()) {
        if (stageWindow.useNavRail) StageNavRail(currentTab, STAGE_TAB_LABELS) { currentTab = it }
        Scaffold(
            modifier = Modifier.weight(1f).then(
                if (stageWindow.useNavRail) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                else Modifier
            ),
            containerColor = BgDark,
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark)
                        .statusBarsPadding()
                ) {
                    // v7.3: Estúdio em modo foco — as 3 barras globais viram uma linha fina (botão para abrir as completas)
                    if (studioFocus) {
                        StageFocusBar(
                            bandName = activeBand?.name?.ifBlank { "Criar Banda" } ?: "Criar Banda",
                            bandTag = (activeBand?.name ?: "SR").trim().split(" ").filter { it.isNotBlank() }.take(2)
                                .joinToString("") { it.take(1).uppercase() }.ifBlank { "SR" },
                            inputEnabled = inputEnabled,
                            isInStreamActive = isInStreamActive,
                            outputEnabled = outputEnabled,
                            isOutStreamActive = isOutStreamActive,
                            onOpenBands = { showBandsDialog = true },
                            onToggleInput = {
                                if (inputEnabled) {
                                    inputEnabled = false
                                    if (NativeAudioBridge.isLoaded) {
                                        NativeAudioBridge.setInputEnabled(false)
                                        isInStreamActive = NativeAudioBridge.isInputStreamActive()
                                    }
                                } else {
                                    requestEnableInputSafe()
                                }
                            },
                            onToggleOutput = {
                                val next = !outputEnabled
                                outputEnabled = next
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setOutputEnabled(next)
                                    isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                                }
                            },
                            onOpenProfile = { showProfileDialog = true },
                            onExpand = { studioBarsExpanded = true }
                        )
                    } else
                    // v7.2.3: cabeçalho compacto quando falta ALTURA (celular deitado); tablet deitado usa o completo
                    if (StageLayout.compactHeader(stageWindow)) {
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
                            onOpenSkins = { showSkinDialog = true },
                            onOpenHardware = { showHardwareDialog = true },
                            onToggleKeepScreenOn = {
                                keepScreenOn = !keepScreenOn
                                statusToastBanner = if (keepScreenOn) "Tela sempre acesa ativada" else "Bloqueio de tela automático"
                            },
                            onToggleInput = {
                                if (inputEnabled) {
                                    inputEnabled = false
                                    if (NativeAudioBridge.isLoaded) {
                                        NativeAudioBridge.setInputEnabled(false)
                                        isInStreamActive = NativeAudioBridge.isInputStreamActive()
                                    }
                                } else {
                                    requestEnableInputSafe()
                                }
                            },
                            onToggleOutput = {
                                val next = !outputEnabled
                                outputEnabled = next
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setOutputEnabled(next)
                                    isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                                }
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

                                SkinPaletteButton(onClick = { showSkinDialog = true })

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
                                        } else if (initials.isBlank()) {
                                            // v7.3: sem nome no perfil o botão mostrava "+" (parecia "adicionar");
                                            // agora é o ícone de pessoa, como "Perfil" no cabeçalho deitado
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = "Perfil",
                                                tint = AccentCyan,
                                                modifier = Modifier.size(20.dp)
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
                                    if (NativeAudioBridge.isLoaded) {
                                        NativeAudioBridge.setInputEnabled(false)
                                        isInStreamActive = NativeAudioBridge.isInputStreamActive()
                                    }
                                } else {
                                    requestEnableInputSafe()
                                }
                            },
                            onToggleOutput = {
                                val next = !outputEnabled
                                outputEnabled = next
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setOutputEnabled(next)
                                    isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                                }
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

                    // v6.4: faixa fina dedicada do monitor de hardware (não cobre o cabeçalho). v7.3: no modo foco o HUD
                    // vai dentro da linha fina
                    if (!studioFocus) HardwareHudStrip()
                    if (currentTab == STUDIO_TAB_INDEX && studioBarsExpanded) StageFocusCollapse { studioBarsExpanded = false }

                    HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
                }
            },
            bottomBar = {
                // v7.1 (Frente 5, D4): barra inferior só no celular em pé; paisagem e telas largas usam a barra lateral
                if (!stageWindow.useNavRail) StageBottomNavBar(
                    selectedIndex = currentTab,
                    compact = false,
                    onSelectTab = { currentTab = it }
                )
            }
        ) { innerPadding ->
          // v7.2.3: margens seguras (recorte da câmera e barras do sistema nas laterais) sem somar duas vezes
          Row(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)
              .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(stageBackgroundBrush())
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
                                if (NativeAudioBridge.isLoaded) {
                                    if (next) {
                                        NativeAudioBridge.resetBeatDetector()
                                    }
                                    NativeAudioBridge.setAutoSyncBpmEnabled(next)
                                }
                                autoSyncBpmEnabled = next
                                statusToastBanner = AutoSyncSourcePolicy.toggleMessage(
                                    next, NativeAudioBridge.isVsPlaying(), NativeAudioBridge.isInputStreamActive()
                                )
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
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setAccentFirstBeat(next)
                                }
                                updateActiveBandSettings { it.copy(accentFirstBeat = next) }
                            },
                            onManualTempoLock = {
                                // 1º toque do TAP: trava o BPM atual e desliga o Auto-Sync na hora,
                                // mesmo antes de existir intervalo suficiente para calcular um novo BPM.
                                if (autoSyncBpmEnabled || NativeAudioBridge.isAutoSyncBpmEnabled()) {
                                    autoSyncBpmEnabled = false
                                    if (NativeAudioBridge.isLoaded) {
                                        NativeAudioBridge.setAutoSyncBpmEnabled(false)
                                        NativeAudioBridge.setManualBpm(bpm.coerceIn(30f, 300f))
                                    }
                                    statusToastBanner = "Auto-Sync desligado: BPM travado manualmente (TAP)"
                                }
                            },
                            onChangeBpm = { newBpm ->
                                // -1, +1, TAP (e demais ajustes manuais) travam o BPM: o Auto-Sync
                                // é desligado imediatamente, antes de aplicar o novo tempo no motor.
                                val decision = ManualTempoRule.decide(newBpm, autoSyncBpmEnabled)
                                val clamped = decision.bpm
                                val wasAutoSync = decision.announce
                                autoSyncBpmEnabled = decision.autoSync
                                bpm = clamped
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setAutoSyncBpmEnabled(decision.autoSync)
                                    NativeAudioBridge.setManualBpm(clamped)
                                }
                                if (wasAutoSync) {
                                    statusToastBanner = "Auto-Sync desligado: BPM travado manualmente em ${"%.1f".format(clamped)}"
                                }
                                if (activeBand != null) {
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(
                                                defaultBpm = clamped,
                                                // Ajuste manual (-1/+1/TAP) grava na música só quando o Palco está no
                                                // contexto dela; VS escolhido só no Palco não contamina o Setlist.
                                                songs = if (activeSong != null && !isStageVsOverride) {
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
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setTimeSignature(n, d)
                                }
                                if (activeBand != null) {
                                    val updatedBands = workspace.bands.map { b ->
                                        if (b.id == activeBand.id) {
                                            b.copy(
                                                defaultTimeSigNum = n,
                                                defaultTimeSigDen = d,
                                                songs = if (activeSong != null && !isStageVsOverride) {
                                                    b.songs.map { s ->
                                                        if (s.id == activeSong.id) {
                                                            s.copy(timeSignature = SetlistSong.normalizeTimeSignature("$n/$d"))
                                                        } else s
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
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setClickVolume(it)
                                }
                                updateActiveBandSettings(debounce = true) { b -> b.copy(clickVolume = it) }
                            },
                            onChangeClickRouting = {
                                clickRouting = it
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setClickRouting(it)
                                }
                                updateActiveBandSettings { b -> b.copy(clickRouting = it) }
                            },
                            onToggleVsPlay = { handleToggleVsPlay() },
                            onSeekVs = { sec ->
                                vsPosSec = sec
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.seekVs(sec)
                                }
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
                                    if (NativeAudioBridge.isLoaded) {
                                        NativeAudioBridge.setVsLoop(true, loopStartSec, loopEndSec)
                                    }
                                } else {
                                    loopEnabled = false
                                    if (NativeAudioBridge.isLoaded) {
                                        NativeAudioBridge.setVsLoop(false, 0f, 0f)
                                    }
                                }
                            },
                            onChangeVsRouting = {
                                vsRouting = it
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setVsRouting(it)
                                }
                                updateActiveBandSettings { b -> b.copy(vsRouting = it) }
                            },
                            onChangeVsRate = {
                                vsRate = it
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setVsPlaybackRate(it)
                                }
                            },
                            onChangeVsVolume = {
                                vsVolume = it
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setVsVolume(it)
                                }
                                updateActiveBandSettings(debounce = true) { b -> b.copy(vsVolume = it) }
                            },
                            onImportVs = { if (vsImportBusy) statusToastBanner = "Aguarde: um VS ainda está sendo importado." else importVsLauncher.launch(arrayOf("audio/*")) },
                            onSelectVsFromLibrary = { chosenVs ->
                                if (activeBand != null) {
                                    // Bloqueio de auto-vínculo: o VS clicado no Palco só é carregado/tocado no motor.
                                    // Nenhuma música do Setlist é alterada ou criada; o vínculo é feito apenas pelo
                                    // botão "Vincular VS" no modal de edição da música.
                                    stageVsOverride = activeSong?.id to chosenVs.id
                                    statusToastBanner = if (activeSong != null && activeSong.vsTrackId != chosenVs.id) {
                                        "VS no Palco: ${chosenVs.title} (não vinculado a \"${activeSong.title}\")"
                                    } else {
                                        "VS carregado no Palco: ${chosenVs.title}"
                                    }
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
                            onDeleteVsTrack = { track -> pendingConfirm = StageConfirm(
                                "Excluir o VS \"${track.title}\"?",
                                "O arquivo do VS sai do aparelho e as músicas vinculadas a ele ficam sem VS. Não dá para desfazer."
                            ) {
                                if (activeBand != null) {
                                    StageStudioExtensions.deleteVsCacheFile(track)
                                    if (stageVsOverride?.second == track.id) stageVsOverride = null
                                    if (activeVsTrack?.id == track.id && NativeAudioBridge.isLoaded) {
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
                            } },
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
                            onGoToSetlist = { currentTab = 2 },
                            clickSubdivision = clickSubdivision,
                            autoSyncBandMode = autoSyncBandMode,
                            onChangeClickSubdivision = { sub ->
                                val safeSub = sub.coerceIn(1, 4)
                                clickSubdivision = safeSub
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setManualSubdivision(safeSub)
                                }
                            },
                            onChangeAutoSyncBandMode = { mode ->
                                val safeMode = mode.coerceIn(0, 3)
                                autoSyncBandMode = safeMode
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setAutoSyncBandMode(safeMode)
                                }
                            },
                            beatMapReview = beatMapReviewState,
                            onMapEdit = { edit -> applyMapEdit(edit) },
                            onSaveBeatMapDownbeat = { sample -> saveBeatMapDownbeat(sample) },
                            onResetBeatMapToAuto = { resetBeatMapToAuto() }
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
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setMasterVolume(it)
                                persistMixerState(mVol = it)
                            },
                            onChangeVsVolume = {
                                vsVolume = it
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setVsVolume(it)
                                updateActiveBandSettings(debounce = true) { b -> b.copy(vsVolume = it) }
                            },
                            onChangeVsRouting = {
                                vsRouting = it
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setVsRouting(it)
                                updateActiveBandSettings { b -> b.copy(vsRouting = it) }
                            },
                            onChangeClickVolume = {
                                clickVolume = it
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setClickVolume(it)
                                updateActiveBandSettings(debounce = true) { b -> b.copy(clickVolume = it) }
                            },
                            onChangeClickRouting = {
                                clickRouting = it
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setClickRouting(it)
                                updateActiveBandSettings { b -> b.copy(clickRouting = it) }
                            },
                            onSelectPreset = { presetName ->
                                activePreset = presetName
                                when (presetName) {
                                    MixerPresetNames.DIRECT -> {
                                        inputGainDb = 0f; eqLowDb = 0f; eqMidDb = 0f; eqHighDb = 0f
                                        hpfEnabled = false; gateEnabled = false; compEnabled = false; limiterEnabled = true
                                    }
                                    "Show In-Ear" -> {
                                        inputGainDb = 0f; eqLowDb = -1.5f; eqMidDb = 1.5f; eqHighDb = 1.0f
                                        hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                    }
                                    MixerPresetNames.PHONE_MIC -> {
                                        inputGainDb = 3f; eqLowDb = -3.0f; eqMidDb = 1.0f; eqHighDb = 2.0f
                                        hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                    }
                                    "Bateria Kit" -> {
                                        inputGainDb = -2f; eqLowDb = 2.5f; eqMidDb = -2.0f; eqHighDb = 3.0f
                                        hpfEnabled = true; gateEnabled = true; compEnabled = true; limiterEnabled = true
                                    }
                                }
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setInputGainDb(inputGainDb)
                                    NativeAudioBridge.setEqBandsDb(eqLowDb, eqMidDb, eqHighDb)
                                    NativeAudioBridge.setDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled)
                                }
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
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setInputGainDb(it)
                                persistMixerState(gain = it)
                            },
                            onChangeEq = { l, m, h ->
                                eqLowDb = l; eqMidDb = m; eqHighDb = h
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setEqBandsDb(l, m, h)
                                persistMixerState(low = l, mid = m, high = h)
                            },
                            onChangeDynamics = { hpf, gate, comp, lim ->
                                hpfEnabled = hpf; gateEnabled = gate; compEnabled = comp; limiterEnabled = lim
                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.setDynamics(hpf, gate, comp, lim)
                                persistMixerState(hpf = hpf, gate = gate, comp = comp, lim = lim)
                            }
                        )

                        2 -> SetlistTab(
                            band = activeBand,
                            activeSongId = activeSong?.id,
                            recordingsList = recordingsList,
                            onSelectSong = { song ->
                                // Escolher a música no Setlist volta o Palco para o VS vinculado a ela (se houver).
                                stageVsOverride = null
                                updateWorkspace(workspace.copy(activeSongId = song.id))
                                currentTab = 0
                            },
                            onQuickLoadVs = { song ->
                                stageVsOverride = null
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
                                // Música nova nasce zerada: "-- BPM", sem compasso e sem tom até o músico preencher.
                                editingSong = SetlistSong(
                                    title = "",
                                    artist = "",
                                    bpm = null,
                                    timeSignature = "",
                                    musicalKey = ""
                                )
                            },
                            onOpenOnlineSearch = { showOnlineSongDialog = true },
                            onEditSong = { song ->
                                isCreatingNewSong = false
                                editingSong = song
                            },
                            onImportVs = { if (vsImportBusy) statusToastBanner = "Aguarde: um VS ainda está sendo importado." else importVsLauncher.launch(arrayOf("audio/*")) }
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
                                            try {
                                                val rec = StageStudioExtensions.recordAudioLoop(
                                                    context = context,
                                                    stereo = recStereo,
                                                    sampleRate = safeRate,
                                                    onElapsedSec = { sec -> recElapsedSec = sec }
                                                )
                                                // M7: cabeçalho não fechou agora → avisa; o reparo da próxima abertura (A2) resolve
                                                recordNote[0] = when {
                                                    rec.headerRepairPending.isNotEmpty() ->
                                                        "ATENÇÃO: o cabeçalho do WAV não pôde ser fechado agora; ele será reparado " +
                                                            "automaticamente na próxima abertura do app."
                                                    // M2: ensaio/show longo dividido em partes de até 2 GB, sem cortar a gravação
                                                    rec.files.size > 1 -> "Arquivo dividido em ${rec.files.size} partes de até 2 GB."
                                                    else -> null
                                                }
                                            } catch (e: kotlinx.coroutines.CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                // Auditoria Geral: disco cheio / erro de E/S no WAV nao derruba o app
                                                // nem deixa o motor gravando no vazio (o cabecalho ja foi fechado).
                                                android.util.Log.e("StageReaper", "Falha ao gravar WAV", e)
                                                if (NativeAudioBridge.isLoaded) NativeAudioBridge.stopRecording()
                                                isRecording = false
                                                statusToastBanner = "Gravação interrompida: falha ao salvar o WAV (armazenamento cheio?)"
                                            }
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
                                                val updatedBands = workspace.bands.map { b ->
                                                    if (b.id == activeBand.id) {
                                                        b.copy(vsLibrary = b.vsLibrary + imported)
                                                    } else b
                                                }
                                                updateWorkspace(workspace.copy(bands = updatedBands))
                                                statusToastBanner = "Gravação adicionada ao VS: ${imported.title}"
                                            }
                                        }
                                    }
                                }
                            },
                            onOpenLinkedSongOnStage = { songId ->
                                stageVsOverride = null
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
                            onStartClickAndVs = { wantVsVideo, wantClickVideo ->
                                latestStartClickAndVs(wantVsVideo, wantClickVideo)
                            },
                            onStopClickAndVs = { latestStopClickAndVs() },
                            onStatusMessage = { statusToastBanner = it },
                            onVideoRecordingStateChanged = { recording ->
                                isVideoRecordingActive = recording
                            }
                        )
                        6 -> StudioTab(
                            activeSong = activeSong,
                            activeVsTrack = activeVsTrack,
                            hasStageAudio = hasStageAudio,
                            isVsPlaying = isVsPlaying,
                            vsPosSec = vsPosSec,
                            vsDurSec = vsDurSec,
                            onToggleVsPlay = { handleToggleVsPlay() },
                            onGoToSetlist = { currentTab = 2 },
                            onStatusMessage = { statusToastBanner = it },
                            onApplyStemBeatMap = { build ->
                                // v7.1 (6a): mesmo caminho da revisão manual — o motor confere a faixa antes de salvar
                                val applied = applyManualBeatMapEdit("Os stems não deram um mapa utilizável — nada foi alterado.") { _, _, frames ->
                                    build(frames)
                                }
                                if (applied != null) String.format(java.util.Locale.US,
                                    "Mapa recalibrado pelos stems: %.1f BPM, Tempo 1 em %.2f s (salvo como edição manual).",
                                    applied.bpm, applied.downbeatSample / BeatMapPayload.SAMPLE_RATE_48K.toDouble())
                                else statusToastBanner ?: "Nada foi alterado."
                            },
                            onLeaveStudio = {
                                // Palco intacto: sem synth/stretch/VS silencioso; velocidade e loop do Palco de volta
                                StudioNativeBridge.resetToStage()
                                if (NativeAudioBridge.isLoaded) {
                                    NativeAudioBridge.setVsPlaybackRate(vsRate)
                                    if (loopEnabled) NativeAudioBridge.setVsLoop(true, loopStartSec, loopEndSec)
                                    else NativeAudioBridge.setVsLoop(false, 0f, 0f)
                                }
                            }
                        )
                    }
                }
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

        // v6.4: monitor de hardware — leitura única + cápsula solta (arrastável); a faixa fixa fica no topBar
        HardwareHudSampler()
        HardwareHudFloating()

        pendingConfirm?.let { c ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { pendingConfirm = null },
                title = { Text(c.title, color = TextPrimary, fontWeight = FontWeight.Bold) },
                text = { Text(c.message, color = TextSecondary, fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = { pendingConfirm = null; c.onConfirm() }) { Text(c.confirmLabel, color = AccentRed) }
                },
                dismissButton = { TextButton(onClick = { pendingConfirm = null }) { Text("Cancelar", color = TextSecondary) } },
                containerColor = CardDark
            )
        }

        // v7.1.9 (M1): aviso do modo seguro após uma queda (log local, nada enviado pela internet)
        crashNotice?.let { crash ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { crashNotice = null },
                title = { Text("O app fechou inesperadamente", color = TextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Quando: ${crash.whenText}\nErro: ${crash.summary}\n\nAbertura segura: sem abertura animada, monitor de " +
                            "hardware desligado nesta sessão, nada tocando e gravações abertas reparadas. O registro fica só neste aparelho.",
                        color = TextSecondary, fontSize = 13.sp
                    )
                },
                confirmButton = { TextButton(onClick = { crashNotice = null }) { Text("OK", color = AccentCyan) } },
                dismissButton = {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, "StageReaper — registro de falha")
                                .putExtra(Intent.EXTRA_TEXT, crash.log), "Compartilhar registro").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        crashNotice = null
                    }) { Text("Compartilhar registro", color = TextSecondary) }
                },
                containerColor = CardDark
            )
        }
    
        // v7.3: Modo Tela Preta OLED por cima de tudo (transcrição/stems em segundo plano)
        if (oledActive) StageOledOverlay(heavyJob)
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
            onOpenReleasePage = {
                if (!StageAutoUpdater.openReleasesInBrowser(context)) {
                    statusToastBanner = "Nenhum navegador encontrado para abrir as Releases"
                }
                availableUpdate = null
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
                        // v7.1: SHA-256 do Release + pacote + versão + assinatura conferidos; PackageInstaller.Session
                        val expected = StageAutoUpdater.fetchExpectedSha256(context, targetRelease)
                        StageAutoUpdater.installDownloadedApk(context, apkFile, expected)
                            .onSuccess { availableUpdate = null }
                            .onFailure { err -> statusToastBanner = err.message ?: "Falha ao instalar a atualização" }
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
                // Busca online (letra/karaokê) também entra com metadados zerados, sem defaults da banda.
                val cleanSong = newSong.copy(bpm = null, timeSignature = "", musicalKey = "", vsTrackId = null)
                val updatedBands = workspace.bands.map { b ->
                    if (b.id == activeBand.id) b.copy(songs = b.songs + cleanSong) else b
                }
                updateWorkspace(workspace.copy(bands = updatedBands, activeSongId = cleanSong.id))
                showOnlineSongDialog = false
                statusToastBanner = "Música adicionada ao Setlist: ${cleanSong.title}"
            }
        )
    }

    if (showSkinDialog) {
        StageSkinDialog(onDismiss = { showSkinDialog = false })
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
                            updateNeedsBrowser = false
                            updateStatusMessage = "Nova versão encontrada: v${res.release.versionName}"
                            showProfileDialog = false
                        }
                        is UpdateCheckResult.UpToDate -> {
                            updateNeedsBrowser = false
                            updateStatusMessage =
                                "Você já está na última versão (v${res.currentVersion} • Release ${res.latestTag})"
                        }
                        is UpdateCheckResult.NoApiAccess -> {
                            updateNeedsBrowser = true
                            updateStatusMessage = res.message
                        }
                        is UpdateCheckResult.NoReleases -> {
                            updateNeedsBrowser = false
                            updateStatusMessage = "Nenhuma Release publicada no GitHub ainda"
                        }
                        is UpdateCheckResult.Error -> {
                            updateNeedsBrowser = true
                            updateStatusMessage = res.message
                        }
                    }
                    isCheckingUpdate = false
                }
            },
            updateNeedsBrowser = updateNeedsBrowser,
            onOpenReleases = {
                if (!StageAutoUpdater.openReleasesInBrowser(context)) {
                    statusToastBanner = "Nenhum navegador encontrado para abrir as Releases"
                }
            },
            githubToken = githubToken,
            onSaveGithubToken = { newToken ->
                githubToken = newToken.trim()
                StageAutoUpdater.saveGithubToken(context, newToken)
                updateStatusMessage = if (newToken.isBlank()) {
                    "Token removido — consulta anônima às Releases"
                } else {
                    "Token salvo neste aparelho — toque em Verificar"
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
            onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
            onOpenManual = { showManualDialog = true }
        )
    }

    // Auditoria Geral (Fase 4): Manual Oficial offline, aberto por cima do Perfil (fechar volta ao Perfil)
    if (showManualDialog) {
        StageManualDialog(onDismiss = { showManualDialog = false })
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
            onDeleteBand = { bandId -> pendingConfirm = StageConfirm(
                "Remover a banda \"${workspace.bands.firstOrNull { it.id == bandId }?.name ?: ""}\"?",
                "Setlist, letras e vínculos desta banda saem do app. Faça um Backup .ZIP antes se tiver dúvida."
            ) {
                val remaining = workspace.bands.filterNot { it.id == bandId }
                val nextActive = remaining.firstOrNull()
                updateWorkspace(
                    workspace.copy(
                        bands = remaining,
                        activeBandId = nextActive?.id ?: "",
                        activeSongId = nextActive?.songs?.firstOrNull()?.id
                    )
                )
            } }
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
                    if (NativeAudioBridge.isLoaded) {
                        NativeAudioBridge.setInputEnabled(false)
                        isInStreamActive = NativeAudioBridge.isInputStreamActive()
                    }
                } else {
                    requestEnableInputSafe()
                }
            },
            onToggleOutput = {
                val next = !outputEnabled
                outputEnabled = next
                if (NativeAudioBridge.isLoaded) {
                    NativeAudioBridge.setOutputEnabled(next)
                    isOutStreamActive = NativeAudioBridge.isOutputStreamActive()
                }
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
            onImportVs = { if (vsImportBusy) statusToastBanner = "Aguarde: um VS ainda está sendo importado." else importVsLauncher.launch(arrayOf("audio/*")) },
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
                // Vínculo salvo pelo modal passa a valer no Palco (descarta VS escolhido só no Palco).
                stageVsOverride = null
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
    onOpenSkins: () -> Unit,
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

        SkinPaletteButton(onClick = onOpenSkins, buttonSize = 26.dp)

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
                text = if (hwStatus.isUsbConnected) "USB" else "INTERNO",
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
                // Etapa 4 (UI): nomes longos de interface USB não empurram o medidor/botões para fora da tela.
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 120.dp)
                    .padding(horizontal = 7.dp, vertical = 4.dp)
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
                text = if (hwStatus.isUsbConnected) "USB" else "INTERNO",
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

@Composable
private fun UpdateAvailableDialog(
    release: AppReleaseInfo,
    currentVersion: String,
    isDownloading: Boolean,
    downloadProgress: Int,
    onDismiss: () -> Unit,
    onOpenReleasePage: () -> Unit,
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
                    // v7.2.3: ação principal ≥ 56 dp, trava contra toque duplo e indicador enquanto baixa
                    StagePrimaryButton(
                        text = when {
                            isDownloading -> "Baixando..."
                            release.hasApk -> "Atualizar Agora"
                            else -> "Abrir Release no navegador"
                        },
                        onClick = if (release.hasApk) onStartDownload else onOpenReleasePage,
                        enabled = !isDownloading,
                        busy = isDownloading
                    )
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
    updateNeedsBrowser: Boolean,
    onOpenReleases: () -> Unit,
    githubToken: String,
    onSaveGithubToken: (String) -> Unit,
    onToggleSplash: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (MusicianProfile) -> Unit,
    onExportZip: () -> Unit,
    onImportZip: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onOpenManual: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.name) }
    var instrument by remember { mutableStateOf(profile.instrument) }
    var tuningNotes by remember { mutableStateOf(profile.tuningNotes) }
    var photoBase64 by remember { mutableStateOf(profile.photoBase64) }
    // v7.1 (Frente 4): Meu Equipamento / Setup
    var gearDevice by remember { mutableStateOf(profile.setup.deviceNickname) }
    var gearUsb by remember { mutableStateOf(profile.setup.usbInterfaceNickname) }
    var gearMain by remember { mutableStateOf(profile.setup.mainOutput) }
    var gearMonitor by remember { mutableStateOf(profile.setup.monitoring) }
    var gearRole by remember { mutableStateOf(profile.setup.role) }
    var gearNotes by remember { mutableStateOf(profile.setup.notes) }
    val detectedHw = remember { runCatching { StageStudioExtensions.inspectHardware(context) }.getOrNull() }
    var tokenInput by remember(githubToken) { mutableStateOf(githubToken) }
    var showTokenEditor by remember { mutableStateOf(false) }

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

                ManualEntryCard(onOpen = onOpenManual)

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

                // v7.1 (Frente 4): cada integrante descreve o próprio kit (vai no backup .JSON/.ZIP)
                Text("Meu Equipamento / Setup", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "Detectado agora: ${GearLabels.DEVICE} ${android.os.Build.MODEL}" +
                        if (detectedHw?.isUsbConnected == true) " · ${GearLabels.USB_INTERFACE}: ${detectedHw.usbName}" else " · nenhuma interface USB conectada",
                    color = TextSecondary, fontSize = 11.sp
                )
                StageTextField(value = gearDevice, onValueChange = { gearDevice = it.take(60) },
                    label = "Apelido do aparelho (opcional)", placeholder = "Ex: Celular do palco")
                StageTextField(value = gearUsb, onValueChange = { gearUsb = it.take(60) },
                    label = "${GearLabels.USB_INTERFACE} (apelido, opcional)", placeholder = "Vazio = nome que a interface informa")
                StageTextField(value = gearMain, onValueChange = { gearMain = it.take(80) },
                    label = GearLabels.MAIN_OUTPUT, placeholder = "Ex: Mesa digital, canais 11-12")
                StageTextField(value = gearMonitor, onValueChange = { gearMonitor = it.take(80) },
                    label = "Monitoramento", placeholder = "Ex: In-ear sem fio, fone, retorno")
                StageTextField(value = gearRole, onValueChange = { gearRole = it.take(60) },
                    label = "Função na banda", placeholder = "Ex: Guitarra base e backing vocal")
                StageTextField(value = gearNotes, onValueChange = { gearNotes = it.take(1000) },
                    label = "Observações do setup", placeholder = "Ex: cabo Y no canal L = click", singleLine = false, minLines = 2)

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

                // v6.1: perfil de desempenho (Leve / Equilibrado / Estúdio HD)
                PerformanceProfileCard()

                // v6.3: monitor de hardware estilo MSI Afterburner (Ligar/Desligar)
                HardwareHudToggleCard()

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
                                    color = if (updateNeedsBrowser) AccentAmber else TextSecondary,
                                    fontSize = 11.sp,
                                    modifier = if (updateNeedsBrowser) {
                                        Modifier.clickable { onOpenReleases() }
                                    } else {
                                        Modifier
                                    }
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

                        // Repositório privado / sem acesso à API: atalho para as Releases no navegador
                        if (updateNeedsBrowser) {
                            OutlinedButton(
                                onClick = onOpenReleases,
                                border = BorderStroke(1.dp, AccentAmber),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Abrir Releases no navegador",
                                    color = AccentAmber,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        // Token opcional (somente leitura) para baixar direto no app com repositório privado
                        Text(
                            text = when {
                                showTokenEditor -> "Ocultar Token do GitHub"
                                githubToken.isNotBlank() -> "Token do GitHub configurado • alterar"
                                else -> "Configurar Token do GitHub (opcional, repositório privado)"
                            },
                            color = AccentCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { showTokenEditor = !showTokenEditor }
                        )
                        if (showTokenEditor) {
                            OutlinedTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it.trim() },
                                label = { Text("Token pessoal (ghp_… / github_pat_…)", fontSize = 12.sp) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AccentGreen,
                                    unfocusedBorderColor = BorderSubtle,
                                    focusedLabelColor = AccentGreen,
                                    unfocusedLabelColor = TextSecondary,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Use um token só de leitura (Contents: Read-only) deste repositório. " +
                                    "Fica salvo apenas neste aparelho e não entra nos backups.",
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (githubToken.isNotBlank()) {
                                    TextButton(onClick = {
                                        tokenInput = ""
                                        onSaveGithubToken("")
                                        showTokenEditor = false
                                    }) {
                                        Text("Remover", color = AccentRed, fontSize = 12.sp)
                                    }
                                }
                                TextButton(onClick = {
                                    onSaveGithubToken(tokenInput)
                                    showTokenEditor = false
                                }) {
                                    Text("Salvar Token", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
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

                // v7.2.1: cache dos stems de reprodução do Estúdio (fora do Backup .ZIP; gerados de novo sob demanda)
                StemsCacheCard()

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
                                    photoBase64 = photoBase64,
                                    setup = GearSetup(gearDevice.trim(), gearUsb.trim(), gearMain.trim(), gearMonitor.trim(),
                                        gearRole.trim(), gearNotes.trim())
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
                        "Modo ${GearLabels.deviceName(android.os.Build.MODEL)} (${hwStatus.outputLabel})"
                    },
                    color = if (hwStatus.isUsbConnected) AccentGreen else TextSecondary,
                    fontSize = 12.sp
                )

                // v6.1: perfil de desempenho do Estúdio (hardware detectado + Automático/Leve/Equilibrado/Estúdio HD)
                PerformanceProfileCard()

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
                                text = if (isInStreamActive && NativeAudioBridge.isLoaded) {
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

/** v7.3: ícone de cada aba (barra inferior e barra lateral usam o mesmo desenho). */
@Composable
internal fun StageTabIcon(idx: Int, tint: Color, selected: Boolean, modifier: Modifier) {
    Canvas(modifier = modifier) {
        when (idx) {
            0 -> {
                val path = Path().apply {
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
                    cornerRadius = CornerRadius(4f, 4f)
                )
                val camPath = Path().apply {
                    moveTo(size.width * 0.66f, size.height * 0.36f)
                    lineTo(size.width * 0.90f, size.height * 0.24f)
                    lineTo(size.width * 0.90f, size.height * 0.76f)
                    lineTo(size.width * 0.66f, size.height * 0.64f)
                    close()
                }
                drawPath(camPath, color = tint)
            }
            6 -> {
                // Estúdio: pauta de 3 linhas com uma nota
                listOf(0.30f, 0.50f, 0.70f).forEach { yFrac ->
                    val y = size.height * yFrac
                    drawLine(tint, Offset(size.width * 0.08f, y), Offset(size.width * 0.92f, y), strokeWidth = 1.4.dp.toPx())
                }
                drawCircle(tint, radius = size.minDimension * 0.15f, center = Offset(size.width * 0.42f, size.height * 0.62f))
                drawLine(
                    tint,
                    Offset(size.width * 0.42f + size.minDimension * 0.14f, size.height * 0.62f),
                    Offset(size.width * 0.42f + size.minDimension * 0.14f, size.height * 0.10f),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}

internal const val STUDIO_TAB_INDEX = 6
internal val STAGE_TAB_LABELS = listOf("Palco", "Mixer", "Setlist", "Afinador", "Gravar", "Vídeo", "Estúdio")

@Composable
private fun StageBottomNavBar(
    selectedIndex: Int,
    compact: Boolean = false,
    onSelectTab: (Int) -> Unit
) {
    val items = STAGE_TAB_LABELS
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
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { onSelectTab(idx) }
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = label,
                            color = tint,
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectTab(idx) }
                            .padding(horizontal = 1.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            StageTabIcon(idx, tint, selected, Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = tint,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

/** v7.2.3: pedido de confirmação de uma ação destrutiva. */
class StageConfirm(val title: String, val message: String, val confirmLabel: String = "Excluir", val onConfirm: () -> Unit)

