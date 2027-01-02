package com.stagereaper.console

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * v7.8c-ui — cores de Gravar e Vídeo. Vermelho é só do REC, ciano é VS e seleção, verde é Click/OK e âmbar é aviso. Nas skins
 * Heavy Metal e Hard Rock os fundos e destaques seguem a skin; o vermelho do REC é o mesmo em todas.
 */
internal object RecPalette {
    val REC = Color(0xFFFF3B30)
    val ICE = Color(0xFFE8EEF2)
    private fun of(studio: Long, skin: Color): Color = if (StageSkinState.skin == StageSkinId.STUDIO) Color(studio) else skin
    val bg: Color get() = of(0xFF0B0F12, BgDark)
    val card: Color get() = of(0xFF131A20, CardDark)
    val line: Color get() = of(0xFF243038, BorderSubtle)
    val deck: Color get() = of(0xFF0D1115, BgDark)
    val cyan: Color get() = of(0xFF00D4FF, AccentCyan)
    val green: Color get() = of(0xFF22C55E, AccentGreen)
    val amber: Color get() = of(0xFFF59E0B, AccentAmber)
}

/** Medidas e estados do botão REC (Kotlin puro, conferido na JVM). Tudo em dp; [morph] 0 = círculo parado, 1 = quadrado gravando. */
internal object RecButtonSpec {
    const val RING_DP = 3f
    const val GAP_DP = 4f
    /** Espaço do halo em volta do anel: nada encosta nele nem é cortado. */
    const val HALO_DP = 10f
    const val MORPH_MS = 220
    const val PULSE_MS = 1100
    const val PRESS_SCALE = 0.92f
    /** Toque duplo sem querer não começa e para em seguida. */
    const val DEBOUNCE_MS = 400L

    fun outerDp(size: Float): Float = size + 2 * HALO_DP
    fun coreDp(size: Float, morph: Float): Float = mix(size - 2 * (RING_DP + GAP_DP), size * 0.38f, morph)
    fun cornerDp(size: Float, morph: Float): Float = mix(coreDp(size, 0f) / 2f, size * 0.09f, morph).coerceAtMost(coreDp(size, morph) / 2f)
    fun haloAlpha(pulse: Float, level: Float): Float = (0.24f + 0.22f * unit(pulse) + 0.30f * unit(level)).coerceAtMost(0.76f)
    fun haloRadiusDp(size: Float, pulse: Float, level: Float): Float = size / 2f + 3f + 3f * unit(pulse) + 4f * unit(level)
    fun description(recording: Boolean): String = if (recording) "Parar e salvar a gravação" else "Gravar"

    private fun unit(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * unit(t)
}

/**
 * O REC único do app (Gravar e Vídeo): anel gelo, núcleo vermelho que vira quadrado ao gravar, toque elástico com vibração e
 * halo contínuo. [level] (0..1) engorda o halo com o som; é lido só no desenho, sem recompor a tela.
 */
@Composable
internal fun StageRecButton(recording: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, sizeDp: Float = 72f, level: () -> Float = { 0f }) {
    val toggle = rememberDebouncedAction(RecButtonSpec.DEBOUNCE_MS, onToggle)
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val ms = StageUi.motionMs(RecButtonSpec.MORPH_MS, rememberAnimScale())
    val morph = animateFloatAsState(if (recording) 1f else 0f, tween(ms), label = "rec_forma")
    Box(modifier.size(RecButtonSpec.outerDp(sizeDp).dp), contentAlignment = Alignment.Center) {
        if (recording) RecHalo(sizeDp, still = ms == 0, level)
        Box(Modifier.size(sizeDp.dp).pressScale(interaction, RecButtonSpec.PRESS_SCALE).clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                toggle()
            }
            .semantics { contentDescription = RecButtonSpec.description(recording) }) {
            Canvas(Modifier.fillMaxSize()) { recFace(sizeDp, morph.value) }
        }
    }
}

/** Anel e núcleo; o gradiente é do centro para a borda do núcleo, só o bastante para dar volume. */
private fun DrawScope.recFace(sizeDp: Float, morph: Float) {
    val ring = RecButtonSpec.RING_DP.dp.toPx()
    drawCircle(Color.Black.copy(alpha = 0.55f))
    drawCircle(RecPalette.ICE, size.minDimension / 2f - ring / 2f, style = Stroke(ring))
    val core = RecButtonSpec.coreDp(sizeDp, morph).dp.toPx()
    val fill = Brush.radialGradient(listOf(Color(0xFFFF5A4F), RecPalette.REC, Color(0xFFD92B21)), center, core * 0.72f)
    drawRoundRect(fill, Offset(center.x - core / 2f, center.y - core / 2f), Size(core, core), CornerRadius(RecButtonSpec.cornerDp(sizeDp, morph).dp.toPx()))
}

/** Só existe gravando: parado, nenhum quadro é gasto com animação. */
@Composable
private fun RecHalo(sizeDp: Float, still: Boolean, level: () -> Float) {
    val loop = rememberInfiniteTransition(label = "rec_halo")
    val pulse by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(RecButtonSpec.PULSE_MS), RepeatMode.Reverse), label = "rec_pulso")
    Canvas(Modifier.fillMaxSize()) {
        val p = if (still) 0.5f else pulse
        val l = level()
        val r = RecButtonSpec.haloRadiusDp(sizeDp, p, l).dp.toPx()
        val edge = (sizeDp / 2f).dp.toPx() / r
        val red = RecPalette.REC.copy(alpha = RecButtonSpec.haloAlpha(p, l))
        drawCircle(Brush.radialGradient(0f to red, edge * 0.94f to red, 1f to Color.Transparent, center = center, radius = r), r)
    }
}
