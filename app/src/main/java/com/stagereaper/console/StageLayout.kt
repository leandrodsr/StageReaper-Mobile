package com.stagereaper.console

import kotlin.math.max
import kotlin.math.min

/**
 * v7.2.3 — Layout universal: TODAS as decisões de layout das telas saem daqui, a partir da classe da janela
 * ([StageWindow] / `LocalStageWindow`), e não mais de `isLandscape`. Kotlin puro: as mesmas regras alimentam as telas
 * e o teste geométrico (`StageLayoutTest`), que confere em celular compacto (360×800), padrão (412×915), dobrável
 * (600–839 dp) e tablet (≥ 840 dp), em pé e deitado, que nada essencial fica cortado ou sobreposto.
 *
 * Margens do sistema (`WindowInsets.safeDrawing`) são consideradas no pior caso: barra de status 24 dp + recorte da
 * câmera 32 dp, barra de navegação 48 dp (embaixo em pé; na lateral deitado).
 */
object StageLayout {
    const val STATUS_DP = 24
    const val CUTOUT_DP = 32
    const val NAV_BAR_DP = 48
    const val NAV_RAIL_DP = 84
    const val BOTTOM_BAR_DP = 80
    const val HEADER_DP = 112
    const val HEADER_COMPACT_DP = 56
    const val TWO_PANE_MIN_DP = 600
    const val MIN_SCORE_WIDTH_DP = 300
    const val MIN_SCORE_HEIGHT_DP = 200

    data class Rect(val x: Int, val y: Int, val w: Int, val h: Int) {
        val right: Int get() = x + w
        val bottom: Int get() = y + h
        fun inside(o: Rect): Boolean = x >= o.x && y >= o.y && right <= o.right && bottom <= o.bottom
        fun overlaps(o: Rect): Boolean = x < o.right && o.x < right && y < o.bottom && o.y < bottom
    }

    /** Peça essencial da tela; [minTouchDp] > 0 = alvo de toque (ação principal ≥ 56, demais ≥ 48). */
    data class Slot(val id: String, val rect: Rect, val minTouchDp: Int = 0)

    // ---------------- Decisões (usadas pelas telas) ----------------

    /** Cabeçalho compacto quando falta altura (celular deitado), não só por estar deitado (tablet deitado tem espaço). */
    fun compactHeader(w: StageWindow): Boolean = w.height == StageSizeClass.COMPACT

    fun twoPane(w: StageWindow): Boolean = contentWidth(w) >= TWO_PANE_MIN_DP && (w.landscape || w.widthDp > w.heightDp ||
        w.width == StageSizeClass.EXPANDED)

    fun mixerTwoColumns(w: StageWindow): Boolean = contentWidth(w) >= TWO_PANE_MIN_DP

    class Studio(val sidePanel: Boolean, val panelDp: Int, val panelEditDp: Int, val stackedPractice: Boolean)

    /** Estúdio: painel lateral deitado ou em tela larga (tablet/dobrável aberto em pé também). */
    fun studio(w: StageWindow): Studio {
        val side = w.landscape || w.width == StageSizeClass.EXPANDED
        val roomy = w.height != StageSizeClass.COMPACT
        val panel = if (roomy) 320 else 236
        val edit = if (roomy) 380 else 320
        // o painel nunca come a partitura: no mínimo MIN_SCORE_WIDTH_DP para ela
        val maxPanel = max(200, contentWidth(w) - MIN_SCORE_WIDTH_DP)
        return Studio(side, min(panel, maxPanel), min(edit, maxPanel), stackedPractice = side)
    }

    /** Gravar: em altura compacta o letreiro NO AR some (o visor já mostra REC) e o REC vem antes do visor. */
    fun recordCompact(w: StageWindow): Boolean = w.height == StageSizeClass.COMPACT

    /** Vídeo: prévia ao lado dos controles quando há largura (antes: só por estar deitado). */
    fun videoSideBySide(w: StageWindow): Boolean = w.landscape && contentWidth(w) >= TWO_PANE_MIN_DP

    fun dialogMaxWidthDp(w: StageWindow): Int = min(560, w.widthDp - 32)

    // ---------------- Geometria (área útil e peças essenciais) ----------------

    fun contentWidth(w: StageWindow): Int {
        val side = if (w.landscape) NAV_BAR_DP + CUTOUT_DP else 0
        val rail = if (w.useNavRail) NAV_RAIL_DP else 0
        return w.widthDp - side - rail
    }

    /** Área útil abaixo do cabeçalho, fora da barra de abas e das margens do sistema. */
    fun content(w: StageWindow): Rect {
        val top = (if (w.landscape) STATUS_DP else STATUS_DP + CUTOUT_DP) + (if (compactHeader(w)) HEADER_COMPACT_DP else HEADER_DP)
        val bottomInset = if (w.landscape) 0 else NAV_BAR_DP
        val bottomBar = if (w.useNavRail) 0 else BOTTOM_BAR_DP
        val left = (if (w.landscape) CUTOUT_DP else 0) + (if (w.useNavRail) NAV_RAIL_DP else 0)
        return Rect(left, top, contentWidth(w), w.heightDp - top - bottomInset - bottomBar)
    }

    /** Primeira tela (sem rolar) de cada aba: o que precisa aparecer inteiro e sem sobreposição. */
    fun essentials(screen: String, w: StageWindow): List<Slot> {
        val c = content(w)
        val pad = 12
        return when (screen) {
            "gravar" -> {
                // Cabine: (letreiro 56) + REC 92 + visor 120; com duas colunas a lista vai à direita
                val colW = if (twoPane(w)) (c.w - 3 * pad) / 2 else c.w - 2 * pad
                var y = c.y + pad + 14
                val out = ArrayList<Slot>()
                if (!recordCompact(w)) { out += Slot("letreiro", Rect(c.x + pad, y, colW, 56)); y += 56 + 12 }
                out += Slot("rec", Rect(c.x + pad, y, colW, 92), StageUi.MAIN_ACTION_MIN_DP); y += 92 + 12
                if (!recordCompact(w)) { out += Slot("visor", Rect(c.x + pad, y, colW, 120)) }
                if (twoPane(w)) out += Slot("lista", Rect(c.x + 2 * pad + colW, c.y + pad, colW, 120))
                out
            }
            "estudio" -> {
                val s = studio(w)
                if (s.sidePanel) {
                    val scoreW = c.w - s.panelDp
                    listOf(
                        Slot("partitura", Rect(c.x, c.y, scoreW, c.h)),
                        Slot("cabecalho", Rect(c.x + scoreW, c.y, s.panelDp, 56)),
                        Slot("play", Rect(c.x + scoreW + 10, c.y + 64, StageUi.MAIN_ACTION_MIN_DP, StageUi.MAIN_ACTION_MIN_DP),
                            StageUi.MAIN_ACTION_MIN_DP)
                    )
                } else {
                    val bottom = 72 + 8
                    listOf(
                        Slot("cabecalho", Rect(c.x, c.y, c.w, 56)),
                        Slot("partitura", Rect(c.x, c.y + 56, c.w, c.h - 56 - bottom)),
                        Slot("play", Rect(c.x + 10, c.bottom - bottom + 8, StageUi.MAIN_ACTION_MIN_DP, StageUi.MAIN_ACTION_MIN_DP),
                            StageUi.MAIN_ACTION_MIN_DP)
                    )
                }
            }
            "palco" -> listOf(
                Slot("tocar_vs", Rect(c.x + pad, c.y + pad, min(160, c.w - 2 * pad), StageUi.MAIN_ACTION_MIN_DP), StageUi.MAIN_ACTION_MIN_DP),
                Slot("metronomo", Rect(c.x + pad, c.y + pad + 56 + 8, c.w - 2 * pad, min(180, c.h - 56 - 3 * pad)))
            )
            "mixer" -> {
                val cols = if (mixerTwoColumns(w)) 2 else 1
                val colW = (c.w - (cols + 1) * pad) / cols
                List(cols) { Slot("coluna$it", Rect(c.x + pad + it * (colW + pad), c.y + pad, colW, min(200, c.h - 2 * pad))) }
            }
            "dialogo" -> {
                val dw = dialogMaxWidthDp(w)
                listOf(
                    Slot("caixa", Rect((w.widthDp - dw) / 2, STATUS_DP, dw, 200)),
                    Slot("acao", Rect((w.widthDp - dw) / 2 + 16, STATUS_DP + 120, dw - 32, StageUi.MAIN_ACTION_MIN_DP), StageUi.MAIN_ACTION_MIN_DP)
                )
            }
            else -> emptyList()
        }
    }

    /** Problemas de encaixe (vazio = ok): fora da área útil, sobreposição entre peças, alvo de toque pequeno. */
    fun problems(screen: String, w: StageWindow): List<String> {
        val area = if (screen == "dialogo") Rect(0, 0, w.widthDp, w.heightDp) else content(w)
        val slots = essentials(screen, w)
        val out = ArrayList<String>()
        for (s in slots) {
            if (s.rect.w <= 0 || s.rect.h <= 0) out += "${s.id}: tamanho ${s.rect.w}×${s.rect.h}"
            else if (!s.rect.inside(area)) out += "${s.id}: cortado (${s.rect} fora de $area)"
            if (s.minTouchDp > 0 && min(s.rect.w, s.rect.h) < s.minTouchDp) out += "${s.id}: alvo < ${s.minTouchDp} dp"
        }
        // play/ações ficam DENTRO do seu painel no Estúdio (não contam como sobreposição com o painel)
        val independent = slots.filterNot { screen == "estudio" && it.id == "play" || screen == "dialogo" && it.id == "acao" }
        for (i in independent.indices) for (j in i + 1 until independent.size)
            if (independent[i].rect.overlaps(independent[j].rect)) out += "${independent[i].id} × ${independent[j].id}: sobrepostos"
        if (screen == "estudio") {
            val score = slots.first { it.id == "partitura" }.rect
            if (score.w < MIN_SCORE_WIDTH_DP) out += "partitura estreita (${score.w} dp)"
            if (score.h < MIN_SCORE_HEIGHT_DP && !studio(w).sidePanel) out += "partitura baixa (${score.h} dp)"
        }
        return out
    }

    /** Janelas de referência do teste (largura × altura em dp). */
    val referenceWindows: List<Pair<String, StageWindow>> = listOf(
        "compacto em pé 360×800" to StageWindow.of(360, 800),
        "compacto deitado 800×360" to StageWindow.of(800, 360),
        "padrão em pé 412×915" to StageWindow.of(412, 915),
        "padrão deitado 915×412" to StageWindow.of(915, 412),
        "dobrável em pé 673×841" to StageWindow.of(673, 841),
        "dobrável deitado 841×673" to StageWindow.of(841, 673),
        "tablet em pé 800×1280" to StageWindow.of(800, 1280),
        "tablet deitado 1280×800" to StageWindow.of(1280, 800)
    )
    val screens = listOf("gravar", "estudio", "palco", "mixer", "dialogo")
}
