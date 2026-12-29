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
        return CifraSpelling.respell(out)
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

/**
 * V7.5 — grafia enarmônica pelo tom estimado: o nativo sai sempre em sustenidos (G#, A#5, D#5); em Dó menor (= Mi♭
 * maior) a cifra certa é Ab, Bb5, Eb5. O tom é o maior (ou o relativo menor) cujos acordes diatônicos (I, IV, V maiores;
 * ii, iii, vi menores; power em qualquer grau) somam mais batidas; tons de F, Bb, Eb, Ab e Db escrevem em bemóis.
 */
object CifraSpelling {
    private val SHARP = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLAT = arrayOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
    private val FLAT_KEYS = setOf(5, 10, 3, 8, 1)
    private val MAJOR_DEG = intArrayOf(0, 5, 7)
    private val MINOR_DEG = intArrayOf(2, 4, 9)
    private val ROOT = Regex("^([A-G])([#b]?)(.*)$")

    private fun pc(letter: String, acc: String): Int =
        (SHARP.indexOf(letter) + when (acc) { "#" -> 1; "b" -> -1; else -> 0 } + 12) % 12

    /** Tom maior estimado (0 = C … 11 = B), ou −1 sem acordes. */
    fun majorKey(names: List<String?>): Int {
        val score = IntArray(12)
        var any = false
        for (n in names) {
            val m = ROOT.find(n?.substringBefore('/') ?: continue) ?: continue
            val r = pc(m.groupValues[1], m.groupValues[2])
            val q = m.groupValues[3]
            any = true
            for (k in 0 until 12) {
                val deg = ((r - k) % 12 + 12) % 12
                val fits = when {
                    q.startsWith("5") -> deg in MAJOR_DEG || deg in MINOR_DEG
                    q.startsWith("m") && !q.startsWith("maj") -> deg in MINOR_DEG
                    else -> deg in MAJOR_DEG
                }
                if (fits) score[k] += 2
                if (deg == 0 || (deg == 9 && q.startsWith("m"))) score[k] += 1
            }
        }
        if (!any) return -1
        return score.indices.maxByOrNull { score[it] } ?: -1
    }

    fun flats(names: List<String?>): Boolean = majorKey(names) in FLAT_KEYS

    fun spell(name: String, flats: Boolean): String {
        val table = if (flats) FLAT else SHARP
        fun one(part: String): String {
            val m = ROOT.find(part) ?: return part
            return table[pc(m.groupValues[1], m.groupValues[2])] + m.groupValues[3]
        }
        val slash = name.indexOf('/')
        return if (slash < 0) one(name) else one(name.substring(0, slash)) + "/" + one(name.substring(slash + 1))
    }

    fun respell(names: List<String?>): List<String?> {
        val f = flats(names)
        return names.map { it?.let { n -> spell(n, f) } }
    }

    /** Cifras já salvas (sustenidos de antes da V7.5) ganham a mesma grafia na tela. */
    fun respell(sync: CifraSync): CifraSync {
        val f = flats(sync.chords.map { it.second })
        return sync.copy(chords = sync.chords.map { (t, n) -> t to spell(n, f) })
    }
}

object CifraLayout {
    /**
     * [repeat] (V7.5): é o mesmo acorde que já fechava a linha anterior, só repetido no começo desta linha — a tela
     * mostra "%" (repetição) em vez de "7 Cm · 9 Cm"; a linha e o número do compasso continuam (navegação intacta).
     */
    data class Placed(val col: Int, val name: String, val timeSec: Double, val index: Int, val repeat: Boolean = false)
    /** [bar]: número do compasso (1 = primeiro do .beatmap) em que a linha começa; 0 = sem compassos. [cols]: colunas da linha inteira. */
    data class Line(val startSec: Double, val endSec: Double, val text: String, val chords: List<Placed>, val bar: Int = 0, val cols: Int = 0)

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

    /** Posição fracionária em compassos (interpola entre os inícios de compasso do .beatmap; extrapola nas bordas). */
    fun barPos(bars: List<Double>, t: Double): Double {
        if (bars.size < 2) return 0.0
        var i = bars.indexOfLast { it <= t }.coerceIn(0, bars.size - 2)
        if (t < bars[0]) i = 0
        return i + (t - bars[i]) / (bars[i + 1] - bars[i])
    }

    private fun barTime(bars: List<Double>, pos: Double): Double {
        val i = kotlin.math.floor(pos).toInt().coerceIn(0, bars.size - 2)
        return bars[i] + (pos - i) * (bars[i + 1] - bars[i])
    }

    /**
     * v6.5 — linhas presas aos COMPASSOS do .beatmap: cada linha de letra começa no meio-compasso mais próximo do seu
     * tempo e dura compassos inteiros/meios; a coluna de cada acorde é a posição dele em compassos × colunas por
     * compasso (não mais a proporção de caracteres). Trechos sem letra viram linhas de 2 compassos. Sem compassos,
     * cai na divisão por tempo da v6.4.
     */
    fun build(sync: CifraSync, lyrics: List<Triple<Double, Double, String>>): List<Line> {
        val chords = sync.chords.sortedBy { it.first }
        if (chords.isEmpty()) return lyrics.map { Line(it.first, it.second, it.third, emptyList()) }
        val bars = sync.bars.sorted()
        if (bars.size < 2) return buildByTime(chords, lyrics, sync.bars)
        val songEnd = maxOf(chords.last().first + 4.0, bars.last(), lyrics.lastOrNull()?.second ?: 0.0)
        val out = ArrayList<Line>()
        fun active(t: Double): Int = chords.indexOfLast { it.first <= t + 1e-6 }
        fun pos(t: Double) = barPos(bars, t)
        fun place(start: Double, end: Double, text: String) {
            val nb = (pos(end) - pos(start)).coerceAtLeast(0.5)
            val colsPerBar = maxOf(8, kotlin.math.ceil(text.length / nb).toInt())
            val idx = ArrayList<Int>()
            active(start).takeIf { it >= 0 }?.let { idx.add(it) }
            for (k in chords.indices) if (chords[k].first > start + 1e-6 && chords[k].first < end - 1e-6) idx.add(k)
            var nextFree = 0
            val prevLast = out.lastOrNull()?.chords?.lastOrNull()?.index
            val placed = idx.distinct().map { k ->
                val (t, name) = chords[k]
                val col = maxOf(nextFree, ((pos(t) - pos(start)).coerceAtLeast(0.0) * colsPerBar).roundToInt())
                val rep = k == prevLast && t < start - 1e-6
                nextFree = col + (if (rep) 1 else name.length) + 1
                Placed(col, name, t, k, rep)
            }
            out.add(Line(start, end, text, placed, kotlin.math.floor(pos(start) + 1e-6).toInt() + 1,
                (nb * colsPerBar).roundToInt()))
        }
        fun instrumental(from: Double, to: Double) {
            var a = from
            while (to - a > 0.25) {
                val b = minOf(to, barTime(bars, kotlin.math.floor(pos(a) + 1e-6) + 2.0))
                if (b - a < 0.25) break
                place(a, b, "")
                a = b
            }
        }
        // inícios das linhas de letra presos ao meio-compasso mais próximo, sempre crescentes
        val lyr = lyrics.sortedBy { it.first }
        val starts = ArrayList<Double>()
        for (l in lyr) {
            var p = Math.round(pos(l.first) * 2.0) / 2.0
            if (starts.isNotEmpty()) p = maxOf(p, pos(starts.last()) + 0.5)
            starts.add(barTime(bars, p))
        }
        var t = barTime(bars, kotlin.math.floor(pos(minOf(chords.first().first, starts.firstOrNull() ?: Double.MAX_VALUE)) + 1e-6))
        for ((i, l) in lyr.withIndex()) {
            val st = starts[i]
            if (st > t + 0.25) instrumental(t, st)
            val next = starts.getOrNull(i + 1) ?: songEnd
            val ownEnd = barTime(bars, maxOf(Math.round(pos(l.second) * 2.0) / 2.0, pos(st) + 0.5))
            val end = minOf(next, ownEnd, barTime(bars, pos(st) + 4.0))
            place(st, end, l.third)
            t = end
        }
        if (songEnd > t + 0.25) instrumental(t, songEnd)
        return out
    }

    /** Divisão por tempo (v6.4) — só quando a cifra não tem compassos gravados. */
    private fun buildByTime(chords: List<Pair<Double, String>>, lyrics: List<Triple<Double, Double, String>>, barsIn: List<Double>): List<Line> {
        val songEnd = maxOf(chords.last().first + 4.0, barsIn.lastOrNull() ?: 0.0, lyrics.lastOrNull()?.second ?: 0.0)
        val out = ArrayList<Line>()
        fun place(start: Double, end: Double, width: Int, text: String) {
            val idx = ArrayList<Int>()
            chords.indexOfLast { it.first <= start + 1e-6 }.takeIf { it >= 0 }?.let { idx.add(it) }
            for (k in chords.indices) if (chords[k].first > start + 1e-6 && chords[k].first < end - 1e-6) idx.add(k)
            var nextFree = 0
            out.add(Line(start, end, text, idx.distinct().map { k ->
                val (t, name) = chords[k]
                val col = maxOf(nextFree, (((t - start) / (end - start)).coerceIn(0.0, 1.0) * width).roundToInt())
                nextFree = col + name.length + 1
                Placed(col, name, t, k)
            }, cols = width))
        }
        var t = minOf(chords.first().first, lyrics.firstOrNull()?.first ?: Double.MAX_VALUE)
        for ((i, l) in lyrics.sortedBy { it.first }.withIndex()) {
            if (l.first > t + 0.5) { var a = t; while (l.first - a > 0.5) { val b = minOf(l.first, a + 8.0); place(a, b, CHORD_ONLY_COLS, ""); a = b } }
            val next = lyrics.getOrNull(i + 1)?.first ?: songEnd
            val end = minOf(next, l.first + 8.0).coerceAtLeast(l.first + 0.5)
            place(l.first, end, maxOf(l.third.length, 16), l.third)
            t = end
        }
        var a = t
        while (songEnd - a > 0.5) { val b = minOf(songEnd, a + 8.0); place(a, b, CHORD_ONLY_COLS, ""); a = b }
        return out
    }

    /** Índice do acorde que soa em [t] (−1 antes do primeiro). */
    fun currentChord(sync: CifraSync, t: Double): Int = sync.chords.indexOfLast { it.first <= t + 1e-6 }

    /** Índice da linha que contém [t] (0 antes da primeira). */
    fun currentLine(lines: List<Line>, t: Double): Int = lines.indexOfLast { it.startSec <= t + 1e-6 }.coerceAtLeast(0)
}

/**
 * v7.1 (Frente 1, D1) — Cifra pelas "Notas transcritas": monta o mesmo piano-roll [quadros × 88] que o Basic Pitch
 * entrega ao decodificador de acordes (C++ `chordsPerBeat`), só que a partir das notas já transcritas (guitarra,
 * baixo, teclado, outros). Zero modelo extra. Kotlin puro (testado em `NoteChordsTest`).
 */
object NoteChords {
    const val KEYS = 88
    private const val MIDI_OFFSET = 21
    private const val HOP_SEC = 256.0 / 22050.0
    private const val ANNOT_FRAMES = 172
    /** Mesmo deslocamento de janela do Basic Pitch (`basicPitchFrameTime` em StudioTranscribe.cpp). */
    private const val WINDOW_OFFSET = HOP_SEC * (ANNOT_FRAMES - (43844.0 / 256.0)) + 0.0018

    val HARMONIC_PARTS = setOf(StudioTranscriber.Part.GUITAR, StudioTranscriber.Part.BASS, StudioTranscriber.Part.KEYS, StudioTranscriber.Part.OTHER)

    /**
     * V7.5 (S25 F7): a Cifra "Notas transcritas" sai das pistas FINAIS do pós-processamento (as mesmas do SYNTH/MIDI);
     * antes vinha das notas cruas do MuScriptor (Dragon Ring: Cifra 3479 notas = 1988 + 1491, com 1854 + 1379 finais).
     */
    fun byNotesEngine(enginesKey: String): Boolean = enginesKey.contains("CHORDS=NOTES")

    fun harmonicNotes(parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>): List<StudioTranscriber.TxNote> =
        parts.filter { it.first in HARMONIC_PARTS }.flatMap { it.second }

    /** Cifra (por batida) + sincronia a partir das pistas dadas, na grade [grid]; null sem notas/decodificador. */
    fun fromParts(grid: TxGrid, parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>): Pair<List<String?>, CifraSync>? {
        val harmonic = harmonicNotes(parts)
        if (harmonic.isEmpty() || grid.frames.size < 2) return null
        val roll = pianoRoll(harmonic.map { Triple(it.start, it.end, it.key) })
        val nf = frames(roll)
        if (nf <= 0) return null
        val nb = grid.frames.size
        val vsBeat = DoubleArray(nb) { grid.frames[it] / 48000.0 }
        val pairs = StudioTranscribeNative.chords(roll, nf, vsBeat)
        if (pairs.isEmpty()) return null
        val roots = IntArray(nb) { pairs.getOrElse(2 * it) { -1 } }
        val quals = IntArray(nb) { pairs.getOrElse(2 * it + 1) { 0 } }
        val bass = parts.firstOrNull { it.first == StudioTranscriber.Part.BASS }?.second.orEmpty().map { Triple(it.start, it.end, it.key) }
        val cb = CifraHarmony.stabilize(roots, quals, CifraHarmony.bassPcPerBeat(vsBeat, bass), maxOf(1, grid.num / 2))
        val barQ = grid.barQuarters
        val bars = (0 until nb).filter { val q = grid.quarterPos[it] / barQ; kotlin.math.abs(q - Math.round(q)) < 1e-3 }.map { vsBeat[it] }
        val voice = parts.firstOrNull { it.first == StudioTranscriber.Part.VOCALS }?.second.orEmpty().map { it.start to it.end }
        return cb to CifraSync(CifraHarmony.changes(vsBeat, cb), bars, CifraSync.vocalBlocks(voice))
    }

    fun frameTime(frame: Int): Double = frame * HOP_SEC - WINDOW_OFFSET * kotlin.math.floor(frame.toDouble() / ANNOT_FRAMES)

    fun frames(roll: FloatArray): Int = roll.size / KEYS

    /** Notas (início s, fim s, MIDI) → piano-roll 0/1. Notas fora de 21–108 ou com duração ≤ 0 são ignoradas. */
    fun pianoRoll(notes: List<Triple<Double, Double, Int>>, maxSec: Double = 3600.0): FloatArray {
        val valid = notes.filter { it.second > it.first && it.first >= -1.0 && it.third in MIDI_OFFSET until MIDI_OFFSET + KEYS && it.first.isFinite() && it.second.isFinite() }
        if (valid.isEmpty()) return FloatArray(0)
        val endSec = minOf(maxSec, valid.maxOf { it.second })
        var n = 0
        while (frameTime(n) <= endSec && n < 2_000_000) n++
        val roll = FloatArray(n * KEYS)
        val times = DoubleArray(n) { frameTime(it) }
        for ((s, e, k) in valid) {
            var f = java.util.Arrays.binarySearch(times, s).let { if (it < 0) -it - 1 else it }
            while (f < n && times[f] < e) {
                roll[f * KEYS + (k - MIDI_OFFSET)] = 1f
                f++
            }
        }
        return roll
    }
}
