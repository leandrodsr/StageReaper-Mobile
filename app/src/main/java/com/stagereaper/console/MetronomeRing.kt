package com.stagereaper.console

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * V7.5 — modelo do anel pulsante de BPM (Kotlin puro, testado na JVM). O motor entrega o tempo atual (1..N, ou 0
 * parado); a fase dentro do tempo sai do instante em que esse número mudou e do BPM, lida a cada quadro de vídeo
 * (withFrameNanos — sem laço paralelo com delay()).
 */
internal object PulseRingModel {
    const val GAP_DEG = 7f
    const val CLOSE_FROM = 0.6f

    /** Segmentos do anel = pulsos do compasso (4 em 4/4, 7 em 7/8, 4 em 12/8 sentido em 4 tempos pontuados). */
    fun segments(num: Int, den: Int, dotted: Boolean): Int = MeterLayout.leds(num, den, dotted).pulses

    /** Fase 0..1 dentro do tempo atual. */
    fun progress(nowNanos: Long, beatStartNanos: Long, bpm: Float): Float {
        if (bpm <= 0f || beatStartNanos <= 0L || nowNanos < beatStartNanos) return 0f
        return (((nowNanos - beatStartNanos) / 1e9) / (60.0 / bpm)).toFloat().coerceIn(0f, 1f)
    }

    /** Segmentos acesos: 1..beat (0 = parado). */
    fun lit(beat: Int, segments: Int): Int = beat.coerceIn(0, segments)

    /** Flash do Tempo 1: cheio no ataque, decaindo (quadrático) até a próxima batida. */
    fun flash(beat: Int, progress: Float): Float = if (beat == 1) (1f - progress).let { it * it } else 0f

    /** Onda de fechamento no último tempo do compasso (0 → 1 na 2ª metade dele). */
    fun closingWave(beat: Int, segments: Int, progress: Float): Float =
        if (segments > 0 && beat == segments && progress > CLOSE_FROM) (progress - CLOSE_FROM) / (1f - CLOSE_FROM) else 0f

    /**
     * Pré-virada: estamos no último compasso antes de uma troca de fórmula (nº de tempos do próximo compasso diferente
     * do atual) ou de seção (simples ↔ composto) no mapa do VS.
     */
    fun preTurn(g: BeatgridOps.Grid?, posSec: Double): Boolean {
        if (g == null) return false
        val heads = g.barHeads
        if (heads.size < 2) return false
        val i = g.barHeadAt(posSec)
        if (i < 0) return false
        val k = heads.binarySearch(i)
        if (k < 0 || k + 1 >= heads.size) return false
        if (g.compound[heads[k + 1]] != g.compound[heads[k]]) return true
        if (k + 2 >= heads.size) return false
        return heads[k + 1] - heads[k] != heads[k + 2] - heads[k + 1]
    }

    /** Ângulo inicial (graus, 0 = 3 h) do segmento [i] (0-based) de [n], começando no topo. */
    fun startAngle(i: Int, n: Int): Float = -90f + i * (360f / n) + GAP_DEG / 2f

    fun sweep(n: Int): Float = 360f / n - GAP_DEG

    /** Texto do centro: "4/4 • c. 49/155" (sem mapa: só o compasso). */
    fun meterLine(num: Int, den: Int, bars: Pair<Int, Int>?): String =
        "$num/$den" + (bars?.let { " • c. ${it.first}/${it.second}" } ?: "")
}

/** Relógio do anel: tempo atual e o instante (ns de quadro) em que ele começou. Lido só no desenho. */
internal class BeatClock {
    val beat = mutableIntStateOf(0)
    val beatStart = mutableLongStateOf(0L)
    val now = mutableLongStateOf(0L)
}

@Composable
internal fun rememberBeatClock(running: Boolean): BeatClock {
    val c = remember { BeatClock() }
    LaunchedEffect(running) {
        if (!running) {
            c.beat.intValue = 0
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { t ->
                val b = if (NativeAudioBridge.isLoaded) runCatching { NativeAudioBridge.getCurrentBeat() }.getOrDefault(0) else 0
                if (b != c.beat.intValue) {
                    c.beat.intValue = b
                    c.beatStart.longValue = t
                }
                c.now.longValue = t
            }
        }
    }
    return c
}

/** Cores do anel lidas da skin ativa (seletor 🎨). */
private class RingColors(val primary: Color, val amber: Color, val idle: Color, val text: Color)

/**
 * V7.5 — anel circular segmentado pelo compasso, desenhado em GPU (Canvas + graphicsLayer): flash no Tempo 1 com
 * decaimento, acendimento progressivo dos tempos 2..N, onda de fechamento na virada e destaque âmbar de pré-virada.
 * O centro mostra o BPM grande e "4/4 • c. 49/155"; toque abre o BPM exato.
 */
@Composable
internal fun BpmPulseRing(
    m: MetronomeUi, bars: Pair<Int, Int>?, preTurn: Boolean, compact: Boolean, modifier: Modifier, onTap: () -> Unit
) {
    val meter = rememberLiveMeter(m)
    val n = PulseRingModel.segments(meter.num, meter.den, meter.dotted)
    val clock = rememberBeatClock(m.playing)
    val colors = RingColors(AccentCyan, AccentAmber, BorderSubtle, TextPrimary)
    val bpm = m.bpm
    // só o número do centro abre o BPM exato: esbarrar no anel não muda nada (nunca alterna o CLICK)
    Box(contentAlignment = Alignment.Center, modifier = modifier.aspectRatio(1f)) {
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            val f = PulseRingModel.flash(clock.beat.intValue, PulseRingModel.progress(clock.now.longValue, clock.beatStart.longValue, bpm))
            scaleX = 1f + 0.035f * f
            scaleY = 1f + 0.035f * f
        }) {
            drawRing(clock, n, bpm, preTurn, colors)
        }
        RingCenter(bpm, PulseRingModel.meterLine(meter.num, meter.den, bars), preTurn, compact, onTap)
    }
}

private fun DrawScope.drawRing(clock: BeatClock, n: Int, bpm: Float, preTurn: Boolean, c: RingColors) {
    val beat = clock.beat.intValue
    val p = PulseRingModel.progress(clock.now.longValue, clock.beatStart.longValue, bpm)
    val stroke = size.minDimension * 0.075f
    val inset = stroke / 2f + size.minDimension * 0.04f
    val topLeft = Offset(inset, inset)
    val arc = Size(size.width - 2 * inset, size.height - 2 * inset)
    val lit = PulseRingModel.lit(beat, n)
    val on = if (preTurn) c.amber else c.primary
    for (i in 0 until n) {
        val color = when {
            i < lit -> on.copy(alpha = if (i == 0) 1f else 0.78f)
            else -> c.idle
        }
        drawArc(color, PulseRingModel.startAngle(i, n), PulseRingModel.sweep(n), false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
    }
    val flash = PulseRingModel.flash(beat, p)
    if (flash > 0f) {
        drawArc(on.copy(alpha = 0.55f * flash), -90f, 360f, false, topLeft, arc, style = Stroke(stroke * 2.2f))
    }
    // último tempo: o segmento do 1 acende fraco e cresce ("prepara a volta"), sem onda dando a volta inteira
    val prep = PulseRingModel.closingWave(beat, n, p)
    if (prep > 0f) {
        drawArc(on.copy(alpha = 0.15f + 0.45f * prep), PulseRingModel.startAngle(0, n), PulseRingModel.sweep(n), false, topLeft, arc,
            style = Stroke(stroke, cap = StrokeCap.Round))
    }
    if (preTurn) {
        val o = size.minDimension * 0.012f
        drawArc(c.amber.copy(alpha = 0.6f), 0f, 360f, false, Offset(o, o), Size(size.width - 2 * o, size.height - 2 * o), style = Stroke(o * 1.5f))
    }
}

@Composable
private fun RingCenter(bpm: Float, line: String, preTurn: Boolean, compact: Boolean, onTap: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(18.dp)).stagePress(onClick = onTap).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(ringBpmText(bpm), color = TextPrimary, fontSize = if (compact) 30.sp else 40.sp,
            fontWeight = FontWeight.ExtraBold, maxLines = 1, style = TabularNums)
        Text("BPM ✎", color = TextSecondary, fontSize = 11.sp, maxLines = 1)
        Text(line, color = if (preTurn) AccentAmber else AccentCyan, fontSize = if (compact) 11.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            softWrap = false, style = TabularNums)
    }
}

/**
 * O número que o anel mostra (o Mapa usa o mesmo): até 2 casas sem zeros à direita ("98.5", "164.95") e inteiro
 * quando está a menos de 0,005 de um (165.00002f → "165"; o float de 164.95 não vira mais "164.9").
 */
internal fun ringBpmText(bpm: Float): String =
    // V7.5 (S25): lê o decimal curto do float ("169.995"), não o binário (169.99499…, que saía "169.99")
    if (!bpm.isFinite()) "--" else formatBpmDisplay(bpm.toString().toDouble())

/** V7.7: até ±[BPM_DISPLAY_SNAP] de um inteiro, a TELA mostra o inteiro (169.99 → 170, 99.99 → 100, 95.99 → 96). */
internal const val BPM_DISPLAY_SNAP = 0.02

/**
 * V7.7 — BPM só para EXIBIR (anel do Cockpit, mini-barra, cartões da aba VS). O valor exato salvo e usado no motor,
 * no click e no compasso não muda. Fora da janela de [BPM_DISPLAY_SNAP], até 2 casas sem zeros à direita.
 */
internal fun formatBpmDisplay(bpm: Double): String {
    if (!bpm.isFinite()) return "--"
    val whole = Math.rint(bpm)
    if (kotlin.math.abs(bpm - whole) <= BPM_DISPLAY_SNAP + 1e-9) return whole.toLong().toString()
    return java.math.BigDecimal(bpm).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}
