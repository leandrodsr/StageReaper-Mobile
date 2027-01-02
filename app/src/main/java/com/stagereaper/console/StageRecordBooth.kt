package com.stagereaper.console

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

// ============================================================================
// v7.8e: CABINE DA ABA GRAVAR — cabeçalho fino, relógio + medidor, FONTES, REC e formato, na mesma ordem
// em pé e deitado e sem rolar. As ações são os mesmos callbacks de antes.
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
    activeSongTitle: String?,
    onToggleIncludeInput: () -> Unit,
    onToggleIncludeVs: () -> Unit,
    onToggleIncludeClick: () -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onToggleRecord: () -> Unit
) {
    val compact = StageLayout.recordCompact(LocalStageWindow.current)
    val shownSec = RecBooth.shownSec(isRecording, recElapsedSec)
    val badge = "$inputLabel • ${if (recStereo) "ESTÉREO" else "MONO"}"
    Surface(
        shape = stageShape(14.dp), color = CardDark, modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.5.dp, if (isRecording) AccentRed else BorderSubtle)
    ) {
        Column(Modifier.fillMaxWidth().padding(RecBooth.PAD_DP.dp), verticalArrangement = Arrangement.spacedBy(RecBooth.gapDp(compact).dp)) {
            RecHeaderLine(isRecording, recElapsedSec, activeSongTitle, compact)
            StudioClockDisplay(shownSec, isRecording, inputLevelDb, inputEnabled && isInStreamActive, badge, compact)
            RecSourcesRow(sources, isRecording, onToggleIncludeInput, onToggleIncludeVs, onToggleIncludeClick)
            RecTransportControl(isRecording, compact, RecBooth.recHint(isRecording, sources.input, inputEnabled), onToggleRecord)
            RecordFormatBlock(isRecording, recStereo, onToggleStereo)
        }
    }
}

/** "● Pronto para gravar · 48,2 GB livres · YMCA"; gravando, o ponto fica vermelho e pisca. */
@Composable
private fun RecHeaderLine(isRecording: Boolean, elapsedSec: Int, song: String?, compact: Boolean) {
    val context = LocalContext.current
    // o espaço muda devagar: relê ao começar/parar e a cada 15 s de gravação
    val free = remember(isRecording, elapsedSec / 15) { (context.getExternalFilesDir(null) ?: context.filesDir).usableSpace }
    val low = RecBooth.lowSpace(free)
    val dot = if (isRecording) AccentRed.copy(alpha = if (elapsedSec % 2 == 0) 1f else 0.45f) else if (low) AccentAmber else AccentGreen
    val color = if (isRecording) AccentRed else if (low) AccentAmber else TextPrimary
    Column(Modifier.fillMaxWidth().height(RecBooth.headDp(compact).dp), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(7.dp))
            Text(RecBooth.header(isRecording, free, if (compact) song else null), color = color, fontSize = 12.sp,
                lineHeight = RecBooth.HEAD_LINE_SP.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!compact) Text(song?.trim()?.ifEmpty { null } ?: "Nenhuma música no Palco", color = TextSecondary, fontSize = 13.sp,
            lineHeight = RecBooth.SONG_LINE_SP.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun RecSourcesRow(s: RecSources, isRecording: Boolean, onInput: () -> Unit, onVs: () -> Unit, onClick: () -> Unit) {
    val warning = RecBooth.sourceWarning(s.input, s.vs, s.click, s.vsLoaded)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("FONTES", color = TextSecondary, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            ConsoleSwitchKey("Entrada", s.input, StageTrackColors.INPUT, !isRecording, onInput, Modifier.weight(1.25f))
            ConsoleSwitchKey("VS", s.vs, if (s.vs && !s.vsLoaded) AccentAmber else StageTrackColors.VS, !isRecording, onVs, Modifier.weight(0.9f))
            ConsoleSwitchKey("Click", s.click, StageTrackColors.CLICK, !isRecording, onClick, Modifier.weight(1f))
        }
        if (warning != null) Text("⚠ $warning", color = AccentAmber, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        else if (s.vs) VsMismatchNotice()
    }
}

/** Visor digital (estilo 7 segmentos com "fantasma") + VU por LEDs com pico retido. */
@Composable
private fun StudioClockDisplay(
    recElapsedSec: Int,
    isRecording: Boolean,
    inputLevelDb: Float,
    signalLive: Boolean,
    badgeText: String,
    compact: Boolean
) {
    val hours = recElapsedSec / 3600
    val mins = (recElapsedSec % 3600) / 60
    val secs = recElapsedSec % 60
    val clock = String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    val clockColor by animateColorAsState(
        targetValue = if (isRecording) AccentRed else AccentCyan,
        animationSpec = tween(300),
        label = "booth_clock_color"
    )

    val target = if (signalLive) ((inputLevelDb + 60f) / 60f).coerceIn(0f, 1f) else 0f
    val level by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 70, easing = LinearEasing),
        label = "booth_vu_level"
    )
    // Pico retido que desce devagar (como um VU de mesa)
    var peak by remember { mutableFloatStateOf(0f) }
    val latestTarget by rememberUpdatedState(target)
    LaunchedEffect(Unit) {
        while (true) {
            peak = maxOf(latestTarget, peak - 0.012f).coerceIn(0f, 1f)
            delay(40L)
        }
    }

    // altura fixa: nada se mexe quando o sinal aparece ou a gravação começa
    val panel = Modifier.fillMaxWidth().height(RecBooth.clockDp(compact).dp).clip(stageShape(12.dp))
        .background(Brush.verticalGradient(listOf(Color(0xFF05080A), Color(0xFF0A0F12))))
        .border(1.dp, BorderSubtle, stageShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 7.dp)
    val scale: @Composable () -> Unit = {
        StudioLevelLabels(signalLive, inputLevelDb)
        LedVuBar(level = level, peak = if (signalLive) peak else 0f)
        StudioScaleLabels(badgeText, isRecording)
    }
    // v7.8c-ui: deitado, relógio à esquerda e régua à direita: metade da altura, e a legenda não fica mais abaixo da dobra
    if (compact) Row(panel, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioClockDigits(clock, clockColor, 26)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { scale() }
    } else Column(panel, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        StudioClockDigits(clock, clockColor, 38)
        scale()
    }
}

@Composable
private fun StudioLevelLabels(signalLive: Boolean, inputLevelDb: Float) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("NÍVEL DE ENTRADA", color = TextSecondary, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        // sem sinal o rótulo some: o "IN: OFF" do cabeçalho já diz isso
        if (signalLive) Text(
            text = String.format(Locale.US, "%.1f dB", inputLevelDb),
            color = when {
                inputLevelDb > -3f -> StageSkinState.palette.vuHigh
                inputLevelDb > -12f -> StageSkinState.palette.vuMid
                else -> StageSkinState.palette.vuLow
            },
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}

@Composable
private fun StudioScaleLabels(badgeText: String, isRecording: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("-60", color = TextSecondary, fontSize = 9.sp, lineHeight = 13.sp, fontFamily = FontFamily.Monospace)
        Text(
            text = badgeText,
            color = if (isRecording) AccentRed else TextPrimary,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)
        )
        Text("0 dB", color = TextSecondary, fontSize = 9.sp, lineHeight = 13.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun StudioClockDigits(clock: String, clockColor: Color, sizeSp: Int) {
    Box(contentAlignment = Alignment.Center) {
        Text(
            text = "88:88:88",
            color = clockColor.copy(alpha = 0.07f),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            fontSize = sizeSp.sp,
            lineHeight = (sizeSp * 1.15f).sp,
            maxLines = 1
        )
        Text(
            text = clock,
            color = clockColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            fontSize = sizeSp.sp,
            lineHeight = (sizeSp * 1.15f).sp,
            maxLines = 1,
            modifier = Modifier.drawBehind {
                // o brilho termina dentro do próprio círculo: o retângulo de antes deixava uma borda visível
                val r = size.width * 0.5f
                drawCircle(Brush.radialGradient(listOf(clockColor.copy(alpha = 0.16f), Color.Transparent), center, r), r)
            }
        )
    }
}

/** Régua de LEDs com brilho nos acesos (cores da skin) e marcador de pico. */
@Composable
private fun LedVuBar(level: Float, peak: Float) {
    val palette = StageSkinState.palette
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
    ) {
        val segments = 32
        val gap = 2.dp.toPx()
        val segW = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(1f)
        val lit = (level * segments).toInt()
        val peakIdx = (peak * segments).toInt().coerceIn(0, segments - 1)
        for (i in 0 until segments) {
            val pos = (i + 1).toFloat() / segments
            val base = when {
                pos > 0.95f -> palette.vuHigh
                pos > 0.80f -> palette.vuMid
                else -> palette.vuLow
            }
            val x = i * (segW + gap)
            val on = i < lit
            if (on) {
                drawRoundRect(
                    color = base.copy(alpha = 0.28f),
                    topLeft = Offset(x - 1.dp.toPx(), -2.dp.toPx()),
                    size = Size(segW + 2.dp.toPx(), size.height + 4.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
            }
            drawRoundRect(
                color = when {
                    on -> base
                    peak > 0.02f && i == peakIdx -> base.copy(alpha = 0.9f)
                    else -> base.copy(alpha = 0.12f)
                },
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(1.5.dp.toPx())
            )
        }
    }
}

/** Chave de console: LED indicador + rótulo; cor, LED e "afundar" animados ao alternar. */
@Composable
internal fun ConsoleSwitchKey(
    label: String,
    active: Boolean,
    ledColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val ledAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(220),
        label = "key_led"
    )
    val stroke by animateColorAsState(
        targetValue = if (active) ledColor else BorderSubtle,
        animationSpec = tween(220),
        label = "key_border"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            !enabled && !active -> TextSecondary.copy(alpha = 0.5f)
            active -> ledColor
            else -> TextPrimary
        },
        animationSpec = tween(220),
        label = "key_text"
    )
    val shape = stageShape(8.dp)
    Row(
        modifier = modifier
            .height(44.dp)
            .pressScale(interaction, 0.95f)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = if (active) {
                        listOf(ledColor.copy(alpha = 0.10f), ledColor.copy(alpha = 0.22f))
                    } else {
                        listOf(CardElevated, CardDark)
                    }
                )
            )
            .border(1.dp, stroke, shape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(10.dp)) {
            val r = size.minDimension / 2f
            if (ledAlpha > 0.01f) {
                drawCircle(ledColor.copy(alpha = 0.35f * ledAlpha), radius = r * 1.5f)
            }
            drawCircle(Color.Black.copy(alpha = 0.6f), radius = r)
            drawCircle(ledColor.copy(alpha = 0.15f + 0.85f * ledAlpha), radius = r * 0.75f)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Transporte central: botão circular grande com física de clique (mola + háptico),
 * anel externo girando e pulsando enquanto grava e troca suave REC ↔ PARAR E SALVAR.
 */
@Composable
private fun RecTransportControl(isRecording: Boolean, compact: Boolean, hint: String, onToggleRecord: () -> Unit) {
    val safeToggleRecord = rememberDebouncedAction(400L, onToggleRecord)
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 22.dp else 38.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "rec_transport_inner"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 6.dp else 19.dp,
        animationSpec = tween(240),
        label = "rec_transport_corner"
    )
    val ring = rememberInfiniteTransition(label = "rec_transport_ring")
    val spin by ring.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "rec_transport_spin"
    )
    val breath by ring.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Restart),
        label = "rec_transport_breath"
    )
    val ringColor by animateColorAsState(
        targetValue = if (isRecording) AccentRed else AccentRed.copy(alpha = 0.85f),
        animationSpec = tween(300),
        label = "rec_transport_ring_color"
    )

    RecTransportFrame(isRecording, compact, hint) {
        Box(
            modifier = Modifier.size(RecBooth.ringDp(compact).dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val base = 32.dp.toPx()
                if (isRecording) {
                    drawCircle(
                        color = AccentRed.copy(alpha = 0.5f * (1f - breath)),
                        radius = base + breath * 5.dp.toPx(),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    rotate(degrees = spin) {
                        for (k in 0 until 12) {
                            drawArc(
                                color = AccentRed.copy(alpha = if (k % 3 == 0) 1f else 0.45f),
                                startAngle = k * 30f,
                                sweepAngle = 16f,
                                useCenter = false,
                                topLeft = Offset(center.x - base, center.y - base),
                                size = Size(base * 2f, base * 2f),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                    }
                } else {
                    drawCircle(color = ringColor, radius = base, style = Stroke(width = 3.dp.toPx()))
                }
            }
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .pressScale(interaction, 0.86f)
                    .drawBehind {
                        drawCircle(Color.Black.copy(alpha = 0.45f), radius = size.minDimension / 2f + 2.dp.toPx())
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF3A4249), Color(0xFF15191C))
                        )
                    )
                    .border(2.dp, if (isRecording) AccentRed else Color(0xFF8C969E), CircleShape)
                    .clickable(interactionSource = interaction, indication = null) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        safeToggleRecord()
                    }
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(innerSize)
                        .clip(RoundedCornerShape(innerCorner))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFFFF7A66), AccentRed, Color(0xFF8A1A12))
                            )
                        )
                )
            }
        }
    }
}

/** O REC no meio do card: em pé com o rótulo embaixo, deitado com ele ao lado. A linha da dica tem lugar fixo. */
@Composable
private fun RecTransportFrame(isRecording: Boolean, compact: Boolean, hint: String, button: @Composable () -> Unit) {
    val frame = Modifier.fillMaxWidth().height(RecBooth.recDp(compact).dp)
    if (compact) Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
        button()
        RecTransportLabel(isRecording, hint, Alignment.Start)
    } else Column(frame, horizontalAlignment = Alignment.CenterHorizontally) {
        button()
        RecTransportLabel(isRecording, hint, Alignment.CenterHorizontally)
    }
}

@Composable
private fun RecTransportLabel(recording: Boolean, hint: String, align: Alignment.Horizontal) {
    Column(horizontalAlignment = align) {
        Text(if (recording) "PARAR E SALVAR" else "GRAVAR (REC)", color = if (recording) AccentRed else TextPrimary,
            fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, lineHeight = RecBooth.LABEL_LINE_SP.sp, maxLines = 1, softWrap = false)
        Text(hint, color = TextSecondary, fontSize = 11.sp, lineHeight = RecBooth.HINT_LINE_SP.sp, maxLines = 1, softWrap = false)
    }
}
