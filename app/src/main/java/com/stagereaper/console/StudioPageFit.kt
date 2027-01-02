package com.stagereaper.console

import alphaTab.model.Score
import kotlin.math.floor

/**
 * v7.8c-ui — partitura em Página com o aparelho deitado: escala e compassos por linha para 2 sistemas inteiros na altura do visor.
 * As alturas e larguras (em dp, na escala 1) foram medidas no alphaTab 1.8.4 com bateria e guitarra (pauta + TAB).
 */
internal object StudioPageFit {
    data class Fit(val scale: Double, val barsPerRow: Int)

    const val SYSTEMS = 2
    /** Margem do papel: o padrão do alphaTab (35 de cada lado) comia um compasso inteiro na tela estreita. */
    const val PAD_DP = 4.0
    private const val ONE_STAFF_DP = 110
    private const val STAFF_AND_TAB_DP = 215
    /** O 1º sistema tem andamento e fórmula de compasso em cima. */
    private const val FIRST_EXTRA_DP = 45
    private const val BEAT_DP = 15.0
    private const val BAR_EXTRA_DP = 20
    private const val CLEF_DP = 30
    private const val MAX_BARS = 3
    /** Abaixo disto os compassos a mais não valem a letra menor. */
    private const val MIN_COMFORT = 0.6
    private const val MIN_SCALE = 0.5
    private const val MAX_SCALE = 0.95

    fun systemDp(oneStaff: Boolean): Int = if (oneStaff) ONE_STAFF_DP else STAFF_AND_TAB_DP

    /** Altura dos [SYSTEMS] primeiros sistemas na escala [s]. */
    fun neededDp(s: Double, oneStaff: Boolean): Double = s * (SYSTEMS * systemDp(oneStaff) + FIRST_EXTRA_DP) + 2 * PAD_DP

    /** Maior escala em que [bars] compassos de [beats] figuras cabem na largura sem uma nota encostar na outra. */
    private fun widthScale(widthDp: Int, bars: Int, beats: Int): Double = (widthDp - 2 * PAD_DP) / (bars * (beats * BEAT_DP + BAR_EXTRA_DP) + CLEF_DP)

    /** [beats] = figuras num compasso cheio da música ([busyBeats]); [zoomPct] = A− / A+. */
    fun of(widthDp: Int, heightDp: Int, oneStaff: Boolean, beats: Int, zoomPct: Int): Fit {
        val n = beats.coerceIn(1, 32)
        val byHeight = (heightDp - 2 * PAD_DP) / (SYSTEMS * systemDp(oneStaff) + FIRST_EXTRA_DP)
        val bars = (MAX_BARS downTo 2).firstOrNull { widthScale(widthDp, it, n) >= minOf(byHeight, MIN_COMFORT) } ?: 1
        val base = floor(minOf(byHeight, widthScale(widthDp, bars, n), MAX_SCALE) * 20 + 1e-6) / 20
        val scale = Math.round(base.coerceAtLeast(MIN_SCALE) * zoomPct) / 100.0
        // aumentada, a linha perde compassos em vez de espremer as notas
        val fitting = (bars downTo 2).firstOrNull { zoomPct <= 100 || widthScale(widthDp, it, n) >= scale * 0.9 } ?: 1
        return Fit(scale, fitting)
    }

    /** Figuras de um compasso cheio: 9 em cada 10 compassos têm até isto (um só compasso denso não encolhe a música toda). */
    fun busyBeats(perBar: List<Int>): Int = perBar.filter { it > 0 }.sorted().let { if (it.isEmpty()) 8 else it[((it.size - 1) * 0.9).toInt()] }

    fun busyBeats(score: Score, trackIndex: Int): Int = busyBeats(runCatching {
        val staff = trackOf(score, trackIndex)!!.staves[0]
        (0 until staff.bars.length.toInt()).map { staff.bars[it].voices[0].beats.length.toInt() }
    }.getOrDefault(emptyList()))
}
