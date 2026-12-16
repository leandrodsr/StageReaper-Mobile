package com.stagereaper.console

import kotlin.math.abs

/**
 * v7.6 — golpes do ADTOF por peça (bumbo, caixa, pratos) para a oitava e o Tempo 1 da grade unificada.
 * Bancada: `/home/claude/bench/v76` (`octave.py`, `anchor.py`: port 1:1 destas regras).
 */
class DrumKit(val kicks: DoubleArray, val snares: DoubleArray, val crashes: DoubleArray) {
    val all: DoubleArray = (kicks + snares + crashes).sortedArray()
    val kickSnare: DoubleArray = (kicks + snares).sortedArray()

    companion object {
        /** Triplas do [StudioDrumNet.transcribe] (tempo s, tecla GM, ativação). */
        fun fromTriples(raw: FloatArray): DrumKit {
            val k = ArrayList<Double>()
            val s = ArrayList<Double>()
            val c = ArrayList<Double>()
            var i = 0
            while (i + 2 < raw.size) {
                val t = raw[i].toDouble()
                when (raw[i + 1].toInt()) {
                    35, 36 -> k.add(t)
                    37, 38, 40 -> s.add(t)
                    49, 52, 55, 57 -> c.add(t)
                }
                i += 3
            }
            return DrumKit(k.toDoubleArray().sortedArray(), s.toDoubleArray().sortedArray(), c.toDoubleArray().sortedArray())
        }

        const val TOL = 0.040

        /** Há golpe a ≤ 40 ms de [t] em [h] (ordenado)? */
        fun near(h: DoubleArray, t: Double): Boolean {
            var lo = 0
            var hi = h.size
            while (lo < hi) { val m = (lo + hi) ushr 1; if (h[m] < t) lo = m + 1 else hi = m }
            return (lo < h.size && abs(h[lo] - t) <= TOL) || (lo > 0 && abs(h[lo - 1] - t) <= TOL)
        }
    }
}

/**
 * v7.6 — oitava pelo ADTOF: o analisador nativo e a trava de oitava caíam no meio-tempo (0,5×) em power metal rápido
 * (Kamelot, When the Lights Are Down: 85,0 × ~170). Com a grade lenta S e a rápida F = 2S em 160–195 BPM, F vence
 * quando a caixa está em quase todo tempo de S (ou em quase todo "e") — o contratempo de F — e o bumbo é denso (pedal
 * duplo) ou a caixa alterna limpa. Bancada: Kamelot a 0,75 / bumbo 3,1 por tempo de F → 170; Spring (200 fora da
 * faixa), Kiss (243) e NED (292) nem entram.
 */
object DrumOctave {
    const val FAST_MIN = 160.0
    const val FAST_MAX = 195.0
    const val SNARE_EVERY = 0.60
    const val KICKS_PER_FAST = 1.5
    const val MIN_ACTIVE = 32

    class Stats(val snareMain: Double, val snareOther: Double, val kicksPerFastBeat: Double, val activeBeats: Int)

    fun stats(slow: DoubleArray, kit: DrumKit): Stats? {
        if (slow.size < MIN_ACTIVE + 1) return null
        var act = 0
        var on = 0
        var off = 0
        for (i in 0 until slow.size - 1) {
            val mid = 0.5 * (slow[i] + slow[i + 1])
            if (!DrumKit.near(kit.kickSnare, slow[i]) && !DrumKit.near(kit.kickSnare, mid)) continue
            act++
            if (DrumKit.near(kit.snares, slow[i])) on++
            if (DrumKit.near(kit.snares, mid)) off++
        }
        if (act < MIN_ACTIVE) return null
        val a = maxOf(on, off).toDouble() / act
        val b = minOf(on, off).toDouble() / act
        val kicks = kit.kicks.count { it >= slow.first() && it <= slow.last() }
        return Stats(a, b, kicks.toDouble() / (2 * (slow.size - 1)), act)
    }

    /** 2 = a oitava rápida (2× [slowBpm]) é o pulso; 1 = mantém. */
    fun factor(slowBpm: Double, slow: DoubleArray, kit: DrumKit): Int {
        val fast = 2.0 * slowBpm
        if (fast < FAST_MIN || fast > FAST_MAX) return 1
        val st = stats(slow, kit) ?: return 1
        val backbeatFast = st.snareMain >= SNARE_EVERY && (st.snareOther < 0.5 * st.snareMain || st.kicksPerFastBeat >= KICKS_PER_FAST)
        return if (backbeatFast) 2 else 1
    }
}

/**
 * v7.6 — Tempo 1 "zero-touch" pelo ADTOF: a partir da entrada consistente da bateria (≥ 6 de 8 tempos com bumbo/caixa),
 * a fase do compasso que põe bumbo no 1/3, caixa no 2/4 e prato no 1. Troca a fase do Beat This! só com evidência
 * clara (paridade 1/3 × 2/4 com folga de 10%; 1 × 3 só pelo prato, folga de 8%). A régua é projetada para trás até
 * 0:00 numa introdução livre sem batidas. Bancada: NED, Kiss e Kamelot concordam com o Beat This! (0 mudanças).
 */
object DrumAnchor {
    const val ENTRY_WIN = 8
    const val ENTRY_MIN = 6
    const val PARITY_MARGIN = 0.10
    const val HALF_MARGIN = 0.08

    class Result(val phase: Int, val entryBeat: Int, val source: String)

    fun entry(g: DoubleArray, kit: DrumKit): Int {
        if (g.size <= ENTRY_WIN) return -1
        val act = BooleanArray(g.size) { DrumKit.near(kit.kickSnare, g[it]) }
        var count = 0
        for (j in 0 until ENTRY_WIN) if (act[j]) count++
        for (i in 0 until g.size - ENTRY_WIN) {
            if (count >= ENTRY_MIN) for (j in i until i + ENTRY_WIN) if (act[j]) return j
            if (act[i]) count--
            if (act[i + ENTRY_WIN]) count++
        }
        return -1
    }

    fun scores(g: DoubleArray, kit: DrumKit, start: Int): Pair<DoubleArray, Double> {
        val k = DoubleArray(4)
        val s = DoubleArray(4)
        val c = DoubleArray(4)
        for (i in start until g.size) {
            if (DrumKit.near(kit.kicks, g[i])) k[i % 4]++
            if (DrumKit.near(kit.snares, g[i])) s[i % 4]++
            if (DrumKit.near(kit.crashes, g[i])) c[i % 4]++
        }
        val sc = DoubleArray(4) { p ->
            k[p] + k[(p + 2) % 4] + s[(p + 1) % 4] + s[(p + 3) % 4] - s[p] - s[(p + 2) % 4] + 2 * c[p] - c[(p + 1) % 4] - c[(p + 3) % 4]
        }
        return sc to maxOf(1.0, k.sum() + s.sum() + c.sum())
    }

    fun anchor(g: DoubleArray, neuralPhase: Int, kit: DrumKit, meter: Int = 4): Result {
        val n = Math.floorMod(neuralPhase, 4)
        if (meter != 4 || g.size < 16) return Result(neuralPhase, -1, "beat_this")
        val e = entry(g, kit)
        if (e < 0) return Result(neuralPhase, e, "beat_this")
        val (sc, tot) = scores(g, kit, e)
        var best = 0
        for (p in 1 until 4) if (sc[p] > sc[best]) best = p
        return when {
            best == n -> Result(n, e, "agree")
            best % 2 != n % 2 && (sc[best] - maxOf(sc[n], sc[(n + 2) % 4])) / tot >= PARITY_MARGIN -> Result(best, e, "adtof")
            best % 2 == n % 2 && (sc[best] - sc[n]) / tot >= HALF_MARGIN -> Result(best, e, "adtof")
            else -> Result(n, e, "beat_this")
        }
    }

    /** Régua até 0:00 antes da 1ª batida (período mediano das 8 primeiras); devolve as batidas e quantas entraram. */
    fun projectBack(g: DoubleArray): Pair<DoubleArray, Int> {
        if (g.size < 9) return g to 0
        val iv = DoubleArray(8) { g[it + 1] - g[it] }.sortedArray()
        val p = 0.5 * (iv[3] + iv[4])
        if (p <= 0.05) return g to 0
        var added = 0
        while (g[0] - (added + 1) * p >= 0.0) added++
        if (added == 0) return g to 0
        return DoubleArray(g.size + added) { i -> if (i < added) g[0] - (added - i) * p else g[i - added] } to added
    }
}
