package com.stagereaper.console

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.5 — regras puras das cápsulas (testadas na JVM). */
internal object CapsuleSpec {
    /** Trilho e bolinha do fader (visual One UI) e a área de toque invisível. */
    const val TRACK_DP = 8f
    const val KNOB_DP = 22f
    const val TOUCH_DP = 44f

    /** Rótulos: desligado mostra a ação; ligado mostra como parar. */
    fun clickLabel(playing: Boolean): String = if (playing) "■ PARAR" else "CLICK"
    fun vsLabel(playing: Boolean, short: Boolean): String = when {
        playing -> "❚❚ PAUSAR"
        short -> "▶ VS"
        else -> "▶ TOCAR VS"
    }

    /** TAP mostra o BPM calculado por 1 s ("TAP 165"). */
    fun tapLabel(bpm: Float?): String = if (bpm == null) "TAP" else "TAP " + Math.round(bpm)

    /** Valor 0..1 do fader para o dedo em [x] num trilho de [width] px com bolinha de raio [r] px. */
    fun faderValue(x: Float, width: Float, r: Float): Float {
        val span = width - 2 * r
        if (span <= 0f) return 0f
        return ((x - r) / span).coerceIn(0f, 1f)
    }

    /**
     * v7.8c-ui: o Mixer vai até 130% e este fader até 100%. Com o volume acima de 100% a bolinha fica no fim do trilho; um toque
     * não muda nada (antes derrubava o volume na hora) e o arrasto parte de 100%: só baixa quando o dedo anda para a esquerda.
     */
    fun tapValue(current: Float, x: Float, width: Float, r: Float): Float = if (current > 1f) current else faderValue(x, width, r)

    fun dragValue(start: Float, startX: Float, x: Float, width: Float, r: Float): Float {
        if (start <= 1f) return faderValue(x, width, r)
        val span = width - 2 * r
        val moved = if (span > 0f) (x - startX) / span else 0f
        return if (moved >= 0f) start else (1f + moved).coerceAtLeast(0f)
    }
}

private val CapsuleShape = RoundedCornerShape(percent = 50)

/**
 * Disparo em cápsula: DESLIGADO = fundo escuro fosco com contorno discreto da cor; LIGADO = cor viva cheia com o rótulo de
 * parada. [beatOne] acende só o contorno no Tempo 1 (sem escala: não pisca o layout). [progress] desenha o fio de progresso
 * na base (VS tocando). Vibração firme a cada toque.
 */
@Composable
internal fun CapsuleFire(
    label: String, accent: Color, on: Boolean, enabled: Boolean, beatOne: Boolean, progress: Float?, fontSize: Int,
    modifier: Modifier, onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val fill by animateColorAsState(if (on && enabled) accent else CardElevated.copy(alpha = 0.55f), tween(160), label = "capsula")
    val ring by animateFloatAsState(if (beatOne) 1f else 0f, tween(if (beatOne) 40 else 260), label = "tempo1")
    val edge = if (on) TextPrimary.copy(alpha = 0.25f + 0.65f * ring) else accent.copy(alpha = if (enabled) 0.45f else 0.15f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.clip(CapsuleShape).background(fill).drawProgress(progress)
            .border((1f + ring).dp, edge, CapsuleShape)
            .stagePress(enabled = enabled, haptic = false) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(horizontal = 8.dp)
    ) {
        Text(label, color = capsuleText(on, enabled, accent), fontSize = fontSize.sp, fontWeight = FontWeight.Black, maxLines = 1,
            softWrap = false)
    }
}

private fun capsuleText(on: Boolean, enabled: Boolean, accent: Color): Color = when {
    !enabled -> TextSecondary.copy(alpha = 0.6f)
    on -> BgDark
    else -> accent
}

/** Fio de progresso de 3 dp na base da cápsula (só desenho). */
private fun Modifier.drawProgress(progress: Float?): Modifier = if (progress == null) this else drawWithContent {
    drawContent()
    val h = 3.dp.toPx()
    drawRect(BgDark.copy(alpha = 0.35f), Offset(0f, size.height - h), Size(size.width, h))
    drawRect(BgDark.copy(alpha = 0.85f), Offset(0f, size.height - h), Size(size.width * progress.coerceIn(0f, 1f), h))
}

/**
 * Fader em cápsula (Canvas): trilho de 8 dp, bolinha de 22 dp, área de toque invisível de 44 dp com arrasto horizontal
 * firme e toque direto; semântica de faixa (TalkBack lê e ajusta a porcentagem).
 */
@Composable
internal fun CapsuleFader(label: String, value: Float, accent: Color, onChange: (Float) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(label, color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Text(FaderBlocks.percent(value), color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, style = TabularNums)
        }
        FaderTrack(label, value, accent, onChange)
    }
}

@Composable
private fun FaderTrack(label: String, value: Float, accent: Color, onChange: (Float) -> Unit) {
    val set by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(value)
    val track = CardElevated
    val knob = TextPrimary
    Canvas(
        Modifier.fillMaxWidth().height(CapsuleSpec.TOUCH_DP.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                setProgress { set(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) {
                val r = CapsuleSpec.KNOB_DP.dp.toPx() / 2f
                detectTapGestures { set(CapsuleSpec.tapValue(now, it.x, size.width.toFloat(), r)) }
            }
            .pointerInput(Unit) {
                val r = CapsuleSpec.KNOB_DP.dp.toPx() / 2f
                var from = 0f
                var fromX = 0f
                detectHorizontalDragGestures(onDragStart = {
                    from = now
                    fromX = it.x
                    set(CapsuleSpec.dragValue(from, fromX, it.x, size.width.toFloat(), r))
                }) { ch, _ ->
                    ch.consume()
                    set(CapsuleSpec.dragValue(from, fromX, ch.position.x, size.width.toFloat(), r))
                }
            }
    ) {
        val r = CapsuleSpec.KNOB_DP.dp.toPx() / 2f
        val th = CapsuleSpec.TRACK_DP.dp.toPx()
        val cy = size.height / 2f
        val x = r + (size.width - 2 * r) * value.coerceIn(0f, 1f)
        drawRoundRect(track, Offset(0f, cy - th / 2), Size(size.width, th), CornerRadius(th / 2))
        drawRoundRect(accent, Offset(0f, cy - th / 2), Size(x, th), CornerRadius(th / 2))
        drawCircle(BgDark.copy(alpha = 0.45f), r + 1.5f, Offset(x, cy + 1f))
        drawCircle(knob, r, Offset(x, cy))
        drawCircle(accent, r * 0.36f, Offset(x, cy))
    }
}
