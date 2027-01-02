package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.5 — onde a sub-navegação do Palco fica, pelo espaço real (prints do S25). */
internal enum class PalcoNavMode { BAR_TOP, BAR_BOTTOM_DENSE }

/** Classificação pura (testada na JVM). */
internal object PalcoSpace {
    /**
     * < 600 dp: barra no TOPO da área do Palco (a barra global fica sozinha no rodapé); ≥ 600 dp: barra densa de 44 dp
     * na BASE, à direita do trilho global (sem trilho duplo à esquerda).
     */
    fun navMode(widthDp: Float): PalcoNavMode =
        if (widthDp < PalcoLayout.SUBNAV_RAIL_MIN_WIDTH_DP) PalcoNavMode.BAR_TOP else PalcoNavMode.BAR_BOTTOM_DENSE

    /** Cockpit em 2 cards lado a lado quando sobra largura; em pé, a pilha aprovada. */
    fun cockpitTwoZones(widthDp: Float): Boolean = navMode(widthDp) == PalcoNavMode.BAR_BOTTOM_DENSE

    /** A sub-aba ativa recebe a largura inteira (a barra é horizontal nos dois modos). */
    fun contentWidthDp(widthDp: Float): Float = widthDp

    /** Altura que sobra para a sub-aba: tira a sub-barra (54 dp em pé, 44 dp deitado). */
    fun contentHeightDp(widthDp: Float, heightDp: Float): Float = heightDp -
        if (navMode(widthDp) == PalcoNavMode.BAR_TOP) StageSubNavSpec.BAR_HEIGHT_DP else StageSubNavSpec.DENSE_BAR_HEIGHT_DP

    /** Cards do Cockpit deitado: anel 46% · transporte 54%. */
    const val RING_CARD_WEIGHT = 0.46f

    /** Rótulo da pílula: "Ajustes ▾", "Ajustes ▴" aberta, "Ajustes 2x ▾" com subdivisão ligada. */
    fun ajustesLabel(open: Boolean, sub: Int): String = "Ajustes" + (if (sub > 1) " ${sub}x" else "") + if (open) " ▴" else " ▾"

    /** Botões −1 / ÷2 / +1 / ×2 ao lado do anel. */
    const val STEP_BUTTON_DP = 52

    /** Diâmetro do anel num card de [cardWidthDp]: o que sobra entre os passos (teto de 220 dp). */
    fun ringDiameterDp(cardWidthDp: Float): Float =
        minOf(PalcoLayout.RING_MAX_DP.toFloat(), cardWidthDp - 2 * STEP_BUTTON_DP - 2 * 6f - 2 * 10f)

    /** Card de transporte deitado: título+Ajustes, barra do VS, disparos, faders, espaços e margens (sem gaveta). */
    fun transportCardDp(): Float = HEADER_ROW_DP + WaveSeekSpec.COCKPIT_DP + TRIO_LANDSCAPE_DP + FADERS_DP + 3 * CARD_GAP_DP + 2 * CARD_PAD_V_DP

    /** Linha dos tempos sob a onda (16 dp) + a onda de 28 dp + os 2 espaços de 2 dp, mais folga. */
    private const val PROGRESS_TEXT_DP = 46f

    /** Cockpit em pé: anel (com a pílula Ajustes sobreposta no canto), VS, disparos, faders, espaços e margens. */
    fun portraitCockpitDp(): Float =
        HEADER_ROW_DP + HEADER_GAP_DP + CARD_GAP_DP +
            PORTRAIT_RING_MAX_DP + PROGRESS_TEXT_DP + RESTART_COCKPIT_DP + (WaveSeekSpec.COCKPIT_PORTRAIT_DP - WaveSeekSpec.COCKPIT_DP) + TRIO_PORTRAIT_DP + FADERS_DP + 3 * CARD_GAP_DP + 2 * CARD_PAD_V_DP + 2 * 6f

    /** Faders em cápsula: rótulo (linha de 14 sp) + área de toque de 44 dp com a bolinha de 22 dp inteira. */
    const val FADERS_DP = 58f

    /** Cards do Cockpit: margem vertical interna e espaço entre linhas (antes 10 e 6 dp). */
    const val CARD_PAD_V_DP = 6f
    const val CARD_GAP_DP = 4f

    /** Altura dos disparos TAP · CLICK · TOCAR VS no Cockpit (antes 56 dp). */
    const val TRIO_LANDSCAPE_DP = 50f
    const val TRIO_PORTRAIT_DP = 52f

    /** Anel em pé: teto um pouco menor para os faders caberem sem rolar (V7.7.3: 190 — a linha do título ganhou o |◄). */
    const val PORTRAIT_RING_MAX_DP = 190f

    /**
     * v7.8c-ui: anel em pé pela altura que sobrou de verdade ([availableDp]). Um aviso no topo, fonte maior ou barra de
     * navegação de 3 botões tirava essa altura dos faders, e as bolinhas saíam cortadas na barra inferior; agora quem cede é
     * o anel, até [PORTRAIT_RING_MIN_DP] (os passos ±1 / ÷2 ×2 ao lado já ocupam quase isso).
     */
    const val PORTRAIT_RING_MIN_DP = 124f
    /** Folga livre entre o card (com os faders inteiros) e a barra inferior. */
    const val PORTRAIT_SLACK_DP = 12f
    fun portraitRingDp(availableDp: Float, base: Float): Float =
        minOf(base, availableDp - PORTRAIT_SLACK_DP - (portraitCockpitDp() - PORTRAIT_RING_MAX_DP) - (PORTRAIT_RING_MAX_DP - base))
            .coerceAtLeast(PORTRAIT_RING_MIN_DP)

    /**
     * V7.7.3 — |◄ do Cockpit: círculo de 30 dp na linha do título (deitado cabe na linha de 32 dp; em pé a linha passa
     * de ~20 para 30 dp). O Compose estende o toque até 48 dp ao redor; TAP | PARAR | PAUSAR não mudam.
     */
    const val RESTART_COCKPIT_DP = 30

    /** Altura da pílula "Ajustes ▾" (cabe na linha do título sem crescer o card). */
    const val AJUSTES_PILL_DP = 28f

    /**
     * V7.5 (S25): linha de cabeçalho dos 2 cards do Cockpit (avisos + ícone de Ajustes | título + c. X/Y), mesma
     * altura nos dois para alinharem; [HEADER_GAP_DP] de folga entre o cabeçalho e −1 / ÷2 / anel / +1 / ×2.
     */
    const val HEADER_ROW_DP = 32f
    const val HEADER_GAP_DP = 10f
    /**
     * V7.6 (S25): deitado, 4 dp entre o botão de Ajustes e o anel (10 dp apertavam o círculo para ~154 dp; com 4 dp
     * ~160 dp — [landscapeRingBoxDp]). Em pé segue [HEADER_GAP_DP].
     */
    const val HEADER_GAP_LANDSCAPE_DP = 4f

    /** Altura do anel no card esquerdo deitado, dada a altura útil da coluna [availableDp]. */
    fun landscapeRingBoxDp(availableDp: Float): Float = availableDp - 2 * CARD_PAD_V_DP - HEADER_ROW_DP - HEADER_GAP_LANDSCAPE_DP

    /** V7.5 (S25): vão entre Vol. Click e Vol. VS (antes 10 dp: a bolinha em 100% quase tocava a trilha do VS). */
    const val FADER_GUTTER_DP = 24f

    /** Margem externa dos cards do Cockpit deitado. */
    const val LANDSCAPE_OUTER_PAD_DP = 4
}

/**
 * V7.5 — Palco por sub-abas fixas (Cockpit · Letra · Loops · Mapa · VS). Em pé a sub-barra fica no topo da área; deitado
 * ela desce para a base (44 dp) à direita do trilho global e a sub-aba ativa ocupa a largura inteira.
 */
@Composable
internal fun PalcoAdaptiveScreen(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi) {
    PalcoAdaptiveBody(PalcoUiState(m, v, s), PalcoActions(ma, va))
}

@Composable
private fun PalcoAdaptiveBody(ui: PalcoUiState, act: PalcoActions) {
    SideEffect { StageRegistry.publishRouting(ui.v.routing, ui.m.clickRouting, act.va.onRouting, act.ma.onChangeClickRouting) }
    StageKeepScreen(ui.m.playing || ui.v.playing, ScreenOwners.PALCO)
    var selected by rememberSaveable { mutableIntStateOf(PalcoTabsState.DEFAULT.ordinal) }
    val tab = PalcoTabsState.fromIndex(selected)
    val items = PalcoTabsState.navItems(tab, ui.v.review, StageGridUnifier.busy.value) { selected = it.ordinal }
    // V7.7.2: a faixa global "Recalculando a grade…" não aparece por cima do próprio Mapa (lá a barra de % já mostra)
    DisposableEffect(tab) {
        PalcoNav.mapVisible = tab == PalcoSubTab.MAP
        onDispose { PalcoNav.mapVisible = false }
    }
    val taps = remember { TapHolder() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = PalcoSpace.navMode(maxWidth.value) == PalcoNavMode.BAR_BOTTOM_DENSE
        val compact = maxHeight < 640.dp
        Column(Modifier.fillMaxSize()) {
            if (!wide) StageSubNavBar(items)
            PalcoBluetoothNotice(ui.m.playing || ui.v.playing)
            VsMismatchNotice()
            PalcoTabContent(tab, ui, act, taps, wide, compact, Modifier.weight(1f).fillMaxWidth()) { selected = PalcoSubTab.COCKPIT.ordinal }
            if (wide) StageSubNavBar(items, dense = true)
        }
    }
}

/** Conteúdo da sub-aba em tela cheia; Letra/Loops/Mapa/VS levam a mini-barra de transporte no rodapé. */
@Composable
private fun PalcoTabContent(
    tab: PalcoSubTab, ui: PalcoUiState, act: PalcoActions, taps: TapHolder, wide: Boolean, compact: Boolean, modifier: Modifier,
    onOpenCockpit: () -> Unit
) {
    if (!PalcoTabsState.showsMiniTransport(tab)) {
        if (wide) CockpitLandscape(ui, act, taps, modifier) else CockpitPortrait(ui, act, taps, compact, modifier)
        return
    }
    Column(modifier) {
        PaneFor(tab, ui, act, wide, Modifier.weight(1f).fillMaxWidth(), onOpenCockpit)
        StageMiniPlayer(ui, act, wide)
    }
}

@Composable
private fun PaneFor(tab: PalcoSubTab, ui: PalcoUiState, act: PalcoActions, wide: Boolean, modifier: Modifier, onOpenCockpit: () -> Unit) {
    when (tab) {
        PalcoSubTab.LYRICS -> PalcoLyricsPane(ui, act, wide, modifier)
        PalcoSubTab.LOOPS -> SubTabScroll(modifier) { PalcoLoopsPane(ui.v, act.va, wide) }
        PalcoSubTab.MAP -> SubTabScroll(modifier) { PalcoMapPane(ui.v, act.va, ui.m.bpm) }
        PalcoSubTab.VS -> PalcoVsPane(ui.v, act.va, ui.s, wide, modifier, onOpenCockpit)
        PalcoSubTab.COCKPIT -> Unit
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Cockpit
// ---------------------------------------------------------------------------------------------------------------------

/**
 * Em pé: a pílula "Ajustes ▾" fica sobreposta no canto superior direito da linha do anel (acima de +1 / ×2), sem linha
 * própria; margens e espaços enxutos para Vol. Click e Vol. VS aparecerem inteiros sem rolar.
 */
@Composable
private fun CockpitPortrait(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean, modifier: Modifier) {
    val marks = rememberSectionMarks(ui)
    BoxWithConstraints(modifier) {
        val ring = PalcoSpace.portraitRingDp(maxHeight.value, StageSections.ringMaxDp(marks.size))
        CockpitPortraitStack(ui, act, taps, compact, marks, ring)
    }
}

@Composable
private fun CockpitPortraitStack(
    ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean, marks: List<SectionMark>, ringDp: Float
) {
    // v7.8c-ui: cabendo o anel mínimo, a pilha tem a altura exata da tela e o anel fica com a sobra medida (não a estimada);
    // só numa janela baixa demais ela volta a rolar
    val fits = ringDp > PalcoSpace.PORTRAIT_RING_MIN_DP
    val scroll = rememberScrollState()
    Column((if (fits) Modifier.fillMaxSize() else Modifier.fillMaxSize().scrollHint(scroll).verticalScroll(scroll))
        .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = PalcoSpace.PORTRAIT_SLACK_DP.dp)) {
        CompactCard(Modifier.fillMaxWidth()) {
            AjustesButton(ui, act, Modifier.padding(bottom = PalcoSpace.HEADER_GAP_DP.dp))
            BoxWithConstraints(if (fits) Modifier.weight(1f, fill = false) else Modifier) {
                RingAndSteps(ui, act, taps, compact, if (fits) minOf(maxHeight.value, StageSections.ringMaxDp(marks.size)) else ringDp)
            }
            CockpitProgress(ui.v, act.va, ui.m, marks)
            SectionPills(marks, ui.v.posSec, act.va.onSeek)
            TransportTrio(ui, act, taps, PalcoSpace.TRIO_PORTRAIT_DP)
            CockpitFaders(ui.m, act.ma, ui.v, act.va)
        }
    }
}

/** Card do Cockpit com margem vertical de 6 dp e 4 dp entre linhas (o CockpitPanel padrão usa 10 e 6). */
@Composable
private fun CompactCard(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(stageShape(16.dp)).background(CardDark).border(1.dp, BorderSubtle, stageShape(16.dp))
            .padding(horizontal = 10.dp, vertical = PalcoSpace.CARD_PAD_V_DP.dp),
        verticalArrangement = Arrangement.spacedBy(PalcoSpace.CARD_GAP_DP.dp),
        content = content
    )
}

/**
 * Deitado: 2 cards lado a lado. Esquerdo (46%): anel com −1 / ÷2 e +1 / ×2. Direito (54%): título numa linha
 * (o c. X/Y mora só no anel), a barra do VS com os tempos nas pontas, os 3 disparos e os 2 faders — tudo visível sem rolar.
 */
@Composable
private fun CockpitLandscape(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, modifier: Modifier) {
    Row(modifier.padding(PalcoSpace.LANDSCAPE_OUTER_PAD_DP.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // V7.5 (S25): mesmo card (margens 6 dp) do transporte para os dois cabeçalhos ficarem na mesma altura
        CompactCard(Modifier.weight(PalcoSpace.RING_CARD_WEIGHT).fillMaxHeight()) {
            AjustesButton(ui, act, Modifier.padding(bottom = PalcoSpace.HEADER_GAP_LANDSCAPE_DP.dp))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                RingAndSteps(ui, act, taps, true, PalcoLayout.RING_MAX_DP.toFloat())
            }
        }
        // folga dos faders (print do S25): margens 6 dp, 4 dp entre linhas e disparos de 50 dp
        Column(Modifier.weight(1f - PalcoSpace.RING_CARD_WEIGHT).fillMaxHeight().verticalScroll(rememberScrollState())) {
            CompactCard(Modifier.fillMaxWidth()) {
                TransportHeader(ui, act)
                ProgressLine(ui, act)
                TransportTrio(ui, act, taps, PalcoSpace.TRIO_LANDSCAPE_DP)
                CockpitFaders(ui.m, act.ma, ui.v, act.va)
            }
        }
    }
}

/** Anel de BPM entre os passos: −1 / ÷2 à esquerda e +1 / ×2 à direita (uma linha, sem quebrar o dígito). */
@Composable
private fun RingAndSteps(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean, ringMax: Float) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StepPair(ui, act, taps, "-1", "÷2")
        PalcoRing(ui, act, compact, Modifier.weight(1f).widthIn(max = ringMax.dp))
        StepPair(ui, act, taps, "+1", "×2")
    }
}

@Composable
private fun StepPair(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, a: String, b: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BpmStep(a, Modifier.width(PalcoSpace.STEP_BUTTON_DP.dp)) { stepBpm(a, ui, act, taps) }
        BpmStep(b, Modifier.width(PalcoSpace.STEP_BUTTON_DP.dp)) { stepBpm(b, ui, act, taps) }
    }
}

private fun stepBpm(label: String, ui: PalcoUiState, act: PalcoActions, taps: TapHolder) {
    taps.taps = emptyList()
    act.ma.onChangeBpm(bpmAfterStep(label, ui.m.bpm))
}

@Composable
private fun TransportTrio(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, heightDp: Float) {
    // a altura fixa vem antes do mínimo interno de 56 dp dos botões, então vale a menor
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TapButton(act.ma, taps, Modifier.weight(0.8f).height(heightDp.dp))
        ClickButton(ui.m, act.ma, Modifier.weight(1f).height(heightDp.dp))
        VsButton(ui, act.va, Modifier.weight(1.25f).height(heightDp.dp))
    }
}

/** Deitado: título da música com a linha quase inteira (v7.8c-ui: o c. X/Y repetia o do anel) e o |◄. */
@Composable
private fun TransportHeader(ui: PalcoUiState, act: PalcoActions) {
    val v = ui.v
    Row(Modifier.fillMaxWidth().heightIn(min = PalcoSpace.HEADER_ROW_DP.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(v.title ?: "Nenhum VS — escolha em VS", color = if (v.hasAudio) TextPrimary else AccentAmber, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        // V7.7.3: |◄ cabe na linha de 32 dp do cabeçalho (o toque se estende ao alvo mínimo de 48 dp)
        PalcoRestartButton(v, ui.m, act.va, PalcoSpace.RESTART_COCKPIT_DP)
    }
}

/** Deitado: barra do VS com 00:00 e a duração nas pontas (uma linha). */
@Composable
private fun ProgressLine(ui: PalcoUiState, act: PalcoActions) {
    val v = ui.v
    val grid = remember(v.review?.effective?.rawJson) { v.review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(StageStudioExtensions.formatDuration(v.posSec), color = TextSecondary, fontSize = 11.sp, style = TabularNums, maxLines = 1)
        WaveformSeekBar(v, act.va, ui.m, grid, Modifier.weight(1f).height(WaveSeekSpec.COCKPIT_DP.dp))
        Text(StageStudioExtensions.formatDuration(v.durSec), color = TextSecondary, fontSize = 11.sp, style = TabularNums, maxLines = 1)
    }
}
