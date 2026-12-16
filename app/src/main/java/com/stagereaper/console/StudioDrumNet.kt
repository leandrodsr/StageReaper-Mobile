package com.stagereaper.console

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.ensureActive
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/**
 * v7.4.11 — Bateria por rede neural: ADTOF Frame_RNN (CNN + 3 BiGRU, 5 peças) sobre mono 44,1 kHz.
 *
 * Front-end e picos em C++ ([StudioTranscribeNative.adtofSpec] / [StudioTranscribeNative.adtofPeaks]); aqui só a
 * inferência em blocos (8/12/26 s conforme o perfil) com 2 s de contexto de cada lado (memória constante em músicas longas; a diferença para
 * a passada única ficou < 0,03 de ativação no banco de testes, sem mudar nenhum golpe detectado).
 */
object StudioDrumNet {
    const val BINS = 84
    const val CLASSES = 5
    private const val CONTEXT = 200

    /** Triplas (tempo s, tecla GM, ativação 0–1) ou null se o áudio não pôde ser lido. */
    suspend fun transcribe(session: OrtSession, path44k: String, sensitivity: Float = 1f,
                           progress: (Float) -> Unit = {}): FloatArray? {
        val act = activations(session, path44k, progress) ?: return null
        return StudioTranscribeNative.adtofPeaks(act, act.size / CLASSES, sensitivity)
    }

    /** V7.5: triplas + ativações (quadros × 5) — o Estúdio recalibra os pratos ([CymbalCalib]); o Palco não usa. */
    class Detailed(val triples: FloatArray, val act: FloatArray, val frames: Int)

    suspend fun transcribeDetailed(session: OrtSession, path44k: String, progress: (Float) -> Unit = {}): Detailed? {
        val act = activations(session, path44k, progress) ?: return null
        val frames = act.size / CLASSES
        return Detailed(StudioTranscribeNative.adtofPeaks(act, frames, 1f), act, frames)
    }

    private suspend fun activations(session: OrtSession, path44k: String, progress: (Float) -> Unit): FloatArray? {
        val spec = StudioTranscribeNative.adtofSpec(path44k)
        val frames = spec.size / BINS
        if (frames < 10) return null
        val act = FloatArray(frames * CLASSES)
        val input = session.inputNames.first()
        // v6.1: janela pelo perfil de desempenho (Leve 8 s, Equilibrado 12 s, Estúdio HD 26 s)
        val core = DevicePerformanceProfile.active.windowSec * 100
        var c0 = 0
        while (c0 < frames) {
            coroutineContext.ensureActive()
            val a = max(0, c0 - CONTEXT)
            val b = min(frames, c0 + core + CONTEXT + 8)
            val chunk = spec.copyOfRange(a * BINS, b * BINS)
            OnnxTensor.createTensor(StudioOnnx.env, FloatBuffer.wrap(chunk), longArrayOf(1, (b - a).toLong(), BINS.toLong(), 1)).use { t ->
                session.run(mapOf(input to t)).use { r ->
                    val out = (r.get(0) as OnnxTensor).floatBuffer
                    val got = out.remaining() / CLASSES
                    val end = min(min(frames, c0 + core), a + got)
                    for (f in c0 until end) {
                        val src = (f - a) * CLASSES
                        for (k in 0 until CLASSES) act[f * CLASSES + k] = out.get(src + k)
                    }
                }
            }
            c0 += core
            progress(min(1f, c0.toFloat() / frames))
        }
        return act
    }
}
