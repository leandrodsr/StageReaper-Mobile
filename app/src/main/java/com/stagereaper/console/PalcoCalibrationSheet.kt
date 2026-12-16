package com.stagereaper.console

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Submenus da gaveta (um aberto por vez). */
internal object CalibMenu {
    const val NONE = 0
    const val BAND = 1
    const val METER = 2
    const val SUB = 3
    const val OUT = 4

    fun toggle(current: Int, menu: Int): Int = if (current == menu) NONE else menu
}

/**
 * V7.5 — gaveta "Ajustes ▾" do Cockpit: Sub, Acento 1, Virada Composta, Count-In, Link Click e, para o clique,
 * Auto-Sync, banda de escuta, compasso e saída. Tudo o que antes rolava abaixo do metrônomo, sem duplicar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PalcoCalibrationSheet(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions) {
    var open by remember { mutableIntStateOf(CalibMenu.NONE) }
    MixerInset {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ClickTogglesRow(m, ma, open) { open = CalibMenu.toggle(open, it) }
            VsTogglesRow(v, va)
        }
        CompoundTurnHint()
        CalibSubmenus(m, ma, open) { open = CalibMenu.NONE }
    }
    SyncRow(m, ma, open) { open = CalibMenu.toggle(open, it) }
}

@Composable
private fun ClickTogglesRow(m: MetronomeUi, ma: MetronomeActions, open: Int, onMenu: (Int) -> Unit) {
    TactileButton("Sub: ${m.clickSubdivision}x ▾", onClick = { onMenu(CalibMenu.SUB) }, active = open == CalibMenu.SUB,
        accent = AccentAmber, fontSize = 12)
    TactileButton(if (m.accentFirstBeat) "Acento 1: ON" else "Acento 1: OFF", onClick = ma.onToggleAccent,
        active = m.accentFirstBeat, accent = AccentAmber, fontSize = 12)
    CompoundTurnToggle()
    TactileButton("Saída Click: ${routeShortLabel(m.clickRouting)} ▾", onClick = { onMenu(CalibMenu.OUT) },
        active = open == CalibMenu.OUT, accent = AccentGreen, fontSize = 12)
}

@Composable
private fun VsTogglesRow(v: PalcoVsUi, va: PalcoVsActions) {
    TactileButton("Count-In", onClick = va.onToggleCountIn, active = v.countInEnabled, accent = AccentGreen, fontSize = 12)
    TactileButton(if (v.syncLink) "Link Click: ON" else "Link Click: OFF", onClick = va.onToggleSyncLink, active = v.syncLink,
        accent = AccentCyan, fontSize = 12)
}

@Composable
private fun SyncRow(m: MetronomeUi, ma: MetronomeActions, open: Int, onMenu: (Int) -> Unit) {
    MixerInset {
        Text("ANDAMENTO", color = AccentCyan, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        AutoSyncButtons(m, ma, open, onMenu)
        if (m.autoSync && !m.vsPlaying) {
            Text("Auto-Sync sem VS ouve a banda pela entrada (IN ligado). Com VS tocando ele segue o mapa.",
                color = TextSecondary, fontSize = 10.sp)
        }
        StageSubmenuReveal(visible = open == CalibMenu.BAND, topSpacing = 0.dp) {
            AutoSyncBandSubmenuBox(selectedBand = m.autoSyncBandMode) { ma.onChangeAutoSyncBand(it); onMenu(CalibMenu.BAND) }
        }
        StageSubmenuReveal(visible = open == CalibMenu.METER, topSpacing = 0.dp) {
            TimeSignatureSubmenuBox(timeSigNum = m.timeSigNum, timeSigDen = m.timeSigDen) { n, d -> ma.onChangeTimeSig(n, d); onMenu(CalibMenu.METER) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoSyncButtons(m: MetronomeUi, ma: MetronomeActions, open: Int, onMenu: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton(if (m.autoSync) "Auto-Sync: ON" else "Auto-Sync", onClick = ma.onToggleAutoSync, active = m.autoSync, fontSize = 12)
        TactileButton("Banda: ${autoSyncBandShortLabel(m.autoSyncBandMode)} ▾", onClick = { onMenu(CalibMenu.BAND) },
            active = open == CalibMenu.BAND, fontSize = 12)
        if (m.detectedBpm >= 45f) {
            TactileButton(String.format(Locale.US, "Det: %.0f", m.detectedBpm), onClick = { ma.onChangeBpm(m.detectedBpm) },
                active = m.detectedBeatCounter % 2 == 1, accent = AccentGreen, fontSize = 12)
        }
        TactileButton("Compasso: ${m.timeSigNum}/${m.timeSigDen} ▾", onClick = { onMenu(CalibMenu.METER) },
            active = open == CalibMenu.METER, fontSize = 12)
    }
}

@Composable
private fun CalibSubmenus(m: MetronomeUi, ma: MetronomeActions, open: Int, onClose: () -> Unit) {
    StageSubmenuReveal(visible = open == CalibMenu.SUB, topSpacing = 0.dp) {
        ClickSubdivisionSubmenuBox(selectedSubdivision = m.clickSubdivision) { sub ->
            runCatching { NativeAudioBridge.setManualSubdivision(sub) }
            ma.onChangeClickSubdivision(sub)
            onClose()
        }
    }
    StageSubmenuReveal(visible = open == CalibMenu.OUT, topSpacing = 0.dp) {
        RoutingSelectorRow(label = "Saída Click:", selectedMode = m.clickRouting) { ma.onChangeClickRouting(it); onClose() }
    }
}
