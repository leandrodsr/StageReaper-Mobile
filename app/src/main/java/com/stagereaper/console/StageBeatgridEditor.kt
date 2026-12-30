package com.stagereaper.console

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * v7.6 — editor de grade do MAPA DO VS ("Ajustar grade"): onda real em 3 bandas (graves vermelho-laranja, médios
 * verde-amarelo, agudos azul-branco) atrás da grade — linha dourada grossa no Tempo 1 com o nº do compasso, linhas
 * ciano nos tempos 2–4 —, agulha do VS em tempo real, arraste horizontal e, colada na onda, a barra de transporte:
 * Tocar/Parar o trecho visível, Loop 2 comp., Cravar Tempo 1 agora, ◀/▶ 1 tempo e Ajuste fino ±50 ms. Abaixo, loops
 * quantizados 1/2/4/8 compassos e Hot Cues. Cada correção vira revisão manual na hora (caminho comum do Palco).
 * Componentes pequenos (DEX ≤ 120 registradores); estado de reprodução lido do motor.
 */
@Composable
internal fun StageBeatgridEditor(review: BeatMapReviewUiState, map: BeatMapPayload, onMapEdit: (StageMapEdit) -> Unit, onNudgeMs: (Double) -> Unit) {
    val grid = remember(map.rawJson) { BeatgridOps.grid(map.rawJson) }
    if (grid == null || grid.barHeads.size < 2) {
        Text("Grade sem compassos suficientes para editar.", color = TextSecondary, fontSize = 11.sp)
        return
    }
    val live = rememberLivePlayhead()
    DisposableEffect(Unit) {
        EndOfSong.gridOpen = true
        onDispose { EndOfSong.gridOpen = false }
    }
    val barSec = remember(grid) { barSecOf(grid) }
    val span = barSec * 2.3
    var viewStart by remember(review.filePath) { mutableDoubleStateOf(grid.secs[grid.barHeads[0]] - barSec * 0.15) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(review.filePath) { WaveBandsCache.ensure(review.filePath) }
    LaunchedEffect(live.pos, live.playing) {
        if (live.playing && !dragging && (live.pos < viewStart || live.pos > viewStart + span * 0.92)) {
            viewStart = pageStart(grid, live.pos, barSec)
        }
    }
    Text("Grade sobre a onda (graves • médios • agudos) — arraste para navegar, toque para ouvir dali",
        color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    val anchors = StageAnchorStore.remember(review.filePath)
    val flags = remember(anchors, grid) { anchors.map { SectionMark(it.name.ifEmpty { "seção" }, grid.secs[grid.barHeads[StageAnchors.headIndex(grid, it.sec)]]) } }
    WaveGridCanvas(grid, review.filePath, viewStart, span, live.pos, flags, onDrag = { dx -> dragging = true; viewStart -= dx },
        onDragEnd = { dragging = false }, onTap = { t -> NativeAudioBridge.seekVs(t.toFloat()); StageTransportPoller.kick() })
    BeatgridTransport(grid, viewStart, live, onMapEdit)
    BeatgridFine(onNudgeMs)
    // v7.8.5-2: marca o compasso da agulha, ou o 1º à vista se a agulha estiver fora da página
    val here = if (live.pos >= viewStart && live.pos <= viewStart + span) live.pos else firstVisibleHead(grid, viewStart)
    GridSections(grid, review.filePath, here) { t -> if (!live.playing) viewStart = pageStart(grid, t, barSec) }
}

/** Posição e estado do VS lidos do motor a ~30 Hz enquanto o editor está aberto. */
internal class LivePlayhead(val pos: Double, val playing: Boolean)

@Composable
private fun rememberLivePlayhead(): LivePlayhead {
    var pos by remember { mutableDoubleStateOf(NativeAudioBridge.getVsPositionSec().toDouble()) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            pos = NativeAudioBridge.getVsPositionSec().toDouble()
            playing = NativeAudioBridge.isVsPlaying()
            delay(33L)
        }
    }
    return LivePlayhead(pos, playing)
}

private fun barSecOf(g: BeatgridOps.Grid): Double {
    val h = g.barHeads
    val d = DoubleArray(h.size - 1) { g.secs[h[it + 1]] - g.secs[h[it]] }.sortedArray()
    return d[d.size / 2].coerceAtLeast(0.2)
}

/** Página do editor que começa um pouco antes da cabeça do compasso de [t]. */
private fun pageStart(g: BeatgridOps.Grid, t: Double, barSec: Double): Double {
    val i = g.barHeadAt(t)
    return (if (i >= 0) g.secs[i] else t) - barSec * 0.15
}

/** Primeira cabeça de compasso visível (base do Loop 2 comp. e do Tocar). */
private fun firstVisibleHead(g: BeatgridOps.Grid, viewStart: Double): Double {
    for (i in g.barHeads) if (g.secs[i] >= viewStart - 1e-6) return g.secs[i]
    return g.secs[g.barHeads.last()]
}

private val LOW_COLOR = Color(0xFFFF5A1F)
private val MID_COLOR = Color(0xFFC8E62E)
private val HIGH_COLOR = Color(0xFF9FDCFF)

@Composable
private fun WaveGridCanvas(
    grid: BeatgridOps.Grid, path: String, viewStart: Double, span: Double, pos: Double, flags: List<SectionMark>,
    onDrag: (Double) -> Unit, onDragEnd: () -> Unit, onTap: (Double) -> Unit
) {
    val wave by WaveBandsCache.current
    val bands = wave?.takeIf { it.first == path }?.second
    val latestStart by rememberUpdatedState(viewStart)
    val latestSpan by rememberUpdatedState(span)
    val label = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; typeface = Typeface.DEFAULT_BOLD } }
    Canvas(
        Modifier.fillMaxWidth().height(132.dp).clip(stageShape(14.dp)).background(BgDark)
            .border(1.dp, BorderSubtle, stageShape(14.dp))
            .pointerInput(path) {
                detectTapGestures { o -> if (size.width > 0) onTap(latestStart + o.x / size.width * latestSpan) }
            }
            .pointerInput(path) {
                detectHorizontalDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { c, dx ->
                    c.consume()
                    if (size.width > 0) onDrag(dx / size.width * latestSpan)
                }
            }
    ) {
        if (bands != null) drawBands(bands, viewStart, span) else drawLine(TextSecondary.copy(alpha = 0.3f),
            Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
        drawGrid(grid, viewStart, span, label)
        drawFlags(flags, viewStart, span, label)
        if (pos >= viewStart && pos <= viewStart + span) {
            val x = ((pos - viewStart) / span * size.width).toFloat()
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 3f)
        }
    }
}

/** Onda em 3 bandas: graves por trás, médios e agudos por cima (centro da altura). */
private fun DrawScope.drawBands(w: WaveBands, start: Double, span: Double) {
    val cols = (size.width / 2f).toInt().coerceAtLeast(1)
    val mid = size.height / 2f
    val p = FloatArray(3)
    for (c in 0 until cols) {
        val a = start + span * c / cols
        w.peak(a, a + span / cols, p)
        val x = c * 2f + 1f
        drawLine(LOW_COLOR.copy(alpha = 0.9f), Offset(x, mid - p[0] * mid * 0.95f), Offset(x, mid + p[0] * mid * 0.95f), 2f)
        drawLine(MID_COLOR.copy(alpha = 0.85f), Offset(x, mid - p[1] * mid * 0.7f), Offset(x, mid + p[1] * mid * 0.7f), 2f)
        drawLine(HIGH_COLOR.copy(alpha = 0.85f), Offset(x, mid - p[2] * mid * 0.45f), Offset(x, mid + p[2] * mid * 0.45f), 2f)
    }
}

/** Grade: Tempo 1 dourado grosso com o nº do compasso (12/8 marcado), tempos 2–4 em ciano. */
private fun DrawScope.drawGrid(g: BeatgridOps.Grid, start: Double, span: Double, label: Paint) {
    val h = size.height
    for (i in 0 until g.size) {
        val t = g.secs[i]
        if (t < start || t > start + span) continue
        val x = ((t - start) / span * size.width).toFloat()
        if (g.inBar[i] == 1) {
            drawLine(AccentAmber, Offset(x, 0f), Offset(x, h), 6f)
            label.color = AccentAmber.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                "c.${g.barNo[i]}" + if (g.compound[i]) " 12/8" else "", x + 8f, 28f, label)
        } else {
            drawLine(AccentCyan.copy(alpha = 0.85f), Offset(x, h * 0.12f), Offset(x, h), 2.5f)
        }
    }
}

/** Bandeira verde com o nome da seção, embaixo da onda (em cima fica o nº do compasso). */
private fun DrawScope.drawFlags(flags: List<SectionMark>, start: Double, span: Double, label: Paint) {
    label.color = AccentGreen.toArgb()
    for (f in flags) {
        if (f.sec < start || f.sec > start + span) continue
        val x = ((f.sec - start) / span * size.width).toFloat()
        drawLine(AccentGreen, Offset(x, size.height * 0.45f), Offset(x, size.height), 6f)
        drawContext.canvas.nativeCanvas.drawText(f.name, x + 8f, size.height - 10f, label)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BeatgridTransport(grid: BeatgridOps.Grid, viewStart: Double, live: LivePlayhead, onMapEdit: (StageMapEdit) -> Unit) {
    // V7.5: o "Loop 2 comp." daqui saiu — loops só na sub-aba Loops & Cues (sem pads duplicados)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton(if (live.playing) "⏹ Parar" else "▶ Tocar", onClick = { playVisible(grid, viewStart, !live.playing) },
            active = live.playing, accent = if (live.playing) AccentRed else AccentGreen, fontSize = 12)
        TactileButton("Cravar Tempo 1 agora", onClick = {
            onMapEdit(StageMapEdit.Crave(Math.round(NativeAudioBridge.getVsPositionSec().toDouble() * 48000.0)))
        }, active = live.playing, accent = AccentAmber, fontSize = 12, enabled = live.playing)
        TactileButton("◀ 1 tempo", onClick = { onMapEdit(StageMapEdit.Rotate(-1)) }, accent = AccentCyan, fontSize = 12)
        TactileButton("1 tempo ▶", onClick = { onMapEdit(StageMapEdit.Rotate(1)) }, accent = AccentCyan, fontSize = 12)
    }
}

private fun startPlayback() {
    NativeAudioBridge.setVsPlaying(true)
    NativeAudioBridge.setMetronomePlaying(true)
}

/** Tocar = VS + Clique a partir do 1º compasso visível; Parar = os dois. */
private fun playVisible(g: BeatgridOps.Grid, viewStart: Double, play: Boolean) {
    if (play) {
        if (StageLoopCues.loopBars.intValue == 0) NativeAudioBridge.seekVs(firstVisibleHead(g, viewStart).toFloat())
        startPlayback()
    } else {
        NativeAudioBridge.setVsPlaying(false)
        NativeAudioBridge.setMetronomePlaying(false)
    }
    StageTransportPoller.kick()
}

/** Ajuste fino: arraste e solte (±50 ms); a grade inteira desliza, o BPM não muda. */
@Composable
private fun BeatgridFine(onNudgeMs: (Double) -> Unit) {
    var ms by remember { mutableFloatStateOf(0f) }
    MixerValueRow("Ajuste fino", String.format(Locale.US, "%+.0f ms", ms)) { m ->
        MixerRangeSlider(ms, -50f, 50f, onChange = { ms = it }, onCommit = { v ->
            val r = Math.round(v).toDouble()
            if (r != 0.0) onNudgeMs(r)
            ms = 0f
        }, modifier = m)
    }
}

@Composable
internal fun QuantLoopRow(grid: BeatgridOps.Grid, pos: Double) {
    val loopBars by StageLoopCues.loopBars
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("LOOP", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterVertically))
        for (n in QuantLoop.SIZES) {
            TactileButton("$n comp.", onClick = { StageLoopCues.toggleLoop(grid, pos, n) }, active = loopBars == n,
                accent = AccentAmber, fontSize = 12, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HotCueRow(grid: BeatgridOps.Grid, path: String, pos: Double, onSeekVs: (Float) -> Unit) {
    LaunchedEffect(path) { StageLoopCues.load(path) }
    val cues by StageLoopCues.cues
    val sections = remember(grid) { QuantLoop.sections(grid) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (slot in 0 until StageLoopCues.SLOTS) {
            val c = cues.getOrNull(slot)
            TactileButton(cueLabel(slot, c, grid), onClick = { StageLoopCues.tapCue(grid, path, slot, pos) },
                active = c != null, accent = AccentGreen, fontSize = 12)
        }
        if (cues.any { it != null }) TactileButton("✕ cues", onClick = { StageLoopCues.clearCues(path) }, accent = AccentRed, fontSize = 11)
        for ((name, t) in sections) {
            TactileButton("⤳ $name", onClick = { onSeekVs(t.toFloat()) }, accent = AccentCyan, fontSize = 11)
        }
    }
}

private fun cueLabel(slot: Int, sec: Double?, g: BeatgridOps.Grid): String {
    val letter = ('A' + slot).toString()
    if (sec == null) return "$letter +"
    val i = g.barHeadAt(sec + 1e-3)
    return if (i >= 0) "$letter c.${g.barNo[i]}" else letter
}
