package com.stagereaper.console

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v7.8.5-2 — seções do Grid tool, dentro de "Ajustar grade": marcar o compasso à vista, dar nome, andar um compasso e
 * excluir. Só mexe no arquivo auxiliar ([StageAnchorStore]); a grade e o `.beatmap` ficam como estão.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GridSections(grid: BeatgridOps.Grid, path: String, here: Double, onView: (Double) -> Unit) {
    val list = StageAnchorStore.remember(path)
    var selected by remember(path) { mutableIntStateOf(-1) }
    val hereBar = StageAnchors.headIndex(grid, here).takeIf { it >= 0 }?.let { grid.barNo[grid.barHeads[it]] }
    Text(if (list.isEmpty()) "SEÇÕES" else "SEÇÕES (${list.size})", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    Text(
        if (list.isEmpty()) "Marque onde começa cada parte: ela aparece no Cockpit em pé, no Setlist e nos saltos de Loops."
        else "Toque numa seção para mudar o nome ou o compasso.",
        color = TextSecondary, fontSize = 11.sp
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.forEachIndexed { i, a ->
            TactileButton(StageAnchors.label(grid, a), onClick = {
                selected = if (selected == i) -1 else i
                onView(a.sec)
            }, active = selected == i, accent = AccentGreen, height = 44.dp, fontSize = 12)
        }
        TactileButton(if (hereBar == null) "+ Seção" else "+ Seção no c. $hereBar", onClick = {
            val next = StageAnchors.add(list, grid, here)
            StageAnchorStore.edit(path, next)
            selected = next.indexOfFirst { StageAnchors.barOf(grid, it) == hereBar }
        }, accent = AccentGreen, height = 44.dp, fontSize = 12)
        if (StageAnchorStore.undo?.first == StageAnchorStore.idOf(path)) TactileButton("Desfazer", onClick = {
            selected = -1
            StageAnchorStore.undoLast()
        }, accent = AccentAmber, height = 44.dp, fontSize = 12)
    }
    val open = list.getOrNull(selected) ?: return
    SectionEditor(open, list, selected, grid, onEdit = { StageAnchorStore.edit(path, it) }, onClose = { selected = -1 })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionEditor(
    a: GridAnchor, list: List<GridAnchor>, i: Int, grid: BeatgridOps.Grid, onEdit: (List<GridAnchor>) -> Unit, onClose: () -> Unit
) {
    var typed by remember(a.frame, a.name) { mutableStateOf(a.name) }
    MixerInset {
        StageTextField(value = typed, onValueChange = { typed = it.take(StageAnchors.MAX_NAME) }, label = "Nome da seção", placeholder = "Ex.: Refrão")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (n in StageAnchors.NAMES) TactileButton(n, onClick = { onEdit(StageAnchors.rename(list, i, StageAnchors.numbered(list, n, i))) },
                active = a.name == n, accent = AccentCyan, height = 44.dp, fontSize = 12)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton("Salvar nome", onClick = { onEdit(StageAnchors.rename(list, i, typed)); onClose() },
                accent = AccentGreen, height = 44.dp, fontSize = 12, enabled = StageAnchors.cleanName(typed) != a.name)
            TactileButton("◀ 1 comp.", onClick = { onEdit(StageAnchors.nudge(list, grid, i, -1)) }, accent = AccentCyan, height = 44.dp, fontSize = 12)
            TactileButton("1 comp. ▶", onClick = { onEdit(StageAnchors.nudge(list, grid, i, 1)) }, accent = AccentCyan, height = 44.dp, fontSize = 12)
            TactileButton("Excluir", onClick = { onEdit(StageAnchors.remove(list, i)); onClose() }, accent = AccentRed, height = 44.dp, fontSize = 12)
        }
    }
}
