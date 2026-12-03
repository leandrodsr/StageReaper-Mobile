package com.stagereaper.console

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MixerTab(
    hwStatus: HardwareRouteStatus,
    compGrDb: Float,
    masterVolume: Float,
    vsVolume: Float,
    vsRouting: Int,
    clickVolume: Float,
    clickRouting: Int,
    activePreset: String,
    inputGainDb: Float,
    eqLowDb: Float,
    eqMidDb: Float,
    eqHighDb: Float,
    hpfEnabled: Boolean,
    gateEnabled: Boolean,
    compEnabled: Boolean,
    limiterEnabled: Boolean,
    onChangeMasterVolume: (Float) -> Unit,
    onChangeVsVolume: (Float) -> Unit,
    onChangeVsRouting: (Int) -> Unit,
    onChangeClickVolume: (Float) -> Unit,
    onChangeClickRouting: (Int) -> Unit,
    onSelectPreset: (String) -> Unit,
    onChangeInputGain: (Float) -> Unit,
    onChangeEq: (Float, Float, Float) -> Unit,
    onChangeDynamics: (Boolean, Boolean, Boolean, Boolean) -> Unit
) {
    // Etapa 4 (UI): retrato = coluna única; paisagem = Canais VS/Click à esquerda e Entrada/EQ/Presets à direita.
    AdaptivePaneLayout(
        left = {
            ConsoleCard {
                Text(
                    text = "SAÍDA DO APP (CABO Y / FONE)",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    text = "Monitoramento direto feito pela ${hwStatus.outputLabel}. Ajuste aqui o que sai do celular:",
                    color = TextSecondary,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                MixerSliderRow(
                    label = "Master Saída",
                    valueText = "${(masterVolume * 100).toInt()}%",
                    value = masterVolume,
                    range = 0f..1.3f,
                    accent = AccentCyan,
                    onValueChange = onChangeMasterVolume
                )

                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))

                MixerSliderRow(
                    label = "Backing Track (VS)",
                    valueText = "${(vsVolume * 100).toInt()}%",
                    value = vsVolume,
                    range = 0f..1.3f,
                    accent = AccentCyan,
                    onValueChange = onChangeVsVolume
                )
                RoutingSelectorRow(
                    label = "Canal VS:",
                    selectedMode = vsRouting,
                    onSelectMode = onChangeVsRouting
                )

                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))

                MixerSliderRow(
                    label = "Metrônomo (Click)",
                    valueText = "${(clickVolume * 100).toInt()}%",
                    value = clickVolume,
                    range = 0f..1.3f,
                    accent = AccentGreen,
                    onValueChange = onChangeClickVolume
                )
                RoutingSelectorRow(
                    label = "Canal Click:",
                    selectedMode = clickRouting,
                    onSelectMode = onChangeClickRouting
                )
            }
        },
        right = {
            ConsoleCard {
                var openInputSection by remember { mutableStateOf("presets") }
                val activeDynamicsCount = listOf(hpfEnabled, gateEnabled, compEnabled, limiterEnabled).count { it }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ENTRADA (GRAVAÇÃO & AFINADOR)",
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Preset: $activePreset",
                            color = AccentGreen,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                    }
                    BadgePill(
                        text = String.format(Locale.US, "GR: %.1f dB", compGrDb),
                        color = if (compGrDb < -0.5f) AccentAmber else TextSecondary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SubmenuPill(
                        text = "Presets",
                        active = openInputSection == "presets",
                        activeColor = AccentGreen,
                        showArrow = true,
                        onClick = { openInputSection = if (openInputSection == "presets") "" else "presets" }
                    )
                    SubmenuPill(
                        text = "Ganho & EQ",
                        active = openInputSection == "eq",
                        activeColor = AccentCyan,
                        showArrow = true,
                        onClick = { openInputSection = if (openInputSection == "eq") "" else "eq" }
                    )
                    SubmenuPill(
                        text = "Dinâmica ($activeDynamicsCount/4)",
                        active = openInputSection == "dynamics",
                        activeColor = AccentAmber,
                        showArrow = true,
                        onClick = { openInputSection = if (openInputSection == "dynamics") "" else "dynamics" }
                    )
                }

                StageSubmenuReveal(visible = openInputSection == "presets", topSpacing = 10.dp) {
                    val presets = listOf("Direto Momix", "Show In-Ear", "Mic S25", "Bateria Kit")
                    // FlowRow: os presets quebram de linha em vez de cortar "Bateria Kit" na borda direita.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { p ->
                            val selected = activePreset == p
                            Surface(
                                onClick = { onSelectPreset(p) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                                border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                            ) {
                                Text(
                                    text = p,
                                    color = if (selected) AccentGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                StageSubmenuReveal(visible = openInputSection == "eq", topSpacing = 10.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("GANHO & EQ DE 3 BANDAS", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        TextButton(
                            onClick = {
                                onChangeInputGain(0f)
                                onChangeEq(0f, 0f, 0f)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("Zerar EQ", color = AccentGreen, fontSize = 12.sp)
                        }
                    }

                    MixerSliderRow(
                        label = "Ganho (Trim)",
                        valueText = String.format(Locale.US, "%+.1f dB", inputGainDb),
                        value = inputGainDb,
                        range = -18f..18f,
                        accent = AccentCyan,
                        onValueChange = onChangeInputGain
                    )
                    MixerSliderRow(
                        label = "Grave (100 Hz)",
                        valueText = String.format(Locale.US, "%+.1f dB", eqLowDb),
                        value = eqLowDb,
                        range = -12f..12f,
                        accent = AccentCyan,
                        onValueChange = { onChangeEq(it, eqMidDb, eqHighDb) }
                    )
                    MixerSliderRow(
                        label = "Médio (1 kHz)",
                        valueText = String.format(Locale.US, "%+.1f dB", eqMidDb),
                        value = eqMidDb,
                        range = -12f..12f,
                        accent = AccentCyan,
                        onValueChange = { onChangeEq(eqLowDb, it, eqHighDb) }
                    )
                    MixerSliderRow(
                        label = "Agudo (8 kHz)",
                        valueText = String.format(Locale.US, "%+.1f dB", eqHighDb),
                        value = eqHighDb,
                        range = -12f..12f,
                        accent = AccentCyan,
                        onValueChange = { onChangeEq(eqLowDb, eqMidDb, it) }
                    )
                }

                StageSubmenuReveal(visible = openInputSection == "dynamics", topSpacing = 10.dp) {
                    Text("DINÂMICA & PROTEÇÃO DA GRAVAÇÃO", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)

                    DynamicsToggleRow(
                        title = "Corte de Grave (HPF 60 Hz)",
                        subtitle = "Remove ronco de palco e vibração de pedestal",
                        checked = hpfEnabled,
                        onCheckedChange = { onChangeDynamics(it, gateEnabled, compEnabled, limiterEnabled) }
                    )
                    DynamicsToggleRow(
                        title = "Noise Gate (-50 dB)",
                        subtitle = "Silencia chiado de fundo nas pausas",
                        checked = gateEnabled,
                        onCheckedChange = { onChangeDynamics(hpfEnabled, it, compEnabled, limiterEnabled) }
                    )
                    DynamicsToggleRow(
                        title = "Compressor (3.0:1)",
                        subtitle = "Equilibra picos de caixa e ataque na gravação",
                        checked = compEnabled,
                        onCheckedChange = { onChangeDynamics(hpfEnabled, gateEnabled, it, limiterEnabled) }
                    )
                    DynamicsToggleRow(
                        title = "Limiter de Proteção (-1.5 dB)",
                        subtitle = "Evita distorção digital (clipping) no arquivo WAV",
                        checked = limiterEnabled,
                        onCheckedChange = { onChangeDynamics(hpfEnabled, gateEnabled, compEnabled, it) }
                    )
                }
            }
        }
    )
}

@Composable
internal fun AfinadorTab(
    detectedPitchHz: Float,
    inputEnabled: Boolean,
    tuningNotes: String,
    onEnableInput: () -> Unit
) {
    var tunerMode by remember { mutableIntStateOf(0) }
    var selectedTarget by remember { mutableStateOf(StageStudioExtensions.GUITAR_TARGETS.first()) }
    var customDrumHz by remember { mutableFloatStateOf(196f) }

    val readout = remember(detectedPitchHz) { StageStudioExtensions.analyzePitch(detectedPitchHz) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ConsoleCard {
            if (!inputEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Entrada de áudio desligada", color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    SubmenuPill(
                        text = "Ligar Entrada",
                        active = true,
                        activeColor = AccentCyan,
                        onClick = onEnableInput
                    )
                }
            }

            val isInTune = readout != null && abs(readout.cents) <= 5f
            val needleColor = when {
                readout == null -> TextSecondary
                isInTune -> AccentGreen
                abs(readout.cents) <= 15f -> AccentAmber
                else -> AccentRed
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerX = size.width / 2f
                    val centerY = size.height - 20.dp.toPx()
                    val radius = minOf(size.width * 0.42f, size.height - 34.dp.toPx())

                    drawArc(
                        color = BorderSubtle,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(centerX - radius, centerY - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                    )

                    drawArc(
                        color = AccentGreen.copy(alpha = 0.45f),
                        startAngle = 261f,
                        sweepAngle = 18f,
                        useCenter = false,
                        topLeft = Offset(centerX - radius, centerY - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val centsClamped = (readout?.cents ?: 0f).coerceIn(-50f, 50f)
                    val angleDeg = 270f + (centsClamped / 50f) * 80f
                    val angleRad = Math.toRadians(angleDeg.toDouble())
                    val tipX = centerX + (radius - 12.dp.toPx()) * cos(angleRad).toFloat()
                    val tipY = centerY + (radius - 12.dp.toPx()) * sin(angleRad).toFloat()

                    drawLine(
                        color = needleColor,
                        start = Offset(centerX, centerY),
                        end = Offset(tipX, tipY),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = needleColor, radius = 8.dp.toPx(), center = Offset(centerX, centerY))
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 36.dp)
                ) {
                    Text(
                        text = if (readout != null) "${readout.noteName}${readout.octave}" else "--",
                        color = needleColor,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (readout != null) {
                            String.format(Locale.US, "%.1f Hz • %+.0f cents", detectedPitchHz, readout.cents)
                        } else {
                            "Toque uma nota ou peça da bateria"
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        ConsoleCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val modes = listOf("Cromático / Cordas", "Bateria (Hz)")
                modes.forEachIndexed { idx, label ->
                    val selected = tunerMode == idx
                    Surface(
                        onClick = {
                            tunerMode = idx
                            selectedTarget = if (idx == 0) {
                                StageStudioExtensions.GUITAR_TARGETS.first()
                            } else {
                                StageStudioExtensions.DRUM_TARGETS.last()
                            }
                            customDrumHz = selectedTarget.freqHz
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentCyan else CardElevated,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.Black else TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val targets = if (tunerMode == 0) {
                StageStudioExtensions.GUITAR_TARGETS
            } else {
                StageStudioExtensions.DRUM_TARGETS
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                targets.forEach { preset ->
                    val selected = selectedTarget.label == preset.label
                    Surface(
                        onClick = {
                            selectedTarget = preset
                            customDrumHz = preset.freqHz
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                        border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = preset.label,
                                color = if (selected) AccentGreen else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = preset.noteLabel,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            if (tunerMode == 1) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Alvo de Frequência:", color = TextSecondary, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallSquareButton("-1") { customDrumHz = (customDrumHz - 1f).coerceIn(40f, 500f) }
                        Text(
                            text = String.format(Locale.US, " %.0f Hz ", customDrumHz),
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        SmallSquareButton("+1") { customDrumHz = (customDrumHz + 1f).coerceIn(40f, 500f) }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val toneFreq = if (tunerMode == 0) selectedTarget.freqHz else customDrumHz
            Button(
                onClick = {
                    if (NativeAudioBridge.isLoaded) {
                        NativeAudioBridge.playReferenceTone(toneFreq, 1.8f)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = String.format(Locale.US, "Ouvir Tom Alvo (%.1f Hz)", toneFreq),
                    fontWeight = FontWeight.Bold
                )
            }

            if (tuningNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Minhas notas de afinação: $tuningNotes",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}
