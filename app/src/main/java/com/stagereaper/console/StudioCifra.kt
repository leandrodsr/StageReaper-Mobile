package com.stagereaper.console

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * v6.4 — Cifra estilo Cifra Club: acordes coloridos sobre a letra, com o acorde atual destacado e rolagem automática
 * pelo playhead do VS.
 *
 * A transcrição grava ao lado do `cifra.txt` uma linha do tempo ([CifraSync]): trocas de acorde (s do VS), início de
 * cada compasso e blocos de atividade vocal (notas da Voz juntadas quando o respiro é < 1,2 s). A tela monta as
 * linhas na hora ([CifraLayout]) com a letra da música do Setlist: letra sincronizada (LRC) usa os próprios tempos;
 * letra simples é distribuída pelos blocos de voz, proporcional ao tamanho de cada linha.
 */
data class CifraSync(
    val chords: List<Pair<Double, String>>,
    val bars: List<Double>,
    val vocalBlocks: List<Pair<Double, Double>>
) {
    fun toJson(): String = JSONObject().apply {
        put("version", 1)
        put("chords", JSONArray().apply { chords.forEach { (t, n) -> put(JSONObject().put("t", t).put("name", n)) } })
        put("bars", JSONArray().apply { bars.forEach { put(it) } })
        put("vocal", JSONArray().apply { vocalBlocks.forEach { (a, b) -> put(JSONArray().put(a).put(b)) } })
    }.toString()

    companion object {
        fun fromJson(text: String): CifraSync? = runCatching {
            val o = JSONObject(text)
            val c = o.getJSONArray("chords")
            val b = o.optJSONArray("bars") ?: JSONArray()
            val v = o.optJSONArray("vocal") ?: JSONArray()
            CifraSync(
                List(c.length()) { c.getJSONObject(it).let { e -> e.getDouble("t") to e.getString("name") } },
                List(b.length()) { b.getDouble(it) },
                List(v.length()) { v.getJSONArray(it).let { p -> p.getDouble(0) to p.getDouble(1) } }
            )
        }.getOrNull()

        /** Blocos de canto: notas da voz juntadas quando o intervalo entre elas é < [gapSec]. */
        fun vocalBlocks(notes: List<Pair<Double, Double>>, gapSec: Double = 1.2): List<Pair<Double, Double>> {
            val out = ArrayList<Pair<Double, Double>>()
            for ((s, e) in notes.sortedBy { it.first }) {
                if (out.isNotEmpty() && s - out.last().second < gapSec) out[out.size - 1] = out.last().first to maxOf(out.last().second, e)
                else out.add(s to e)
            }
            return out
        }
    }
}

/**
 * v6.4 — Harmonia estabilizada pelo baixo, por meio-compasso:
 *  1. cada meio-compasso fica com o acorde da maioria das suas batidas (empate → o primeiro): some o "pisca" de uma
 *     batida só;
 *  2. meio-compasso sem acorde, mas com o baixo tocando a fundamental do acorde anterior → continua o anterior;
 *  3. baixo na 3ª ou na 5ª de um acorde maior/menor → inversão com barra (C/E, G/D); power chord não ganha barra;
 *     baixo fora do acorde = nota de passagem, ignorada.
 */
object CifraHarmony {
    private val ROOTS = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Classe de altura do baixo que mais soa em cada batida [beatSec[i], beatSec[i+1]) (−1 = sem baixo). */
    fun bassPcPerBeat(beatSec: DoubleArray, bass: List<Triple<Double, Double, Int>>): IntArray = IntArray(beatSec.size) { i ->
        val a = beatSec[i]
        val b = if (i + 1 < beatSec.size) beatSec[i + 1] else a + (if (i > 0) a - beatSec[i - 1] else 0.5)
        val w = DoubleArray(12)
        for ((s, e, p) in bass) {
            val ov = minOf(e, b) - maxOf(s, a)
            if (ov > 0) w[((p % 12) + 12) % 12] += ov
        }
        val best = w.indices.maxByOrNull { w[it] } ?: 0
        if (w[best] >= 0.25 * (b - a)) best else -1
    }

    /** [roots]/[quals] por batida (raiz −1 = sem acorde; qualidade 0 = power, 1 = maior, 2 = menor). */
    fun stabilize(roots: IntArray, quals: IntArray, bassPc: IntArray, beatsPerHalfBar: Int): List<String?> {
        val n = roots.size
        val out = ArrayList<String?>(n)
        val step = beatsPerHalfBar.coerceAtLeast(1)
        var prevRoot = -1
        var prevQual = 0
        var i = 0
        while (i < n) {
            val end = minOf(n, i + step)
            val votes = LinkedHashMap<Pair<Int, Int>, Int>()
            for (k in i until end) if (roots[k] >= 0) votes[roots[k] to quals.getOrElse(k) { 1 }] = (votes[roots[k] to quals.getOrElse(k) { 1 }] ?: 0) + 1
            var chord = votes.entries.maxByOrNull { it.value }?.key
            val bass = (i until end).map { bassPc.getOrElse(it) { -1 } }.filter { it >= 0 }.groupingBy { it }.eachCount()
                .maxByOrNull { it.value }?.key ?: -1
            if (chord == null && bass >= 0 && bass == prevRoot) chord = prevRoot to prevQual
            val name = chord?.let { (r, q) ->
                val base = ROOTS[r] + when (q) { 0 -> "5"; 2 -> "m"; else -> "" }
                val third = if (q == 2) 3 else 4
                val iv = ((bass - r) % 12 + 12) % 12
                if (q != 0 && bass >= 0 && (iv == 7 || iv == third)) "$base/${ROOTS[bass]}" else base
            }
            if (chord != null) { prevRoot = chord.first; prevQual = chord.second }
            for (k in i until end) out.add(name)
            i = end
        }
        return out
    }

    /** Trocas de acorde (tempo da batida, nome) — só onde o nome muda. */
    fun changes(beatSec: DoubleArray, names: List<String?>): List<Pair<Double, String>> {
        val out = ArrayList<Pair<Double, String>>()
        var last: String? = null
        for (i in beatSec.indices) {
            val nm = names.getOrNull(i) ?: continue
            if (nm != last) out.add(beatSec[i] to nm)
            last = nm
        }
        return out
    }
}

object CifraLayout {
    data class Placed(val col: Int, val name: String, val timeSec: Double, val index: Int)
    data class Line(val startSec: Double, val endSec: Double, val text: String, val chords: List<Placed>)

    private const val CHORD_ONLY_COLS = 32

    /** Linhas da letra sem acordes, rótulos de seção ("[Refrão]") e linhas vazias. */
    fun plainLyrics(text: String): List<String> = text.lines().map { it.trim() }
        .filter { it.isNotEmpty() && !StudioChordPro.isChordLine(it) && !(it.startsWith("[") && it.endsWith("]")) && !it.startsWith("{") }

    /** Tempos das linhas de letra simples: distribuídas pelos blocos de voz, proporcional ao número de caracteres. */
    fun timePlainLyrics(lines: List<String>, blocks: List<Pair<Double, Double>>): List<Triple<Double, Double, String>> {
        if (lines.isEmpty() || blocks.isEmpty()) return emptyList()
        val total = blocks.sumOf { it.second - it.first }
        if (total <= 0) return emptyList()
        val weights = lines.map { maxOf(4, it.length).toDouble() }
        val wSum = weights.sum()
        fun at(sung: Double): Pair<Double, Int> {
            var acc = 0.0
            for ((bi, b) in blocks.withIndex()) {
                val d = b.second - b.first
                if (sung <= acc + d + 1e-9) return (b.first + (sung - acc)) to bi
                acc += d
            }
            return blocks.last().second to blocks.lastIndex
        }
        val out = ArrayList<Triple<Double, Double, String>>()
        var cum = 0.0
        for ((i, l) in lines.withIndex()) {
            val (s, bs) = at(cum / wSum * total)
            cum += weights[i]
            val (e0, be) = at(cum / wSum * total)
            val e = if (be != bs) blocks[bs].second else e0
            out.add(Triple(s, maxOf(e, s + 0.5), l))
        }
        return out
    }

    /**
     * Monta as linhas: cada linha de letra recebe os acordes que tocam no seu trecho (o acorde que já soa no início
     * entra na coluna 0); trechos sem letra viram linhas só de acordes, de 2 em 2 compassos.
     */
    fun build(sync: CifraSync, lyrics: List<Triple<Double, Double, String>>): List<Line> {
        val chords = sync.chords.sortedBy { it.first }
        if (chords.isEmpty()) return lyrics.map { Line(it.first, it.second, it.third, emptyList()) }
        val songEnd = maxOf(chords.last().first + 4.0, sync.bars.lastOrNull() ?: 0.0, lyrics.lastOrNull()?.second ?: 0.0)
        val out = ArrayList<Line>()
        fun active(t: Double): Int = chords.indexOfLast { it.first <= t + 1e-6 }
        fun place(start: Double, end: Double, width: Int, text: String) {
            val placed = ArrayList<Placed>()
            var nextFree = 0
            val first = active(start)
            val idx = ArrayList<Int>()
            if (first >= 0) idx.add(first)
            for (k in chords.indices) if (chords[k].first > start + 1e-6 && chords[k].first < end - 1e-6) idx.add(k)
            for (k in idx.distinct()) {
                val (t, name) = chords[k]
                val frac = ((t - start) / (end - start)).coerceIn(0.0, 1.0)
                val col = maxOf(nextFree, (frac * width).roundToInt())
                placed.add(Placed(col, name, t, k))
                nextFree = col + name.length + 1
            }
            out.add(Line(start, end, text, placed))
        }
        fun instrumental(from: Double, to: Double) {
            if (to - from < 0.5) return
            val bars = sync.bars.filter { it > from + 1e-6 && it < to - 1e-6 }
            val cuts = ArrayList<Double>().apply { add(from); bars.forEachIndexed { i, b -> if (i % 2 == 1) add(b) }; add(to) }
            for (i in 0 until cuts.size - 1) if (cuts[i + 1] - cuts[i] >= 0.25) place(cuts[i], cuts[i + 1], CHORD_ONLY_COLS, "")
        }
        val lyr = lyrics.sortedBy { it.first }
        var t = minOf(chords.first().first, lyr.firstOrNull()?.first ?: Double.MAX_VALUE)
        for ((i, l) in lyr.withIndex()) {
            val next = lyr.getOrNull(i + 1)?.first ?: songEnd
            if (l.first > t + 0.5) instrumental(t, l.first)
            val end = minOf(next, maxOf(l.second, l.first + 0.5), l.first + 8.0).coerceAtLeast(l.first + 0.5)
            place(l.first, end, maxOf(l.third.length, 16), l.third)
            t = end
        }
        if (songEnd > t) instrumental(t, songEnd)
        return out
    }

    /** Índice do acorde que soa em [t] (−1 antes do primeiro). */
    fun currentChord(sync: CifraSync, t: Double): Int = sync.chords.indexOfLast { it.first <= t + 1e-6 }

    /** Índice da linha que contém [t] (0 antes da primeira). */
    fun currentLine(lines: List<Line>, t: Double): Int = lines.indexOfLast { it.startSec <= t + 1e-6 }.coerceAtLeast(0)
}
