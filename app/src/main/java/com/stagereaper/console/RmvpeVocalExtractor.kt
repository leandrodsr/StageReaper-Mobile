package com.stagereaper.console

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.ensureActive
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext

/**
 * v7.3 — RMVPE Pro (Wei, Cao, Dan, Chen 2023; implementação RVC-Project, MIT): altura da voz em stem de voz isolado.
 * Download opcional (~181 MB FP16, Release `models-v7`); nunca embutido no APK.
 *
 * Cadeia (idêntica à bancada `tools/transcribe-lab/v73`): 16 kHz mono float32 → mel 128 HTK em C++
 * ([StudioTranscribeNative.rmvpeMel], hop 10 ms) → rede em blocos de 14,72 s (46 × 320 ms) com 0,48 s de contexto de
 * cada lado (bloco de 1.568 quadros = 49 × 32, a U-Net exige múltiplo de 32) → saliência de 360 bins (20 cents a partir
 * de 32,70 Hz) decodificada em C++ pela média ponderada de 9 bins → mesmo decodificador de notas do PESTO.
 *
 * Bancada (Kiss, stem de voz do HTDemucs HD × melodia do karaokê): F1 de notas 0,129 (PESTO calibrado) → 0,137; altura
 * certa por quadro 0,254 → 0,280. Na melodia instrumental (stem Outros do Spring) o RMVPE perde (0,338 → 0,207): por
 * isso ele só substitui o PESTO quando a pista é o stem de VOZ isolado.
 */
object RmvpeVocalExtractor {
    private const val SR = 16000
    const val MELS = 128
    const val BINS = 360
    const val CORE_FRAMES = 1472
    const val CONTEXT_FRAMES = 48
    const val THRESHOLD = 0.2f

    /** Um bloco: quadros [a0, b0) entram na rede; [core0, core1) são aproveitados. */
    data class Chunk(val a0: Int, val b0: Int, val core0: Int, val core1: Int) {
        val length: Int get() = b0 - a0
        /** Comprimento enviado à rede: múltiplo de 32 (o fim da música é completado com zeros, como no RVC). */
        val padded: Int get() = (length + 31) / 32 * 32
    }

    /** Blocos que cobrem [0, frames) sem buraco nem sobreposição dos núcleos. */
    fun chunkPlan(frames: Int): List<Chunk> {
        val out = ArrayList<Chunk>()
        var c = 0
        while (c < frames) {
            val c1 = minOf(frames, c + CORE_FRAMES)
            out.add(Chunk(maxOf(0, c - CONTEXT_FRAMES), minOf(frames, c1 + CONTEXT_FRAMES), c, c1))
            c = c1
        }
        return out
    }

    /** Quádruplas (início s, fim s, midi, confiança) ou null se o áudio não pôde ser lido. */
    suspend fun transcribeVoice(session: OrtSession, path22k: String, progress: (Float) -> Unit = {},
                                curve: ((FloatArray) -> Unit)? = null): FloatArray? {
        val (hz, conf) = f0(session, path22k, progress) ?: return null
        curve?.invoke(TxF0Curve.cents(hz, conf, THRESHOLD))
        return StudioTranscribeNative.f0Notes(hz, conf, THRESHOLD, 40, 84, 0.12f, 0.08f, 15, 6f, false, 0)
    }

    /** f0 (Hz) e confiança a cada 10 ms. */
    suspend fun f0(session: OrtSession, path22k: String, progress: (Float) -> Unit = {}): Pair<FloatArray, FloatArray>? {
        val audio22 = StudioTranscriber.readF32Public(path22k)
        if (audio22.size < 22050) return null
        val x = StudioTranscribeNative.resample(audio22, 22050, SR)
        if (x.isEmpty()) return null
        val mel = StudioTranscribeNative.rmvpeMel(x)
        val frames = mel.size / MELS
        if (frames <= 0) return null
        val hz = FloatArray(frames)
        val conf = FloatArray(frames)
        val input = session.inputNames.first()
        val plan = chunkPlan(frames)
        plan.forEachIndexed { i, ch ->
            coroutineContext.ensureActive()
            runChunk(session, input, mel, frames, ch, hz, conf)
            progress((i + 1).toFloat() / plan.size)
        }
        return hz to conf
    }

    private fun runChunk(session: OrtSession, input: String, mel: FloatArray, frames: Int, ch: Chunk, hz: FloatArray, conf: FloatArray) {
        val l = ch.padded
        val buf = FloatArray(MELS * l)
        for (m in 0 until MELS) System.arraycopy(mel, m * frames + ch.a0, buf, m * l, ch.length)
        OnnxTensor.createTensor(StudioOnnx.env, FloatBuffer.wrap(buf), longArrayOf(1, MELS.toLong(), l.toLong())).use { t ->
            session.run(mapOf(input to t)).use { r ->
                val out = (r.get(0) as OnnxTensor).floatBuffer
                val n = ch.core1 - ch.core0
                val sal = FloatArray(n * BINS)
                out.position((ch.core0 - ch.a0) * BINS)
                out.get(sal, 0, minOf(sal.size, out.remaining()))
                val dec = StudioTranscribeNative.rmvpeDecode(sal, n)
                if (dec.size == 2 * n) {
                    System.arraycopy(dec, 0, hz, ch.core0, n)
                    System.arraycopy(dec, n, conf, ch.core0, n)
                }
            }
        }
    }
}
