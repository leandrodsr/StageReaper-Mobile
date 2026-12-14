package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

/** v7.5 — estado do metrônomo lido pelo painel (montado no PalcoTab, sem inflar o método dele). */
internal class MetronomeUi(
    val autoSync: Boolean,
    val detectedBpm: Float,
    val detectedBeatCounter: Int,
    val playing: Boolean,
    val bpm: Float,
    val timeSigNum: Int,
    val timeSigDen: Int,
    val accentFirstBeat: Boolean,
    val currentBeat: Int,
    val clickVolume: Float,
    val clickRouting: Int,
    val clickSubdivision: Int,
    val autoSyncBandMode: Int,
    val vsPlaying: Boolean
)

internal class MetronomeActions(
    val onToggleAutoSync: () -> Unit,
    val onToggleMetronome: () -> Unit,
    val onToggleAccent: () -> Unit,
    val onChangeBpm: (Float) -> Unit,
    val onManualLock: () -> Unit,
    val onChangeTimeSig: (Int, Int) -> Unit,
    val onChangeClickVolume: (Float) -> Unit,
    val onChangeClickRouting: (Int) -> Unit,
    val onChangeClickSubdivision: (Int) -> Unit,
    val onChangeAutoSyncBand: (Int) -> Unit
)

/** Compasso que o clique está tocando agora: o do mapa do VS (12/8 por seção) ou o do metrônomo. */
private class LiveMeter(val num: Int, val den: Int, val dotted: Boolean, val fromMap: Boolean)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StageMetronomePanel(ui: MetronomeUi, act: MetronomeActions) {
    var taps by remember { mutableStateOf(listOf<Long>()) }
    var openMenu by remember { mutableIntStateOf(0) }       // 0 nada, 1 banda, 2 compasso, 3 sub, 4 saída
    var showClickSettings by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(LiveMeter(ui.timeSigNum, ui.timeSigDen, false, false)) }
    var inputOn by remember { mutableStateOf(true) }
    LaunchedEffect(ui.vsPlaying, ui.timeSigNum, ui.timeSigDen) {
        while (true) {
            live = if (ui.vsPlaying && NativeAudioBridge.isVsBeatMapReady()) {
                // v7.5.2 Virada Composta: trecho 12/8/6/8 → grupos de 3 (ON) ou o 4/4 da faixa (OFF)
                val m = CompoundTurn.ledMeter(NativeAudioBridge.getCompoundSectionState(),
                    NativeAudioBridge.getDetectedTimeSigNumerator().coerceIn(1, 16), NativeAudioBridge.getDetectedTimeSigDenominator(),
                    NativeAudioBridge.getSixEightFeelMode() == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED)
                LiveMeter(m.num, m.den, m.dotted, true)
            } else {
                LiveMeter(ui.timeSigNum, ui.timeSigDen, NativeAudioBridge.getSixEightFeelMode() == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED, false)
            }
            inputOn = NativeAudioBridge.isInputStreamActive()
            delay(120L)
        }
    }
    fun toggle(menu: Int) { openMenu = if (openMenu == menu) 0 else menu }

    MixerPanel {
        MixerHeader("METRÔNOMO", if (ui.playing) "● tocando" else "parado", if (ui.playing) AccentGreen else TextSecondary)

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton(if (ui.autoSync) "Auto-Sync: ON" else "Auto-Sync", onClick = act.onToggleAutoSync, active = ui.autoSync)
            TactileButton("Banda: ${autoSyncBandShortLabel(ui.autoSyncBandMode)} ▾", onClick = { toggle(1) }, active = openMenu == 1, fontSize = 12)
            if (ui.detectedBpm >= 45f) {
                TactileButton(String.format(Locale.US, "Det: %.0f", ui.detectedBpm), onClick = { act.onChangeBpm(ui.detectedBpm) },
                    active = ui.detectedBeatCounter % 2 == 1, accent = AccentGreen, fontSize = 12)
            }
            TactileButton("Compasso: ${ui.timeSigNum}/${ui.timeSigDen} ▾", onClick = { toggle(2) }, active = openMenu == 2, fontSize = 12)
        }
        if (ui.autoSync && !ui.vsPlaying && !inputOn) {
            Text("Auto-Sync sem VS ouve a banda pela entrada: ligue IN. Com VS tocando ele segue o mapa (microfone desligado).",
                color = AccentAmber, fontSize = 10.sp)
        }
        StageSubmenuReveal(visible = openMenu == 1, topSpacing = 0.dp) {
            AutoSyncBandSubmenuBox(selectedBand = ui.autoSyncBandMode) { act.onChangeAutoSyncBand(it); openMenu = 0 }
        }
        StageSubmenuReveal(visible = openMenu == 2, topSpacing = 0.dp) {
            TimeSignatureSubmenuBox(timeSigNum = ui.timeSigNum, timeSigDen = ui.timeSigDen) { n, d -> act.onChangeTimeSig(n, d); openMenu = 0 }
        }

        PulseLeds(live, ui.currentBeat, ui.playing, ui.accentFirstBeat)

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            TactileButton("÷2", onClick = { taps = emptyList(); act.onChangeBpm((ui.bpm * 0.5f).coerceAtLeast(30f)) })
            TactileButton("-1", onClick = { taps = emptyList(); act.onChangeBpm(ui.bpm - 1f) })
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clip(stageShape(10.dp)).stagePress { typing = true }.padding(horizontal = 8.dp)) {
                Text(String.format(Locale.US, if (abs1(ui.bpm)) "%.0f" else "%.1f", ui.bpm), color = TextPrimary, fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1, style = TabularNums)
                Text(if (ui.clickSubdivision > 1) "BPM • ${ui.clickSubdivision}x ✎" else "BPM ✎",
                    color = if (ui.clickSubdivision > 1) AccentCyan else TextSecondary, fontSize = 10.sp, maxLines = 1)
            }
            TactileButton("+1", onClick = { taps = emptyList(); act.onChangeBpm(ui.bpm + 1f) })
            TactileButton("×2", onClick = { taps = emptyList(); act.onChangeBpm((ui.bpm * 2f).coerceAtMost(300f)) })
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TactileButton("TAP", onClick = {
                act.onManualLock()
                val step = TapTempo.tap(taps, System.currentTimeMillis())
                taps = step.taps
                step.bpm?.let(act.onChangeBpm)
            }, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14)
            TactileButton(if (ui.playing) "PARAR" else "CLICK", onClick = act.onToggleMetronome, active = true,
                accent = if (ui.playing) AccentRed else AccentGreen, modifier = Modifier.weight(1.2f), height = 48.dp, fontSize = 14)
        }

        MixerValueRow("Vol. Click", "${(ui.clickVolume * 100).toInt()}%") { m ->
            StageFader(ui.clickVolume, 1.3f, enabled = true, onChange = act.onChangeClickVolume, onCommit = act.onChangeClickVolume, modifier = m)
        }

        StageSectionToggle(
            title = "Ajustes do Click",
            summary = "Sub ${ui.clickSubdivision}x • Acento ${if (ui.accentFirstBeat) "ON" else "OFF"} • " +
                "${CompoundTurn.summary(CompoundTurn.enabled.value)} • ${routeShortLabel(ui.clickRouting)}",
            expanded = showClickSettings,
            accent = AccentAmber,
            onToggle = { showClickSettings = !showClickSettings; if (!showClickSettings && openMenu >= 3) openMenu = 0 }
        )
        StageSubmenuReveal(visible = showClickSettings, topSpacing = 0.dp) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TactileButton("Sub: ${ui.clickSubdivision}x ▾", onClick = { toggle(3) }, active = openMenu == 3, accent = AccentAmber, fontSize = 12)
                TactileButton(if (ui.accentFirstBeat) "Acento 1: ON" else "Acento 1: OFF", onClick = act.onToggleAccent,
                    active = ui.accentFirstBeat, accent = AccentAmber, fontSize = 12)
                CompoundTurnToggle()
                TactileButton("Saída: ${routeShortLabel(ui.clickRouting)} ▾", onClick = { toggle(4) }, active = openMenu == 4,
                    accent = AccentGreen, fontSize = 12)
            }
            CompoundTurnHint()
            StageSubmenuReveal(visible = openMenu == 3, topSpacing = 0.dp) {
                ClickSubdivisionSubmenuBox(selectedSubdivision = ui.clickSubdivision) { sub ->
                    runCatching { NativeAudioBridge.setManualSubdivision(sub) }
                    act.onChangeClickSubdivision(sub)
                    openMenu = 0
                }
            }
            StageSubmenuReveal(visible = openMenu == 4, topSpacing = 0.dp) {
                RoutingSelectorRow(label = "Saída Click:", selectedMode = ui.clickRouting) { act.onChangeClickRouting(it); openMenu = 0 }
            }
        }
    }

    if (typing) {
        BpmEntryDialog(initial = ui.bpm.toDouble(), title = "BPM do metrônomo", onDismiss = { typing = false }) { v ->
            typing = false
            taps = emptyList()
            act.onChangeBpm(v.toFloat())
        }
    }
}

private fun abs1(v: Float): Boolean = kotlin.math.abs(v - Math.round(v)) < 0.05f

/**
 * LEDs do pulso: binário (4/4, 3/4) com o Tempo 1 aceso em âmbar; composto (6/8, 12/8) com os tempos fortes de cada
 * grupo de 3 colcheias destacados e, no pulso pontuado do mapa, três pontinhos de subdivisão sob cada LED.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PulseLeds(meter: LiveMeter, currentBeat: Int, playing: Boolean, accent: Boolean) {
    val leds = MeterLayout.leds(meter.num, meter.den, meter.dotted)
    MixerInset {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${meter.num}/${meter.den}" + if (meter.fromMap) " • mapa do VS" else "", color = if (leds.ternary) AccentGreen else TextSecondary,
                fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (leds.ternary) Text(if (leds.pulses <= 4) "pulso ♩. = 3 colcheias" else "colcheias em grupos de 3", color = TextSecondary, fontSize = 10.sp)
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until leds.pulses) {
                val on = playing && currentBeat == i + 1
                val strong = leds.strong[i]
                val color = when {
                    strong && i == 0 && accent -> AccentAmber
                    strong -> AccentCyan
                    else -> TextSecondary
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(if (strong) 30.dp else 24.dp).clip(CircleShape)
                            .background(if (on) color else BgDark)
                            .border(if (strong) 2.dp else 1.dp, color.copy(alpha = if (on) 1f else 0.6f), CircleShape)
                    ) {
                        Text("${i + 1}", color = if (on) Color.Black else color, fontSize = if (strong) 12.sp else 10.sp,
                            fontWeight = FontWeight.Bold, style = TabularNums)
                    }
                    if (leds.ternary && leds.pulses <= 4) {
                        Spacer(Modifier.height(3.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(3) { k ->
                                Box(Modifier.size(4.dp).clip(CircleShape).background(
                                    if (on && k == 0) color else color.copy(alpha = 0.35f)))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Diálogo de BPM exato (vírgula ou ponto; 30–300). Usado pelo metrônomo e pelo MAPA DO VS. */
@Composable
internal fun BpmEntryDialog(initial: Double, title: String, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by remember { mutableStateOf(String.format(Locale.US, "%.1f", initial)) }
    val parsed = StageMapEdit.parseBpm(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text(title, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = { text = it.take(7) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = TabularNums.copy(fontSize = 22.sp, color = TextPrimary, fontWeight = FontWeight.Bold),
                    label = { Text("BPM (30–300)", fontSize = 12.sp) }
                )
                Text(if (parsed == null) "Digite um número entre 30 e 300 (ex.: 146.0)." else
                    "Trava o andamento em ${StageMapEditText.trimBpm(parsed)} e desliga o Auto-Sync.",
                    color = if (parsed == null) AccentAmber else TextSecondary, fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onConfirm) }, enabled = parsed != null) {
                Text("Aplicar", color = if (parsed != null) AccentGreen else TextSecondary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) } }
    )
}

