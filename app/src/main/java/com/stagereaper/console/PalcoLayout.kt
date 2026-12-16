package com.stagereaper.console

/**
 * V7.5 (ajuste do teste no S25) — regras de layout e rolagem do Palco, do cabeçalho e do painel ROTEAMENTO DE ÁUDIO.
 * Kotlin puro: as mesmas constantes que os composables usam são conferidas na JVM (StageV75Test), em retrato e em
 * paisagem, para nenhum controle ficar cortado.
 *
 * Alturas em dp medidas no S25 (360 × 780 dp de janela; ~640 dp úteis em pé, ~300 dp úteis deitado).
 */
internal object PalcoLayout {
    /** Card das sub-abas nunca menor que isto em retrato (antes ficava preso em ~35 dp). */
    const val SUBTABS_MIN_DP = 340f
    /** Fração da altura visível dada às sub-abas em retrato (a coluna inteira rola). */
    const val SUBTABS_VIEWPORT_FRACTION = 0.85f
    const val BPM_STEP_MIN_DP = 48
    /** Anel de BPM: teto no Modo A/C e no centro do Modo B. */
    const val RING_MAX_DP = 220
    const val RING_B_MAX_DP = 170
    /** Abaixo desta largura (dp) o Palco usa a barra horizontal; acima, o trilho vertical ao lado do global. */
    const val SUBNAV_RAIL_MIN_WIDTH_DP = 600f
    const val BPM_STEP_PAD_DP = 2
    /** Medidor de pico no cabeçalho em paisagem: barra + leitura + LED CLIP sem espremer. */
    const val METER_MIN_DP = 76
    /** Folga no fim das colunas roláveis (o último controle não encosta na borda). */
    const val SCROLL_BOTTOM_PAD_DP = 16

    // Coluna do Palco em retrato e coluna do Cockpit em paisagem SEMPRE roláveis; o painel de E/S também.
    const val PORTRAIT_COLUMN_SCROLLS = true
    const val LANDSCAPE_COCKPIT_SCROLLS = true
    const val IO_SHEET_SCROLLS = true
    const val IO_SHEET_SKIP_PARTIAL = true

    fun cockpitSpacingDp(compact: Boolean): Int = if (compact) 6 else 10

    /** Altura do card das sub-abas em retrato: ≥ 340 dp e ~85% da janela visível. */
    fun subTabsHeightDp(viewportDp: Float): Float = maxOf(SUBTABS_MIN_DP, viewportDp * SUBTABS_VIEWPORT_FRACTION)

    /** Alturas (dp) dos blocos do Cockpit em pilha (Modos A/C): anel com passos, VS, disparos, faders, Ajustes. */
    fun cockpitBlocksDp(compact: Boolean): FloatArray =
        if (compact) floatArrayOf(200f, 62f, 56f, 52f, 40f) else floatArrayOf(RING_MAX_DP.toFloat(), 66f, 56f, 52f, 40f)

    /** Cockpit deitado em 2 zonas: anel + passos (44%) e o resto (56%). */
    const val COCKPIT_LEFT_WEIGHT = 0.44f

    /** Mini-barra de transporte no rodapé de Letra, Loops, Mapa e VS. */
    const val MINI_TRANSPORT_DP = 46

    /** Zona direita do Cockpit deitado: música + progresso, disparos, Vol. Click / Vol. VS, Ajustes. */
    fun cockpitRightZoneDp(drawerOpen: Boolean): Float =
        62f + 56f + 52f + 40f + 3 * 6f + 20f + (if (drawerOpen) DRAWER_DP else 0f)

    /** Zona direita: onde termina o fader (padding + música/progresso + disparos + faders, sem Ajustes). */
    fun fadersBottomDp(): Float = 10f + 62f + 6f + 56f + 6f + 52f

    /** Zona esquerda: anel (quadrado na largura que sobra entre os passos) — a altura que ele pede. */
    fun ringSideDp(zoneWidthDp: Float): Float = minOf(RING_MAX_DP.toFloat(), zoneWidthDp - 2 * 56f - 16f - 20f)

    /** Altura útil do conteúdo da sub-aba (tira a mini-barra quando ela aparece). */
    fun paneHeightDp(viewportDp: Float, miniTransport: Boolean): Float = viewportDp - if (miniTransport) MINI_TRANSPORT_DP else 0

    /** Altura do conteúdo do Cockpit (com a gaveta Ajustes aberta ou não). */
    fun cockpitContentDp(compact: Boolean, drawerOpen: Boolean): Float {
        val blocks = cockpitBlocksDp(compact)
        val pad = if (compact) 20f else 28f
        return blocks.sum() + cockpitSpacingDp(compact) * (blocks.size - 1) + pad + (if (drawerOpen) DRAWER_DP else 0f)
    }

    const val DRAWER_DP = 300f

    /** Conteúdo do Palco em retrato: Cockpit + espaço + sub-abas + folga. */
    fun portraitContentDp(viewportDp: Float, drawerOpen: Boolean): Float =
        cockpitContentDp(false, drawerOpen) + 8f + subTabsHeightDp(viewportDp) + SCROLL_BOTTOM_PAD_DP

    /** Painel ROTEAMENTO DE ÁUDIO: título, 3–4 linhas de nomes, canais, VS, Click, atalhos e as 2 ações. */
    fun ioSheetContentDp(): Float = 24f + 4 * 22f + 20f + 2 * 44f + 44f + 48f + 6 * 10f + 16f

    /** Quanto a coluna rola (0 = cabe inteira). Com rolagem, tudo o que passa da janela é alcançável. */
    fun scrollRangeDp(contentDp: Float, viewportDp: Float, scrolls: Boolean): Float =
        if (!scrolls) 0f else maxOf(0f, contentDp - viewportDp)

    /** Todo controle visível ou alcançável rolando (o último bloco chega à tela). */
    fun allReachable(contentDp: Float, viewportDp: Float, scrolls: Boolean): Boolean =
        contentDp <= viewportDp || (scrolls && scrollRangeDp(contentDp, viewportDp, true) + viewportDp >= contentDp)

    /** Largura estimada de um rótulo curto (≈ 0,62 em por caractere, em dp a partir de sp). */
    fun labelWidthDp(label: String, fontSp: Float): Float = label.length * fontSp * 0.62f

    /** O rótulo cabe inteiro no botão de passo de BPM com o padding enxuto? */
    fun bpmLabelFits(label: String, buttonDp: Float): Boolean =
        labelWidthDp(label, 15f) + 2 * BPM_STEP_PAD_DP <= maxOf(buttonDp, BPM_STEP_MIN_DP.toFloat())
}
