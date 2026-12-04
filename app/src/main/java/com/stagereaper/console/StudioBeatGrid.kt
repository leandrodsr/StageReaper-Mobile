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
        val json: String
    )

    suspend fun detect(session: OrtSession, mix22kPath: String): Neural? {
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
        val peaks = StudioTranscribeNative.beatThisPeaks(beat)
        if (peaks.size < 16) return null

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
        val beats = filled.toDoubleArray()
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
        val bpm = 60.0 / med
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
        return Neural(beats, bpm, meter, phase, stable, json)
    }

    /** Erro médio normalizado dos ataques até a semicolcheia mais próxima da grade (0 = perfeito, 0,25 = aleatório). */
    fun fitError(onsetsSec: DoubleArray, beatSec: DoubleArray): Double {
        if (beatSec.size < 2 || onsetsSec.isEmpty()) return 0.25
        var sum = 0.0
        var n = 0
        for (t in onsetsSec) {
            if (t <= beatSec[0] || t >= beatSec[beatSec.size - 1]) continue
            var lo = 0
            var hi = beatSec.size - 1
            while (hi - lo > 1) {
                val mid = (lo + hi) ushr 1
                if (beatSec[mid] <= t) lo = mid else hi = mid
            }
            val q = lo + (t - beatSec[lo]) / (beatSec[hi] - beatSec[lo])
            sum += abs(q * 4 - Math.rint(q * 4))
            n++
        }
        return if (n == 0) 0.25 else sum / n
    }

    private fun median(v: DoubleArray): Double {
        if (v.isEmpty()) return 0.5
        val s = v.sortedArray()
        return s[s.size / 2]
    }
}
