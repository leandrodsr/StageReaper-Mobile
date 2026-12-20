package com.stagereaper.console

import ai.onnxruntime.OnnxTensor
import android.content.Context
import kotlinx.coroutines.ensureActive
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext

/**
 * v6.5 — Transkun V2 (Yujia Yan, Frank Cwitkowitz, Zhiyao Duan; semi-CRF neural, MIT) como motor OPCIONAL da pista
 * de Teclado, para piano acústico/elétrico. ONNX de TuesdayCrowd/transkun-onnx, publicado em pacote único no Release
 * `models-v6` (`transkun_v2.pack` = "TKN2" + tamanho + ONNX + freq2mels + janelas).
 *
 * Cadeia: stem 22,05 kHz → 44,1 kHz (o mel do Transkun vai só até 8 kHz) → segmentos de 16 s com salto de 8 s →
 * front-end C++ ([StudioTranscribeNative.transkunFeatures]) → `transkun.onnx` (S [T, T, 90]) → Viterbi semi-CRF
 * ([TranskunViterbi]) → cada segmento fica com as notas que começam na sua metade central.
 *
 * Bancada v6.5 (piano com gabarito exato — baixo, sax e polysynth do gabarito do Spring tocados num piano GM, 60 s):
 * Transkun F1 0,913 × HPSS + Basic Pitch 0,540. Piano real (Fairy Tail, 149 s): ~1× tempo real na bancada x86 de
 * 2 núcleos; Basic Pitch 20× mais rápido. Pico de ~2 GB por segmento de 16 s (segmentos de 8 s caem para F1 0,50),
 * por isso só no Estúdio HD. Fica fora do pré-ajuste: o Teclado continua no Basic Pitch (synths/órgãos).
 */
object StudioTranskun {
    private const val PACK = "transkun_v2.pack"
    private const val ONNX = "transkun_v2.onnx"
    private const val FS = 44100
    private const val HOP = 1024
    private const val SEG = 16 * FS
    private const val SEG_HOP = 8 * FS
    private const val MELS = 229
    private const val BINS = 2049
    private const val WINS = 6
    private const val WIN = 4096

    class Note(val start: Double, val end: Double, val pitch: Int)

    private class FrontEnd(val onnx: File, val freq2mels: FloatArray, val windows: FloatArray)
    @Volatile private var fe: FrontEnd? = null

    /** Separa o pacote baixado (uma vez) em ONNX + constantes do front-end. */
    private fun frontEnd(context: Context): FrontEnd {
        fe?.let { return it }
        val pack = StudioModelStore.file(context, StudioModelStore.Pack.TRANSKUN)
        val onnx = File(pack.parentFile, ONNX)
        DataInputStream(FileInputStream(pack).buffered(1 shl 20)).use { inp ->
            val magic = ByteArray(4).also { inp.readFully(it) }
            check(String(magic, Charsets.US_ASCII) == "TKN2") { "Pacote do Transkun inválido." }
            val lenLe = ByteArray(4).also { inp.readFully(it) }
            val len = ByteBuffer.wrap(lenLe).order(ByteOrder.LITTLE_ENDIAN).int
            if (!onnx.isFile || onnx.length() != len.toLong()) {
                val tmp = File(onnx.parentFile, "$ONNX.tmp")
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(1 shl 20)
                    var left = len
                    while (left > 0) { val n = inp.read(buf, 0, minOf(buf.size, left)); check(n > 0); out.write(buf, 0, n); left -= n }
                }
                check(tmp.renameTo(onnx) || (onnx.delete() && tmp.renameTo(onnx))) { "Falha ao preparar o Transkun." }
            } else {
                var skip = len.toLong()
                while (skip > 0) { val s = inp.skip(skip); check(s > 0); skip -= s }
            }
            fun floats(n: Int): FloatArray {
                val b = ByteArray(n * 4).also { inp.readFully(it) }
                val out = FloatArray(n)
                ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out)
                return out
            }
            return FrontEnd(onnx, floats(BINS * MELS), floats(WINS * WIN)).also { fe = it }
        }
    }

    suspend fun transcribe(context: Context, accel: StudioAccel, path22k: String, progress: (Float) -> Unit = {}): List<Note> {
        val front = frontEnd(context)
        val a = StudioTranscribeNative.resample(StudioTranscriber.readF32Public(path22k), 22050, FS)
        if (a.isEmpty()) return emptyList()
        val starts = ArrayList<Int>()
        var s0 = 0
        while (true) { starts.add(s0); if (s0 + SEG >= a.size) break; s0 += SEG_HOP }
        val out = ArrayList<Note>()
        StudioOnnx.open(null, front.onnx.absolutePath, accel).use { sess ->
            for ((i, st) in starts.withIndex()) {
                coroutineContext.ensureActive()
                StageThermal.cooldown(context)   // V7.5 (auditoria C7): Transkun respeita o calor (pico ~2 GB/segmento)
                val seg = a.copyOfRange(st, minOf(a.size, st + SEG))
                val feat = StudioTranscribeNative.transkunFeatures(seg, front.freq2mels, front.windows)
                val t = feat.size / (MELS * WINS)
                if (t < 2) continue
                OnnxTensor.createTensor(StudioOnnx.env, FloatBuffer.wrap(feat), longArrayOf(1, t.toLong(), MELS.toLong(), WINS.toLong())).use { x ->
                    sess.session.run(mapOf("featuresBatch" to x), setOf("S")).use { res ->
                        val sT = res.get(0) as OnnxTensor
                        val shape = sT.info.shape
                        val tt = shape[0].toInt()
                        val k = shape[2].toInt()
                        val iv = TranskunViterbi.decode(sT.floatBuffer, tt, k)
                        val lo = if (i == 0) 0.0 else 4.0
                        val hi = if (i == starts.lastIndex) Double.MAX_VALUE else 12.0
                        for ((track, b, e) in iv) {
                            if (track < 2) continue   // 0 = pedal de sustentação, 1 = pedal suave
                            val t0 = b.toDouble() * HOP / FS
                            val t1 = maxOf(e.toDouble() * HOP / FS, t0 + 0.03)
                            if (t0 >= lo && t0 < hi) out.add(Note(st.toDouble() / FS + t0, st.toDouble() / FS + t1, 21 + track - 2))
                        }
                    }
                }
                progress((i + 1f) / starts.size)
            }
        }
        return out.sortedBy { it.start }
    }
}

/**
 * Viterbi semi-CRF do Transkun (`viterbiBackward`): por pista, conjunto de intervalos [b, e] sem sobreposição que
 * maximiza a soma de S[e, b, pista]; quadro sem nota vale 0. Todas as pistas andam juntas (leitura contígua de S).
 * Conferido na bancada contra os fixtures ref3c (real 66×66×90, sintético e com início forçado) do pacote.
 */
object TranskunViterbi {
    /** S em [e][b][k] achatado; devolve (pista, b, e) em ordem de pista e tempo. [forced]: primeiro quadro permitido por pista. */
    fun decode(s: FloatBuffer, t: Int, k: Int, forced: IntArray? = null): List<Triple<Int, Int, Int>> {
        val v = DoubleArray((t + 1) * k) { Double.NEGATIVE_INFINITY }
        val arg = IntArray((t + 1) * k) { -1 }
        for (j in 0 until k) v[(forced?.get(j) ?: 0) * k + j] = 0.0
        val best = DoubleArray(k)
        val bestB = IntArray(k)
        for (e in 0 until t) {
            java.util.Arrays.fill(best, Double.NEGATIVE_INFINITY)
            java.util.Arrays.fill(bestB, -1)
            val rowE = e.toLong() * t * k
            for (b in 0..e) {
                val base = (rowE + b.toLong() * k).toInt()
                val vb = b * k
                for (j in 0 until k) {
                    if (forced != null && b < forced[j]) continue
                    val c = v[vb + j] + s.get(base + j)
                    if (c > best[j]) { best[j] = c; bestB[j] = b }
                }
            }
            val ve = e * k
            val vn = (e + 1) * k
            for (j in 0 until k) {
                if (forced != null && e + 1 <= forced[j]) continue   // antes do início forçado: fica o valor inicial
                val skip = v[ve + j]
                if (skip >= best[j]) { v[vn + j] = skip; arg[vn + j] = -1 } else { v[vn + j] = best[j]; arg[vn + j] = bestB[j] }
            }
        }
        val out = ArrayList<Triple<Int, Int, Int>>()
        for (j in 0 until k) {
            val st = forced?.get(j) ?: 0
            val iv = ArrayList<Triple<Int, Int, Int>>()
            var e = t
            while (e > st) {
                val b = arg[e * k + j]
                if (b < 0) e -= 1 else { iv.add(Triple(j, b, e - 1)); e = b }
            }
            out.addAll(iv.asReversed())
        }
        return out
    }
}
