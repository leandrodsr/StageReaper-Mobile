package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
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
import java.util.Locale

/**
 * v7.5 — MAPA DO VS no padrão visual do Mixer, com controle manual soberano: BPM digitado, Andamento Fixo × Mapa
 * Variável, compasso (Auto / 4/4 / 3/4 / 6/8 / 12/8), candidatos com a MESMA confiança do topo e a régua do Tempo 1
 * com subdivisões binárias e ternárias. Avisos viram notas curtas (nada de banners amarelos empilhados).
 */
@Composable
internal fun StageVsMapPanel(
    review: BeatMapReviewUiState?,
    vsPosSec: Float,
    vsDurSec: Float,
    onMapEdit: (StageMapEdit) -> Unit,
    onSaveDownbeat: (Long) -> Unit,
    onResetToAuto: () -> Unit,
    ringBpm: Float? = null
) {
    val busy by StageGridUnifier.busy
    val map = review?.effective
    // v7.6.1: o painel abre SEMPRE limpo (resumo + Ajustar grade), também depois de "Revisado manualmente"
    var adjusting by remember(review?.filePath) { mutableStateOf(false) }
    MixerPanel {
        MixerHeader(
            "MAPA DO VS",
            when {
                busy -> "Analisando grade…"
                review == null || map == null -> "Analisando…"
                review.isManualActive -> "Revisado manualmente"
                review.unified -> "Detecção automática • grade unificada"
                else -> "Detecção automática • motor"
            },
            if (review?.isManualActive == true) AccentGreen else AccentCyan
        )
        if (review == null || map == null) {
            if (busy) MapScanProgress()
            Text("O VS e o Click já podem ser usados; a revisão aparece aqui quando a análise terminar.", color = TextSecondary, fontSize = 11.sp)
        } else if (!adjusting) {
            MapCleanSummary(review, map, vsPosSec, vsDurSec, ringBpm) { adjusting = true }
            StageTempoResolve.notice.value?.let { MapNote(it, TextSecondary) }
        } else {
            // v7.6.1: ajuste fino pelo caminho do Tempo 1 (desliza a grade inteira, BPM mantido)
            MapFullPanel(review, map, onMapEdit, onResetToAuto, { ms ->
                onSaveDownbeat(map.downbeatSample + Math.round(ms * BeatMapPayload.SAMPLE_RATE_48K / 1000.0))
            }) { adjusting = false }
        }
        // V7.5: LOOP 1/2/4/8 e Hot Cues moraram aqui até a v7.6.8; agora ficam só na sub-aba Loops & Cues
    }
}

/** Tela principal limpa: "170 BPM • 4/4 • Sincronizado" e o botão Ajustar grade (alertas e candidatos recolhidos). */
@Composable
private fun MapCleanSummary(
    review: BeatMapReviewUiState, map: BeatMapPayload, vsPosSec: Float, vsDurSec: Float, ringBpm: Float?, onAdjust: () -> Unit
) {
    val synced = review.isManualActive || (!review.lowConfidence && review.safetyWarning == null)
    val steady = review.unified && map.lockMode == NativeAudioBridge.MAP_MODE_LOCKED_GRID
    // V7.5: balão fechado + faixa das fórmulas (4/4 → 12/8 c. 121–138 → 4/4) saindo das seções do mapa
    MapBalloon {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(String.format(Locale.US, "%s • %s • %s",
                    MeterStrip.tempoLine(if (steady) String.format(Locale.US, "%.3f", StageMapEdits.pulseBpm(map))
                    else StageMapEditText.trimBpm(StageMapEditText.roundBpm2(StageMapEdits.pulseBpm(map))), ringBpm),
                    review.meterLabel, if (review.isManualActive) "Revisado" else if (synced) "Sincronizado" else "Confira a grade"),
                    color = if (synced) AccentGreen else AccentAmber, fontWeight = FontWeight.Bold, fontSize = 14.sp, style = TabularNums)
                Text("${formatSecWithMs(vsPosSec)} / ${formatSecWithMs(vsDurSec)} • Tempo 1 em ${formatSecWithMs(map.downbeatSec)}",
                    color = TextSecondary, fontSize = 10.sp, style = TabularNums)
            }
            TactileButton("Ajustar grade", onClick = onAdjust, accent = AccentCyan, fontSize = 12)
        }
        MeterStripBar(map.rawJson, vsPosSec)
    }
}

/** Ajustar grade: editor com a onda, controles e — recolhidos — os detalhes técnicos e os candidatos de BPM. */
@Composable
private fun MapFullPanel(
    review: BeatMapReviewUiState, map: BeatMapPayload, onMapEdit: (StageMapEdit) -> Unit,
    onResetToAuto: () -> Unit, onNudgeMs: (Double) -> Unit, onClose: () -> Unit
) {
    val busy by StageGridUnifier.busy
    val note by StageGridUnifier.note
    var details by remember(review.filePath) { mutableStateOf(false) }
    TactileButton("▲ Recolher (tela limpa)", onClick = onClose, accent = AccentCyan, fontSize = 11)
    if (review.filePath.isNotBlank()) MapRecalcRow(review, busy, onResetToAuto)
    if (busy) MapScanProgress()
    StageBeatgridEditor(review, map, onMapEdit, onNudgeMs)
    MapManualControls(review, map, onMapEdit)
    TactileButton(if (details) "▾ Detalhes técnicos (aderência, confiança, candidatos)" else "▸ Detalhes técnicos (aderência, confiança, candidatos)",
        onClick = { details = !details }, active = details, accent = AccentCyan, fontSize = 11)
    if (details) {
        if (!busy && note.isNotBlank()) MapNote(note, TextSecondary)
        MapSummary(review, map)
        MapCandidates(review, onMapEdit)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (review.isManualActive) "Revisão salva só para este áudio; a detecção automática continua guardada."
            else "Qualquer ajuste aqui vira revisão manual deste áudio (o Auto-Sync é desligado).",
            color = TextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f)
        )
        if (review.isManualActive) TactileButton("Voltar ao automático", onClick = onResetToAuto, accent = AccentRed, fontSize = 11)
    }
}

@Composable
private fun MapRecalcRow(review: BeatMapReviewUiState, busy: Boolean, onResetToAuto: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (review.corruptedAuto) "Mapa salvo inválido — recalcule." else "Grade errada? Refaça do zero.",
            color = if (review.corruptedAuto) AccentAmber else TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
        TactileButton("⟳ Recalcular grade", onClick = {
            StageGridUnifier.invalidate(review.filePath)
            onResetToAuto()
        }, active = review.corruptedAuto, accent = AccentAmber, fontSize = 12, enabled = !busy)
    }
    if (review.filePath in StageGridUnifier.askHeal.value) {
        MapNote("Sua revisão manual foi feita sobre um mapa com BPM errado. Toque em Recalcular grade para trocar pela " +
            "grade unificada (a revisão é descartada).", AccentAmber)
    }
}

@Composable
private fun MapNote(text: String, color: Color) {
    Text(text, color = color, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().clip(stageShape(10.dp))
        .background(color.copy(alpha = 0.08f)).border(1.dp, color.copy(alpha = 0.35f), stageShape(10.dp))
        .padding(horizontal = 10.dp, vertical = 6.dp))
}

@Composable
private fun MapSummary(review: BeatMapReviewUiState, map: BeatMapPayload) {
    val pulse = StageMapEdits.pulseBpm(map)
    MixerInset {
        Text(
            String.format(Locale.US, "%s BPM • %s • Tempo 1 em %s", StageMapEditText.trimBpm(StageMapEditText.roundBpm2(pulse)),
                review.meterLabel, formatSecWithMs(map.downbeatSec)),
            color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, style = TabularNums
        )
        Text(review.trust.line, color = TextSecondary, fontSize = 11.sp, style = TabularNums)
        Text(review.trust.explanation, color = TextSecondary.copy(alpha = 0.8f), fontSize = 10.sp)
    }
    if (review.manualDiscarded) MapNote("A revisão manual salva era de outro áudio e foi ignorada (o Click não desalinha).", AccentAmber)
    if (review.lowConfidence && !review.isManualActive) {
        MapNote("Confira o BPM e o Tempo 1 (confiança ${review.trust.confidencePct.toInt()}%). O uso ao vivo não fica travado.", AccentAmber)
    }
    review.safetyWarning?.let { MapNote(it, AccentAmber) }
    review.meterInfo?.let { MapNote(it, AccentGreen) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapManualControls(review: BeatMapReviewUiState, map: BeatMapPayload, onMapEdit: (StageMapEdit) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    MixerInset {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("CONTROLE MANUAL", color = AccentAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TactileButton(String.format(Locale.US, "BPM %s ✎", StageMapEditText.trimBpm(StageMapEditText.roundBpm2(StageMapEdits.pulseBpm(map)))),
                onClick = { typing = true }, accent = AccentAmber, fontSize = 12)
        }
        TactileSegmented(
            listOf("Andamento Fixo", "Mapa Variável"),
            selected = if (map.lockMode == NativeAudioBridge.MAP_MODE_VARIABLE_MAP) 1 else 0,
            accent = AccentCyan
        ) { onMapEdit(if (it == 0) StageMapEdit.Fixed else StageMapEdit.Variable) }
        val meters = listOf(null to 4, 4 to 4, 3 to 4, 6 to 8, 12 to 8)
        TactileSegmented(
            listOf("Auto", "4/4", "3/4", "6/8", "12/8"),
            selected = review.meterChoice,
            accent = AccentGreen
        ) { i -> onMapEdit(StageMapEdit.Meter(meters[i].first, meters[i].second)) }
        Text("Fixo: grade reta no BPM a partir do Tempo 1. Variável: o Click segue as batidas reais. Compasso troca só a " +
            "acentuação (o andamento não muda).", color = TextSecondary, fontSize = 10.sp)
    }
    if (typing) {
        BpmEntryDialog(initial = StageMapEdits.pulseBpm(map), title = "BPM exato desta faixa", onDismiss = { typing = false }) { v ->
            typing = false
            onMapEdit(StageMapEdit.TypedBpm(v))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapCandidates(review: BeatMapReviewUiState, onMapEdit: (StageMapEdit) -> Unit) {
    if (review.candidates.isEmpty()) return
    Text("Candidatos de BPM (toque para usar)", color = TextSecondary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        review.candidates.forEach { c ->
            val usable = BeatMapReviewEditor.isCandidateUsable(c)
            TactileButton(
                String.format(Locale.US, "%s%.1f %s · %.0f%%", if (c.selected) "✓ " else "", c.bpm, c.ratioLabel, c.confidencePct),
                onClick = { if (!c.selected) onMapEdit(StageMapEdit.Candidate(c)) },
                active = c.selected, accent = if (c.selected) AccentGreen else AccentCyan, enabled = usable, fontSize = 12
            )
        }
    }
}

/**
 * V7.7.1 — "Escaneando mapa… XX%" + etapa (Passagem 1/3, 2/3, 3/3) + barra arredondada de 6 dp (trilha #263740, degradê
 * #0C7F99 → #00E5FF), ligada às etapas reais do analisador ([MapScan]). Atualiza 4×/s só enquanto escaneia.
 */
@Composable
internal fun MapScanProgress() {
    val stage = StageGridUnifier.scan.value ?: return
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(stage) {
        while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(250) }
    }
    val pct = MapScan.percent(stage.index, (now - stage.startedAt) / 1000f, stage.expectedSec)
    androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Escaneando mapa… $pct%", color = CockpitTone.Cyan, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                style = TabularNums)
            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            Text(MapScan.label(stage.index), color = TextSecondary, fontSize = 11.sp, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
            drawRoundRect(CockpitTone.Future, cornerRadius = r)
            val w = size.width * pct / 100f
            drawRoundRect(
                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(CockpitTone.CyanDeep, CockpitTone.Cyan), endX = w.coerceAtLeast(1f)),
                size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = r
            )
        }
    }
}
