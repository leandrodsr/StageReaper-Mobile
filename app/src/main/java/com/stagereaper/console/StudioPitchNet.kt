package com.stagereaper.console

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.ensureActive
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/**
 * v6.1 — Voz/melodia por f0 neural: PESTO (Riou et al.; exportação ONNX com o front-end CQT dentro do grafo, 16 kHz,
 * um quadro a cada 10 ms). A saída monofônica passa pelo decodificador em C++ ([StudioTranscribeNative.f0Notes]):
 * mediana de 150 ms contra vibrato, Viterbi em semitons (portamento não picota), notas ≥ 120 ms e respiros < 80 ms
 * fundidos. Bancada oficial: voz do Kiss F1 0,080 → 0,093; melodia do Spring Yard Zone 0,260 → 0,354.
 */
object StudioPitchNet {
    private const val SR = 16000
    private const val HOP = 160
    private const val CONTEXT_FRAMES = 100

    /** Quádruplas (início s, fim s, midi, confiança) ou null se o áudio não pôde ser lido. */
    suspend fun transcribeVoice(session: OrtSession, path22k: String, progress: (Float) -> Unit = {}): FloatArray? {
        val (hz, conf) = f0(session, path22k, progress) ?: return null
        return StudioTranscribeNative.f0Notes(hz, conf, 0.4f, 40, 84, 0.12f, 0.08f, 15, 6f, false)
    }

    /** v6.4: f0 (Hz) e confiança por quadro de 10 ms — usado também nos bends/vibrato da guitarra. */
    suspend fun f0(session: OrtSession, path22k: String, progress: (Float) -> Unit = {}): Pair<FloatArray, FloatArray>? {
        val audio22 = StudioTranscriber.readF32Public(path22k)
        if (audio22.size < 22050) return null
        val x = StudioTranscribeNative.resample(audio22, 22050, SR)
        if (x.isEmpty()) return null
        val frames = x.size / HOP + 1
        val hz = FloatArray(frames)
        val conf = FloatArray(frames)
        // Janela do perfil, com teto de 12 s: o CQT do PESTO cresce rápido (26 s → ~625 MB na bancada; 12 s → ~135 MB)
        val step = minOf(DevicePerformanceProfile.active.windowSec, 12) * 100
        val input = session.inputNames.first()
        var f = 0
        while (f < frames) {
            coroutineContext.ensureActive()
            val a = max(0, f - CONTEXT_FRAMES)
            val b = min(frames, f + step + CONTEXT_FRAMES)
            val s0 = a * HOP
            val s1 = min(x.size, b * HOP)
            if (s1 - s0 < HOP * 4) break
            val chunk = x.copyOfRange(s0, s1)
            OnnxTensor.createTensor(StudioOnnx.env, FloatBuffer.wrap(chunk), longArrayOf(1, chunk.size.toLong())).use { t ->
                session.run(mapOf(input to t)).use { r ->
                    val p = (r.get(0) as OnnxTensor).floatBuffer
                    val c = (r.get(1) as OnnxTensor).floatBuffer
                    val got = p.remaining()
                    val end = min(frames, f + step)
                    for (k in f until end) {
                        val src = k - a
                        if (src >= got) break
                        hz[k] = p.get(src)
                        conf[k] = c.get(src)
                    }
                }
            }
            f += step
            progress(min(1f, f.toFloat() / frames))
        }
        return hz to conf
    }
}
