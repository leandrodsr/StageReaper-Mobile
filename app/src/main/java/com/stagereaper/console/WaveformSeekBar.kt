package com.stagereaper.console

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * V7.5 — barra de tempo em onda (Kotlin puro, testado na JVM). Com VS: picos reais do [WaveBandsCache] (o mesmo cache do
 * editor de grade, sem processar áudio ao vivo). Sem VS: régua do compasso com os tempos, sem onda falsa.
 */
internal object WaveSeek {
    /** Barra de 3 dp + 2 dp de espaço; 24..80 barras pela largura (no S25 em pé ~68, nunca um bloco borrado). */
    fun barCount(widthDp: Float): Int = (widthDp / 5f).toInt().coerceIn(24, 80)

    /** Pico 0..1 (maior das 3 bandas) de cada uma das [n] fatias da música. */
    fun peaks(w: WaveBands, durSec: Float, n: Int): FloatArray {
        val out = FloatArray(n)
        if (n <= 0 || durSec <= 0f || w.frames == 0) return out
        val tmp = FloatArray(3)
        val step = durSec.toDouble() / n
        for (i in 0 until n) {
            w.peak(i * step, (i + 1) * step, tmp)
            out[i] = maxOf(tmp[0], tmp[1], tmp[2])
        }
        return out
    }

    /** Altura desenhada (fração da barra): piso de 12% para os silêncios continuarem visíveis. */
    fun barHeight(peak: Float): Float = 0.12f + 0.88f * peak.coerceIn(0f, 1f)

    /** Prévia do arrasto: "02:36 • c. 107" (sem mapa: só o tempo). */
    fun previewLabel(sec: Float, bar: Int?): String =
        StageStudioExtensions.formatDuration(sec) + (bar?.let { " • c. $it" } ?: "")

    /** Janela do pulso ao redor do playhead (barras de cada lado). */
    const val PULSE_WINDOW = 6

    /** Envelope com ataque rápido e queda suave (por quadro de vídeo). */
    fun follow(prev: Float, target: Float): Float = prev + (target - prev) * if (target > prev) 0.55f else 0.10f

    /**
     * Ganho do pulso para a barra a [dist] barras do playhead: as bandas se alternam (graves, médios, agudos, como as
     * barras verde/ciano da abertura) e o efeito some nas bordas da janela.
     */
    fun pulseGain(dist: Int, bands: FloatArray): Float {
        val d = kotlin.math.abs(dist)
        if (d > PULSE_WINDOW || bands.size < 3) return 0f
        val fall = 1f - d / (PULSE_WINDOW + 1f)
        return bands[d % 3] * fall * fall
    }

    /** Fração 0..1 do toque em [x] numa barra de [width] px. */
    fun fraction(x: Float, width: Float): Float = if (width <= 0f) 0f else (x / width).coerceIn(0f, 1f)

    /** Brilho do tempo [i] (0-based) na régua: o atual pulsa (decai até o próximo), os já tocados ficam médios. */
    fun rulerAlpha(i: Int, beat: Int, progress: Float): Float = when {
        beat <= 0 -> 0.18f
        i == beat - 1 -> 0.55f + 0.45f * (1f - progress)
        i < beat - 1 -> 0.42f
        else -> 0.18f
    }
}

/** Caminho do áudio do VS cujos picos são lidos do cache. */
internal fun vsWavePath(v: PalcoVsUi): String? =
    v.review?.filePath?.ifBlank { null } ?: v.track?.filePath?.ifBlank { null }

/** Picos reais do VS para [n] barras (null enquanto o cache carrega). */
@Composable
private fun rememberWave(v: PalcoVsUi): WaveBands? {
    val path = vsWavePath(v)
    LaunchedEffect(path) { if (path != null) WaveBandsCache.ensure(path) }
    val cached by WaveBandsCache.current
    return cached?.takeIf { it.first == path }?.second
}

/** Níveis (graves, médios, agudos) suavizados no tempo atual; só anda enquanto o VS toca (parado = zero animação). */
private class BandPulse {
    val levels = FloatArray(3)
    val tick = mutableIntStateOf(0)
    private val tmp = FloatArray(3)

    fun step(w: WaveBands?, pos: Float) {
        if (w == null) tmp.fill(0f) else w.peak(pos - 0.03, pos + 0.03, tmp)
        for (i in 0..2) levels[i] = WaveSeek.follow(levels[i], tmp[i])
        tick.intValue++
    }

    fun rest() {
        levels.fill(0f)
        tick.intValue++
    }
}

@Composable
private fun rememberBandPulse(w: WaveBands?, v: PalcoVsUi): BandPulse {
    val p = remember { BandPulse() }
    val pos by rememberUpdatedState(v.posSec)
    LaunchedEffect(v.playing, w) {
        if (!v.playing) { p.rest(); return@LaunchedEffect }
        // o motor atualiza a posição em degraus; entre eles soma o tempo do quadro (1x) para o pulso não travar
        var base = pos
        var at = 0L
        while (true) {
            withFrameNanos { t ->
                if (pos != base || at == 0L) { base = pos; at = t }
                p.step(w, base + ((t - at) / 1e9f).coerceAtMost(0.25f))
            }
        }
    }
    return p
}

/**
 * Barra de tempo do Cockpit: onda real do VS (tocado em ciano, o resto apagado) com arrasto que mostra "02:36 • c. 107"
 * e só salta o VS ao soltar (sem picotar o áudio). Sem VS carregado: régua do compasso pulsando no tempo atual.
 */
@Composable
internal fun WaveformSeekBar(v: PalcoVsUi, va: PalcoVsActions, m: MetronomeUi, grid: BeatgridOps.Grid?, modifier: Modifier) {
    if (!v.hasAudio || v.durSec <= 0f) {
        MeterRuler(m, modifier)
        return
    }
    BoxWithConstraints(modifier) {
        val n = WaveSeek.barCount(maxWidth.value)
        val w = rememberWave(v)
        val peaks = remember(w, n, v.durSec) { w?.let { WaveSeek.peaks(it, v.durSec, n) } }
        val pulse = rememberBandPulse(w, v)
        var drag by remember { mutableFloatStateOf(-1f) }
        val seek by rememberUpdatedState(va.onSeek)
        val dur = v.durSec
        val shown = if (drag >= 0f) drag else (v.posSec / dur).coerceIn(0f, 1f)
        val accent = AccentCyan
        val idle = TextSecondary
        Canvas(
            Modifier.fillMaxSize()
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
        ) {
            if (pulse.tick.intValue < 0) return@Canvas
            drawWave(peaks, n, shown, accent, idle, pulse.levels)
        }
        if (drag >= 0f) DragPreview(WaveSeek.previewLabel(drag * dur, barProgress(grid, drag * dur)?.first))
    }
}

private fun DrawScope.drawWave(peaks: FloatArray?, n: Int, frac: Float, accent: Color, idle: Color, bands: FloatArray) {
    val slot = size.width / n
    val bw = slot * 0.6f
    val cy = size.height / 2f
    val head = (frac * n).toInt()
    val green = AccentGreen
    for (i in 0 until n) {
        val base = if (peaks != null) WaveSeek.barHeight(peaks[i]) else 0.3f
        // silhueta inteira da música + pulso por banda só na janela do playhead (verde/ciano como na abertura)
        val g = WaveSeek.pulseGain(i - head, bands)
        val h = size.height * minOf(1f, base * (1f + 0.7f * g) + 0.25f * g)
        val played = (i + 0.5f) / n <= frac
        val c = when {
            g > 0.05f -> if ((i - head) % 2 == 0) accent else green
            played -> accent
            else -> idle.copy(alpha = 0.35f)
        }
        drawRoundRect(c, Offset(i * slot + (slot - bw) / 2f, cy - h / 2f), Size(bw, h), CornerRadius(bw / 2f))
    }
    val x = size.width * frac
    drawRect(TextPrimary, Offset(x - 1f, 0f), Size(2.dp.toPx(), size.height))
}

@Composable
private fun DragPreview(text: String) {
    Box(Modifier.fillMaxWidth().offset(y = (-22).dp), contentAlignment = Alignment.TopCenter) {
        Text(text, color = BgDark, fontSize = 12.sp, fontWeight = FontWeight.Bold, style = TabularNums, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(AccentCyan).padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/** Sem VS: um bloco por tempo do compasso; o atual pulsa no andamento (só desenho, sem relayout). */
@Composable
internal fun MeterRuler(m: MetronomeUi, modifier: Modifier) {
    val meter = rememberLiveMeter(m)
    val n = PulseRingModel.segments(meter.num, meter.den, meter.dotted).coerceAtLeast(1)
    val clock = rememberBeatClock(m.playing)
    val accent = AccentCyan
    val bpm = m.bpm
    Canvas(modifier) {
        val beat = clock.beat.intValue
        val p = PulseRingModel.progress(clock.now.longValue, clock.beatStart.longValue, bpm)
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val h = size.height * 0.5f
        for (i in 0 until n) {
            val a = WaveSeek.rulerAlpha(i, beat, p)
            val tall = if (i == 0) size.height * 0.8f else h
            drawRoundRect(accent.copy(alpha = a), Offset(i * (w + gap), (size.height - tall) / 2f), Size(w, tall), CornerRadius(tall / 2f))
        }
    }
}

/**
 * Micro-onda de 4 dp do Mini Player: só mostra (não arrasta — ninguém pula a música lendo a letra). Com VS: traço contínuo
 * do progresso; sem VS: os tempos do compasso.
 */
@Composable
internal fun MicroWave(v: PalcoVsUi, m: MetronomeUi, modifier: Modifier) {
    if (!v.hasAudio || v.durSec <= 0f) {
        MeterRuler(m, modifier)
        return
    }
    val frac = (v.posSec / v.durSec).coerceIn(0f, 1f)
    val accent = AccentCyan
    val idle = TextSecondary
    Canvas(modifier) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(idle.copy(alpha = 0.25f), size = size, cornerRadius = r)
        drawRoundRect(accent, size = Size(size.width * frac, size.height), cornerRadius = r)
    }
}

/** Altura padrão da barra em onda no Cockpit. */
internal object WaveSeekSpec {
    const val COCKPIT_DP = 28
    const val MICRO_DP = 4
    const val MICRO_INSET_DP = 18
}
