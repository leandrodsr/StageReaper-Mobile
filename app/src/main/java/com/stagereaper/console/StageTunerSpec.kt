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

    // ---------------- V7.7.4b: paisagem real do S25 ----------------

    /** Arco compacto + linha única "nota | cents | Hz" sempre que o painel abriu em duas colunas. */
    fun compactGauge(paneTwoColumns: Boolean): Boolean = paneTwoColumns

    /** Toggle: "Cromático / Cordas" só se couber com folga; senão "Crom./Cordas" e, no limite, "Cordas". */
    const val MODE_FONT_SP = 12
    const val MODE_PAD_DP = 8
    /** Largura de um rótulo bold (0,55 em por caractere; "Cromático / Cordas" medido no S25: 0,523) + padding dos dois lados + 3 dp da pílula. */
    fun labelWidthDp(text: String, fontSp: Int = MODE_FONT_SP, padDp: Int = MODE_PAD_DP): Float = text.length * 0.55f * fontSp + 2 * padDp + 6f

    /** v7.8c-ui: no S25 deitado (~130 dp por lado) o nome completo cabe com letra de 11 sp e margem de 4 dp. */
    const val MODE_TIGHT_FONT_SP = 11
    const val MODE_TIGHT_PAD_DP = 4
    fun modeTight(segmentWidthDp: Float): Boolean =
        labelWidthDp(MODES[0]) > segmentWidthDp && labelWidthDp(MODES[0], MODE_TIGHT_FONT_SP, MODE_TIGHT_PAD_DP) <= segmentWidthDp

    fun modeLabel(idx: Int, segmentWidthDp: Float): String {
        if (idx != 0 || modeTight(segmentWidthDp)) return MODES[idx]
        return listOf(MODES[0], "Crom./Cordas", "Cordas").firstOrNull { labelWidthDp(it) <= segmentWidthDp } ?: "Cordas"
    }

    /** Geometria do arco (dp), igual ao desenho: trilha 13 dp para dentro, traços a partir de 19,5 dp do aro. */
    const val TICK_INSET_DP = 19.5f
    fun majorTickDp(compact: Boolean): Float = if (compact) 10f else 13f

    data class ArcLabel(val cents: Int, val text: String, val x: Float, val y: Float, val w: Float, val h: Float, val fontDp: Float)

    /** v7.8c-ui: sem o "0": o ponteiro em repouso e a risca verde passavam por cima dele, e a própria risca já marca o centro. */
    fun arcLabelCents(compact: Boolean): List<Int> = if (compact) listOf(-50, -25, 25, 50) else (-50..50 step 10).filter { it != 0 }

    /**
     * Rótulos do arco em dp relativos ao pivô (x direita, y para baixo; caixa centrada em x,y). O recuo radial soma a
     * meia-largura × |cos| + a meia-altura × |sin| da caixa: as pontas (-50/+50, quase horizontais) não raspam nos traços.
     */
    fun labelLayout(radiusDp: Float, compact: Boolean): List<ArcLabel> {
        if (compact) return build(radiusDp, arcLabelCents(true), (radiusDp * 0.12f).coerceIn(8f, 10f), majorTickDp(true))
        // de pé: números a cada 10 só se nenhum encostar no vizinho; senão os 5 espaçados (mesma fonte)
        val full = build(radiusDp, arcLabelCents(false), 11f, majorTickDp(false))
        return if (noCollision(full)) full else build(radiusDp, arcLabelCents(true), 11f, majorTickDp(false))
    }

    fun noCollision(ls: List<ArcLabel>): Boolean = ls.indices.none { i -> (i + 1 until ls.size).any { j -> overlaps(ls[i], ls[j]) } }

    private fun build(radiusDp: Float, cents: List<Int>, font: Float, majorTick: Float): List<ArcLabel> {
        val tickInner = radiusDp - TICK_INSET_DP - majorTick
        return cents.map { c ->
            val text = if (c > 0) "+$c" else "$c"
            val w = text.length * 0.62f * font
            val h = font
            val rad = Math.toRadians((270f + c / 50f * 75f).toDouble())
            val dx = Math.cos(rad).toFloat()
            val dy = Math.sin(rad).toFloat()
            val r = tickInner - (w / 2f * kotlin.math.abs(dx) + h / 2f * kotlin.math.abs(dy)) - 2f
            ArcLabel(c, text, dx * r, dy * r, w, h, font)
        }
    }

    /** Duas caixas se sobrepõem? */
    fun overlaps(a: ArcLabel, b: ArcLabel): Boolean =
        kotlin.math.abs(a.x - b.x) < (a.w + b.w) / 2f && kotlin.math.abs(a.y - b.y) < (a.h + b.h) / 2f

    /** A caixa inteira fica dentro do círculo onde começam os traços maiores (não encosta neles). */
    fun clearOfTicks(l: ArcLabel, radiusDp: Float, compact: Boolean): Boolean {
        val limit = radiusDp - TICK_INSET_DP - majorTickDp(compact)
        return listOf(-1f, 1f).all { sx -> listOf(-1f, 1f).all { sy ->
            val px = l.x + sx * l.w / 2f
            val py = l.y + sy * l.h / 2f
            Math.hypot(px.toDouble(), py.toDouble()) <= limit + 0.01
        } }
    }

    /**
     * v7.8c-ui: ♭ / ♯ embaixo da linha de base, sob as pontas do arco: lá não passam o ponteiro, os números nem os traços, e
     * por isso aparecem nos dois modos e sempre com contraste cheio. A letra cabe nos [PIVOT_SPACE_DP] sob a base.
     */
    const val PIVOT_SPACE_DP = 14f
    const val ACCIDENTAL_X = 0.80f
    const val ACCIDENTAL_DP = 14f
    /** Linha de escrita: quanto abaixo da base (a letra sobe ~0,75 da altura). */
    const val ACCIDENTAL_DROP_DP = 13f
}
