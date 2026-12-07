package com.stagereaper.console

import kotlin.math.floor

/**
 * v7.1 (Frente 6b) — re-scan cirúrgico de solo. O MuScriptor roda de novo SÓ nos compassos que o usuário marcou como
 * solo, sobre a soma Guitarra + Outros do HTDemucs HD (o solo vaza para "Outros"), e as notas da guitarra são trocadas
 * só dentro desses compassos. Fora deles nada muda (descarte mantido: 2ª passada na música inteira, v6.4: F1 0,852 → 0,307).
 * Kotlin puro (coberto por `SoloRescanTest`).
 */
object SoloRescan {
    /** Compassos de solo digitados ("34-36, 51", "34–36") → faixas 1-based, ordenadas e fundidas. Texto inválido = vazio. */
    fun parseBars(text: String, maxBar: Int = 2000): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (token in text.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }) {
            val p = token.split('-', '–', '—', ':').map { it.trim() }
            val a = p.getOrNull(0)?.toIntOrNull() ?: continue
            val b = if (p.size >= 2) p[1].toIntOrNull() ?: continue else a
            val lo = minOf(a, b).coerceAtLeast(1)
            val hi = maxOf(a, b).coerceAtMost(maxBar)
            if (lo <= hi) out.add(lo..hi)
        }
        out.sortBy { it.first }
        val merged = ArrayList<IntRange>()
        for (r in out) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) merged[merged.size - 1] = last.first..maxOf(last.last, r.last)
            else merged.add(r)
        }
        return merged
    }

    /** Instante (s, linha do tempo do VS) de uma posição em semínimas — inverso de [TxGrid.quarterAt]. */
    fun secAt(grid: TxGrid, quarter: Double): Double {
        val q = grid.quarterPos
        val f = grid.frames
        val n = q.size
        if (n == 0) return 0.0
        if (n == 1) return f[0] / 48000.0
        var lo = 0
        var hi = n - 1
        val (a, b) = when {
            quarter <= q[0] -> 0 to 1
            quarter >= q[n - 1] -> (n - 2) to (n - 1)
            else -> {
                while (hi - lo > 1) { val mid = (lo + hi) ushr 1; if (q[mid] <= quarter) lo = mid else hi = mid }
                lo to hi
            }
        }
        val dq = q[b] - q[a]
        val frame = if (dq <= 1e-9) f[a] else f[a] + (quarter - q[a]) * (f[b] - f[a]) / dq
        return frame / 48000.0
    }

    /** Origem da partitura (semínimas): início do compasso da primeira nota — igual ao [TxScoreBuilder.build]. */
    fun firstBarQuarter(grid: TxGrid, parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>): Double {
        var minQ = Double.MAX_VALUE
        for ((_, notes) in parts) for (n in notes) minQ = minOf(minQ, grid.quarterAt(n.start))
        if (minQ == Double.MAX_VALUE) minQ = 0.0
        val barQ = grid.barQuarters
        val firstBar = floor(minQ / barQ + 1e-6).toInt().coerceIn(-StudioScoreMeta.BAR_OFFSET_LIMIT, 0)
        return firstBar * barQ
    }

    /** Janela (s) dos compassos [bars] (1 = primeiro compasso da partitura), com [marginBars] de contexto de cada lado. */
    fun window(grid: TxGrid, q0: Double, bars: IntRange, marginBars: Int = 0): Pair<Double, Double> {
        val barQ = grid.barQuarters
        val s = secAt(grid, q0 + (bars.first - 1 - marginBars) * barQ)
        val e = secAt(grid, q0 + (bars.last + marginBars) * barQ)
        return maxOf(0.0, s) to maxOf(0.0, e)
    }

    /**
     * Troca as notas da guitarra dentro dos compassos de solo. [fresh]: notas do re-scan já na linha do tempo do VS.
     * Uma nota antiga sai se COMEÇA dentro de um solo; uma nova entra se começa dentro de um solo. Fora dos solos, a
     * lista antiga volta idêntica.
     */
    fun merge(old: List<StudioTranscriber.TxNote>, fresh: List<StudioTranscriber.TxNote>, soloSec: List<Pair<Double, Double>>): List<StudioTranscriber.TxNote> {
        fun inSolo(t: Double) = soloSec.any { (a, b) -> t >= a && t < b }
        return (old.filter { !inSolo(it.start) } + fresh.filter { inSolo(it.start) }).sortedBy { it.start }
    }
}
