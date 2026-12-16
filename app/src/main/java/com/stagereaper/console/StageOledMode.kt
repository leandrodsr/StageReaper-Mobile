package com.stagereaper.console

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * v7.3 — Modo Tela Preta OLED (pseudo-AOD) durante transcrição/stems. Sem APIs privadas da Samsung: só uma tela
 * 100% #000000 por cima do app, brilho da janela em 0,01, porcentagem grande, etapa e barra fina, mudando de lugar a
 * cada 45 s (anti burn-in). Toque duplo sai e devolve o brilho normal. Ligado à mão ou sozinho após 15 s sem toque
 * (opcional) enquanto o trabalho roda. Regras puras em [OledRules] (testadas na JVM).
 */
object OledMode {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active
    private val _auto = MutableStateFlow(false)
    /** Ativação automática após 15 s sem toque durante o processamento (opcional; padrão desligado). */
    val auto: StateFlow<Boolean> = _auto
    @Volatile var lastTouchMs: Long = 0L
        private set

    fun enter() { _active.value = true }
    fun exit() { _active.value = false; touched(android.os.SystemClock.uptimeMillis()) }
    fun setAuto(on: Boolean) { _auto.value = on }
    fun touched(nowMs: Long) { lastTouchMs = nowMs }
}

object OledRules {
    const val IDLE_MS = 15_000L
    const val SHIFT_MS = 45_000L
    const val DIM_BRIGHTNESS = 0.01f
    /** Deslocamento máximo (dp) do bloco de texto em cada eixo. */
    const val SHIFT_DP = 48

    fun shouldAutoEnter(jobRunning: Boolean, auto: Boolean, active: Boolean, lastTouchMs: Long, nowMs: Long): Boolean =
        jobRunning && auto && !active && nowMs - lastTouchMs >= IDLE_MS

    /** Posição do bloco no passo [step] (cada passo = 45 s): sequência fixa que percorre a tela sem repetir em seguida. */
    fun offsetDp(step: Int): Pair<Int, Int> {
        val xs = intArrayOf(0, 1, -1, 1, -1, 0, 1, -1, 0)
        val ys = intArrayOf(0, -1, 1, 1, -1, 1, 0, 0, -1)
        val i = ((step % xs.size) + xs.size) % xs.size
        return xs[i] * SHIFT_DP to ys[i] * SHIFT_DP
    }

    /**
     * Tela acesa (FLAG_KEEP_SCREEN_ON), decidida na raiz do app (vale em todas as abas). v7.6.5: "Tela:ON" segura em
     * qualquer aba e a transcrição/stems em andamento também seguram (antes a flag era SOLTA durante o processamento com
     * o player parado: com "Tela:ON" a tela apagava no meio da transcrição no S25). Terminou o trabalho, volta a valer
     * só a escolha "Tela" (o Modo OLED continua escurecendo a tela durante o processamento). [playing] não decide mais
     * nada; fica na assinatura para não mexer no `StageReaperApp` (dívida do dex-guard congelada na catraca).
     */
    fun keepScreenOn(
        userKeep: Boolean, recordingVideo: Boolean, jobRunning: Boolean, @Suppress("UNUSED_PARAMETER") playing: Boolean, oled: Boolean
    ): Boolean = when {
        oled -> true
        recordingVideo -> true
        jobRunning -> true
        else -> userKeep
    }
}

@Composable
internal fun StageOledOverlay(state: TranscriptionJobs.State?) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val before = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.attributes = window?.attributes?.apply { screenBrightness = OledRules.DIM_BRIGHTNESS }
        onDispose {
            window?.attributes = window?.attributes?.apply {
                screenBrightness = if (before == OledRules.DIM_BRIGHTNESS) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else before
            }
        }
    }
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(OledRules.SHIFT_MS)
            step++
        }
    }
    val (dx, dy) = OledRules.offsetDp(step)
    val pct = ((state?.progress ?: 0f) * 100f).roundToInt().coerceIn(0, 100)
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { OledMode.exit() }) },
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.offset(dx.dp, dy.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val done = state != null && !state.running
            Text(if (done) (if (state?.error != null) "—" else "100%") else "$pct%", color = Color(0xFF5A6B78),
                fontSize = 64.sp, fontWeight = FontWeight.Light)
            Text(
                when {
                    state == null -> "Nada em processamento"
                    state.error != null -> state.error
                    !state.running -> if (state.kind == TranscriptionJobs.Kind.STEMS) "Stems prontos" else "Transcrição concluída"
                    else -> state.phase
                },
                color = Color(0xFF46535E), fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2
            )
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { (state?.progress ?: 0f).coerceIn(0f, 1f) }, modifier = Modifier.width(160.dp).height(2.dp),
                color = Color(0xFF2E5560), trackColor = Color(0xFF0A0A0A)
            )
            Spacer(Modifier.height(18.dp))
            Text("Toque duas vezes para sair", color = Color(0xFF2C343B), fontSize = 11.sp)
        }
    }
}

/** v7.3 — faixa do Estúdio enquanto há transcrição/stems: progresso, Modo OLED e o automático de 15 s. */
@Composable
internal fun StudioJobBanner() {
    val job by TranscriptionJobs.state.collectAsState()
    val auto by OledMode.auto.collectAsState()
    val j = job ?: return
    if (!j.running) return
    val pct = (j.progress * 100f).roundToInt().coerceIn(0, 100)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().background(CardDark).padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                (if (j.kind == TranscriptionJobs.Kind.STEMS) "Separando" else "Transcrevendo") + " · $pct% · ${j.phase}",
                color = LedAmber, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            LinearProgressIndicator(progress = { j.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(2.dp),
                color = LedAmber, trackColor = BgDark)
        }
        Text("Modo OLED", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(stageShape(8.dp)).background(LedAmber).stagePress { OledMode.enter() }
                .padding(horizontal = 10.dp, vertical = 8.dp))
        Text(if (auto) "Auto 15 s ✓" else "Auto 15 s", color = if (auto) LedAmber else TextSecondary, fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(stageShape(8.dp)).border(1.dp, if (auto) LedAmber else BorderSubtle, stageShape(8.dp))
                .stagePress { OledMode.setAuto(!auto) }.padding(horizontal = 8.dp, vertical = 8.dp))
    }
}
