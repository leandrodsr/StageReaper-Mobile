package com.stagereaper.console

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// ======================================================================================================
// v7.3 — Central de Faixas, Separação & Mixer do Estúdio (abre pela pílula do cabeçalho da música).
// Synth: só as faixas REAIS da partitura (o synth é o nativo — TinySoundFont por canal MIDI; o alphaTab só desenha,
// PlayerMode.EnabledExternalMedia). VS: os stems do StemMix.h (0–150%, limiter −1 dBFS no motor). Nada lê o motor por quadro.
// ======================================================================================================

/** Faixa da partitura vista pela Central (só valores). */
internal class CentralTrack(val index: Int, val icon: String, val name: String, val volume: Float, val muted: Boolean, val solo: Boolean,
                            val audible: Boolean, val manual: Boolean = false)

/** Regras puras da Central (testadas na JVM). */
internal object StudioCentralRules {
    /** Texto da pílula do cabeçalho: faixa exibida + estado dos stems. */
    /**
     * V7.7.3 — o ▼ da pílula aparece sempre que há o que escolher (mais de uma faixa na partitura ou stems prontos).
     * Antes ele dependia só de quem chamava: a coluna da direita em paisagem chamava sem o ▼ (padrão false), por isso
     * sumia deitado — com ou sem stems.
     */
    fun pillChevron(trackCount: Int, stemCount: Int?): Boolean = trackCount > 1 || (stemCount ?: 0) > 0

    /** Retrato: pílula de 42 dp numa linha (nome inteiro); paisagem: 44 dp com o nome em cima e o selo embaixo. */
    const val PILL_PORTRAIT_DP = 42
    const val AB_ROW_DP = 30

    fun pillStems(stemCount: Int?, generating: Boolean): String = when {
        generating -> "separando…"
        stemCount != null && stemCount > 0 -> "$stemCount stems"
        else -> "sem stems"
    }

    /** Em MISTO a Central mostra as duas mesas (uma por vez); em VS só stems; em SYNTH só as faixas da partitura. */
    enum class Board { STEMS, SYNTH }

    /** Mistura usada pelos faders: a salva, se tiver o mesmo número de stems; senão tudo a 100% (nunca estoura índice). */
    fun safeMix(stems: Int, mix: StudioStems.Mix?): StudioStems.Mix =
        mix?.takeIf { it.gains.size == stems && it.mute.size == stems && it.solo.size == stems } ?: StudioStems.Mix.unity(stems)

    /** Largura da linha do topo em pé: título ≥ 56 dp ao lado da chave A/B (84), da pílula e do ⋮ (44), em [widthDp]. */
    fun titleRoomDp(widthDp: Int, showAb: Boolean): Int =
        widthDp - 20 - studioPillMaxDp(showAb) - (if (showAb) 84 + 6 else 0) - 44 - 12

    fun boards(mode: StudioAudioMode, hasStems: Boolean): List<Board> = when (mode) {
        StudioAudioMode.VS -> listOf(Board.STEMS)
        StudioAudioMode.SYNTH -> listOf(Board.SYNTH)
        else -> if (hasStems) listOf(Board.STEMS, Board.SYNTH) else listOf(Board.SYNTH)
    }
}

/**
 * v7.3: envio do fader para o motor no máximo a cada 40 ms durante o arrasto; o valor final vai sempre ao soltar
 * (e só então é salvo em disco).
 */
internal class FaderThrottle(private val intervalMs: Long = 40L) {
    private var last = Long.MIN_VALUE / 2

    fun shouldSend(nowMs: Long): Boolean {
        if (nowMs - last < intervalMs) return false
        last = nowMs
        return true
    }

    fun reset() {
        last = Long.MIN_VALUE / 2
    }
}

/**
 * V7.7.3 — pílula do instrumento no visual enxuto do "Click R" do Cockpit (fundo #141F24, borda 1 dp #263840).
 * [oneLine] (retrato, largura total, 42 dp): [ícone] nome inteiro + selo "6 stems"/"sem stems" + ▼. Senão (coluna da
 * direita deitado, 44 dp): nome em cima, LED + selo embaixo, ▼ à direita — o nome não divide a linha com o selo.
 */
@Composable
internal fun StudioAudioPill(icon: String, trackName: String, stemsText: String, ledColor: Color, onClick: () -> Unit,
                             modifier: Modifier = Modifier, maxWidthDp: Int = STUDIO_PILL_MAX_DP, chevron: Boolean = false,
                             minHeightDp: Int = 44, oneLine: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.heightIn(min = minHeightDp.dp).widthIn(max = safeWidthDp(maxWidthDp).dp).clip(stageShape(12.dp))
            .background(CockpitTone.Card).border(1.dp, CockpitTone.Border, stageShape(12.dp))
            .stagePress(onClick = onClick).padding(start = 10.dp, end = 8.dp, top = 3.dp, bottom = 3.dp)
    ) {
        Text(icon, fontSize = 16.sp)
        Spacer(Modifier.width(8.dp))
        if (oneLine) PillOneLine(trackName, stemsText, ledColor, Modifier.weight(1f))
        else PillTwoLines(trackName, stemsText, ledColor, Modifier.weight(1f))
        if (chevron) Text("▼", color = CockpitTone.Icon, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun PillOneLine(trackName: String, stemsText: String, ledColor: Color, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(trackName, color = CockpitTone.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        PillBadge(stemsText, ledColor)
    }
}

@Composable
private fun PillTwoLines(trackName: String, stemsText: String, ledColor: Color, modifier: Modifier) {
    Column(modifier) {
        Text(trackName, color = CockpitTone.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
        PillBadge(stemsText, ledColor)
    }
}

/** Selo discreto: LED + "6 stems" / "sem stems" / "separando…". */
@Composable
private fun PillBadge(stemsText: String, ledColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StageLed(ledColor, size = 6)
        Spacer(Modifier.width(4.dp))
        Text(stemsText, color = CockpitTone.Icon, fontSize = 10.sp, maxLines = 1, softWrap = false, lineHeight = 13.sp)
    }
}

/** LED redondo com halo. */
@Composable
internal fun StageLed(color: Color, on: Boolean = true, size: Int = 8) {
    Box(
        Modifier.size(size.dp).shadow(if (on) 4.dp else 0.dp, CircleShape, ambientColor = color, spotColor = color)
            .clip(CircleShape).background(if (on) color else color.copy(alpha = 0.25f))
    )
}

/** Botão quadradinho M/S com LED (M vermelho, S âmbar). */
@Composable
internal fun MixLedButton(label: String, on: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(36.dp).clip(stageShape(8.dp))
            .background(if (on) color.copy(alpha = 0.9f) else BgDark)
            .border(1.dp, if (on) color else BorderSubtle, stageShape(8.dp))
            .stagePress(onClick = onClick)
    ) {
        Text(label, color = if (on) Color.Black else color, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
    }
}

/**
 * Fader horizontal limpo (estilo Moises): trilha luminosa ciano até o pegador redondo, % visível, trava magnética em
 * 100%, toque duplo no fader volta a 100%. [onChange] (arrasto, já com o throttle de 40 ms) e [onCommit] (soltar).
 */
@Composable
internal fun StageFader(
    value: Float,
    max: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var local by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    if (!dragging && local != value) local = value
    val throttle = remember { FaderThrottle() }
    val send by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    BoxWithConstraints(modifier.height(40.dp)) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val thumb = 22.dp
        Canvas(
            Modifier.fillMaxWidth().height(40.dp)
                .pointerInput(enabled, max, widthPx) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(onDoubleTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        local = 1f
                        commit(1f)
                    })
                }
                .pointerInput(enabled, max, widthPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { o ->
                            dragging = true
                            throttle.reset()
                            local = StudioMixer.fromFraction(o.x / widthPx, max)
                            send(local)
                        },
                        onDragEnd = { dragging = false; commit(local) },
                        onDragCancel = { dragging = false; commit(local) }
                    ) { pc, _ ->
                        pc.consume()
                        val before = local
                        local = StudioMixer.fromFraction(pc.position.x / widthPx, max)
                        if (local == 1f && before != 1f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (throttle.shouldSend(android.os.SystemClock.uptimeMillis())) send(local)
                    }
                }
        ) {
            val r = thumb.toPx() / 2f
            val y = size.height / 2f
            val usable = size.width - 2 * r
            val x = r + usable * (local / max).coerceIn(0f, 1f)
            val unityX = r + usable * (1f / max).coerceIn(0f, 1f)
            val track = 4.dp.toPx()
            drawRoundRect(Color(0xFF2A3340), Offset(r, y - track / 2), Size(usable, track), CornerRadius(track))
            val on = if (enabled) AccentCyan else TextSecondary
            drawRoundRect(on.copy(alpha = 0.25f), Offset(r, y - track * 1.5f), Size(x - r, track * 3), CornerRadius(track * 1.5f))
            drawRoundRect(on, Offset(r, y - track / 2), Size(x - r, track), CornerRadius(track))
            if (max > 1f) drawLine(TextSecondary, Offset(unityX, y - 9.dp.toPx()), Offset(unityX, y + 9.dp.toPx()), 1.5f)
            drawCircle(on.copy(alpha = 0.3f), r * 1.35f, Offset(x, y))
            drawCircle(Color.White, r, Offset(x, y))
            drawCircle(on, r * 0.42f, Offset(x, y))
        }
    }
}

/** Linha do mixer: ícone + nome, fader, %, M e S. */
@Composable
internal fun MixerRow(
    icon: String, name: String, value: Float, max: Float, muted: Boolean, solo: Boolean, audible: Boolean, playing: Boolean,
    onChange: (Float) -> Unit, onCommit: (Float) -> Unit, onMute: () -> Unit, onSolo: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(stageShape(12.dp)).background(BgDark).padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text(name, color = if (audible) TextPrimary else TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            ActivityBars(playing && audible && value > 0f)
            Spacer(Modifier.width(8.dp))
            Text(StudioMixer.percent(value), color = if (value == 1f) TextSecondary else AccentCyan, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(min = 40.dp))
            MixLedButton("M", muted, LedRed, onMute)
            Spacer(Modifier.width(6.dp))
            MixLedButton("S", solo, LedAmber, onSolo)
        }
        StageFader(value, max, enabled = true, onChange = onChange, onCommit = onCommit, modifier = Modifier.fillMaxWidth())
    }
}

/** Mini-barrinhas de atividade (só enquanto toca e a pista soa). */
@Composable
internal fun ActivityBars(active: Boolean) {
    val ms = StageUi.motionMs(420, rememberAnimScale())
    if (!active || ms == 0) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(14.dp)) {
            repeat(3) { Box(Modifier.width(3.dp).height(4.dp).background(if (active) AccentGreen else BorderSubtle)) }
        }
        return
    }
    val t = rememberInfiniteTransition(label = "atividade")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms), RepeatMode.Reverse), label = "b1")
    val b by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween((ms * 0.8f).toInt()), RepeatMode.Reverse), label = "b2")
    val c by t.animateFloat(0.5f, 0.9f, infiniteRepeatable(tween((ms * 1.3f).toInt()), RepeatMode.Reverse), label = "b3")
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(14.dp)) {
        for (h in listOf(a, b, c)) Box(Modifier.width(3.dp).height((14 * h).dp).background(AccentGreen))
    }
}

/** Tudo que a Central precisa (valores + ações), montado pela tela do Estúdio. */
internal class StudioCentralUi(
    val tracks: List<CentralTrack>,
    val displayed: Int,
    val playing: Boolean,
    val viewModes: List<StudioViewMode>,
    val viewMode: StudioViewMode,
    val percussion: Boolean,
    val quickTabOn: Boolean,
    val audioMode: StudioAudioMode,
    val synthVolume: Float,
    val soundFontName: String,
    // stems
    val stemNames: List<String>?,
    val stemsMix: StudioStems.Mix?,
    val stemsOn: Boolean,
    val stemsGenerating: Boolean,
    val stemsProgress: Float,
    val stemsPhase: String,
    val stemsError: String?,
    val packs: List<StudioModelStore.Pack>,
    val canSeparate: Boolean
)

internal class StudioCentralActions(
    val onSelectTrack: (Int) -> Unit,
    val onViewMode: (StudioViewMode) -> Unit,
    val onQuickTab: () -> Unit,
    val onTrackVolume: (Int, Float, Boolean) -> Unit,
    val onTrackMute: (Int) -> Unit,
    val onTrackSolo: (Int) -> Unit,
    val onSynthVolume: (Float) -> Unit,
    val onStemsMix: (StudioStems.Mix, Boolean) -> Unit,
    val onStemsOn: (Boolean) -> Unit,
    val onSeparate: (StudioModelStore.Pack) -> Unit,
    val onCancelSeparate: () -> Unit,
    /** v7.3: abre o Banco de SoundFonts (pacotes oficiais do GitHub, .sf2 do aparelho, padrão SONiVOX). */
    val onOpenSoundFonts: () -> Unit,
    val onDismiss: () -> Unit,
    /** v7.3: + Nova Pista (vazia, nos compassos atuais) e exclusão das pistas manuais (fica ao menos 1). */
    val onAddTrack: (StudioNewTrack.Kind) -> Unit = {},
    val onDeleteTrack: (Int) -> Unit = {}
)

@Composable
internal fun StudioCentralDialog(ui: StudioCentralUi, act: StudioCentralActions) {
    val boards = StudioCentralRules.boards(ui.audioMode, ui.stemNames != null)
    var board by remember(ui.audioMode) { mutableStateOf(boards.first()) }
    if (board !in boards) board = boards.first()
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    Dialog(onDismissRequest = act.onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = CardDark, shape = stageShape(18.dp), border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 620.dp).heightIn(max = maxH)
        ) {
            Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Faixas & Mixer", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = act.onDismiss) { Text("Fechar", color = AccentCyan) }
                }
                // 1) Pistas exibidas + visualização + editor rápido
                Text("PARTITURA", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                // v7.3: lista de pistas + "+ Nova Pista" em composable próprio (o diálogo é dívida congelada do dexdump)
                StudioCentralTrackList(ui, act)
                StageSegmented(
                    options = ui.viewModes.map { it.label }, selected = ui.viewModes.indexOf(ui.viewMode), fontSize = 11,
                    modifier = Modifier.fillMaxWidth(),
                    enabledAt = { i -> !(ui.percussion && ui.viewModes[i] == StudioViewMode.TAB) },
                    onSelect = { i -> act.onViewMode(ui.viewModes[i]) }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(stageShape(10.dp)).background(BgDark)
                        .border(1.dp, if (ui.quickTabOn) AccentCyan else BorderSubtle, stageShape(10.dp))
                        .stagePress(onClick = act.onQuickTab).padding(horizontal = 10.dp)
                ) {
                    StageLed(AccentCyan, on = ui.quickTabOn)
                    Spacer(Modifier.width(8.dp))
                    Text(if (ui.quickTabOn) "✎ Editor rápido TAB ligado — toque numa nota" else "✎ Editor rápido TAB",
                        color = if (ui.quickTabOn) AccentCyan else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                // 2) Separação em 1 toque
                if (ui.stemNames == null) {
                    Text("STEMS", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    when {
                        ui.stemsGenerating -> {
                            Text("Separando instrumentos… ${(ui.stemsProgress * 100).toInt()}% · ${ui.stemsPhase}", color = LedAmber, fontSize = 12.sp)
                            LinearProgressIndicator(progress = { ui.stemsProgress }, modifier = Modifier.fillMaxWidth(), color = LedAmber)
                            Text("Roda em segundo plano: pode fechar esta tela ou apagar o aparelho.", color = TextSecondary, fontSize = 11.sp)
                            TextButton(onClick = act.onCancelSeparate) { Text("Cancelar", color = LedRed) }
                        }
                        !ui.canSeparate -> Text("Vincule um VS a esta música no Setlist para separar os instrumentos.",
                            color = TextSecondary, fontSize = 12.sp)
                        ui.packs.isEmpty() -> Text("Baixe o pacote HD ou Rápido em ⋮ → Transcrever para separar os instrumentos.",
                            color = TextSecondary, fontSize = 12.sp)
                        else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ui.packs.forEach { p ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).clip(stageShape(12.dp))
                                        .background(LedAmber.copy(alpha = 0.18f)).border(1.dp, LedAmber, stageShape(12.dp))
                                        .stagePress { act.onSeparate(p) }.padding(8.dp)
                                ) {
                                    Text("Separar Instrumentos (${if (p == StudioModelStore.Pack.HD) "HD" else "Rápido"})",
                                        color = LedAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    ui.stemsError?.let { Text(it, color = LedRed, fontSize = 12.sp) }
                }

                // 3) Mixer por instrumento
                Text("MIXER", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (boards.size > 1) {
                    StageSegmented(
                        options = listOf("Pistas Stems", "Pistas Synth"), selected = boards.indexOf(board), fontSize = 12,
                        modifier = Modifier.fillMaxWidth(), onSelect = { board = boards[it] }
                    )
                }
                when (board) {
                    StudioCentralRules.Board.STEMS -> {
                        val names = ui.stemNames
                        // v7.3 (revisão): mistura salva com outro número de stems não pode estourar o índice
                        val mix = names?.let { StudioCentralRules.safeMix(it.size, ui.stemsMix) }
                        if (names == null || mix == null) {
                            Text("Sem stems nesta música: o VS toca inteiro.", color = TextSecondary, fontSize = 12.sp)
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StageLed(AccentGreen, on = ui.stemsOn)
                                Spacer(Modifier.width(6.dp))
                                Text(if (ui.stemsOn) "Stems no lugar do VS (0–150%, limiter −1 dBFS)" else "Stems desligados: o VS toca inteiro",
                                    color = TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = { act.onStemsOn(!ui.stemsOn) }) {
                                    Text(if (ui.stemsOn) "Desligar" else "Ligar", color = AccentCyan, fontSize = 12.sp)
                                }
                            }
                            names.forEachIndexed { i, n ->
                                MixerRow(
                                    icon = stemIcon(n), name = StudioStems.label(n), value = mix.gains.getOrElse(i) { 1f },
                                    max = StudioStems.Mix.MAX_GAIN, muted = mix.mute.getOrElse(i) { false }, solo = mix.solo.getOrElse(i) { false },
                                    audible = stemAudible(mix, i), playing = ui.playing,
                                    onChange = { v -> act.onStemsMix(mix.copy().also { it.gains[i] = v }, false) },
                                    onCommit = { v -> act.onStemsMix(mix.copy().also { it.gains[i] = v }, true) },
                                    onMute = { act.onStemsMix(mix.copy().also { it.mute[i] = !it.mute[i] }, true) },
                                    onSolo = { act.onStemsMix(mix.copy().also { it.solo[i] = !it.solo[i] }, true) }
                                )
                            }
                        }
                    }
                    StudioCentralRules.Board.SYNTH -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Synth geral", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(84.dp))
                            StageFader(ui.synthVolume, 1.5f, enabled = true, onChange = act.onSynthVolume, onCommit = act.onSynthVolume,
                                modifier = Modifier.weight(1f))
                            Text(StudioMixer.percent(ui.synthVolume), color = TextPrimary, fontSize = 12.sp, modifier = Modifier.widthIn(min = 40.dp))
                        }
                        if (ui.tracks.isEmpty()) Text("Esta partitura não tem faixas para o synth tocar.", color = TextSecondary, fontSize = 12.sp)
                        ui.tracks.forEach { t ->
                            MixerRow(
                                icon = t.icon, name = t.name, value = t.volume, max = 1f, muted = t.muted, solo = t.solo,
                                audible = t.audible, playing = ui.playing && ui.audioMode.usesSynth,
                                onChange = { v -> act.onTrackVolume(t.index, v, false) },
                                onCommit = { v -> act.onTrackVolume(t.index, v, true) },
                                onMute = { act.onTrackMute(t.index) }, onSolo = { act.onTrackSolo(t.index) }
                            )
                        }
                        StudioTimbresButton(ui.soundFontName, act.onOpenSoundFonts)
                    }
                }
                Text("Toque duplo no fader volta a 100%. Sair do Estúdio devolve o Palco ao VS original.",
                    color = TextSecondary, fontSize = 10.sp)
            }
        }
    }
}

private fun stemAudible(mix: StudioStems.Mix, i: Int): Boolean =
    if (mix.solo.any { it }) mix.solo.getOrElse(i) { false } else !mix.mute.getOrElse(i) { false }

internal fun stemIcon(name: String): String = when (name) {
    "drums" -> "🥁"
    "bass" -> "🎸"
    "vocals" -> "🎤"
    "guitar" -> "🎸"
    "piano" -> "🎹"
    else -> "🎛"
}

/** Ponto de entrada usado por testes de layout (largura mínima da pílula + toque). */
internal const val STUDIO_PILL_MAX_DP = 168

/** V7.7.1: pílula larga do retrato (ocupa a linha; o limite real é a largura da tela). */
internal const val STUDIO_PILL_WIDE_DP = 1200

/**
 * V7.7.1 (crash S25 "Can't represent a size of 1610612736 in Constraints"): a V7.7 passava Int.MAX_VALUE / 4 dp como
 * largura máxima — × densidade 3 = 1 610 612 733 px, acima do limite das Constraints. Toda largura/altura em dp vinda de
 * conta passa por aqui: finita e ≤ [MAX_LAYOUT_DP] (× densidade 4 = 16 000 px, muito abaixo de 262 143 px).
 */
internal const val MAX_LAYOUT_DP = 4000
internal fun safeWidthDp(dp: Int): Int = dp.coerceIn(0, MAX_LAYOUT_DP)

/** v7.3: botão de console "Timbres (.sf2)" — ícone de teclado, LED ciano, nome do banco ativo. */
@Composable
internal fun StudioTimbresButton(soundFontName: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(stageShape(12.dp))
            .background(AccentCyan.copy(alpha = 0.10f)).border(1.dp, AccentCyan.copy(alpha = 0.6f), stageShape(12.dp))
            .stagePress(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text("🎹", fontSize = 18.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Timbres (.sf2)", color = AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(soundFontName.ifBlank { "carregando…" }, color = TextSecondary, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        StageLed(AccentCyan, on = soundFontName.isNotBlank())
    }
}

/**
 * v7.3: Banco de SoundFonts (.sf2) — os pacotes oficiais do Release `soundfonts` do GitHub (baixar com progresso e
 * ativar em 1 toque, mesmo downloader de antes), importar um .sf2 do aparelho e restaurar o padrão SONiVOX GM.
 */
@Composable
internal fun StudioSoundFontBankDialog(
    soundFontName: String,
    onSoundFontChanged: (String) -> Unit,
    onImport: () -> Unit,
    onDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = CardDark, shape = stageShape(18.dp), border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 620.dp).heightIn(max = maxH)
        ) {
            Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Banco de SoundFonts (.sf2)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Ativa agora: ${soundFontName.ifBlank { "carregando…" }}", color = AccentCyan, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = onDismiss) { Text("Fechar", color = AccentCyan) }
                }
                Text("PACOTES OFICIAIS (GitHub · Release soundfonts)", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                StudioSoundFontPacks(onSoundFontChanged = onSoundFontChanged, onDefaultSoundFont = onDefault)
                Text("DO APARELHO", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                BankAction("📂", "Importar .sf2 do aparelho", "Até 256 MB · lido direto pelo motor, entra no Backup .ZIP", AccentCyan, onImport)
                BankAction("↺", "Restaurar Padrão (SONiVOX GM)", "Banco embutido, leve (1,3 MB)", TextSecondary, onDefault)
            }
        }
    }
}

@Composable
private fun BankAction(icon: String, title: String, hint: String, color: Color, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(stageShape(12.dp)).background(BgDark)
            .border(1.dp, BorderSubtle, stageShape(12.dp)).stagePress(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(icon, fontSize = 16.sp, color = color)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(hint, color = TextSecondary, fontSize = 11.sp)
        }
    }
}

/** v7.3 (revisão): largura máxima da pílula conforme a linha do topo (com a chave A/B ela encolhe). */
internal fun studioPillMaxDp(showAb: Boolean): Int = if (showAb) 132 else STUDIO_PILL_MAX_DP
