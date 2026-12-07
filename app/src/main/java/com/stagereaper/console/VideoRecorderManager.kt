package com.stagereaper.console

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VideoRecorderManager(private val context: Context) {

    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var camera: Camera? = null

    var isFrontCamera: Boolean = false
        private set

    var isTorchOn: Boolean = false
        private set

    var isRecordingVideo: Boolean = false
        private set

    private var rawVideoFile: File? = null
    private var linkedWavFile: File? = null

    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean = isFrontCamera,
        useUhd4k: Boolean = false,
        onReady: (Boolean, String) -> Unit
    ) {
        isFrontCamera = useFrontCamera
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)

        cameraProviderFuture.addListener({
            try {
                val provider = cameraProviderFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val qualitySelector = if (useUhd4k) {
                    QualitySelector.fromOrderedList(listOf(Quality.UHD, Quality.FHD, Quality.HD))
                } else {
                    QualitySelector.fromOrderedList(listOf(Quality.FHD, Quality.HD))
                }

                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .build()

                videoCapture = VideoCapture.withOutput(recorder)

                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    videoCapture
                )
                isTorchOn = false
                onReady(true, if (useFrontCamera) "Câmera Frontal Pronta" else "Câmera Traseira Pronta")
            } catch (e: Exception) {
                onReady(false, "Erro ao iniciar câmera: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun toggleTorch(): Boolean {
        val cam = camera ?: return false
        if (!cam.cameraInfo.hasFlashUnit()) return false
        isTorchOn = !isTorchOn
        cam.cameraControl.enableTorch(isTorchOn)
        return isTorchOn
    }

    @SuppressLint("MissingPermission")
    fun startSynchronizedVideoRecording(
        songTitle: String,
        wavAudioFile: File?,
        onStatusChanged: (Boolean, String) -> Unit,
        onFinishedMuxed: (File?) -> Unit
    ) {
        val capture = videoCapture ?: run {
            onStatusChanged(false, "Câmera não inicializada")
            return
        }
        if (isRecordingVideo) return

        val dir = getVideosOutputDir()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val safeTitle = songTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "StageTake" }

        val tempVideo = File(dir, "RAW_${safeTitle}_$stamp.mp4")
        rawVideoFile = tempVideo
        linkedWavFile = wavAudioFile

        val outputOptions = FileOutputOptions.Builder(tempVideo).build()

        // Grava vídeo sem o microfone embutido do celular quando houver WAV da mesa/interface
        val pendingRecording = capture.output.prepareRecording(context, outputOptions)

        activeRecording = pendingRecording.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    isRecordingVideo = true
                    onStatusChanged(true, "Gravando Vídeo + Áudio Mesa 48kHz")
                }
                is VideoRecordEvent.Finalize -> {
                    isRecordingVideo = false
                    if (event.hasError()) {
                        onStatusChanged(false, "Erro na gravação: ${event.cause?.message ?: event.error}")
                        onFinishedMuxed(null)
                    } else {
                        val finalOut = File(dir, "StageReaper_${safeTitle}_$stamp.mp4")
                        val wav = linkedWavFile
                        if (wav != null && wav.exists() && wav.length() > 44L) {
                            onStatusChanged(false, "Sincronizando áudio da mesa no MP4...")
                            Thread {
                                val ok = muxVideoAndWavToMp4(tempVideo, wav, finalOut)
                                if (ok && finalOut.exists()) {
                                    tempVideo.delete()
                                    onFinishedMuxed(finalOut)
                                } else {
                                    tempVideo.renameTo(finalOut)
                                    onFinishedMuxed(finalOut)
                                }
                            }.start()
                        } else {
                            tempVideo.renameTo(finalOut)
                            onFinishedMuxed(finalOut)
                        }
                    }
                }
            }
        }
    }

    fun stopVideoRecording() {
        try {
            activeRecording?.stop()
            activeRecording = null
        } catch (_: Exception) {
        }
    }

    fun release() {
        stopVideoRecording()
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
    }

    fun getVideosOutputDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, "StageReaperVideos").apply { if (!exists()) mkdirs() }
    }

    /**
     * Codifica o WAV PCM 16-bit 48kHz do Oboe em AAC-LC e faz o muxing com a trilha de vídeo MP4.
     */
    private fun muxVideoAndWavToMp4(videoFile: File, wavFile: File, outputFile: File): Boolean {
        // v7.0 (auditoria 7.5): codificador, extrator, muxer e o WAV são liberados no finally — antes, qualquer exceção
        // no meio (amostra de vídeo > 1 MB, codec recusando buffer) deixava o MediaCodec preso até o processo morrer.
        var wavInput: FileInputStream? = null
        var encoder: MediaCodec? = null
        var encoderStarted = false
        var extractor: android.media.MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        return try {
            val wav = FileInputStream(wavFile).also { wavInput = it }
            val header = ByteArray(44)
            if (wav.read(header) < 44) return false
            val channels = (header[22].toInt() and 0xFF) or ((header[23].toInt() and 0xFF) shl 8)
            val sampleRate = (header[24].toInt() and 0xFF) or
                    ((header[25].toInt() and 0xFF) shl 8) or
                    ((header[26].toInt() and 0xFF) shl 16) or
                    ((header[27].toInt() and 0xFF) shl 24)

            val safeChannels = if (channels in 1..2) channels else 2
            val safeRate = if (sampleRate > 8000) sampleRate else 48000

            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, safeRate, safeChannels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 256000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }

            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also { encoder = it }
            enc.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            encoderStarted = true

            val ext = android.media.MediaExtractor().also { extractor = it }
            ext.setDataSource(videoFile.absolutePath)
            var videoTrackIndex = -1
            for (i in 0 until ext.trackCount) {
                val fmt = ext.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    break
                }
            }
            if (videoTrackIndex < 0) return false

            ext.selectTrack(videoTrackIndex)
            val videoFormat = ext.getTrackFormat(videoTrackIndex)

            val mux = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val muxVideoTrack = mux.addTrack(videoFormat)
            var muxAudioTrack = -1

            val bufferInfo = MediaCodec.BufferInfo()
            val pcmChunk = ByteArray(4096)
            var inputDone = false
            var encoderDone = false
            var totalSamplesEncoded = 0L

            while (!encoderDone) {
                if (!inputDone) {
                    val inIdx = enc.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val inBuf = enc.getInputBuffer(inIdx)
                        inBuf?.clear()
                        val bytesRead = wav.read(pcmChunk)
                        if (bytesRead <= 0) {
                            enc.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            inBuf?.put(pcmChunk, 0, bytesRead)
                            val ptsUs = (totalSamplesEncoded * 1_000_000L) / safeRate
                            val framesRead = bytesRead / (2 * safeChannels)
                            totalSamplesEncoded += framesRead
                            enc.queueInputBuffer(inIdx, 0, bytesRead, ptsUs, 0)
                        }
                    }
                }

                val outIdx = enc.dequeueOutputBuffer(bufferInfo, 5000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    muxAudioTrack = mux.addTrack(enc.outputFormat)
                    mux.start()
                    muxerStarted = true

                    // Copia todos os frames de vídeo para o muxer (buffer do tamanho máximo declarado; quadros-chave em
                    // 4K passam de 1 MB e o readSampleData recusava o buffer fixo antigo)
                    val maxSample = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                        videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
                    val videoBuf = ByteBuffer.allocate(maxOf(maxSample, 4 * 1024 * 1024))
                    val videoInfo = MediaCodec.BufferInfo()
                    while (true) {
                        val sampleSize = ext.readSampleData(videoBuf, 0)
                        if (sampleSize < 0) break
                        videoInfo.offset = 0
                        videoInfo.size = sampleSize
                        videoInfo.presentationTimeUs = ext.sampleTime
                        videoInfo.flags = ext.sampleFlags
                        mux.writeSampleData(muxVideoTrack, videoBuf, videoInfo)
                        ext.advance()
                    }
                } else if (outIdx >= 0) {
                    val encodedData = enc.getOutputBuffer(outIdx)
                    if (encodedData != null && muxerStarted && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        mux.writeSampleData(muxAudioTrack, encodedData, bufferInfo)
                    }
                    enc.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        encoderDone = true
                    }
                }
            }

            if (muxerStarted) {
                mux.stop()
                muxerStarted = false
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { wavInput?.close() }
            runCatching { extractor?.release() }
            runCatching { if (encoderStarted) encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }
}
