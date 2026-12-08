package com.stagereaper.console

import alphaTab.model.Score
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * v7.3: efeitos do Estúdio (motor, stems, fila de jobs) em composables pequenos — cada um vira um método curto no DEX.
 * Ordem e chaves dos LaunchedEffect iguais às do StudioTab monolítico (zero regressão no motor/relógios).
 */

/** Seletores de arquivo (importar partitura/cifra, exportar, importar .sf2). */
@Composable
internal fun StudioLaunchers(m: StudioSongModel) {
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) m.importFromUri(uri)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        m.writeExport(uri)
    }
    val soundFontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) m.importSoundFont(uri)
    }
    m.launchImport = { importLauncher.launch(arrayOf("*/*")) }
    m.launchExportFile = { name -> exportLauncher.launch(name) }
    m.launchSoundFont = { soundFontLauncher.launch(arrayOf("*/*")) }
}

/** Parâmetros do StudioTab + derivados lembrados (grade efetiva, letra para a cifra sincronizada, fila de jobs). */
@Composable
internal fun rememberStudioEnv(
    m: StudioSongModel,
    activeSong: SetlistSong,
    activeVsTrack: VsTrackItem?,
    hasStageAudio: Boolean,
    isVsPlaying: Boolean,
    vsDurSec: Float,
    onToggleVsPlay: () -> Unit,
    onApplyStemBeatMap: (((Long) -> String?) -> String)?,
    studioLayout: StageLayout.Studio,
    stageWindow: StageWindow,
    vsPcmPath: String?
): StudioEnv {
    val cifraLyrics = rememberCifraLyrics(activeSong, m.cifraSync)
    // Grade do VS (somente leitura): o .beatmap efetivo da faixa que está carregada no motor
    val payloadJson = activeVsTrack?.beatMapPayload
    val beatPayload = remember(payloadJson) { BeatMapPayload.parse(payloadJson) }
    val beatGrid = rememberBeatGrid(m, payloadJson, beatPayload)
    val bgJob by TranscriptionJobs.state.collectAsState()
    val job = bgJob
    val stemsGenerating = job != null && job.kind == TranscriptionJobs.Kind.STEMS && job.running && job.songId == m.songId
    return StudioEnv(
        activeSong = activeSong, activeVsTrack = activeVsTrack, hasStageAudio = hasStageAudio, isVsPlaying = isVsPlaying,
        vsDurSec = vsDurSec, onToggleVsPlay = onToggleVsPlay, onApplyStemBeatMap = onApplyStemBeatMap,
        studioLayout = studioLayout, stageWindow = stageWindow, vsPcmPath = vsPcmPath, beatPayload = beatPayload,
        beatGrid = beatGrid, cifraLyrics = cifraLyrics, stemsGenerating = stemsGenerating
    )
}

/**
 * v7.4/v6.6: toda transcrição guarda a grade em que as notas foram quantizadas (.beatmap, neural ou fixa) — o cursor,
 * os sync points e o synth seguem essa grade mesmo com o .beatmap do VS não confiável ou ausente.
 */
@Composable
private fun rememberBeatGrid(m: StudioSongModel, payloadJson: String?, beatPayload: BeatMapPayload?): ScoreSync.BeatGrid? {
    val meta = m.meta
    val hasMeta = meta != null
    val gridOverride = remember(m.songId, meta?.sourceFileName, meta?.importedAtMs) {
        if (hasMeta) ScoreStorage.loadGridOverride(m.context, m.songId) else null
    }
    val trusted = beatPayload?.isTrusted == true
    return remember(payloadJson, gridOverride, trusted) {
        gridOverride?.let { ScoreSync.BeatGrid.fromBeatMapJson(it) }
            ?: if (trusted) ScoreSync.BeatGrid.fromBeatMapJson(payloadJson) else null
    }
}

/** v6.4: letra da música do Setlist para a cifra sincronizada (LRC com tempos; letra simples pelos blocos de voz). */
@Composable
private fun rememberCifraLyrics(song: SetlistSong, sync: CifraSync?): List<Triple<Double, Double, String>> =
    remember(song.syncedLines, song.lyricsAndChords, song.lyricOffsetSec, sync) {
        when {
            sync == null -> emptyList()
            song.syncedLines.isNotEmpty() -> {
                val ls = song.syncedLines.sortedBy { it.timeSec }.filter { it.text.isNotBlank() }
                ls.mapIndexed { i, l ->
                    val t = (l.timeSec + song.lyricOffsetSec).toDouble()
                    val next = ls.getOrNull(i + 1)?.let { (it.timeSec + song.lyricOffsetSec).toDouble() } ?: (t + 6.0)
                    Triple(t, next, l.text.trim())
                }
            }
            else -> CifraLayout.timePlainLyrics(CifraLayout.plainLyrics(song.lyricsAndChords), sync.vocalBlocks)
        }
    }

/** Carga da música + fila de jobs em segundo plano + stems (rodam com ou sem partitura carregada). */
@Composable
internal fun StudioSongEffects(m: StudioSongModel, env: StudioEnv) {
    LaunchedEffect(m) { m.load() }
    val bgJob by TranscriptionJobs.state.collectAsState()
    LaunchedEffect(bgJob, m) {
        val j = bgJob ?: return@LaunchedEffect
        m.onJobState(j)
    }
    StudioStemsEffects(m, env.vsPcmPath)
}

@Composable
private fun StudioStemsEffects(m: StudioSongModel, vsPcmPath: String?) {
    LaunchedEffect(m, vsPcmPath) {
        val r = withContext(Dispatchers.IO) { StudioStems.ready(m.context, m.songId, vsPcmPath) }
        m.stemsReady = r
        if (r != null) m.stemsMix = StudioStems.loadMix(m.context, m.songId, r.names.size)
    }
    // Arquivos mapeados no motor só enquanto há stems prontos (o Palco limpa tudo ao sair do Estúdio)
    val ready = m.stemsReady
    val synthReady = m.synthReady
    LaunchedEffect(ready, synthReady) {
        if (!synthReady) return@LaunchedEffect
        val ok = ready != null && withContext(Dispatchers.IO) { StudioNativeBridge.stemsLoad(ready.files, ready.frames) }
        if (!ok) StudioNativeBridge.stemsClear()
        if (ready != null && !ok) { m.stemsOn = false; m.onStatusMessage("Não foi possível abrir os stems desta música.") }
    }
    LaunchedEffect(ready) { if (ready == null) m.abSide = StudyTools.AbSide.OFF }
    val abStemActive = m.abStemActive
    val stemsOn = m.stemsOn
    LaunchedEffect(stemsOn, ready, synthReady, abStemActive) {
        if (synthReady) StudioNativeBridge.stemsSetEnabled((stemsOn || abStemActive) && ready != null)
    }
    val mix = m.stemsMix
    val abStemIdx = m.abStemIdx
    LaunchedEffect(mix, synthReady, abStemActive, abStemIdx) {
        // Lado A do A/B: só o stem da pista (Solo temporário; a mistura salva do músico não muda)
        val g = if (abStemActive) StudyTools.abStemMix(m.stemsReady?.names?.size ?: 0, abStemIdx) else mix
        if (synthReady && g.gains.isNotEmpty()) StudioNativeBridge.stemsSetMix(g.gains, g.mute, g.solo)
    }
}

/**
 * Partitura carregada: sync points do .beatmap → MIDI no tempo do VS → synth; stem da pista para o A/B; contagem.
 */
@Composable
internal fun StudioScoreSyncEffects(m: StudioSongModel, env: StudioEnv, score: Score, meta: StudioScoreMeta) {
    val beatGrid = env.beatGrid
    val synthReady = m.synthReady
    // Refeitos quando a grade, o deslocamento ou a partitura (edição) mudam; o MIDI usa os mesmos sync points do cursor
    LaunchedEffect(score, beatGrid, meta.barOffset, meta.fineOffsetMs, synthReady) {
        val fallbackMs = (env.beatPayload?.downbeatSec ?: 0f) * 1000.0
        m.syncPointCount = ScoreSync.applySyncPoints(score, beatGrid, meta.barOffset, meta.fineOffsetMs, fallbackMs)
        m.syncRevision++
        val result = withContext(Dispatchers.Default) { runCatching { StudioMidi.build(score) } }
        result.onSuccess { b ->
            m.built = b
            if (synthReady) StudioNativeBridge.setEvents(b.events)
        }.onFailure {
            m.built = null
            m.onStatusMessage("Não foi possível gerar o MIDI desta partitura: ${it.message ?: "erro"}")
        }
    }
    // v7.2.2: stem que corresponde à pista exibida (para a chave A/B)
    val ready = m.stemsReady
    val abTrack = m.displayedTrack
    LaunchedEffect(ready, abTrack, score) {
        val names = ready?.names
        m.abStemIdx = if (names == null) -1 else runCatching {
            val t = score.tracks[abTrack]
            StudyTools.stemForTrack(t.name, t.playbackInfo.program.toInt(), StudioEditor.isPercussion(score, abTrack), names)
        }.getOrDefault(-1)
    }
    // v7.2.2: contagem na tela (o motor é lido só enquanto a contagem existe, a cada 60 ms)
    val counting = m.countInLeft > 0
    LaunchedEffect(counting) {
        while (m.countInLeft > 0) {
            delay(60)
            m.countInLeft = StudioNativeBridge.countInRemaining()
        }
    }
}

/** Chave SYNTH|VS|MISTO + mixer (Solo/Mute/volume por canal) + "VS silencioso" quando a música não tem VS. */
@Composable
internal fun StudioAudioRoutingEffects(m: StudioSongModel, env: StudioEnv, score: Score, meta: StudioScoreMeta) {
    val audioMode = meta.audioMode
    val synthReady = m.synthReady
    val hasStageAudio = env.hasStageAudio
    val built = m.built
    val synthVolume = m.synthVolume
    val abSide = m.abSide
    val abTrack = m.displayedTrack
    LaunchedEffect(audioMode, synthReady, hasStageAudio, built, meta.mutedTracks, meta.soloTracks, meta.trackVolumes,
        synthVolume, abSide, abTrack) {
        if (!synthReady) return@LaunchedEffect
        // A/B: A = só o stem da pista (VS pelos stems, synth mudo); B = só a pista da TAB no synth (VS mudo)
        val ab = if (m.stemsReady != null) abSide else StudyTools.AbSide.OFF
        val gainsMeta = if (ab == StudyTools.AbSide.SYNTH) meta.copy(soloTracks = setOf(abTrack), mutedTracks = emptySet()) else meta
        StudioNativeBridge.setChannelGains(studioChannelGains(score, gainsMeta))
        StudioNativeBridge.setSynthVolume(synthVolume)
        StudioNativeBridge.setSynthEnabled(StudioAudioRules.synthEnabled(ab, audioMode))
        StudioNativeBridge.setVsGain(StudioAudioRules.vsGain(ab, audioMode))
        val endSec = ((built?.endMs ?: 0.0) / 1000.0 + 2.0).toFloat()
        m.silentActive = if (!hasStageAudio && audioMode.usesSynth && built != null) {
            StudioNativeBridge.setSilentTransport(endSec)
        } else {
            if (!hasStageAudio) StudioNativeBridge.setSilentTransport(0f)
            false
        }
    }
    StudioTempoPitchLoopEffects(m)
}

@Composable
private fun StudioTempoPitchLoopEffects(m: StudioSongModel) {
    val synthReady = m.synthReady
    // Velocidade de estudo sem alterar o tom (Signalsmith Stretch; bypass em 100%)
    val rate = m.effectiveRate
    LaunchedEffect(rate, synthReady) {
        StudioNativeBridge.setPreservePitch(true)
        if (NativeAudioBridge.isLoaded) NativeAudioBridge.setVsPlaybackRate(rate)
    }
    // v7.2.2: transposição −6…+6 (VS pelo Signalsmith + synth); o Palco volta a 0 ao sair
    val semis = m.pitchSemis
    LaunchedEffect(semis, synthReady) {
        if (synthReady) StudioNativeBridge.setPitchSemitones(semis)
    }
    // Loop A–B por compassos (índices na ordem tocada, com repetições) convertido em segundos do VS
    val loopState = m.loopState
    val loopA = m.loopA
    val loopB = m.loopB
    val bars = m.bars
    LaunchedEffect(loopState, loopA, loopB, bars) {
        if (!NativeAudioBridge.isLoaded) return@LaunchedEffect
        if (loopState == StudioLoopState.ACTIVE && bars.isNotEmpty()) {
            val a = loopA.coerceIn(0, bars.lastIndex)
            val b = loopB.coerceIn(a, bars.lastIndex)
            NativeAudioBridge.setVsLoop(true, (bars[a].startMs / 1000.0).toFloat(), (bars[b].endMs / 1000.0).toFloat())
        } else {
            NativeAudioBridge.setVsLoop(false, 0f, 0f)
        }
    }
}

/** v7.2.2: Speed Trainer — cada volta B → A do loop sobe +5% até o teto. */
@Composable
internal fun StudioTrainerLapEffect(m: StudioSongModel, vsPosSec: Float, isVsPlaying: Boolean) {
    var lastPos by remember { mutableFloatStateOf(vsPosSec) }
    LaunchedEffect(vsPosSec) {
        val prev = lastPos
        lastPos = vsPosSec
        m.onPositionTick(prev, vsPosSec, isVsPlaying)
    }
}

/** Regras puras da chave A/B × SYNTH|VS|MISTO (testadas na JVM). */
internal object StudioAudioRules {
    fun synthEnabled(ab: StudyTools.AbSide, mode: StudioAudioMode): Boolean = when (ab) {
        StudyTools.AbSide.STEM -> false
        StudyTools.AbSide.SYNTH -> true
        StudyTools.AbSide.OFF -> mode.usesSynth
    }

    fun vsGain(ab: StudyTools.AbSide, mode: StudioAudioMode): Float = when (ab) {
        StudyTools.AbSide.STEM -> 1f
        StudyTools.AbSide.SYNTH -> 0f
        StudyTools.AbSide.OFF -> if (mode.usesVs) 1f else 0f
    }
}
