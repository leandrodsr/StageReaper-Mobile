package com.stagereaper.console

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.TextureView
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
import kotlin.math.abs
import kotlin.math.max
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
    val stabilizationEnabled: Boolean
)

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

    fun loadTallyCornerOnly(context: Context, fallback: Boolean = false): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean("tally_corner", fallback)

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
        tallyCornerOnly: Boolean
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
            .putBoolean("tally_corner", tallyCornerOnly)
            .apply()
    }
}

class StageVideoController(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraExecutor: Executor? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var activeSurfaceTexture: SurfaceTexture? = null
    private var activePreviewSize: Size = Size(1920, 1080)
    private var cachedCharacteristics: CameraCharacteristics? = null

    private var currentLens: CameraLensDescriptor? = null
    private var desiredWidth: Int = 1920
    private var desiredHeight: Int = 1080
    private var currentZoomRatio: Float = 1.0f
    private var currentEvStep: Int = 0
    private var isAeAfLocked: Boolean = false
    private var isTorchOn: Boolean = false
    private var stabilizationOn: Boolean = true
    private var targetFps: Int = 30
    private var pausedByLifecycle: Boolean = false

    // Estado da gravação de vídeo + áudio
    private val isRecordingFlag = AtomicBoolean(false)
    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var mediaMuxer: MediaMuxer? = null
    private var muxerStarted = AtomicBoolean(false)
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private val muxerLock = Any()

    private var videoDrainThread: Thread? = null
    private var audioCaptureThread: Thread? = null
    private var activePfd: ParcelFileDescriptor? = null
    private var activeMediaStoreUri: Uri? = null
    private var activeFallbackFile: File? = null

    var onPreviewReady: ((previewWidth: Int, previewHeight: Int, sensorOrientation: Int, isFront: Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onStopClickAndVs: (() -> Unit)? = null

    private fun ensureCameraThread() {
        if (cameraThread == null || cameraThread?.isAlive != true) {
            val thread = HandlerThread("StageCameraThread").apply { start() }
            val handler = Handler(thread.looper)
            cameraThread = thread
            cameraHandler = handler
            cameraExecutor = Executor { command -> handler.post(command) }
        }
    }

    private fun isSurfaceTextureValid(tex: SurfaceTexture?): Boolean {
        if (tex == null) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !tex.isReleased
        } else {
            true
        }
    }

    fun isRecording(): Boolean = isRecordingFlag.get()

    /**
     * Aplica matriz de rotação e escala sem distorção no TextureView conforme a rotação da tela (em pé ou deitado).
     */
    fun applyPreviewTransform(textureView: TextureView, viewWidth: Int, viewHeight: Int, displayRotation: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val bufW = activePreviewSize.width.toFloat().coerceAtLeast(1f)
        val bufH = activePreviewSize.height.toFloat().coerceAtLeast(1f)

        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val bufferRect = RectF(0f, 0f, bufH, bufW)
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()

        if (displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270) {
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
            val scale = max(
                viewHeight.toFloat() / bufH,
                viewWidth.toFloat() / bufW
            )
            matrix.postScale(scale, scale, centerX, centerY)
            matrix.postRotate((90 * (displayRotation - 2)).toFloat(), centerX, centerY)
        } else {
            // Modo retrato (0° ou 180°): mantém proporção real centralizada (letterbox/fit sem achatar)
            val rotatedBufW = bufH
            val rotatedBufH = bufW
            val scaleX = rotatedBufW / viewWidth.toFloat()
            val scaleY = rotatedBufH / viewHeight.toFloat()
            val maxRatio = max(scaleX, scaleY)
            matrix.setScale(scaleX / maxRatio, scaleY / maxRatio, centerX, centerY)
            if (displayRotation == Surface.ROTATION_180) {
                matrix.postRotate(180f, centerX, centerY)
            }
        }

        if (currentLens?.isFront == true) {
            matrix.postScale(-1f, 1f, centerX, centerY)
        }

        textureView.setTransform(matrix)
    }

    @SuppressLint("MissingPermission")
    fun openCamera(
        lens: CameraLensDescriptor,
        surfaceTexture: SurfaceTexture,
        desiredWidth: Int,
        desiredHeight: Int,
        fps: Int,
        stabilization: Boolean
    ) {
        if (isRecordingFlag.get()) return
        if (!isSurfaceTextureValid(surfaceTexture)) return
        ensureCameraThread()

        val previousId = currentLens?.cameraId
        currentLens = lens
        this.desiredWidth = desiredWidth
        this.desiredHeight = desiredHeight
        targetFps = fps
        stabilizationOn = stabilization
        activeSurfaceTexture = surfaceTexture
        pausedByLifecycle = false

        if (previousId != lens.cameraId) {
            currentZoomRatio = if (lens.isFront) 1.0f else 1.0f.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
            currentEvStep = 0
            isAeAfLocked = false
            isTorchOn = false
        }

        val chars = try {
            cameraManager.getCameraCharacteristics(lens.cameraId)
        } catch (e: Exception) {
            onError?.invoke("Falha ao ler características da câmera: ${e.message}")
            return
        }
        cachedCharacteristics = chars

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawPreviewSizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
        activePreviewSize = lens.pickBestPreviewSize(desiredWidth, desiredHeight, rawPreviewSizes)

        closeCameraOnly()
        try {
            previewSurface?.release()
        } catch (_: Exception) {
        }
        previewSurface = null

        if (!isSurfaceTextureValid(surfaceTexture)) return
        try {
            surfaceTexture.setDefaultBufferSize(activePreviewSize.width, activePreviewSize.height)
            previewSurface = Surface(surfaceTexture)
        } catch (_: Exception) {
            return
        }

        try {
            cameraManager.openCamera(
                lens.cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (!isSurfaceTextureValid(activeSurfaceTexture)) {
                            try {
                                camera.close()
                            } catch (_: Exception) {
                            }
                            return
                        }
                        cameraDevice = camera
                        createSession(recordSurface = null)
                        onPreviewReady?.invoke(
                            activePreviewSize.width,
                            activePreviewSize.height,
                            lens.sensorOrientation,
                            lens.isFront
                        )
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        try {
                            camera.close()
                        } catch (_: Exception) {
                        }
                        if (cameraDevice == camera) cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        try {
                            camera.close()
                        } catch (_: Exception) {
                        }
                        if (cameraDevice == camera) cameraDevice = null
                        onError?.invoke("Erro de hardware na câmera (código $error)")
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            onError?.invoke("Não foi possível abrir a câmera: ${e.message}")
        }
    }

    fun onSurfaceDestroyed(destroyedSurface: SurfaceTexture) {
        if (activeSurfaceTexture == destroyedSurface) {
            activeSurfaceTexture = null
        }
        if (!isRecordingFlag.get()) {
            closeCameraOnly()
            try {
                previewSurface?.release()
            } catch (_: Exception) {
            }
            previewSurface = null
        }
    }

    fun pauseForBackground() {
        if (isRecordingFlag.get()) {
            stopRecording {}
        }
        pausedByLifecycle = true
        closeCameraOnly()
        try {
            previewSurface?.release()
        } catch (_: Exception) {
        }
        previewSurface = null
    }

    fun resumeFromBackground(surfaceTexture: SurfaceTexture?) {
        val lens = currentLens ?: return
        val tex = surfaceTexture ?: activeSurfaceTexture
        if (!isSurfaceTextureValid(tex)) return
        if (!pausedByLifecycle && cameraDevice != null && captureSession != null) return
        pausedByLifecycle = false
        openCamera(
            lens = lens,
            surfaceTexture = tex!!,
            desiredWidth = desiredWidth,
            desiredHeight = desiredHeight,
            fps = targetFps,
            stabilization = stabilizationOn
        )
    }

    private fun createSession(recordSurface: Surface?) {
        val device = cameraDevice ?: return
        val pSurface = previewSurface ?: return
        if (!pSurface.isValid || !isSurfaceTextureValid(activeSurfaceTexture)) return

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

    private fun pickBestSupportedFpsRange(desiredFps: Int): Range<Int>? {
        val chars = cachedCharacteristics ?: return null
        val ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList().orEmpty()
        if (ranges.isEmpty()) return null

        ranges.firstOrNull { it.lower == desiredFps && it.upper == desiredFps }?.let { return it }
        ranges.filter { it.upper == desiredFps }.maxByOrNull { it.lower }?.let { return it }
        return ranges.minByOrNull { abs(it.upper - desiredFps) * 10 - it.lower }
    }

    private fun updateRepeatingRequest(recordSurface: Surface? = encoderInputSurface) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val pSurface = previewSurface ?: return
        val lens = currentLens ?: return
        if (!pSurface.isValid) return

        try {
            val template = if (recordSurface != null && recordSurface.isValid) {
                CameraDevice.TEMPLATE_RECORD
            } else {
                CameraDevice.TEMPLATE_PREVIEW
            }

            val builder = device.createCaptureRequest(template).apply {
                addTarget(pSurface)
                if (recordSurface != null && recordSurface.isValid) {
                    addTarget(recordSurface)
                }

                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                )
                set(CaptureRequest.CONTROL_AE_LOCK, isAeAfLocked)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    set(CaptureRequest.CONTROL_AWB_LOCK, isAeAfLocked)
                }

                val safeEv = currentEvStep.coerceIn(lens.minEvStep, lens.maxEvStep)
                set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, safeEv)

                if (lens.hasFlash && !lens.isFront) {
                    set(
                        CaptureRequest.FLASH_MODE,
                        if (isTorchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                    )
                }

                if (stabilizationOn) {
                    if (lens.hasEis) {
                        set(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                        )
                    }
                    if (lens.hasOis) {
                        set(
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                        )
                    }
                } else {
                    set(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                    )
                    set(
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                    )
                }

                pickBestSupportedFpsRange(targetFps)?.let { fpsRange ->
                    set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                }

                val safeZoom = currentZoomRatio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    set(CaptureRequest.CONTROL_ZOOM_RATIO, safeZoom)
                } else if (safeZoom > 1.0f) {
                    val activeRect = cachedCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                    if (activeRect != null) {
                        val cropW = (activeRect.width() / safeZoom).roundToInt()
                        val cropH = (activeRect.height() / safeZoom).roundToInt()
                        val left = (activeRect.width() - cropW) / 2
                        val top = (activeRect.height() - cropH) / 2
                        set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
                    }
                }
            }

            session.setRepeatingRequest(builder.build(), null, cameraHandler)
        } catch (_: Exception) {
        }
    }

    fun setZoomRatio(ratio: Float) {
        val lens = currentLens ?: return
        currentZoomRatio = ratio.coerceIn(lens.minZoomRatio, lens.maxZoomRatio)
        updateRepeatingRequest()
    }

    fun getZoomRatio(): Float = currentZoomRatio

    fun setEvStep(step: Int) {
        val lens = currentLens ?: return
        currentEvStep = step.coerceIn(lens.minEvStep, lens.maxEvStep)
        updateRepeatingRequest()
    }

    fun setAeAfLocked(locked: Boolean) {
        isAeAfLocked = locked
        updateRepeatingRequest()
    }

    fun setTorchEnabled(enabled: Boolean) {
        val lens = currentLens ?: return
        if (!lens.hasFlash || lens.isFront) return
        isTorchOn = enabled
        updateRepeatingRequest()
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
        if (cameraDevice == null || previewSurface == null || !previewSurface!!.isValid) {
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

        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "StageVid_$stamp.mp4"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
                mediaMuxer = MediaMuxer(activePfd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                val moviesDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                    "StageReaper"
                ).apply { mkdirs() }
                val outFile = File(moviesDir, fileName)
                activeFallbackFile = outFile
                activeMediaStoreUri = null
                activePfd = null
                mediaMuxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }

            val orientationHint = computeOrientationHint(lens.sensorOrientation, displayRotationDegrees, lens.isFront)
            mediaMuxer?.setOrientationHint(orientationHint)

            val videoMime = if (config.useHevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
            val bitrate = computeTargetBitrate(config.width, config.height, config.fps, config.useHevc)
            val videoFormat = MediaFormat.createVideoFormat(videoMime, config.width, config.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, config.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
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
            muxerStarted.set(false)
            isRecordingFlag.set(true)

            NativeAudioBridge.startRecording(
                includeInput = config.includeInput,
                includeVs = config.includeVs,
                includeClick = config.includeClick,
                stereo = config.stereo
            )

            startVideoDrainThread()
            startAudioCaptureThread(
                stamp = stamp,
                sampleRate = sampleRate,
                channels = channels,
                saveSeparateWav = config.saveSeparateWav,
                onElapsedSec = onElapsedSec
            )

            createSession(recordSurface = encoderInputSurface)
            return true
        } catch (e: Exception) {
            cleanupRecordingResources(discardBrokenFile = true)
            onError?.invoke("Erro ao iniciar gravação de vídeo: ${e.message}")
            return false
        }
    }

    fun stopRecording(onFinished: () -> Unit) {
        if (!isRecordingFlag.getAndSet(false)) {
            onStopClickAndVs?.invoke()
            onFinished()
            return
        }

        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.stopRecording()
        }
        onStopClickAndVs?.invoke()

        createSession(recordSurface = null)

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

            cleanupRecordingResources(discardBrokenFile = false)
            onFinished()
        }.start()
    }

    private fun startVideoDrainThread() {
        videoDrainThread = Thread({
            val bufferInfo = MediaCodec.BufferInfo()
            val encoder = videoEncoder ?: return@Thread
            var firstVideoPtsUs = -1L
            var lastVideoPtsUs = -1L

            while (true) {
                val outIdx = try {
                    encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                } catch (_: Exception) {
                    break
                }

                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    synchronized(muxerLock) {
                        if (!muxerStarted.get()) {
                            videoTrackIndex = mediaMuxer?.addTrack(encoder.outputFormat) ?: -1
                            tryStartMuxerLocked()
                        }
                    }
                } else if (outIdx >= 0) {
                    val encodedData = encoder.getOutputBuffer(outIdx)
                    if (encodedData != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
                        if (firstVideoPtsUs < 0L) {
                            firstVideoPtsUs = bufferInfo.presentationTimeUs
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
        }, "StageVideoDrainThread").apply { start() }
    }

    private fun startAudioCaptureThread(
        stamp: String,
        sampleRate: Int,
        channels: Int,
        saveSeparateWav: Boolean,
        onElapsedSec: (Int) -> Unit
    ) {
        audioCaptureThread = Thread({
            val encoder = audioEncoder ?: return@Thread
            val bufferInfo = MediaCodec.BufferInfo()
            val drainShorts = ShortArray(2048)
            var totalFramesEncoded = 0L
            val startNano = System.nanoTime()
            var lastReportedSec = -1
            var eosSent = false

            var wavFile: File? = null
            var wavFos: FileOutputStream? = null
            var wavDataBytes = 0L
            if (saveSeparateWav) {
                try {
                    val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply { mkdirs() }
                    wavFile = File(dir, "StageVid_$stamp.wav")
                    wavFos = FileOutputStream(wavFile)
                    writeWavHeader(wavFos, sampleRate, channels, 0L)
                } catch (_: Exception) {
                    wavFos = null
                }
            }

            while (!eosSent) {
                val pulledSamples = NativeAudioBridge.drainRecordingBuffer(drainShorts, drainShorts.size)

                if (pulledSamples > 0) {
                    val byteLen = pulledSamples * 2
                    val pcmBytes = ByteArray(byteLen)
                    val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until pulledSamples) {
                        bb.putShort(drainShorts[i])
                    }

                    if (wavFos != null) {
                        try {
                            wavFos.write(pcmBytes)
                            wavDataBytes += byteLen.toLong()
                        } catch (_: Exception) {
                        }
                    }

                    var offset = 0
                    while (offset < byteLen) {
                        val inIdx = try {
                            encoder.dequeueInputBuffer(10_000L)
                        } catch (_: Exception) {
                            -1
                        }
                        if (inIdx >= 0) {
                            val inBuf = encoder.getInputBuffer(inIdx) ?: break
                            inBuf.clear()
                            val chunk = minOf(inBuf.remaining(), byteLen - offset)
                            inBuf.put(pcmBytes, offset, chunk)

                            val ptsUs = (totalFramesEncoded * 1_000_000L) / sampleRate
                            encoder.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)

                            val chunkFrames = (chunk / 2) / channels
                            totalFramesEncoded += chunkFrames
                            offset += chunk
                        } else {
                            break
                        }
                    }
                } else if (!isRecordingFlag.get() && !NativeAudioBridge.isRecording()) {
                    val inIdx = try {
                        encoder.dequeueInputBuffer(10_000L)
                    } catch (_: Exception) {
                        -1
                    }
                    if (inIdx >= 0) {
                        val ptsUs = (totalFramesEncoded * 1_000_000L) / sampleRate
                        encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosSent = true
                    }
                } else {
                    Thread.sleep(8L)
                }

                while (true) {
                    val outIdx = try {
                        encoder.dequeueOutputBuffer(bufferInfo, 0L)
                    } catch (_: Exception) {
                        -1
                    }
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        synchronized(muxerLock) {
                            if (!muxerStarted.get()) {
                                audioTrackIndex = mediaMuxer?.addTrack(encoder.outputFormat) ?: -1
                                tryStartMuxerLocked()
                            }
                        }
                    } else if (outIdx >= 0) {
                        val encodedAudio = encoder.getOutputBuffer(outIdx)
                        if (encodedAudio != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
                            synchronized(muxerLock) {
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

                val elapsedSec = ((System.nanoTime() - startNano) / 1_000_000_000L).toInt()
                if (elapsedSec != lastReportedSec) {
                    lastReportedSec = elapsedSec
                    onElapsedSec(elapsedSec)
                }
            }

            if (wavFos != null && wavFile != null) {
                try {
                    wavFos.flush()
                    wavFos.close()
                    finalizeWavHeader(wavFile, sampleRate, channels, wavDataBytes)
                } catch (_: Exception) {
                }
            }
        }, "StageAudioVideoMuxThread").apply { start() }
    }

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
        }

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

    private fun closeCameraOnly() {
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
    }

    fun releaseAll() {
        if (isRecordingFlag.get()) {
            stopRecording {}
        }
        closeCameraOnly()
        try {
            previewSurface?.release()
        } catch (_: Exception) {
        }
        previewSurface = null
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
