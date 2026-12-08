package com.stagereaper.console

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v7.1 (Frente 5) — base do layout universal (celulares e tablets, retrato e paisagem).
 * Classes de janela com os mesmos limites do Material 3 (largura < 600 dp = Compacta, < 840 dp = Média, senão Expandida;
 * altura < 480 dp = Compacta). Recalculadas a cada mudança de configuração (funciona com `configChanges` na Activity).
 * O ajuste fino tela a tela entra com os prints reais do aparelho.
 */
enum class StageSizeClass { COMPACT, MEDIUM, EXPANDED }

data class StageWindow(
    val widthDp: Int,
    val heightDp: Int,
    val width: StageSizeClass,
    val height: StageSizeClass,
    val landscape: Boolean
) {
    /** D4: barra lateral em celular deitado e em telas largas; barra inferior só no celular em pé. */
    val useNavRail: Boolean get() = landscape || width != StageSizeClass.COMPACT
    val isTablet: Boolean get() = minOf(widthDp, heightDp) >= 600
    /** Largura máxima confortável para colunas de texto/formulário em telas grandes. */
    val contentMaxWidthDp: Int get() = when (width) { StageSizeClass.COMPACT -> widthDp; StageSizeClass.MEDIUM -> 720; StageSizeClass.EXPANDED -> 960 }

    companion object {
        fun widthClass(dp: Int) = when { dp < 600 -> StageSizeClass.COMPACT; dp < 840 -> StageSizeClass.MEDIUM; else -> StageSizeClass.EXPANDED }
        fun heightClass(dp: Int) = when { dp < 480 -> StageSizeClass.COMPACT; dp < 900 -> StageSizeClass.MEDIUM; else -> StageSizeClass.EXPANDED }
        fun of(widthDp: Int, heightDp: Int, orientationLandscape: Boolean? = null): StageWindow {
            val w = widthDp.coerceAtLeast(1)
            val h = heightDp.coerceAtLeast(1)
            return StageWindow(w, h, widthClass(w), heightClass(h), orientationLandscape ?: (w > h))
        }
    }
}

val LocalStageWindow = compositionLocalOf { StageWindow.of(400, 800) }

@Composable
fun rememberStageWindow(): StageWindow {
    val c = LocalConfiguration.current
    return StageWindow.of(c.screenWidthDp, c.screenHeightDp, c.orientation == Configuration.ORIENTATION_LANDSCAPE)
}

/** Barra lateral (NavigationRail) das 7 abas — paisagem e telas largas; respeita câmera frontal e barras do sistema. */
@Composable
internal fun StageNavRail(selectedIndex: Int, labels: List<String>, onSelectTab: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(84.dp)
            .background(CardDark)
            .border(1.dp, BorderSubtle)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        labels.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp) // alvo de toque mínimo
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) AccentCyan.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onSelectTab(idx) }
                    .padding(horizontal = 2.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (selected) AccentCyan else TextSecondary, fontSize = 12.sp, maxLines = 1, softWrap = false,
                    textAlign = TextAlign.Center, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
