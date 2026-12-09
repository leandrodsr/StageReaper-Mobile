package com.stagereaper.console

import android.media.MediaCodec
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/*
 * v7.3 (Aba Vídeo): tipos de apoio da gravação MP4 sincronizada (StageVideoController).
 */

/** Teto da fila de amostras codificadas antes do muxer iniciar (≈ 10 s de 4K). */
internal const val AV_MAX_PENDING_BYTES = 64L * 1024L * 1024L

/** 1º quadro codificado: PTS do sensor (µs) e os dois relógios no instante em que saiu do encoder. */
internal data class AvFirstVideoFrame(val ptsUs: Long, val arrivalMonoNs: Long, val arrivalBootNs: Long)

/** Amostra codificada guardada até o muxer iniciar. */
internal class AvPendingSample(val video: Boolean, val data: ByteBuffer, val info: MediaCodec.BufferInfo)

/**
 * Exposição + rolling shutter dos últimos quadros (TotalCaptureResult), pelo timestamp do sensor. Achar o quadro do
 * encoder aqui prova que o PTS do vídeo É o timestamp do sensor e dá o centro do quadro.
 */
internal class AvFrameCenterLog(private val capacity: Int = 256) {
    private val ts = LongArray(capacity)
    private val center = LongArray(capacity)
    private var count = 0
    private var next = 0

    @Synchronized
    fun put(sensorNs: Long, centerOffsetNs: Long) {
        ts[next] = sensorNs
        center[next] = centerOffsetNs
        next = (next + 1) % capacity
        if (count < capacity) count++
    }

    /** Centro do quadro cujo timestamp bate com [frameNs] (tolerância de 1 µs: o PTS do encoder é em µs). */
    @Synchronized
    fun centerFor(frameNs: Long): Long? {
        for (i in 0 until count) {
            if (kotlin.math.abs(ts[i] - frameNs) < 1_000L) return center[i]
        }
        return null
    }

    @Synchronized
    fun clear() {
        count = 0
        next = 0
    }
}

/** Estado da thread de áudio do MP4 (fora do método: cada passo vira um método curto no DEX). */
internal class AvAudioThreadState(val sampleRate: Int, val channels: Int, audioGainDb: Int) {
    val gainLinear: Float = if (audioGainDb != 0) Math.pow(10.0, audioGainDb / 20.0).toFloat() else 1.0f
    var framesEncoded = 0L
    var segmentAudioBasePtsUs = 0L
    var lastKnownPart = 1
    var lastReportedSec = -1
    var lastSegmentTriggerBucket = 0
    var firstDrainNs = 0L
    var firstDrainFrames = 0L
    var videoReadySinceNs = 0L
    var lastClockCheckNs = 0L
    var eosOut = false
    var wavFile: File? = null
    var wavStream: FileOutputStream? = null
    var wavDataBytes = 0L

    /** PTS do próximo quadro entregue ao AAC: contagem exata de amostras desde o t = 0. */
    fun ptsUs(): Long = framesEncoded * 1_000_000L / sampleRate
}
