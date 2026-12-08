package com.stagereaper.console

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * v7.2.2 — barra de estudo do Estúdio: Count-in, Speed Trainer (submenu), Pitch ±6, Editor rápido na TAB e A/B.
 * Só envia comandos; o motor nunca é lido a cada quadro daqui.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioStudyBar(
    countInOn: Boolean,
    countInLeft: Int,
    onCountIn: () -> Unit,
    trainerOn: Boolean,
    trainerRunning: Boolean,
    trainerStart: Int,
    trainerCeil: Int,
    trainerPct: Int,
    onTrainerOn: () -> Unit,
    onTrainerStart: (Int) -> Unit,
    onTrainerCeil: (Int) -> Unit,
    pitchSemis: Int,
    onPitch: (Int) -> Unit,
    quickTabOn: Boolean,
    onQuickTab: () -> Unit,
    abSide: StudyTools.AbSide,
    abAvailable: Boolean,
    onAb: () -> Unit,
    onAbOff: () -> Unit,
    onOpenStems: () -> Unit
) {
    var trainerOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StudyChip(
                text = if (countInLeft > 0) "Contagem: $countInLeft" else "Count-in 1 comp.",
                on = countInOn, accent = LedAmber, onClick = onCountIn
            )
            StepperChip(label = "Tom (semitons)", value = StudyTools.semisLabel(pitchSemis),
                onMinus = { onPitch(-1) }, onPlus = { onPitch(+1) })
            StudyChip(text = if (quickTabOn) "✎ TAB: toque na nota" else "✎ Editor rápido TAB", on = quickTabOn,
                accent = AccentCyan, onClick = onQuickTab)
            if (abAvailable) {
                StudyChip(
                    text = when (abSide) {
                        StudyTools.AbSide.OFF -> "A/B stem × synth"
                        StudyTools.AbSide.STEM -> "A · Stem (toque p/ B)"
                        StudyTools.AbSide.SYNTH -> "B · Synth (toque p/ A)"
                    },
                    on = abSide != StudyTools.AbSide.OFF, accent = AccentCyan, onClick = onAb
                )
                if (abSide != StudyTools.AbSide.OFF) StudyChip(text = "A/B desl.", on = false, accent = AccentCyan, onClick = onAbOff)
            } else {
                StudyChip(text = "Mixer de stems", on = false, accent = AccentCyan, onClick = onOpenStems)
            }
        }
        StageDisclosure(
            label = "Speed Trainer",
            summary = when {
                !trainerOn -> "desligado"
                trainerRunning -> "$trainerPct% → teto $trainerCeil% (+5%/volta)"
                else -> "$trainerStart% → $trainerCeil% · marque o loop A–B"
            },
            expanded = trainerOpen,
            onToggle = { trainerOpen = !trainerOpen },
            accent = LedGreen
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StepperChip(label = "Início", value = "$trainerStart%", onMinus = { onTrainerStart(-5) }, onPlus = { onTrainerStart(+5) })
                StepperChip(label = "Teto", value = "$trainerCeil%", onMinus = { onTrainerCeil(-5) }, onPlus = { onTrainerCeil(+5) })
            }
            StudyChip(text = if (trainerOn) "Speed Trainer ligado" else "Ligar Speed Trainer", on = trainerOn,
                accent = LedGreen, onClick = onTrainerOn)
            Text("A cada volta completa do loop A–B a velocidade sobe 5% até o teto (o tom não muda).",
                color = TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun StudyChip(text: String, on: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minHeight = StageUi.TOUCH_MIN_DP.dp)
            .clip(stageShape(10.dp))
            .background(if (on) accent else BgDark)
            .border(if (on) 2.dp else 1.dp, if (on) Color.White.copy(alpha = 0.85f) else BorderSubtle, stageShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Text(text, color = if (on) Color.Black else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/**
 * v7.2.2 — editor rápido na TAB: para cada nota da batida, mesma nota em outra corda (corda ↑/↓, casa recalculada)
 * ou casa ±1 (muda a nota). Grava na partitura (com Desfazer do modo edição).
 */
@Composable
internal fun StudioQuickTabDialog(
    fingerings: List<StudyTools.Fingering>,
    tuningLowToHigh: IntArray,
    busy: Boolean,
    onMove: (StudyTools.Fingering, StudyTools.Fingering) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Editor rápido da TAB", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                val strings = tuningLowToHigh.size
                val used = fingerings.map { it.string }.toSet()
                fingerings.forEach { f ->
                    val pitch = tuningLowToHigh.getOrElse(f.string - 1) { 0 } + f.fret
                    // Corda 1 do alphaTab = mais grave; na tela, corda 1 = mais aguda (como no violão)
                    val shown = strings - f.string + 1
                    val up = StudyTools.moveString(f, +1, tuningLowToHigh, StudioEditor.MAX_FRET, used - f.string)
                    val down = StudyTools.moveString(f, -1, tuningLowToHigh, StudioEditor.MAX_FRET, used - f.string)
                    val fretMinus = StudyTools.shiftFret(f, -1, StudioEditor.MAX_FRET)
                    val fretPlus = StudyTools.shiftFret(f, +1, StudioEditor.MAX_FRET)
                    Column(
                        Modifier.fillMaxWidth().clip(stageShape(12.dp)).background(BgDark).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Corda $shown · casa ${f.fret} · ${StudyTools.noteName(pitch)}", color = TextPrimary,
                            fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuickButton("Corda aguda ↑", up != null && !busy, Modifier.weight(1f)) { up?.let { onMove(f, it) } }
                            QuickButton("Corda grave ↓", down != null && !busy, Modifier.weight(1f)) { down?.let { onMove(f, it) } }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuickButton("Casa −1", fretMinus != null && !busy, Modifier.weight(1f)) { fretMinus?.let { onMove(f, it) } }
                            QuickButton("Casa +1", fretPlus != null && !busy, Modifier.weight(1f)) { fretPlus?.let { onMove(f, it) } }
                        }
                    }
                }
                Text("Corda ↑/↓ mantém a mesma nota (a casa é recalculada); Casa ±1 muda a nota em meio tom.",
                    color = TextSecondary, fontSize = 11.sp)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Fechar", color = TextSecondary) }
            }
        }
    }
}

@Composable
private fun QuickButton(text: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = StageUi.TOUCH_MIN_DP.dp)
            .clip(stageShape(10.dp))
            .background(if (enabled) CardElevated else BgDark)
            .border(1.dp, if (enabled) AccentCyan else BorderSubtle, stageShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(text, color = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.5f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
