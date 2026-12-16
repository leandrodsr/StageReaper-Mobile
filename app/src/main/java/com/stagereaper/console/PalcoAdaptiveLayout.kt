package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
    fun transportCardDp(): Float = AJUSTES_PILL_DP + 24f + 56f + 55f + 3 * 6f + 2 * 10f

    /** Altura da pílula "Ajustes ▾" (cabe na linha do título sem crescer o card). */
    const val AJUSTES_PILL_DP = 28f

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
    var selected by rememberSaveable { mutableIntStateOf(PalcoTabsState.DEFAULT.ordinal) }
    val tab = PalcoTabsState.fromIndex(selected)
    val items = PalcoTabsState.navItems(tab, ui.v.review) { selected = it.ordinal }
    val taps = remember { TapHolder() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = PalcoSpace.navMode(maxWidth.value) == PalcoNavMode.BAR_BOTTOM_DENSE
        val compact = maxHeight < 640.dp
        Column(Modifier.fillMaxSize()) {
            if (!wide) StageSubNavBar(items)
            PalcoTabContent(tab, ui, act, taps, wide, compact, Modifier.weight(1f).fillMaxWidth())
            if (wide) StageSubNavBar(items, dense = true)
        }
    }
}

/** Conteúdo da sub-aba em tela cheia; Letra/Loops/Mapa/VS levam a mini-barra de transporte no rodapé. */
@Composable
private fun PalcoTabContent(
    tab: PalcoSubTab, ui: PalcoUiState, act: PalcoActions, taps: TapHolder, wide: Boolean, compact: Boolean, modifier: Modifier
) {
    if (!PalcoTabsState.showsMiniTransport(tab)) {
        if (wide) CockpitLandscape(ui, act, taps, modifier) else CockpitPortrait(ui, act, taps, compact, modifier)
        return
    }
    Column(modifier) {
        PaneFor(tab, ui, act, Modifier.weight(1f).fillMaxWidth())
        PalcoMiniTransportBar(ui, act)
    }
}

@Composable
private fun PaneFor(tab: PalcoSubTab, ui: PalcoUiState, act: PalcoActions, modifier: Modifier) {
    when (tab) {
        PalcoSubTab.LYRICS -> PalcoLyricsPane(ui, act, modifier)
        PalcoSubTab.LOOPS -> SubTabScroll(modifier) { PalcoLoopsPane(ui.v, act.va) }
        PalcoSubTab.MAP -> SubTabScroll(modifier) { PalcoMapPane(ui.v, act.va) }
        PalcoSubTab.VS -> SubTabScroll(modifier) { PalcoVsPane(ui.v, act.va, ui.s) }
        PalcoSubTab.COCKPIT -> Unit
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Cockpit
// ---------------------------------------------------------------------------------------------------------------------

/** Em pé: pílula "Ajustes ▾" no canto superior direito (acima de +1 / ×2), anel com passos, VS, disparos e faders. */
@Composable
private fun CockpitPortrait(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean, modifier: Modifier) {
    var drawer by rememberSaveable { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp)) {
        CockpitPanel(compact) {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                AjustesPill(ui, drawer) { drawer = !drawer }
            }
            StageSubmenuReveal(visible = drawer, topSpacing = 0.dp) { PalcoCalibrationSheet(ui.m, act.ma, ui.v, act.va) }
            RingAndSteps(ui, act, taps, compact)
            CockpitProgress(ui.v, act.va)
            TransportTrio(ui, act, taps)
            CockpitFaders(ui.m, act.ma, ui.v, act.va)
        }
    }
}

/**
 * Deitado: 2 cards lado a lado. Esquerdo (46%): anel com −1 / ÷2 e +1 / ×2. Direito (54%): título + c. X/Y + Ajustes ▾
 * numa linha, a barra do VS com os tempos nas pontas, os 3 disparos e os 2 faders — tudo visível sem rolar.
 */
@Composable
private fun CockpitLandscape(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, modifier: Modifier) {
    var drawer by rememberSaveable { mutableStateOf(false) }
    Row(modifier.padding(PalcoSpace.LANDSCAPE_OUTER_PAD_DP.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CockpitPanel(compact = true, Modifier.weight(PalcoSpace.RING_CARD_WEIGHT).fillMaxHeight()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { RingAndSteps(ui, act, taps, true) }
        }
        Column(Modifier.weight(1f - PalcoSpace.RING_CARD_WEIGHT).fillMaxHeight().verticalScroll(rememberScrollState())) {
            CockpitPanel(compact = true) {
                TransportHeader(ui, drawer) { drawer = !drawer }
                StageSubmenuReveal(visible = drawer, topSpacing = 0.dp) { PalcoCalibrationSheet(ui.m, act.ma, ui.v, act.va) }
                ProgressLine(ui.v, act.va)
                TransportTrio(ui, act, taps)
                CockpitFaders(ui.m, act.ma, ui.v, act.va)
            }
        }
    }
}

/** Anel de BPM entre os passos: −1 / ÷2 à esquerda e +1 / ×2 à direita (uma linha, sem quebrar o dígito). */
@Composable
private fun RingAndSteps(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StepPair(ui, act, taps, "-1", "÷2")
        PalcoRing(ui, act, compact, Modifier.weight(1f).widthIn(max = PalcoLayout.RING_MAX_DP.dp))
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
private fun TransportTrio(ui: PalcoUiState, act: PalcoActions, taps: TapHolder) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TapButton(act.ma, taps, Modifier.weight(0.8f))
        ClickButton(ui.m, act.ma, Modifier.weight(1f))
        VsButton(ui, act.va, Modifier.weight(1.25f))
    }
}

/** Pílula discreta "Ajustes ▾" de 28 dp (a faixa larga do rodapé do Cockpit saiu); mostra a Sub quando > 1x. */
@Composable
private fun AjustesPill(ui: PalcoUiState, open: Boolean, onToggle: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.height(PalcoSpace.AJUSTES_PILL_DP.dp).clip(stageShape(14.dp))
            .background(if (open) AccentAmber.copy(alpha = 0.22f) else AccentAmber.copy(alpha = 0.10f))
            .border(1.dp, AccentAmber.copy(alpha = 0.75f), stageShape(14.dp)).stagePress(onClick = onToggle)
            .padding(horizontal = 10.dp)
    ) {
        Text(PalcoSpace.ajustesLabel(open, ui.m.clickSubdivision), color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false)
    }
}

/** Deitado: título da música · c. X/Y · Ajustes ▾ numa linha só. */
@Composable
private fun TransportHeader(ui: PalcoUiState, drawer: Boolean, onDrawer: () -> Unit) {
    val v = ui.v
    val grid = remember(v.review?.effective?.rawJson) { v.review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    val bars = barProgress(grid, v.posSec)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(v.title ?: "Nenhum VS — escolha em VS", color = if (v.hasAudio) TextPrimary else AccentAmber, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (bars != null) Text("c. ${bars.first}/${bars.second}", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false, style = TabularNums)
        AjustesPill(ui, drawer, onDrawer)
    }
}

/** Deitado: barra do VS com 00:00 e a duração nas pontas (uma linha). */
@Composable
private fun ProgressLine(v: PalcoVsUi, va: PalcoVsActions) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(StageStudioExtensions.formatDuration(v.posSec), color = TextSecondary, fontSize = 11.sp, style = TabularNums, maxLines = 1)
        Slider(
            value = if (v.durSec > 0f) v.posSec.coerceIn(0f, v.durSec) else 0f,
            onValueChange = { if (v.durSec > 0f) va.onSeek(it) },
            valueRange = 0f..maxOf(1f, v.durSec), enabled = v.hasAudio,
            colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan),
            modifier = Modifier.weight(1f).height(24.dp)
        )
        Text(StageStudioExtensions.formatDuration(v.durSec), color = TextSecondary, fontSize = 11.sp, style = TabularNums, maxLines = 1)
    }
}
