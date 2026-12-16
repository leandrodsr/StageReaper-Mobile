package com.stagereaper.console

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** V7.5 — os três arranjos do Palco pelo espaço real que o PalcoTab recebe (já sem barras do sistema e navegação). */
internal enum class PalcoSpaceMode { A_PORTRAIT_TALL, B_LANDSCAPE_SHORT, C_WIDE }

/** Classificação pura (testada na JVM) e proporções das colunas. */
internal object PalcoSpace {
    const val WIDE_MIN_DP = 600f
    const val TALL_MIN_DP = 480f

    /** Modo B: 3 colunas (Letra · anel · disparos). Modo C: Cockpit · painel direito. */
    val B_WEIGHTS = floatArrayOf(0.30f, 0.36f, 0.34f)
    val C_WEIGHTS = floatArrayOf(0.62f, 0.38f)

    /**
     * A = estreito (< 600 dp; com pouca altura ele só rola mais); B = largo e baixo (S25 deitado, tela dividida);
     * C = largo e alto (tablet, dobrável aberto).
     */
    fun classify(widthDp: Float, heightDp: Float): PalcoSpaceMode = when {
        widthDp < WIDE_MIN_DP -> PalcoSpaceMode.A_PORTRAIT_TALL
        heightDp < TALL_MIN_DP -> PalcoSpaceMode.B_LANDSCAPE_SHORT
        else -> PalcoSpaceMode.C_WIDE
    }
}

/**
 * V7.5 — Palco adaptativo: lê maxWidth × maxHeight do BoxWithConstraints e escolhe o Modo A, B ou C. O cabeçalho
 * global (IN + medidor de pico + CLIP, OUT, °C, 🎨) é o do StageReaperApp e não se repete aqui.
 */
@Composable
internal fun PalcoAdaptiveScreen(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi) {
    PalcoAdaptiveBody(PalcoUiState(m, v, s), PalcoActions(ma, va))
}

@Composable
private fun PalcoAdaptiveBody(ui: PalcoUiState, act: PalcoActions) {
    SideEffect { StageRegistry.publishRouting(ui.v.routing, ui.m.clickRouting, act.va.onRouting, act.ma.onChangeClickRouting) }
    val taps = remember { TapHolder() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        when (PalcoSpace.classify(maxWidth.value, maxHeight.value)) {
            PalcoSpaceMode.A_PORTRAIT_TALL -> PalcoModeA(ui, act, taps, maxHeight)
            PalcoSpaceMode.B_LANDSCAPE_SHORT -> PalcoModeB(ui, act, taps)
            PalcoSpaceMode.C_WIDE -> PalcoModeC(ui, act, taps, maxHeight < 640.dp)
        }
    }
}

/** Modo A — retrato: anel no centro, disparos, volumes e o cartão Letra recolhível; a coluna inteira rola. */
@Composable
private fun PalcoModeA(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, viewport: Dp) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var tabsTop by remember { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf(true) }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 10.dp).padding(top = 8.dp, bottom = PalcoLayout.SCROLL_BOTTOM_PAD_DP.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PalcoCockpitStack(ui, act, taps, compact = viewport < 640.dp)
        val tabs = Modifier.fillMaxWidth().onGloballyPositioned { tabsTop = it.positionInParent().y.toInt() }
        PalcoSubTabs(
            ui.v, act.va, ui.s,
            if (open) tabs.heightIn(min = PalcoLayout.SUBTABS_MIN_DP.dp).height(PalcoLayout.subTabsHeightDp(viewport.value).dp) else tabs,
            expanded = open, onToggleExpanded = { open = !open },
            onTabSelected = { open = true; scope.launch { scroll.animateScrollTo(tabsTop) } }
        )
    }
}

/** Modo B — deitado: Letra (30%) · anel + volumes (36%) · passos e disparos (34%); cada coluna rola se faltar altura. */
@Composable
private fun PalcoModeB(ui: PalcoUiState, act: PalcoActions, taps: TapHolder) {
    val w = PalcoSpace.B_WEIGHTS
    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PalcoSubTabs(ui.v, act.va, ui.s, Modifier.weight(w[0]).fillMaxHeight())
        ScrollColumn(Modifier.weight(w[1])) { ModeBCenter(ui, act) }
        ScrollColumn(Modifier.weight(w[2])) { ModeBRight(ui, act, taps) }
    }
}

@Composable
private fun ScrollColumn(modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = PalcoLayout.SCROLL_BOTTOM_PAD_DP.dp)) {
        content()
    }
}

@Composable
private fun ModeBCenter(ui: PalcoUiState, act: PalcoActions) {
    CockpitPanel(compact = true) {
        PalcoRing(ui, act, true, Modifier.fillMaxWidth().widthIn(max = PalcoLayout.RING_B_MAX_DP.dp))
        CockpitProgress(ui.v, act.va)
        ThinFader("Vol. Click", ui.m.clickVolume, act.ma.onChangeClickVolume, Modifier.fillMaxWidth())
        ThinFader("Vol. VS", ui.v.volume, act.va.onVolume, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ModeBRight(ui: PalcoUiState, act: PalcoActions, taps: TapHolder) {
    CockpitPanel(compact = true) {
        StepGrid(ui.m, act.ma, taps)
        ClickButton(ui.m, act.ma, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TapButton(act.ma, taps, Modifier.weight(1f))
            VsButton(ui, act.va, Modifier.weight(1.3f))
        }
        AjustesDrawer(ui, act)
    }
}

/** Modo C — tablet: Cockpit completo (62%) e o painel direito com Letra / Loops / Mapa / VS na altura toda (38%). */
@Composable
private fun PalcoModeC(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean) {
    val w = PalcoSpace.C_WEIGHTS
    Row(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ScrollColumn(Modifier.weight(w[0])) { PalcoCockpitStack(ui, act, taps, compact) }
        PalcoSubTabs(ui.v, act.va, ui.s, Modifier.weight(w[1]).fillMaxHeight())
    }
}
