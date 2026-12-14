package com.stagereaper.console

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * v7.4 — grade rítmica neural com o Beat This! (Foscarin, Schlüter & Widmer, ISMIR 2024; CPJKU/JKU Linz, MIT).
 *
 * Bancada (04/12/2026, erro médio dos ataques da bateria até a semicolcheia, 0,25 = aleatório):
 *  • A Vila (gravação sem clique rígido): .beatmap 0,232 → Beat This! 0,081 (mesmo BPM, fase travada);
 *  • Creatures of the Night: 0,130 × 0,116 (empate técnico — continua o .beatmap);
 *  • Spring Yard Zone (shuffle eletrônico): o Beat This! oscila de pulso (CV 0,25) e é descartado.
 * Por isso a escolha é automática, música a música, pelo encaixe nos ataques reais.
 */
/**
 * v6.3 — trava de oitava do BPM: a grade neural só vale na mesma oitava do `.beatmap` v5 validado (±15%).
 * Meio-tempo (×0,5) ganha as batidas do meio; tempo dobrado (×2) fica com uma batida sim, outra não (a fase com mais
 * ativação de Tempo 1); qualquer outra razão (×1,5, ×3, grade instável) é rejeitada.
 *
 * Bancada (recortes de 20 s): A Vila — Beat This! 69,8 BPM × .beatmap 140,1 (razão 0,498): sem a trava a grade em
 * meio-tempo ficava a 1,5% de vencer (erro 0,086 × limite 0,085); Spring Yard Zone — 333 BPM instável (razão 3,3);
 * Kiss — 120,0 × 121,4 (mesma oitava, nada muda).
 */
object BpmOctaveLock {
    const val TOLERANCE = 0.15

    enum class Fold(val label: String) { SAME("mesma oitava"), DOUBLED("meio-tempo → batidas do meio"), HALVED("tempo dobrado → 1 sim, 1 não"), REJECTED("fora da oitava") }

    class Result(val beats: DoubleArray?, val fold: Fold, val ratio: Double)

    fun medianInterval(beats: DoubleArray): Double {
        if (beats.size < 2) return 0.0
        val iv = DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }.sortedArray()
        return iv[iv.size / 2]
    }

    /** [phaseScore]: força de Tempo 1 de cada batida (escolhe a fase ao dividir por 2). */
    fun fold(beats: DoubleArray, refBpm: Double, phaseScore: (Int) -> Double = { 0.0 }): Result {
        val med = medianInterval(beats)
        if (beats.size < 4 || med <= 0.0 || refBpm <= 0.0) return Result(beats, Fold.SAME, 1.0)
        val ratio = (60.0 / med) / refBpm
        fun near(k: Double) = kotlin.math.abs(ratio / k - 1.0) <= TOLERANCE
        return when {
            near(1.0) -> Result(beats, Fold.SAME, ratio)
            near(0.5) -> {
                val out = DoubleArray(beats.size * 2 - 1)
                for (i in beats.indices) {
                    out[2 * i] = beats[i]
                    if (i + 1 < beats.size) out[2 * i + 1] = 0.5 * (beats[i] + beats[i + 1])
                }
                Result(out, Fold.DOUBLED, ratio)
            }
            near(2.0) -> {
                var s0 = 0.0
                var s1 = 0.0
                for (i in beats.indices) if (i % 2 == 0) s0 += phaseScore(i) else s1 += phaseScore(i)
                val phase = if (s1 > s0) 1 else 0
                Result(DoubleArray((beats.size - phase + 1) / 2) { beats[phase + 2 * it] }, Fold.HALVED, ratio)
            }
            else -> Result(null, Fold.REJECTED, ratio)
        }
    }
}

object StudioBeatGrid {
    private const val CHUNK = 1500
    private const val BORDER = 6
    private const val MELS = 128
    private const val FPS = 50.0

    class Neural(
        val beatSec: DoubleArray,
        val bpm: Double,
        val meter: Int,
        val downbeatIndex: Int,
        val stable: Boolean,
        val json: String,
        /** v6.3: resultado da trava de oitava (null = sem .beatmap de referência). */
        val octave: BpmOctaveLock.Result? = null,
        /** v7.4: batidas refeitas no pulso dominante / descartadas de outro nível métrico (StudioBeatRefine). */
        val filled: Int = 0,
        val dropped: Int = 0
    )

    /** [refBpm]: BPM do `.beatmap` v5 validado (null = sem referência, sem trava de oitava). */
    suspend fun detect(session: OrtSession, mix22kPath: String, refBpm: Double? = null): Neural? {
        val mel = StudioTranscribeNative.beatThisMel(mix22kPath)
        val frames = mel.size / MELS
        if (frames < 400) return null
        val beat = FloatArray(frames) { -1000f }
        val down = FloatArray(frames) { -1000f }
        // Janelas de 30 s com borda de 6 quadros (split_piece + "keep_first" do Beat This!)
        val starts = ArrayList<Int>()
        var st = -BORDER
        while (st < frames - BORDER) { starts.add(st); st += CHUNK - 2 * BORDER }
        if (frames > CHUNK - 2 * BORDER) starts[starts.lastIndex] = frames - (CHUNK - BORDER)
        val buf = ByteBuffer.allocateDirect(CHUNK * MELS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val preds = ArrayList<Triple<Int, FloatArray, FloatArray>>()
        val input = session.inputNames.first()
        for (s0 in starts) {
            coroutineContext.ensureActive()
            val left = maxOf(0, -s0)
            val from = maxOf(s0, 0)
            val to = minOf(s0 + CHUNK, frames)
            buf.clear()
            repeat(left * MELS) { buf.put(0f) }
            buf.put(mel, from * MELS, (to - from) * MELS)
            while (buf.position() < CHUNK * MELS) buf.put(0f)
            buf.flip()
            val used = left + (to - from) + maxOf(0, minOf(BORDER, s0 + CHUNK - frames))
            OnnxTensor.createTensor(StudioOnnx.env, buf, longArrayOf(1, CHUNK.toLong(), MELS.toLong())).use { t ->
                session.run(mapOf(input to t)).use { r ->
                    val b = (r.get("beat").get() as OnnxTensor).floatBuffer
                    val d = (r.get("downbeat").get() as OnnxTensor).floatBuffer
                    val bb = FloatArray(used)
                    val dd = FloatArray(used)
                    b.get(bb, 0, used)
                    d.get(dd, 0, used)
                    preds.add(Triple(s0, bb, dd))
                }
            }
        }
        for ((s0, b, d) in preds.asReversed()) {
            for (i in BORDER until b.size - BORDER) {
                val t = s0 + i
                if (t in 0 until frames) { beat[t] = b[i]; down[t] = d[i] }
            }
        }
        val rawPeaks = StudioTranscribeNative.beatThisPeaks(beat)
        if (rawPeaks.size < 16) return null

        // v7.6.1: pico falso (80 ms antes da batida, no meio-tempo do Kamelot) sai ANTES do preenchimento — senão vira
        // batida a mais e o Tempo 1 escorrega 1 tempo (122–209 s). NED/Kiss/Spring: grade final idêntica (bancada).
        val peaks = dropSpurious(rawPeaks)
        // Preenche lacunas inteiras (breaks em que a rede não marca batidas): k intervalos médios → k-1 batidas
        val med0 = median(DoubleArray(peaks.size - 1) { peaks[it + 1] - peaks[it] })
        val filled = ArrayList<Double>(peaks.size + 64)
        filled.add(peaks[0])
        for (i in 1 until peaks.size) {
            val a = peaks[i - 1]
            val b = peaks[i]
            val k = ((b - a) / med0).roundToInt()
            if (k >= 2 && abs((b - a) / k - med0) < 0.15 * med0) for (j in 1 until k) filled.add(a + (b - a) * j / k)
            filled.add(b)
        }
        // v6.3: trava de oitava contra o .beatmap (antes de medir estabilidade, compasso e Tempo 1)
        var octave: BpmOctaveLock.Result? = null
        var beats = filled.toDoubleArray()
        if (refBpm != null && refBpm > 0.0) {
            val r = BpmOctaveLock.fold(beats, refBpm) { i ->
                val f = (beats[i] * FPS).roundToInt().coerceIn(0, frames - 1)
                1.0 / (1.0 + exp(-down[f].toDouble()))
            }
            octave = r
            beats = r.beats ?: return Neural(beats, 60.0 / median(DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }),
                4, 0, false, "", r)
        }
        // v7.4: troca de nível métrico refeita no pulso dominante, quantização de 20 ms e latência (StudioBeatRefine)
        val refined = StudioBeatRefine.refine(beats)
        beats = refined.beats
        val iv = DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }
        val med = median(iv)
        val core = iv.filter { it > 0.5 * med && it < 1.5 * med }
        val mean = core.average()
        val cv = sqrt(core.sumOf { (it - mean) * (it - mean) } / core.size.coerceAtLeast(1)) / mean
        val outliers = 1.0 - core.size.toDouble() / iv.size
        val stable = cv < 0.15 && outliers < 0.1

        // Compasso (4 ou 3) e fase do Tempo 1 pela ativação de downbeat nas batidas
        val dv = DoubleArray(beats.size) { i ->
            val f = (beats[i] * FPS).roundToInt().coerceIn(0, frames - 1)
            1.0 / (1.0 + exp(-down[f].toDouble()))
        }
        val dMean = dv.average()
        var bestScore = Double.NEGATIVE_INFINITY
        var meter = 4
        var phase = 0
        for (m in intArrayOf(4, 3)) {
            for (p in 0 until m) {
                var sum = 0.0
                var n = 0
                var i = p
                while (i < dv.size) { sum += dv[i]; n++; i += m }
                val sc = sum / n.coerceAtLeast(1) - dMean
                // 3/4 só ganha com folga (o 4/4 é o caso comum e o erro custa caro na partitura)
                val better = if (m == 3) sc > bestScore * 1.05 + 1e-9 else sc > bestScore
                if (better) { bestScore = sc; meter = m; phase = p }
            }
        }
        val bpm = 60.0 / (if (refined.period > 0.0) refined.period else med)
        val json = JSONObject().apply {
            put("version", BeatMapPayload.CURRENT_VERSION)
            put("sampleRate", 48000)
            put("source", "auto")
            put("neuralModel", "beat_this_final0")
            put("primaryBpm", bpm)
            put("primaryTimeSigNumerator", meter)
            put("primaryTimeSigDenominator", 4)
            put("rhythmicConfidenceHigh", true)
            put("gridAnchorSample", (beats[0] * 48000).toLong())
            put("downbeatSample", (beats[phase] * 48000).toLong())
            put("firstBeatSample", (beats[phase] * 48000).toLong())
            put("beatFrames", JSONArray().apply { for (b in beats) put(floor(b * 48000.0)) })
        }.toString()
        return Neural(beats, bpm, meter, phase, stable, json, octave, refined.filled, refined.dropped)
    }

    /** Erro médio normalizado dos ataques até a semicolcheia mais próxima da grade (v7.5: mesma conta do Palco). */
    fun fitError(onsetsSec: DoubleArray, beatSec: DoubleArray): Double = StudioBeatRefine.fitError(onsetsSec, beatSec)

    private fun median(v: DoubleArray): Double {
        if (v.isEmpty()) return 0.5
        val s = v.sortedArray()
        return s[s.size / 2]
    }

    /**
     * v7.6.1: remove picos falsos (intervalo < 35% do mediano). Do par colado sai o pico que deixa o vizinho mais perto
     * de um número inteiro de batidas (port 1:1 de `tools/transcribe-lab/v76`).
     */
    internal fun dropSpurious(peaks: DoubleArray): DoubleArray {
        if (peaks.size < 4) return peaks
        val med0 = median(DoubleArray(peaks.size - 1) { peaks[it + 1] - peaks[it] })
        if (med0 <= 0.0) return peaks
        val p = peaks.toMutableList()
        var i = 1
        while (i < p.size - 1) {
            if (p[i + 1] - p[i] < 0.35 * med0) {
                val ea = offInteger((p[i + 1] - p[i - 1]) / med0)
                val eb = if (i + 2 < p.size) offInteger((p[i + 2] - p[i]) / med0) else 9.0
                p.removeAt(if (ea <= eb) i else i + 1)
                continue
            }
            i++
        }
        return p.toDoubleArray()
    }

    private fun offInteger(x: Double): Double = abs(x - Math.rint(x))
}
