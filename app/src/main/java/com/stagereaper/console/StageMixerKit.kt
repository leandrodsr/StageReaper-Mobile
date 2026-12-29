package com.stagereaper.console

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v7.5 — kit visual do Mixer do Estúdio aplicado ao Palco (Metrônomo e MAPA DO VS): superfícies em ardósia com borda
 * de 1 dp e cantos de 14–16 dp, faders ciano com pegador branco de anel ciano, botões táteis no estilo M/S e números
 * tabulares (largura fixa por dígito). Todas as cores vêm da skin ativa (no tema Estúdio: #12181B/#0D1316/#182024,
 * ciano #00E5FF), então Heavy Metal / Hard Rock continuam coerentes.
 */
internal val TabularNums = TextStyle(fontFeatureSettings = "tnum")

/** Painel externo (como o do Mixer). */
@Composable
internal fun MixerPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(stageShape(16.dp)).background(CardDark)
            .border(1.dp, BorderSubtle, stageShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

/** Cartão interno (linha do Mixer). */
@Composable
internal fun MixerInset(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(stageShape(14.dp)).background(BgDark)
            .border(1.dp, BorderSubtle.copy(alpha = 0.6f), stageShape(14.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/** Título de seção do painel (ciano, caixa alta) + complemento à direita. */
@Composable
internal fun MixerHeader(title: String, trailing: String? = null, trailingColor: Color = TextSecondary) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Text(title, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            maxLines = 1, modifier = Modifier.weight(1f))
        if (trailing != null) {
            androidx.compose.material3.Text(trailing, color = trailingColor, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, textAlign = TextAlign.End)
        }
    }
}

/**
 * Botão tátil no estilo M/S do Mixer: fundo escuro e borda; aceso = cor da função cheia com texto preto. Pressionar
 * encolhe e vibra ([stagePress]), feedback imediato mesmo antes do motor responder.
 */
@Composable
internal fun TactileButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    accent: Color = AccentCyan,
    minWidth: Dp = 44.dp,
    height: Dp = 40.dp,
    fontSize: Int = 13,
    enabled: Boolean = true
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.widthIn(min = minWidth).height(height).clip(stageShape(10.dp))
            .background(if (active) accent.copy(alpha = 0.9f) else BgDark)
            .border(1.dp, if (active) accent else if (enabled) accent.copy(alpha = 0.45f) else BorderSubtle, stageShape(10.dp))
            .stagePress(enabled = enabled, onClick = onClick)
            .semantics { if (active) selected = true }
            .padding(horizontal = 10.dp)
    ) {
        androidx.compose.material3.Text(
            label, color = if (active) Color.Black else if (enabled) accent else TextSecondary,
            fontWeight = FontWeight.ExtraBold, fontSize = fontSize.sp, maxLines = 1, style = TabularNums
        )
    }
}

/** Segmentado tátil (ex.: Fixo | Variável, 4/4 | 6/8 | 12/8 | 3/4). */
@Composable
internal fun TactileSegmented(options: List<String>, selected: Int, accent: Color, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, label ->
            TactileButton(label, onClick = { if (i != selected) onSelect(i) }, active = i == selected, accent = accent,
                modifier = Modifier.weight(1f), fontSize = 12)
        }
    }
}

/**
 * Fader ciano com sinal (ex.: Ajuste fino −100…+100 ms): trilha arredondada, preenchimento a partir do zero, pegador
 * branco com anel ciano; toque duplo volta ao zero. [onChange] no arrasto, [onCommit] ao soltar.
 */
@Composable
internal fun MixerRangeSlider(
    value: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    zero: Float = 0f
) {
    var local by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    if (!dragging && local != value) local = value
    val send by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    fun at(x: Float, w: Float): Float = (min + (max - min) * (x / w).coerceIn(0f, 1f))
    BoxWithConstraints(modifier.height(40.dp)) {
        val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        Canvas(
            Modifier.fillMaxWidth().height(40.dp)
                .pointerInput(min, max, w) {
                    detectTapGestures(
                        onDoubleTap = { local = zero; commit(zero) },
                        onTap = { o -> local = at(o.x, w); commit(local) }
                    )
                }
                .pointerInput(min, max, w) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = true; local = at(o.x, w); send(local) },
                        onDragEnd = { dragging = false; commit(local) },
                        onDragCancel = { dragging = false; commit(local) }
                    ) { pc, _ ->
                        pc.consume()
                        local = at(pc.position.x, w)
                        send(local)
                    }
                }
        ) {
            val r = 11.dp.toPx()
            val y = size.height / 2f
            val usable = size.width - 2 * r
            fun xOf(v: Float) = r + usable * ((v - min) / (max - min)).coerceIn(0f, 1f)
            val track = 4.dp.toPx()
            drawRoundRect(Color(0xFF2A3340), Offset(r, y - track / 2), Size(usable, track), CornerRadius(track))
            val x0 = xOf(zero)
            val x = xOf(local)
            val left = minOf(x0, x)
            drawRoundRect(AccentCyan.copy(alpha = 0.25f), Offset(left, y - track * 1.5f), Size(kotlin.math.abs(x - x0), track * 3),
                CornerRadius(track * 1.5f))
            drawRoundRect(AccentCyan, Offset(left, y - track / 2), Size(kotlin.math.abs(x - x0), track), CornerRadius(track))
            drawLine(TextSecondary, Offset(x0, y - 9.dp.toPx()), Offset(x0, y + 9.dp.toPx()), 1.5f)
            drawCircle(AccentCyan.copy(alpha = 0.3f), r * 1.35f, Offset(x, y))
            drawCircle(Color.White, r, Offset(x, y))
            drawCircle(AccentCyan, r * 0.42f, Offset(x, y))
        }
    }
}

/** Linha "rótulo · fader · valor tabular" (mesma geometria da linha "Synth geral" do Mixer). */
@Composable
internal fun MixerValueRow(label: String, value: String, fader: @Composable (Modifier) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)) {
        androidx.compose.material3.Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.widthIn(min = 76.dp))
        fader(Modifier.weight(1f))
        androidx.compose.material3.Text(value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End, style = TabularNums, modifier = Modifier.widthIn(min = 52.dp))
    }
}
