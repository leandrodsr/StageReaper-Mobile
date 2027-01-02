package com.stagereaper.console

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** v7.8c — regras puras da grade de faders do Palco (Master, VS e Click; os stems do Estúdio não entram aqui). */
internal object FaderBlocks {
    const val LIST = 0
    const val BLOCKS = 1
    private const val KEY = "mixer_view"

    /** Mesma faixa dos controles de sempre (0–130%). */
    const val MAX = 1.3f
    const val BLOCK_DP = 92
    const val STEP_DP = 40
    const val STEP_LANDSCAPE_DP = 36
    const val GAP_DP = 6
    /** v7.8c-ui: deitado o bloco encolhe para −/+ e o roteamento subirem; o arrasto é relativo à altura e continua igual. */
    const val BLOCK_LANDSCAPE_DP = 64
    fun blockDp(twoColumns: Boolean): Int = if (twoColumns) BLOCK_LANDSCAPE_DP else BLOCK_DP
    fun stepDp(twoColumns: Boolean): Int = if (twoColumns) STEP_LANDSCAPE_DP else STEP_DP

    /** Master acima de 100%: 1 = ganho extra (âmbar), 2 = risco de distorcer a saída (vermelho), 0 = normal. */
    fun boost(value: Float): Int = Math.round(value * 100).let { if (it <= 100) 0 else if (it < 120) 1 else 2 }
    fun boostColor(value: Float): Color? = when (boost(value)) { 0 -> null; 1 -> AccentAmber; else -> AccentRed }

    /** O card da saída inteiro em "Blocos": título com o seletor, blocos, −/+ e os 2 canais, sem rolar. */
    fun outputCardDp(twoColumns: Boolean): Int = 2 * MixerFit.PAD_DP + MixerFit.TOGGLE_DP + GAP_DP + blockDp(twoColumns) + GAP_DP + stepDp(twoColumns) +
        MixerFit.ROUTES_GAP_DP + 2 * MixerFit.ROUTE_DP
    fun firstScreenDp(twoColumns: Boolean): Int = MixerFit.PANE_PAD_DP + outputCardDp(twoColumns)

    fun clamp(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, MAX) else 0f

    /** Arrasto relativo (não pula para o dedo): subir a altura toda do bloco = faixa inteira. */
    fun afterDrag(value: Float, dyPx: Float, heightPx: Float): Float = if (heightPx <= 0f) clamp(value) else clamp(value - dyPx / heightPx * MAX)

    /**
     * v7.8c-ui (P0 do S25): o dedo que rola a tela passa por cima dos blocos e mudava o volume (Click de 50% para 95%). Agora o
     * bloco só arrasta depois de segurado parado por [HOLD_MS]; antes disso o gesto é da rolagem.
     */
    const val HOLD_MS = 300L
    fun isScroll(movedPx: Float, slopPx: Float): Boolean = movedPx > slopPx

    /** O que o bloco faz com o gesto: null = ainda esperando; true = arrasta o volume; false = é rolagem ou toque solto. */
    fun drags(heldMs: Long, movedPx: Float, slopPx: Float, pressed: Boolean): Boolean? = when {
        !pressed || isScroll(movedPx, slopPx) -> false
        heldMs >= HOLD_MS -> true
        else -> null
    }

    /** −/+ de 5 em 5%, caindo sempre no múltiplo. */
    fun step(value: Float, up: Boolean): Float = clamp((Math.round(value * 20f) + if (up) 1 else -1) / 20f)

    fun fraction(value: Float): Float = clamp(value) / MAX
    /** Topo da linha do valor dentro da área da barra: nunca sobe para o cabeçalho nem some embaixo. */
    fun lineTop(heightPx: Float, linePx: Float, value: Float): Float = (heightPx - linePx).coerceAtLeast(0f) * (1f - fraction(value))
    fun percent(value: Float): String = "${Math.round(value * 100)}%"

    fun loadView(context: Context): Int =
        if (context.getSharedPreferences(ShowMode.PREFS, Context.MODE_PRIVATE).getInt(KEY, LIST) == BLOCKS) BLOCKS else LIST

    fun saveView(context: Context, view: Int) =
        context.getSharedPreferences(ShowMode.PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, view).apply()
}

/** v7.8c-ui — medidas do Mixer: em pé os 4 presets, e deitado os 2 canais, cabem inteiros na primeira tela do S25. */
internal object MixerFit {
    const val PANE_PAD_DP = 12
    const val PAD_DP = 10
    const val TOGGLE_DP = 32
    const val ROUTES_GAP_DP = 8
    const val ROUTE_DP = 38
    const val HEAD_DP = 20
    /** Linha do preset, com o "↺ Desfazer": altura fixa, nada desce quando ele aparece. */
    const val PRESET_LINE_DP = 30
    const val TABS_DP = 38
    const val TILE_DP = 44
    const val GAP_DP = 8

    fun inputCardDp(): Int = 2 * PAD_DP + HEAD_DP + PRESET_LINE_DP + TABS_DP + GAP_DP + 2 * TILE_DP + GAP_DP
    fun portraitDp(): Int = 3 * PANE_PAD_DP + FaderBlocks.outputCardDp(false) + inputCardDp()
}

/** Card do Mixer: o mesmo desenho do [ConsoleCard] com margem menor. */
@Composable
internal fun MixerCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = stageShape(14.dp), color = CardDark, border = BorderStroke(1.dp, BorderSubtle), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(MixerFit.PAD_DP.dp), content = content)
    }
}

internal class FaderBlock(val label: String, val spoken: String, val value: Float, val color: Color, val onChange: (Float) -> Unit, val alert: Color? = null)

/** Volumes e canais da saída do app, com os comandos de sempre. */
internal class MixerOutput(
    val destination: String, val master: Float, val vs: Float, val vsRoute: Int, val click: Float, val clickRoute: Int,
    val onMaster: (Float) -> Unit, val onVs: (Float) -> Unit, val onVsRoute: (Int) -> Unit, val onClick: (Float) -> Unit, val onClickRoute: (Int) -> Unit
)

@Composable
internal fun MixerOutputPane(o: MixerOutput) {
    val context = LocalContext.current
    var view by remember { mutableIntStateOf(FaderBlocks.loadView(context)) }
    MixerCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("SAÍDA DO APP", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
            StageSegmented(listOf("Lista", "Blocos"), view, { view = it; FaderBlocks.saveView(context, it) }, Modifier.width(150.dp), height = MixerFit.TOGGLE_DP.dp)
        }
        if (view == FaderBlocks.BLOCKS) BlocksView(o) else ListView(o)
    }
}

@Composable
private fun BlocksView(o: MixerOutput) {
    StageBlockFaderGrid(
        listOf(
            FaderBlock("Master", "Master da saída", o.master, StageTrackColors.MASTER, o.onMaster, FaderBlocks.boostColor(o.master)),
            FaderBlock("VS", "Volume do VS", o.vs, StageTrackColors.VS, o.onVs),
            FaderBlock("Click", "Volume do Click", o.click, StageTrackColors.CLICK, o.onClick)
        ),
        Modifier.padding(top = FaderBlocks.GAP_DP.dp, bottom = MixerFit.ROUTES_GAP_DP.dp).stageEnter()
    )
    RoutingSelectorRow("Canal VS:", o.vsRoute, MixerFit.ROUTE_DP, o.onVsRoute)
    RoutingSelectorRow("Canal Click:", o.clickRoute, MixerFit.ROUTE_DP, o.onClickRoute)
}

@Composable
private fun ListView(o: MixerOutput) {
    Text("Monitoramento direto feito pela ${o.destination}. Ajuste aqui o que sai do celular:", color = TextSecondary, fontSize = 11.sp,
        modifier = Modifier.padding(bottom = 10.dp))
    val range = 0f..FaderBlocks.MAX
    val boost = FaderBlocks.boostColor(o.master)
    MixerSliderRow("Master Saída", FaderBlocks.percent(o.master) + if (boost != null) " ▲" else "", o.master, range, boost ?: AccentCyan, o.onMaster)
    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))
    MixerSliderRow("Backing Track (VS)", FaderBlocks.percent(o.vs), o.vs, range, AccentCyan, o.onVs)
    RoutingSelectorRow("Canal VS:", o.vsRoute, o.onVsRoute)
    HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 6.dp))
    MixerSliderRow("Metrônomo (Click)", FaderBlocks.percent(o.click), o.click, range, AccentGreen, o.onClick)
    RoutingSelectorRow("Canal Click:", o.clickRoute, o.onClickRoute)
}

/** Blocos lado a lado: segure e arraste para cima/baixo, ou use −/+. O preenchimento é só desenho (nada recompõe o layout). */
@Composable
internal fun StageBlockFaderGrid(blocks: List<FaderBlock>, modifier: Modifier = Modifier) {
    val stepH = FaderBlocks.stepDp(LocalPaneTwoColumns.current).dp
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (b in blocks) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FaderBlocks.GAP_DP.dp)) {
            FaderTile(b)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TactileButton("−", onClick = { b.onChange(FaderBlocks.step(b.value, false)) }, accent = b.color, height = stepH,
                    minWidth = 36.dp, modifier = Modifier.weight(1f).semantics { contentDescription = "Baixar ${b.spoken}" })
                TactileButton("+", onClick = { b.onChange(FaderBlocks.step(b.value, true)) }, accent = b.color, height = stepH,
                    minWidth = 36.dp, modifier = Modifier.weight(1f).semantics { contentDescription = "Subir ${b.spoken}" })
            }
        }
    }
}

@Composable
private fun FaderTile(b: FaderBlock) {
    val value by rememberUpdatedState(b.value)
    val change by rememberUpdatedState(b.onChange)
    var held by remember { mutableStateOf(false) }
    val edge = b.alert ?: b.color.copy(alpha = if (held) 1f else 0.45f)
    val haptics = LocalHapticFeedback.current
    val side = LocalPaneTwoColumns.current
    Column(
        Modifier.fillMaxWidth().height(FaderBlocks.blockDp(side).dp).clip(stageShape(14.dp)).background(BgDark)
            .border(if (held) 2.dp else 1.dp, edge, stageShape(14.dp))
            .semantics {
                contentDescription = b.spoken + if (b.alert != null) ", acima de 100%" else ""
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..FaderBlocks.MAX)
                setProgress { change(FaderBlocks.clamp(it)); true }
            }
            .pointerInput(Unit) {
                holdToDrag({ held = it; if (it) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }, { value }) { change(it) }
            }
    ) {
        // v7.8e: nome e valor num cabeçalho próprio; a barra só existe abaixo dele, em qualquer tamanho de letra
        FaderTileHead(b, side)
        val dash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) }
        Box(Modifier.fillMaxWidth().weight(1f).drawBehind {
            val line = 3.dp.toPx()
            val top = FaderBlocks.lineTop(size.height, line, value)
            drawRect(b.color.copy(alpha = 0.10f))
            drawRect(b.color.copy(alpha = 0.30f), Offset(0f, top), Size(size.width, size.height - top))
            drawRect(b.color, Offset(0f, top), Size(size.width, line))
            // 100%: o músico vê onde termina o volume normal e começa o ganho extra
            val one = FaderBlocks.lineTop(size.height, line, 1f) + line / 2f
            drawLine(TextPrimary.copy(alpha = 0.75f), Offset(0f, one), Offset(size.width, one), 1.dp.toPx(), pathEffect = dash)
        })
    }
}

/** Nome e valor: em pé um embaixo do outro; deitado na mesma linha, para sobrar barra no bloco baixo. */
@Composable
private fun FaderTileHead(b: FaderBlock, side: Boolean) {
    val percent: @Composable () -> Unit = {
        Text(FaderBlocks.percent(b.value) + if (b.alert != null && !side) " ▲" else "", color = b.alert ?: TextPrimary, fontSize = if (side) 13.sp else 18.sp,
            lineHeight = if (side) 16.sp else 21.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false, style = TabularNums)
    }
    val name: @Composable () -> Unit = {
        Text(b.label, color = TextPrimary, fontSize = if (side) 11.sp else 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
    if (side) Row(Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, top = 5.dp, bottom = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) { name(); percent() }
    else Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 5.dp, bottom = 3.dp)) { name(); percent() }
}

/** Espera [FaderBlocks.HOLD_MS] com o dedo parado; só então consome o gesto e arrasta. Rolagem e toque solto passam direto. */
private suspend fun PointerInputScope.holdToDrag(onHeld: (Boolean) -> Unit, start: () -> Float, onValue: (Float) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val slop = viewConfiguration.touchSlop
    val lost = withTimeoutOrNull(FaderBlocks.HOLD_MS) {
        while (true) {
            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            val moved = if (c == null) 0f else (c.position - down.position).getDistance()
            if (FaderBlocks.drags(0L, moved, slop, c != null && c.pressed && !c.isConsumed) == false) break
        }
        true
    }
    if (lost != null) return@awaitEachGesture
    onHeld(true)
    var v = start()
    try {
        drag(down.id) { ch ->
            v = FaderBlocks.afterDrag(v, ch.positionChange().y, size.height.toFloat())
            ch.consume()
            onValue(v)
        }
    } finally {
        onHeld(false)
    }
}
