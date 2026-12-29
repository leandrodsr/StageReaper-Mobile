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
import androidx.compose.foundation.layout.widthIn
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
// ETAPA 5.2: CABINE DE ESTÚDIO RETRO (ABA GRAVAR)
// Só visual: as ações chamam exatamente os mesmos callbacks de antes
// (onToggleRecord com debounce, fontes, estéreo/mono).
// ============================================================================

/** Vermelho-alaranjado quente do letreiro "NO AR" aceso. */
private val OnAirWarm = Color(0xFFFF5A3C)

@Composable
internal fun RecordingBoothCard(
    inputLabel: String,
    inputEnabled: Boolean,
    isInStreamActive: Boolean,
    inputLevelDb: Float,
    isRecording: Boolean,
    recElapsedSec: Int,
    recIncludeInput: Boolean,
    recIncludeVs: Boolean,
    recIncludeClick: Boolean,
    recStereo: Boolean,
    onToggleIncludeInput: () -> Unit,
    onToggleIncludeVs: () -> Unit,
    onToggleIncludeClick: () -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onToggleRecord: () -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (isRecording) AccentRed else BorderSubtle,
        animationSpec = tween(300),
        label = "booth_border"
    )
    val signalLive = inputEnabled && isInStreamActive

    Surface(
        shape = stageShape(16.dp),
        color = CardDark,
        border = BorderStroke(if (isRecording) 2.dp else 1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // v7.2.3: em altura compacta (celular deitado) o letreiro sai e o REC vem antes do visor — sempre à vista
            val compact = StageLayout.recordCompact(LocalStageWindow.current)
            if (compact) RecTransportControl(isRecording = isRecording, onToggleRecord = onToggleRecord)
            else OnAirSign(isRecording = isRecording)

            StudioClockDisplay(
                recElapsedSec = recElapsedSec,
                isRecording = isRecording,
                inputLevelDb = inputLevelDb,
                signalLive = signalLive,
                badgeText = "$inputLabel • ${if (recStereo) "ESTÉREO" else "MONO"}"
            )

            // v7.2.3: REC logo abaixo do visor — sempre à vista, mesmo com o painel do Áudio Mixado (Reverb/Sala) aberto
            if (!compact) RecTransportControl(isRecording = isRecording, onToggleRecord = onToggleRecord)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ConsoleSwitchKey(
                    label = "Estéreo (L/R)",
                    active = recStereo,
                    ledColor = AccentCyan,
                    enabled = !isRecording,
                    onClick = { onToggleStereo(true) },
                    modifier = Modifier.weight(1f)
                )
                ConsoleSwitchKey(
                    label = "Rascunho Mono",
                    active = !recStereo,
                    ledColor = AccentCyan,
                    enabled = !isRecording,
                    onClick = { onToggleStereo(false) },
                    modifier = Modifier.weight(1f)
                )
            }

            // v7.1 (Frente 3): Áudio Puro (padrão) × Áudio Mixado — só no arquivo
            RecordCaptureModeKeys(isRecording = isRecording)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "FONTES NA GRAVAÇÃO (COMBINE LIVREMENTE):",
                    color = TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ConsoleSwitchKey(
                        label = "Entrada",
                        active = recIncludeInput,
                        ledColor = AccentCyan,
                        enabled = !isRecording,
                        onClick = onToggleIncludeInput,
                        modifier = Modifier.weight(1f)
                    )
                    ConsoleSwitchKey(
                        label = "VS",
                        active = recIncludeVs,
                        ledColor = AccentGreen,
                        enabled = !isRecording,
                        onClick = onToggleIncludeVs,
                        modifier = Modifier.weight(1f)
                    )
                    ConsoleSwitchKey(
                        label = "Click",
                        active = recIncludeClick,
                        ledColor = AccentAmber,
                        enabled = !isRecording,
                        onClick = onToggleIncludeClick,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

        }
    }
}

/** Letreiro luminoso com moldura metálica: apagado em espera, aceso e pulsando quando grava. */
@Composable
private fun OnAirSign(isRecording: Boolean) {
    val lit by animateFloatAsState(
        targetValue = if (isRecording) 1f else 0f,
        animationSpec = tween(450),
        label = "on_air_lit"
    )
    val pulse = rememberInfiniteTransition(label = "on_air_pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "on_air_glow"
    )
    val pilot by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "on_air_pilot"
    )
    val intensity = lit * glow
    val textColor = if (isRecording) OnAirWarm.copy(alpha = 0.55f + 0.45f * intensity) else TextSecondary.copy(alpha = 0.38f)

    // Moldura metálica escura (aço escovado) com parafusos nos cantos
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(stageShape(10.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF4A535B), Color(0xFF22282D), Color(0xFF3A4249))
                )
            )
            .drawBehind {
                val r = 2.dp.toPx()
                val inset = 6.dp.toPx()
                listOf(
                    Offset(inset, inset),
                    Offset(size.width - inset, inset),
                    Offset(inset, size.height - inset),
                    Offset(size.width - inset, size.height - inset)
                ).forEach { c ->
                    drawCircle(Color(0xFF14181B), radius = r + 0.8.dp.toPx(), center = c)
                    drawCircle(Color(0xFF8C969E), radius = r, center = c)
                }
            }
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        // Vidro do letreiro com brilho quente atrás do texto
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(stageShape(6.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF120A08),
                            if (isRecording) Color(0xFF2A0D08) else Color(0xFF0E1114)
                        )
                    )
                )
                .drawBehind {
                    if (intensity > 0.01f) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(OnAirWarm.copy(alpha = 0.45f * intensity), Color.Transparent),
                                center = center,
                                radius = size.width * 0.55f
                            )
                        )
                    }
                }
                .border(1.dp, Color.Black.copy(alpha = 0.6f), stageShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                PilotLight(on = isRecording, level = pilot)
                Text(
                    text = if (isRecording) "NO AR • GRAVANDO" else "ESTÚDIO PRONTO",
                    color = textColor,
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    letterSpacing = 3.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                PilotLight(on = isRecording, level = pilot)
            }
        }
    }
}

@Composable
private fun PilotLight(on: Boolean, level: Float) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val r = size.minDimension / 2f
        if (on) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(OnAirWarm.copy(alpha = 0.6f * level), Color.Transparent),
                    center = center,
                    radius = r * 1.6f
                ),
                radius = r * 1.6f
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (on) {
                    listOf(Color(0xFFFFD0B8), OnAirWarm.copy(alpha = 0.6f + 0.4f * level), Color(0xFF5A1608))
                } else {
                    listOf(Color(0xFF4A3530), Color(0xFF2A1C19), Color(0xFF140D0C))
                },
                center = center,
                radius = r * 0.8f
            ),
            radius = r * 0.8f
        )
    }
}

/** Visor digital (estilo 7 segmentos com "fantasma") + VU por LEDs com pico retido. */
@Composable
private fun StudioClockDisplay(
    recElapsedSec: Int,
    isRecording: Boolean,
    inputLevelDb: Float,
    signalLive: Boolean,
    badgeText: String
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(stageShape(12.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF05080A), Color(0xFF0A0F12))))
            .border(1.dp, BorderSubtle, stageShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StudioClockDigits(clock, clockColor)
        Spacer(modifier = Modifier.height(8.dp))
        StudioLevelLabels(signalLive, inputLevelDb)
        Spacer(modifier = Modifier.height(6.dp))
        LedVuBar(level = level, peak = if (signalLive) peak else 0f)
        Spacer(modifier = Modifier.height(4.dp))
        StudioScaleLabels(badgeText, isRecording)
    }
}

@Composable
private fun StudioLevelLabels(signalLive: Boolean, inputLevelDb: Float) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("NÍVEL DE ENTRADA", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            text = if (signalLive) String.format(Locale.US, "%.1f dB", inputLevelDb) else "ENTRADA OFF",
            color = when {
                !signalLive -> TextSecondary.copy(alpha = 0.6f)
                inputLevelDb > -3f -> StageSkinState.palette.vuHigh
                inputLevelDb > -12f -> StageSkinState.palette.vuMid
                else -> StageSkinState.palette.vuLow
            },
            fontSize = 10.sp,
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
        Text("-60", color = TextSecondary.copy(alpha = 0.6f), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
        Text(
            text = badgeText,
            color = if (isRecording) AccentRed else AccentGreen,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)
        )
        Text("0 dB", color = TextSecondary.copy(alpha = 0.6f), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun StudioClockDigits(clock: String, clockColor: Color) {
    Box(contentAlignment = Alignment.Center) {
        Text(
            text = "88:88:88",
            color = clockColor.copy(alpha = 0.07f),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 38.sp,
            maxLines = 1
        )
        Text(
            text = clock,
            color = clockColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 38.sp,
            maxLines = 1,
            modifier = Modifier.drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(clockColor.copy(alpha = 0.14f), Color.Transparent),
                        center = center,
                        radius = size.width * 0.6f
                    )
                )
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
 * anel externo girando e pulsando enquanto grava e troca suave REC ↔ PARAR E SALVAR WAV.
 */
@Composable
private fun RecTransportControl(isRecording: Boolean, onToggleRecord: () -> Unit) {
    val safeToggleRecord = rememberDebouncedAction(400L, onToggleRecord)
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 26.dp else 44.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "rec_transport_inner"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 6.dp else 22.dp,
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
        targetValue = if (isRecording) AccentRed else AccentRed.copy(alpha = 0.55f),
        animationSpec = tween(300),
        label = "rec_transport_ring_color"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.size(92.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val base = 38.dp.toPx()
                if (isRecording) {
                    drawCircle(
                        color = AccentRed.copy(alpha = 0.5f * (1f - breath)),
                        radius = base + breath * 7.dp.toPx(),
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
                    drawCircle(color = ringColor, radius = base, style = Stroke(width = 2.dp.toPx()))
                }
            }
            Box(
                modifier = Modifier
                    .size(68.dp)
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
                    .padding(6.dp),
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

        Crossfade(
            targetState = isRecording,
            animationSpec = tween(260),
            label = "rec_transport_label",
            modifier = Modifier.weight(1f)
        ) { recording ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (recording) "PARAR E SALVAR WAV" else "GRAVAR AGORA (REC)",
                    color = if (recording) AccentRed else TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (recording) "Toque no botão para encerrar e salvar o arquivo" else "Toque no botão vermelho para entrar no ar",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 2
                )
            }
        }
    }
}

/** V7.5 — tira de 1 linha do Gravar (o topo global some nesta aba): IN, medidor com CLIP retido e °C. */
@Composable
internal fun GravarStatusStrip(inputLabel: String, inputEnabled: Boolean, isInStreamActive: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(CardDark).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(gravarInLabel(inputLabel, inputEnabled), color = if (inputEnabled) AccentCyan else AccentAmber, fontSize = 11.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
        InputSignalPeakMeter(inputEnabled, isInStreamActive, Modifier.weight(1f), compact = true)
        TempPill()
    }
}

/** "IN: USB Momix" / "IN: OFF" (nunca gravar com a entrada desligada sem ver). */
internal fun gravarInLabel(inputLabel: String, inputEnabled: Boolean): String =
    if (!inputEnabled) "IN: OFF" else "IN: " + StageRegistry.shortName(inputLabel)
