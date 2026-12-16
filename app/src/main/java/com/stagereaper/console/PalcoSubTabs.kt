package com.stagereaper.console

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.5 — as 4 sub-abas do Palco (substituem a rolagem longa e os pads duplicados). */
internal enum class PalcoSubTab(val full: String, val short: String) {
    LYRICS("Letra & Deixas", "Letra"),
    LOOPS("Loops & Cues", "Loops"),
    MAP("Mapa & Grade", "Mapa"),
    VS("VS & Spotify", "VS")
}

/** Estado puro das sub-abas (testado na JVM): Letra aberta por padrão, rótulo curto em colunas estreitas, alerta do mapa. */
internal object PalcoTabsState {
    val DEFAULT = PalcoSubTab.LYRICS

    /** Abaixo desta largura por segmento o rótulo completo quebraria ("REFERÊNC / IA"): usa o curto. */
    const val FULL_LABEL_MIN_DP = 104

    fun fromIndex(i: Int): PalcoSubTab = PalcoSubTab.entries.getOrElse(i) { DEFAULT }

    fun labels(segmentWidthDp: Float): List<String> =
        PalcoSubTab.entries.map { if (segmentWidthDp >= FULL_LABEL_MIN_DP) it.full else it.short }

    /** Marca ⚠ na aba do mapa quando a grade pede revisão (nunca troca de aba sozinho). */
    fun badge(tab: PalcoSubTab, review: BeatMapReviewUiState?): Boolean =
        tab == PalcoSubTab.MAP && review != null && review.needsAttention

    /** Direção da animação: +1 indo para a direita, −1 voltando. */
    fun direction(from: PalcoSubTab, to: PalcoSubTab): Int = if (to.ordinal >= from.ordinal) 1 else -1
}

/** Sub-abas com pílula deslizante (mola) e conteúdo animado; o conteúdo rola por dentro, o Cockpit fica fixo. */
@Composable
internal fun PalcoSubTabs(
    v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi, modifier: Modifier = Modifier, onTabSelected: (PalcoSubTab) -> Unit = {},
    expanded: Boolean = true, onToggleExpanded: (() -> Unit)? = null
) {
    var selected by rememberSaveable { mutableIntStateOf(PalcoTabsState.DEFAULT.ordinal) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Toque numa sub-aba: troca o conteúdo e (em retrato) rola a coluna do Palco até o card
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) {
                SegmentedPillRow(PalcoTabsState.fromIndex(selected), v.review) { selected = it.ordinal; onTabSelected(it) }
            }
            if (onToggleExpanded != null) CollapseToggle(expanded, onToggleExpanded)
        }
        if (expanded) TabsContent(PalcoTabsState.fromIndex(selected), v, va, s, Modifier.fillMaxWidth().weight(1f))
    }
}

/** Botão do cartão recolhível (Modo A): ▴ recolhe, ▾ abre. */
@Composable
private fun CollapseToggle(expanded: Boolean, onToggle: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.width(44.dp).height(44.dp).clip(stageShape(12.dp)).background(BgDark).stagePress(onClick = onToggle)
    ) {
        Text(if (expanded) "▴" else "▾", color = AccentCyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TabsContent(selected: PalcoSubTab, v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi, modifier: Modifier) {
    run {
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                val dir = PalcoTabsState.direction(initialState, targetState)
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { w -> dir * w / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { w -> -dir * w / 4 } + fadeOut())
            },
            label = "subabas",
            modifier = modifier
        ) { tab ->
            SubTabBody { SubTabContent(tab, v, va, s) }
        }
    }
}

@Composable
private fun SubTabBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content
    )
}

@Composable
private fun SubTabContent(tab: PalcoSubTab, v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi) {
    when (tab) {
        PalcoSubTab.LYRICS -> PalcoLyricsPane(v, va, s)
        PalcoSubTab.LOOPS -> PalcoLoopsPane(v, va)
        PalcoSubTab.MAP -> PalcoMapPane(v, va)
        PalcoSubTab.VS -> PalcoVsPane(v, va, s)
    }
}

/** Linha de segmentos com a pílula ciano deslizando por mola até a aba escolhida. */
@Composable
private fun SegmentedPillRow(selected: PalcoSubTab, review: BeatMapReviewUiState?, onSelect: (PalcoSubTab) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp).clip(stageShape(12.dp)).background(BgDark).padding(3.dp)) {
        val n = PalcoSubTab.entries.size
        val segW = maxWidth / n
        val x by animateDpAsState(segW * selected.ordinal, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            label = "pilula")
        val labels = PalcoTabsState.labels(segW.value)
        Box(Modifier.offset(x = x).width(segW).fillMaxHeight().clip(stageShape(10.dp)).background(AccentCyan))
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            for (tab in PalcoSubTab.entries) {
                SegmentLabel(labels[tab.ordinal], tab == selected, PalcoTabsState.badge(tab, review), Modifier.weight(1f)) { onSelect(tab) }
            }
        }
    }
}

@Composable
private fun SegmentLabel(text: String, on: Boolean, badge: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxHeight().clip(stageShape(10.dp)).stagePress(onClick = onClick)) {
        Text(
            if (badge) "$text ⚠" else text,
            color = when {
                on -> BgDark
                badge -> AccentAmber
                else -> TextPrimary
            },
            fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, textAlign = TextAlign.Center
        )
    }
}

/** Aviso curto de aba sem conteúdo (sem VS, sem mapa…). */
@Composable
internal fun PaneHint(text: String) {
    MixerInset { Text(text, color = TextSecondary, fontSize = 12.sp) }
}
