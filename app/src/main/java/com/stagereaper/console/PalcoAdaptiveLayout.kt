package com.stagereaper.console

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** V7.5 — como a sub-navegação do Palco se posiciona pelo espaço real. */
internal enum class PalcoNavMode { BAR_BOTTOM, RAIL_SIDE }

/** Classificação pura (testada na JVM). */
internal object PalcoSpace {
    /** < 600 dp: barra horizontal acima da barra global; ≥ 600 dp: trilho de ~68 dp ao lado do trilho global. */
    fun navMode(widthDp: Float): PalcoNavMode =
        if (widthDp < PalcoLayout.SUBNAV_RAIL_MIN_WIDTH_DP) PalcoNavMode.BAR_BOTTOM else PalcoNavMode.RAIL_SIDE

    /** Cockpit em 2 zonas (anel | disparos e faders) quando sobra largura; em pé, a pilha aprovada. */
    fun cockpitTwoZones(widthDp: Float): Boolean = navMode(widthDp) == PalcoNavMode.RAIL_SIDE

    /** Largura que a sub-aba ativa recebe: tudo menos o trilho do Palco (o trilho global já está fora). */
    fun contentWidthDp(widthDp: Float): Float =
        if (navMode(widthDp) == PalcoNavMode.RAIL_SIDE) widthDp - StageSubNavSpec.RAIL_WIDTH_DP else widthDp
}

/**
 * V7.5 — Palco por sub-abas fixas (Cockpit · Letra · Loops · Mapa · VS). O cabeçalho global (StageGlobalHeader.kt)
 * fica acima; aqui o BoxWithConstraints lê o espaço real e põe a barra embaixo (em pé) ou o trilho à esquerda
 * (deitado), e a sub-aba ativa ocupa todo o resto.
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
        val wide = PalcoSpace.navMode(maxWidth.value) == PalcoNavMode.RAIL_SIDE
        val compact = maxHeight < 640.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                StageSubNavRail(items)
                PalcoTabContent(tab, ui, act, taps, true, compact, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                PalcoTabContent(tab, ui, act, taps, false, compact, Modifier.weight(1f).fillMaxWidth())
                StageSubNavBar(items)
            }
        }
    }
}

/** Conteúdo da sub-aba em tela cheia; Letra/Loops/Mapa/VS levam a mini-barra de transporte no rodapé. */
@Composable
private fun PalcoTabContent(
    tab: PalcoSubTab, ui: PalcoUiState, act: PalcoActions, taps: TapHolder, wide: Boolean, compact: Boolean, modifier: Modifier
) {
    if (!PalcoTabsState.showsMiniTransport(tab)) {
        CockpitTab(ui, act, taps, wide, compact, modifier)
        return
    }
    Column(modifier) {
        PaneFor(tab, ui, act, Modifier.weight(1f).fillMaxWidth())
        PalcoMiniTransportBar(ui, act)
    }
}

@Composable
private fun CockpitTab(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, wide: Boolean, compact: Boolean, modifier: Modifier) {
    if (wide) {
        Column(modifier) { CockpitTwoZones(ui, act, taps) }
        return
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp)) {
        PalcoCockpitStack(ui, act, taps, compact)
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
