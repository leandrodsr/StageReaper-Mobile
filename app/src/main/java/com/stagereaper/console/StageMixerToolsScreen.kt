package com.stagereaper.console

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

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

// ============================================================================
// ETAPA 5: AFINADOR ANALÓGICO ESTILO MANÔMETRO
// (visual apenas — a leitura de pitch continua vindo do motor nativo sem alteração)
// ============================================================================

/** Tempo que a última leitura fica "segurada" depois que o sinal some (o ponteiro não despenca entre ataques). */
private const val TUNER_HOLD_MS = 650L

/** Entra na trava verde com |cents| ≤ 3 por [TUNER_LOCK_DELAY_MS]; só sai dela acima de 5 cents (histerese). */
private const val TUNER_LOCK_ENTER_CENTS = 3f
private const val TUNER_LOCK_EXIT_CENTS = 5f
private const val TUNER_LOCK_DELAY_MS = 350L

/** Meia abertura do arco do mostrador: −50 cents = 270° − 75°, +50 cents = 270° + 75°. */
private const val TUNER_GAUGE_HALF_SWEEP_DEG = 75f

private fun tunerAngleDeg(cents: Float): Float = 270f + (cents / 50f) * TUNER_GAUGE_HALF_SWEEP_DEG

@OptIn(ExperimentalLayoutApi::class)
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

    val liveReadout = remember(detectedPitchHz) { StageStudioExtensions.analyzePitch(detectedPitchHz) }

    // Segura a última nota válida por alguns instantes (ataques intermitentes não derrubam o ponteiro).
    var heldReadout by remember { mutableStateOf<PitchReadout?>(null) }
    var heldHz by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(liveReadout) {
        if (liveReadout != null) {
            heldReadout = liveReadout
            heldHz = detectedPitchHz
        } else {
            delay(TUNER_HOLD_MS)
            heldReadout = null
        }
    }

    // Trava "AFINADO": a mesma nota precisa ficar no centro por um instante antes de acender.
    var tuneLocked by remember { mutableStateOf(false) }
    val lockZone = if (tuneLocked) TUNER_LOCK_EXIT_CENTS else TUNER_LOCK_ENTER_CENTS
    val lockKey = heldReadout
        ?.takeIf { abs(it.cents) <= lockZone }
        ?.let { "${it.noteName}${it.octave}" }
    LaunchedEffect(lockKey) {
        tuneLocked = false
        if (lockKey != null) {
            delay(TUNER_LOCK_DELAY_MS)
            tuneLocked = true
        }
    }

    AdaptivePaneLayout(
        leftWeight = 1.15f,
        rightWeight = 1f,
        left = {
            TunerGaugeCard(
                readout = heldReadout,
                pitchHz = heldHz,
                locked = tuneLocked,
                inputEnabled = inputEnabled,
                onEnableInput = onEnableInput
            )
        },
        right = {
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
                                maxLines = 1,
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

                // FlowRow: as cordas/peças quebram de linha em vez de sumir pela borda direita.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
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
    )
}

@Composable
private fun TunerGaugeCard(
    readout: PitchReadout?,
    pitchHz: Float,
    locked: Boolean,
    inputEnabled: Boolean,
    onEnableInput: () -> Unit
) {
    val cents = readout?.cents
    val stateColorTarget = when {
        cents == null -> TextSecondary
        locked || abs(cents) <= 5f -> AccentGreen
        abs(cents) <= 15f -> AccentAmber
        else -> AccentRed
    }
    val stateColor by animateColorAsState(
        targetValue = stateColorTarget,
        animationSpec = tween(160),
        label = "tuner_state_color"
    )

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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "AFINADOR",
                color = AccentCyan,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                letterSpacing = 2.sp
            )
            Text(
                text = "±50 cents • A4 = 440 Hz",
                color = TextSecondary,
                fontSize = 10.sp,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        TunerGaugeDial(
            cents = cents,
            locked = locked,
            needleColor = stateColor,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .aspectRatio(1.75f)
        )

        // Leitura: nota grande + oitava, desvio em cents e frequência
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = readout?.noteName ?: "--",
                color = stateColor,
                fontSize = 52.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            if (readout != null) {
                Text(
                    text = "${readout.octave}",
                    color = stateColor.copy(alpha = 0.8f),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 2.dp, bottom = 9.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (cents != null) String.format(Locale.US, "%+.1f cents", cents) else "--- cents",
                color = stateColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
            Text(
                text = if (readout != null) String.format(Locale.US, "%.1f Hz", pitchHz) else "--- Hz",
                color = TextSecondary,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }

        // Selo AFINADO (altura fixa: o layout não pula quando ele acende/apaga)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            contentAlignment = Alignment.Center
        ) {
            // Fade + "estalo" de escala (mola) ao travar; some suave ao perder a nota.
            val badgeAlpha by animateFloatAsState(
                targetValue = if (locked) 1f else 0f,
                animationSpec = tween(160),
                label = "tuner_badge_alpha"
            )
            val badgeScale by animateFloatAsState(
                targetValue = if (locked) 1f else 0.7f,
                animationSpec = spring(dampingRatio = 0.5f, stiffness = 600f),
                label = "tuner_badge_scale"
            )
            if (badgeAlpha > 0.01f) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AccentGreen,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    modifier = Modifier.graphicsLayer {
                        alpha = badgeAlpha
                        scaleX = badgeScale
                        scaleY = badgeScale
                    }
                ) {
                    Text(
                        text = "✓ AFINADO",
                        color = Color.Black,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Instrução sempre abaixo do mostrador
        val instruction = when {
            cents == null && !inputEnabled -> "Ligue a entrada de áudio para afinar"
            cents == null -> "Toque uma nota ou peça da bateria"
            locked -> "Afinado — pode tocar"
            abs(cents) <= 5f -> "Quase lá — segure a nota"
            cents < 0f -> "Nota baixa (♭): aperte a corda / suba a afinação"
            else -> "Nota alta (♯): afrouxe a corda / desça a afinação"
        }
        Text(
            text = instruction,
            color = if (cents == null) TextSecondary else stateColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Mostrador semicircular graduado de −50 a +50 cents com ponteiro balístico amortecido (mola),
 * faixas vermelho/âmbar/verde e brilho verde na zona central quando a nota trava.
 */
@Composable
private fun TunerGaugeDial(
    cents: Float?,
    locked: Boolean,
    needleColor: Color,
    modifier: Modifier
) {
    val active = cents != null
    val needleCents by animateFloatAsState(
        targetValue = (cents ?: 0f).coerceIn(-50f, 50f),
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 140f),
        label = "tuner_needle"
    )
    val lockGlow by animateFloatAsState(
        targetValue = if (locked) 1f else 0f,
        animationSpec = tween(260),
        label = "tuner_lock_glow"
    )
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    Canvas(modifier = modifier) {
        val pad = 8.dp.toPx()
        val radius = minOf(size.width / 2f - pad, size.height - pad - 22.dp.toPx())
        if (radius <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = pad + radius
        val center = Offset(cx, cy)

        // 1. Face do mostrador (meio disco com gradiente radial) + aro metálico
        drawArc(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF1C2932), Color(0xFF0B1115)),
                center = center,
                radius = radius
            ),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(radius * 2f, radius * 2f)
        )
        drawArc(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF34444F), Color(0xFF9DB0BC), Color(0xFF34444F)),
                startX = cx - radius,
                endX = cx + radius
            ),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = 3.dp.toPx())
        )
        drawLine(
            color = BorderSubtle,
            start = Offset(cx - radius, cy),
            end = Offset(cx + radius, cy),
            strokeWidth = 2.dp.toPx()
        )

        // 2. Faixas coloridas (vermelho / âmbar / verde central)
        val trackRadius = radius - 13.dp.toPx()
        val trackWidth = 7.dp.toPx()
        fun zone(from: Float, to: Float, color: Color, width: Float = trackWidth) {
            val start = tunerAngleDeg(from)
            drawArc(
                color = color,
                startAngle = start,
                sweepAngle = tunerAngleDeg(to) - start,
                useCenter = false,
                topLeft = Offset(cx - trackRadius, cy - trackRadius),
                size = Size(trackRadius * 2f, trackRadius * 2f),
                style = Stroke(width = width, cap = StrokeCap.Butt)
            )
        }
        zone(-50f, -15f, AccentRed.copy(alpha = 0.55f))
        zone(15f, 50f, AccentRed.copy(alpha = 0.55f))
        zone(-15f, -5f, AccentAmber.copy(alpha = 0.6f))
        zone(5f, 15f, AccentAmber.copy(alpha = 0.6f))
        if (lockGlow > 0f) {
            zone(-6f, 6f, AccentGreen.copy(alpha = 0.28f * lockGlow), width = trackWidth * 2.6f)
        }
        zone(-5f, 5f, AccentGreen.copy(alpha = 0.6f + 0.4f * lockGlow))

        // 3. Graduação: traço a cada 2 cents, médio a cada 5, maior + número a cada 10
        val tickOuter = trackRadius - trackWidth / 2f - 3.dp.toPx()
        labelPaint.textSize = 10.sp.toPx()
        for (c in -50..50) {
            val major = c % 10 == 0
            val mid = c % 5 == 0
            if (!major && !mid && c % 2 != 0) continue
            val len = when {
                major -> 13.dp.toPx()
                mid -> 8.dp.toPx()
                else -> 4.dp.toPx()
            }
            val inCenter = abs(c) <= 5
            val tickColor = when {
                inCenter -> AccentGreen.copy(alpha = if (major || mid) 0.95f else 0.6f)
                major -> TextPrimary
                mid -> TextSecondary
                else -> TextSecondary.copy(alpha = 0.5f)
            }
            val rad = Math.toRadians(tunerAngleDeg(c.toFloat()).toDouble())
            val dirX = cos(rad).toFloat()
            val dirY = sin(rad).toFloat()
            drawLine(
                color = tickColor,
                start = Offset(cx + dirX * (tickOuter - len), cy + dirY * (tickOuter - len)),
                end = Offset(cx + dirX * tickOuter, cy + dirY * tickOuter),
                strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx(),
                cap = StrokeCap.Round
            )
            if (major) {
                val labelR = tickOuter - len - 10.dp.toPx()
                labelPaint.color = (if (c == 0) AccentGreen else TextSecondary).toArgb()
                val text = when {
                    c > 0 -> "+$c"
                    else -> "$c"
                }
                drawContext.canvas.nativeCanvas.drawText(
                    text,
                    cx + dirX * labelR,
                    cy + dirY * labelR + labelPaint.textSize / 3f,
                    labelPaint
                )
            }
        }

        // 4. Indicadores ♭ / ♯ e legenda "cents"
        labelPaint.textSize = 16.sp.toPx()
        val flatLit = active && needleCents < -5f
        val sharpLit = active && needleCents > 5f
        labelPaint.color = (if (flatLit) AccentAmber else TextSecondary.copy(alpha = 0.35f)).toArgb()
        drawContext.canvas.nativeCanvas.drawText("♭", cx - radius * 0.52f, cy - 8.dp.toPx(), labelPaint)
        labelPaint.color = (if (sharpLit) AccentAmber else TextSecondary.copy(alpha = 0.35f)).toArgb()
        drawContext.canvas.nativeCanvas.drawText("♯", cx + radius * 0.52f, cy - 8.dp.toPx(), labelPaint)
        labelPaint.textSize = 9.sp.toPx()
        labelPaint.color = TextSecondary.copy(alpha = 0.7f).toArgb()
        drawContext.canvas.nativeCanvas.drawText("CENTS", cx, cy - radius * 0.40f, labelPaint)

        // 5. Ponteiro afinado (cônico) com contrapeso e sombra
        val needleRad = Math.toRadians(tunerAngleDeg(needleCents).toDouble())
        val dx = cos(needleRad).toFloat()
        val dy = sin(needleRad).toFloat()
        val tipR = trackRadius + 4.dp.toPx()
        val tailR = 16.dp.toPx()
        val halfW = 3.5.dp.toPx()
        val needlePath = Path().apply {
            moveTo(cx + dx * tipR, cy + dy * tipR)
            lineTo(cx - dy * halfW, cy + dx * halfW)
            lineTo(cx - dx * tailR, cy - dy * tailR)
            lineTo(cx + dy * halfW, cy - dx * halfW)
            close()
        }
        translate(left = 1.5.dp.toPx(), top = 2.5.dp.toPx()) {
            drawPath(needlePath, color = Color.Black.copy(alpha = 0.45f))
        }
        drawPath(needlePath, color = if (active) needleColor else TextSecondary.copy(alpha = 0.55f))

        // 6. Eixo central
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFB4C4CE), Color(0xFF26343E)),
                center = center,
                radius = 11.dp.toPx()
            ),
            radius = 11.dp.toPx(),
            center = center
        )
        drawCircle(
            color = if (active) needleColor else TextSecondary,
            radius = 4.dp.toPx(),
            center = center
        )
    }
}
