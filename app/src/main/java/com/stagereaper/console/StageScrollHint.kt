package com.stagereaper.console

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** v7.8c-ui — aviso discreto de que há mais conteúdo abaixo da dobra: sombra curta na base e um traço fino na lateral. */
internal object ScrollHint {
    /** Posição e tamanho do traço (px) numa janela de [view] com [max] de sobra; null = cabe tudo, nada a mostrar. */
    fun thumb(view: Float, value: Int, max: Int): Pair<Float, Float>? {
        if (view <= 0f || max <= 0 || max == Int.MAX_VALUE) return null
        val size = view * view / (view + max)
        return (view - size) * (value.coerceIn(0, max).toFloat() / max) to size
    }
}

/** Vai ANTES do `verticalScroll`, com o mesmo estado. */
internal fun Modifier.scrollHint(state: ScrollState): Modifier = drawWithContent {
    drawContent()
    val (top, h) = ScrollHint.thumb(size.height, state.value, state.maxValue) ?: return@drawWithContent
    if (state.value < state.maxValue) drawBottomFade(20.dp)
    val w = 2.5.dp.toPx()
    drawRoundRect(TextSecondary.copy(alpha = 0.45f), Offset(size.width - w, top), Size(w, h), CornerRadius(w / 2f))
}

/** Listas: a última linha some na sombra em vez de aparecer cortada. */
internal fun Modifier.scrollHint(state: LazyListState, fade: Dp): Modifier = clipToBounds().drawWithContent {
    drawContent()
    if (state.canScrollForward) drawBottomFade(fade)
}

private fun ContentDrawScope.drawBottomFade(height: Dp) {
    val h = height.toPx().coerceAtMost(size.height)
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, BgDark), size.height - h, size.height), Offset(0f, size.height - h), Size(size.width, h))
}
