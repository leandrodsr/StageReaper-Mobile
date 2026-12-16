package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * V7.5 — sub-navegação fixa reutilizável, no mesmo desenho da barra global (Palco | Mixer | Setlist …): ícone +
 * rótulo, pílula ciano no item ativo. [StageSubNavBar] (horizontal, em pé) e [StageSubNavRail] (vertical, ~68 dp,
 * deitado). Qualquer aba pode montar a sua lista de [SubNavItem].
 */
internal class SubNavItem(
    val id: String,
    val label: String,
    val icon: String,
    val selected: Boolean,
    val badge: Boolean = false,
    val onClick: () -> Unit
)

internal object StageSubNavSpec {
    const val RAIL_WIDTH_DP = 68
    const val BAR_HEIGHT_DP = 54
    const val ITEM_MIN_DP = 48
    /** Versão densa (deitado, na base): ícone e rótulo lado a lado numa faixa de 40 dp (era 44: folga dos faders). */
    const val DENSE_BAR_HEIGHT_DP = 40
}

/**
 * Barra horizontal. Em pé: no TOPO da área da aba (ícone sobre o rótulo). Deitado ([dense]): na BASE, 40 dp, ícone e
 * rótulo lado a lado — todas as sub-abas inteiras ao lado do trilho global.
 */
@Composable
internal fun StageSubNavBar(items: List<SubNavItem>, modifier: Modifier = Modifier, dense: Boolean = false) {
    Row(
        modifier.fillMaxWidth()
            .then(if (dense) Modifier.height(StageSubNavSpec.DENSE_BAR_HEIGHT_DP.dp) else Modifier.heightIn(min = StageSubNavSpec.BAR_HEIGHT_DP.dp))
            .background(CardDark).border(1.dp, BorderSubtle).padding(horizontal = 2.dp, vertical = if (dense) 3.dp else 4.dp),
        horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically
    ) {
        for (item in items) if (dense) DenseCell(item, Modifier.weight(1f)) else SubNavCell(item, Modifier.weight(1f))
    }
}

@Composable
private fun DenseCell(item: SubNavItem, modifier: Modifier) {
    val tint = cellTint(item)
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        modifier = modifier.fillMaxHeight().clip(stageShape(10.dp))
            .background(if (item.selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent)
            .stagePress(onClick = item.onClick).padding(horizontal = 4.dp)
    ) {
        Text(item.icon + if (item.badge) "!" else "", color = tint, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(item.label, color = tint, fontSize = 12.sp, maxLines = 1, softWrap = false,
            fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Normal)
    }
}

private fun cellTint(item: SubNavItem): Color = when {
    item.selected -> AccentCyan
    item.badge -> AccentAmber
    else -> TextSecondary
}

/** Trilho vertical (paisagem): fica colado à direita do trilho global, a sub-aba ativa leva o resto da largura. */
@Composable
internal fun StageSubNavRail(items: List<SubNavItem>, modifier: Modifier = Modifier) {
    Column(
        modifier.width(StageSubNavSpec.RAIL_WIDTH_DP.dp).fillMaxHeight().background(CardDark).border(1.dp, BorderSubtle)
            .padding(vertical = 6.dp, horizontal = 3.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        for (item in items) SubNavCell(item, Modifier.fillMaxWidth())
    }
}

@Composable
private fun SubNavCell(item: SubNavItem, modifier: Modifier) {
    val tint = cellTint(item)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.heightIn(min = StageSubNavSpec.ITEM_MIN_DP.dp).clip(stageShape(10.dp)).stagePress(onClick = item.onClick)
            .padding(horizontal = 1.dp, vertical = 3.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.clip(stageShape(12.dp))
                .background(if (item.selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent)
                .padding(horizontal = 10.dp, vertical = 2.dp)
        ) {
            Text(item.icon + if (item.badge) "!" else "", color = tint, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Text(item.label, color = tint, fontSize = 10.sp, maxLines = 1, softWrap = false,
            fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Normal)
    }
}
