package com.stagereaper.console

/**
 * v7.8e — quebra de linha da cifra na largura da tela. Um acorde fica preso à coluna (a sílaba) em que cai: a linha só
 * é cortada entre palavras, e nunca no meio de um acorde, então o par (acorde, sílaba) vai junto para a linha de baixo.
 * Cada pedaço sabe o próprio tempo e compasso, para o destaque andar com a música também dentro de uma linha longa.
 */
internal object CifraWrap {
    /** Acorde já com o nome final (transposto, ou "%" na repetição). [index] = posição em [CifraSync.chords] (−1 = sem tempo). */
    data class Chord(val col: Int, val name: String, val index: Int = -1, val timeSec: Double = Double.NaN) {
        val end: Int get() = col + name.length
    }

    /** Uma linha de tela: [text] e [chords] já com colunas contadas a partir do começo dela. */
    data class Row(val text: String, val chords: List<Chord>, val startSec: Double = 0.0, val bar: Int = 0)

    const val MIN_COLS = 8
    /** Folga para o começo de linha que cai alguns milissegundos antes da cabeça do compasso no mapa. */
    private const val BAR_EPS = 0.05

    /** Nome transposto pode ser mais largo que o original: empurra o vizinho, sempre com um espaço entre eles. */
    fun spread(chords: List<Chord>): List<Chord> {
        var free = 0
        return chords.sortedBy { it.col }.map { c -> c.copy(col = maxOf(c.col, free)).also { free = it.end + 1 } }
    }

    private fun wordStart(text: String, col: Int): Boolean =
        col >= text.length || text[col - 1] == ' ' || text[col - 1] == '-'

    private fun splitsChord(chords: List<Chord>, col: Int): Boolean = chords.any { it.col < col && it.end > col }

    /** Onde cortar: colunas de início de cada pedaço (a 1ª é sempre 0). */
    fun cuts(text: String, chords: List<Chord>, maxCols: Int): List<Int> {
        val width = maxOf(MIN_COLS, maxCols)
        val total = maxOf(text.length, chords.maxOfOrNull { it.end } ?: 0)
        val out = arrayListOf(0)
        while (total - out.last() > width) {
            val from = out.last()
            val range = (from + width) downTo (from + 1)
            val heads = chords.map { it.col }.toSet()
            val best = range.firstOrNull { c -> !splitsChord(chords, c) && (if (c < text.length) wordStart(text, c) else c in heads) }
                ?: range.firstOrNull { c -> !splitsChord(chords, c) && wordStart(text, c) }
                ?: range.firstOrNull { c -> !splitsChord(chords, c) }
                ?: (from + width)
            out.add(best)
        }
        return out
    }

    private fun piece(text: String, chords: List<Chord>, from: Int, to: Int): Pair<String, List<Chord>> =
        text.substring(minOf(from, text.length), minOf(to, text.length)).trimEnd() to
            chords.filter { it.col in from until to }.map { it.copy(col = it.col - from) }

    /** Quebra uma linha solta (cifra de texto, sem tempo). */
    fun wrap(text: String, chords: List<Chord>, maxCols: Int): List<Row> {
        val placed = spread(chords)
        val at = cuts(text, placed, maxCols)
        return at.mapIndexed { i, from ->
            val (t, c) = piece(text, placed, from, at.getOrElse(i + 1) { Int.MAX_VALUE })
            Row(t, c)
        }
    }

    /** Quebra as linhas sincronizadas. [barAt] = compasso num instante (0 = sem compassos). */
    fun timed(lines: List<CifraLayout.Line>, maxCols: Int, name: (CifraLayout.Placed) -> String, barAt: (Double) -> Int): List<Row> =
        lines.flatMap { line ->
            val chords = spread(line.chords.map { Chord(it.col, name(it), it.index, it.timeSec) })
            val at = cuts(line.text, chords, maxCols)
            val total = maxOf(line.cols, line.text.length, chords.lastOrNull()?.end ?: 0, 1)
            var start = line.startSec
            at.mapIndexed { i, from ->
                val (t, c) = piece(line.text, chords, from, at.getOrElse(i + 1) { Int.MAX_VALUE })
                if (i > 0) {
                    // o pedaço começa quando a música chega na coluna dele, sem passar do 1º acorde que é dele…
                    val byCol = line.startSec + (line.endSec - line.startSec) * from / total
                    val own = c.firstOrNull()?.timeSec ?: Double.MAX_VALUE
                    // …nem voltar para antes do último acorde do pedaço anterior
                    val before = chords.lastOrNull { it.col < from }?.timeSec ?: start
                    start = maxOf(start, before, minOf(byCol, own))
                }
                Row(t, c, start, barAt(start + BAR_EPS))
            }
        }

    /** A cifra de texto: linha de acordes + linha de letra viram um par só; o resto quebra sozinho. */
    fun plain(lines: List<String>, maxCols: Int): List<Row> {
        val out = ArrayList<Row>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i++]
            if (!StudioChordPro.isChordLine(line)) { out += wrap(line, emptyList(), maxCols); continue }
            val chords = Regex("\\S+").findAll(line).map { Chord(it.range.first, it.value) }.toList()
            val lyric = lines.getOrNull(i)?.takeIf { it.isNotBlank() && !StudioChordPro.isChordLine(it) }
            if (lyric != null) i++
            out += wrap(lyric.orEmpty(), chords, maxCols)
        }
        return out
    }

    /** Pedaço que contém [t] (0 antes do primeiro). */
    fun currentRow(rows: List<Row>, t: Double): Int = rows.indexOfLast { it.startSec <= t + 1e-6 }.coerceAtLeast(0)

    /**
     * Compasso num instante, na MESMA conta do player ([barProgress] sobre o mapa do VS). Antes a cifra contava os
     * compassos gravados na transcrição, a partir do primeiro inteiro: com anacruse ou mapa ajustado depois, dava 1 a menos.
     */
    fun barAt(map: BeatgridOps.Grid?, syncBars: List<Double>, t: Double): Int =
        barProgress(map, t.toFloat())?.first?.coerceAtLeast(1)
            ?: if (syncBars.size < 2) 0 else (kotlin.math.floor(CifraLayout.barPos(syncBars, t) + 1e-6).toInt() + 1).coerceAtLeast(1)
}
