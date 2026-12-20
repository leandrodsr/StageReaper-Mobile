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
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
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
    private val abortRequested = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastDiskCheckNs = 0L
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
    // v7.3 (A/V do MP4): 1º quadro de vídeo (PTS do sensor + chegada) publicado pelo dreno do vídeo; o áudio decide o
    // alinhamento com ele. Base do segmento atual (µs desde o 1º quadro) para a troca de bloco de 15 min.
    private val firstVideoFrame = AtomicReference<AvFirstVideoFrame?>(null)
    private val segmentVideoBaseRelUs = AtomicLong(0L)
    @Volatile private var halSaysRealtime: Boolean = false
    @Volatile private var activeAvTrimMs: Int = 0
    @Volatile private var activeAvRoute: AvRoute = AvRoute.INTERNAL
    @Volatile private var activeFps: Int = 30
    private val frameCenters = AvFrameCenterLog()
    // Amostras que saíram dos encoders antes do muxer iniciar (o 1º quadro IDR não pode ser perdido)
    private val pendingSamples = ArrayList<AvPendingSample>()
    private var pendingBytes = 0L
    private val videoPtsGuard = MonotonicPts()
    private val audioPtsGuard = MonotonicPts()
    private var videoSamplesWritten = 0L
    private var audioSamplesWritten = 0L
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

    private val recordCaptureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: return
            val exposure = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
            val skew = result.get(CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW) ?: 0L
            frameCenters.put(ts, (exposure + skew) / 2L)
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

            // v7.3: gravando, guarda exposição + rolling shutter de cada quadro (centro do quadro para a sincronia A/V)
            session.setRepeatingRequest(builder.build(), if (activelyRecording) recordCaptureCallback else null, cameraHandler)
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
        // v7.3: arquivo só é publicado se o muxer iniciou, recebeu vídeo e fechou sem erro (gravação < 1 s, sem
        // quadro ou stop com falha = arquivo descartado, nunca um MP4 quebrado na Galeria)
        var complete = false
        try {
            if (muxerStarted.get()) {
                mediaMuxer?.stop()
                complete = videoSamplesWritten > 0L
            }
        } catch (_: Exception) {
            complete = false
        }
        try {
            mediaMuxer?.release()
        } catch (_: Exception) {
        }
        val discard = discardBrokenFile || !complete
        pendingSamples.clear()
        pendingBytes = 0L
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
                if (discard) {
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
        if (fallback != null && discard && fallback.exists()) {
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
                // v7.3 (auditoria Fase 2): sem quadros B — a saída fica em ordem de apresentação e o PTS estritamente
                // crescente do muxer (PR #18) é exato. Com B-frames (padrão de alguns HEVC) a ordem de decodificação
                // tem PTS fora de ordem e a guarda reescreveria os tempos.
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    setInteger(MediaFormat.KEY_PRIORITY, 0)
                }
            }

            videoEncoder = MediaCodec.createEncoderByType(videoMime).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoderInputSurface = createInputSurface()
                start()
            }

            // v7.3: a taxa do AAC segue quem CONDUZ a gravação (mesma regra do motor: entrada só se estiver ativa);
            // antes, "Entrada" ligada sem stream de entrada gravava amostras da saída rotuladas com a taxa da entrada
            val rawRate = if (config.includeInput && NativeAudioBridge.isInputStreamActive()) {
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
            firstVideoFrame.set(null)
            segmentVideoBaseRelUs.set(0L)
            lastAvAlignInfo = ""
            resetMuxerGuards()
            frameCenters.clear()
            // v7.3: a fonte declarada pela câmera só desempata; a base real é detectada no 1º quadro (AvClock)
            val tsSource = runCatching {
                cachedCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
            }.getOrNull()
            halSaysRealtime = tsSource == CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME
            activeFps = config.fps
            activeAvRoute = AvSyncPrefs.currentRoute(context)
            activeAvTrimMs = AvSyncPrefs.load(context, activeAvRoute, config.fps)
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
                drainVideoLoop()
            } catch (_: Throwable) {
            }
        }, "StageVideoDrainThread").apply { start() }
    }

    /** Dreno do encoder de vídeo: t = 0 no 1º quadro codificado (IDR), PTS relativo e estritamente crescente. */
    private fun drainVideoLoop() {
        val bufferInfo = MediaCodec.BufferInfo()
        val encoder = videoEncoder ?: return
        var firstPtsUs = -1L
        var originPtsUs = -1L
        while (true) {
            val outIdx = try {
                encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
            } catch (_: Exception) {
                break
            }
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized(muxerLock) {
                    cachedVideoOutputFormat = encoder.outputFormat
                    if (!muxerStarted.get() && videoTrackIndex < 0) {
                        videoTrackIndex = mediaMuxer?.addTrack(encoder.outputFormat) ?: -1
                        tryStartMuxerLocked()
                    }
                }
                continue
            }
            if (outIdx < 0) {
                if (!isRecordingFlag.get()) Thread.sleep(5L)
                continue
            }
            val data = encoder.getOutputBuffer(outIdx)
            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
            if (data != null && !isConfig && bufferInfo.size > 0) {
                val isKey = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                if (isKey && originPtsUs >= 0L && segmentRotateRequested.getAndSet(false) && isRecordingFlag.get()) {
                    if (rotateSegment(bufferInfo.presentationTimeUs - originPtsUs)) firstPtsUs = bufferInfo.presentationTimeUs
                }
                if (firstPtsUs < 0L) {
                    firstPtsUs = bufferInfo.presentationTimeUs
                    originPtsUs = firstPtsUs
                    onFirstEncodedVideoFrame(firstPtsUs)
                }
                bufferInfo.presentationTimeUs = (bufferInfo.presentationTimeUs - firstPtsUs).coerceAtLeast(0L)
                synchronized(muxerLock) { writeSampleLocked(true, data, bufferInfo) }
            }
            try {
                encoder.releaseOutputBuffer(outIdx, false)
            } catch (_: Exception) {
            }
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
        }
    }

    /** v7.3: 1º quadro codificado = marco zero do MP4. Guarda o PTS do sensor e os relógios no instante da chegada. */
    private fun onFirstEncodedVideoFrame(ptsUs: Long) {
        val nowMono = System.nanoTime()
        val nowBoot = SystemClock.elapsedRealtimeNanos()
        firstVideoFrameNano.set(nowMono)
        firstVideoFrame.set(AvFirstVideoFrame(ptsUs, nowMono, nowBoot))
        videoClockReady.set(true)
        if (firstFrameNotified.compareAndSet(false, true)) {
            postToMain { onFirstVideoFrameReady?.invoke() }
        }
    }

    /** Bloco novo de 15 min no quadro-chave: o áudio (mesma trava) recorta no mesmo instante. */
    private fun rotateSegment(relUs: Long): Boolean = synchronized(muxerLock) {
        val vFmt = cachedVideoOutputFormat
        val aFmt = cachedAudioOutputFormat
        if (vFmt == null || aFmt == null) return@synchronized false
        try {
            finalizeCurrentMuxerOnly(discardBrokenFile = false)
            // Base do bloco novo publicada ANTES do índice: o áudio recorta exatamente no quadro-chave
            segmentVideoBaseRelUs.set(relUs.coerceAtLeast(0L))
            val nextPart = segmentIndex.incrementAndGet()
            mediaMuxer = createMuxerForSegment(activeBaseFileName, nextPart, activeOrientationHint)
            videoTrackIndex = mediaMuxer?.addTrack(vFmt) ?: -1
            audioTrackIndex = mediaMuxer?.addTrack(aFmt) ?: -1
            tryStartMuxerLocked()
            onInfoMessage?.invoke("Bloco $nextPart iniciado (15 min)")
            true
        } catch (_: Exception) {
            isRecordingFlag.set(false)
            false
        }
    }

    /**
     * Escrita no muxer (com [muxerLock]). Antes do muxer iniciar, a amostra é copiada para a fila (o IDR inicial e o
     * áudio do t = 0 não se perdem). PTS sempre estritamente crescente por trilha (MPEG4Writer não aceita repetido).
     */
    private fun writeSampleLocked(video: Boolean, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        data.position(info.offset)
        data.limit(info.offset + info.size)
        val track = if (video) videoTrackIndex else audioTrackIndex
        if (!muxerStarted.get() || track < 0) {
            if (pendingBytes + info.size > AV_MAX_PENDING_BYTES) return
            val copy = ByteBuffer.allocateDirect(info.size)
            copy.put(data)
            copy.flip()
            val ci = MediaCodec.BufferInfo()
            ci.set(0, info.size, info.presentationTimeUs, info.flags)
            pendingSamples.add(AvPendingSample(video, copy, ci))
            pendingBytes += info.size
            return
        }
        val guard = if (video) videoPtsGuard else audioPtsGuard
        info.presentationTimeUs = guard.next(info.presentationTimeUs)
        try {
            mediaMuxer?.writeSampleData(track, data, info)
            if (video) videoSamplesWritten++ else audioSamplesWritten++
        } catch (e: Exception) {
            // V7.5 (auditoria C1): falha real de escrita (disco cheio, cartão removido) encerra limpo e avisa
            abortRecording(VideoDiskGuard.writeFailedMessage(e.message))
        }
    }

    /** Encerra a gravação uma única vez por take (fecha o MP4 no fluxo normal) e mostra [msg] na tela do Vídeo. */
    private fun abortRecording(msg: String) {
        if (!isRecordingFlag.get() || !abortRequested.compareAndSet(false, true)) return
        // sempre pela fila da thread principal: nunca dentro do muxerLock nem da thread que escreve o arquivo
        mainHandler.post {
            onError?.invoke(msg)
            stopRecording {}
        }
    }

    /** A cada ~2 s, com a gravação ativa: espaço livre abaixo de 300 MB encerra limpo antes de o disco acabar. */
    private fun guardDiskSpace() {
        val now = System.nanoTime()
        if (now - lastDiskCheckNs < VideoDiskGuard.CHECK_EVERY_NS) return
        lastDiskCheckNs = now
        val free = VideoDiskGuard.freeBytes(context.getExternalFilesDir(null) ?: context.filesDir)
        if (VideoDiskGuard.shouldStop(free)) abortRecording(VideoDiskGuard.lowSpaceMessage(free))
    }

    private fun flushPendingSamplesLocked() {
        if (!muxerStarted.get() || pendingSamples.isEmpty()) return
        val list = ArrayList(pendingSamples)
        pendingSamples.clear()
        pendingBytes = 0L
        for (p in list) writeSampleLocked(p.video, p.data, p.info)
    }

    private fun resetMuxerGuards() {
        abortRequested.set(false)
        lastDiskCheckNs = 0L
        synchronized(muxerLock) {
            pendingSamples.clear()
            pendingBytes = 0L
            videoPtsGuard.reset()
            audioPtsGuard.reset()
            videoSamplesWritten = 0L
            audioSamplesWritten = 0L
        }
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
            // o WAV separado é fechado (cabeçalho com o que foi gravado) em qualquer saída.
            val st = AvAudioThreadState(sampleRate, channels, audioGainDb)
            try {
                if (saveSeparateWav) openSeparateWav(st, baseName)
                val encoder = audioEncoder ?: return@Thread
                runAudioMuxLoop(st, encoder, onElapsedSec)
            } catch (_: Throwable) {
            } finally {
                closeSeparateWav(st)
            }
        }, "StageAudioVideoMuxThread").apply { start() }
    }

    private fun openSeparateWav(st: AvAudioThreadState, baseName: String) {
        try {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply { mkdirs() }
            val f = File(dir, "$baseName.wav")
            val fos = FileOutputStream(f)
            writeWavHeader(fos, st.sampleRate, st.channels, 0L)
            st.wavFile = f
            st.wavStream = fos
        } catch (_: Exception) {
            st.wavStream = null
        }
    }

    private fun closeSeparateWav(st: AvAudioThreadState) {
        val stream = st.wavStream ?: return
        val file = st.wavFile ?: return
        st.wavStream = null
        runCatching { stream.flush(); stream.close() }
        runCatching { finalizeWavHeader(file, st.sampleRate, st.channels, st.wavDataBytes) }
    }

    /**
     * Áudio do MP4: dreno do motor → fila até o 1º quadro de vídeo → descarte/atraso → correção de deriva → AAC.
     * O monitor ao vivo (fone) não passa por aqui: toda compensação vale só para o arquivo.
     */
    private fun runAudioMuxLoop(st: AvAudioThreadState, encoder: MediaCodec, onElapsedSec: (Int) -> Unit) {
        val feeder = AvAudioFeeder(st.sampleRate, st.channels) { data, count -> encodePcm(st, encoder, data, count) }
        val drainShorts = ShortArray(2048)
        val bufferInfo = MediaCodec.BufferInfo()
        var eosSent = false
        while (!eosSent) {
            val pulled = NativeAudioBridge.drainRecordingBuffer(drainShorts, drainShorts.size)
            if (pulled > 0) {
                if (st.firstDrainNs == 0L) {
                    st.firstDrainNs = System.nanoTime()
                    st.firstDrainFrames = (pulled / st.channels).toLong()
                }
                feeder.push(drainShorts, pulled)
                followHardwareClock(st, feeder)
                if (isRecordingFlag.get()) guardDiskSpace()
            } else if (!isRecordingFlag.get() && !NativeAudioBridge.isRecording()) {
                if (!feeder.decided) tryDecideAv(st, feeder, force = true)
                eosSent = queueAudioEos(st, encoder)
            } else {
                Thread.sleep(5L)
            }
            if (!feeder.decided && videoClockReady.get()) {
                if (st.videoReadySinceNs == 0L) st.videoReadySinceNs = System.nanoTime()
                val waitedMs = (System.nanoTime() - st.videoReadySinceNs) / 1_000_000L
                tryDecideAv(st, feeder, force = waitedMs >= 400L)
            }
            drainAudioEncoder(st, encoder, bufferInfo)
            reportElapsed(st, onElapsedSec)
        }
        // Resto do AAC (até o EOS, no máx. ~1 s) para o muxer
        var waits = 0
        while (!st.eosOut && waits++ < 100) {
            drainAudioEncoder(st, encoder, bufferInfo)
            if (!st.eosOut) Thread.sleep(10L)
        }
    }

    /**
     * Decide o alinhamento: início do vídeo (sensor → MONOTONIC, centro do quadro) × início do áudio (timestamp do
     * Oboe com checagem de sanidade pela chegada) + ajuste fino salvo para esta entrada/FPS.
     */
    private fun tryDecideAv(st: AvAudioThreadState, feeder: AvAudioFeeder, force: Boolean): Boolean {
        val first = firstVideoFrame.get() ?: return false
        // Sem nenhuma amostra ainda: espera (só decide "sem áudio" quando a gravação já parou)
        if (st.firstDrainNs == 0L && isRecordingFlag.get()) return false
        val tsA0 = NativeAudioBridge.getRecordingStartTimeNanos()
        if (tsA0 <= 0L && !force) return false
        val video = videoStartFor(first)
        val audio = if (st.firstDrainNs == 0L) {
            AvStart(video.ns, false, "sem áudio")
        } else {
            val upper = st.firstDrainNs - ((st.firstDrainFrames - 1L).coerceAtLeast(0L) * 1_000_000_000L) / st.sampleRate
            val clock = NativeAudioBridge.getAudioClockInfo()
            AvAligner.pickAudioStart(
                tsA0, upper, NativeAudioBridge.isRecordingDrivenByInput(),
                (clock.inputLatencyMs.coerceAtLeast(0f) * 1e6f).toLong(),
                (clock.outputLatencyMs.coerceAtLeast(0f) * 1e6f).toLong()
            )
        }
        val anchor = AvAligner.decide(video, audio, activeAvTrimMs, st.sampleRate, feeder.trimmedFrames)
        feeder.decide(anchor, driftEnabled = true)
        val info = String.format(
            Locale.US, "A/V %s · %d fps: %s, %s · início %+.1f ms · ajuste %+d ms",
            activeAvRoute.label, AvSyncPrefs.fpsSlot(activeFps), video.note, audio.note, anchor.skewMs, activeAvTrimMs
        )
        lastAvAlignInfo = info
        AvSyncDiagnostics.last = info
        return true
    }

    private fun videoStartFor(first: AvFirstVideoFrame): AvStart {
        val center = frameCenters.centerFor(first.ptsUs * 1000L)
        val frameNs = 1_000_000_000L / activeFps.coerceAtLeast(1)
        val s = AvAligner.pickVideoStart(
            first.ptsUs * 1000L, first.arrivalMonoNs, first.arrivalBootNs, halSaysRealtime, frameNs, center ?: 0L
        )
        val extra = if (center != null) String.format(Locale.US, " +%.1f ms centro", center / 1e6) else " (sem metadados)"
        return s.copy(note = s.note + extra)
    }

    /** Deriva: a cada ~100 ms compara a contagem de amostras com o relógio do hardware (timestamp do Oboe). */
    private fun followHardwareClock(st: AvAudioThreadState, feeder: AvAudioFeeder) {
        if (!feeder.decided) return
        val now = System.nanoTime()
        if (now - st.lastClockCheckNs < 100_000_000L) return
        st.lastClockCheckNs = now
        val lastFrame = feeder.inputFrames - 1L
        if (lastFrame < 0L) return
        val dropped = NativeAudioBridge.getRecordingDroppedSamples() / st.channels
        val t = NativeAudioBridge.getRecordingFrameTimeNanos(lastFrame + dropped)
        if (t > 0L) feeder.onClock(lastFrame, t)
    }

    /** PCM alinhado → ganho → WAV opcional → AAC. Nada é descartado em silêncio: travou, o PTS avança igual. */
    private fun encodePcm(st: AvAudioThreadState, encoder: MediaCodec, chunk: ShortArray, count: Int) {
        val pcm = pcmBytes(chunk, count, st.gainLinear)
        val wav = st.wavStream
        if (wav != null) {
            // v7.4 (varredura A/V): o WAV separado para no teto de 2 GB (~3 h) e no 1º erro de disco — antes cada bloco
            // seguinte tentava de novo e o arquivo ficava com bytes a mais que o cabeçalho; o MP4 segue gravando.
            if (st.wavDataBytes + pcm.size > WavFiles.MAX_DATA_BYTES) closeSeparateWav(st)
            else try {
                wav.write(pcm)
                st.wavDataBytes += pcm.size.toLong()
            } catch (_: Exception) {
                closeSeparateWav(st)
            }
        }
        val frameBytes = 2 * st.channels
        var offset = 0
        var stalls = 0
        while (offset < pcm.size) {
            val inIdx = try {
                encoder.dequeueInputBuffer(10_000L)
            } catch (_: Exception) {
                -2
            }
            if (inIdx >= 0) {
                val inBuf = encoder.getInputBuffer(inIdx) ?: break
                inBuf.clear()
                // Sempre em quadros inteiros: um meio-quadro estéreo trocaria os canais dali em diante
                val n = (minOf(inBuf.remaining(), pcm.size - offset) / frameBytes) * frameBytes
                if (n <= 0) {
                    encoder.queueInputBuffer(inIdx, 0, 0, st.ptsUs(), 0)
                    break
                }
                inBuf.put(pcm, offset, n)
                encoder.queueInputBuffer(inIdx, 0, n, st.ptsUs(), 0)
                st.framesEncoded += (n / frameBytes).toLong()
                offset += n
                stalls = 0
            } else if (inIdx == -2 || ++stalls > 300) {
                // Encoder morto/travado (~3 s): o tempo segue (lacuna no lugar de adiantar o resto do áudio)
                st.framesEncoded += ((pcm.size - offset) / frameBytes).toLong()
                break
            }
        }
    }

    private fun pcmBytes(chunk: ShortArray, count: Int, gain: Float): ByteArray {
        val out = ByteArray(count * 2)
        val bb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val boost = abs(gain - 1.0f) > 0.001f
        for (i in 0 until count) {
            val s = chunk[i]
            bb.putShort(
                if (boost) (s * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort() else s
            )
        }
        return out
    }

    private fun queueAudioEos(st: AvAudioThreadState, encoder: MediaCodec): Boolean {
        val inIdx = try {
            encoder.dequeueInputBuffer(10_000L)
        } catch (_: Exception) {
            return true
        }
        if (inIdx < 0) return false
        return try {
            encoder.queueInputBuffer(inIdx, 0, 0, st.ptsUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            true
        } catch (_: Exception) {
            true
        }
    }

    private fun drainAudioEncoder(st: AvAudioThreadState, encoder: MediaCodec, bufferInfo: MediaCodec.BufferInfo) {
        while (true) {
            val outIdx = try {
                encoder.dequeueOutputBuffer(bufferInfo, 0L)
            } catch (_: Exception) {
                return
            }
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized(muxerLock) {
                    cachedAudioOutputFormat = encoder.outputFormat
                    if (!muxerStarted.get() && audioTrackIndex < 0) {
                        audioTrackIndex = mediaMuxer?.addTrack(encoder.outputFormat) ?: -1
                        tryStartMuxerLocked()
                    }
                }
                continue
            }
            if (outIdx < 0) return
            val data = encoder.getOutputBuffer(outIdx)
            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
            if (data != null && !isConfig && bufferInfo.size > 0) writeAudioSample(st, data, bufferInfo)
            try {
                encoder.releaseOutputBuffer(outIdx, false)
            } catch (_: Exception) {
            }
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                st.eosOut = true
                return
            }
        }
    }

    private fun writeAudioSample(st: AvAudioThreadState, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        synchronized(muxerLock) {
            val part = segmentIndex.get()
            if (part != st.lastKnownPart) {
                st.lastKnownPart = part
                // Mesmo corte do vídeo (quadro-chave do bloco novo), não o 1º buffer de áudio
                st.segmentAudioBasePtsUs = segmentVideoBaseRelUs.get()
            }
            val rel = info.presentationTimeUs - st.segmentAudioBasePtsUs
            if (rel < 0L) return
            info.presentationTimeUs = rel
            writeSampleLocked(false, data, info)
        }
    }

    private fun reportElapsed(st: AvAudioThreadState, onElapsedSec: (Int) -> Unit) {
        val refStart = firstVideoFrameNano.get()
        if (refStart <= 0L) return
        val elapsedSec = ((System.nanoTime() - refStart) / 1_000_000_000L).toInt()
        if (elapsedSec == st.lastReportedSec) return
        st.lastReportedSec = elapsedSec
        onElapsedSec(elapsedSec)
        if (segmentEvery15MinEnabled && elapsedSec > 0) {
            val bucket = elapsedSec / 900
            if (bucket > st.lastSegmentTriggerBucket) {
                st.lastSegmentTriggerBucket = bucket
                segmentRotateRequested.set(true)
            }
        }
    }

    /** Última decisão de alinhamento A/V (para diagnóstico na tela). */
    fun getLastAvAlignInfo(): String = lastAvAlignInfo

    private fun tryStartMuxerLocked() {
        if (!muxerStarted.get() && videoTrackIndex >= 0 && audioTrackIndex >= 0) {
            try {
                mediaMuxer?.start()
                muxerStarted.set(true)
                videoPtsGuard.reset()
                audioPtsGuard.reset()
                videoSamplesWritten = 0L
                audioSamplesWritten = 0L
                flushPendingSamplesLocked()
            } catch (_: Exception) {
            }
        }
    }

    private fun cleanupRecordingResources(discardBrokenFile: Boolean) {
        // v7.3: stop e release separados — um stop que falha não pode impedir o release (codec preso)
        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null

        try {
            encoderInputSurface?.release()
        } catch (_: Exception) {
        }
        encoderInputSurface = null

        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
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

    /** v7.4 (varredura A/V): mesmo cabeçalho da cabine ([WavFiles]) — tamanho limitado, sem estouro do Int. */
    private fun finalizeWavHeader(file: File, sampleRate: Int, channels: Int, totalDataBytes: Long) {
        WavFiles.finalizeHeader(file, sampleRate, channels, totalDataBytes)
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
