package com.stagereaper.console

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
                // Etapa 5.2: abas segmentadas com indicador deslizante (sempre uma seção aberta).
                var openInputSection by remember { mutableIntStateOf(0) }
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

                MixerSegmentedTabs(
                    labels = listOf("Presets", "Ganho & EQ", "Dinâmica $activeDynamicsCount/4"),
                    accents = listOf(AccentGreen, AccentCyan, AccentAmber),
                    selected = openInputSection,
                    onSelect = { openInputSection = it }
                )

                Spacer(modifier = Modifier.height(10.dp))

                AnimatedContent(
                    targetState = openInputSection,
                    transitionSpec = {
                        val forward = targetState > initialState
                        (fadeIn(tween(200)) + slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 420f)) { w ->
                            if (forward) w / 4 else -w / 4
                        }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(tween(160)) { w ->
                            if (forward) -w / 4 else w / 4
                        }) using SizeTransform(clip = false)
                    },
                    label = "mixer_input_section"
                ) { section ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (section) {
                            0 -> {
                                // Grade simétrica 2 × 2 (colunas de largura igual)
                                MixerPresetNames.ALL
                                    .chunked(2)
                                    .forEach { rowPresets ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowPresets.forEach { p ->
                                                MixerPresetTile(
                                                    name = p,
                                                    selected = activePreset == p,
                                                    onClick = { onSelectPreset(p) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                            }
                            1 -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "GANHO & EQ DE 3 BANDAS",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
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
                                MixerInsetPanel {
                                    MixerSliderRow(
                                        label = "Ganho (Trim)",
                                        valueText = String.format(Locale.US, "%+.1f dB", inputGainDb),
                                        value = inputGainDb,
                                        range = -18f..18f,
                                        accent = AccentCyan,
                                        onValueChange = onChangeInputGain
                                    )
                                    HorizontalDivider(color = BorderSubtle)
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
                            }
                            else -> {
                                Text(
                                    "DINÂMICA & PROTEÇÃO DA GRAVAÇÃO",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                MixerInsetPanel {
                                    DynamicsToggleRow(
                                        title = "Corte de Grave (HPF 60 Hz)",
                                        subtitle = "Remove ronco de palco e vibração de pedestal",
                                        checked = hpfEnabled,
                                        onCheckedChange = { onChangeDynamics(it, gateEnabled, compEnabled, limiterEnabled) }
                                    )
                                    HorizontalDivider(color = BorderSubtle)
                                    DynamicsToggleRow(
                                        title = "Noise Gate (-50 dB)",
                                        subtitle = "Silencia chiado de fundo nas pausas",
                                        checked = gateEnabled,
                                        onCheckedChange = { onChangeDynamics(hpfEnabled, it, compEnabled, limiterEnabled) }
                                    )
                                    HorizontalDivider(color = BorderSubtle)
                                    DynamicsToggleRow(
                                        title = "Compressor (3.0:1)",
                                        subtitle = "Equilibra picos de caixa e ataque na gravação",
                                        checked = compEnabled,
                                        onCheckedChange = { onChangeDynamics(hpfEnabled, gateEnabled, it, limiterEnabled) }
                                    )
                                    HorizontalDivider(color = BorderSubtle)
                                    DynamicsToggleRow(
                                        title = "Limiter de Proteção (-1.5 dB)",
                                        subtitle = "Evita distorção digital (clipping) no arquivo WAV",
                                        checked = limiterEnabled,
                                        onCheckedChange = { onChangeDynamics(hpfEnabled, gateEnabled, compEnabled, it) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

// ============================================================================
// ETAPA 5.2: ABAS SEGMENTADAS, GRADE DE PRESETS E PAINÉIS NIVELADOS DO MIXER
// ============================================================================

/** Barra de abas segmentada com indicador que desliza (mola) e muda de cor conforme a aba. */
@Composable
private fun MixerSegmentedTabs(
    labels: List<String>,
    accents: List<Color>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val accent by animateColorAsState(
        targetValue = accents.getOrElse(selected) { AccentCyan },
        animationSpec = tween(220),
        label = "mixer_tab_accent"
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(stageShape(10.dp))
            .background(CardElevated)
            .border(1.dp, BorderSubtle, stageShape(10.dp))
    ) {
        val segmentWidth = maxWidth / labels.size
        val indicatorX by animateDpAsState(
            targetValue = segmentWidth * selected,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
            label = "mixer_tab_indicator"
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorX)
                .width(segmentWidth)
                .fillMaxHeight()
                .padding(3.dp)
                .clip(stageShape(8.dp))
                .background(accent.copy(alpha = 0.22f))
                .border(1.dp, accent, stageShape(8.dp))
        )
        Row(modifier = Modifier.fillMaxSize()) {
            labels.forEachIndexed { idx, label ->
                val isSelected = idx == selected
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) accents.getOrElse(idx) { AccentCyan } else TextPrimary,
                    animationSpec = tween(200),
                    label = "mixer_tab_text"
                )
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressScale(interaction, 0.95f)
                        .clickable(interactionSource = interaction, indication = null) { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = textColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

/** Preset da grade 2 × 2: largura igual, LED de ativo, cor e escala animadas. */
@Composable
private fun MixerPresetTile(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
        animationSpec = tween(200),
        label = "preset_bg"
    )
    val stroke by animateColorAsState(
        targetValue = if (selected) AccentGreen else BorderSubtle,
        animationSpec = tween(200),
        label = "preset_border"
    )
    Surface(
        onClick = onClick,
        shape = stageShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, stroke),
        interactionSource = interaction,
        modifier = modifier
            .height(48.dp)
            .pressScale(interaction, 0.95f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (selected) AccentGreen else BorderSubtle)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = name,
                color = if (selected) AccentGreen else TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Painel interno rebaixado que nivela sliders/chaves do Ganho & EQ e da Dinâmica. */
@Composable
private fun MixerInsetPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(stageShape(12.dp))
            .background(BgDark.copy(alpha = 0.7f))
            .border(1.dp, BorderSubtle, stageShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

// ============================================================================
// ETAPA 5 / 5.1: AFINADOR ANALÓGICO ESTILO MANÔMETRO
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

/** Verde esmeralda da afinação cravada. */
private val TunerEmerald = Color(0xFF2EE59D)

private fun tunerAngleDeg(cents: Float): Float = 270f + (cents / 50f) * TUNER_GAUGE_HALF_SWEEP_DEG

/** Cor da trilha luminosa: vermelho longe → âmbar → verde esmeralda perto de 0 cents. */
private fun tunerTrailColor(cents: Float): Color {
    val a = abs(cents)
    return when {
        a <= 5f -> TunerEmerald
        a <= 15f -> lerp(TunerEmerald, AccentAmber, (a - 5f) / 10f)
        else -> lerp(AccentAmber, AccentRed, ((a - 15f) / 35f).coerceIn(0f, 1f))
    }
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
            TunerTargetsCard(
                tunerMode = tunerMode,
                selectedTarget = selectedTarget,
                customDrumHz = customDrumHz,
                tuningNotes = tuningNotes,
                onSelectMode = { idx ->
                    tunerMode = idx
                    selectedTarget = if (idx == 0) {
                        StageStudioExtensions.GUITAR_TARGETS.first()
                    } else {
                        StageStudioExtensions.DRUM_TARGETS.last()
                    }
                    customDrumHz = selectedTarget.freqHz
                },
                onSelectTarget = { preset ->
                    selectedTarget = preset
                    customDrumHz = preset.freqHz
                },
                onChangeDrumHz = { customDrumHz = it.coerceIn(40f, 500f) }
            )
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
    // V7.7.4b: compacto quando o painel REALMENTE abriu em duas colunas (antes: largura estimada ≥ 600 dp, que no S25
    // deitado dava falso e deixava nota | cents | Hz empilhados)
    val isLandscape = TunerSpec.compactGauge(LocalPaneTwoColumns.current)
    val cents = readout?.cents
    val stateColorTarget = when {
        cents == null -> TextSecondary
        locked || abs(cents) <= 5f -> TunerEmerald
        abs(cents) <= 15f -> AccentAmber
        else -> AccentRed
    }
    val stateColor by animateColorAsState(
        targetValue = stateColorTarget,
        animationSpec = tween(160),
        label = "tuner_state_color"
    )
    val lockGlow by animateFloatAsState(
        targetValue = if (locked) 1f else 0f,
        animationSpec = tween(280),
        label = "tuner_lock_glow"
    )

    // V7.7.4 (S25): cartão com respiro no topo, arco mais baixo e tudo dentro do orçamento (TunerSpec) — sem cortes
    TunerCard {
        TunerHeader(inputEnabled, onEnableInput)
        Spacer(modifier = Modifier.height(TunerSpec.GAP_DP.dp))
        if (isLandscape) {
            // deitado: arco um pouco menor e "-- | --- cents | --- Hz" numa linha só (nada corta embaixo)
            TunerGaugeDial(
                cents = cents,
                lockGlow = lockGlow,
                needleColor = stateColor,
                compact = true,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .height(TunerSpec.DIAL_LANDSCAPE_DP.dp)
                    .aspectRatio(TunerSpec.DIAL_LANDSCAPE_ASPECT)
            )
            Spacer(modifier = Modifier.height(TunerSpec.GAP_DP.dp))
            TunerReadoutLine(readout, pitchHz, stateColor)
        } else {
            TunerGaugeDial(
                cents = cents,
                lockGlow = lockGlow,
                needleColor = stateColor,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .aspectRatio(TunerSpec.DIAL_PORTRAIT_ASPECT)
            )
            Spacer(modifier = Modifier.height(2.dp))
            TunerNoteReadout(readout, pitchHz, stateColor, lockGlow, stacked = false)
        }
        Spacer(modifier = Modifier.height(2.dp))
        TunerStatusSlot(cents, locked, lockGlow, inputEnabled, stateColor)
    }
}

/** V7.7.4: cartão do afinador (padding 12 + 2 dp de respiro no topo: AFINADOR / Ligar Entrada não encostam na borda). */
@Composable
private fun TunerCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = stageShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(
                start = TunerSpec.CARD_PAD_DP.dp, end = TunerSpec.CARD_PAD_DP.dp,
                top = (TunerSpec.CARD_PAD_DP + TunerSpec.TOP_EXTRA_DP).dp, bottom = TunerSpec.CARD_PAD_DP.dp
            ),
            content = content
        )
    }
}

@Composable
private fun TunerHeader(inputEnabled: Boolean, onEnableInput: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = TunerSpec.HEADER_DP.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = "AFINADOR", color = AccentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = 2.sp)
        if (!inputEnabled) {
            SubmenuPill(text = "Ligar Entrada", active = true, activeColor = AccentAmber, onClick = onEnableInput)
        } else {
            Text(text = "±50 cents • A4 = 440 Hz", color = TextSecondary, fontSize = 10.sp, maxLines = 1)
        }
    }
}

/** V7.7.4 (deitado): nota | cents | Hz numa linha compacta. */
@Composable
private fun TunerReadoutLine(readout: PitchReadout?, pitchHz: Float, stateColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().height(TunerSpec.READOUT_LANDSCAPE_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(readout?.let { "${it.noteName}${it.octave}" } ?: "--", color = stateColor, fontSize = 24.sp, lineHeight = 26.sp,
            fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text("|", color = BorderSubtle, fontSize = 16.sp)
        Text(TunerSpec.centsText(readout?.cents), color = stateColor, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace, maxLines = 1)
        Text("|", color = BorderSubtle, fontSize = 16.sp)
        Text(TunerSpec.hzText(readout != null, pitchHz), color = TextSecondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
            maxLines = 1)
    }
}

/** Nota grande + oitava, com halo pulsante quando a afinação trava; ao lado, cents e Hz. */
@Composable
private fun TunerNoteReadout(
    readout: PitchReadout?,
    pitchHz: Float,
    stateColor: Color,
    lockGlow: Float,
    stacked: Boolean
) {
    val cents = readout?.cents
    val noteBlock: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            if (lockGlow > 0.01f) {
                TunerLockHalo(glow = lockGlow, pill = false, modifier = Modifier.matchParentSize())
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                Text(
                    text = readout?.noteName ?: "--",
                    color = stateColor,
                    fontSize = 38.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                if (readout != null) {
                    Text(
                        text = "${readout.octave}",
                        color = stateColor.copy(alpha = 0.8f),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
                    )
                }
            }
        }
    }
    val numbersBlock: @Composable () -> Unit = {
        Column(horizontalAlignment = if (stacked) Alignment.CenterHorizontally else Alignment.Start) {
            Text(
                text = TunerSpec.centsText(cents),
                color = stateColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
            Text(
                text = TunerSpec.hzText(readout != null, pitchHz),
                color = TextSecondary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
    if (stacked) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            noteBlock()
            numbersBlock()
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            noteBlock()
            numbersBlock()
        }
    }
}

/** Selo ✓ AFINADO (com pulso) ou a instrução — mesma altura, o layout não pula. */
@Composable
private fun TunerStatusSlot(
    cents: Float?,
    locked: Boolean,
    lockGlow: Float,
    inputEnabled: Boolean,
    stateColor: Color
) {
    val badgeScale by animateFloatAsState(
        targetValue = if (locked) 1f else 0.7f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 600f),
        label = "tuner_badge_scale"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(TunerSpec.STATUS_DP.dp),
        contentAlignment = Alignment.Center
    ) {
        if (lockGlow > 0.01f) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = lockGlow
                    scaleX = badgeScale
                    scaleY = badgeScale
                }
            ) {
                TunerLockHalo(glow = lockGlow, pill = true, modifier = Modifier.matchParentSize())
                Surface(
                    shape = RoundedCornerShape(50),
                    color = TunerEmerald,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "✓ AFINADO",
                        color = Color.Black,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                    )
                }
            }
        }
        if (lockGlow < 0.99f) {
            val instruction = when {
                cents == null && !inputEnabled -> "Ligue a entrada de áudio para afinar"
                cents == null -> "Toque uma nota ou peça da bateria"
                abs(cents) <= 5f -> "Quase lá — segure a nota"
                cents < 0f -> "Nota baixa (♭): aperte a corda / suba a afinação"
                else -> "Nota alta (♯): afrouxe a corda / desça a afinação"
            }
            Text(
                text = instruction,
                color = if (cents == null) TextSecondary else stateColor,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 1f - lockGlow }
            )
        }
    }
}

/** Halo verde que pulsa e se expande ao redor da nota / do selo enquanto a afinação está travada. */
@Composable
private fun TunerLockHalo(glow: Float, pill: Boolean, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "tuner_halo")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tuner_halo_phase"
    )
    Canvas(modifier = modifier) {
        val spread = 10.dp.toPx() * phase
        val ringAlpha = 0.55f * (1f - phase) * glow
        if (pill) {
            val radius = size.height / 2f + spread
            drawRoundRect(
                color = TunerEmerald.copy(alpha = ringAlpha),
                topLeft = Offset(-spread, -spread),
                size = Size(size.width + spread * 2f, size.height + spread * 2f),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = 2.dp.toPx())
            )
        } else {
            val base = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(TunerEmerald.copy(alpha = 0.32f * glow), Color.Transparent),
                    center = center,
                    radius = base * 1.25f
                ),
                radius = base * 1.25f,
                center = center
            )
            drawCircle(
                color = TunerEmerald.copy(alpha = ringAlpha),
                radius = base * 0.95f + spread,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

/**
 * Mostrador semicircular graduado de −50 a +50 cents com ponteiro balístico amortecido (mola),
 * trilha luminosa que acompanha o ponteiro (vermelho → âmbar → esmeralda) e brilho central ao travar.
 */
@Composable
private fun TunerGaugeDial(
    cents: Float?,
    lockGlow: Float,
    needleColor: Color,
    modifier: Modifier,
    compact: Boolean = false
) {
    val active = cents != null
    val needleCents by animateFloatAsState(
        targetValue = (cents ?: 0f).coerceIn(-50f, 50f),
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 140f),
        label = "tuner_needle"
    )
    val signal by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(300),
        label = "tuner_signal"
    )
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    Canvas(modifier = modifier) {
        val sidePad = 4.dp.toPx()
        val pivotSpace = 14.dp.toPx()
        val radius = minOf(size.width / 2f - sidePad, size.height - pivotSpace - sidePad)
        if (radius <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height - pivotSpace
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
        val trackTopLeft = Offset(cx - trackRadius, cy - trackRadius)
        val trackSize = Size(trackRadius * 2f, trackRadius * 2f)
        fun zone(from: Float, to: Float, color: Color, width: Float = trackWidth, cap: StrokeCap = StrokeCap.Butt) {
            val start = tunerAngleDeg(from)
            drawArc(
                color = color,
                startAngle = start,
                sweepAngle = tunerAngleDeg(to) - start,
                useCenter = false,
                topLeft = trackTopLeft,
                size = trackSize,
                style = Stroke(width = width, cap = cap)
            )
        }
        val proximity = if (active) (1f - abs(needleCents) / 15f).coerceIn(0f, 1f) else 0f
        zone(-50f, -15f, AccentRed.copy(alpha = 0.35f))
        zone(15f, 50f, AccentRed.copy(alpha = 0.35f))
        zone(-15f, -5f, AccentAmber.copy(alpha = 0.4f))
        zone(5f, 15f, AccentAmber.copy(alpha = 0.4f))
        val centerGlow = maxOf(lockGlow, proximity * 0.6f)
        if (centerGlow > 0f) {
            zone(-6f, 6f, TunerEmerald.copy(alpha = 0.25f * centerGlow), width = trackWidth * 2.8f)
        }
        zone(-5f, 5f, TunerEmerald.copy(alpha = 0.45f + 0.55f * centerGlow))

        // 3. Trilha luminosa: do 0 até o ponteiro, cor e brilho conforme a distância do centro
        if (signal > 0.01f) {
            val trail = tunerTrailColor(needleCents)
            val intensity = (0.35f + 0.65f * (1f - abs(needleCents) / 50f)) * signal
            val from = minOf(0f, needleCents)
            val to = maxOf(0f, needleCents)
            if (to - from > 0.2f) {
                zone(from, to, trail.copy(alpha = 0.22f * intensity), width = trackWidth * 2.8f, cap = StrokeCap.Round)
                zone(from, to, trail.copy(alpha = 0.55f + 0.45f * intensity), width = trackWidth * 0.8f, cap = StrokeCap.Round)
            }
            val tipRad = Math.toRadians(tunerAngleDeg(needleCents).toDouble())
            val tipPoint = Offset(
                cx + trackRadius * cos(tipRad).toFloat(),
                cy + trackRadius * sin(tipRad).toFloat()
            )
            drawCircle(color = trail.copy(alpha = 0.30f * intensity), radius = 9.dp.toPx(), center = tipPoint)
            drawCircle(color = trail.copy(alpha = intensity), radius = 3.5.dp.toPx(), center = tipPoint)
        }

        // 4. Graduação: traço a cada 2 cents, médio a cada 5, maior a cada 10. V7.7.4b: os números vêm de
        // TunerSpec.labelLayout — no compacto só -50/-25/0/+25/+50, com fonte e recuo radial pelo raio real (sem colisão)
        val tickOuter = trackRadius - trackWidth / 2f - 3.dp.toPx()
        val labels = TunerSpec.labelLayout(radius / density, compact)
        labelPaint.textSize = labels.firstOrNull()?.fontDp?.dp?.toPx() ?: 11.sp.toPx()
        for (lb in labels) {
            labelPaint.color = (if (lb.cents == 0) TunerEmerald else TextSecondary).toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                lb.text, cx + lb.x.dp.toPx(), cy + (lb.y + lb.h * 0.35f).dp.toPx(), labelPaint
            )
        }
        for (c in -50..50) {
            val major = c % 10 == 0
            val mid = c % 5 == 0
            if (!major && !mid && c % 2 != 0) continue
            val len = when {
                major -> TunerSpec.majorTickDp(compact).dp.toPx()
                mid -> (if (compact) 6 else 8).dp.toPx()
                else -> (if (compact) 3 else 4).dp.toPx()
            }
            val inCenter = abs(c) <= 5
            val tickColor = when {
                inCenter -> TunerEmerald.copy(alpha = if (major || mid) 0.95f else 0.6f)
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
        }

        // 5. Indicadores ♭ / ♯ e legenda "cents" (V7.7.4b: só com folga limpa no raio real)
        if (TunerSpec.showFlatSharp(radius / density, compact)) {
        labelPaint.textSize = 18.sp.toPx()
        val flatLit = active && needleCents < -5f
        val sharpLit = active && needleCents > 5f
        labelPaint.color = (if (flatLit) tunerTrailColor(needleCents) else TextSecondary.copy(alpha = 0.3f)).toArgb()
        drawContext.canvas.nativeCanvas.drawText("♭", cx - radius * 0.55f, cy - 8.dp.toPx(), labelPaint)
        labelPaint.color = (if (sharpLit) tunerTrailColor(needleCents) else TextSecondary.copy(alpha = 0.3f)).toArgb()
        drawContext.canvas.nativeCanvas.drawText("♯", cx + radius * 0.55f, cy - 8.dp.toPx(), labelPaint)
        labelPaint.textSize = 9.sp.toPx()
        labelPaint.color = TextSecondary.copy(alpha = 0.7f).toArgb()
        drawContext.canvas.nativeCanvas.drawText("CENTS", cx, cy - radius * 0.36f, labelPaint)
        }

        // 6. Ponteiro cônico com contrapeso curto e sombra
        val needleRad = Math.toRadians(tunerAngleDeg(needleCents).toDouble())
        val dx = cos(needleRad).toFloat()
        val dy = sin(needleRad).toFloat()
        val tipR = trackRadius + 4.dp.toPx()
        val tailR = 9.dp.toPx()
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

        // 7. Eixo central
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

/** Modos (seletor deslizante com mola), cordas/peças (troca animada) e tom de referência. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TunerTargetsCard(
    tunerMode: Int,
    selectedTarget: TunerPreset,
    customDrumHz: Float,
    tuningNotes: String,
    onSelectMode: (Int) -> Unit,
    onSelectTarget: (TunerPreset) -> Unit,
    onChangeDrumHz: (Float) -> Unit
) {
    // V7.7.4 (S25): toggle sempre visível no topo, grade simétrica (weight 1f, sem buracos) e o Ouvir Tom Alvo inteiro
    val wide = TunerSpec.compactGauge(LocalPaneTwoColumns.current)
    TunerCard {
        TunerModeToggle(tunerMode, wide, onSelectMode)
        Spacer(modifier = Modifier.height(TunerSpec.GAP_DP.dp))
        AnimatedContent(
            targetState = tunerMode,
            transitionSpec = {
                val forward = targetState > initialState
                (fadeIn(tween(220)) + slideInHorizontally(spring(dampingRatio = 0.8f, stiffness = 380f)) { w ->
                    if (forward) w / 3 else -w / 3
                }) togetherWith (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { w ->
                    if (forward) -w / 3 else w / 3
                }) using SizeTransform(clip = false)
            },
            label = "tuner_targets"
        ) { mode ->
            TunerTargetGrid(mode, wide, selectedTarget, onSelectTarget)
        }
        Spacer(modifier = Modifier.height(TunerSpec.GAP_DP.dp))
        TunerToneRow(tunerMode, wide, selectedTarget, customDrumHz, onChangeDrumHz)
        if (tuningNotes.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = "Minhas notas de afinação: $tuningNotes", color = TextSecondary, fontSize = 12.sp)
        }
    }
}

/** Seletor segmentado (36 dp): o destaque desliza com física de mola entre os modos. */
@Composable
private fun TunerModeToggle(tunerMode: Int, wide: Boolean, onSelectMode: (Int) -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(TunerSpec.toggleDp(wide).dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CardElevated)
    ) {
        val segmentWidth = maxWidth / 2
        val indicatorX by animateDpAsState(
            targetValue = segmentWidth * tunerMode,
            animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
            label = "tuner_mode_indicator"
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorX)
                .width(segmentWidth)
                .fillMaxHeight()
                .padding(3.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AccentCyan)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            TunerSpec.MODES.indices.forEach { idx ->
                TunerModeSegment(TunerSpec.modeLabel(idx, segmentWidth.value), tunerMode == idx, Modifier.weight(1f)) { onSelectMode(idx) }
            }
        }
    }
}

@Composable
private fun TunerModeSegment(label: String, selected: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.Black else TextPrimary,
        animationSpec = tween(200),
        label = "tuner_mode_text"
    )
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .pressScale(interaction, 0.96f)
            .clickable(interactionSource = interaction, indication = null) { if (!selected) onSelect() },
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = textColor, fontWeight = FontWeight.Bold, fontSize = TunerSpec.MODE_FONT_SP.sp, maxLines = 1,
            softWrap = false, modifier = Modifier.padding(horizontal = TunerSpec.MODE_PAD_DP.dp))
    }
}

/** Grade simétrica: Cromático | Drop D, depois 3 × 2 cordas (ou 3 × 2 peças da bateria) — todas com weight(1f). */
@Composable
private fun TunerTargetGrid(mode: Int, wide: Boolean, selectedTarget: TunerPreset, onSelectTarget: (TunerPreset) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TunerSpec.GAP_DP.dp)) {
        TunerSpec.rows(mode).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TunerSpec.GAP_DP.dp)) {
                row.forEach { preset ->
                    TunerTargetChip(preset, selectedTarget.label == preset.label, Modifier.weight(1f).height(TunerSpec.rowDp(wide).dp)) {
                        onSelectTarget(preset)
                    }
                }
            }
        }
    }
}

@Composable
private fun TunerToneRow(tunerMode: Int, wide: Boolean, selectedTarget: TunerPreset, customDrumHz: Float, onChangeDrumHz: (Float) -> Unit) {
    val toneFreq = if (tunerMode == 0) selectedTarget.freqHz else customDrumHz
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (tunerMode == 1) SmallSquareButton("-1") { onChangeDrumHz(customDrumHz - 1f) }
        Button(
            onClick = { if (NativeAudioBridge.isLoaded) NativeAudioBridge.playReferenceTone(toneFreq, 1.8f) },
            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier.weight(1f).height(TunerSpec.toneDp(wide).dp)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = TunerSpec.toneLabel(toneFreq), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (tunerMode == 1) SmallSquareButton("+1") { onChangeDrumHz(customDrumHz + 1f) }
    }
}

/** Corda/peça selecionável: cor e escala animadas com mola ao escolher. */
@Composable
private fun TunerTargetChip(
    preset: TunerPreset,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 520f),
        label = "tuner_chip_scale"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) AccentGreen.copy(alpha = 0.22f) else CardElevated,
        animationSpec = tween(200),
        label = "tuner_chip_bg"
    )
    val stroke by animateColorAsState(
        targetValue = if (selected) AccentGreen else BorderSubtle,
        animationSpec = tween(200),
        label = "tuner_chip_border"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, stroke),
        interactionSource = interaction,
        modifier = modifier
            .pressScale(interaction, 0.93f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = preset.label,
                color = if (selected) AccentGreen else TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = preset.noteLabel,
                color = TextSecondary,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

