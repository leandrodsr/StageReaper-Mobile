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
    /** v7.8c-ui: cabeçalho deitado numa linha só. */
    const val HEADER_COMPACT_DP = 40
    const val TWO_PANE_MIN_DP = 600
    const val MIN_SCORE_WIDTH_DP = 300
    const val MIN_SCORE_HEIGHT_DP = 200

    // ---------------- v7.3: Estúdio em modo foco ----------------
    /** Linha fina que substitui banda + IN/OUT/Tela + HUD no Estúdio. */
    const val FOCUS_BAR_DP = 40
    /** Linha do título do Estúdio (título, A/B, editar, menu). */
    const val STUDIO_TOP_ROW_DP = 52
    /** Painel de baixo (em pé) com a gaveta fechada: transporte 56 + 3 categorias (52, ícone + LED + resumo) + espaços. */
    const val STUDIO_PANEL_CLOSED_DP = 8 + 56 + 6 + 52 + 8
    /** O painel de controles em pé nunca passa disto da altura da janela. */
    const val STUDIO_PANEL_MAX_FRACTION = 0.30f
    /** Faixa de partitura pedida (fração da altura livre) com as gavetas fechadas. */
    const val STUDIO_SCORE_MIN_SHARE = 0.65f
    /** Altura de um sistema "partitura + TAB" do alphaTab em escala 1 (cifras, tempo, pauta, TAB e respiro). */
    const val ALPHATAB_SYSTEM_DP = 380
    /** Barra lateral: alvo mínimo por aba e respiro em cima/embaixo. */
    const val RAIL_ITEM_MIN_DP = 44
    const val RAIL_PAD_DP = 6
    /** V7.5 (S25): folga extra abaixo da última aba (divisória com a barra inferior). */
    const val RAIL_BOTTOM_GAP_DP = 8

    /** v7.8c-ui: altura da linha do rótulo; sem ela o Compose usa 24 sp e o topo do ícone saía cortado. */
    const val RAIL_LINE = 1.25f

    /** V7.5 (S25): altura mínima de uma aba da barra lateral: ícone 18 + rótulo 11 sp × fonte do sistema + respiros. */
    fun railItemMinDp(fontScale: Float): Int =
        maxOf(RAIL_ITEM_MIN_DP, kotlin.math.ceil(18f + 4f + 11f * 1.3f * fontScale.coerceAtLeast(1f) + 8f).toInt())

    /** v7.8c-ui: letra dos rótulos da barra lateral: a maior (até 11 sp) em que o nome mais longo cabe inteiro em [availableDp]. */
    fun railLabelSp(availableDp: Float, longest: Int, fontScale: Float): Float =
        (availableDp / (longest.coerceAtLeast(1) * 0.58f * fontScale.coerceAtLeast(0.5f))).coerceIn(7f, 11f)

    // ---------------- v7.8c: medidas do Vídeo (a tela usa estas mesmas constantes) ----------------
    const val VIDEO_RAIL_DP = 96
    /** Deitado: faixa de cima (chips + VU) e pílula de zoom por cima da imagem. */
    const val VIDEO_TOP_DP = 76
    /** Em pé: faixa preta acima da imagem e deck do REC na base. */
    const val VIDEO_STRIP_DP = 44
    const val VIDEO_DECK_DP = 96
    /** Deitado: a linha de texto do topo (embaixo dela vem a tira do VU). */
    const val VIDEO_TOP_ROW_DP = 40
    const val VIDEO_ZOOM_W_DP = 260
    const val VIDEO_ZOOM_H_DP = 42
    /** Em pé: faixa de controles na base; os popovers só usam o que sobra acima dela. */
    const val VIDEO_BOTTOM_DP = 330

    data class Rect(val x: Int, val y: Int, val w: Int, val h: Int) {
        val right: Int get() = x + w
        val bottom: Int get() = y + h
        fun inside(o: Rect): Boolean = x >= o.x && y >= o.y && right <= o.right && bottom <= o.bottom
        fun overlaps(o: Rect): Boolean = x < o.right && o.x < right && y < o.bottom && o.y < bottom
    }

    /** Peça essencial da tela; [minTouchDp] > 0 = alvo de toque (ação principal ≥ 56, demais ≥ 48). */
    data class Slot(val id: String, val rect: Rect, val minTouchDp: Int = 0)

    // ---------------- Decisões (usadas pelas telas) ----------------

    /**
     * V7.5: o cabeçalho global de 2 linhas (StageGlobalHeader.kt) vale em pé e deitado, então o StageReaperApp sempre
     * escolhe o ramo do cabeçalho compacto (o mesmo código dele, sem mudar o DEX). A altura reservada na geometria
     * continua pela classe de altura ([headerReserveCompact]).
     */
    @Suppress("UNUSED_PARAMETER")
    fun compactHeader(w: StageWindow): Boolean = true

    /** Reserva de altura do cabeçalho na geometria: menor quando falta altura (celular deitado). */
    fun headerReserveCompact(w: StageWindow): Boolean = w.height == StageSizeClass.COMPACT

    fun twoPane(w: StageWindow): Boolean = contentWidth(w) >= TWO_PANE_MIN_DP && (w.landscape || w.widthDp > w.heightDp ||
        w.width == StageSizeClass.EXPANDED)

    fun mixerTwoColumns(w: StageWindow): Boolean = contentWidth(w) >= TWO_PANE_MIN_DP

    /** V7.7.4b: a regra única do AdaptivePaneLayout (largura real do painel ≥ 560 dp e deitado/largo/expandido). */
    const val ADAPTIVE_TWO_PANE_MIN_DP = 560f
    fun adaptiveTwoPane(maxWidthDp: Float, maxHeightDp: Float, landscape: Boolean, expanded: Boolean): Boolean =
        maxWidthDp >= ADAPTIVE_TWO_PANE_MIN_DP && (landscape || maxWidthDp > maxHeightDp || expanded)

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

    /** Gravar: em altura compacta o visor fica ao lado do relógio e o rótulo ao lado do REC (a ordem é a mesma). */
    fun recordCompact(w: StageWindow): Boolean = w.height == StageSizeClass.COMPACT

    /** Vídeo: prévia ao lado dos controles quando há largura (antes: só por estar deitado). */
    fun videoSideBySide(w: StageWindow): Boolean = w.landscape && contentWidth(w) >= TWO_PANE_MIN_DP

    fun dialogMaxWidthDp(w: StageWindow): Int = min(560, w.widthDp - 32)

    /** v7.3: altura de cada aba na barra lateral (que agora ocupa a altura inteira da tela, sem o cabeçalho em cima). */
    fun railItemDp(heightDp: Int, items: Int): Int = ((heightDp - 2 * RAIL_PAD_DP) / items.coerceAtLeast(1)).coerceAtMost(64)

    /** Altura útil da barra lateral numa janela (fora da barra de status; em paisagem a navegação fica de lado). */
    fun railHeightDp(w: StageWindow): Int = w.heightDp - STATUS_DP - (if (w.landscape) 0 else NAV_BAR_DP)

    /** v7.3: teto do painel de controles do Estúdio em pé (30% da altura da janela). */
    fun studioPanelMaxDp(w: StageWindow): Int = (w.heightDp * STUDIO_PANEL_MAX_FRACTION).toInt()

    /**
     * v7.3: escala do alphaTab. Em pé (página) segue 0,9. Deitado (um sistema na horizontal), a escala sai da altura
     * livre do visor para partitura E TAB caberem inteiras, em degraus de 0,05 (não redesenha a cada pixel).
     */
    fun alphaTabScale(sidePanel: Boolean, scoreHeightDp: Int): Double {
        if (!sidePanel) return 0.9
        val raw = (scoreHeightDp - 8).toDouble() / ALPHATAB_SYSTEM_DP
        val stepped = kotlin.math.floor(raw / 0.05) * 0.05
        return stepped.coerceIn(0.6, 0.95)
    }

    /** v7.3: fração da altura livre (modo foco) que a partitura ganha em pé com as gavetas fechadas. */
    fun studioScoreShare(w: StageWindow): Float {
        val c = content(w, focus = true)
        if (studio(w).sidePanel) return 1f
        return (c.h - STUDIO_TOP_ROW_DP - STUDIO_PANEL_CLOSED_DP).toFloat() / c.h
    }

    // ---------------- Geometria (área útil e peças essenciais) ----------------

    fun contentWidth(w: StageWindow): Int {
        val side = if (w.landscape) NAV_BAR_DP + CUTOUT_DP else 0
        val rail = if (w.useNavRail) NAV_RAIL_DP else 0
        return w.widthDp - side - rail
    }

    /** Área útil abaixo do cabeçalho, fora da barra de abas e das margens do sistema. [focus] = Estúdio em modo foco. */
    fun content(w: StageWindow, focus: Boolean = false, oneRowHeader: Boolean = false): Rect {
        val header = when {
            focus -> FOCUS_BAR_DP
            oneRowHeader || headerReserveCompact(w) -> HEADER_COMPACT_DP
            else -> HEADER_DP
        }
        val top = (if (w.landscape) STATUS_DP else STATUS_DP + CUTOUT_DP) + header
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
                // v7.8c-ui: a mesma ordem nos dois modos: visor, FONTES, REC e formato (em pé, mais a linha do FX)
                val compact = recordCompact(w)
                val c = content(w, oneRowHeader = true)
                val colW = if (twoPane(w)) (c.w - 3 * pad) / 2 else c.w - 2 * pad
                val gap = RecBooth.gapDp(compact)
                val fixed = RecBooth.cabinFixed(compact, twoPane(w), c.h.toFloat())
                var y = c.y + (if (fixed) (c.h - RecBooth.cabinDp(true)) / 2 else pad) + RecBooth.padDp(compact)
                val out = ArrayList<Slot>()
                out += Slot("visor", Rect(c.x + pad, y, colW, RecBooth.visorDp(compact))); y += RecBooth.visorDp(compact) + gap
                out += Slot("fontes", Rect(c.x + pad, y, colW, RecBooth.sourcesDp(compact)), RecBooth.sourcesDp(compact)); y += RecBooth.sourcesDp(compact) + gap
                out += Slot("rec", Rect(c.x + pad, y, colW, RecBooth.recDp(compact)), StageUi.MAIN_ACTION_MIN_DP); y += RecBooth.recDp(compact) + gap
                out += Slot("formato", Rect(c.x + pad, y, colW, RecBooth.formatDp(compact))); y += RecBooth.formatDp(compact) + RecBooth.padDp(compact) + if (compact) 0 else gap + RecBooth.FX_DP
                if (twoPane(w)) out += Slot("lista", Rect(c.x + 2 * pad + colW, c.y + pad, colW, 120))
                else if (w.heightDp >= 760) out += Slot("lista", Rect(c.x + pad, y + pad, colW, RecBooth.LIST_PEEK_DP))
                out
            }
            "estudio" -> {
                // v7.3: modo foco (linha fina no lugar das barras globais), transporte enxuto + 4 categorias
                val f = content(w, focus = true)
                val s = studio(w)
                if (s.sidePanel) {
                    val scoreW = f.w - s.panelDp
                    listOf(
                        Slot("partitura", Rect(f.x, f.y, scoreW, f.h)),
                        Slot("cabecalho", Rect(f.x + scoreW, f.y, s.panelDp, STUDIO_TOP_ROW_DP)),
                        Slot("play", Rect(f.x + scoreW + 10, f.y + STUDIO_TOP_ROW_DP + 8, StageUi.MAIN_ACTION_MIN_DP,
                            StageUi.MAIN_ACTION_MIN_DP), StageUi.MAIN_ACTION_MIN_DP)
                    )
                } else {
                    val panel = STUDIO_PANEL_CLOSED_DP
                    listOf(
                        Slot("cabecalho", Rect(f.x, f.y, f.w, STUDIO_TOP_ROW_DP)),
                        Slot("partitura", Rect(f.x, f.y + STUDIO_TOP_ROW_DP, f.w, f.h - STUDIO_TOP_ROW_DP - panel)),
                        Slot("play", Rect(f.x + 10, f.bottom - panel + 8, StageUi.MAIN_ACTION_MIN_DP, StageUi.MAIN_ACTION_MIN_DP),
                            StageUi.MAIN_ACTION_MIN_DP),
                        Slot("categorias", Rect(f.x + 10, f.bottom - 8 - StageUi.TOUCH_MIN_DP, f.w - 20, StageUi.TOUCH_MIN_DP),
                            StageUi.TOUCH_MIN_DP)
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
            "mixer_blocos" -> {
                val colW = if (adaptive(w, c)) (c.w - 3 * pad) / 2 else c.w - 2 * pad
                listOf(Slot("blocos", Rect(c.x + pad, c.y, colW, FaderBlocks.firstScreenDp(adaptive(w, c)))))
            }
            "setlist" -> setlistSlots(w, c)
            "afinador" -> {
                val two = adaptive(w, c)
                val colW = if (two) (c.w - 3 * pad) / 2 else c.w - 2 * pad
                val dial = min(560, colW - 2 * TunerSpec.CARD_PAD_DP).toFloat()
                val gauge = TunerSpec.gaugeCardDp(two, dial)
                val top = c.y + TunerSpec.PANE_PAD_DP
                val targets = if (two) Rect(c.x + 2 * pad + colW, top, colW, max(TunerSpec.targetsCardDp(0, true), TunerSpec.targetsCardDp(1, true)))
                else Rect(c.x + pad, top + gauge + TunerSpec.PANE_GAP_DP, colW, 2 * TunerSpec.CARD_PAD_DP + TunerSpec.toggleDp(false))
                listOf(Slot("manometro", Rect(c.x + pad, top, colW, gauge)), Slot("alvos", targets))
            }
            "video" -> videoSlots(w)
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

    private fun adaptive(w: StageWindow, c: Rect): Boolean =
        adaptiveTwoPane(c.w.toFloat(), c.h.toFloat(), w.landscape, w.width == StageSizeClass.EXPANDED)

    /** Setlist: título, busca, referência do Spotify recolhida e os primeiros cards (3 em pé, 2 na coluna da direita deitado). */
    private fun setlistSlots(w: StageWindow, c: Rect): List<Slot> {
        val s = SetlistCompact
        val two = c.w >= TWO_PANE_MIN_DP && (w.landscape || c.w > c.h)
        val usable = c.w - 3 * s.LIST_PAD_DP
        val headW = if (two) (usable * 0.45f).toInt() else c.w - 2 * s.LIST_PAD_DP
        val x = c.x + s.LIST_PAD_DP
        var y = c.y + s.LIST_PAD_DP
        val out = ArrayList<Slot>()
        for ((id, h) in listOf("titulo" to s.HEADER_DP, "busca" to s.SEARCH_DP, "spotify" to s.SPOTIFY_COLLAPSED_DP)) {
            out += Slot(id, Rect(x, y, headW, h))
            y += h + s.GAP_DP
        }
        val cardX = if (two) x + headW + s.LIST_PAD_DP else x
        if (two) y = c.y + s.LIST_PAD_DP
        repeat(if (two) 2 else 3) {
            out += Slot("card$it", Rect(cardX, y, if (two) usable - headW else headW, s.CARD_MAX_DP), StageUi.TOUCH_MIN_DP)
            y += s.CARD_MAX_DP + s.GAP_DP
        }
        return out
    }

    /** Vídeo: a aba esconde o topo global; deitado = controles por cima da imagem inteira, em pé = visor acima dos controles. */
    fun videoArea(w: StageWindow): Rect {
        val c = content(w)
        val top = if (w.landscape) STATUS_DP else STATUS_DP + CUTOUT_DP
        return Rect(c.x, top, c.w, c.bottom - top)
    }

    private fun videoSlots(w: StageWindow): List<Slot> {
        val a = videoArea(w)
        if (!videoSideBySide(w)) return listOf(
            Slot("faixa", Rect(a.x, a.y, a.w, VIDEO_STRIP_DP)),
            Slot("visor", Rect(a.x, a.y + VIDEO_STRIP_DP, a.w, a.h - VIDEO_STRIP_DP - VIDEO_DECK_DP)),
            Slot("deck", Rect(a.x, a.bottom - VIDEO_DECK_DP, a.w, VIDEO_DECK_DP), StageUi.MAIN_ACTION_MIN_DP)
        )
        val im = videoImage(a.w.toFloat(), a.h.toFloat(), 16f / 9f)
        val x = a.x + im.x.toInt()
        val y = a.y + im.y.toInt()
        return listOf(
            Slot("visor", Rect(x, y, im.w.toInt(), im.h.toInt())),
            Slot("topo", Rect(x, a.y, im.topW.toInt(), VIDEO_TOP_DP)),
            Slot("zoom", Rect(x + ((im.w - VIDEO_ZOOM_W_DP) / 2).toInt(), y + im.h.toInt() - VIDEO_ZOOM_H_DP, VIDEO_ZOOM_W_DP, VIDEO_ZOOM_H_DP)),
            Slot("trilho", Rect(a.right - VIDEO_RAIL_DP, a.y, VIDEO_RAIL_DP, a.h))
        )
    }

    /** Imagem do Vídeo deitado: canto, tamanho e largura da faixa de cima. */
    class VideoImage(val x: Float, val y: Float, val w: Float, val h: Float, val topW: Float)

    /**
     * v7.8c-ui: o quadro inteiro, na proporção do arquivo, o maior que couber à esquerda da coluna do REC: nenhum botão dela
     * fica sobre a imagem (no S25, 552 dp de largura em vez de 597).
     */
    fun videoImage(maxW: Float, maxH: Float, ratio: Float): VideoImage {
        val r = if (ratio.isFinite() && ratio > 0.1f) ratio else 16f / 9f
        val free = max(1f, maxW - VIDEO_RAIL_DP)
        val w = min(free, maxH * r)
        val h = w / r
        return VideoImage((free - w) / 2f, (maxH - h) / 2f, w, h, w)
    }

    /** Texto do relógio do Vídeo: gravando, o tamanho estimado vai dentro da mesma pílula. */
    fun videoClock(time: String, recording: Boolean, estMb: Int): String = if (recording && estMb > 0) "$time • ${VideoHudSpec.fileSize(estMb)}" else time

    /** Fundo das pílulas do Vídeo: com menos que isso o texto some contra um céu ou parede ao sol. */
    const val VIDEO_PILL_ALPHA = 0.74f

    /** Problemas de encaixe (vazio = ok): fora da área útil, sobreposição entre peças, alvo de toque pequeno. */
    fun problems(screen: String, w: StageWindow): List<String> {
        val area = when (screen) {
            "dialogo" -> Rect(0, 0, w.widthDp, w.heightDp)
            "estudio" -> content(w, focus = true)
            "video" -> videoArea(w)
            "gravar" -> content(w, oneRowHeader = true)
            else -> content(w)
        }
        val slots = essentials(screen, w)
        val out = ArrayList<String>()
        for (s in slots) {
            if (s.rect.w <= 0 || s.rect.h <= 0) out += "${s.id}: tamanho ${s.rect.w}×${s.rect.h}"
            else if (!s.rect.inside(area)) out += "${s.id}: cortado (${s.rect} fora de $area)"
            if (s.minTouchDp > 0 && min(s.rect.w, s.rect.h) < s.minTouchDp) out += "${s.id}: alvo < ${s.minTouchDp} dp"
        }
        // play/ações ficam DENTRO do seu painel no Estúdio (não contam como sobreposição com o painel)
        val independent = slots.filterNot { screen == "estudio" && it.id in setOf("play", "categorias") ||
            screen == "dialogo" && it.id == "acao" || screen == "video" && w.landscape && it.id == "visor" }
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
    val screens = listOf("gravar", "estudio", "palco", "mixer", "mixer_blocos", "setlist", "afinador", "video", "dialogo")
}
