package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * V7.7.3 — contrato único do "|◄ voltar ao início" (Palco, mini player, Estúdio, Gravar, Vídeo).
 *
 * Regra de palco/ensaio, igual em todo lugar:
 * - tocando → VS, Click e compasso voltam para 0:00 / c. 1 e CONTINUAM tocando;
 * - pausado/parado → só a agulha vai para 0:00 / c. 1 (nenhum áudio dispara sozinho).
 *
 * O motor alinha o Click ao VS no seek (AudioEngine::seekVs → kClickAlign) quando os dois tocam; com o Click sozinho
 * (sem VS tocando) ele é reiniciado do tempo 1 (parar + tocar zera o compasso no motor). Nada aqui toca o C++.
 */
internal object TransportRestart {
    /** O que um toque em |◄ faz em cada estado. */
    data class Plan(val seekVs: Boolean, val restartClick: Boolean)

    fun plan(hasVs: Boolean, vsPlaying: Boolean, clickPlaying: Boolean, countingIn: Boolean = false): Plan =
        // durante a contagem o seek do motor zera o pré-roll (AudioEngine::seekVs) e o VS entraria sem terminar a contagem
        if (countingIn) Plan(seekVs = false, restartClick = false)
        else Plan(seekVs = hasVs, restartClick = clickPlaying && !(hasVs && vsPlaying))

    /** O botão fica apagado durante a contagem e sem nada para voltar. */
    fun enabled(hasVs: Boolean, clickPlaying: Boolean, countingIn: Boolean): Boolean = !countingIn && (hasVs || clickPlaying)

    /**
     * Executa o [plan]: [seekVs] recebe 0 s (o mesmo caminho do arrasto da onda, que atualiza a tela e o motor) e
     * [restartClick] reinicia o Click no tempo 1. Seguro em qualquer estado (sem VS, sem Click, motor não carregado).
     */
    fun restartFromStart(
        hasVs: Boolean, vsPlaying: Boolean, clickPlaying: Boolean,
        seekVs: (Float) -> Unit, restartClick: () -> Unit = ::restartClickNative, countingIn: Boolean = false
    ): Plan {
        val p = plan(hasVs, vsPlaying, clickPlaying, countingIn)
        if (p.seekVs) runCatching { seekVs(0f) }
        if (p.restartClick) runCatching { restartClick() }
        return p
    }

    /** Click do motor de volta ao tempo 1 sem mudar o estado na tela (segue tocando). */
    fun restartClickNative() {
        if (!NativeAudioBridge.isLoaded) return
        NativeAudioBridge.setMetronomePlaying(false)
        NativeAudioBridge.setMetronomePlaying(true)
    }

    /** Estúdio: o cursor do alphaTab segue a posição do motor a cada quadro, então o seek do VS já o leva ao c. 1. */
    fun restartStudio(hasVs: Boolean, vsPlaying: Boolean, countingIn: Boolean = false) {
        restartFromStart(hasVs, vsPlaying, runCatching { NativeAudioBridge.isMetronomePlaying() }.getOrDefault(false),
            seekVs = { if (NativeAudioBridge.isLoaded) NativeAudioBridge.seekVs(it) }, countingIn = countingIn)
        StageTransportPoller.kick()
    }

    /** Players de arquivo (Gravar / Vídeo): seek a 0 mantém tocando quem tocava e parado quem estava parado. */
    fun restartMedia(mp: android.media.MediaPlayer?, prepared: Boolean): Boolean {
        if (mp == null || !prepared) return false
        return runCatching { mp.seekTo(0) }.isSuccess
    }

    const val LABEL = "Voltar ao início (0:00 • c. 1)"
    /** Alvo de toque mínimo do botão em telas com espaço (mini player, Estúdio, Gravar, Vídeo). */
    const val TOUCH_DP = 40
}

/**
 * Botão |◄ redondo e discreto (ardósia, borda #263840). [sizeDp] é o círculo; em linhas apertadas (título do Cockpit)
 * o Compose ainda estende o toque até o alvo mínimo de 48 dp ao redor do botão.
 */
@Composable
internal fun RestartButton(enabled: Boolean, sizeDp: Int = TransportRestart.TOUCH_DP, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val act = rememberDebouncedAction(300L, onClick)
    Box(
        modifier.alpha(if (enabled) 1f else 0.4f).size(sizeDp.dp).clip(CircleShape).background(CockpitTone.Card)
            .border(1.dp, CockpitTone.Border, CircleShape)
            .then(if (enabled) Modifier.stagePress(onClick = act) else Modifier)
            .semantics { contentDescription = TransportRestart.LABEL; role = Role.Button },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = CockpitTone.Text, modifier = Modifier.size((sizeDp * 0.55f).dp))
    }
}

/** Palco (Cockpit e mini player): VS + Click pelo contrato, com o seek que atualiza a tela. */
@Composable
internal fun PalcoRestartButton(v: PalcoVsUi, m: MetronomeUi, va: PalcoVsActions, sizeDp: Int, modifier: Modifier = Modifier) {
    val counting = v.countInRemaining > 0
    RestartButton(TransportRestart.enabled(v.hasAudio, m.playing, counting), sizeDp, modifier) {
        TransportRestart.restartFromStart(v.hasAudio, v.playing, m.playing, va.onSeek, countingIn = counting)
    }
}

/** Gravar: |◄ do take que está no player (fora dele, apagado), −10 s, o botão Ouvir/Pausar ([center]) e +10 s. */
@Composable
internal fun RecordingTransportRow(player: RecordingTimelinePlayer, isThisFile: Boolean, onPos: (Int) -> Unit, center: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Row(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        RestartButton(isThisFile, TransportRestart.TOUCH_DP) { if (player.restartFromStart()) onPos(0) }
        RecordingSkipButton(player, isThisFile, -10_000, onPos)
        center()
        RecordingSkipButton(player, isThisFile, 10_000, onPos)
    }
}

/** Gravar: −10 s / +10 s (helpers: o lambda do GravarTab é dívida do dex-guard e não pode crescer). */
@Composable
internal fun RecordingSkipButton(player: RecordingTimelinePlayer, isThisFile: Boolean, deltaMs: Int, onPos: (Int) -> Unit) {
    androidx.compose.material3.OutlinedButton(
        onClick = {
            if (isThisFile) {
                player.skipByMs(deltaMs)
                onPos(player.getCurrentMs())
            }
        },
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)
    ) {
        androidx.compose.material3.Text(if (deltaMs < 0) "-10s" else "+10s", color = TextPrimary, fontSize = 12.sp)
    }
}

/** Vídeo: |◄ do player da galeria (MediaPlayer preparado; antes disso, apagado). */
@Composable
internal fun VideoRestart(mp: android.media.MediaPlayer?, prepared: Boolean, sizeDp: Int, onRestarted: () -> Unit) {
    RestartButton(mp != null && prepared, sizeDp) { if (TransportRestart.restartMedia(mp, prepared)) onRestarted() }
}
