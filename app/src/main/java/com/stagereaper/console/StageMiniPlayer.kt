package com.stagereaper.console

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Medidas e textos do Mini Player (testados na JVM). */
internal object MiniPlayerSpec {
    /** V7.7.3: mesma estrutura em pé e deitado — título + "170 BPM • c. 55/155" + barra fina; botões redondos à direita. */
    const val PORTRAIT_DP = 64
    const val LANDSCAPE_DP = 56
    const val CORNER_DP = 18

    /** Botões redondos: |◄ e CLICK compactos, Play/Pausa maior em ciano. */
    const val SMALL_DP = 40
    const val PLAY_DP = 44

    /** Barra de progresso: trilha de 4 dp dentro de uma faixa de toque de 12 dp; bolinha de 10 dp com halo. */
    const val BAR_DP = 4
    const val BAR_TOUCH_DP = 12
    const val THUMB_DP = 10

    /** Degradê do fundo (#152831 → #0D1519), trilha #263740 e preenchimento #0C7F99 → #00E5FF. */
    val BG_TOP = Color(0xFF152831)
    val BG_BOTTOM = Color(0xFF0D1519)
    val TRACK = CockpitTone.Future
    val FILL_FROM = CockpitTone.CyanDeep
    val FILL_TO = CockpitTone.Cyan

    fun heightDp(wide: Boolean): Int = if (wide) LANDSCAPE_DP else PORTRAIT_DP

    /** Título do balão: o VS vinculado, senão a música do Setlist. */
    fun title(vsTitle: String?, songTitle: String?): String =
        vsTitle?.ifBlank { null } ?: songTitle?.ifBlank { null } ?: "Sem VS"

    /** Fração 0..1 da barra (NaN/sem duração → 0; nunca fora de 0..1). */
    fun fraction(posSec: Float, durSec: Float): Float =
        if (!posSec.isFinite() || !durSec.isFinite() || durSec <= 0f) 0f else (posSec / durSec).coerceIn(0f, 1f)

    /** Deitado: "01:23 / 04:10" ao lado do subtítulo; em pé fica de fora (o título tem prioridade). */
    fun timesLabel(wide: Boolean, posSec: Float, durSec: Float): String? =
        if (!wide || durSec <= 0f) null
        else StageStudioExtensions.formatDuration(posSec) + " / " + StageStudioExtensions.formatDuration(durSec)

    /** Altura real das linhas de texto: sem ela o título ocupava 24 sp e a bolinha da barra saía cortada embaixo. */
    fun titleLineDp(wide: Boolean): Int = if (wide) 17 else 19
    const val LABEL_LINE_DP = 16
    private const val HALO = 1.2f
    /** Halo da bolinha: nunca maior que a faixa de toque. */
    fun haloRadiusDp(): Float = minOf(THUMB_DP / 2f * HALO, BAR_TOUCH_DP / 2f)

    /** Altura do conteúdo (texto + barra ou botões, o maior) + margens — cabe no balão. */
    fun contentDp(wide: Boolean): Int {
        val text = titleLineDp(wide) + LABEL_LINE_DP + 2 + BAR_TOUCH_DP
        return maxOf(text, PLAY_DP) + 2 * PAD_V_DP
    }

    const val PAD_V_DP = 4
}

/**
 * V7.7.3 — Mini Player das sub-abas Letra · Loops · Mapa · VS, no espírito do player do Spotify e leve para o S25:
 * fundo em degradê escuro (sem capa nem blur em tempo real), título em destaque com "170 BPM • c. 55/155" logo abaixo
 * (mesma ordem em pé e deitado) e a barra fina tocável sob o texto; à direita |◄, CLICK compacto e Play/Pausa redondo.
 */
@Composable
internal fun StageMiniPlayer(ui: PalcoUiState, act: PalcoActions, wide: Boolean) {
    val shape = RoundedCornerShape(MiniPlayerSpec.CORNER_DP.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).height(MiniPlayerSpec.heightDp(wide).dp)
            .clip(shape).background(Brush.verticalGradient(listOf(MiniPlayerSpec.BG_TOP, MiniPlayerSpec.BG_BOTTOM)))
            .border(1.dp, CockpitTone.Border, shape)
            .padding(start = 14.dp, end = 8.dp, top = MiniPlayerSpec.PAD_V_DP.dp, bottom = MiniPlayerSpec.PAD_V_DP.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MiniText(ui, act, wide, Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        MiniButtons(ui, act)
    }
}

@Composable
private fun miniLabel(ui: PalcoUiState): String {
    val grid = remember(ui.v.review?.effective?.rawJson) { ui.v.review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    val clickBar = if (ui.m.playing && !ui.v.playing) NativeAudioBridge.getCurrentBarNumber() else null
    return miniTransportLabel(ui.m.bpm, barProgress(grid, ui.v.posSec), clickBar)
}

@Composable
private fun MiniText(ui: PalcoUiState, act: PalcoActions, wide: Boolean, modifier: Modifier) {
    val v = ui.v
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Text(MiniPlayerSpec.title(v.title, ui.s.song?.title), color = CockpitTone.Text, fontSize = if (wide) 13.sp else 14.sp,
            lineHeight = MiniPlayerSpec.titleLineDp(wide).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(miniLabel(ui), color = CockpitTone.Cyan, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = TabularNums, modifier = Modifier.weight(1f))
            MiniPlayerSpec.timesLabel(wide, v.posSec, v.durSec)?.let {
                Text(it, color = CockpitTone.Icon, fontSize = 11.sp, maxLines = 1, softWrap = false, style = TabularNums)
            }
        }
        Spacer(Modifier.height(2.dp))
        MiniProgressBar(v, act.va, Modifier.fillMaxWidth().height(MiniPlayerSpec.BAR_TOUCH_DP.dp))
    }
}

/** Barra fina tocável: toque pula, arrasto mostra a posição e só salta o VS ao soltar (como a onda do Cockpit). */
@Composable
private fun MiniProgressBar(v: PalcoVsUi, va: PalcoVsActions, modifier: Modifier) {
    val seek by rememberUpdatedState(va.onSeek)
    val dur = v.durSec
    val live = v.hasAudio && dur > 0f
    var drag by remember { mutableFloatStateOf(-1f) }
    val frac = if (drag >= 0f) drag else MiniPlayerSpec.fraction(v.posSec, dur)
    val input = if (!live) Modifier else Modifier
        .pointerInput(dur) { detectTapGestures { seek(WaveSeek.fraction(it.x, size.width.toFloat()) * dur) } }
        .pointerInput(dur) {
            detectHorizontalDragGestures(
                onDragStart = { drag = WaveSeek.fraction(it.x, size.width.toFloat()) },
                onDragEnd = { seek(drag * dur); drag = -1f },
                onDragCancel = { drag = -1f }
            ) { ch, _ ->
                ch.consume()
                drag = WaveSeek.fraction(ch.position.x, size.width.toFloat())
            }
        }
    Canvas(modifier.then(input).semantics {
        contentDescription = "Posição do VS"
        if (live) {
            progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f)
            setProgress { seek(it.coerceIn(0f, 1f) * dur); true }
        }
    }) {
        val h = MiniPlayerSpec.BAR_DP.dp.toPx()
        val cy = size.height / 2f
        val r = CornerRadius(h / 2f)
        val top = cy - h / 2f
        drawRoundRect(MiniPlayerSpec.TRACK, Offset(0f, top), Size(size.width, h), r)
        if (!live) return@Canvas
        val x = size.width * frac
        if (x > 0.5f) {
            drawRoundRect(Brush.horizontalGradient(listOf(MiniPlayerSpec.FILL_FROM, MiniPlayerSpec.FILL_TO), endX = x),
                Offset(0f, top), Size(x, h), r)
        }
        val tr = MiniPlayerSpec.THUMB_DP.dp.toPx() / 2f
        drawCircle(CockpitTone.Cyan.copy(alpha = if (drag >= 0f) 0.5f else 0.3f), MiniPlayerSpec.haloRadiusDp().dp.toPx(), Offset(x.coerceIn(tr, size.width - tr), cy))
        drawCircle(CockpitTone.Cyan, tr, Offset(x.coerceIn(tr, size.width - tr), cy))
    }
}

/** |◄ + CLICK compacto (anel verde quando ligado) + Play/Pausa redondo em ciano. */
@Composable
private fun MiniButtons(ui: PalcoUiState, act: PalcoActions) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PalcoRestartButton(ui.v, ui.m, act.va, MiniPlayerSpec.SMALL_DP)
        MiniClickButton(ui.m, act.ma)
        MiniPlayButton(ui.v, act.va)
    }
}

@Composable
private fun MiniClickButton(m: MetronomeUi, ma: MetronomeActions) {
    val toggle = rememberDebouncedAction(350L, ma.onToggleMetronome)
    val on = m.playing
    val flash = on && m.currentBeat == 1
    Box(
        Modifier.size(MiniPlayerSpec.SMALL_DP.dp).clip(CircleShape)
            .background(if (on) AccentGreen.copy(alpha = if (flash) 0.32f else 0.16f) else CockpitTone.Card)
            .border(if (on) 2.dp else 1.dp, if (on) AccentGreen else CockpitTone.Border, CircleShape)
            .stagePress(onClick = toggle)
            .semantics { contentDescription = if (on) "Parar o Click" else "Tocar o Click" },
        contentAlignment = Alignment.Center
    ) {
        Text("CLICK", color = if (on) AccentGreen else CockpitTone.Text, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
            softWrap = false)
    }
}

@Composable
private fun MiniPlayButton(v: PalcoVsUi, va: PalcoVsActions) {
    val toggle = rememberDebouncedAction(350L, va.onTogglePlay)
    Box(
        Modifier.alpha(if (v.hasAudio) 1f else 0.35f).size(MiniPlayerSpec.PLAY_DP.dp).clip(CircleShape).background(CockpitTone.Cyan)
            .then(if (v.hasAudio) Modifier.stagePress(onClick = toggle) else Modifier)
            .semantics { contentDescription = if (v.playing) "Pausar o VS" else "Tocar o VS" },
        contentAlignment = Alignment.Center
    ) {
        Icon(if (v.playing) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null, tint = BgDark,
            modifier = Modifier.size(26.dp))
    }
}
