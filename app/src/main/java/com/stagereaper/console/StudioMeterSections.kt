package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.TxNote
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * v7.4 — compasso composto por seção (puro, testado na JVM; réplica de tools/transcribe-lab/v74/refine74.py).
 *
 * Nothing Ever Dies: entre ~130 s e 175 s a bateria passa a subdividir cada tempo em 3 (12/8). A partitura seguia em
 * 4/4 com tercinas; agora os compassos em que ≥ 60% dos tempos com ataques do ADTOF são ternários (ataque em ⅓/⅔ e
 * erro da tercina < metade do reto), em trechos de ≥ 2 compassos, viram 12/8 (4 tempos de semínima pontuada).
 *
 * Sincronia: nada se recalcula pelas notas. A grade da transcrição ganha os campos opcionais que o formato `.beatmap`
 * v5 JÁ tem (`barNumbers`, `timeSigNumerators`, `timeSigDenominators`); o mesmo leitor do cursor (ScoreSync.BeatGrid)
 * passa a dar 1,5 semínima por tempo nesses compassos. Notas, cifra, sync points e synth continuam na MESMA grade —
 * cada compasso segue cravado no frame real do áudio. Kiss e Spring: nenhum compasso composto (sem regressão).
 */
object TxMeterSections {
    const val FRAC_MIN = 0.6
    const val MIN_RUN = 2
    /** Um compasso reto isolado entre dois trechos compostos é ruído do detector: vira composto também. */
    const val MAX_GAP = 1
    private const val LOOK = 0.06
    private val ODD = doubleArrayOf(1.0 / 6, 1.0 / 3, 2.0 / 3, 5.0 / 6)
    private val STRAIGHT = doubleArrayOf(0.0, 0.25, 0.5, 0.75, 1.0)
    private val TRIPLET = doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3, 1.0)

    /** Compassos (0 = o que começa no Tempo 1) ternários. Só grades 4/4 sem fórmula por compasso. */
    fun detect(grid: TxGrid, hitsSec: List<Double>): List<IntRange> {
        if (grid.num != 4 || grid.den != 4 || grid.meters.isNotEmpty() || hitsSec.size < 16) return emptyList()
        val qMin = grid.quarterPos.first()
        val qMax = grid.quarterPos.last()
        val byBeat = HashMap<Int, MutableList<Double>>()
        for (t in hitsSec) {
            val q = grid.quarterAt(t)
            if (q <= qMin || q >= qMax) continue
            val beat = floor(q + LOOK).toInt()
            byBeat.getOrPut(beat) { ArrayList() }.add(q - beat)
        }
        val firstBar = floor(qMin / 4.0).toInt() + 1          // compassos inteiros dentro da grade
        val lastBar = floor(qMax / 4.0).toInt() - 2           // e nunca o último (leitor trata a ponta como parcial)
        if (lastBar - firstBar < MIN_RUN) return emptyList()
        val flags = BooleanArray(lastBar - firstBar + 1) { i ->
            val bar = firstBar + i
            if (bar <= 0) return@BooleanArray false             // antes do Tempo 1 (anacruse) fica reto
            var n = 0
            var tern = 0
            for (j in 0 until 4) {
                val v = ternary(byBeat[bar * 4 + j]) ?: continue
                n++
                if (v) tern++
            }
            n >= 2 && tern >= FRAC_MIN * n
        }
        // lacunas de 1 compasso entre trechos compostos
        for (i in 1 until flags.size - 1) if (!flags[i] && flags[i - 1] && flags[i + 1]) flags[i] = true
        val out = ArrayList<IntRange>()
        var s = -1
        for (i in 0..flags.size) {
            val f = i < flags.size && flags[i]
            if (f && s < 0) s = i
            if (!f && s >= 0) { if (i - s >= MIN_RUN) out.add((firstBar + s) until (firstBar + i)); s = -1 }
        }
        return out
    }

    /**
     * v7.5 — a MESMA regra de [detect] direto sobre as batidas (Palco, `.beatmap` unificado): [beatsSec] começa num
     * Tempo 1 e cada compasso tem [beatsPerBar] batidas. Compassos 0-based; nunca o 1º nem os 2 últimos. [minRun]: o
     * Palco usa 4 (golpes do ADTOF no MIX completo, sem separação — bancada v75: Spring Yard Zone teve 1 par espúrio).
     */
    fun detectOnBeats(beatsSec: DoubleArray, hitsSec: DoubleArray, beatsPerBar: Int = 4, minRun: Int = MIN_RUN): List<IntRange> {
        val n = beatsSec.size
        if (beatsPerBar < 2 || n < beatsPerBar * (minRun + 3) || hitsSec.size < 16) return emptyList()
        val byBeat = HashMap<Int, MutableList<Double>>()
        for (t in hitsSec) {
            if (t <= beatsSec[0] || t >= beatsSec[n - 1]) continue
            var lo = 0
            var hi = n - 1
            while (hi - lo > 1) {
                val mid = (lo + hi) ushr 1
                if (beatsSec[mid] <= t) lo = mid else hi = mid
            }
            val q = lo + (t - beatsSec[lo]) / (beatsSec[hi] - beatsSec[lo])
            val beat = floor(q + LOOK).toInt()
            byBeat.getOrPut(beat) { ArrayList() }.add(q - beat)
        }
        val lastBar = (n - 1) / beatsPerBar - 2
        if (lastBar < minRun) return emptyList()
        val flags = BooleanArray(lastBar + 1) { bar ->
            if (bar == 0) return@BooleanArray false
            var cnt = 0
            var tern = 0
            for (j in 0 until beatsPerBar) {
                val v = ternary(byBeat[bar * beatsPerBar + j]) ?: continue
                cnt++
                if (v) tern++
            }
            cnt >= 2 && tern >= FRAC_MIN * cnt
        }
        for (i in 1 until flags.size - 1) if (!flags[i] && flags[i - 1] && flags[i + 1]) flags[i] = true
        val out = ArrayList<IntRange>()
        var s = -1
        for (i in 0..flags.size) {
            val f = i < flags.size && flags[i]
            if (f && s < 0) s = i
            if (!f && s >= 0) { if (i - s >= minRun) out.add(s until i); s = -1 }
        }
        return out
    }

    /** Semínima ternária: ≥ 2 ataques, algum em ⅙/⅓/⅔/⅚ fora da semicolcheia e erro da tercina < metade do reto. */
    internal fun ternary(f: List<Double>?): Boolean? {
        if (f == null || f.size < 2) return null
        val odd = f.count { x -> ODD.any { abs(x - it) < LOOK } && STRAIGHT.none { abs(x - it) <= LOOK } }
        if (odd == 0) return false
        val cs = f.sumOf { x -> STRAIGHT.minOf { (it - x) * (it - x) } }
        val ct = f.sumOf { x -> TRIPLET.minOf { (it - x) * (it - x) } }
        return ct < 0.5 * cs
    }

    /**
     * A mesma grade (frames intactos) com `barNumbers`/`timeSig*` por batida: 12/8 nos compassos de [sections], 4/4 no
     * resto. Null se a grade já tem fórmula por compasso (mapa do usuário: respeitado) ou não é 1 semínima por batida.
     */
    fun applyToJson(json: String, grid: TxGrid, sections: List<IntRange>): String? {
        if (sections.isEmpty()) return null
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (obj.has("barNumbers") || obj.has("timeSigNumerators")) return null
        val n = grid.quarterPos.size
        for (k in 1 until n) if (abs(grid.quarterPos[k] - grid.quarterPos[k - 1] - 1.0) > 1e-6) return null
        val bars = JSONArray()
        val nums = JSONArray()
        val dens = JSONArray()
        for (k in 0 until n) {
            val bar = Math.floorDiv(grid.quarterPos[k].roundToInt(), 4)
            val compound = sections.any { bar in it }
            bars.put(bar)
            nums.put(if (compound) 12 else 4)
            dens.put(if (compound) 8 else 4)
        }
        obj.put("barNumbers", bars)
        obj.put("timeSigNumerators", nums)
        obj.put("timeSigDenominators", dens)
        return obj.toString()
    }

    /** Fórmula por compasso lida do JSON (semínima de início na grade lida, numerador, denominador); vazio = fixa. */
    fun metersOf(json: String?, quarterPos: DoubleArray): List<Triple<Double, Int, Int>> {
        if (json.isNullOrBlank()) return emptyList()
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val bars = obj.optJSONArray("barNumbers") ?: return emptyList()
        val nums = obj.optJSONArray("timeSigNumerators") ?: return emptyList()
        val dens = obj.optJSONArray("timeSigDenominators") ?: return emptyList()
        val n = quarterPos.size
        if (bars.length() != n || nums.length() != n || dens.length() != n) return emptyList()
        val out = ArrayList<Triple<Double, Int, Int>>()
        var prev = -1 to -1
        for (k in 0 until n) {
            val start = k == 0 || bars.optInt(k) != bars.optInt(k - 1)
            if (!start) continue
            val m = nums.optInt(k, 4) to (if (dens.optInt(k, 4) == 8) 8 else 4)
            if (m != prev) { out.add(Triple(quarterPos[k], m.first, m.second)); prev = m }
        }
        // só vale como mudança de fórmula se houver mais de uma
        return if (out.map { it.second to it.third }.distinct().size > 1) out else emptyList()
    }

    /** Detecta pelos golpes da bateria e devolve a grade com as seções (ou a mesma grade). */
    fun apply(grid: TxGrid, drums: List<TxNote>, report: MutableList<String>): TxGrid {
        val json = grid.json ?: return grid
        val sections = detect(grid, drums.map { it.start })
        val moved = applyToJson(json, grid, sections) ?: return grid
        val g = TxGrid.from(moved)
        if (g.fallback || g.meters.isEmpty() || g.frames.size != grid.frames.size) return grid
        val bars = sections.sumOf { it.last - it.first + 1 }
        report.add("Compasso composto: $bars compasso(s) em 12/8 pela bateria (" +
            sections.joinToString { "c. ${it.first + 1}–${it.last + 1}" } + "); a grade segue o áudio real.")
        return TxGrid(g.frames, g.quarterPos, g.barQuarters, grid.bpm, grid.num, grid.den, grid.fallback, moved, g.meters)
    }

    /**
     * v7.4 (c): andamento por compasso a partir da grade (semínimas por minuto). A sincronia real continua nos sync
     * points por compasso; isto deixa o `.gp`/MIDI exportado e o cursor dentro do compasso seguindo o andamento real.
     * v7.6.8 (D): à prova de rubato — compasso fora de 0,5×–2× do BPM da grade vale o BPM da grade (fim do "♩ = 400");
     * antes de [holdUntilSec] (entrada da bateria) vale o BPM da grade; mudança só se ≥ [MIN_CHANGE] e sustentada
     * por ≥ 2 compassos (antes: qualquer 1 BPM virava automação).
     */
    fun tempoMap(grid: TxGrid, q0: Double, endQ: Double, ticksPerQuarter: Int, holdUntilSec: Double? = null): List<Pair<Long, Double>> {
        val base = grid.bpm.coerceIn(30.0, 300.0)
        val starts = ArrayList<Double>()
        val bpms = ArrayList<Double>()
        var q = q0
        var guard = 0
        while (q < endQ && guard++ < 10000) {
            val len = grid.barLengthAt(q)
            val t0 = grid.secAtQuarter(q)
            val dt = grid.secAtQuarter(q + len) - t0
            if (dt > 1e-3) {
                starts.add(q)
                bpms.add(barBpm(60.0 * len / dt, base, holdUntilSec != null && t0 + dt <= holdUntilSec))
            }
            q += max(len, 0.25)
        }
        return emitTempos(starts, bpms, base) { ((it - q0) * ticksPerQuarter).toLong() }
    }

    /** BPM de um compasso: fora de 0,5×–2× da grade ou na introdução segurada = BPM da grade; 1 casa decimal. */
    internal fun barBpm(raw: Double, base: Double, held: Boolean): Double {
        val v = if (held || raw < base * MIN_RATIO || raw > base * MAX_RATIO) base else raw
        return Math.round(v * 10.0) / 10.0
    }

    /** Emite o 1º compasso e depois só mudanças ≥ [MIN_CHANGE] sustentadas também no compasso seguinte. */
    internal fun emitTempos(starts: List<Double>, bpms: List<Double>, base: Double, tick: (Double) -> Long): List<Pair<Long, Double>> {
        val out = ArrayList<Pair<Long, Double>>()
        var last = Double.NaN
        for (i in bpms.indices) {
            val r = bpms[i]
            val emit = if (last.isNaN()) true else {
                i + 1 < bpms.size && changed(r, last) && changed(bpms[i + 1], last)
            }
            if (emit) { out.add(tick(starts[i]) to r); last = r }
        }
        if (out.isEmpty()) out.add(0L to Math.round(base * 10.0) / 10.0)
        return out
    }

    private fun changed(v: Double, ref: Double): Boolean = abs(v - ref) >= ref * MIN_CHANGE

    const val MIN_CHANGE = 0.03
    private const val MIN_RATIO = 0.5
    private const val MAX_RATIO = 2.0
}
