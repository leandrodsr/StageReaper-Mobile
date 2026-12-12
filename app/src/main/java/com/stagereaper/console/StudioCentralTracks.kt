package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * v7.3 — Central de Faixas & Mixer: lista de pistas da partitura + "+ Nova Pista" (Guitarra Solo/Base, Violão, Baixo,
 * Teclado/Synth, Bateria). Composables pequenos e isolados (dexdump ≤ 120 registradores).
 */

@Composable
internal fun StudioCentralTrackList(ui: StudioCentralUi, act: StudioCentralActions) {
    val canDelete = ui.tracks.size > 1
    ui.tracks.forEach { t -> CentralTrackRow(t, t.index == ui.displayed, ui, act, canDelete && t.manual) }
    StudioNewTrackPicker(act.onAddTrack)
}

@Composable
private fun CentralTrackRow(t: CentralTrack, sel: Boolean, ui: StudioCentralUi, act: StudioCentralActions, deletable: Boolean) {
    val tone = if (sel) AccentCyan else TextPrimary
    val back = if (sel) AccentCyan.copy(alpha = 0.14f) else BgDark
    val edge = if (sel) AccentCyan else BorderSubtle
    val rowModifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(stageShape(10.dp)).background(back)
        .border(1.dp, edge, stageShape(10.dp)).stagePress { act.onSelectTrack(t.index) }.padding(horizontal = 10.dp)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = rowModifier) {
        StageLed(if (sel) AccentCyan else TextSecondary, on = sel)
        Spacer(Modifier.width(8.dp))
        Text(t.icon, fontSize = 15.sp)
        Spacer(Modifier.width(6.dp))
        Text(t.name, color = tone, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (deletable) CentralTrackDelete(t, act)
        ActivityBars(ui.playing && t.audible && ui.audioMode.usesSynth)
    }
}

/** Excluir pista manual: pede confirmação no próprio botão (2 toques). */
@Composable
private fun CentralTrackDelete(t: CentralTrack, act: StudioCentralActions) {
    var armed by remember(t.index) { mutableStateOf(false) }
    val label = if (armed) "Excluir?" else "🗑"
    TextButton(onClick = { if (armed) act.onDeleteTrack(t.index) else armed = true }) {
        Text(label, color = LedRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StudioNewTrackPicker(onAdd: (StudioNewTrack.Kind) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val border = if (open) AccentGreen else BorderSubtle
    val buttonModifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(stageShape(10.dp)).background(BgDark)
        .border(1.dp, border, stageShape(10.dp)).stagePress { open = !open }.padding(horizontal = 10.dp)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = buttonModifier) {
        Text("+ Nova Pista", color = AccentGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    if (open) {
        Text("Pista vazia nos compassos da partitura, salva no arquivo e aberta no editor de TAB.",
            color = TextSecondary, fontSize = 11.sp)
        StudioChipFlow {
            StudioNewTrack.Kind.entries.forEach { k -> NewTrackChip(k) { open = false; onAdd(k) } }
        }
    }
}

@Composable
private fun NewTrackChip(kind: StudioNewTrack.Kind, onClick: () -> Unit) {
    val m = Modifier.heightIn(min = 40.dp).clip(stageShape(10.dp)).background(AccentGreen.copy(alpha = 0.12f))
        .border(1.dp, AccentGreen, stageShape(10.dp)).stagePress(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, modifier = m) {
        Text(kind.label, color = AccentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
