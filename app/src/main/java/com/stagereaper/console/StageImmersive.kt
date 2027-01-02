package com.stagereaper.console

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * v7.8c-ui — modo imersivo do Vídeo deitado: o olho limpa o HUD, recolhe a barra lateral e esconde as barras do sistema.
 * Sempre volta ao normal ao sair da aba, girar para em pé, tocar no olho ou usar Voltar.
 */
internal object StageImmersive {
    var on by mutableStateOf(false)
        private set

    fun wanted(hudHidden: Boolean, landscape: Boolean): Boolean = hudHidden && landscape

    fun enter(activity: Activity?) {
        on = true
        bars(activity)?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun leave(activity: Activity?) {
        on = false
        bars(activity)?.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun bars(activity: Activity?): WindowInsetsControllerCompat? =
        activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
}

@Composable
internal fun StageImmersiveEffect(active: Boolean, activity: Activity?, onBack: () -> Unit) {
    BackHandler(enabled = active, onBack = onBack)
    DisposableEffect(active, activity) {
        if (active) StageImmersive.enter(activity)
        onDispose { if (active) StageImmersive.leave(activity) }
    }
}
