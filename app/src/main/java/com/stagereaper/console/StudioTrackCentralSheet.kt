package com.stagereaper.console

import alphaTab.model.Score
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * v7.3: Central de Faixas, Separação & Mixer (pílula do cabeçalho) e Banco de SoundFonts (botão Timbres da Central).
 * A montagem de estado/ações fica no [StudioSongModel] (funções comuns) — aqui só a composição.
 */
@Composable
internal fun StudioTrackCentralSheet(m: StudioSongModel, env: StudioEnv, score: Score, meta: StudioScoreMeta) {
    val throttle = remember { FaderThrottle() }
    val tracks = remember(score, meta) { centralTracks(score, meta) }
    val installedPacks = remember {
        listOf(StudioModelStore.Pack.HD, StudioModelStore.Pack.FAST).filter { StudioModelStore.isInstalled(m.context, it) }
    }
    val ui = m.centralUi(env, score, tracks, installedPacks)
    val act = m.centralActions(env, throttle)
    StudioCentralDialog(ui = ui, act = act)
}

internal fun centralTracks(score: Score, meta: StudioScoreMeta): List<CentralTrack> =
    score.tracks.toList().mapIndexed { i, t ->
        val ins = instrumentOf(t)
        CentralTrack(i, ins.icon, t.name.ifBlank { "Faixa ${i + 1} · ${ins.name}" }, meta.trackVolume(i),
            i in meta.mutedTracks, i in meta.soloTracks, meta.isTrackAudible(i), manual = i in meta.manualTracks)
    }

@Composable
internal fun StudioSoundFontBankHost(m: StudioSongModel) {
    StudioSoundFontBankDialog(
        soundFontName = m.soundFontName,
        onSoundFontChanged = { name ->
            m.soundFontName = name
            m.onStatusMessage("Timbres ativos: $name")
        },
        onImport = { m.launchSoundFont() },
        onDefault = { m.restoreDefaultSoundFont() },
        onDismiss = { m.showSoundFontBank = false }
    )
}
