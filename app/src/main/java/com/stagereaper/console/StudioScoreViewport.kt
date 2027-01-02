package com.stagereaper.console

import alphaTab.model.Score
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/*
 * v7.3: visor do Estúdio (partitura/TAB/cifra), cabeçalho e estados vazios — antes no corpo do StudioTab.
 */

/** Carregando → só cifra / vazio → partitura carregada. Os diálogos comuns ficam por cima nos três casos. */
@Composable
internal fun StudioBody(m: StudioSongModel, env: StudioEnv, vsPosSec: Float) {
    if (m.loading) {
        // V7.7.3: "Carregando partitura…" com barra fina no lugar do círculo solto (lendo o arquivo)
        Box(Modifier.fillMaxSize()) { ScoreLoadingHint(Modifier.align(Alignment.TopCenter)) }
        return
    }
    val readyMeta = m.meta
    val readyScore = m.score
    if (readyMeta == null || readyScore == null) {
        StudioNoScore(m, env, vsPosSec)
    } else {
        StudioScoreLoaded(m, env, vsPosSec, readyScore, readyMeta)
    }
    StudioCommonDialogs(m, env)
}

@Composable
private fun StudioNoScore(m: StudioSongModel, env: StudioEnv, vsPosSec: Float) {
    val cifraLines = m.cifra
    if (cifraLines != null) {
        StudioCifraOnly(m, env, vsPosSec, cifraLines)
    } else {
        val message = m.loadError ?: STUDIO_EMPTY_MESSAGE
        StudioEmptyState(
            title = env.activeSong.title,
            message = message,
            actionLabel = "Importar arquivo",
            onAction = { m.launchImport() },
            secondaryLabel = "Buscar na web",
            onSecondary = { m.showBrowser = true },
            tertiaryLabel = "Transcrever do áudio",
            onTertiary = { m.showTranscribe = true }
        )
    }
}

private const val STUDIO_EMPTY_MESSAGE =
    "Importe a partitura/tablatura (Guitar Pro .gp3 a .gp, MusicXML ou MIDI) ou a cifra " +
        "(ChordPro/TXT) desta música, busque na web com o nome e a banda já preenchidos — ou transcreva " +
        "do próprio VS, de stems ou com o separador neural, tudo offline."

/** Só cifra: cabeçalho + cifra + transporte simples do VS. */
@Composable
private fun StudioCifraOnly(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, cifraLines: List<String>) {
    val side = env.studioLayout.sidePanel
    Column(Modifier.fillMaxSize()) {
        StudioTitleStrip(title = StudioHeaderSpec.title(env.activeSong.title, env.activeSong.artist, "") + " · Cifra", editing = false,
            onDoneEditing = {}, onOpenMenu = { m.showMenu = true }, modifier = Modifier.background(CardDark),
            trailing = { if (side) StudioPanelToggle(m, env) })
        VsMismatchNotice()
        StudioCifraView(m, env, vsPosSec, cifraLines, Modifier.weight(1f).fillMaxWidth())
        if (!(side && m.session.panelHidden)) Surface(color = CardDark, border = BorderStroke(1.dp, BorderSubtle)) {
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val hasAudio = env.hasStageAudio
                RestartButton(hasAudio) { TransportRestart.restartStudio(hasAudio, env.isVsPlaying) }
                Spacer(Modifier.width(6.dp))
                StudioPlayButton(env.isVsPlaying, hasAudio) {
                    if (hasAudio) env.onToggleVsPlay() else m.onStatusMessage("Vincule um VS a esta música no Setlist.")
                }
                Spacer(Modifier.width(10.dp))
                StudioClock(vsPosSec, env.vsDurSec, cifraBarLabel(m, env, vsPosSec), 100, onSpeedTap = {})
            }
        }
    }
}

/** Partitura carregada: efeitos do motor, layout (painel lateral ou inferior) e diálogos próprios. */
@Composable
private fun StudioScoreLoaded(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, score: Score, meta: StudioScoreMeta) {
    StudioScoreSyncEffects(m, env, score, meta)
    StudioAudioRoutingEffects(m, env, score, meta)
    StudioTrainerLapEffect(m, vsPosSec, env.isVsPlaying)
    StudioQuickTabHost(m, score)
    if (env.studioLayout.sidePanel) {
        StudioSideLayout(m, env, vsPosSec, score, meta)
    } else {
        StudioPortraitLayout(m, env, vsPosSec, score, meta)
    }
    if (m.showTrackSheet) StudioTrackCentralSheet(m, env, score, meta)
    if (m.showSoundFontBank) StudioSoundFontBankHost(m)
    if (m.showDeleteConfirm) StudioDeleteScoreDialog(m)
}

/** Visor: cifra sincronizada ou alphaTab. Tocar na partitura fecha a gaveta aberta (o toque segue para o alphaTab). */
@Composable
internal fun StudioScoreArea(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, score: Score, modifier: Modifier) {
    val drawerOpen = m.openCategory != null
    val closeOnTouch = Modifier.pointerInput(drawerOpen) {
        if (!drawerOpen) return@pointerInput
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            m.openCategory = null
        }
    }
    val cifraLines = if (m.showCifra) m.cifra else null
    // V7.7: respiro acima da partitura (a afinação "③ = F ⑥ = C" no topo não encosta na borda)
    Column(modifier.then(closeOnTouch)) {
        VsMismatchNotice()
        if (cifraLines != null) {
            StudioCifraView(m, env, vsPosSec, cifraLines, Modifier.weight(1f).fillMaxWidth())
        } else {
            // V7.7: respiro acima da partitura (a afinação "③ = F ⑥ = C" no topo não encosta na borda)
            // v7.8c-ui: deitado, o compasso 1 não encosta mais na barra de abas
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = StudioHeaderSpec.SCORE_TOP_PAD_DP.dp,
                start = StudioHeaderSpec.scoreStartPadDp(env.studioLayout.sidePanel).dp)) {
                StudioAlphaTabHost(m, env, score, maxWidth.value.toInt(), maxHeight.value.toInt())
                // coluna da direita recolhida: a barra de copiar/colar vem para cima da partitura
                if (env.studioLayout.sidePanel && m.session.panelHidden && !m.editing) {
                    Box(Modifier.align(Alignment.BottomCenter)) { StudioClipBarHost(m, env, score) }
                }
            }
        }
    }
}

@Composable
private fun StudioAlphaTabHost(m: StudioSongModel, env: StudioEnv, score: Score, widthDp: Int, heightDp: Int) {
    val side = env.studioLayout.sidePanel
    val displayed = m.displayedTrack
    val percussion = StudioEditor.isPercussion(score, displayed)
    val stave = if (percussion) StudioViewMode.BOTH else m.staveMode
    val horizontal = m.session.scoreStrip(side)
    // v7.8e: em pé, abrir gaveta ou a barra de copiar não muda a escala (senão a partitura redesenhava a cada toque)
    val tallest = remember(side) { intArrayOf(0) }
    if (heightDp > tallest[0] || side) tallest[0] = heightDp
    val zoom = if (side) m.session.scoreZoomSide else m.session.scoreZoom
    val beats = remember(score, displayed) { StudioPageFit.busyBeats(score, displayed) }
    val page = if (side && !horizontal) StudioPageFit.of(widthDp, heightDp, percussion || stave != StudioViewMode.BOTH, beats, zoom) else null
    val scale = page?.scale ?: StudioReading.scale(horizontal, tallest[0], zoom)
    val speed = m.effectiveRate.toDouble()
    AlphaTabScoreView(
        modifier = Modifier.fillMaxSize(),
        score = score,
        trackIndex = displayed,
        landscape = horizontal,
        staveMode = stave,
        scale = scale,
        barsPerRow = page?.barsPerRow ?: 0,
        vsDurSec = env.vsDurSec,
        isVsPlaying = env.isVsPlaying,
        syncRevision = m.syncRevision,
        playbackSpeed = speed,
        visualOffsetMs = m.visualOffsetMs,
        editing = m.editing,
        onBeatTapped = m.onBeatTapped
    )
}

/** V7.7: faixa do título (retrato e paisagem) — título completo + ⋮; "✓ Concluir" quando está editando. */
@Composable
internal fun StudioTitleStripHost(m: StudioSongModel, env: StudioEnv, score: Score, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    StudioTitleStrip(
        title = StudioHeaderSpec.title(env.activeSong.title, env.activeSong.artist, score.artist),
        editing = m.editing,
        onDoneEditing = { m.toggleEditFromMenu() },
        onOpenMenu = { m.showMenu = true },
        modifier = modifier,
        trailing = { TempPill(onlyWarm = true); trailing() }
    )
}

/**
 * V7.7 — retrato: faixa do título e, logo abaixo, a linha inteira dos controles: [A | B] à esquerda e a pílula do
 * instrumento ocupando o resto (sem truncar "Guitarra Overdrive · 6 stems").
 */
@Composable
internal fun StudioTopRowHost(m: StudioSongModel, env: StudioEnv, score: Score) {
    Column(Modifier.fillMaxWidth().background(CardDark)) {
        StudioTitleStripHost(m, env, score)
        if (!m.editing) {
            // V7.7.3: pílula em largura total (42 dp, nome inteiro); A · Stem | B · Synth numa linha fina só com stems
            Column(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StudioPillHost(m, env, score, Modifier.fillMaxWidth(), STUDIO_PILL_WIDE_DP, minHeightDp = StudioCentralRules.PILL_PORTRAIT_DP,
                    oneLine = true)
                if (m.abAvailable) StudioAbSwitch(m.abSide, { m.abSide = it }, Modifier.fillMaxWidth(), heightDp = StudioCentralRules.AB_ROW_DP)
            }
        }
    }
}

/** Pílula da pista exibida + estado dos stems (abre a Central de Faixas & Mixer). */
@Composable
internal fun StudioPillHost(
    m: StudioSongModel, env: StudioEnv, score: Score, modifier: Modifier, maxWidthDp: Int, minHeightDp: Int = 44, oneLine: Boolean = false
) {
    val displayed = m.displayedTrack
    val icon = remember(score, displayed) {
        runCatching { trackOf(score, displayed)?.let { instrumentOf(it).icon } }.getOrNull() ?: "🎼"
    }
    val ready = m.stemsReady
    val generating = env.stemsGenerating
    val led = when {
        generating -> LedAmber
        ready != null && m.stemsOn -> AccentGreen
        ready != null -> AccentCyan
        else -> TextSecondary
    }
    val stemsText = StudioCentralRules.pillStems(ready?.names?.size, generating)
    val trackCount = remember(score) { runCatching { score.tracks.length.toInt() }.getOrDefault(1) }
    StudioAudioPill(
        icon = icon, trackName = m.trackLabel(score), stemsText = stemsText, ledColor = led,
        onClick = { m.openCategory = null; m.showTrackSheet = true }, modifier = modifier, maxWidthDp = maxWidthDp,
        chevron = StudioCentralRules.pillChevron(trackCount, ready?.names?.size), minHeightDp = minHeightDp, oneLine = oneLine
    )
}

/** Painel de edição por toque (7.3). */
@Composable
internal fun StudioEditPanelHost(m: StudioSongModel, env: StudioEnv, score: Score, modifier: Modifier) {
    val displayed = m.displayedTrack
    val sel = m.selectedRef
    val beatInfo = remember(score, sel) { sel?.let { beatInfoOf(score, it) } }
    val busy = m.editBusy
    StudioEditPanel(
        info = beatInfo,
        percussion = StudioEditor.isPercussion(score, displayed),
        stringCount = StudioEditor.stringCount(score, displayed),
        canUndo = m.undoStack.isNotEmpty() && !busy,
        canRedo = m.redoStack.isNotEmpty() && !busy,
        busy = busy,
        setlistLyrics = env.activeSong.lyricsAndChords,
        actions = m.editActions,
        modifier = modifier
    )
}
