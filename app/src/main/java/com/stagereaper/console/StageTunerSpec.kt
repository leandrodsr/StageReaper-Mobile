package com.stagereaper.console

import java.util.Locale

/**
 * V7.7.4 — medidas do Afinador no S25 (retrato e paisagem), testadas na JVM: grade simétrica sem buracos e orçamento
 * vertical para o gauge + controles + "Ouvir Tom Alvo" caberem sem rolar (o verticalScroll fica só de segurança).
 */
internal object TunerSpec {
    val MODES = listOf("Cromático / Cordas", "Bateria (Hz)")

    const val CARD_PAD_DP = 12
    const val TOP_EXTRA_DP = 2
    const val HEADER_DP = 32
    const val GAP_DP = 6
    const val STATUS_DP = 30
    const val READOUT_PORTRAIT_DP = 40
    const val READOUT_LANDSCAPE_DP = 28
    const val TOGGLE_DP = 36
    const val ROW_DP = 36
    const val TONE_DP = 40
    /** Paisagem: toggle e fileiras de 34 dp e o Ouvir Tom Alvo de 38 dp (gaps de 6 dp). */
    const val TOGGLE_LANDSCAPE_DP = 34
    const val ROW_LANDSCAPE_DP = 34
    const val TONE_LANDSCAPE_DP = 38

    fun toggleDp(landscape: Boolean) = if (landscape) TOGGLE_LANDSCAPE_DP else TOGGLE_DP
    fun rowDp(landscape: Boolean) = if (landscape) ROW_LANDSCAPE_DP else ROW_DP
    fun toneDp(landscape: Boolean) = if (landscape) TONE_LANDSCAPE_DP else TONE_DP

    /** Retrato: arco mais baixo (antes 1,85). Paisagem: altura fixa menor (raio um pouco menor). */
    const val DIAL_PORTRAIT_ASPECT = 2.5f
    const val DIAL_LANDSCAPE_DP = 96
    const val DIAL_LANDSCAPE_ASPECT = 2.0f

    /** Área útil do S25 (dp): retrato 780 − status 34 − cabeçalho 84 − barra 72 − gestos 48; paisagem 360 − 24 − 80. */
    const val S25_PORTRAIT_AVAILABLE_DP = 780 - 34 - 84 - 72 - 48
    const val S25_LANDSCAPE_AVAILABLE_DP = 360 - 24 - 80
    /** Padding vertical do painel (AdaptivePaneLayout) e espaço entre os cartões em pé. */
    const val PANE_PAD_DP = 12
    const val PANE_GAP_DP = 12

    /**
     * Fileiras simétricas: cordas = [Cromático | Drop D] + 3 × 2 cordas; bateria = 3 × 2 peças. Todas as peças da lista
     * original aparecem uma única vez, e cada fileira usa weight(1f) (2 ou 3 botões iguais).
     */
    fun rows(mode: Int): List<List<TunerPreset>> {
        val all = if (mode == 0) StageStudioExtensions.GUITAR_TARGETS else StageStudioExtensions.DRUM_TARGETS
        if (mode != 0) return all.chunked(3)
        val top = all.filter { it.label == "Cromático" || it.label == "Drop D" }
        val strings = all - top.toSet()
        return listOf(top) + strings.chunked(3)
    }

    fun centsText(cents: Float?): String = if (cents != null) String.format(Locale.US, "%+.1f cents", cents) else "--- cents"
    fun hzText(hasReadout: Boolean, hz: Float): String = if (hasReadout) String.format(Locale.US, "%.1f Hz", hz) else "--- Hz"
    fun toneLabel(hz: Float): String = String.format(Locale.US, "Ouvir Tom Alvo (%.1f Hz)", hz)

    private fun cardDp(content: Int) = 2 * CARD_PAD_DP + TOP_EXTRA_DP + content

    fun gaugeCardDp(landscape: Boolean, dialWidthDp: Float): Int = cardDp(
        HEADER_DP + GAP_DP +
            (if (landscape) DIAL_LANDSCAPE_DP + GAP_DP + READOUT_LANDSCAPE_DP
            else Math.ceil((dialWidthDp / DIAL_PORTRAIT_ASPECT).toDouble()).toInt() + 2 + READOUT_PORTRAIT_DP) +
            2 + STATUS_DP
    )

    fun targetsCardDp(mode: Int, landscape: Boolean = false): Int {
        val n = rows(mode).size
        return cardDp(toggleDp(landscape) + GAP_DP + n * rowDp(landscape) + (n - 1) * GAP_DP + GAP_DP + toneDp(landscape))
    }

    /** Retrato: os dois cartões empilhados + padding do painel. */
    fun portraitDp(screenWidthDp: Float): Int {
        val dialW = minOf(560f, screenWidthDp - 2 * PANE_PAD_DP - 2 * CARD_PAD_DP)
        return 2 * PANE_PAD_DP + gaugeCardDp(false, dialW) + PANE_GAP_DP + maxOf(targetsCardDp(0), targetsCardDp(1))
    }

    /** Paisagem: a coluna mais alta (cada uma tem o próprio padding de painel). */
    fun landscapeDp(): Int = 2 * PANE_PAD_DP + maxOf(gaugeCardDp(true, 0f), targetsCardDp(0, true), targetsCardDp(1, true))
}
