package com.stagereaper.console

import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat

/**
 * V7.7.4 — MediaSession da tela de bloqueio (One UI) e base para relógios (Amazfit), fora do StageReaperApp.
 *
 * - Metadados limpos: TITLE = só o nome da música; ARTIST = "170 BPM • Pronto"; DURATION real (barra de seek).
 * - Botões pelo PlaybackState (o Android 13+ desenha o próprio player e ignora RemoteViews): |◄ (SKIP_TO_PREVIOUS =
 *   restartFromStart), ▶/❚❚, ►| (próxima música do setlist, carregada PARADA) e as ações próprias CLICK e PARAR
 *   (o One UI costuma omitir o ACTION_STOP puro do card).
 * - Só publica quando algo muda de verdade (chaves de metadados e de estado); nunca por quadro.
 */
internal object StageMediaSessionHelper {
    const val ACTION_TOGGLE_CLICK = "com.stagereaper.console.media.TOGGLE_CLICK"
    const val ACTION_STOP_ALL = "com.stagereaper.console.media.STOP"

    enum class Cmd { PREV, NEXT, TOGGLE_CLICK, STOP, SEEK }
    enum class Effect { NOOP, RESTART, SELECT_NEXT_PAUSED, TOGGLE_CLICK, STOP_AND_ZERO, SEEK }

    /** Status curto do slot de artista. */
    fun status(snap: StageTransportSnapshot): String = when {
        snap.isRecording -> "Gravando"
        snap.isCountingIn -> "Contagem"
        snap.vsPlaying -> "Tocando"
        snap.clickPlaying -> "Click"
        snap.hasVs -> "Pronto"
        else -> "Pausado"
    }

    /** Só o nome limpo da música (sem "• Pronto (Pausado)" colado); gravando, o aviso de REC. */
    fun title(snap: StageTransportSnapshot): String = when {
        snap.isRecording -> "● REC • ${StageStudioExtensions.formatDuration(snap.recordingElapsedSec.toFloat())}"
        !snap.songTitle.isNullOrBlank() -> snap.songTitle.trim()
        else -> snap.title.substringBefore(" • ").trim().ifBlank { "StageReaper" }
    }

    fun artist(snap: StageTransportSnapshot): String {
        val bpm = snap.bpm.takeIf { it.isFinite() && it > 0f }?.let { "${Math.round(it)} BPM" }
        return listOfNotNull(bpm, status(snap)).joinToString(" • ")
    }

    /** Duração real em ms (0 sem VS: sem barra de seek). */
    fun durationMs(snap: StageTransportSnapshot): Long = if (snap.hasVs) snap.durationMs.coerceAtLeast(0L) else 0L

    /** Mapa dos botões → efeito, pela mesma regra do |◄ da v7.7.3 (pré-roll/gravação nunca são mexidos). */
    fun resolve(cmd: Cmd, snap: StageTransportSnapshot, countingIn: Boolean = snap.isCountingIn): Effect = when {
        snap.isRecording -> Effect.NOOP
        cmd == Cmd.STOP -> Effect.STOP_AND_ZERO
        countingIn -> Effect.NOOP
        cmd == Cmd.PREV -> if (TransportRestart.plan(snap.hasVs, snap.vsPlaying, snap.clickPlaying).let { it.seekVs || it.restartClick })
            Effect.RESTART else Effect.NOOP
        cmd == Cmd.NEXT -> if (snap.nextSongId != null) Effect.SELECT_NEXT_PAUSED else Effect.NOOP
        cmd == Cmd.TOGGLE_CLICK -> Effect.TOGGLE_CLICK
        cmd == Cmd.SEEK -> if (durationMs(snap) > 0L) Effect.SEEK else Effect.NOOP
        else -> Effect.NOOP
    }

    /** Próxima música da lista (a da banda ou, com busca ativa, a filtrada: [SetlistSearch]); sem ativa = a 1ª; na última, nenhuma (não dá a volta). */
    fun nextSongId(songIds: List<String>, activeId: String?): String? {
        if (songIds.isEmpty()) return null
        val i = songIds.indexOf(activeId)
        return if (i < 0) songIds.first() else songIds.getOrNull(i + 1)
    }

    fun actions(snap: StageTransportSnapshot): Long {
        var a = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_STOP
        if (snap.isRecording) return a
        a = a or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
        if (snap.nextSongId != null) a = a or PlaybackStateCompat.ACTION_SKIP_TO_NEXT
        if (!snap.isCountingIn && durationMs(snap) > 0L) a = a or PlaybackStateCompat.ACTION_SEEK_TO
        return a
    }

    fun stateCode(snap: StageTransportSnapshot): Int =
        if (snap.isRecording || snap.isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED

    fun speed(snap: StageTransportSnapshot): Float = when {
        stateCode(snap) != PlaybackStateCompat.STATE_PLAYING -> 0f
        snap.isRecording || !snap.vsPlaying -> 1f
        else -> snap.playbackSpeed.takeIf { it.isFinite() && it > 0f } ?: 1f
    }

    /** Chaves de mudança: só publica de novo quando uma delas muda. */
    fun metadataKey(snap: StageTransportSnapshot): String = "${title(snap)}|${artist(snap)}|${durationMs(snap)}"

    fun stateKey(snap: StageTransportSnapshot): String =
        "${stateCode(snap)}|${actions(snap)}|${snap.positionMs}|${speed(snap)}|${snap.clickPlaying}"

    private var lastMeta: String? = null
    private var lastState: String? = null

    /** Esquece o que foi publicado (sessão nova). */
    fun reset() { lastMeta = null; lastState = null }

    /** Publica metadados e estado SÓ se mudaram; devolve quantas partes foram publicadas (0, 1 ou 2). */
    fun publish(session: MediaSessionCompat, snap: StageTransportSnapshot, art: android.graphics.Bitmap?): Int {
        var n = 0
        val mk = metadataKey(snap)
        if (mk != lastMeta) {
            lastMeta = mk
            val b = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title(snap))
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist(snap))
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, snap.bandName ?: "StageReaper")
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs(snap))
            if (art != null) b.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
            session.setMetadata(b.build())
            n++
        }
        val sk = stateKey(snap)
        if (sk != lastState) {
            lastState = sk
            session.setPlaybackState(buildState(snap))
            n++
        }
        return n
    }

    private fun buildState(snap: StageTransportSnapshot): PlaybackStateCompat {
        val b = PlaybackStateCompat.Builder()
            .setActions(actions(snap))
            .setState(stateCode(snap), snap.positionMs.coerceAtLeast(0L), speed(snap))
        if (!snap.isRecording) {
            b.addCustomAction(
                PlaybackStateCompat.CustomAction.Builder(
                    ACTION_TOGGLE_CLICK, if (snap.clickPlaying) "Desligar Click" else "Ligar Click", R.drawable.ic_media_click
                ).build()
            )
            b.addCustomAction(PlaybackStateCompat.CustomAction.Builder(ACTION_STOP_ALL, "Parar", R.drawable.ic_media_stop_square).build())
        }
        return b.build()
    }

    /** Executa um botão do sistema (chamado pelo serviço; os callbacks da tela vão pela thread principal). */
    fun execute(cmd: Cmd, snap: StageTransportSnapshot, seekMs: Long = 0L) {
        val countingIn = snap.isCountingIn || runCatching { NativeAudioBridge.isLoaded && NativeAudioBridge.getCountInBeatsRemaining() > 0 }
            .getOrDefault(false)
        when (resolve(cmd, snap, countingIn)) {
            Effect.NOOP -> Unit
            Effect.RESTART -> TransportRestart.restartFromStart(snap.hasVs, snap.vsPlaying, snap.clickPlaying,
                seekVs = { StageAudioService.onSystemSeekTo?.invoke(0L) })
            Effect.SELECT_NEXT_PAUSED -> {
                StageAudioService.onSystemStopAll?.invoke()
                snap.nextSongId?.let { StageAudioService.onSystemSelectSong?.invoke(it) }
            }
            Effect.TOGGLE_CLICK -> {
                // v7.8a-2: a regra é a do botão da tela (ClickToggle); sem a tela viva, só o Click no motor
                val toggle = StageAudioService.onSystemToggleClick
                if (toggle != null) toggle()
                else if (NativeAudioBridge.isLoaded) NativeAudioBridge.setMetronomePlaying(!NativeAudioBridge.isMetronomePlaying())
            }
            Effect.STOP_AND_ZERO -> {
                StageAudioService.onSystemStopAll?.invoke()
                if (snap.hasVs) StageAudioService.onSystemSeekTo?.invoke(0L)
            }
            Effect.SEEK -> StageAudioService.onSystemSeekTo?.invoke(seekMs.coerceIn(0L, durationMs(snap)))
        }
        StageTransportPoller.kick() // v7.8a-1: parado com a tela apagada o poller dorme; o botão o acorda
    }
}
