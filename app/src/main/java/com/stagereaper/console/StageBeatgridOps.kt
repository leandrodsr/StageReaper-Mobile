package com.stagereaper.console

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * v7.6 — operações do editor de grade (puras, testadas na JVM): grade lida do `.beatmap v5` para desenhar a onda, girar
 * o Tempo 1 em ±1 tempo (as batidas não se movem), cravar o Tempo 1 no instante do toque e ajuste fino de fase (a grade
 * inteira desliza, o BPM não muda). Tudo vira revisão manual pelo caminho comum ([StageMapEdits.build]).
 */
object BeatgridOps {
    private val LABEL_KEYS = listOf("barNumbers", "beatInBars", "timeSigNumerators", "timeSigDenominators", "localSubdivisions")

    /** Grade para desenhar: segundos, posição no compasso, nº do compasso e se a batida é de trecho composto. */
    class Grid(val secs: DoubleArray, val inBar: IntArray, val barNo: IntArray, val compound: BooleanArray) {
        val size: Int get() = secs.size

        /** Índices das cabeças de compasso (Tempo 1). */
        val barHeads: IntArray by lazy { secs.indices.filter { inBar[it] == 1 }.toIntArray() }

        /** Cabeça de compasso em que [t] cai (a última ≤ t); -1 antes da 1ª. */
        fun barHeadAt(t: Double): Int {
            var best = -1
            for (i in barHeads) if (secs[i] <= t + 1e-6) best = i else break
            return best
        }

        fun nearestBeat(t: Double): Int {
            var lo = 0
            var hi = secs.size
            while (lo < hi) { val m = (lo + hi) ushr 1; if (secs[m] < t) lo = m + 1 else hi = m }
            return when {
                lo >= secs.size -> secs.size - 1
                lo == 0 -> 0
                abs(secs[lo] - t) < abs(secs[lo - 1] - t) -> lo
                else -> lo - 1
            }
        }
    }

    fun grid(raw: String?): Grid? {
        val f = BeatMapJson.frames(raw) ?: return null
        if (f.size < 4) return null
        val n = f.size
        val inBar = BeatMapJson.ints(raw, "beatInBars", n) ?: IntArray(n) { it % 4 + 1 }
        val barNo = BeatMapJson.ints(raw, "barNumbers", n) ?: IntArray(n) { it / 4 + 1 }
        val dens = BeatMapJson.ints(raw, "timeSigDenominators", n)
        val subs = BeatMapJson.ints(raw, "localSubdivisions", n)
        val compound = BooleanArray(n) { dens != null && dens[it] == 8 && (subs == null || subs[it] == 3) }
        return Grid(DoubleArray(n) { f[it] / 48000.0 }, inBar, barNo, compound)
    }

    /**
     * Gira a numeração: [beats] = −1 põe o Tempo 1 um tempo antes, +1 um tempo depois. Batidas no mesmo lugar; os
     * rótulos (compasso, fórmula, subdivisão — inclusive os trechos 12/8) andam juntos.
     */
    fun rotate(raw: String, beats: Int, action: String = "rotateDownbeat"): String? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val f = o.optJSONArray("beatFrames") ?: return null
        val n = f.length()
        if (n < 8 || beats == 0) return if (beats == 0) raw else null
        for (key in LABEL_KEYS) {
            val a = o.optJSONArray(key)?.takeIf { it.length() == n } ?: continue
            val bpb = (0 until minOf(n, 16)).maxOf { a.optInt(it) }.coerceAtLeast(1)
            val out = JSONArray()
            for (i in 0 until n) {
                val j = i - beats
                when {
                    j in 0 until n -> out.put(a.get(j))
                    // pontas: a contagem do compasso continua (sem perder o Tempo 1 do início/fim)
                    key == "beatInBars" && j < 0 -> out.put(Math.floorMod(a.optInt(0) - 1 + j, bpb) + 1)
                    key == "beatInBars" -> out.put(Math.floorMod(a.optInt(n - 1) - 1 + (j - n + 1), bpb) + 1)
                    else -> out.put(a.get(j.coerceIn(0, n - 1)))
                }
            }
            o.put(key, out)
        }
        renumber(o, n)
        return finish(o, action)
    }

    /** Desliza a grade inteira [deltaFrames] (ajuste fino de fase); batidas fora de [0, total) saem. */
    fun shift(raw: String, deltaFrames: Long, totalFrames: Long, action: String = "phaseNudge"): String? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val f = o.optJSONArray("beatFrames") ?: return null
        val n = f.length()
        val total = if (totalFrames > 0L) totalFrames else o.optLong("trackFrames", Long.MAX_VALUE)
        val keep = (0 until n).filter { val p = f.getLong(it) + deltaFrames; p >= 0L && p < total }
        if (keep.size < 8) return null
        o.put("beatFrames", JSONArray().apply { keep.forEach { put(f.getLong(it) + deltaFrames) } })
        for (key in LABEL_KEYS + "localBpms") {
            val a = o.optJSONArray(key)?.takeIf { it.length() == n } ?: continue
            o.put(key, JSONArray().apply { keep.forEach { put(a.get(it)) } })
        }
        renumber(o, keep.size)
        return finish(o, action)
    }

    /**
     * "Cravar Tempo 1 agora": a batida mais perto do toque vira Tempo 1 e a grade inteira desliza até o toque
     * (o BPM e o desenho da grade não mudam).
     */
    fun crave(raw: String, tapFrame: Long, totalFrames: Long): String? {
        val g = grid(raw) ?: return null
        val j = g.nearestBeat(tapFrame / 48000.0)
        var d = -1
        for (i in g.barHeads) if (d < 0 || abs(i - j) < abs(d - j)) d = i
        val rotated = if (d >= 0 && d != j) rotate(raw, j - d, "craveDownbeat") ?: return null else raw
        val delta = tapFrame - Math.round(g.secs[j] * 48000.0)
        return shift(rotated, delta, totalFrames, "craveDownbeat")
    }

    private fun renumber(o: JSONObject, n: Int) {
        val inBar = o.optJSONArray("beatInBars")?.takeIf { it.length() == n } ?: return
        val bars = JSONArray()
        var bar = 0
        var first = -1
        for (i in 0 until n) {
            if (inBar.optInt(i) == 1) { bar++; if (first < 0) first = i }
            bars.put(bar)
        }
        o.put("barNumbers", bars)
        val f = o.getJSONArray("beatFrames")
        val down = f.getLong(if (first >= 0) first else 0)
        o.put("downbeatSample", down)
        o.put("firstBeatSample", down)
        o.put("gridAnchorSample", f.getLong(0))
    }

    private fun finish(o: JSONObject, action: String): String {
        o.put("source", "manual")
        o.put("isUserVerified", true)
        o.put("rhythmicConfidenceHigh", true)
        val me = o.optJSONObject("manualEdit") ?: JSONObject()
        me.put("edited", true)
        me.put("lastAction", action)
        me.put("downbeatSample", o.optLong("downbeatSample"))
        o.put("manualEdit", me)
        return o.toString()
    }
}

/** v7.6 — loops quantizados (1, 2, 4 ou 8 compassos) e Hot Cues cravados na cabeça do compasso (puro). */
object QuantLoop {
    val SIZES = intArrayOf(1, 2, 4, 8)

    /** Loop de [bars] compassos a partir da cabeça do compasso em que [posSec] cai; null sem compassos suficientes. */
    fun range(g: BeatgridOps.Grid, posSec: Double, bars: Int): Pair<Double, Double>? {
        val heads = g.barHeads
        if (heads.isEmpty() || bars <= 0) return null
        var k = heads.indexOfLast { g.secs[it] <= posSec + 1e-6 }
        if (k < 0) k = 0
        if (k + bars < heads.size) return g.secs[heads[k]] to g.secs[heads[k + bars]]
        // fim da faixa: o último loop inteiro que cabe
        val s = heads.size - 1 - bars
        return if (s >= 0) g.secs[heads[s]] to g.secs[heads[s + bars]] else null
    }

    /** Hot Cue: cabeça do compasso mais próxima de [posSec] (salto cravado no Tempo 1). */
    fun cueAt(g: BeatgridOps.Grid, posSec: Double): Double? {
        val heads = g.barHeads
        if (heads.isEmpty()) return null
        var best = heads[0]
        for (i in heads) if (abs(g.secs[i] - posSec) < abs(g.secs[best] - posSec)) best = i
        return g.secs[best]
    }

    /** Seções automáticas: início da faixa e cada troca entre compasso simples e composto (ex.: c. 79 12/8, c. 108 4/4). */
    fun sections(g: BeatgridOps.Grid): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>()
        val heads = g.barHeads
        if (heads.isEmpty()) return out
        out.add("c. ${g.barNo[heads[0]]}" to g.secs[heads[0]])
        for (k in 1 until heads.size) {
            val i = heads[k]
            val p = heads[k - 1]
            if (g.compound[i] == g.compound[p]) continue
            val pulses = if (k + 1 < heads.size) heads[k + 1] - i else 4
            out.add("c. ${g.barNo[i]} ${if (!g.compound[i]) "4/4" else if (pulses == 2) "6/8" else "12/8"}" to g.secs[i])
        }
        return out
    }
}
