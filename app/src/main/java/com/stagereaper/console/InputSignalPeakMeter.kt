package com.stagereaper.console

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.max

/**
 * V7.5 — modelo do medidor de pico da entrada (Kotlin puro, testado na JVM), no padrão dos consoles e DAWs:
 * ataque instantâneo, retorno suave, marca de pico (Peak Hold) por [HOLD_MS] e depois caindo devagar, e LED CLIP que
 * acende em ≥ [CLIP_DB] dBFS e fica aceso [CLIP_LATCH_MS] (ou até o toque) — o mesmo papel do LED da interface USB.
 */
internal class PeakMeterModel {
    var levelDb: Float = FLOOR_DB
        private set
    var peakDb: Float = FLOOR_DB
        private set
    private var peakAtMs = 0L
    private var lastMs = 0L
    private var clipUntilMs = 0L

    fun update(db: Float, nowMs: Long) {
        val v = if (db.isNaN()) FLOOR_DB else db.coerceIn(FLOOR_DB, 0f)
        val dt = if (lastMs == 0L) 0f else ((nowMs - lastMs).coerceAtLeast(0L) / 1000f)
        lastMs = nowMs
        levelDb = if (v >= levelDb) v else max(v, levelDb - RELEASE_DB_PER_S * dt)
        if (v >= peakDb) {
            peakDb = v
            peakAtMs = nowMs
        } else if (nowMs - peakAtMs >= HOLD_MS) {
            peakDb = max(levelDb, peakDb - PEAK_FALL_DB_PER_S * dt)
        }
        if (db >= CLIP_DB) clipUntilMs = nowMs + CLIP_LATCH_MS
    }

    fun clipActive(nowMs: Long): Boolean = nowMs < clipUntilMs

    /** Toque no LED: apaga o CLIP na hora (o pico também volta ao nível atual). */
    fun clearClip() {
        clipUntilMs = 0L
        peakDb = levelDb
    }

    companion object {
        const val FLOOR_DB = -48f
        const val AMBER_DB = -12f
        const val RED_DB = -3f
        const val CLIP_DB = -0.5f
        const val HOLD_MS = 1500L
        const val CLIP_LATCH_MS = 4000L
        const val RELEASE_DB_PER_S = 26f
        const val PEAK_FALL_DB_PER_S = 12f

        /** 0 = verde (−48 a −12 dB), 1 = âmbar (−12 a −3 dB), 2 = vermelho (≥ −3 dB até 0 dBFS). */
        fun zone(db: Float): Int = when {
            db >= RED_DB -> 2
            db >= AMBER_DB -> 1
            else -> 0
        }

        /** Posição na barra (0..1) numa escala linear em dB de −48 a 0 dBFS. */
        fun fraction(db: Float): Float = ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)

        /** Zona (0 verde, 1 âmbar, 2 vermelho) da posição [f] 0..1 da régua. */
        fun zoneAt(f: Float): Int = when {
            f >= fraction(RED_DB) -> 2
            f >= fraction(AMBER_DB) -> 1
            else -> 0
        }

        /** Quantos LEDs cabem em [widthPx] com passo [stepPx] (LED + vão). */
        fun ledCount(widthPx: Float, stepPx: Float): Int = if (stepPx <= 0f) 0 else (widthPx / stepPx).toInt()

        /** Leitura numérica: "-14 dB", "-3 dB", "CLIP!"; abaixo do piso "-∞". */
        fun readout(db: Float, clip: Boolean): String = when {
            clip -> "CLIP!"
            db <= FLOOR_DB -> "-∞ dB"
            else -> String.format(Locale.US, "%.0f dB", db)
        }
    }
}

// V7.5: cores do medidor pela skin ativa (seletor 🎨): faixas VU da paleta
private val MeterGreen: Color get() = StageSkinState.palette.vuLow
private val MeterAmber: Color get() = StageSkinState.palette.vuMid
private val MeterRed: Color get() = StageSkinState.palette.vuHigh

private fun zoneColor(zone: Int): Color = when (zone) {
    2 -> MeterRed
    1 -> MeterAmber
    else -> MeterGreen
}

/**
 * V7.5 — medidor de sinal de alta visibilidade da entrada (10–12 dp), sempre visível no cabeçalho, com leitura em
 * dBFS tabular (os números não tremem), Peak Hold de 1,5 s e LED CLIP com 4 s de retenção (toque apaga).
 */
@Composable
internal fun InputSignalPeakMeter(
    enabled: Boolean, active: Boolean, modifier: Modifier = Modifier, barHeight: Dp = 12.dp, compact: Boolean = false
) {
    val model = remember { PeakMeterModel() }
    var level by remember { mutableFloatStateOf(PeakMeterModel.FLOOR_DB) }
    var peak by remember { mutableFloatStateOf(PeakMeterModel.FLOOR_DB) }
    var clip by remember { mutableStateOf(false) }
    val live = enabled && active
    LaunchedEffect(live) {
        if (!live) {
            level = PeakMeterModel.FLOOR_DB
            peak = PeakMeterModel.FLOOR_DB
            clip = false
            return@LaunchedEffect
        }
        while (true) {
            val now = withFrameMillis { it }
            model.update(readInputDb(), now)
            level = model.levelDb
            peak = model.peakDb
            clip = model.clipActive(now)
        }
    }
    // V7.5: [compact] = régua do cabeçalho em pé (leitura e LED mais estreitos; o medidor padrão das outras telas não muda)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
        MeterBar(level, peak, live, barHeight, Modifier.weight(1f))
        MeterReadout(level, clip, live, compact)
        ClipLed(clip, compact) { model.clearClip(); clip = false; peak = model.peakDb }
    }
}

private fun readInputDb(): Float =
    if (NativeAudioBridge.isLoaded) runCatching { NativeAudioBridge.getInputLevelDb() }.getOrDefault(PeakMeterModel.FLOOR_DB)
    else PeakMeterModel.FLOOR_DB

@Composable
private fun MeterBar(level: Float, peak: Float, live: Boolean, barHeight: Dp, modifier: Modifier) {
    Canvas(modifier.height(barHeight)) { drawLeds(level, peak, live) }
}

/** V7.5 — LEDs segmentados (3 dp + 1,5 dp de vão): aceso pela zona da posição, apagado bem fosco, Peak Hold em 1 LED. */
private fun DrawScope.drawLeds(level: Float, peak: Float, live: Boolean) {
    val seg = 3.dp.toPx()
    val gap = 1.5.dp.toPx()
    val n = PeakMeterModel.ledCount(size.width, seg + gap)
    if (n <= 0) return
    val w = (size.width - gap * (n - 1)) / n
    val litTo = if (live) PeakMeterModel.fraction(level) else 0f
    val peakLed = if (live && peak > PeakMeterModel.FLOOR_DB) ((PeakMeterModel.fraction(peak) * n).toInt() - 1).coerceIn(0, n - 1) else -1
    val r = CornerRadius(w / 2f)
    for (i in 0 until n) {
        val center = (i + 0.5f) / n
        val c = zoneColor(PeakMeterModel.zoneAt(center))
        val a = when {
            i == peakLed -> 1f
            center <= litTo -> 0.95f
            live -> 0.14f
            else -> 0.07f
        }
        drawRoundRect(c.copy(alpha = a), Offset(i * (w + gap), 0f), Size(w, size.height), r)
    }
}

@Composable
private fun MeterReadout(level: Float, clip: Boolean, live: Boolean, compact: Boolean) {
    Text(
        if (live) PeakMeterModel.readout(level, clip) else "--",
        color = when {
            !live -> TextSecondary
            clip -> MeterRed
            else -> zoneColor(PeakMeterModel.zone(level))
        },
        fontSize = if (compact && live) 10.sp else 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, style = TabularNums,
        textAlign = TextAlign.End, modifier = Modifier.widthIn(min = if (compact) 36.dp else 44.dp)
    )
}

@Composable
private fun ClipLed(clip: Boolean, compact: Boolean, onClear: () -> Unit) {
    // LED redondo + rótulo; toque apaga a retenção
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.clip(CircleShape).stagePress(enabled = clip, onClick = onClear).padding(horizontal = 2.dp, vertical = 2.dp)
    ) {
        Box(Modifier.size(if (compact) 9.dp else 10.dp).clip(CircleShape).background(if (clip) MeterRed else MeterRed.copy(alpha = 0.22f)))
        Text("CLIP", color = if (clip) MeterRed else TextSecondary.copy(alpha = 0.7f), fontSize = if (compact) 9.sp else 10.sp,
            fontWeight = FontWeight.Black, maxLines = 1)
    }
}
