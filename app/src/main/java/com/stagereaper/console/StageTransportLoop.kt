package com.stagereaper.console

/**
 * v7.8a-1 — regras do transporte fora do Compose (puro, testado na JVM; o relógio e o motor são injetados).
 *
 * O [StageTransportLoop] lê o motor, repassa a leitura para a tela (se houver) e publica a MediaSession/notificação
 * direto no serviço. Quem agenda os passos na thread principal é o [StageTransportPoller].
 */

/** Uma leitura do motor. */
internal data class TransportFrame(
    val outputActive: Boolean = false,
    val inputActive: Boolean = false,
    val inputLevelDb: Float = -96f,
    val compGrDb: Float = 0f,
    val pitchHz: Float = 0f,
    val beat: Int = 0,
    val countInRemaining: Int = 0,
    val clickPlaying: Boolean = false,
    val vsPlaying: Boolean = false,
    val vsPosSec: Float = 0f,
    val vsDurSec: Float = 0f,
    val autoSync: Boolean = false,
    val detectedBpm: Float = 0f,
    val detectedBeatCounter: Int = 0,
    /** BPM do motor, lido só com o Auto-Sync ligado (senão 0). */
    val liveBpm: Float = 0f,
    /** Quantas vezes um VS terminou sozinho (contador do motor, v7.8b-2). */
    val vsEndCount: Int = 0,
    /** Pausa com fade de 2 s em andamento ([vsPlaying] já é false, mas ainda sai som; v7.8b-2). */
    val vsFading: Boolean = false
) {
    /** BPM do Auto-Sync quando ele manda no andamento; null = vale o BPM escolhido na tela. */
    val autoSyncBpm: Float? get() = liveBpm.takeIf { autoSync && it in 30f..300f }
}

/** O que só a tela sabe (música, banda, gravação). Lido na hora de publicar, nunca copiado por recomposição. */
internal data class StageTransportInfo(
    val songId: String? = null,
    /** null = nenhuma música ativa. */
    val songTitle: String? = null,
    val bandName: String? = null,
    val songs: List<SetlistSong> = emptyList(),
    /** Busca ativa no Setlist (vazia = nenhuma): o ►| segue a lista filtrada só enquanto ela existir. */
    val searchQuery: String = "",
    val hasStageAudio: Boolean = false,
    val stageAudioTitle: String? = null,
    val bpm: Float = 120f,
    val timeSigNum: Int = 4,
    val timeSigDen: Int = 4,
    val vsRate: Float = 1f,
    val inputEnabled: Boolean = false,
    /** Play já pedido, esperando o mapa do VS. */
    val startPending: Boolean = false,
    val isRecording: Boolean = false,
    val recElapsedSec: Int = 0,
    val recInput: Boolean = true,
    val recVs: Boolean = true,
    val recClick: Boolean = false,
    val recStereo: Boolean = true,
    val recPlaybackTitle: String? = null,
    val recPlaybackPlaying: Boolean = false,
    /** Link Click (Sync Link) da banda: o Click acompanha o VS ([ClickFollow]). */
    val syncLink: Boolean = false
) {
    /** A tela foi embora: o que dependia dela acabou; o que o motor toca continua sendo publicado. */
    fun detached(): StageTransportInfo = copy(startPending = false, isRecording = false, recPlaybackPlaying = false)
}

internal object StageTransportRules {
    /** Tela visível com algo acontecendo: 25 Hz (o mesmo passo do laço antigo). */
    const val ACTIVE_VISIBLE_MS = 40L
    /** Tela visível e tudo parado: 4 Hz. */
    const val IDLE_VISIBLE_MS = 250L
    /** Tela apagada ou app em segundo plano, tocando: ~3,3 Hz. */
    const val ACTIVE_BACKGROUND_MS = 300L
    /** Depois de um comando (Play, seek, troca de música) o laço continua acordado por este tempo. */
    const val SETTLE_MS = 1000L
    /** Tocando, o sistema extrapola a posição; ela é ressincronizada a cada 15 s. Parado, a cada 0,25 s de seek. */
    const val PLAYING_RESYNC_MS = 15_000L
    const val PAUSED_STEP_MS = 250L
    /** Desvio entre a posição real e a que o sistema extrapola que já conta como salto (seek, |◄, loop A–B). */
    const val JUMP_MS = 1500L

    fun isActive(f: TransportFrame, i: StageTransportInfo): Boolean = needsCpu(f, i) || (f.autoSync && f.inputActive)

    /** Tocando, no fade da pausa, contando, prestes a tocar ou gravando: a CPU não pode dormir (StageWakeKeeper). */
    fun needsCpu(f: TransportFrame, i: StageTransportInfo): Boolean =
        f.vsPlaying || f.vsFading || f.clickPlaying || f.countInRemaining > 0 || i.startPending || i.isRecording || i.recPlaybackPlaying

    /**
     * Intervalo até a próxima leitura; null = 0 Hz (dorme até o próximo [StageTransportPoller.kick]).
     * Com a entrada ligada e a tela visível o passo é o rápido: medidor de nível e Afinador leem daqui.
     */
    fun intervalMs(visible: Boolean, active: Boolean, inputActive: Boolean, settling: Boolean): Long? = when {
        visible && (active || inputActive || settling) -> ACTIVE_VISIBLE_MS
        visible -> IDLE_VISIBLE_MS
        active || settling -> ACTIVE_BACKGROUND_MS
        else -> null
    }

    /** O serviço (e o card de mídia) fica de pé com algo tocando, gravando ou com áudio carregado no Palco. */
    fun keepAlive(f: TransportFrame, i: StageTransportInfo): Boolean =
        f.clickPlaying || f.vsPlaying || i.isRecording || i.recPlaybackPlaying || i.hasStageAudio

    fun title(i: StageTransportInfo, bpm: Float): String = when {
        i.recPlaybackPlaying && !i.recPlaybackTitle.isNullOrBlank() -> "Ouvindo: ${i.recPlaybackTitle}"
        i.hasStageAudio -> i.songTitle?.takeIf { it.isNotBlank() } ?: i.stageAudioTitle ?: "Áudio no Palco"
        i.songTitle != null -> i.songTitle
        else -> "Metrônomo ${bpm.toInt()} BPM (${i.timeSigNum}/${i.timeSigDen})"
    }

    fun subtitle(f: TransportFrame, i: StageTransportInfo, bpm: Float): String {
        val band = i.bandName ?: "StageReaper"
        return when {
            i.isRecording -> {
                val sources = listOfNotNull("Entrada".takeIf { i.recInput }, "VS".takeIf { i.recVs }, "Click".takeIf { i.recClick })
                "Gravando: ${sources.joinToString(" + ")} • ${if (i.recStereo) "Estéreo" else "Mono"}"
            }
            f.vsPlaying && f.clickPlaying -> "VS + Click (${bpm.toInt()} BPM) • $band"
            f.vsPlaying -> "Tocando • $band"
            f.clickPlaying -> "Click ${bpm.toInt()} BPM (${i.timeSigNum}/${i.timeSigDen}) • $band"
            i.hasStageAudio -> "Pronto (Pausado) • $band"
            else -> i.bandName ?: "StageReaper Console"
        }
    }

    fun snapshot(f: TransportFrame, i: StageTransportInfo, nextSongId: String?): StageTransportSnapshot {
        val bpm = f.autoSyncBpm ?: i.bpm
        return StageTransportSnapshot(
            title = title(i, bpm),
            subtitle = subtitle(f, i, bpm),
            isPlaying = f.vsPlaying || f.clickPlaying || i.recPlaybackPlaying,
            isRecording = i.isRecording,
            recordingElapsedSec = i.recElapsedSec,
            inputActive = i.inputEnabled,
            positionMs = (f.vsPosSec * 1000f).toLong(),
            durationMs = (f.vsDurSec * 1000f).toLong(),
            playbackSpeed = if (f.vsPlaying) i.vsRate else 1f,
            isCountingIn = f.countInRemaining > 0,
            songTitle = i.songTitle,
            bandName = i.bandName,
            bpm = bpm,
            hasVs = i.hasStageAudio,
            vsPlaying = f.vsPlaying,
            clickPlaying = f.clickPlaying,
            nextSongId = nextSongId
        )
    }

    /**
     * Tocando, a tela de bloqueio extrapola a posição a partir da última publicação. true = o VS saltou e ela está
     * mostrando o lugar errado.
     */
    fun jumped(last: StageTransportSnapshot, elapsedMs: Long, now: StageTransportSnapshot): Boolean {
        if (!last.vsPlaying || !now.vsPlaying) return false
        val expected = last.positionMs + (elapsedMs * StageMediaSessionHelper.speed(last)).toLong()
        return kotlin.math.abs(now.positionMs - expected) > JUMP_MS
    }

    /** O que conta como mudança de verdade: tudo, menos a posição correndo e a fração do BPM (a tela mostra o inteiro). */
    fun publishKey(s: StageTransportSnapshot): StageTransportSnapshot = s.copy(
        positionMs = s.positionMs / (if (s.vsPlaying || s.clickPlaying) PLAYING_RESYNC_MS else PAUSED_STEP_MS),
        bpm = if (s.bpm.isFinite()) Math.round(s.bpm).toFloat() else 0f
    )
}

/** Um passo por vez, sem thread própria: [step] devolve o intervalo até o próximo (null = dormir). */
internal class StageTransportLoop(
    /** null = motor nativo não carregado. */
    private val readEngine: () -> TransportFrame?,
    private val syncSource: (autoSync: Boolean, vsPlaying: Boolean) -> Unit,
    private val publish: (StageTransportSnapshot) -> Unit,
    private val shutdown: () -> Unit,
    private val nowMs: () -> Long,
    private val keepAwake: (Boolean) -> Unit = {},
    private val stopClick: () -> Unit = {},
    /** O Click para junto no fim natural do VS? Chamado só quando a resposta muda. */
    private val clickStopsAtEnd: (Boolean) -> Unit = {},
    /** A música terminou sozinha (nunca em stop, seek, troca de VS ou erro). */
    private val trackEnded: () -> Unit = {}
) {
    var visible: Boolean = true
    var info: () -> StageTransportInfo = { StageTransportInfo() }
    var onFrame: (TransportFrame) -> Unit = {}

    private var frame = TransportFrame()
    private var settleUntilMs = Long.MIN_VALUE
    private var published: StageTransportSnapshot? = null
    private var last: StageTransportSnapshot? = null
    private var lastAtMs = 0L
    private var isDown = false
    private var paused = false
    private var nextSongs: List<SetlistSong>? = null
    private var nextFor: String? = null
    private var nextQuery = ""
    private var nextId: String? = null
    private val clickFollow = ClickFollow()
    private val endWatch = EndOfSongWatch()
    private var stopsAtEnd: Boolean? = null
    private var fadeFromSec: Float? = null

    /** Um comando acabou de acontecer: segue lendo por [StageTransportRules.SETTLE_MS] mesmo sem nada tocando. */
    fun wake() { settleUntilMs = nowMs() + StageTransportRules.SETTLE_MS }

    /** Atualização do app: daqui em diante nenhum passo publica (o que já corria termina antes de esta voltar). */
    @Synchronized
    fun pause() { paused = true }

    /** A atualização não aconteceu: volta a ler e publica tudo de novo (o serviço foi encerrado no meio). */
    @Synchronized
    fun resume() {
        paused = false
        published = null
        last = null
        isDown = false
        endWatch.reset()
        stopsAtEnd = null
    }

    @Synchronized
    fun step(): Long? {
        if (paused) return null
        val i = info()
        readEngine()?.let { read ->
            val it = followVs(read, i)
            frame = it
            // v7.5: com VS tocando o Auto-Sync segue o MAPA (microfone fora); sem VS ouve a entrada ao vivo
            syncSource(it.autoSync, it.vsPlaying || it.vsFading)
            onFrame(it)
            tellEngine(clickFollow.stopsWithVs(i.syncLink))
            if (endWatch.onFrame(it, i.startPending)) trackEnded()
        }
        keepAwake(StageTransportRules.needsCpu(frame, i))
        if (StageTransportRules.keepAlive(frame, i)) publishIfChanged(StageTransportRules.snapshot(holdPosition(frame), i, nextSongId(i)))
        else if (!isDown) {
            isDown = true
            published = null
            shutdown()
        }
        return StageTransportRules.intervalMs(visible, StageTransportRules.isActive(frame, i), frame.inputActive, nowMs() < settleUntilMs)
    }

    /** v7.8e: o VS parou → o Click que tocava com ele para no mesmo passo, e a tela já recebe os dois parados. */
    private fun followVs(f: TransportFrame, i: StageTransportInfo): TransportFrame {
        if (!clickFollow.onFrame(f.vsPlaying, f.clickPlaying, f.countInRemaining > 0, i.syncLink, i.bandName)) return f
        stopClick()
        return f.copy(clickPlaying = false, beat = 0)
    }

    /** O bloqueio já mostra "pausado": durante o fade a posição fica parada nele e, no fim, sai uma vez a definitiva. */
    private fun holdPosition(f: TransportFrame): TransportFrame {
        if (!f.vsFading) {
            fadeFromSec = null
            return f
        }
        val from = fadeFromSec ?: f.vsPosSec.also { fadeFromSec = it }
        return f.copy(vsPosSec = from)
    }

    private fun tellEngine(stops: Boolean) {
        if (stops == stopsAtEnd) return
        stopsAtEnd = stops
        clickStopsAtEnd(stops)
    }

    private fun publishIfChanged(s: StageTransportSnapshot) {
        isDown = false
        val key = StageTransportRules.publishKey(s)
        if (key == published && last?.let { StageTransportRules.jumped(it, nowMs() - lastAtMs, s) } != true) return
        published = key
        last = s
        lastAtMs = nowMs()
        publish(s)
    }

    /** A lista só é percorrida de novo quando o setlist, a música ou a busca muda. */
    private fun nextSongId(i: StageTransportInfo): String? {
        if (i.songs !== nextSongs || i.songId != nextFor || i.searchQuery != nextQuery) {
            nextSongs = i.songs
            nextFor = i.songId
            nextQuery = i.searchQuery
            nextId = StageMediaSessionHelper.nextSongId(SetlistSearch.filter(i.songs, i.searchQuery).map { it.id }, i.songId)
        }
        return nextId
    }
}
