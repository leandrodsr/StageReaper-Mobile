package com.stagereaper.console

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * v7.4 — refinamento da grade do Beat This! (puro, testado na JVM; réplica de tools/transcribe-lab/v74/refine74.py).
 *
 * Achados no áudio real (Galaxy S25 + bancada):
 *  1. **Troca de nível métrico.** No Nothing Ever Dies (146,0 BPM com clique) a rede passa a marcar o pulso ternário
 *     (214 BPM, 3 batidas a cada 2) entre 135 s e 225 s. Com isso a grade era "instável" (CV 0,18), o app caía no
 *     `.beatmap` fixo de 142,9 BPM e a partitura atrasava 15 batidas até o fim. A fase da pulsação dominante continua
 *     do outro lado da seção: aqui a seção é refeita no pulso dominante (+172 batidas, −256 do outro nível) e a grade
 *     fica estável (CV 0,008), 146,00 BPM.
 *  2. **Quantização de 20 ms (50 fps).** Reta local (±8 batidas) em cada trecho contínuo: precisão abaixo do
 *     quadro, sem achatar variação real de andamento (cada trecho tem a própria reta).
 *  3. **Latência.** O pico do Beat This! sai depois do ataque; o encaixe nos ataques do próprio app fica melhor com
 *     −10 ms (Kiss 0,117 → 0,106; Nothing Ever Dies 0,150 → 0,092).
 * Andamento que muda de verdade (lacuna que não fecha em número inteiro de batidas) mantém as batidas originais.
 */
object StudioBeatRefine {
    const val LATENCY_SEC = 0.010
    /** Intervalo a ±12% do período dominante = mesma pulsação. */
    const val RUN_TOL = 0.12
    const val MIN_RUN_INTERVALS = 4
    const val LOCAL_HALF = 8

    class Result(val beats: DoubleArray, val filled: Int, val dropped: Int, val period: Double)

    fun refine(beats: DoubleArray, latencySec: Double = LATENCY_SEC): Result {
        if (beats.size < 8) return Result(DoubleArray(beats.size) { beats[it] - latencySec }, 0, 0, dominantPeriod(beats))
        val p = dominantPeriod(beats)
        val runs = runsOf(beats, p)
        if (runs.isEmpty()) return Result(DoubleArray(beats.size) { beats[it] - latencySec }, 0, 0, p)
        val out = ArrayList<Double>(beats.size + 64)
        for (k in 0 until runs[0].first) out.add(beats[k])
        var filled = 0
        var dropped = 0
        var prev: IntRange? = null
        var lastOut = Double.NaN
        for (r in runs) {
            val seg = localFit(beats, r.first, r.last)
            if (prev != null) {
                val per = 0.5 * (runPeriod(beats, prev.first, prev.last) + runPeriod(beats, r.first, r.last))
                val gap = seg[0] - lastOut
                val k = (gap / per).roundToInt()
                val inner = beats.count { it > lastOut + 1e-9 && it < seg[0] - 1e-9 }
                if (k >= 1 && abs(gap / per - k) < 0.25 && abs(gap / k / per - 1.0) < 0.02) {
                    // fase contínua: a lacuna (break ou outro nível métrico) vira k−1 batidas do pulso dominante
                    for (j in 1 until k) out.add(lastOut + gap * j / k)
                    filled += k - 1
                    dropped += inner
                } else {
                    // andamento mudou de verdade: as batidas originais da lacuna ficam
                    for (b in beats) if (b > lastOut + 1e-9 && b < seg[0] - 1e-9) out.add(b)
                }
            }
            for (v in seg) out.add(v)
            lastOut = seg[seg.size - 1]
            prev = r
        }
        for (k in runs[runs.size - 1].last + 1 until beats.size) out.add(beats[k])
        val sorted = out.sorted()
        val clean = ArrayList<Double>(sorted.size)
        for (v in sorted) if (clean.isEmpty() || v - clean[clean.size - 1] > 1e-6) clean.add(v)
        return Result(DoubleArray(clean.size) { clean[it] - latencySec }, filled, dropped, p)
    }

    /**
     * v7.5 — regra ÚNICA de escolha da grade (Estúdio e Palco): a grade neural vence a do motor com encaixe 25% melhor
     * quando é estável (ou quando o `.beatmap` é só reserva), ou com 40% de folga em qualquer caso.
     */
    fun useNeural(stable: Boolean, mapIsFallback: Boolean, errNeural: Double, errMap: Double): Boolean =
        (stable && (mapIsFallback || errNeural < 0.75 * errMap)) || errNeural < 0.6 * errMap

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

    /** Média dos intervalos a ±12% da mediana (o "pulso" da música). */
    fun dominantPeriod(beats: DoubleArray): Double {
        if (beats.size < 2) return 0.5
        val iv = DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }
        val med = iv.sortedArray()[iv.size / 2]
        val core = iv.filter { abs(it / med - 1.0) < RUN_TOL }
        return if (core.isEmpty()) med else core.average()
    }

    /** Trechos de batidas consecutivas (índices inclusivos) com intervalo no pulso dominante, ≥ 4 intervalos. */
    fun runsOf(beats: DoubleArray, period: Double): List<IntRange> {
        val out = ArrayList<IntRange>()
        var s = -1
        for (i in 0 until beats.size - 1) {
            val ok = abs((beats[i + 1] - beats[i]) / period - 1.0) <= RUN_TOL
            if (ok && s < 0) s = i
            if (!ok && s >= 0) { if (i - s >= MIN_RUN_INTERVALS) out.add(s..i); s = -1 }
        }
        if (s >= 0 && beats.size - 1 - s >= MIN_RUN_INTERVALS) out.add(s..beats.size - 1)
        return out
    }

    /** Período pela reta (mínimos quadrados) do trecho inteiro. */
    fun runPeriod(beats: DoubleArray, a: Int, b: Int): Double = slope(beats, a, b)

    /** Reta local (±[LOCAL_HALF] batidas) em cada batida do trecho [a, b]. */
    fun localFit(beats: DoubleArray, a: Int, b: Int): DoubleArray = DoubleArray(b - a + 1) { k ->
        val i = a + k
        val lo = max(a, i - LOCAL_HALF)
        val hi = min(b, i + LOCAL_HALF)
        if (hi - lo < 2) beats[i] else {
            val m = slope(beats, lo, hi)
            var sx = 0.0
            var sy = 0.0
            for (j in lo..hi) { sx += j; sy += beats[j] }
            val n = (hi - lo + 1).toDouble()
            sy / n + m * (i - sx / n)
        }
    }

    private fun slope(y: DoubleArray, a: Int, b: Int): Double {
        val n = (b - a + 1).toDouble()
        if (n < 2) return 0.0
        var sx = 0.0
        var sy = 0.0
        for (j in a..b) { sx += j; sy += y[j] }
        val mx = sx / n
        val my = sy / n
        var num = 0.0
        var den = 0.0
        for (j in a..b) { num += (j - mx) * (y[j] - my); den += (j - mx) * (j - mx) }
        return if (den <= 0.0) 0.0 else num / den
    }
}
