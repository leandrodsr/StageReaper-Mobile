package com.stagereaper.console

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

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
    onSeekVs: (Float) -> Unit
) {
    val busy by StageGridUnifier.busy
    val note by StageGridUnifier.note
    val map = review?.effective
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
        // v7.5.1: recalcular sempre à mão, no topo (análise nativa nova + grade unificada; revisão manual descartada)
        if (review != null && review.filePath.isNotBlank()) {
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
        if (busy) MapNote("Grade unificada (Beat This! + ADTOF, a mesma do Estúdio): analisando esta faixa uma única vez…", AccentCyan)
        else if (note.isNotBlank() && review?.unified != true) MapNote(note, TextSecondary)
        if (review == null || map == null) {
            Text("O VS e o Click já podem ser usados; a revisão aparece aqui quando a análise terminar.", color = TextSecondary, fontSize = 11.sp)
        } else {
            MapSummary(review, map)
            MapManualControls(review, map, onMapEdit)
            MapCandidates(review, onMapEdit)
            DownbeatEditor(review.trackId, map, vsPosSec, vsDurSec, onSaveDownbeat, onSeekVs)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (review.isManualActive) "Revisão salva só para este áudio; a detecção automática continua guardada."
                    else "Qualquer ajuste aqui vira revisão manual deste áudio (o Auto-Sync é desligado).",
                    color = TextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f)
                )
                if (review.isManualActive) TactileButton("Voltar ao automático", onClick = onResetToAuto, accent = AccentRed, fontSize = 11)
            }
        }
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
            String.format(Locale.US, "%s BPM • %s • Tempo 1 em %s", StageMapEditText.trimBpm(Math.round(pulse * 100.0) / 100.0),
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
            TactileButton(String.format(Locale.US, "BPM %s ✎", StageMapEditText.trimBpm(Math.round(StageMapEdits.pulseBpm(map) * 100.0) / 100.0)),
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

/** Batidas do mapa para a régua: segundos, posição no compasso e subdivisões (3 = pulso composto). */
private class RulerBeats(val secs: FloatArray, val inBar: IntArray, val subs: IntArray)

private fun rulerBeats(map: BeatMapPayload): RulerBeats? {
    val f = BeatMapJson.frames(map.rawJson) ?: return null
    if (f.size < 4) return null
    val inBar = BeatMapJson.ints(map.rawJson, "beatInBars", f.size) ?: IntArray(f.size)
    val subs = BeatMapJson.ints(map.rawJson, "localSubdivisions", f.size) ?: IntArray(f.size) { 1 }
    return RulerBeats(FloatArray(f.size) { (f[it] / 48000.0).toFloat() }, inBar, subs)
}

/**
 * Régua do Tempo 1 (~4 compassos): toque/arraste move o rascunho; ◀/▶ 1 tempo; ajuste fino por fader ±100 ms.
 * Nada vai ao motor antes de "Salvar Tempo 1". Dividida em partes menores (DEX ≤ 120 registradores).
 */
@Composable
private fun DownbeatEditor(
    trackId: String,
    map: BeatMapPayload,
    vsPosSec: Float,
    vsDurSec: Float,
    onSaveDownbeat: (Long) -> Unit,
    onSeekVs: (Float) -> Unit
) {
    val sr = BeatMapPayload.SAMPLE_RATE_48K.toFloat()
    val durationSec = maxOf(vsDurSec, if (map.trackFrames > 0L) map.trackFrames / sr else 0f, map.downbeatSec + 1f)
    val beatSec = if (map.bpm > 0f) {
        (BeatMapReviewEditor.periodFrames(map.bpm, map.timeSigNumerator, map.timeSigDenominator, map.compoundSixEightFeel) / sr).toFloat()
    } else 0.5f
    val barSec = beatSec * BeatMapReviewEditor.beatsPerBar(map.timeSigNumerator, map.timeSigDenominator, map.compoundSixEightFeel)
    val beats = remember(map.rawJson) { rulerBeats(map)?.takeIf { map.isTrusted } }
    val savedSec = map.downbeatSec
    var draft by remember(trackId, map.downbeatSample, map.bpm) { mutableFloatStateOf(savedSec) }
    var center by remember(trackId, map.downbeatSample, map.bpm) { mutableFloatStateOf(savedSec) }
    val span = (barSec * 4f).coerceIn(2f, 20f).coerceAtMost(maxOf(2f, durationSec))
    val start = (center - span / 2f).coerceIn(0f, maxOf(0f, durationSec - span))
    LaunchedEffect(draft) { if (draft < start || draft > start + span) center = draft }
    val setDraft: (Float) -> Unit = { s -> draft = s.coerceIn(0f, maxOf(0f, durationSec - 0.001f)) }

    Text("Tempo 1 (downbeat) — não altera o BPM", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    DownbeatRuler(trackId, map, beats, beatSec, draft, savedSec, vsPosSec, start, span, durationSec, setDraft)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatSecWithMs(start), color = TextSecondary, fontSize = 10.sp, style = TabularNums)
        Text("Tempo 1: ${formatSecWithMs(draft)}" + if (abs(draft - savedSec) > 0.0005f) " (não salvo)" else "",
            color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp, style = TabularNums)
        Text(formatSecWithMs(start + span), color = TextSecondary, fontSize = 10.sp, style = TabularNums)
    }
    DownbeatControls(draft, savedSec, beatSec, barSec, vsPosSec, setDraft, { center = it }, onSaveDownbeat, onSeekVs)
}

@Composable
private fun DownbeatRuler(
    trackId: String, map: BeatMapPayload, beats: RulerBeats?, beatSec: Float, draft: Float, savedSec: Float, vsPosSec: Float,
    start: Float, span: Float, durationSec: Float, setDraft: (Float) -> Unit
) {
    val latestStart by rememberUpdatedState(start)
    val latestSpan by rememberUpdatedState(span)
    val bpb = BeatMapReviewEditor.beatsPerBar(map.timeSigNumerator, map.timeSigDenominator, map.compoundSixEightFeel)
    val mapTernary = map.timeSigDenominator == 8 && map.compoundSixEightFeel == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED
    Canvas(
        Modifier.fillMaxWidth().height(68.dp).clip(stageShape(14.dp)).background(BgDark)
            .border(1.dp, BorderSubtle, stageShape(14.dp))
            .pointerInput(trackId, map.downbeatSample, map.bpm, durationSec) {
                detectTapGestures { o -> if (size.width > 0) setDraft(latestStart + o.x / size.width * latestSpan) }
            }
            .pointerInput(trackId, map.downbeatSample, map.bpm, durationSec) {
                detectHorizontalDragGestures { c, _ ->
                    c.consume()
                    if (size.width > 0) setDraft(latestStart + c.position.x.coerceIn(0f, size.width.toFloat()) / size.width * latestSpan)
                }
            }
    ) {
        val w = size.width
        val h = size.height
        fun x(t: Float) = (t - start) / span * w
        fun tick(t: Float, bar: Boolean, strong: Boolean, sub: Boolean) {
            if (t < start || t > start + span || t < 0f || t > durationSec) return
            val color = when {
                bar -> AccentCyan
                sub -> TextSecondary.copy(alpha = 0.22f)
                strong -> AccentCyan.copy(alpha = 0.45f)
                else -> TextSecondary.copy(alpha = 0.45f)
            }
            val top = when { bar -> 0.12f; sub -> 0.62f; strong -> 0.35f; else -> 0.45f }
            drawLine(color, Offset(x(t), h * top), Offset(x(t), h * 0.88f), strokeWidth = if (bar) 3.5f else if (sub) 1f else 1.8f)
        }
        val shift = draft - savedSec
        if (beats != null) {
            for (i in beats.secs.indices) {
                val t = beats.secs[i] + shift
                tick(t, beats.inBar[i] == 1, false, false)
                // subdivisões: 3 no pulso composto (12/8, 6/8), 2 no simples (colcheias)
                val subs = if (beats.subs[i] == 3) 3 else 2
                val next = if (i + 1 < beats.secs.size) beats.secs[i + 1] + shift else t + beatSec
                for (k in 1 until subs) tick(t + (next - t) * k / subs, bar = false, strong = false, sub = true)
            }
        } else if (beatSec > 0f) {
            val k0 = kotlin.math.ceil(((start - draft) / beatSec).toDouble()).toInt()
            val k1 = kotlin.math.floor(((start + span - draft) / beatSec).toDouble()).toInt()
            for (k in k0..k1) {
                val t = draft + k * beatSec
                tick(t, Math.floorMod(k, bpb) == 0, mapTernary, false)
                val subs = if (mapTernary) 3 else 2
                for (s in 1 until subs) tick(t + beatSec * s / subs, bar = false, strong = false, sub = true)
            }
        }
        if (abs(savedSec - draft) > 0.0005f) drawLine(TextPrimary.copy(alpha = 0.55f), Offset(x(savedSec), 0f), Offset(x(savedSec), h), 2f)
        drawLine(AccentAmber, Offset(x(draft), 0f), Offset(x(draft), h), strokeWidth = 5f)
        if (vsPosSec in start..(start + span)) drawLine(AccentRed, Offset(x(vsPosSec), 0f), Offset(x(vsPosSec), h), 2f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownbeatControls(
    draft: Float, savedSec: Float, beatSec: Float, barSec: Float, vsPosSec: Float, setDraft: (Float) -> Unit,
    recenter: (Float) -> Unit, onSaveDownbeat: (Long) -> Unit, onSeekVs: (Float) -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton("◀ 1 tempo", onClick = { setDraft(draft - beatSec) }, modifier = Modifier.weight(1f), accent = AccentAmber)
        TactileButton("1 tempo ▶", onClick = { setDraft(draft + beatSec) }, modifier = Modifier.weight(1f), accent = AccentAmber)
    }
    val fineMs = ((draft - savedSec) * 1000f).coerceIn(-100f, 100f)
    MixerValueRow("Ajuste fino", String.format(Locale.US, "%+.0f ms", fineMs)) { m ->
        MixerRangeSlider(fineMs, -100f, 100f, onChange = { setDraft(savedSec + it / 1000f) },
            onCommit = { setDraft(savedSec + Math.round(it) / 1000f) }, modifier = m)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton("Marcar no playhead (${formatSecWithMs(vsPosSec)})", onClick = { setDraft(vsPosSec); recenter(vsPosSec) }, fontSize = 11)
        TactileButton("Ouvir do Tempo 1", onClick = { onSeekVs((savedSec - barSec).coerceAtLeast(0f)) }, fontSize = 11)
        if (abs(draft - savedSec) > 0.0005f) {
            TactileButton("Descartar", onClick = { setDraft(savedSec); recenter(savedSec) }, accent = AccentRed, fontSize = 11)
            TactileButton("Salvar Tempo 1", onClick = { onSaveDownbeat(Math.round(draft.toDouble() * BeatMapPayload.SAMPLE_RATE_48K)) },
                active = true, accent = AccentAmber, fontSize = 12)
        }
    }
}
