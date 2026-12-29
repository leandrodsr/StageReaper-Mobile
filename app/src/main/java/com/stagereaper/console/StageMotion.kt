package com.stagereaper.console

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v7.3 — botões interativos do polimento profissional (só Compose; nada lê o motor de áudio por quadro):
 * toque com vibração curta e escala 0,96 em 100 ms; chaves segmentadas com pílula deslizante (150 ms).
 * Com "remover animações" do Android as durações viram 0 (sem perder a vibração nem o estado).
 */
@Composable
fun Modifier.stagePress(enabled: Boolean = true, haptic: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val ms = StageUi.motionMs(StageUi.PRESS_MS, rememberAnimScale())
    val scale by animateFloatAsState(
        if (pressed && enabled) StageUi.PRESS_SCALE else 1f,
        if (ms == 0) snap() else tween(ms), label = "toque"
    )
    val feedback = LocalHapticFeedback.current
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = LocalIndication.current, enabled = enabled,
            role = androidx.compose.ui.semantics.Role.Button) {   // v7.9: o TalkBack anuncia "botão"
            if (haptic) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/** v7.8c — entrada suave de um bloco (opacidade + 8 dp) só na camada da GPU: não mede nem recompõe durante a animação. */
@Composable
fun Modifier.stageEnter(): Modifier {
    val ms = StageUi.motionMs(180, rememberAnimScale())
    val p = remember { androidx.compose.animation.core.Animatable(if (ms == 0) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (p.value < 1f) p.animateTo(1f, tween(ms)) }
    return this.graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 8.dp.toPx() }
}

/**
 * Chave segmentada com pílula deslizante. [selected] = −1 deixa todas apagadas (ex.: A/B desligado).
 * Segmentos de mesma largura; [enabledAt] desliga segmentos sem sumir com eles.
 */
@Composable
fun StageSegmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = AccentCyan,
    height: Dp = 44.dp,
    fontSize: Int = 12,
    enabledAt: (Int) -> Boolean = { true }
) {
    if (options.isEmpty()) return
    val ms = StageUi.motionMs(StageUi.SEGMENT_MS, rememberAnimScale())
    BoxWithConstraints(
        modifier = modifier.height(height).clip(stageShape(12.dp)).background(BgDark).padding(3.dp)
    ) {
        val segW = maxWidth / options.size
        val target = segW * selected.coerceAtLeast(0)
        val x by animateDpAsState(target, if (ms == 0) snap() else tween(ms), label = "pilula")
        val pillAlpha by animateFloatAsState(if (selected >= 0) 1f else 0f, if (ms == 0) snap() else tween(ms), label = "pilulaAlfa")
        Box(
            Modifier.offset(x = x).width(segW).fillMaxHeight().alpha(pillAlpha).clip(stageShape(10.dp)).background(accent)
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val enabled = enabledAt(i)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxHeight().clip(stageShape(10.dp))
                        .stagePress(enabled = enabled) { onSelect(i) }
                ) {
                    Text(
                        label, color = when {
                            on -> Color.Black
                            enabled -> TextPrimary
                            else -> TextSecondary.copy(alpha = 0.45f)
                        },
                        fontSize = fontSize.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
