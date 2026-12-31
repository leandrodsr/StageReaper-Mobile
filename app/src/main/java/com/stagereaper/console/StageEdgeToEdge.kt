package com.stagereaper.console

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * v7.8b-4 — tela de ponta a ponta. Com `targetSdk 36` o app desenha atrás das barras do sistema e do recorte da câmera, sem
 * opção de desligar. Do Android 14 para baixo nada muda: lá o sistema já desconta as barras e estas margens valem zero.
 */
internal object StageEdgeToEdge {
    /** Tamanho mínimo de um diálogo, para uma janela muito baixa nunca zerar a conta. */
    const val DIALOG_MIN_DP = 120f

    /** Maior tamanho (dp) de um diálogo num eixo: a tela menos as margens do sistema dos dois lados. */
    fun dialogMaxDp(screenDp: Int, beforeDp: Float, afterDp: Float): Float =
        (screenDp - beforeDp.coerceAtLeast(0f) - afterDp.coerceAtLeast(0f)).coerceAtLeast(DIALOG_MIN_DP)
}

/** Barras do sistema + recorte da câmera, sem o teclado. */
internal val stageSafeInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** Barra de cima: status em pé; deitado, também a câmera e os 3 botões na lateral (o fundo segue até a borda da tela). */
@Composable
internal fun Modifier.stageTopBarInsets(): Modifier =
    windowInsetsPadding(stageSafeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))

/** Camadas soltas por cima da tela (ex.: cápsula do monitor de hardware): nunca atrás das barras. */
@Composable
internal fun Modifier.stageSafePadding(): Modifier = windowInsetsPadding(stageSafeInsets)

/**
 * Diálogo largo (`usePlatformDefaultWidth = false`). O Android põe a janela do diálogo entre as barras do sistema, mas o
 * Compose mede o conteúdo pela tela inteira, que desde o `targetSdk 35` inclui as barras: o fim do conteúdo ficaria cortado.
 * Aqui o conteúdo é limitado ao espaço que a janela realmente tem. As margens são lidas na tela de trás, por isso este
 * diálogo deve ser aberto a partir de uma tela, não de dentro de outro diálogo.
 */
@Composable
internal fun StageDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable () -> Unit
) {
    val screen = LocalConfiguration.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = stageSafeInsets
    val maxW = with(density) {
        StageEdgeToEdge.dialogMaxDp(screen.screenWidthDp, insets.getLeft(this, direction).toDp().value, insets.getRight(this, direction).toDp().value)
    }
    val maxH = with(density) {
        StageEdgeToEdge.dialogMaxDp(screen.screenHeightDp, insets.getTop(this).toDp().value, insets.getBottom(this).toDp().value)
    }
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        Box(Modifier.sizeIn(maxWidth = maxW.dp, maxHeight = maxH.dp)) { content() }
    }
}
