package com.stagereaper.console

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.5 — as 5 sub-abas fixas do Palco (barra em pé / trilho deitado, [StageSubNavBar] — barra densa deitada). */
internal enum class PalcoSubTab(val id: String, val label: String, val icon: String) {
    COCKPIT("cockpit", "Cockpit", "◎"),
    LYRICS("letra", "Letra", "♪"),
    LOOPS("loops", "Loops", "⟲"),
    MAP("mapa", "Mapa", "▦"),
    VS("vs", "VS", "▶")
}

/** Estado puro das sub-abas (testado na JVM). */
internal object PalcoTabsState {
    val DEFAULT = PalcoSubTab.COCKPIT

    fun fromIndex(i: Int): PalcoSubTab = PalcoSubTab.entries.getOrElse(i) { DEFAULT }

    /** Alerta na aba do mapa quando a grade pede revisão (nunca troca de aba sozinho). */
    fun badge(tab: PalcoSubTab, review: BeatMapReviewUiState?): Boolean =
        tab == PalcoSubTab.MAP && review != null && review.needsAttention

    /** O Cockpit tem os disparos; as outras 4 levam a mini-barra de transporte no rodapé. */
    fun showsMiniTransport(tab: PalcoSubTab): Boolean = tab != PalcoSubTab.COCKPIT

    fun navItems(selected: PalcoSubTab, review: BeatMapReviewUiState?, onSelect: (PalcoSubTab) -> Unit): List<SubNavItem> =
        PalcoSubTab.entries.map { t ->
            SubNavItem(t.id, t.label, t.icon, t == selected, badge(t, review)) { onSelect(t) }
        }
}

/** Corpo rolável de uma sub-aba (Loops, Mapa, VS): só proteção — o conteúdo usa a largura inteira. */
@Composable
internal fun SubTabScroll(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content
    )
}

/** Aviso curto de aba sem conteúdo (sem VS, sem mapa…). */
@Composable
internal fun PaneHint(text: String) {
    MixerInset { Text(text, color = TextSecondary, fontSize = 12.sp) }
}
