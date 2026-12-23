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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * V7.5 — barra de tempo em onda (Kotlin puro, testado na JVM). Com VS: picos reais do [WaveBandsCache] (o mesmo cache do
 * editor de grade, sem processar áudio ao vivo). Sem VS: régua do compasso com os tempos, sem onda falsa.
 */
internal object WaveSeek {
    /** V7.7: barra fina de [BAR_DP] + [GAP_DP] de espaço; 24..60 barras pela largura (S25 em pé ~340 dp → 52). */
    const val BAR_DP = 3f
    const val GAP_DP = 3.5f
    fun barCount(widthDp: Float): Int = (widthDp / (BAR_DP + GAP_DP)).toInt().coerceIn(24, 60)

    /** V7.7: contraste da onda normalizada (vales baixos, picos altos — fim do "tijolo plano" do metal comprimido). */
    const val GAMMA = 1.8f
    /** Faixa útil curta (p95 − p10 < [NARROW_SPAN]): reescala por mín..máx com expoente mais brando. */
    const val NARROW_SPAN = 0.08f
    const val GAMMA_NARROW = 1.3f
    /** Sem dados (cache ainda carregando) ou música constante: silhueta neutra, nunca uma fila de pontos. */
    fun neutral(i: Int): Float = 0.30f + 0.22f * kotlin.math.abs(kotlin.math.sin(i * 0.9f)) + 0.12f * kotlin.math.abs(kotlin.math.sin(i * 2.3f))

    /** Altura mínima (silêncio) e máxima (pico) da barra, em dp; o resto da altura é respiro / halo da agulha. */
    /** Em pé (≥ 40 dp de altura): 6..40 dp; deitado (28 dp): 5..26 dp. */
    const val MIN_BAR_DP = 6f
    const val MIN_BAR_LANDSCAPE_DP = 5f
    const val MAX_BAR_DP = 40f

    /**
     * V7.7 — normalização dinâmica por música: p10 → 0 e p95 → 1, depois `norm^GAMMA`. Calculada UMA vez por onda (fora do
     * desenho; o quadro só lê o resultado).
     */
    fun normalized(peaks: FloatArray): FloatArray {
        val out = FloatArray(peaks.size)
        if (peaks.isEmpty()) return out
        val sorted = peaks.copyOf().also { it.sort() }
        var lo = sorted[((sorted.size - 1) * 0.10f).toInt()]
        var hi = sorted[((sorted.size - 1) * 0.95f).toInt()]
        var gamma = GAMMA
        if (hi - lo < NARROW_SPAN) { lo = sorted.first(); hi = sorted.last(); gamma = GAMMA_NARROW }
        if (!(hi - lo > 1e-3f)) {
            for (i in out.indices) out[i] = neutral(i)
            return out
        }
        val span = hi - lo
        for (i in peaks.indices) {
            val n = ((peaks[i] - lo) / span).coerceIn(0f, 1f)
            out[i] = Math.pow(n.toDouble(), gamma.toDouble()).toFloat()
        }
        return out
    }

    /** Altura da barra (dp) para a fração normalizada, cabendo em [heightDp]. */
    fun barDp(frac: Float, heightDp: Float): Float {
        val min = if (heightDp >= MAX_BAR_DP) MIN_BAR_DP else MIN_BAR_LANDSCAPE_DP
        val max = minOf(MAX_BAR_DP, heightDp - 2f).coerceAtLeast(min)
        val f = if (frac.isFinite()) frac.coerceIn(0f, 1f) else 0f
        return min + (max - min) * f
    }

    /**
     * V7.7.1: as 9 barras a até [NEAR] da agulha pulsam BEM visíveis com a energia do instante (scaleY até 1 + [PULSE_MAX]
     * mais [PULSE_EXTRA_DP]); o resto fica parado.
     */
    const val NEAR = 4
    const val PULSE_MAX = 0.5f
    const val PULSE_EXTRA_DP = 14f
    fun pulseScale(dist: Int, level: Float): Float {
        val d = kotlin.math.abs(dist)
        if (d > NEAR) return 1f
        return 1f + PULSE_MAX * level.coerceIn(0f, 1f) * (1f - d / (NEAR + 1f))
    }

    /** Altura extra (dp) do pulso: 0 fora da janela; até [PULSE_EXTRA_DP] na agulha com energia máxima. */
    fun pulseExtraDp(dist: Int, level: Float): Float {
        val d = kotlin.math.abs(dist)
        if (d > NEAR) return 0f
        return PULSE_EXTRA_DP * level.coerceIn(0f, 1f) * (1f - d / (NEAR + 1f))
    }

    /** V7.7.2: lado ainda não tocado = o mesmo degradê VU esmaecido; [FUTURE_SLATE] = true volta à ardósia #263740. */
    const val FUTURE_ALPHA = 0.25f
    const val FUTURE_SLATE = false

    /** Zonas do medidor IN ([PeakMeterModel]): âmbar a partir de −12 dBFS, vermelho a partir de −3 dBFS (escala −48..0). */
    val AMBER_AT = PeakMeterModel.fraction(PeakMeterModel.AMBER_DB)
    val RED_AT = PeakMeterModel.fraction(PeakMeterModel.RED_DB)
    private const val SOFT = 0.02f

    /**
     * V7.7.2 — paradas (0..1 da altura TOTAL da onda) do degradê espelhado: centro = cor baixa (verde), e a partir do
     * centro as mesmas zonas do medidor IN medidas na meia-altura da maior barra ([MAX_BAR_DP] ou a altura − 2 dp).
     */
    fun vuStops(heightDp: Float, low: Color, mid: Color, high: Color): Array<Pair<Float, Color>> {
        val h = heightDp.coerceAtLeast(8f)
        val half = minOf(MAX_BAR_DP, h - 2f) / h / 2f
        val yRed = 0.5f - half * RED_AT
        val yAmber = 0.5f - half * AMBER_AT
        return arrayOf(
            0f to high, yRed to high, (yRed + SOFT) to mid, yAmber to mid, (yAmber + SOFT) to low,
            (1f - yAmber - SOFT) to low, (1f - yAmber) to mid, (1f - yRed - SOFT) to mid, (1f - yRed) to high, 1f to high
        )
    }

    /** Intervalo do pulso: ~30 fps (não 60–120) para não esquentar o S25; parado = nenhum quadro. */
    const val PULSE_FRAME_MS = 33L

    /**
     * Nível 0..1 de cada uma das [n] fatias: MÉDIA das 3 bandas nos quadros de 10 ms da fatia.
     *
     * V7.7.1 (S25: barras viraram pontinhos): antes era o MÁXIMO da fatia. Cada banda já vem normalizada pelo próprio
     * p99, então em ~4 s de música algum quadro sempre bate 1,0 — todas as fatias saíam 1,0 (o "tijolo plano" da V7.5) e
     * a normalização p10/p95 da V7.7 zerava tudo (só sobravam as pontas redondas de 4 dp). A média segue a densidade real.
     */
    fun peaks(w: WaveBands, durSec: Float, n: Int): FloatArray {
        val out = FloatArray(n)
        if (n <= 0 || durSec <= 0f || w.frames == 0) return out
        val step = durSec.toDouble() / n
        for (i in 0 until n) {
            val a = (i * step / w.hopSec).toInt().coerceIn(0, w.frames - 1)
            val b = ((i + 1) * step / w.hopSec).toInt().coerceIn(a + 1, w.frames)
            var sum = 0L
            for (k in a until b) sum += (w.low[k].toInt() and 0xFF) + (w.mid[k].toInt() and 0xFF) + (w.high[k].toInt() and 0xFF)
            out[i] = sum / (3f * 255f * (b - a))
        }
        return out
    }


    /** Prévia do arrasto: "02:36 • c. 107" (sem mapa: só o tempo). */
    fun previewLabel(sec: Float, bar: Int?): String =
        StageStudioExtensions.formatDuration(sec) + (bar?.let { " • c. $it" } ?: "")

    /** Envelope com ataque rápido e queda suave (por passo do pulso). */
    fun follow(prev: Float, target: Float): Float = prev + (target - prev) * if (target > prev) 0.55f else 0.10f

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
        // o motor atualiza a posição em degraus; entre eles soma o tempo decorrido (1x) para o pulso não travar.
        // V7.7: ~30 fps com delay (antes a cada quadro de vídeo, 60–120 fps) — sem alocação no laço
        var base = pos
        var at = 0L
        while (true) {
            val t = System.nanoTime()
            if (pos != base || at == 0L) { base = pos; at = t }
            p.step(w, base + ((t - at) / 1e9f).coerceAtMost(0.25f))
            kotlinx.coroutines.delay(WaveSeek.PULSE_FRAME_MS)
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
        val peaks = remember(w, n, v.durSec) { w?.let { WaveSeek.normalized(WaveSeek.peaks(it, v.durSec, n)) } }
        val pulse = rememberBandPulse(w, v)
        var drag by remember { mutableFloatStateOf(-1f) }
        // V7.7.2: degradê do medidor IN (cores VU da skin), espelhado e ancorado na altura TOTAL da onda — criado uma vez
        // por tamanho/skin, nunca por quadro
        val pal = StageSkinState.palette
        val hPx = constraints.maxHeight.toFloat()
        val vu = remember(hPx, pal.vuLow, pal.vuMid, pal.vuHigh) {
            Brush.verticalGradient(
                colorStops = *WaveSeek.vuStops(maxHeight.value, pal.vuLow, pal.vuMid, pal.vuHigh), startY = 0f, endY = hPx
            )
        }
        val seek by rememberUpdatedState(va.onSeek)
        val dur = v.durSec
        val shown = if (drag >= 0f) drag else (v.posSec / dur).coerceIn(0f, 1f)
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
            drawWave(peaks, n, shown, pulse.levels, vu)
        }
        if (drag >= 0f) DragPreview(WaveSeek.previewLabel(drag * dur, barProgress(grid, drag * dur)?.first))
    }
}

/**
 * V7.7.2 — barras finas arredondadas centradas na linha média, pintadas com o degradê VU do medidor de entrada [vu]
 * (ancorado na altura total: barra baixa = só o verde do centro; média ganha a faixa âmbar em cima e embaixo; só os
 * picos fortes tocam o vermelho das pontas). Já tocado: 100%; futuro: o mesmo degradê a [WaveSeek.FUTURE_ALPHA] (ou
 * ardósia #263740 com [WaveSeek.FUTURE_SLATE]). Agulha branca de 2 dp com halo branco/ciano pela energia; tocando,
 * só as 9 barras da agulha pulsam (altura sempre limitada ao canvas); parado, nenhum quadro.
 */
private fun DrawScope.drawWave(fracs: FloatArray?, n: Int, frac: Float, bands: FloatArray, vu: Brush) {
    val slot = size.width / n
    val bw = minOf(WaveSeek.BAR_DP.dp.toPx(), slot * 0.8f)
    val cy = size.height / 2f
    val hDp = size.height / density
    val head = (frac * n).toInt()
    val level = ((bands.getOrElse(0) { 0f } + bands.getOrElse(1) { 0f } + bands.getOrElse(2) { 0f }) / 3f).coerceIn(0f, 1f)
    for (i in 0 until n) {
        val f = fracs?.getOrNull(i) ?: 0.3f
        val scale = WaveSeek.pulseScale(i - head, level)
        val h = (WaveSeek.barDp(f, hDp) * scale + WaveSeek.pulseExtraDp(i - head, level)).dp.toPx().coerceAtMost(size.height)
        val played = (i + 0.5f) / n <= frac
        val x = i * slot + slot / 2f
        val top = Offset(x, cy - h / 2f + bw / 2f)
        val bottom = Offset(x, cy + h / 2f - bw / 2f)
        when {
            played || scale > 1.001f -> drawLine(vu, top, bottom, strokeWidth = bw, cap = StrokeCap.Round)
            WaveSeek.FUTURE_SLATE -> drawLine(CockpitTone.Future, top, bottom, strokeWidth = bw, cap = StrokeCap.Round)
            else -> drawLine(vu, top, bottom, strokeWidth = bw, cap = StrokeCap.Round, alpha = WaveSeek.FUTURE_ALPHA)
        }
    }
    val x = size.width * frac
    val halo = 6.dp.toPx()
    drawRect(CockpitTone.Cyan.copy(alpha = 0.22f + 0.3f * level), Offset(x - halo / 2f, 0f), Size(halo, size.height))
    drawRect(Color.White.copy(alpha = 0.18f + 0.25f * level), Offset(x - 2.dp.toPx(), 0f), Size(4.dp.toPx(), size.height))
    drawRect(Color.White, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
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
    /** Deitado: 28 dp (o card de transporte não tem folga — teste de margem de 16 dp). */
    const val COCKPIT_DP = 28
    /** V7.7: em pé a onda ganha altura visual de 44 dp (sobra no Cockpit em pé: 474 de 476 dp). */
    const val COCKPIT_PORTRAIT_DP = 44
    const val MICRO_DP = 4
    const val MICRO_INSET_DP = 18
}
