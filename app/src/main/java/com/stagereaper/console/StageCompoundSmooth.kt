package com.stagereaper.console

import kotlin.math.abs
import kotlin.math.min

/**
 * v7.5.2 — filtro anti-jitter do Mapa Variável nos trechos compostos (12/8 / 6/8) da grade unificada.
 *
 * No S25 o Mapa Variável chegou a ~97% em Nothing Ever Dies, com ±10–15 ms de oscilação nos c. 79–107: na polirritmia
 * 3:2 o Beat This! acumula intervalos 1–2 ms longos (o clique escorrega ~17 ms até o c. 90 e volta). Bancada v7.5.2
 * (`/home/claude/bench/v752`, port 1:1 em `smooth.py`): clique×banda 14,7 → 3,6 ms no pior compasso, 3,9 → 0,9 ms
 * de média no trecho; fora dos trechos nada muda.
 *
 * Por batida do trecho:
 *  1. fase ancorada: mediana dos desvios dos golpes do ADTOF em relação às colcheias de tercina das batidas em
 *     ±[PHASE] batidas (≥ [MIN_HITS] golpes), menos a mesma relação fora dos trechos (o trecho fica preso ao resto da
 *     faixa), limitada a ±[MAX_CORR];
 *  2. janela curta: reta local por mínimos quadrados em cada janela de [WIN] batidas que contém a batida; a batida é a
 *     média das retas (segue o andamento real, sem degrau);
 *  3. rampa de [TAPER] batidas na entrada e na saída: sem salto de fase no c. 79 nem no c. 108.
 */
object StageCompoundSmooth {
    const val CAPTURE = 0.030
    const val WIN = 4
    const val TAPER = 4
    const val MAX_CORR = 0.030
    const val PHASE = 2
    const val MIN_HITS = 6

    /** Compassos compostos (0-based a partir do Tempo 1 de [beats]) → faixas de batidas. */
    fun beatRanges(compoundBars: List<IntRange>, beatsPerBar: Int, nBeats: Int): List<IntRange> =
        compoundBars.map { r -> (r.first * beatsPerBar)..min(nBeats - 1, r.last * beatsPerBar + beatsPerBar - 1) }

    fun smooth(beats: DoubleArray, ranges: List<IntRange>, hits: DoubleArray): DoubleArray {
        val out = beats.copyOf()
        if (ranges.isEmpty() || hits.isEmpty() || beats.size < WIN + 2) return out
        val h = hits.sortedArray()
        val bias = outsideBias(beats, ranges, h)
        for (r in ranges) smoothRange(out, r, h, bias)
        return out
    }

    /** Maior deslocamento aplicado (ms), para a nota do painel e o relatório. */
    fun maxShiftMs(before: DoubleArray, after: DoubleArray): Double {
        var m = 0.0
        for (i in before.indices) m = maxOf(m, abs(after[i] - before[i]))
        return m * 1000.0
    }

    private fun smoothRange(b: DoubleArray, r: IntRange, h: DoubleArray, bias: Double) {
        val s = maxOf(r.first, 0)
        val e = min(r.last, b.size - 2)
        if (e - s < WIN) return
        val orig = b.copyOf()
        val tgt = phaseTargets(orig, s, e, h, bias)
        for (i in s..e) {
            val w = minOf(1.0, (i - s + 1).toDouble() / TAPER, (e - i + 1).toDouble() / TAPER)
            b[i] = orig[i] + (localLine(tgt, s, e, i, orig[i]) - orig[i]) * w
        }
    }

    private fun phaseTargets(orig: DoubleArray, s: Int, e: Int, h: DoubleArray, bias: Double): DoubleArray {
        val offs = arrayOfNulls<DoubleArray>(orig.size)
        for (j in s..e) offs[j] = beatOffsets(orig, h, j)
        val tgt = orig.copyOf()
        for (i in s..e) {
            val pool = ArrayList<Double>()
            for (j in maxOf(s, i - PHASE)..min(e, i + PHASE)) offs[j]?.forEach { pool.add(it) }
            val ph = if (pool.size >= MIN_HITS) (median(pool) - bias).coerceIn(-MAX_CORR, MAX_CORR) else 0.0
            tgt[i] = orig[i] + ph
        }
        return tgt
    }

    /** Média das retas das janelas de [WIN] batidas, dentro do trecho, que contêm [i]. */
    private fun localLine(t: DoubleArray, s: Int, e: Int, i: Int, fallback: Double): Double {
        var acc = 0.0
        var n = 0
        for (lo in i - WIN + 1..i) {
            val a = maxOf(s, lo)
            val z = min(e, lo + WIN - 1)
            if (z - a < WIN - 1) continue
            var kb = 0.0
            var tb = 0.0
            for (k in a..z) { kb += k; tb += t[k] }
            kb /= (z - a + 1)
            tb /= (z - a + 1)
            var num = 0.0
            var den = 0.0
            for (k in a..z) { num += (k - kb) * (t[k] - tb); den += (k - kb) * (k - kb) }
            acc += tb + num / den * (i - kb)
            n++
        }
        return if (n > 0) acc / n else fallback
    }

    /** Golpes dentro da batida [i] → desvio em relação à colcheia de tercina mais próxima (≤ [CAPTURE]). */
    fun beatOffsets(b: DoubleArray, h: DoubleArray, i: Int): DoubleArray {
        if (i + 1 >= b.size) return DoubleArray(0)
        val t0 = b[i]
        val sub = (b[i + 1] - t0) / 3.0
        if (sub <= 0.0) return DoubleArray(0)
        val out = ArrayList<Double>()
        var k = lowerBound(h, t0 - CAPTURE)
        val hi = lowerBound(h, b[i + 1] - CAPTURE)
        while (k < hi) {
            val q = Math.rint((h[k] - t0) / sub)
            val d = h[k] - (t0 + q * sub)
            if (q in 0.0..2.0 && abs(d) <= CAPTURE) out.add(d)
            k++
        }
        return out.toDoubleArray()
    }

    private fun outsideBias(b: DoubleArray, ranges: List<IntRange>, h: DoubleArray): Double {
        val inside = BooleanArray(b.size)
        for (r in ranges) for (i in maxOf(r.first, 0)..min(r.last, b.size - 1)) inside[i] = true
        val pool = ArrayList<Double>()
        for (i in 0 until b.size - 1) if (!inside[i]) beatOffsets(b, h, i).forEach { pool.add(it) }
        return if (pool.size >= MIN_HITS) median(pool) else 0.0
    }

    private fun median(v: List<Double>): Double {
        val s = v.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
    }

    private fun lowerBound(a: DoubleArray, x: Double): Int {
        var lo = 0
        var hi = a.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (a[mid] < x) lo = mid + 1 else hi = mid
        }
        return lo
    }
}
