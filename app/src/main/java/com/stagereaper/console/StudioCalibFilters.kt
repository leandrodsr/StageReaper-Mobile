package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.TxNote
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * v7.4 — expressão de uma nota na partitura. [bend] = pares (posição 0–60, valor em quartos de tom: 4 = 1 tom) no
 * formato do alphaTab/Guitar Pro; [voice2] = escrita na Voz 2 com a duração inteira (pautas); [letRing] = "deixe
 * soar" na TAB (a duração escrita é a do ritmo, o som segue).
 */
class TxExpr(val bend: IntArray? = null, val vibrato: Boolean = false, val voice2: Boolean = false, val letRing: Boolean = false) {
    fun with(bend: IntArray? = this.bend, vibrato: Boolean = this.vibrato, voice2: Boolean = this.voice2, letRing: Boolean = this.letRing) =
        TxExpr(bend, vibrato, voice2, letRing)
}

/** b) Poda de harmônicos de distorção (+12 / +19 semitons). */
object TxHarmonicPrune {
    const val WIN_SEC = 0.03
    /** A nota aguda é "claramente mais fraca" quando dura menos que esta fração da grave (o MuScriptor não dá dinâmica). */
    const val SHORTER = 0.7
    /**
     * V7.5 (S25 F5): pinch harmonic — o "grito" a +19 que SUSTENTA (≥ 250 ms) é nota tocada, não fantasma da
     * distorção (o fantasma acompanha a palhetada e morre junto). Só a +12 continua sempre podável.
     */
    const val PINCH_MIN_SEC = 0.25

    fun apply(notes: List<TxNote>): List<TxNote> {
        if (notes.size < 2) return notes
        val xs = notes.sortedBy { it.start }
        val drop = BooleanArray(xs.size)
        for (i in xs.indices) {
            val h = xs[i]
            var j = lowerBound(xs, h.start - WIN_SEC)
            while (j < xs.size && xs[j].start <= h.start + WIN_SEC) {
                val lo = xs[j]
                val iv = h.key - lo.key
                if (j != i && (iv == 12 || (iv == 19 && !isPinch(h))) && isWeaker(h, lo)) { drop[i] = true; break }
                j++
            }
        }
        return xs.filterIndexed { i, _ -> !drop[i] }
    }

    fun isPinch(h: TxNote): Boolean = h.end - h.start >= PINCH_MIN_SEC

    private fun isWeaker(h: TxNote, lo: TxNote): Boolean =
        (h.end - h.start) < SHORTER * (lo.end - lo.start) || h.velocity * 10 < lo.velocity * 7

    internal fun lowerBound(xs: List<TxNote>, t: Double): Int {
        var a = 0
        var b = xs.size
        while (a < b) { val m = (a + b) ushr 1; if (xs[m].start < t) a = m + 1 else b = m }
        return a
    }
}

/** c) Janela refratária da bateria: disparo duplo da MESMA peça de chimbal/prato a < 35 ms. */
object TxDrumRefractory {
    const val WIN_SEC = 0.035
    private val PIECES = setOf(42, 44, 46, 49, 51, 52, 53, 55, 57, 59)

    fun apply(hits: List<TxNote>): List<TxNote> {
        val last = HashMap<Int, Double>()
        val out = ArrayList<TxNote>(hits.size)
        for (h in hits.sortedBy { it.start }) {
            if (h.key in PIECES) {
                val t = last[h.key]
                if (t != null && h.start - t < WIN_SEC) continue
                last[h.key] = h.start
            }
            out.add(h)
        }
        return out
    }
}

/** d) Alinhamento rítmico: ataque puxado para o transiente real mais próximo (±40 ms), antes da quantização. */
object TxOnsetSnap {
    const val TOL_SEC = 0.04

    fun apply(notes: List<TxNote>, onsets: DoubleArray): List<TxNote> {
        if (onsets.isEmpty()) return notes
        val on = onsets.sortedArray()
        return notes.map { n ->
            val t = nearest(on, n.start)
            if (t != null && t != n.start && t < n.end - 0.02) TxNote(t, n.end, n.key, n.velocity, n.expr) else n
        }.sortedBy { it.start }
    }

    internal fun nearest(on: DoubleArray, x: Double): Double? {
        var a = 0
        var b = on.size
        while (a < b) { val m = (a + b) ushr 1; if (on[m] < x) a = m + 1 else b = m }
        var best: Double? = null
        for (j in intArrayOf(a - 1, a)) {
            if (j < 0 || j >= on.size) continue
            val d = abs(on[j] - x)
            if (d <= TOL_SEC && (best == null || d < abs(best - x))) best = on[j]
        }
        return best
    }
}

/**
 * e) Costura de lacunas < 85 ms da mesma altura. Só lacuna real (> 0): o MuScriptor escreve o re-ataque da palhetada
 * com lacuna 0 e isso nunca é emendado; e a energia NÃO pode subir no ponto da emenda (subiu = novo ataque).
 */
object TxGapStitch {
    const val GAP_SEC = 0.085
    const val RISE = 1.12
    /**
     * V7.5 (S25 F5): só emenda lacuna PEQUENA perto das notas (≤ 25% da menor) — nota longa partida pelo modelo.
     * Em riff rápido (semicolcheias a 155–170 BPM: notas de 60–90 ms com 20–40 ms de lacuna) a lacuna é do tamanho
     * da nota: são re-ataques, e a envoltória do VS inteiro (bateria + distorção) quase nunca "sobe" entre eles.
     * Dragon Ring: Lacunas tirava 112 da Guitarra e 101 do Baixo.
     */
    const val GAP_FRAC = 0.25
    /**
     * V7.5 (S25 G4): com a grade, re-ataque = o intervalo entre ataques cai (±[SUBDIV_TOL]) em 1/8, 1/6, 1/4, 1/3, 1/2 ou 1 semínima (V7.6)
     * e a nota dura até [RIFF_NOTE_FRAC] da batida — aí nunca emenda. Nos gabaritos dos uploads (sem envoltória, pior
     * caso), dos pares reais com lacuna < 85 ms: Kiss guitarra 1382 → o F5 emendaria 1373, esta regra 40; Kiss baixo
     * 926 → 926 × 20. A nota longa partida (250+250/70 ms) e o baixo legato (200+200/60 ms) voltam a ser emendados.
     */
    // V7.6: + 1/6 (sextina) e 1/8 (fusa) — antes eram emendadas em 4/4 e 3/4 a 100, 140 e 170 BPM (simulação sintética)
    val SUBDIVISIONS = doubleArrayOf(0.125, 1.0 / 6.0, 0.25, 1.0 / 3.0, 0.5, 1.0)
    const val SUBDIV_TOL = 0.12
    const val RIFF_NOTE_FRAC = 0.55

    fun isReattack(durA: Double, gap: Double, beatSec: Double): Boolean {
        if (!(beatSec > 0.0)) return false
        val ioi = durA + gap
        return durA <= RIFF_NOTE_FRAC * beatSec && SUBDIVISIONS.any { kotlin.math.abs(ioi - beatSec * it) <= SUBDIV_TOL * beatSec * it }
    }

    /**
     * Duração local da SEMÍNIMA (s) na grade (quadros a 48 kHz); antes do 1º / depois do último usa a da ponta.
     *
     * V7.6 (6/8 e compostos): a batida da grade vira semínima pela posição musical da própria grade
     * ([TxGrid.quarterPos]) — grade por colcheia: semínima = 2 × colcheia; por semínima pontuada: pulso ÷ 1,5; em 4/4 e
     * 3/4 (passo de 1 semínima) nada muda. Assim [isReattack] mede tudo contra a mesma referência, qualquer que seja o
     * jeito do `.beatmap` contar o 6/8 (antes, com grade por colcheia, colcheias de 75% emendavam a 170 BPM; por semínima
     * pontuada, semicolcheias emendavam em qualquer BPM).
     */
    fun beatAt(grid: TxGrid): ((Double) -> Double)? {
        val f = grid.frames
        if (f.size < 2) return if (grid.bpm > 0.0) ({ _: Double -> 60.0 / grid.bpm }) else null
        val sec = DoubleArray(f.size) { f[it] / 48000.0 }
        val q = grid.quarterPos.takeIf { it.size == f.size }
        return { t ->
            var a = 0
            var b = sec.size - 1
            while (a < b) { val m = (a + b + 1) ushr 1; if (sec[m] <= t) a = m else b = m - 1 }
            val i = a.coerceAtMost(sec.size - 2)
            val dq = if (q != null) q[i + 1] - q[i] else 1.0
            (sec[i + 1] - sec[i]) / (if (dq > 1e-6) dq else 1.0)
        }
    }

    fun apply(notes: List<TxNote>, env: FloatArray?, hopSec: Double = 0.01, beatSecAt: ((Double) -> Double)? = null): List<TxNote> {
        val out = ArrayList<TxNote>(notes.size)
        for ((_, xs) in notes.groupBy { it.key }) {
            val sorted = xs.sortedBy { it.start }
            var cur = sorted[0]
            for (k in 1 until sorted.size) {
                val b = sorted[k]
                val gap = b.start - cur.end
                val shortGap = if (beatSecAt != null) !isReattack(cur.end - cur.start, gap, beatSecAt(cur.start))
                    else gap <= GAP_FRAC * min(cur.end - cur.start, b.end - b.start)
                if (gap > 0.0 && gap < GAP_SEC && shortGap && !rises(env, hopSec, cur.end, b.start)) {
                    cur = TxNote(cur.start, max(cur.end, b.end), cur.key, cur.velocity, cur.expr)
                    continue
                }
                out.add(cur)
                cur = b
            }
            out.add(cur)
        }
        return out.sortedBy { it.start }
    }

    private fun rises(env: FloatArray?, hop: Double, end: Double, next: Double): Boolean {
        if (env == null || env.isEmpty()) return false
        val before = at(env, hop, end - 0.02)
        val after = max(at(env, hop, next), max(at(env, hop, next + 0.01), at(env, hop, next + 0.02)))
        return after > RISE * before
    }

    internal fun at(env: FloatArray, hop: Double, t: Double): Float = env[(t / hop).roundToInt().coerceIn(0, env.size - 1)]
}

/**
 * f) Sobreposições: nota longa que segue soando por cima dos ataques seguintes da mesma pista. Pautas → Voz 2 com a
 * duração inteira; TAB (guitarra/baixo) → Let Ring. Antes o escritor cortava a nota no ataque seguinte.
 */
object TxVoiceLayout {
    /** Sobra mínima depois do ataque seguinte para valer como sustentação (e fração da nota). */
    const val MIN_OVER_SEC = 0.25
    const val MIN_OVER_FRAC = 0.3

    fun apply(notes: List<TxNote>, tab: Boolean): List<TxNote> {
        if (notes.size < 2) return notes
        val xs = notes.sortedBy { it.start }
        val starts = DoubleArray(xs.size) { xs[it].start }
        return xs.map { n ->
            val next = firstAfter(starts, n.start + 0.03) ?: return@map n
            val over = n.end - next
            if (over < MIN_OVER_SEC || over < MIN_OVER_FRAC * (n.end - n.start)) return@map n
            val e = n.expr ?: TxExpr()
            TxNote(n.start, n.end, n.key, n.velocity, if (tab) e.with(letRing = true) else e.with(voice2 = true))
        }
    }

    private fun firstAfter(starts: DoubleArray, t: Double): Double? {
        var a = 0
        var b = starts.size
        while (a < b) { val m = (a + b) ushr 1; if (starts[m] <= t) a = m + 1 else b = m }
        return if (a < starts.size) starts[a] else null
    }
}

/**
 * g) Expressão monofônica pela curva f0 (cents absolutos = 100 × MIDI, quadros de [hopSec]; NaN = sem voz).
 * Só em trechos de 1 nota (nada da mesma pista soando junto): acorde nunca ganha bend nem vibrato.
 *  • bend: a nota sobe e PARA num degrau ≥ 80 cents acima do ataque (até 1½ tom); a nota-alvo "quebrada" que o
 *    transcritor escreveu colada (lacuna ≤ 40 ms, +1…+3 semitons, f0 contínuo na emenda) é absorvida pelo bend;
 *  • vibrato: oscilação de 4–8 Hz com ≥ 30 cents de amplitude por ≥ 0,4 s.
 */
object TxNoteExpression {
    const val BEND_MIN_CENTS = 80.0
    const val BEND_MAX_CENTS = 300.0
    const val VIB_MIN_CENTS = 30.0
    const val VIB_MIN_SEC = 0.4

    fun apply(notes: List<TxNote>, f0: FloatArray, hopSec: Double = 0.01): List<TxNote> {
        if (f0.isEmpty() || notes.isEmpty()) return notes
        val xs = notes.sortedBy { it.start }.toMutableList()
        val out = ArrayList<TxNote>(xs.size)
        var i = 0
        while (i < xs.size) {
            val n = xs[i]
            if (!isMono(xs, i)) { out.add(n); i++; continue }
            val nxt = xs.getOrNull(i + 1)
            val absorb = nxt != null && isMono(xs, i + 1) && nxt.start - n.end in -0.005..0.04 &&
                nxt.key - n.key in 1..3 && continuous(f0, hopSec, n.end, nxt.start)
            val end = if (absorb) nxt!!.end else n.end
            val dev = deviation(f0, hopSec, n.start, end, n.key)
            val bend = bendOf(dev, if (absorb) (nxt!!.key - n.key) * 100.0 else null)
            val vib = bend == null && vibrato(dev, hopSec)
            if (bend == null && !vib) { out.add(n); i++; continue }
            val e = (n.expr ?: TxExpr()).with(bend = bend, vibrato = vib)
            out.add(TxNote(n.start, end, n.key, n.velocity, e))
            i += if (absorb && bend != null) 2 else 1
        }
        return out
    }

    private fun isMono(xs: List<TxNote>, i: Int): Boolean {
        val n = xs[i]
        for (j in max(0, i - 8) until min(xs.size, i + 8)) {
            if (j == i) continue
            val o = xs[j]
            if (min(n.end, o.end) - max(n.start, o.start) > 0.02) return false
        }
        return true
    }

    private fun continuous(f0: FloatArray, hop: Double, a: Double, b: Double): Boolean {
        val i0 = ((a - 0.02) / hop).roundToInt()
        val i1 = ((b + 0.02) / hop).roundToInt()
        for (k in i0..i1) if (k !in f0.indices || f0[k].isNaN()) return false
        return true
    }

    /** Desvio (cents) do f0 em relação à tecla escrita, ao longo da nota (NaN onde não há voz). */
    internal fun deviation(f0: FloatArray, hop: Double, start: Double, end: Double, key: Int): DoubleArray {
        val a = (start / hop).roundToInt().coerceIn(0, f0.size)
        val b = (end / hop).roundToInt().coerceIn(a, f0.size)
        return DoubleArray(b - a) { f0[a + it].toDouble() - 100.0 * key }
    }

    /** Bend: começa perto da tecla e termina estável num degrau acima. Devolve os pontos (pos 0–60, quartos de tom). */
    internal fun bendOf(dev: DoubleArray, target: Double?): IntArray? {
        val v = dev.filter { !it.isNaN() }
        if (v.size < 12) return null
        val q = v.size / 4
        val head = median(v.subList(0, q))
        val tail = median(v.subList(v.size - q, v.size))
        val rise = tail - head
        if (abs(head) > 50.0 || rise < BEND_MIN_CENTS || rise > BEND_MAX_CENTS) return null
        if (target != null && abs(rise - target) > 70.0) return null
        // onde a subida chega a 80%: posição do ponto de chegada
        val reach = v.indexOfFirst { it - head >= 0.8 * rise }.coerceAtLeast(1)
        val pos = (60.0 * reach / v.size).roundToInt().coerceIn(6, 54)
        val qt = ((target ?: rise) / 50.0).roundToInt().coerceIn(1, 6)
        return intArrayOf(0, 0, pos, qt, 60, qt)
    }

    internal fun vibrato(dev: DoubleArray, hop: Double): Boolean {
        val v = dev.filter { !it.isNaN() }
        if (v.size * hop < VIB_MIN_SEC) return false
        // tendência removida por média móvel de ~0,25 s; conta cruzamentos por zero do resto
        val w = max(3, (0.25 / hop).roundToInt())
        val r = DoubleArray(v.size) { i ->
            val a = max(0, i - w / 2)
            val b = min(v.size, i + w / 2 + 1)
            var s = 0.0
            for (k in a until b) s += v[k]
            v[i] - s / (b - a)
        }
        var zc = 0
        for (i in 1 until r.size) if ((r[i - 1] < 0) != (r[i] < 0)) zc++
        val hz = zc / 2.0 / (r.size * hop)
        val amp = r.map { abs(it) }.sorted().let { it[(it.size * 0.9).toInt().coerceAtMost(it.size - 1)] }
        return hz in 4.0..8.0 && amp >= VIB_MIN_CENTS
    }

    private fun median(xs: List<Double>): Double = xs.sorted().let { it[it.size / 2] }
}

/**
 * h) Divisor simbólico Guitarra Base × Solo (EXPERIMENTAL, desligado no Calibrado): nota aguda (≥ [SOLO_MIN_KEY]),
 * monofônica, num trecho de ±2 s em que a maioria também é aguda e monofônica → Solo; o resto (acordes/riff) → Base.
 * Na bancada v7.3 (Kiss) a precisão do Solo ficou em 0,21–0,27: por isso não liga sozinho.
 */
object TxBaseSoloSplit {
    const val SOLO_MIN_KEY = 62

    fun split(notes: List<TxNote>): Pair<List<TxNote>, List<TxNote>> {
        val xs = notes.sortedBy { it.start }
        // janelas por busca binária nos ataques ordenados (O(n·janela), não O(n²): 4.000 notas de guitarra em ms)
        val mono = BooleanArray(xs.size) { i ->
            val n = xs[i]
            var j = TxHarmonicPrune.lowerBound(xs, n.start - 4.0)
            var ok = true
            while (ok && j < xs.size && xs[j].start < n.start + 4.0) {
                val o = xs[j]
                if (j != i && min(n.end, o.end) - max(n.start, o.start) > 0.5 * min(n.end - n.start, o.end - o.start)) ok = false
                j++
            }
            ok
        }
        val hi = BooleanArray(xs.size) { xs[it].key >= SOLO_MIN_KEY && mono[it] }
        val base = ArrayList<TxNote>()
        val solo = ArrayList<TxNote>()
        for (i in xs.indices) {
            var tot = 0
            var h = 0
            var j = TxHarmonicPrune.lowerBound(xs, xs[i].start - 2.0)
            while (j < xs.size && xs[j].start <= xs[i].start + 2.0) { tot++; if (hi[j]) h++; j++ }
            if (hi[i] && h * 2 >= tot) solo.add(xs[i]) else base.add(xs[i])
        }
        return base to solo
    }
}

/** v7.4: curva f0 para a expressão — cents absolutos (100 × MIDI) por quadro de 10 ms; NaN onde a confiança é baixa. */
object TxF0Curve {
    fun cents(hz: FloatArray, conf: FloatArray, threshold: Float): FloatArray = FloatArray(hz.size) { i ->
        val f = hz[i]
        if (f > 20f && conf.getOrElse(i) { 0f } >= threshold) (6900.0 + 1200.0 * kotlin.math.ln(f / 440.0) / kotlin.math.ln(2.0)).toFloat()
        else Float.NaN
    }
}
