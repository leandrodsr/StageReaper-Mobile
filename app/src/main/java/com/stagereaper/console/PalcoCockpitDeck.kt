package com.stagereaper.console

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** V7.5 — estado do VS no Palco (montado no PalcoTab; o método dele só repassa). */
internal class PalcoVsUi(
    val track: VsTrackItem?,
    val title: String?,
    val hasAudio: Boolean,
    val library: List<VsTrackItem>,
    val playing: Boolean,
    val posSec: Float,
    val durSec: Float,
    val volume: Float,
    val routing: Int,
    val rate: Float,
    val countInEnabled: Boolean,
    val countInRemaining: Int,
    val loopEnabled: Boolean,
    val loopStartSec: Float,
    val loopEndSec: Float,
    val syncLink: Boolean,
    val review: BeatMapReviewUiState?
)

internal class PalcoVsActions(
    val onTogglePlay: () -> Unit,
    val onSeek: (Float) -> Unit,
    val onToggleCountIn: () -> Unit,
    val onToggleLoop: () -> Unit,
    val onRouting: (Int) -> Unit,
    val onRate: (Float) -> Unit,
    val onVolume: (Float) -> Unit,
    val onImport: () -> Unit,
    val onSelect: (VsTrackItem) -> Unit,
    val onRename: (String, String) -> Unit,
    val onDelete: (VsTrackItem) -> Unit,
    val onToggleSyncLink: () -> Unit,
    val onMapEdit: (StageMapEdit) -> Unit,
    val onSaveDownbeat: (Long) -> Unit,
    val onResetToAuto: () -> Unit
)

/** V7.5 — música/banda ativas e o que a Letra e o Spotify precisam. */
internal class PalcoSongUi(
    val band: BandProfile?,
    val song: SetlistSong?,
    val spotifyExpanded: Boolean,
    val onToggleSpotify: () -> Unit,
    val onSaveSpotify: (String) -> Unit,
    val onGoToSetlist: () -> Unit,
    val onNotifyNoVs: () -> Unit
)

/** Toques do TAP (zerados quando o BPM muda por ÷2 / ±1 / ×2). */
internal class TapHolder { var taps: List<Long> = emptyList() }

/** Compasso atual e total do mapa do VS ("c. 12/86"); null sem mapa com compassos. */
internal fun barProgress(grid: BeatgridOps.Grid?, posSec: Float): Pair<Int, Int>? {
    if (grid == null || grid.barHeads.isEmpty()) return null
    val total = grid.barNo[grid.barHeads.last()]
    val i = grid.barHeadAt(posSec.toDouble())
    return (if (i >= 0) grid.barNo[i] else 0) to total
}

/**
 * V7.5 — Cockpit fixo do Palco (sem rolagem): visor de LEDs pulsando no tempo, BPM com ÷2 / −1 / +1 / ×2, barra do
 * VS com o compasso atual, os 3 disparos (TAP · CLICK · TOCAR VS — só CLICK e TOCAR VS preenchidos), Vol. Click e
 * Vol. VS finos e a gaveta "Ajustes ▾". Cada bloco é uma função pequena (DEX ≤ 120 registradores).
 */
@Composable
internal fun PalcoCockpitDeck(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions, compact: Boolean) {
    val taps = remember { TapHolder() }
    var drawer by rememberSaveable { mutableStateOf(false) }
    CockpitPanel(compact) {
        CockpitVisor(m, compact)
        CockpitBpmRow(m, ma, taps, compact)
        CockpitProgress(v, va)
        CockpitActions(m, ma, v, va, taps)
        CockpitFaders(m, ma, v, va)
        DrawerChip(m, v, drawer) { drawer = !drawer }
        StageSubmenuReveal(visible = drawer, topSpacing = 0.dp) { PalcoCalibrationSheet(m, ma, v, va) }
    }
}

@Composable
private fun CockpitVisor(m: MetronomeUi, compact: Boolean) {
    val meter = rememberLiveMeter(m)
    val leds = MeterLayout.leds(meter.num, meter.den, meter.dotted)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${meter.num}/${meter.den}", color = if (leds.ternary) AccentGreen else TextSecondary, fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold, style = TabularNums)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp, Alignment.CenterHorizontally)) {
            for (i in 0 until leds.pulses) {
                BeatLed(i + 1, m.playing && m.currentBeat == i + 1, leds.strong[i], leds.strong[i] && i == 0 && m.accentFirstBeat,
                    if (compact) 22.dp else 28.dp)
            }
        }
        Text(if (meter.fromMap) "mapa" else "click", color = TextSecondary, fontSize = 10.sp)
    }
}

/** LED do pulso: acende e "salta" com mola no tempo dele (Tempo 1 em âmbar com Acento ligado). */
@Composable
private fun BeatLed(n: Int, on: Boolean, strong: Boolean, accent: Boolean, size: Dp) {
    val color = when {
        accent -> AccentAmber
        strong -> AccentCyan
        else -> TextSecondary
    }
    val s by animateFloatAsState(if (on) 1.18f else 1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium), label = "led")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.scale(s).size(if (strong) size else size * 0.82f).clip(CircleShape)
            .background(if (on) color else BgDark)
            .border(if (strong) 2.dp else 1.dp, color.copy(alpha = if (on) 1f else 0.55f), CircleShape)
    ) {
        Text("$n", color = if (on) Color.Black else color, fontSize = 11.sp, fontWeight = FontWeight.Bold, style = TabularNums)
    }
}

@Composable
private fun CockpitBpmRow(m: MetronomeUi, ma: MetronomeActions, taps: TapHolder, compact: Boolean) {
    var typing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BpmStep("÷2", Modifier.weight(1f)) { taps.taps = emptyList(); ma.onChangeBpm((m.bpm * 0.5f).coerceAtLeast(30f)) }
        BpmStep("-1", Modifier.weight(1f)) { taps.taps = emptyList(); ma.onChangeBpm(m.bpm - 1f) }
        BpmReadout(m, compact, Modifier.weight(if (compact) 1.4f else 1.7f)) { typing = true }
        BpmStep("+1", Modifier.weight(1f)) { taps.taps = emptyList(); ma.onChangeBpm(m.bpm + 1f) }
        BpmStep("×2", Modifier.weight(1f)) { taps.taps = emptyList(); ma.onChangeBpm((m.bpm * 2f).coerceAtMost(300f)) }
    }
    if (typing) {
        BpmEntryDialog(initial = m.bpm.toDouble(), title = "BPM do metrônomo", onDismiss = { typing = false }) { bpm ->
            typing = false
            taps.taps = emptyList()
            ma.onChangeBpm(bpm.toFloat())
        }
    }
}

/**
 * Passo de BPM: ≥ 48 dp, uma linha sem quebra e padding enxuto (2 dp) — em paisagem o "÷2"/"×2" não perde o dígito
 * (o TactileButton tem 10 dp de padding de cada lado).
 */
@Composable
private fun BpmStep(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.widthIn(min = PalcoLayout.BPM_STEP_MIN_DP.dp).height(44.dp).clip(stageShape(10.dp)).background(BgDark)
            .border(1.dp, AccentCyan.copy(alpha = 0.45f), stageShape(10.dp)).stagePress(onClick = onClick)
            .padding(horizontal = PalcoLayout.BPM_STEP_PAD_DP.dp)
    ) {
        Text(label, color = AccentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1, softWrap = false,
            style = TabularNums)
    }
}

/** Painel do Cockpit: como o do Mixer, mas com espaçamento vertical enxuto no modo compacto (paisagem). */
@Composable
private fun CockpitPanel(compact: Boolean, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(stageShape(16.dp)).background(CardDark).border(1.dp, BorderSubtle, stageShape(16.dp))
            .padding(if (compact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(PalcoLayout.cockpitSpacingDp(compact).dp),
        content = content
    )
}

@Composable
private fun BpmReadout(m: MetronomeUi, compact: Boolean, modifier: Modifier, onType: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clip(stageShape(10.dp)).stagePress(onClick = onType).padding(horizontal = 4.dp)) {
        Text(String.format(Locale.US, if (bpmIsWhole(m.bpm)) "%.0f" else "%.1f", m.bpm), color = TextPrimary,
            fontSize = if (compact) 28.sp else 34.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, style = TabularNums)
        Text(if (m.clickSubdivision > 1) "BPM • ${m.clickSubdivision}x ✎" else "BPM ✎",
            color = if (m.clickSubdivision > 1) AccentCyan else TextSecondary, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun CockpitProgress(v: PalcoVsUi, va: PalcoVsActions) {
    val grid = remember(v.review?.effective?.rawJson) { v.review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    val bars = barProgress(grid, v.posSec)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(v.title ?: if (v.library.isEmpty()) "Nenhum VS importado" else "Escolha um VS em VS & Spotify",
                color = if (v.hasAudio) TextPrimary else AccentAmber, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (v.countInRemaining > 0) Text("Contagem: ${v.countInRemaining}", color = AccentAmber, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, style = TabularNums)
        }
        Slider(
            value = if (v.durSec > 0f) v.posSec.coerceIn(0f, v.durSec) else 0f,
            onValueChange = { if (v.durSec > 0f) va.onSeek(it) },
            valueRange = 0f..maxOf(1f, v.durSec), enabled = v.hasAudio,
            colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan),
            modifier = Modifier.fillMaxWidth().height(28.dp)
        )
        ProgressTimes(v, bars)
    }
}

@Composable
private fun ProgressTimes(v: PalcoVsUi, bars: Pair<Int, Int>?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(StageStudioExtensions.formatDuration(v.posSec), color = TextSecondary, fontSize = 11.sp, style = TabularNums)
        Text(bars?.let { "c. ${it.first}/${it.second}" } ?: "", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            style = TabularNums, modifier = Modifier.weight(1f).padding(horizontal = 6.dp), textAlign = TextAlign.Center)
        Text(StageStudioExtensions.formatDuration(v.durSec), color = TextSecondary, fontSize = 11.sp, style = TabularNums)
    }
}

@Composable
private fun CockpitActions(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions, taps: TapHolder) {
    val toggleClick = rememberDebouncedAction(350L, ma.onToggleMetronome)
    val toggleVs = rememberDebouncedAction(350L, va.onTogglePlay)
    val tempo1 = m.currentBeat == 1
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TactileButton("TAP", onClick = {
            ma.onManualLock()
            val step = TapTempo.tap(taps.taps, System.currentTimeMillis())
            taps.taps = step.taps
            step.bpm?.let(ma.onChangeBpm)
        }, modifier = Modifier.weight(0.8f), height = StageUi.MAIN_ACTION_MIN_DP.dp, fontSize = 15)
        LiveFireButton(if (m.playing) "PARAR" else "CLICK", if (m.playing) AccentRed else AccentGreen, m.playing && tempo1,
            true, Modifier.weight(1f), toggleClick)
        LiveFireButton(if (v.playing) "PAUSAR VS" else "TOCAR VS", if (v.playing) AccentRed else AccentCyan, v.playing && tempo1,
            v.hasAudio, Modifier.weight(1.25f), toggleVs)
    }
}

/**
 * Disparo ao vivo: preenchimento sólido vibrante (só CLICK e TOCAR VS), pulso com mola no Tempo 1 enquanto toca e
 * vibração firme no toque.
 */
@Composable
private fun LiveFireButton(label: String, color: Color, pulse: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val fill by animateColorAsState(if (enabled) color else BgDark, tween(180), label = "fire")
    val s by animateFloatAsState(if (pulse) 1.05f else 1f, spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMediumLow), label = "pulso")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.scale(s).heightIn(min = StageUi.MAIN_ACTION_MIN_DP.dp).clip(stageShape(12.dp)).background(fill)
            .border(if (pulse) 2.dp else 1.dp, if (pulse) Color.White else color.copy(alpha = 0.7f), stageShape(12.dp))
            .stagePress(enabled = enabled, haptic = false) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
    ) {
        Text(label, color = if (enabled) Color.Black else TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
private fun CockpitFaders(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThinFader("Vol. Click", m.clickVolume, ma.onChangeClickVolume, Modifier.weight(1f))
        ThinFader("Vol. VS", v.volume, va.onVolume, Modifier.weight(1f))
    }
}

@Composable
private fun ThinFader(label: String, value: Float, onChange: (Float) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("${(value * 100).toInt()}%", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, style = TabularNums)
        }
        StageFader(value, 1.3f, enabled = true, onChange = onChange, onCommit = onChange, modifier = Modifier.fillMaxWidth())
    }
}

/** Chip "Ajustes ▾" com o resumo do que está ligado; a seta gira ao abrir. */
@Composable
private fun DrawerChip(m: MetronomeUi, v: PalcoVsUi, open: Boolean, onToggle: () -> Unit) {
    val angle by animateFloatAsState(if (open) 180f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "seta")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(stageShape(10.dp)).background(BgDark)
            .border(1.dp, if (open) AccentAmber else BorderSubtle, stageShape(10.dp)).stagePress(onClick = onToggle)
            .padding(horizontal = 10.dp)
    ) {
        Text("Ajustes", color = AccentAmber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(calibrationSummary(m, v), color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        Text("▾", color = AccentAmber, fontSize = 15.sp, modifier = Modifier.rotate(angle))
    }
}

/** Resumo da gaveta: "Sub 1x • Acento ON • Count-In • Link Click". */
internal fun calibrationSummary(m: MetronomeUi, v: PalcoVsUi): String = buildString {
    append("Sub ").append(m.clickSubdivision).append('x')
    append(" • Acento ").append(if (m.accentFirstBeat) "ON" else "OFF")
    if (v.countInEnabled) append(" • Count-In")
    if (v.syncLink) append(" • Link Click")
    if (m.autoSync) append(" • Auto-Sync")
}
