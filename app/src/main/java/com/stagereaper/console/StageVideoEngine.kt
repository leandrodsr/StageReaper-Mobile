package com.stagereaper.console

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

data class StageVideoItem(
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val isInternalFile: Boolean = false,
    val filePath: String? = null
)

data class VideoRecordingConfig(
    val width: Int,
    val height: Int,
    val fps: Int,
    val useHevc: Boolean,
    val includeInput: Boolean,
    val includeVs: Boolean,
    val includeClick: Boolean,
    val stereo: Boolean,
    val saveSeparateWav: Boolean,
    val stabilizationEnabled: Boolean,
    val useSongTitle: Boolean = false,
    val songTitle: String? = null,
    val segmentEvery15Min: Boolean = false,
    val audioGainDb: Int = 0
)

enum class ThermalSeverity {
    NORMAL,
    WARM,
    CRITICAL
}

data class DeviceThermalReading(
    val tempCelsius: Float,
    val severity: ThermalSeverity,
    val isValid: Boolean
)

object StageThermalMonitor {
    fun readThermalState(context: Context): DeviceThermalReading {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val rawTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            val tempC = if (rawTenths > 0) rawTenths / 10f else -1f

            var systemSevere = false
            var systemModerate = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                when (pm?.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_SEVERE,
                    PowerManager.THERMAL_STATUS_CRITICAL,
                    PowerManager.THERMAL_STATUS_EMERGENCY,
                    PowerManager.THERMAL_STATUS_SHUTDOWN -> systemSevere = true
                    PowerManager.THERMAL_STATUS_MODERATE -> systemModerate = true
                }
            }

            val severity = when {
                systemSevere || tempC >= 43.0f -> ThermalSeverity.CRITICAL
                systemModerate || tempC >= 40.0f -> ThermalSeverity.WARM
                else -> ThermalSeverity.NORMAL
            }

            DeviceThermalReading(
                tempCelsius = tempC,
                severity = severity,
                isValid = tempC in 10f..85f
            )
        } catch (_: Exception) {
            DeviceThermalReading(tempCelsius = -1f, severity = ThermalSeverity.NORMAL, isValid = false)
        }
    }
}

object StageVideoPrefs {
    private const val PREFS_NAME = "stagereaper_video_prefs"

    fun loadLensId(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("lens_id", null)

    fun loadResWidth(context: Context, fallback: Int): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("res_w", fallback)

    fun loadResHeight(context: Context, fallback: Int): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("res_h", fallback)

    fun loadFps(context: Context, fallback: Int): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("fps", fallback)

    fun loadHevc(context: Context, fallback: Boolean): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("hevc", fallback)

    fun loadStabilization(context: Context, fallback: Boolean = true): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("ois", fallback)

    fun loadIncludeInput(context: Context, fallback: Boolean): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("inc_input", fallback)

    fun loadIncludeVs(context: Context, fallback: Boolean): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("inc_vs", fallback)

    fun loadIncludeClick(context: Context, fallback: Boolean): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("inc_click", fallback)

    fun loadStereo(context: Context, fallback: Boolean): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("stereo", fallback)

    fun loadSaveWav(context: Context, fallback: Boolean = false): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("save_wav", fallback)

    // 0 = Borda completa, 1 = Só cantos, 2 = Desligada
    fun loadTallyStyleMode(context: Context, fallback: Int = 0): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.contains("tally_style_mode")) {
            return prefs.getInt("tally_style_mode", fallback)
        }
        return if (prefs.getBoolean("tally_corner", false)) 1 else fallback
    }

    fun loadUseSongTitle(context: Context, fallback: Boolean = true): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("use_song_title", fallback)

    fun loadSegment15Min(context: Context, fallback: Boolean = false): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("segment_15m", fallback)

    fun loadCountdownSec(context: Context, fallback: Int = 0): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("countdown_sec", fallback)

    fun loadAutoStopMinutes(context: Context, fallback: Int = 0): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("autostop_min", fallback)

    fun loadHorizonLevel(context: Context, fallback: Boolean = false): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("horizon_level", fallback)

    fun loadAutoStartPlaybackOnRec(context: Context, fallback: Boolean = true): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("auto_play_on_rec", fallback)

    fun loadVideoAudioGainDb(context: Context, fallback: Int = 0): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("video_audio_gain_db", fallback)

    /** Etapa 4 — ajuste fino de latência da interface USB (ms) aplicado ao pareamento VS/Click × entrada. */
    fun loadRecLatencyTrimMs(context: Context, fallback: Int = 0): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt("rec_latency_trim_ms", fallback)
            .coerceIn(-250, 250)

    fun saveRecLatencyTrimMs(context: Context, trimMs: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("rec_latency_trim_ms", trimMs.coerceIn(-250, 250))
            .apply()
    }

    /** Sequência do botão de ajuste: 0 → +5 → … → +60 → -10 → -5 → 0. */
    fun nextRecLatencyTrimMs(current: Int): Int {
        val steps = intArrayOf(0, 5, 10, 15, 20, 30, 40, 60, -10, -5)
        val idx = steps.indexOf(current)
        return if (idx < 0) 0 else steps[(idx + 1) % steps.size]
    }

    fun saveAll(
        context: Context,
        lensId: String?,
        resW: Int,
        resH: Int,
        fps: Int,
        hevc: Boolean,
        ois: Boolean,
        incInput: Boolean,
        incVs: Boolean,
        incClick: Boolean,
        stereo: Boolean,
        saveWav: Boolean,
        tallyStyleMode: Int,
        useSongTitle: Boolean = true,
        segment15Min: Boolean = false,
        countdownSec: Int = 0,
        autoStopMinutes: Int = 0,
        horizonLevel: Boolean = false,
        autoStartPlaybackOnRec: Boolean = true,
        videoAudioGainDb: Int = 0
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("lens_id", lensId)
            .putInt("res_w", resW)
            .putInt("res_h", resH)
            .putInt("fps", fps)
            .putBoolean("hevc", hevc)
            .putBoolean("ois", ois)
            .putBoolean("inc_input", incInput)
            .putBoolean("inc_vs", incVs)
            .putBoolean("inc_click", incClick)
            .putBoolean("stereo", stereo)
            .putBoolean("save_wav", saveWav)
            .putInt("tally_style_mode", tallyStyleMode)
            .putBoolean("use_song_title", useSongTitle)
            .putBoolean("segment_15m", segment15Min)
            .putInt("countdown_sec", countdownSec)
            .putInt("autostop_min", autoStopMinutes)
            .putBoolean("horizon_level", horizonLevel)
            .putBoolean("auto_play_on_rec", autoStartPlaybackOnRec)
            .putInt("video_audio_gain_db", videoAudioGainDb)
            .apply()
    }
}

class StageVideoController(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraExecutor: Executor? = null

    private var cameraDevice: CameraDevice? = null
    private var openedCameraId: String? = null
    private var isOpeningCamera: Boolean = false
    private var captureSession: CameraCaptureSession? = null
    private var activeSurfaceHolder: SurfaceHolder? = null
    private var activePreviewSize: Size = Size(1920, 1080)
    private var cachedCharacteristics: CameraCharacteristics? = null

    private var currentLens: CameraLensDescriptor? = null
    private var desiredWidth: Int = 1920
    private var desiredHeight: Int = 1080
    private var currentZoomRatio: Float = 1.0f
    private var currentEvStep: Int = 0
    private var isAeAfLocked: Boolean = false
    private var isTorchOn: Boolean = false
    private var isFlashPulseActive: Boolean = false
    private var stabilizationOn: Boolean = true
    private var targetFps: Int = 60
    private var pausedByLifecycle: Boolean = false
    private var activeAfRegions: Array<MeteringRectangle>? = null
    private var activeAeRegions: Array<MeteringRectangle>? = null

    private val flashOffRunnable = Runnable {
        isFlashPulseActive = false
        updateRepeatingRequest()
    }

    // Estado da gravação sincronizada e segmentação
    private val isRecordingFlag = AtomicBoolean(false)
    private val videoClockReady = AtomicBoolean(false)
    private val firstFrameNotified = AtomicBoolean(false)
    private val firstVideoFrameNano = AtomicLong(0L)
    // Etapa 4 — alinhamento A/V por relógio: instante de captura do 1º quadro (base System.nanoTime)
    // e base do segmento atual (µs desde o 1º quadro) para a troca de bloco de 15 min.
    private val firstVideoPtsMonoNs = AtomicLong(Long.MIN_VALUE)
    private val segmentVideoBaseRelUs = AtomicLong(0L)
    @Volatile private var sensorClockToMonoOffsetNs: Long = 0L
    @Volatile private var lastAvAlignInfo: String = ""
    private val segmentRotateRequested = AtomicBoolean(false)
    private val segmentIndex = AtomicInteger(1)

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var mediaMuxer: MediaMuxer? = null
    private val muxerStarted = AtomicBoolean(false)
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var cachedVideoOutputFormat: MediaFormat? = null
    private var cachedAudioOutputFormat: MediaFormat? = null
    private val muxerLock = Any()

    private var activeBaseFileName: String = "StageVid"
    private var activeOrientationHint: Int = 0
    private var segmentEvery15MinEnabled: Boolean = false
    private val highlightMarkers = mutableListOf<String>()

    private var videoDrainThread: Thread? = null
    private var audioCaptureThread: Thread? = null
    private var activePfd: ParcelFileDescriptor? = null
    private var activeMediaStoreUri: Uri? = null
    private var activeFallbackFile: File? = null

    var onPreviewSizeConfigured: ((previewWidth: Int, previewHeight: Int, sensorOrientation: Int, isFront: Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onInfoMessage: ((String) -> Unit)? = null
    var onFirstVideoFrameReady: (() -> Unit)? = null
    var onStopClickAndVs: (() -> Unit)? = null

    private fun postToMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    private fun ensureCameraThread() {
        if (cameraThread == null || cameraThread?.isAlive != true) {
            val thread = HandlerThread("StageCameraThread").apply { start() }
            val handler = Handler(thread.looper)
            cameraThread = thread
            cameraHandler = handler
            cameraExecutor = Executor { command -> handler.post(command) }
        }
    }

    fun isRecording(): Boolean = isRecordingFlag.get()

    fun getActivePreviewSize(): Size = activePreviewSize

    @SuppressLint("MissingPermission")
    fun openCamera(
        lens: CameraLensDescriptor,
        surfaceHolder: SurfaceHolder,
        desiredWidth: Int,
        desiredHeight: Int,
        fps: Int,
        stabilization: Boolean
    ) {
        if (isRecordingFlag.get()) return
        val holderSurface = surfaceHolder.surface
        if (holderSurface == null || !holderSurface.isValid) return
        ensureCameraThread()

        val previousId = currentLens?.cameraId
        val previousSize = activePreviewSize
        currentLens = lens
        this.desiredWidth = desiredWidth
        this.desiredHeight = desiredHeight
        targetFps = fps
        stabilizationOn = stabilization
        activeSurfaceHolder = surfaceHolder
        pausedByLifecycle = false

        if (previousId != lens.cameraId) {
            currentZoomRatio = if (lens.isFront) 1.0f else 1.0f.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
            currentEvStep = 0
            isAeAfLocked = false
            isTorchOn = false
            isFlashPulseActive = false
            activeAfRegions = null
            activeAeRegions = null
        }

        val chars = try {
            cameraManager.getCameraCharacteristics(lens.cameraId)
        } catch (e: Exception) {
            onError?.invoke("Falha ao ler características da câmera: ${e.message}")
            return
        }
        cachedCharacteristics = chars

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawPreviewSizes = map?.getOutputSizes(SurfaceHolder::class.java)?.toList().orEmpty()
        val nextPreviewSize = lens.pickBestPreviewSize(desiredWidth, desiredHeight, rawPreviewSizes)
        activePreviewSize = nextPreviewSize

        try {
            surfaceHolder.setFixedSize(nextPreviewSize.width, nextPreviewSize.height)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && holderSurface.isValid) {
                val previewHz = if (isRecordingFlag.get()) fps.toFloat() else minOf(fps, 30).toFloat()
                holderSurface.setFrameRate(
                    previewHz,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS
                )
            }
        } catch (_: Exception) {
        }

        onPreviewSizeConfigured?.invoke(
            nextPreviewSize.width,
            nextPreviewSize.height,
            lens.sensorOrientation,
            lens.isFront
        )

        cameraHandler?.post {
            if (isRecordingFlag.get()) return@post
            val currentSurf = activeSurfaceHolder?.surface
            if (currentSurf == null || !currentSurf.isValid) return@post

            if (cameraDevice != null && openedCameraId == lens.cameraId && previousSize == nextPreviewSize && captureSession != null) {
                updateRepeatingRequest(recordSurface = null)
                return@post
            }

            if (isOpeningCamera && openedCameraId == lens.cameraId) return@post

            closeCameraInternal()
            isOpeningCamera = true
            openedCameraId = lens.cameraId

            try {
                cameraManager.openCamera(
                    lens.cameraId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            isOpeningCamera = false
                            val s = activeSurfaceHolder?.surface
                            if (s == null || !s.isValid || pausedByLifecycle) {
                                try {
                                    camera.close()
                                } catch (_: Exception) {
                                }
                                openedCameraId = null
                                return
                            }
                            cameraDevice = camera
                            createSession(recordSurface = null)
                        }

                        override fun onDisconnected(camera: CameraDevice) {
                            isOpeningCamera = false
                            try {
                                camera.close()
                            } catch (_: Exception) {
                            }
                            if (cameraDevice == camera) {
                                cameraDevice = null
                                openedCameraId = null
                            }
                        }

                        override fun onError(camera: CameraDevice, error: Int) {
                            isOpeningCamera = false
                            try {
                                camera.close()
                            } catch (_: Exception) {
                            }
                            if (cameraDevice == camera) {
                                cameraDevice = null
                                openedCameraId = null
                            }
                            onError?.invoke("Erro de hardware na câmera (código $error)")
                        }
                    },
                    cameraHandler
                )
            } catch (e: Exception) {
                isOpeningCamera = false
                openedCameraId = null
                onError?.invoke("Não foi possível abrir a câmera: ${e.message}")
            }
        }
    }

    fun onSurfaceDestroyed(destroyedHolder: SurfaceHolder) {
        if (activeSurfaceHolder == destroyedHolder) {
            activeSurfaceHolder = null
        }
        if (!isRecordingFlag.get()) {
            cameraHandler?.post { closeCameraInternal() }
        }
    }

    fun pauseForBackground() {
        cancelFlashPulse()
        if (isRecordingFlag.get()) {
            stopRecording {}
        }
        pausedByLifecycle = true
        cameraHandler?.post { closeCameraInternal() }
    }

    fun resumeFromBackground(surfaceHolder: SurfaceHolder?) {
        val lens = currentLens ?: return
        val holder = surfaceHolder ?: activeSurfaceHolder ?: return
        val surf = holder.surface ?: return
        if (!surf.isValid) return
        if (!pausedByLifecycle && cameraDevice != null && captureSession != null) return
        pausedByLifecycle = false
        openCamera(
            lens = lens,
            surfaceHolder = holder,
            desiredWidth = desiredWidth,
            desiredHeight = desiredHeight,
            fps = targetFps,
            stabilization = stabilizationOn
        )
    }

    /**
     * Dá um pulso rápido no flash traseiro (para avisar contagem regressiva e segundos finais do Auto-Stop).
     */
    fun triggerFlashPulse(durationMs: Long = 110L) {
        val lens = currentLens ?: return
        if (!lens.hasFlash || lens.isFront) return
        val handler = cameraHandler ?: return
        handler.removeCallbacks(flashOffRunnable)
        handler.post {
            isFlashPulseActive = true
            updateRepeatingRequest()
            handler.postDelayed(flashOffRunnable, durationMs.coerceIn(50L, 400L))
        }
    }

    fun cancelFlashPulse() {
        val handler = cameraHandler ?: return
        handler.removeCallbacks(flashOffRunnable)
        handler.post {
            if (isFlashPulseActive) {
                isFlashPulseActive = false
                updateRepeatingRequest()
            }
        }
    }

    /**
     * Foco e medição de luz pontual (Tap-to-Focus) blindado contra lentes sem motor AF.
     */
    fun triggerTapToFocus(normX: Float, normY: Float, lockAfterFocus: Boolean = false): Boolean {
        val chars = cachedCharacteristics ?: return false
        val device = cameraDevice ?: return false
        val session = captureSession ?: return false
        val pSurface = activeSurfaceHolder?.surface ?: return false
        if (!pSurface.isValid) return false

        val maxAfRegions = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
        val maxAeRegions = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0
        val sensorArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return false

        if (maxAfRegions <= 0 && maxAeRegions <= 0) return false

        val clampedX = normX.coerceIn(0.05f, 0.95f)
        val clampedY = normY.coerceIn(0.05f, 0.95f)
        val sensorOrient = currentLens?.sensorOrientation ?: 90
        val isFront = currentLens?.isFront == true

        val mapped = mapNormalizedToSensor(clampedX, clampedY, sensorOrient, isFront)
        val halfBoxW = (sensorArray.width() * 0.08f).roundToInt().coerceAtLeast(40)
        val halfBoxH = (sensorArray.height() * 0.08f).roundToInt().coerceAtLeast(40)
        val centerX = (mapped.first * sensorArray.width()).roundToInt().coerceIn(halfBoxW, sensorArray.width() - halfBoxW)
        val centerY = (mapped.second * sensorArray.height()).roundToInt().coerceIn(halfBoxH, sensorArray.height() - halfBoxH)

        val rect = Rect(centerX - halfBoxW, centerY - halfBoxH, centerX + halfBoxW, centerY + halfBoxH)
        val meteringRect = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 100))

        if (maxAfRegions > 0) activeAfRegions = meteringRect
        if (maxAeRegions > 0) activeAeRegions = meteringRect
        if (lockAfterFocus) isAeAfLocked = true

        cameraHandler?.post {
            try {
                // Auditoria Geral: captura local da superficie do encoder (a thread de parada pode zera-la
                // entre a checagem e o uso; antes o foco por toque no fim da gravacao caia em NPE silencioso).
                val recSurface = encoderInputSurface
                val activelyRecording = recSurface != null && recSurface.isValid && isRecordingFlag.get()
                val triggerBuilder = device.createCaptureRequest(
                    if (activelyRecording) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
                ).apply {
                    addTarget(pSurface)
                    if (activelyRecording) recSurface?.let { addTarget(it) }
                    applyCommonRequestParams(this, activelyRecording)
                    if (maxAfRegions > 0) {
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                        set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                    }
                }
                session.capture(triggerBuilder.build(), null, cameraHandler)
                updateRepeatingRequest(if (activelyRecording) recSurface else null)
            } catch (_: Exception) {
            }
        }
        return true
    }

    private fun mapNormalizedToSensor(
        x: Float,
        y: Float,
        sensorOrientation: Int,
        isFront: Boolean
    ): Pair<Float, Float> {
        val adjX = if (isFront) 1f - x else x
        return when (sensorOrientation) {
            90 -> Pair(y, 1f - adjX)
            270 -> Pair(1f - y, adjX)
            180 -> Pair(1f - adjX, 1f - y)
            else -> Pair(adjX, y)
        }
    }

    private fun createSession(recordSurface: Surface?) {
        val device = cameraDevice ?: return
        val pSurface = activeSurfaceHolder?.surface ?: return
        if (!pSurface.isValid) return

        try {
            captureSession?.close()
        } catch (_: Exception) {
        }
        captureSession = null

        val targets = buildList {
            add(pSurface)
            if (recordSurface != null && recordSurface.isValid) {
                add(recordSurface)
            }
        }

        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (cameraDevice == null || !pSurface.isValid) {
                    try {
                        session.close()
                    } catch (_: Exception) {
                    }
                    return
                }
                captureSession = session
                updateRepeatingRequest(recordSurface)
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                onError?.invoke("Falha ao configurar sessão de vídeo nessa resolução/FPS.")
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && cameraExecutor != null) {
                val configs = targets.map { OutputConfiguration(it) }
                val sessionConfig = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    configs,
                    cameraExecutor!!,
                    callback
                )
                device.createCaptureSession(sessionConfig)
            } else {
                @Suppress("DEPRECATION")
                device.createCaptureSession(targets, callback, cameraHandler)
            }
        } catch (e: Exception) {
            if (e.message?.contains("abandoned", ignoreCase = true) != true) {
                onError?.invoke("Erro ao iniciar sessão da câmera: ${e.message}")
            }
        }
    }

    private fun pickBestSupportedFpsRange(desiredFps: Int, isActivelyRecording: Boolean): Range<Int>? {
        val chars = cachedCharacteristics ?: return null
        val ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList().orEmpty()
        if (ranges.isEmpty()) return null

        val effectiveFps = if (isActivelyRecording) desiredFps else minOf(desiredFps, 30)

        ranges.firstOrNull { it.lower == effectiveFps && it.upper == effectiveFps }?.let { return it }
        ranges.filter { it.upper == effectiveFps }.maxByOrNull { it.lower }?.let { return it }
        return ranges.minByOrNull { abs(it.upper - effectiveFps) * 10 - it.lower }
    }

    private fun applyCommonRequestParams(builder: CaptureRequest.Builder, activelyRecording: Boolean) {
        val lens = currentLens ?: return
        builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
        builder.set(
            CaptureRequest.CONTROL_AF_MODE,
            if (isAeAfLocked && activeAfRegions != null) {
                CaptureRequest.CONTROL_AF_MODE_AUTO
            } else {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            }
        )
        activeAfRegions?.let { builder.set(CaptureRequest.CONTROL_AF_REGIONS, it) }
        activeAeRegions?.let { builder.set(CaptureRequest.CONTROL_AE_REGIONS, it) }

        builder.set(CaptureRequest.CONTROL_AE_LOCK, isAeAfLocked)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            builder.set(CaptureRequest.CONTROL_AWB_LOCK, isAeAfLocked)
        }

        val safeEv = currentEvStep.coerceIn(lens.minEvStep, lens.maxEvStep)
        builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, safeEv)

        if (lens.hasFlash && !lens.isFront) {
            val effectiveFlashOn = if (isFlashPulseActive) !isTorchOn else isTorchOn
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (effectiveFlashOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
        }

        if (stabilizationOn) {
            if (lens.hasOis) {
                builder.set(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
            }
            if (lens.hasEis && activelyRecording) {
                builder.set(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
            } else {
                builder.set(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
            }
        } else {
            builder.set(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            )
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }

        pickBestSupportedFpsRange(targetFps, activelyRecording)?.let { fpsRange ->
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
        }

        val safeZoom = currentZoomRatio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, safeZoom)
        } else if (safeZoom > 1.0f) {
            val activeRect = cachedCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (activeRect != null) {
                val cropW = (activeRect.width() / safeZoom).roundToInt()
                val cropH = (activeRect.height() / safeZoom).roundToInt()
                val left = (activeRect.width() - cropW) / 2
                val top = (activeRect.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
            }
        }
    }

    private fun updateRepeatingRequest(recordSurface: Surface? = encoderInputSurface) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val pSurface = activeSurfaceHolder?.surface ?: return
        if (!pSurface.isValid) return

        val activelyRecording = recordSurface != null && recordSurface.isValid

        try {
            val template = if (activelyRecording) {
                CameraDevice.TEMPLATE_RECORD
            } else {
                CameraDevice.TEMPLATE_PREVIEW
            }

            val builder = device.createCaptureRequest(template).apply {
                addTarget(pSurface)
                if (activelyRecording) {
                    addTarget(recordSurface!!)
                }
                applyCommonRequestParams(this, activelyRecording)
            }

            session.setRepeatingRequest(builder.build(), null, cameraHandler)
        } catch (_: Exception) {
        }
    }

    fun setZoomRatio(ratio: Float) {
        val lens = currentLens ?: return
        currentZoomRatio = ratio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
        cameraHandler?.post { updateRepeatingRequest() }
    }

    fun getZoomRatio(): Float = currentZoomRatio

    fun setEvStep(step: Int) {
        val lens = currentLens ?: return
        currentEvStep = step.coerceIn(lens.minEvStep, lens.maxEvStep)
        cameraHandler?.post { updateRepeatingRequest() }
    }

    fun setAeAfLocked(locked: Boolean) {
        isAeAfLocked = locked
        if (!locked) {
            activeAfRegions = null
            activeAeRegions = null
        }
        cameraHandler?.post { updateRepeatingRequest() }
    }

    fun setTorchEnabled(enabled: Boolean) {
        val lens = currentLens ?: return
        if (!lens.hasFlash || lens.isFront) return
        isTorchOn = enabled
        cameraHandler?.post { updateRepeatingRequest() }
    }

    fun addHighlightMarker(elapsedSec: Int, label: String = "Destaque") {
        if (!isRecordingFlag.get()) return
        val m = elapsedSec / 60
        val s = elapsedSec % 60
        val stamp = String.format(Locale.US, "%02d:%02d", m, s)
        synchronized(highlightMarkers) {
            highlightMarkers.add("[$stamp] $label (Bloco ${segmentIndex.get()})")
        }
        onInfoMessage?.invoke("Corte marcado em $stamp!")
    }

    private fun buildSanitizedBaseName(config: VideoRecordingConfig, stamp: String): String {
        if (config.useSongTitle && !config.songTitle.isNullOrBlank()) {
            val clean = config.songTitle.trim()
                .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
                .take(36)
            if (clean.isNotBlank()) {
                return "${clean}_$stamp"
            }
        }
        return "StageVid_$stamp"
    }

    private fun createMuxerForSegment(baseName: String, partNum: Int, orientationHint: Int): MediaMuxer {
        val suffix = if (partNum > 1) String.format(Locale.US, "_Pt%02d", partNum) else ""
        val fileName = "$baseName$suffix.mp4"

        val muxer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/StageReaper")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Não foi possível criar arquivo na Galeria.")
            activeMediaStoreUri = uri
            activeFallbackFile = null
            activePfd = context.contentResolver.openFileDescriptor(uri, "rw")
                ?: throw IllegalStateException("Falha ao abrir descritor de escrita.")
            MediaMuxer(activePfd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            val moviesDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                "StageReaper"
            ).apply { mkdirs() }
            val outFile = File(moviesDir, fileName)
            activeFallbackFile = outFile
            activeMediaStoreUri = null
            activePfd = null
            MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
        muxer.setOrientationHint(orientationHint)
        return muxer
    }

    private fun finalizeCurrentMuxerOnly(discardBrokenFile: Boolean) {
        try {
            if (muxerStarted.get()) {
                mediaMuxer?.stop()
            }
            mediaMuxer?.release()
        } catch (_: Exception) {
        }
        mediaMuxer = null
        muxerStarted.set(false)
        videoTrackIndex = -1
        audioTrackIndex = -1

        try {
            activePfd?.close()
        } catch (_: Exception) {
        }
        activePfd = null

        val uri = activeMediaStoreUri
        activeMediaStoreUri = null
        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                if (discardBrokenFile) {
                    context.contentResolver.delete(uri, null, null)
                } else {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    context.contentResolver.update(uri, values, null, null)
                }
            } catch (_: Exception) {
            }
        }

        val fallback = activeFallbackFile
        activeFallbackFile = null
        if (fallback != null && discardBrokenFile && fallback.exists()) {
            fallback.delete()
        }
    }

    fun startRecording(
        config: VideoRecordingConfig,
        displayRotationDegrees: Int,
        onElapsedSec: (Int) -> Unit
    ): Boolean {
        if (isRecordingFlag.get()) return false
        val lens = currentLens ?: run {
            onError?.invoke("Nenhuma câmera ativa.")
            return false
        }
        val pSurface = activeSurfaceHolder?.surface
        if (cameraDevice == null || pSurface == null || !pSurface.isValid) {
            onError?.invoke("Aguarde a câmera inicializar antes de gravar.")
            return false
        }
        if (!NativeAudioBridge.isLoaded) {
            onError?.invoke("Motor de áudio C++ não carregado.")
            return false
        }
        if (!config.includeInput && !config.includeVs && !config.includeClick) {
            onError?.invoke("Ative pelo menos 1 fonte de áudio (Entrada, VS ou Click).")
            return false
        }

        cancelFlashPulse()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pSurface.isValid) {
                pSurface.setFrameRate(
                    config.fps.toFloat(),
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS
                )
            }
        } catch (_: Exception) {
        }

        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            activeBaseFileName = buildSanitizedBaseName(config, stamp)
            activeOrientationHint = computeOrientationHint(lens.sensorOrientation, displayRotationDegrees, lens.isFront)
            segmentEvery15MinEnabled = config.segmentEvery15Min
            segmentIndex.set(1)
            segmentRotateRequested.set(false)
            synchronized(highlightMarkers) {
                highlightMarkers.clear()
            }

            mediaMuxer = createMuxerForSegment(activeBaseFileName, 1, activeOrientationHint)

            val videoMime = if (config.useHevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
            val bitrate = computeTargetBitrate(config.width, config.height, config.fps, config.useHevc)
            val videoFormat = MediaFormat.createVideoFormat(videoMime, config.width, config.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, config.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    setInteger(MediaFormat.KEY_PRIORITY, 0)
                }
            }

            videoEncoder = MediaCodec.createEncoderByType(videoMime).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoderInputSurface = createInputSurface()
                start()
            }

            val rawRate = if (config.includeInput) {
                NativeAudioBridge.getInputSampleRate()
            } else {
                NativeAudioBridge.getOutputSampleRate()
            }
            val sampleRate = if (rawRate > 8000) rawRate else 48000
            val channels = if (config.stereo) 2 else 1

            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 320_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32768)
            }

            audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            videoTrackIndex = -1
            audioTrackIndex = -1
            cachedVideoOutputFormat = null
            cachedAudioOutputFormat = null
            muxerStarted.set(false)
            videoClockReady.set(false)
            firstFrameNotified.set(false)
            firstVideoFrameNano.set(0L)
            firstVideoPtsMonoNs.set(Long.MIN_VALUE)
            segmentVideoBaseRelUs.set(0L)
            lastAvAlignInfo = ""
            // Timestamp do sensor: REALTIME = elapsedRealtime (conta o sono); senão já é monotônico.
            val tsSource = runCatching {
                cachedCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
            }.getOrNull()
            sensorClockToMonoOffsetNs = if (tsSource == CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME) {
                SystemClock.elapsedRealtimeNanos() - System.nanoTime()
            } else {
                0L
            }
            isRecordingFlag.set(true)

            NativeAudioBridge.startRecording(
                includeInput = config.includeInput,
                includeVs = config.includeVs,
                includeClick = config.includeClick,
                stereo = config.stereo
            )

            startVideoDrainThread()
            startAudioCaptureThread(
                baseName = activeBaseFileName,
                sampleRate = sampleRate,
                channels = channels,
                saveSeparateWav = config.saveSeparateWav,
                audioGainDb = config.audioGainDb,
                onElapsedSec = onElapsedSec
            )

            cameraHandler?.post { createSession(recordSurface = encoderInputSurface) }
            mainHandler.postDelayed({
                if (isRecordingFlag.get() && firstFrameNotified.compareAndSet(false, true)) {
                    onFirstVideoFrameReady?.invoke()
                }
            }, 550L)
            return true
        } catch (e: Exception) {
            cleanupRecordingResources(discardBrokenFile = true)
            onError?.invoke("Erro ao iniciar gravação de vídeo: ${e.message}")
            return false
        }
    }

    fun stopRecording(onFinished: () -> Unit) {
        cancelFlashPulse()
        if (!isRecordingFlag.getAndSet(false)) {
            postToMain { onStopClickAndVs?.invoke() }
            onFinished()
            return
        }

        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.stopRecording()
        }
        postToMain { onStopClickAndVs?.invoke() }

        try {
            val pSurface = activeSurfaceHolder?.surface
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pSurface != null && pSurface.isValid) {
                pSurface.setFrameRate(
                    minOf(targetFps, 30).toFloat(),
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS
                )
            }
        } catch (_: Exception) {
        }

        cameraHandler?.post { createSession(recordSurface = null) }

        Thread {
            try {
                videoEncoder?.signalEndOfInputStream()
            } catch (_: Exception) {
            }

            try {
                videoDrainThread?.join(2500L)
            } catch (_: Exception) {
            }
            try {
                audioCaptureThread?.join(2500L)
            } catch (_: Exception) {
            }

            saveHighlightSidecarIfAny()
            cleanupRecordingResources(discardBrokenFile = false)
            onFinished()
        }.start()
    }

    private fun saveHighlightSidecarIfAny() {
        val snapshot = synchronized(highlightMarkers) { highlightMarkers.toList() }
        if (snapshot.isEmpty()) return
        try {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply { mkdirs() }
            val txtFile = File(dir, "${activeBaseFileName}_Cortes.txt")
            txtFile.writeText(
                "Marcacoes de Corte - StageReaper\nArquivo: $activeBaseFileName\n\n" +
                    snapshot.joinToString("\n")
            )
        } catch (_: Exception) {
        }
    }

    private fun startVideoDrainThread() {
        videoDrainThread = Thread({
          try {
            val bufferInfo = MediaCodec.BufferInfo()
            val encoder = videoEncoder ?: return@Thread
            var firstVideoPtsUs = -1L
            var originVideoPtsUs = -1L
            var lastVideoPtsUs = -1L

            while (true) {
                val outIdx = try {
                    encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                } catch (_: Exception) {
                    break
                }

                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    synchronized(muxerLock) {
                        cachedVideoOutputFormat = encoder.outputFormat
                        if (!muxerStarted.get()) {
                            videoTrackIndex = mediaMuxer?.addTrack(encoder.outputFormat) ?: -1
                            tryStartMuxerLocked()
                        }
                    }
                } else if (outIdx >= 0) {
                    val encodedData = encoder.getOutputBuffer(outIdx)
                    if (encodedData != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
                        val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                        if (isKeyFrame && segmentRotateRequested.getAndSet(false) && isRecordingFlag.get()) {
                            synchronized(muxerLock) {
                                val vFmt = cachedVideoOutputFormat
                                val aFmt = cachedAudioOutputFormat
                                if (vFmt != null && aFmt != null) {
                                    try {
                                        finalizeCurrentMuxerOnly(discardBrokenFile = false)
                                        // Base do bloco novo publicada ANTES do índice: o áudio (mesma trava)
                                        // recorta exatamente no mesmo instante do quadro-chave.
                                        if (originVideoPtsUs >= 0L) {
                                            segmentVideoBaseRelUs.set((bufferInfo.presentationTimeUs - originVideoPtsUs).coerceAtLeast(0L))
                                        }
                                        val nextPart = segmentIndex.incrementAndGet()
                                        mediaMuxer = createMuxerForSegment(activeBaseFileName, nextPart, activeOrientationHint)
                                        videoTrackIndex = mediaMuxer?.addTrack(vFmt) ?: -1
                                        audioTrackIndex = mediaMuxer?.addTrack(aFmt) ?: -1
                                        tryStartMuxerLocked()
                                        firstVideoPtsUs = bufferInfo.presentationTimeUs
                                        lastVideoPtsUs = -1L
                                        onInfoMessage?.invoke("Bloco $nextPart iniciado (15 min)")
                                    } catch (_: Exception) {
                                        isRecordingFlag.set(false)
                                    }
                                }
                            }
                        }

                        if (firstVideoPtsUs < 0L) {
                            firstVideoPtsUs = bufferInfo.presentationTimeUs
                            originVideoPtsUs = bufferInfo.presentationTimeUs
                            val nowMono = System.nanoTime()
                            firstVideoFrameNano.set(nowMono)
                            // Quadro do encoder = timestamp do sensor (instante da captura). Converte para a
                            // base monotônica; fora de ±3 s do agora = base desconhecida (cai no modo antigo).
                            val captureMono = bufferInfo.presentationTimeUs * 1000L - sensorClockToMonoOffsetNs
                            if (abs(captureMono - nowMono) <= 3_000_000_000L) {
                                firstVideoPtsMonoNs.set(captureMono)
                            }
                            videoClockReady.set(true)
                            if (firstFrameNotified.compareAndSet(false, true)) {
                                postToMain { onFirstVideoFrameReady?.invoke() }
                            }
                        }
                        var normalizedPtsUs = (bufferInfo.presentationTimeUs - firstVideoPtsUs).coerceAtLeast(0L)
                        if (normalizedPtsUs <= lastVideoPtsUs) {
                            normalizedPtsUs = lastVideoPtsUs + 1L
                        }
                        lastVideoPtsUs = normalizedPtsUs
                        bufferInfo.presentationTimeUs = normalizedPtsUs

                        synchronized(muxerLock) {
                            if (muxerStarted.get() && videoTrackIndex >= 0) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                try {
                                    mediaMuxer?.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                    try {
                        encoder.releaseOutputBuffer(outIdx, false)
                    } catch (_: Exception) {
                    }
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                } else if (!isRecordingFlag.get()) {
                    Thread.sleep(5L)
                }
            }
          } catch (_: Throwable) {
          }
        }, "StageVideoDrainThread").apply { start() }
    }

    private fun startAudioCaptureThread(
        baseName: String,
        sampleRate: Int,
        channels: Int,
        saveSeparateWav: Boolean,
        audioGainDb: Int,
        onElapsedSec: (Int) -> Unit
    ) {
        audioCaptureThread = Thread({
          // Blindagem: o stop/cleanup pode liberar o encoder com a thread ainda viva (join com timeout);
          // MediaCodec então lança IllegalStateException fora dos try locais e derrubaria o app.
          // v7.0 (auditoria 7.5): o WAV separado é fechado (e o cabeçalho fechado com o que foi gravado) também nesse caso.
          var openWav: Triple<FileOutputStream, File, () -> Long>? = null
          try {
            val encoder = audioEncoder ?: return@Thread
            val bufferInfo = MediaCodec.BufferInfo()
            val drainShorts = ShortArray(2048)
            val gainLinear = if (audioGainDb != 0) 10.0.pow(audioGainDb / 20.0).toFloat() else 1.0f
            var totalFramesEncoded = 0L
            var segmentAudioBasePtsUs = 0L
            var lastKnownPart = 1
            var lastReportedSec = -1
            var lastSegmentTriggerBucket = 0
            var eosSent = false

            var wavFile: File? = null
            var wavFos: FileOutputStream? = null
            var wavDataBytes = 0L
            if (saveSeparateWav) {
                try {
                    val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply { mkdirs() }
                    wavFile = File(dir, "$baseName.wav")
                    wavFos = FileOutputStream(wavFile)
                    writeWavHeader(wavFos, sampleRate, channels, 0L)
                } catch (_: Exception) {
                    wavFos = null
                }
            }

            val wavStream: FileOutputStream? = wavFos
            val wavTarget: File? = wavFile
            if (wavStream != null && wavTarget != null) openWav = Triple(wavStream, wavTarget) { wavDataBytes }

            // Etapa 4 — alinhamento A/V amostra-exato. O áudio que chega antes do 1º quadro fica na fila
            // até sabermos A0 (amostra 0 soou/foi captada) e V0 (captura do 1º quadro): descartamos
            // exatamente (V0 - A0) de áudio, ou atrasamos o áudio se ele começou depois do vídeo.
            val pendingChunks = ArrayDeque<ShortArray>()
            var pendingSamples = 0L
            var trimmedSamples = 0L
            val maxPendingSamples = sampleRate.toLong() * channels * 6L
            var alignDecided = false
            var dropSamplesRemaining = 0L
            var audioPtsOffsetUs = 0L
            var videoReadySinceNs = 0L

            fun encodeAligned(chunk: ShortArray, count: Int) {
                if (count <= 0) return
                val byteLen = count * 2
                val pcmBytes = ByteArray(byteLen)
                val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until count) {
                    val rawSample = chunk[i]
                    val boosted = if (abs(gainLinear - 1.0f) > 0.001f) {
                        (rawSample * gainLinear).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                    } else {
                        rawSample
                    }
                    bb.putShort(boosted)
                }

                if (wavStream != null) {
                    try {
                        wavStream.write(pcmBytes)
                        wavDataBytes += byteLen.toLong()
                    } catch (_: Exception) {
                    }
                }

                var offset = 0
                var stalls = 0
                while (offset < byteLen) {
                    val inIdx = try {
                        encoder.dequeueInputBuffer(10_000L)
                    } catch (_: Exception) {
                        -2
                    }
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx) ?: break
                        inBuf.clear()
                        // Sempre em quadros inteiros: um meio-quadro estéreo trocaria os canais dali em diante
                        val frameBytes = 2 * channels
                        val chunkBytes = (minOf(inBuf.remaining(), byteLen - offset) / frameBytes) * frameBytes
                        if (chunkBytes <= 0) {
                            encoder.queueInputBuffer(inIdx, 0, 0, audioPtsOffsetUs + (totalFramesEncoded * 1_000_000L) / sampleRate, 0)
                            break
                        }
                        inBuf.put(pcmBytes, offset, chunkBytes)

                        val ptsUs = audioPtsOffsetUs + (totalFramesEncoded * 1_000_000L) / sampleRate
                        encoder.queueInputBuffer(inIdx, 0, chunkBytes, ptsUs, 0)

                        totalFramesEncoded += (chunkBytes / 2) / channels
                        offset += chunkBytes
                        stalls = 0
                    } else if (inIdx == -2 || ++stalls > 50) {
                        break  // encoder morto ou travado (~0,5 s): não segura o dreno do motor
                    }
                }
            }

            fun feed(chunk: ShortArray, count: Int) {
                var start = 0
                if (dropSamplesRemaining > 0L) {
                    val drop = minOf(dropSamplesRemaining, count.toLong()).toInt()
                    dropSamplesRemaining -= drop
                    start = drop
                }
                if (start >= count) return
                if (start == 0) encodeAligned(chunk, count) else encodeAligned(chunk.copyOfRange(start, count), count - start)
            }

            fun decideAlignment(force: Boolean): Boolean {
                val v0 = firstVideoPtsMonoNs.get()
                val a0 = NativeAudioBridge.getRecordingStartTimeNanos()
                if (v0 != Long.MIN_VALUE && a0 > 0L) {
                    val deltaNs = v0 - a0
                    // Descontando o que a fila já descartou (câmera muito lenta): o que falta vira atraso
                    val deltaFrames = Math.round(deltaNs.toDouble() * sampleRate / 1e9) - trimmedSamples / channels
                    if (deltaFrames >= 0L) {
                        dropSamplesRemaining = deltaFrames * channels
                        audioPtsOffsetUs = 0L
                    } else {
                        // Áudio começou depois do 1º quadro: entra atrasado (máx. 2 s), sem cortar vídeo
                        dropSamplesRemaining = 0L
                        audioPtsOffsetUs = minOf(2_000_000L, (-deltaFrames * 1_000_000L) / sampleRate)
                        if (wavStream != null && audioPtsOffsetUs > 0L) {
                            val silenceBytes = ((audioPtsOffsetUs * sampleRate / 1_000_000L) * channels * 2L).toInt()
                            runCatching { wavStream.write(ByteArray(silenceBytes)); wavDataBytes += silenceBytes }
                        }
                    }
                    lastAvAlignInfo = "A/V por relógio: ${String.format(Locale.US, "%+.1f", deltaNs / 1e6)} ms"
                    return true
                }
                if (!force) return false
                // Sem timestamps confiáveis (aparelho antigo/OpenSL): comportamento anterior — o áudio
                // começa junto do 1º quadro e o que foi gerado antes é descartado.
                dropSamplesRemaining = pendingSamples
                audioPtsOffsetUs = 0L
                lastAvAlignInfo = "A/V estimado (sem timestamp do Android)"
                return true
            }

            while (!eosSent) {
                val pulledSamples = NativeAudioBridge.drainRecordingBuffer(drainShorts, drainShorts.size)

                if (pulledSamples > 0) {
                    if (!alignDecided) {
                        pendingChunks.addLast(drainShorts.copyOf(pulledSamples))
                        pendingSamples += pulledSamples
                        while (pendingSamples > maxPendingSamples && pendingChunks.isNotEmpty()) {
                            // Fila longa demais (câmera lenta para abrir): o mais antigo jamais será usado
                            val old = pendingChunks.removeFirst()
                            pendingSamples -= old.size
                            trimmedSamples += old.size
                        }
                    } else {
                        feed(drainShorts, pulledSamples)
                    }
                } else if (!isRecordingFlag.get() && !NativeAudioBridge.isRecording()) {
                    if (!alignDecided) {
                        alignDecided = decideAlignment(force = true)
                        while (pendingChunks.isNotEmpty()) {
                            val c = pendingChunks.removeFirst()
                            feed(c, c.size)
                        }
                        pendingSamples = 0L
                    }
                    val inIdx = try {
                        encoder.dequeueInputBuffer(10_000L)
                    } catch (_: Exception) {
                        -1
                    }
                    if (inIdx >= 0) {
                        val ptsUs = audioPtsOffsetUs + (totalFramesEncoded * 1_000_000L) / sampleRate
                        encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosSent = true
                    }
                } else {
                    Thread.sleep(5L)
                }

                if (!alignDecided && videoClockReady.get()) {
                    if (videoReadySinceNs == 0L) videoReadySinceNs = System.nanoTime()
                    val waitedMs = (System.nanoTime() - videoReadySinceNs) / 1_000_000L
                    if (decideAlignment(force = waitedMs >= 700L)) {
                        alignDecided = true
                        while (pendingChunks.isNotEmpty()) {
                            val c = pendingChunks.removeFirst()
                            feed(c, c.size)
                        }
                        pendingSamples = 0L
                    }
                }

                while (true) {
                    val outIdx = try {
                        encoder.dequeueOutputBuffer(bufferInfo, 0L)
                    } catch (_: Exception) {
                        -1
                    }
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        synchronized(muxerLock) {
                            cachedAudioOutputFormat = encoder.outputFormat
                            if (!muxerStarted.get()) {
                                audioTrackIndex = mediaMuxer?.addTrack(encoder.outputFormat) ?: -1
                                tryStartMuxerLocked()
                            }
                        }
                    } else if (outIdx >= 0) {
                        val encodedAudio = encoder.getOutputBuffer(outIdx)
                        if (encodedAudio != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
                            synchronized(muxerLock) {
                                val curPart = segmentIndex.get()
                                if (curPart != lastKnownPart) {
                                    lastKnownPart = curPart
                                    // Mesmo corte do vídeo (quadro-chave do bloco novo), não o 1º buffer de áudio
                                    segmentAudioBasePtsUs = segmentVideoBaseRelUs.get()
                                }
                                val relPts = bufferInfo.presentationTimeUs - segmentAudioBasePtsUs
                                if (relPts >= 0L) {
                                    bufferInfo.presentationTimeUs = relPts
                                    if (muxerStarted.get() && audioTrackIndex >= 0) {
                                        encodedAudio.position(bufferInfo.offset)
                                        encodedAudio.limit(bufferInfo.offset + bufferInfo.size)
                                        try {
                                            mediaMuxer?.writeSampleData(audioTrackIndex, encodedAudio, bufferInfo)
                                        } catch (_: Exception) {
                                        }
                                    }
                                }
                            }
                        }
                        try {
                            encoder.releaseOutputBuffer(outIdx, false)
                        } catch (_: Exception) {
                        }
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            break
                        }
                    } else {
                        break
                    }
                }

                val refStart = firstVideoFrameNano.get()
                if (refStart > 0L) {
                    val elapsedSec = ((System.nanoTime() - refStart) / 1_000_000_000L).toInt()
                    if (elapsedSec != lastReportedSec) {
                        lastReportedSec = elapsedSec
                        onElapsedSec(elapsedSec)

                        if (segmentEvery15MinEnabled && elapsedSec > 0) {
                            val bucket = elapsedSec / 900
                            if (bucket > lastSegmentTriggerBucket) {
                                lastSegmentTriggerBucket = bucket
                                segmentRotateRequested.set(true)
                            }
                        }
                    }
                }
            }

            if (wavStream != null && wavTarget != null) {
                openWav = null
                try {
                    wavStream.flush()
                    wavStream.close()
                    finalizeWavHeader(wavTarget, sampleRate, channels, wavDataBytes)
                } catch (_: Exception) {
                }
            }
          } catch (_: Throwable) {
          } finally {
            openWav?.let { (stream, file, bytes) ->
                runCatching { stream.flush(); stream.close() }
                runCatching { finalizeWavHeader(file, sampleRate, channels, bytes()) }
            }
          }
        }, "StageAudioVideoMuxThread").apply { start() }
    }

    /** Última decisão de alinhamento A/V (para diagnóstico na tela). */
    fun getLastAvAlignInfo(): String = lastAvAlignInfo

    private fun tryStartMuxerLocked() {
        if (!muxerStarted.get() && videoTrackIndex >= 0 && audioTrackIndex >= 0) {
            try {
                mediaMuxer?.start()
                muxerStarted.set(true)
            } catch (_: Exception) {
            }
        }
    }

    private fun cleanupRecordingResources(discardBrokenFile: Boolean) {
        try {
            videoEncoder?.stop()
            videoEncoder?.release()
        } catch (_: Exception) {
        }
        videoEncoder = null

        try {
            encoderInputSurface?.release()
        } catch (_: Exception) {
        }
        encoderInputSurface = null

        try {
            audioEncoder?.stop()
            audioEncoder?.release()
        } catch (_: Exception) {
        }
        audioEncoder = null

        synchronized(muxerLock) {
            finalizeCurrentMuxerOnly(discardBrokenFile)
        }
    }

    private fun closeCameraInternal() {
        isOpeningCamera = false
        try {
            captureSession?.close()
        } catch (_: Exception) {
        }
        captureSession = null

        try {
            cameraDevice?.close()
        } catch (_: Exception) {
        }
        cameraDevice = null
        openedCameraId = null
    }

    fun releaseAll() {
        cancelFlashPulse()
        if (isRecordingFlag.get()) {
            stopRecording {}
        }
        cameraHandler?.post { closeCameraInternal() }
        try {
            cameraThread?.quitSafely()
        } catch (_: Exception) {
        }
        cameraThread = null
        cameraHandler = null
        cameraExecutor = null
    }

    private fun computeOrientationHint(
        sensorOrientation: Int,
        displayRotationDegrees: Int,
        isFront: Boolean
    ): Int {
        return if (isFront) {
            (sensorOrientation + displayRotationDegrees) % 360
        } else {
            (sensorOrientation - displayRotationDegrees + 360) % 360
        }
    }

    private fun computeTargetBitrate(width: Int, height: Int, fps: Int, isHevc: Boolean): Int {
        val pixels = width * height
        val baseMbps = when {
            pixels >= 3840 * 2160 -> if (fps >= 50) 48 else 32
            pixels >= 1920 * 1080 -> if (fps >= 50) 20 else 14
            else -> if (fps >= 50) 10 else 7
        }
        val adjustedMbps = if (isHevc) (baseMbps * 0.72f).roundToInt() else baseMbps
        return adjustedMbps * 1_000_000
    }

    private fun writeWavHeader(fos: FileOutputStream, sampleRate: Int, channels: Int, dataLen: Long) {
        val byteRate = sampleRate.toLong() * channels * 2L
        val blockAlign = (channels * 2).toShort()
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36L + dataLen).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate.toInt())
            putShort(blockAlign)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataLen.toInt())
        }
        fos.write(buf.array())
    }

    private fun finalizeWavHeader(file: File, sampleRate: Int, channels: Int, totalDataBytes: Long) {
        RandomAccessFile(file, "rw").use { raf ->
            val byteRate = sampleRate.toLong() * channels * 2L
            val blockAlign = (channels * 2).toShort()
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt((36L + totalDataBytes).toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1)
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate.toInt())
                putShort(blockAlign)
                putShort(16)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(totalDataBytes.toInt())
            }
            raf.seek(0L)
            raf.write(header.array())
        }
    }
}

object StageVideoLibraryHelper {

    private fun readRealDurationMs(context: Context, uri: Uri, filePath: String?): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            if (!filePath.isNullOrBlank()) {
                retriever.setDataSource(filePath)
            } else {
                retriever.setDataSource(context, uri)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun listSavedVideos(context: Context): List<StageVideoItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<StageVideoItem>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED
            )
            val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Video.Media.IS_PENDING} = 0"
            val selectionArgs = arrayOf("%StageReaper%")
            val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

            try {
                context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "StageVid.mp4"
                        val rawDur = cursor.getLong(durCol)
                        val size = cursor.getLong(sizeCol)
                        val date = cursor.getLong(dateCol)
                        val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                        val realDur = if (rawDur > 0L) rawDur else readRealDurationMs(context, contentUri, null)

                        result.add(
                            StageVideoItem(
                                uri = contentUri,
                                displayName = name.substringBeforeLast('.'),
                                durationMs = realDur,
                                sizeBytes = size,
                                dateAddedSec = date,
                                isInternalFile = false
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "StageReaper")
        if (fallbackDir.exists()) {
            fallbackDir.listFiles { f -> f.isFile && f.extension.equals("mp4", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { file ->
                    val fileUri = Uri.fromFile(file)
                    result.add(
                        StageVideoItem(
                            uri = fileUri,
                            displayName = file.nameWithoutExtension,
                            durationMs = readRealDurationMs(context, fileUri, file.absolutePath),
                            sizeBytes = file.length(),
                            dateAddedSec = file.lastModified() / 1000L,
                            isInternalFile = true,
                            filePath = file.absolutePath
                        )
                    )
                }
        }

        result
    }

    suspend fun extractVideoThumbnail(context: Context, item: StageVideoItem): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                if (item.isInternalFile && !item.filePath.isNullOrBlank()) {
                    retriever.setDataSource(item.filePath)
                } else {
                    retriever.setDataSource(context, item.uri)
                }
                val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                frame?.asImageBitmap()
            } catch (_: Exception) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

    fun deleteVideo(context: Context, item: StageVideoItem): Boolean {
        return try {
            if (item.isInternalFile && !item.filePath.isNullOrBlank()) {
                File(item.filePath).delete()
            } else {
                context.contentResolver.delete(item.uri, null, null) > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    fun renameVideo(context: Context, item: StageVideoItem, newTitle: String): Boolean {
        val clean = newTitle.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.isBlank()) return false
        return try {
            if (item.isInternalFile && !item.filePath.isNullOrBlank()) {
                val oldFile = File(item.filePath)
                val target = File(oldFile.parentFile, "$clean.mp4")
                oldFile.renameTo(target)
            } else {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "$clean.mp4")
                }
                context.contentResolver.update(item.uri, values, null, null) > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    fun shareVideo(context: Context, item: StageVideoItem) {
        try {
            val shareUri = if (item.isInternalFile && !item.filePath.isNullOrBlank()) {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(item.filePath)
                )
            } else {
                item.uri
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Compartilhar vídeo"))
        } catch (_: Exception) {
        }
    }
}
