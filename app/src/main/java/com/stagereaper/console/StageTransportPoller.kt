package com.stagereaper.console

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.awaitCancellation

/** Estado do motor que a tela mostra (antes eram 14 `remember` soltos no StageReaperApp). Escrito pelo poller. */
@Stable
internal class StageTransportUi {
    var isOutStreamActive by mutableStateOf(false)
    var isInStreamActive by mutableStateOf(false)
    var inputLevelDb by mutableFloatStateOf(-96f)
    var compGrDb by mutableFloatStateOf(0f)
    var detectedPitchHz by mutableFloatStateOf(0f)
    var currentBeat by mutableIntStateOf(0)
    var countInRemaining by mutableIntStateOf(0)
    var isMetronomePlaying by mutableStateOf(false)
    var isVsPlaying by mutableStateOf(false)
    var vsPosSec by mutableFloatStateOf(0f)
    var vsDurSec by mutableFloatStateOf(0f)
    var autoSyncBpmEnabled by mutableStateOf(false)
    var detectedBpm by mutableFloatStateOf(0f)
    var detectedBeatCounter by mutableIntStateOf(0)

    fun apply(f: TransportFrame) {
        isOutStreamActive = f.outputActive
        isInStreamActive = f.inputActive
        inputLevelDb = f.inputLevelDb
        compGrDb = f.compGrDb
        detectedPitchHz = f.pitchHz
        currentBeat = f.beat
        countInRemaining = f.countInRemaining
        isMetronomePlaying = f.clickPlaying
        isVsPlaying = f.vsPlaying
        vsPosSec = f.vsPosSec
        vsDurSec = f.vsDurSec
        autoSyncBpmEnabled = f.autoSync
        detectedBpm = f.detectedBpm
        detectedBeatCounter = f.detectedBeatCounter
    }
}

/**
 * v7.8a-1 — relógio de leitura do transporte, independente do Compose e do ciclo de vida da tela.
 *
 * Roda na thread principal (a mesma dos botões: uma leitura nunca atropela um Play/Pause no meio) e publica direto no
 * [StageAudioService]. Com a tela apagada segue devagar enquanto algo toca; sem nada ativo dorme (0 Hz) até um [kick].
 */
internal object StageTransportPoller {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val tick = Runnable { runStep() }
    private val wakeAndTick = Runnable { loop?.wake(); runStep() }

    @Volatile private var loop: StageTransportLoop? = null
    private var visible = true
    private var boundUi: StageTransportUi? = null

    /** Liga a tela ao laço enquanto a composição existir; ao sair, o laço segue publicando o que o motor ainda toca. */
    suspend fun bind(context: Context, ui: StageTransportUi, info: () -> StageTransportInfo, onAutoSyncBpm: (Float) -> Unit) {
        val l = loop ?: create(context.applicationContext).also { loop = it }
        boundUi = ui
        l.visible = visible
        l.info = info
        l.onFrame = { f ->
            ui.apply(f)
            f.autoSyncBpm?.let(onAutoSyncBpm)
        }
        kick()
        try {
            awaitCancellation()
        } finally {
            // uma tela nova pode ter assumido antes de esta terminar de sair
            if (boundUi === ui) {
                boundUi = null
                val last = info().detached()
                l.info = { last }
                l.onFrame = {}
            }
        }
    }

    /** onStart / onStop da Activity: tela apagada ou app em segundo plano = false. */
    fun setVisible(value: Boolean) {
        visible = value
        loop?.visible = value
        if (loop != null) runStep()
    }

    /** Lê e publica já, e fica acordado por um instante (Play, seek, troca de música, botões do sistema). Qualquer thread. */
    fun kick() {
        if (loop == null) return
        handler.removeCallbacks(wakeAndTick)
        handler.post(wakeAndTick)
    }

    /** Saída do app: nenhum passo a mais pode religar o serviço. */
    fun stop() {
        if (loop == null) return
        loop = null
        boundUi = null
        handler.removeCallbacks(tick)
        handler.removeCallbacks(wakeAndTick)
    }

    /** Instalador do app (qualquer thread): para de publicar ANTES de o serviço ser encerrado, senão um passo o religa. */
    fun pause() {
        loop?.pause()
    }

    /** A atualização não aconteceu: a tela volta a acompanhar o motor. */
    fun resume() {
        loop?.resume()
        kick()
    }

    private fun runStep() {
        handler.removeCallbacks(tick)
        loop?.step()?.let { handler.postDelayed(tick, it) }
    }

    private fun create(app: Context) = StageTransportLoop(
        readEngine = ::readEngine,
        syncSource = AutoSyncSourceGuard::tick,
        publish = { StageAudioService.updateSnapshot(app, it) },
        shutdown = { StageAudioService.shutdownService(app) },
        nowMs = SystemClock::uptimeMillis,
        keepAwake = StageAudioService::keepAwake,
        stopClick = { NativeAudioBridge.setMetronomePlaying(false) },
        clickStopsAtEnd = NativeAudioBridge::setClickStopsAtVsEnd,
        trackEnded = EndOfSong::dispatch
    )

    private fun readEngine(): TransportFrame? {
        if (!NativeAudioBridge.isLoaded) return null
        // antes de isVsPlaying: o motor só conta o fim depois de o VS já constar como parado
        val ends = NativeAudioBridge.getVsNaturalEndCount()
        val autoSync = NativeAudioBridge.isAutoSyncBpmEnabled()
        return TransportFrame(
            outputActive = NativeAudioBridge.isOutputStreamActive(),
            inputActive = NativeAudioBridge.isInputStreamActive(),
            inputLevelDb = NativeAudioBridge.getInputLevelDb(),
            compGrDb = NativeAudioBridge.getCompressorGrDb(),
            pitchHz = NativeAudioBridge.getDetectedPitchHz(),
            beat = NativeAudioBridge.getCurrentBeat(),
            countInRemaining = NativeAudioBridge.getCountInBeatsRemaining(),
            clickPlaying = NativeAudioBridge.isMetronomePlaying(),
            vsPlaying = NativeAudioBridge.isVsPlaying(),
            vsPosSec = NativeAudioBridge.getVsPositionSec(),
            vsDurSec = NativeAudioBridge.getVsDurationSec(),
            autoSync = autoSync,
            detectedBpm = NativeAudioBridge.getDetectedBpm(),
            detectedBeatCounter = NativeAudioBridge.getDetectedBeatCounter(),
            liveBpm = if (autoSync) NativeAudioBridge.getBpm() else 0f,
            vsEndCount = ends,
            vsFading = NativeAudioBridge.isVsFading()
        )
    }
}
