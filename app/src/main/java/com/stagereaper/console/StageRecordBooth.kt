package com.stagereaper.console

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// ============================================================================
// v7.8c-ui: CABINE DA ABA GRAVAR — visor (estado, música, relógio, medidor e onda), FONTES, REC e formato, na mesma ordem em pé
// e deitado. Vermelho é só gravando; ciano é VS e seleção; verde é Click. Deitado ela é fixa: nada rola ([RecBooth.cabinDp]).
// ============================================================================

/** O que entra no arquivo; [vsLoaded] = há áudio de palco carregado. */
internal class RecSources(val input: Boolean, val vs: Boolean, val click: Boolean, val vsLoaded: Boolean)

@Composable
internal fun RecordingBoothCard(
    inputLabel: String,
    inputEnabled: Boolean,
    isInStreamActive: Boolean,
    inputLevelDb: Float,
    isRecording: Boolean,
    recElapsedSec: Int,
    sources: RecSources,
    recStereo: Boolean,
    stage: StageVsIdentity.Stage,
    format: RecFormatState,
    onToggleIncludeInput: () -> Unit,
    onToggleIncludeVs: () -> Unit,
    onToggleIncludeClick: () -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onToggleRecord: () -> Unit
) {
    val compact = StageLayout.recordCompact(LocalStageWindow.current)
    val live = inputEnabled && isInStreamActive
    val src = RecMeterSpec.source(sources, live)
    val meter = rememberRecMeter(src, live, inputLevelDb, stage.audioPath.takeIf { sources.vs })
    val free = rememberFreeBytes(isRecording, recElapsedSec)
    Surface(shape = stageShape(16.dp), color = RecPalette.card, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, RecPalette.line)) {
        Column(Modifier.fillMaxWidth().padding(RecBooth.padDp(compact).dp), verticalArrangement = Arrangement.spacedBy(RecBooth.gapDp(compact).dp)) {
            val status = RecStatus(isRecording, RecBooth.shownSec(isRecording, recElapsedSec), free, stage.songTitle,
                if (compact) RecBooth.sourceWarningShort(sources.input, sources.vs, sources.click, sources.vsLoaded) else null)
            val hint = RecBooth.recHint(isRecording, sources.input, inputEnabled).ifEmpty { RecMeterSpec.title(src) }
            RecVisor(status, meter, hint, RecMeterSpec.badge(src, sources, inputLabel, recStereo), compact)
            val keys: @Composable () -> Unit = { RecSourcesRow(sources, isRecording, compact, onToggleIncludeInput, onToggleIncludeVs, onToggleIncludeClick) }
            if (compact) Crossfade(format.open && format.mixed, label = "fontes_fx") { fx -> if (fx) RecFxRow(format, isRecording) else keys() }
            else keys()
            RecTransport(isRecording, compact, free, meter, onToggleRecord)
            RecFormatRow(format, isRecording, recStereo, compact, onToggleStereo)
            if (!compact) AnimatedVisibility(format.open && format.mixed, enter = expandVertically(tween(200)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(120))) { RecFxDrawer(format, isRecording) }
        }
    }
}

/** O espaço muda devagar: relê ao começar/parar e a cada 15 s de gravação. */
@Composable
private fun rememberFreeBytes(isRecording: Boolean, elapsedSec: Int): Long {
    val context = LocalContext.current
    return remember(isRecording, elapsedSec / 15) { (context.getExternalFilesDir(null) ?: context.filesDir).usableSpace }
}

internal class RecStatus(val recording: Boolean, val sec: Int, val freeBytes: Long, val song: String?, val warning: String?)

/** Visor embutido: estado e música, relógio grande, LEDs com pico retido e a onda recente. Altura fixa: nada se mexe. */
@Composable
private fun RecVisor(st: RecStatus, meter: RecMeter, label: String, badge: String, compact: Boolean) {
    val panel = Modifier.fillMaxWidth().height(RecBooth.visorDp(compact).dp).clip(stageShape(12.dp)).background(RecPalette.bg)
        .padding(horizontal = 12.dp, vertical = RecBooth.visorPadDp(compact).dp)
    val color by animateColorAsState(if (st.recording) RecPalette.REC else RecPalette.ICE, tween(300), label = "relogio_gravar")
    val meters: @Composable () -> Unit = {
        RecMeterLabels(label, meter)
        LedVuBar(meter, if (compact) 8 else 10)
        RecWaveStrip(meter, if (st.recording) RecPalette.REC else RecPalette.cyan, RecBooth.waveDp(compact))
        RecScale(badge, compact)
    }
    Column(panel, verticalArrangement = Arrangement.SpaceBetween) {
        RecStatusLines(st, compact)
        if (compact) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RecClock(st.sec, color, RecBooth.clockSp(true))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { meters() }
        } else {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { RecClock(st.sec, color, RecBooth.clockSp(false)) }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { meters() }
        }
    }
}

/** Em pé: estado e espaço numa linha, música inteira na outra. Deitado: "Pronto · música" (o espaço fica ao lado do REC). */
@Composable
private fun RecStatusLines(st: RecStatus, compact: Boolean) {
    val low = RecBooth.lowSpace(st.freeBytes) || st.warning != null
    val color = if (st.recording) RecPalette.REC else if (low) RecPalette.amber else RecPalette.ICE
    val dot = if (st.recording) RecPalette.REC.copy(alpha = if (st.sec % 2 == 0) 1f else 0.45f) else if (low) RecPalette.amber else RecPalette.green
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Text(if (compact) st.warning ?: RecBooth.header(st.recording, null, st.song) else RecBooth.header(st.recording, st.freeBytes, null),
                color = color, fontSize = 12.sp, lineHeight = RecBooth.HEAD_LINE_SP.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!compact) Text(st.song?.trim()?.ifEmpty { null } ?: "Nenhuma música no Palco", color = TextSecondary, fontSize = 13.sp,
            lineHeight = RecBooth.SONG_LINE_SP.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Dígitos de largura fixa com o "fantasma" do visor; sem brilho atrás. */
@Composable
private fun RecClock(sec: Int, color: Color, sizeSp: Int) {
    Box(contentAlignment = Alignment.Center) {
        for (ghost in listOf(true, false)) Text(if (ghost) "88:88:88" else String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, sec % 3600 / 60, sec % 60),
            color = if (ghost) color.copy(alpha = 0.06f) else color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            fontSize = sizeSp.sp, lineHeight = RecBooth.clockLineSp(sizeSp).sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun RecMeterLabels(label: String, meter: RecMeter) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        RecTiny(label, TextSecondary)
        RecDbText(meter)
    }
}

/** Único texto que muda com o som: recompõe sozinho. */
@Composable
private fun RecDbText(meter: RecMeter) {
    val db = meter.db
    RecTiny(RecMeterSpec.label(db), when {
        db > -3f -> StageSkinState.palette.vuHigh
        db > -12f -> StageSkinState.palette.vuMid
        db > RecMeterSpec.FLOOR_DB -> StageSkinState.palette.vuLow
        else -> TextSecondary
    })
}

@Composable
private fun RecScale(badge: String, compact: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (!compact) RecTiny("-60", TextSecondary)
        RecTiny(badge, RecPalette.ICE)
        if (!compact) RecTiny("0 dB", TextSecondary)
    }
}

@Composable
private fun RecTiny(text: String, color: Color) {
    Text(text, color = color, fontSize = 10.sp, lineHeight = RecBooth.TINY_LINE_SP.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, style = TabularNums)
}

/** Régua de LEDs (cores da skin) e marcador de pico. */
@Composable
private fun LedVuBar(meter: RecMeter, heightDp: Int) {
    val palette = StageSkinState.palette
    Canvas(Modifier.fillMaxWidth().height(heightDp.dp)) {
        val segments = 32
        val gap = 2.dp.toPx()
        val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(1f)
        val lit = (meter.level * segments).toInt()
        val held = (meter.peak * segments).toInt().coerceIn(0, segments - 1)
        for (i in 0 until segments) {
            val pos = (i + 1f) / segments
            val base = if (pos > 0.95f) palette.vuHigh else if (pos > 0.80f) palette.vuMid else palette.vuLow
            val a = if (i < lit) 1f else if (meter.peak > 0.02f && i == held) 0.9f else 0.14f
            drawRoundRect(base.copy(alpha = a), Offset(i * (segW + gap), 0f), Size(segW, size.height), CornerRadius(1.5.dp.toPx()))
        }
    }
}

/** O som dos últimos segundos correndo da direita para a esquerda; em silêncio é só uma linha. */
@Composable
private fun RecWaveStrip(meter: RecMeter, color: Color, heightDp: Int) {
    Canvas(Modifier.fillMaxWidth().height(heightDp.dp)) {
        meter.tick.intValue // desenha a cada passo do medidor
        val n = meter.wave.size
        val step = size.width / n
        val w = (step * 0.6f).coerceAtLeast(1f)
        for (i in 0 until n) {
            val h = (meter.wave[i] * size.height).coerceAtLeast(1.dp.toPx())
            drawRoundRect(color.copy(alpha = 0.30f + 0.60f * i / n), Offset(i * step, (size.height - h) / 2f), Size(w, h), CornerRadius(w / 2f))
        }
    }
}

@Composable
private fun RecSourcesRow(s: RecSources, isRecording: Boolean, compact: Boolean, onInput: () -> Unit, onVs: () -> Unit, onClick: () -> Unit) {
    val warning = if (compact) null else RecBooth.sourceWarning(s.input, s.vs, s.click, s.vsLoaded)
    val h = RecBooth.sourcesDp(compact)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RecTiny("FONTES", TextSecondary)
            ConsoleSwitchKey("Entrada", s.input, RecPalette.ICE, !isRecording, onInput, Modifier.weight(1.3f), h)
            ConsoleSwitchKey("VS", s.vs, if (s.vs && !s.vsLoaded) RecPalette.amber else RecPalette.cyan, !isRecording, onVs, Modifier.weight(0.85f), h)
            ConsoleSwitchKey("Click", s.click, RecPalette.green, !isRecording, onClick, Modifier.weight(1f), h)
        }
        if (warning != null) Text("⚠ $warning", color = RecPalette.amber, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        else if (s.vs && !compact) VsMismatchNotice()
    }
}

/** Chave de console: LED indicador + rótulo; cor, LED e "afundar" animados ao alternar. */
@Composable
internal fun ConsoleSwitchKey(
    label: String, active: Boolean, ledColor: Color, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, heightDp: Int = 44
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val led by animateFloatAsState(if (active) 1f else 0f, tween(220), label = "chave_led")
    val textColor by animateColorAsState(if (active) ledColor else TextPrimary.copy(alpha = if (enabled) 1f else 0.45f), tween(220), label = "chave_texto")
    val shape = stageShape(10.dp)
    Row(
        modifier = modifier.height(heightDp.dp).pressScale(interaction, 0.95f).clip(shape)
            .background(Brush.verticalGradient(listOf(ledColor.copy(alpha = 0.06f + 0.06f * led), ledColor.copy(alpha = 0.03f + 0.15f * led))))
            .border(1.dp, if (active) ledColor.copy(alpha = 0.55f) else RecPalette.line, shape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Canvas(Modifier.size(9.dp)) {
            val r = size.minDimension / 2f
            if (led > 0.01f) drawCircle(ledColor.copy(alpha = 0.35f * led), r * 1.5f)
            drawCircle(ledColor.copy(alpha = 0.18f + 0.82f * led), r * 0.8f)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = textColor, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, softWrap = false)
    }
}

/** REC sempre no meio do card. Em pé o rótulo vai embaixo; deitado, à direita, com o espaço livre à esquerda. */
@Composable
private fun RecTransport(isRecording: Boolean, compact: Boolean, freeBytes: Long, meter: RecMeter, onToggleRecord: () -> Unit) {
    val button: @Composable (Modifier) -> Unit = { m -> StageRecButton(isRecording, onToggleRecord, m, RecBooth.recSizeDp(compact)) { meter.level } }
    if (compact) Box(Modifier.fillMaxWidth().height(RecBooth.recDp(true).dp)) {
        Text(RecBooth.freeShort(freeBytes), color = if (RecBooth.lowSpace(freeBytes)) RecPalette.amber else TextSecondary, fontSize = 11.sp, lineHeight = 15.sp,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
        button(Modifier.align(Alignment.Center))
        RecLabel(isRecording, if (isRecording) "PARAR\nE SALVAR" else "GRAVAR", 14, TextAlign.End, Modifier.align(Alignment.CenterEnd).padding(end = 4.dp))
    } else Column(Modifier.fillMaxWidth().height(RecBooth.recDp(false).dp), horizontalAlignment = Alignment.CenterHorizontally) {
        button(Modifier)
        RecLabel(isRecording, if (isRecording) "PARAR E SALVAR" else "GRAVAR", 15, TextAlign.Center, Modifier)
    }
}

@Composable
private fun RecLabel(recording: Boolean, text: String, sizeSp: Int, align: TextAlign, modifier: Modifier) {
    Text(text, color = if (recording) RecPalette.REC else RecPalette.ICE, fontWeight = FontWeight.ExtraBold, fontSize = sizeSp.sp,
        lineHeight = RecBooth.LABEL_LINE_SP.sp, textAlign = align, modifier = modifier)
}
