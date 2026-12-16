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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

/** V7.5 — tudo o que o Palco mostra, num objeto imutável (montado no PalcoTab). */
internal class PalcoUiState(val m: MetronomeUi, val v: PalcoVsUi, val s: PalcoSongUi)

/** V7.5 — todas as ações do Palco (as mesmas lambdas que o StageReaperApp já passava). */
internal class PalcoActions(val ma: MetronomeActions, val va: PalcoVsActions)

/**
 * V7.5 — Cockpit em pilha (Modos A e C): anel de BPM entre os passos (−1 ÷2 | +1 ×2), barra do VS, os 3 disparos,
 * Vol. Click / Vol. VS e a gaveta Ajustes. Cada bloco é uma função pequena (DEX ≤ 120 registradores).
 */
@Composable
internal fun PalcoCockpitStack(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean) {
    CockpitPanel(compact) {
        RingWithSteps(ui, act, taps, compact)
        CockpitProgress(ui.v, act.va)
        ActionTrio(ui, act, taps)
        CockpitFaders(ui.m, act.ma, ui.v, act.va)
        AjustesDrawer(ui, act)
    }
}

/** Anel de BPM com −1 / ÷2 à esquerda e +1 / ×2 à direita. */
@Composable
private fun RingWithSteps(ui: PalcoUiState, act: PalcoActions, taps: TapHolder, compact: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StepColumn(ui.m, act.ma, taps, "-1", "÷2")
        PalcoRing(ui, act, compact, Modifier.weight(1f).widthIn(max = PalcoLayout.RING_MAX_DP.dp))
        StepColumn(ui.m, act.ma, taps, "+1", "×2")
    }
}

@Composable
private fun StepColumn(m: MetronomeUi, ma: MetronomeActions, taps: TapHolder, a: String, b: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BpmStep(a, Modifier.width(56.dp)) { applyStep(a, m, ma, taps) }
        BpmStep(b, Modifier.width(56.dp)) { applyStep(b, m, ma, taps) }
    }
}

/** Grade 2×2 de passos (Modo B): ÷2 ×2 / −1 +1. */
@Composable
internal fun StepGrid(m: MetronomeUi, ma: MetronomeActions, taps: TapHolder) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BpmStep("÷2", Modifier.weight(1f)) { applyStep("÷2", m, ma, taps) }
            BpmStep("×2", Modifier.weight(1f)) { applyStep("×2", m, ma, taps) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BpmStep("-1", Modifier.weight(1f)) { applyStep("-1", m, ma, taps) }
            BpmStep("+1", Modifier.weight(1f)) { applyStep("+1", m, ma, taps) }
        }
    }
}

/** BPM depois de um passo (limites 30–300). */
internal fun bpmAfterStep(label: String, bpm: Float): Float = when (label) {
    "÷2" -> (bpm * 0.5f).coerceAtLeast(30f)
    "×2" -> (bpm * 2f).coerceAtMost(300f)
    "-1" -> (bpm - 1f).coerceAtLeast(30f)
    else -> (bpm + 1f).coerceAtMost(300f)
}

private fun applyStep(label: String, m: MetronomeUi, ma: MetronomeActions, taps: TapHolder) {
    taps.taps = emptyList()
    ma.onChangeBpm(bpmAfterStep(label, m.bpm))
}

/** Anel com compasso atual e pré-virada pelo mapa do VS; toque abre o BPM exato. */
@Composable
internal fun PalcoRing(ui: PalcoUiState, act: PalcoActions, compact: Boolean, modifier: Modifier) {
    var typing by remember { mutableStateOf(false) }
    val grid = remember(ui.v.review?.effective?.rawJson) { ui.v.review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    val pre = ui.v.playing && PulseRingModel.preTurn(grid, ui.v.posSec.toDouble())
    BpmPulseRing(ui.m, barProgress(grid, ui.v.posSec), pre, compact, modifier) { typing = true }
    if (typing) {
        BpmEntryDialog(initial = ui.m.bpm.toDouble(), title = "BPM do metrônomo", onDismiss = { typing = false }) { bpm ->
            typing = false
            act.ma.onChangeBpm(bpm.toFloat())
        }
    }
}

/** TAP · CLICK · TOCAR VS em linha (Modos A e C). */
@Composable
private fun ActionTrio(ui: PalcoUiState, act: PalcoActions, taps: TapHolder) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TapButton(act.ma, taps, Modifier.weight(0.8f))
        ClickButton(ui.m, act.ma, Modifier.weight(1f))
        VsButton(ui, act.va, Modifier.weight(1.25f))
    }
}

/**
 * Passo de BPM: ≥ 48 dp, uma linha sem quebra e padding enxuto (2 dp) — em paisagem o "÷2"/"×2" não perde o dígito
 * (o TactileButton tem 10 dp de padding de cada lado).
 */
@Composable
internal fun BpmStep(label: String, modifier: Modifier, onClick: () -> Unit) {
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

/** Painel do Cockpit: como o do Mixer, mas com espaçamento vertical enxuto no modo compacto. */
@Composable
internal fun CockpitPanel(compact: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(stageShape(16.dp)).background(CardDark).border(1.dp, BorderSubtle, stageShape(16.dp))
            .padding(if (compact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(PalcoLayout.cockpitSpacingDp(compact).dp),
        content = content
    )
}

/** Chip "Ajustes ▾" + gaveta (Sub, Acento 1, Virada Composta, Count-In, Link Click, andamento). */
@Composable
internal fun AjustesDrawer(ui: PalcoUiState, act: PalcoActions) {
    var drawer by rememberSaveable { mutableStateOf(false) }
    DrawerChip(ui.m, ui.v, drawer) { drawer = !drawer }
    StageSubmenuReveal(visible = drawer, topSpacing = 0.dp) { PalcoCalibrationSheet(ui.m, act.ma, ui.v, act.va) }
}

@Composable
internal fun CockpitProgress(v: PalcoVsUi, va: PalcoVsActions) {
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
internal fun TapButton(ma: MetronomeActions, taps: TapHolder, modifier: Modifier) {
    TactileButton("TAP", onClick = {
        ma.onManualLock()
        val step = TapTempo.tap(taps.taps, System.currentTimeMillis())
        taps.taps = step.taps
        step.bpm?.let(ma.onChangeBpm)
    }, modifier = modifier, height = StageUi.MAIN_ACTION_MIN_DP.dp, fontSize = 15)
}

@Composable
internal fun ClickButton(m: MetronomeUi, ma: MetronomeActions, modifier: Modifier) {
    val toggle = rememberDebouncedAction(350L, ma.onToggleMetronome)
    LiveFireButton(if (m.playing) "PARAR" else "CLICK", if (m.playing) AccentRed else AccentGreen, m.playing && m.currentBeat == 1,
        true, modifier, toggle)
}

@Composable
internal fun VsButton(ui: PalcoUiState, va: PalcoVsActions, modifier: Modifier) {
    val toggle = rememberDebouncedAction(350L, va.onTogglePlay)
    val v = ui.v
    LiveFireButton(if (v.playing) "PAUSAR VS" else "TOCAR VS", if (v.playing) AccentRed else AccentCyan,
        v.playing && ui.m.currentBeat == 1, v.hasAudio, modifier, toggle)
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
            .border(if (pulse) 2.dp else 1.dp, if (pulse) TextPrimary else color.copy(alpha = 0.7f), stageShape(12.dp))
            .stagePress(enabled = enabled, haptic = false) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
    ) {
        Text(label, color = if (enabled) BgDark else TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
internal fun CockpitFaders(m: MetronomeUi, ma: MetronomeActions, v: PalcoVsUi, va: PalcoVsActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThinFader("Vol. Click", m.clickVolume, ma.onChangeClickVolume, Modifier.weight(1f))
        ThinFader("Vol. VS", v.volume, va.onVolume, Modifier.weight(1f))
    }
}

@Composable
internal fun ThinFader(label: String, value: Float, onChange: (Float) -> Unit, modifier: Modifier) {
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

// =====================================================================================================================
// V7.5 (teste no S25) — Cockpit deitado em 2 zonas e mini-barra de transporte das outras sub-abas
// =====================================================================================================================

/**
 * Cockpit deitado: zona esquerda (~44%) com o anel e −1 / ÷2 | +1 / ×2; zona direita (~56%) com música + progresso,
 * TAP · CLICK · TOCAR VS, Vol. Click e Vol. VS e Ajustes (a rolagem é só proteção).
 */
@Composable
internal fun CockpitTwoZones(ui: PalcoUiState, act: PalcoActions, taps: TapHolder) {
    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CockpitPanel(compact = true, Modifier.weight(PalcoLayout.COCKPIT_LEFT_WEIGHT).fillMaxHeight()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { RingWithSteps(ui, act, taps, true) }
        }
        Column(Modifier.weight(1f - PalcoLayout.COCKPIT_LEFT_WEIGHT).fillMaxHeight().verticalScroll(rememberScrollState())) {
            CockpitPanel(compact = true) {
                CockpitProgress(ui.v, act.va)
                ActionTrio(ui, act, taps)
                CockpitFaders(ui.m, act.ma, ui.v, act.va)
                AjustesDrawer(ui, act)
            }
        }
    }
}

/** Texto da mini-barra: "170 BPM • c. 49/155" (mapa do VS) ou "• c. 12" (só o Click). */
internal fun miniTransportLabel(bpm: Float, bars: Pair<Int, Int>?, clickBar: Int?): String {
    val b = String.format(Locale.US, if (bpmIsWhole(bpm)) "%.0f BPM" else "%.1f BPM", bpm)
    return when {
        bars != null -> "$b • c. ${bars.first}/${bars.second}"
        clickBar != null && clickBar > 0 -> "$b • c. $clickBar"
        else -> b
    }
}

/**
 * Mini-barra fixa (~46 dp) no rodapé de Letra, Loops, Mapa e VS: BPM e compasso + CLICK (verde / PARAR vermelho) e
 * VS (ciano / PAUSAR vermelho) — o músico nunca perde o metrônomo nem a base.
 */
@Composable
internal fun PalcoMiniTransportBar(ui: PalcoUiState, act: PalcoActions) {
    val grid = remember(ui.v.review?.effective?.rawJson) { ui.v.review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    val clickBar = if (ui.m.playing && !ui.v.playing) NativeAudioBridge.getCurrentBarNumber() else null
    val toggleClick = rememberDebouncedAction(350L, act.ma.onToggleMetronome)
    val toggleVs = rememberDebouncedAction(350L, act.va.onTogglePlay)
    Row(
        Modifier.fillMaxWidth().height(PalcoLayout.MINI_TRANSPORT_DP.dp).background(CardDark).border(1.dp, BorderSubtle)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(miniTransportLabel(ui.m.bpm, barProgress(grid, ui.v.posSec), clickBar), color = TextPrimary, fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, style = TabularNums, modifier = Modifier.weight(1f))
        MiniFire(if (ui.m.playing) "PARAR" else "CLICK", if (ui.m.playing) AccentRed else AccentGreen, true, toggleClick)
        MiniFire(if (ui.v.playing) "PAUSAR" else "VS", if (ui.v.playing) AccentRed else AccentCyan, ui.v.hasAudio, toggleVs)
    }
}

@Composable
private fun MiniFire(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.widthIn(min = 84.dp).height(38.dp).clip(stageShape(10.dp)).background(if (enabled) color else BgDark)
            .stagePress(enabled = enabled, haptic = false) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }
            .padding(horizontal = 10.dp)
    ) {
        Text(label, color = if (enabled) BgDark else TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1,
            softWrap = false)
    }
}
