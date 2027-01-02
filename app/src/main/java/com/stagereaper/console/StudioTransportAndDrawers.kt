package com.stagereaper.console

import alphaTab.model.Score
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * v7.3: transporte enxuto (Play, relógio, SYNTH|VS|MISTO) + categorias com gaveta única + layouts lateral/inferior.
 * Antes eram lambdas dentro do StudioTab; agora cada bloco é um composable pequeno (um método curto no DEX).
 */

/**
 * Paisagem ou tela larga: a partitura ocupa toda a altura; o painel (largura que nunca come a partitura) leva título,
 * A/B, transporte, as categorias em grade e a gaveta aberta.
 */
@Composable
internal fun StudioSideLayout(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, score: Score, meta: StudioScoreMeta) {
    val layout = env.studioLayout
    val editing = m.editing
    val panelDp = if (editing) layout.panelEditDp else layout.panelDp
    val panelModifier = Modifier
        .width(panelDp.dp)
        .fillMaxHeight()
        .background(CardDark)
        .verticalScroll(rememberScrollState())
        .padding(start = 10.dp, end = 10.dp, top = StudioHeaderSpec.SIDE_TOP_PAD_DP.dp, bottom = StudioHeaderSpec.SIDE_BOTTOM_PAD_DP.dp)
    // v7.8c-ui: a faixa do título cruza a tela inteira (título mais largo e ⋮ no canto superior direito); embaixo, a partitura e a coluna
    Column(Modifier.fillMaxSize()) {
      StudioTitleStripHost(m, env, score, Modifier.background(CardDark)) { StudioSideReadTools(m, env, score) }
      Row(Modifier.weight(1f).fillMaxWidth()) {
        // folga à direita: o último compasso visível não encosta na divisória da coluna
        StudioScoreArea(m, env, vsPosSec, score, Modifier.weight(1f).fillMaxHeight().padding(end = StudioHeaderSpec.SCORE_END_PAD_DP.dp))
        // v7.8c-ui: o menu ⋮ esconde a coluna durante a leitura (editando ela sempre aparece)
        if (editing || !m.session.panelHidden) Column(modifier = panelModifier, verticalArrangement = Arrangement.spacedBy(StudioHeaderSpec.SIDE_GAP_DP.dp)) {
            StudioJobBanner()
            StudioClipBarHost(m, env, score)
            if (editing) {
                StudioEditPanelHost(m, env, score, Modifier)
            } else {
                StudioSideControls(m, env, vsPosSec, score, meta)
            }
        }
      }
    }
}

@Composable
private fun StudioSideControls(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, score: Score, meta: StudioScoreMeta) {
    // V7.7.2: blocos de cima mais baixos para Tom | Sincronia caberem inteiros (soma ≤ 305 dp, [StudioHeaderSpec.sidePanelDp])
    StudioPillHost(m, env, score, Modifier.fillMaxWidth(), env.studioLayout.panelDp, minHeightDp = StudioHeaderSpec.SIDE_PILL_DP)
    if (m.abAvailable) StudioAbSwitch(m.abSide, { m.abSide = it }, Modifier.fillMaxWidth(), heightDp = StudioHeaderSpec.SIDE_AB_DP)
    Row(verticalAlignment = Alignment.CenterVertically) {
        StudioPlayHost(m, env, StudioHeaderSpec.SIDE_PLAY_DP)
        Spacer(Modifier.width(10.dp))
        StudioClockHost(m, env, vsPosSec, Modifier.weight(1f))
    }
    StudioModeSwitch(m, env, meta, Modifier.fillMaxWidth(), StudioHeaderSpec.SIDE_MODE_DP)
    StudioCategoryHost(m, env, score, meta, grid = true)
}

/** Retrato: cabeçalho, partitura (65–75% da altura) e painel de controles com no máximo ~30% da altura. */
@Composable
internal fun StudioPortraitLayout(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, score: Score, meta: StudioScoreMeta) {
    Column(Modifier.fillMaxSize()) {
        StudioTopRowHost(m, env, score)
        StudioJobBanner()
        if (!m.showCifra) StudioPortraitReadTools(m, score)
        StudioScoreArea(m, env, vsPosSec, score, Modifier.weight(1f).fillMaxWidth())
        StudioClipBarHost(m, env, score)
        if (m.editing) {
            val editModifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())
            StudioEditPanelHost(m, env, score, editModifier)
        } else {
            StudioPortraitControls(m, env, vsPosSec, score, meta)
        }
    }
}

@Composable
private fun StudioPortraitControls(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, score: Score, meta: StudioScoreMeta) {
    val maxDp = StageLayout.studioPanelMaxDp(env.stageWindow)
    val columnModifier = Modifier
        .fillMaxWidth()
        .heightIn(max = maxDp.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 10.dp, vertical = 8.dp)
    Surface(color = CardDark, border = BorderStroke(1.dp, BorderSubtle)) {
        Column(columnModifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StudioPlayHost(m, env)
                Spacer(Modifier.width(10.dp))
                StudioClockHost(m, env, vsPosSec, Modifier.widthIn(min = 76.dp))
                Spacer(Modifier.width(8.dp))
                StudioModeSwitch(m, env, meta, Modifier.weight(1f))
            }
            StudioCategoryHost(m, env, score, meta, grid = false)
        }
    }
}

@Composable
internal fun StudioPlayHost(m: StudioSongModel, env: StudioEnv, sizeDp: Int = StageUi.MAIN_ACTION_MIN_DP) {
    val canPlay = env.hasStageAudio || m.silentActive
    // V7.7.3: |◄ logo à esquerda do Play — o cursor do alphaTab segue o motor, então volta ao c. 1 junto
    val counting = m.countInLeft > 0
    RestartButton(TransportRestart.enabled(canPlay, false, counting)) { TransportRestart.restartStudio(canPlay, env.isVsPlaying, counting) }
    Spacer(Modifier.width(6.dp))
    StudioPlayButton(env.isVsPlaying, canPlay, sizeDp) { m.playPause(env) }
}

/** V7.5 (S25 F2): mapa do VS (compassos numerados como no Palco) para o rodapé. */
@Composable
internal fun rememberVsBarMap(env: StudioEnv): BeatgridOps.Grid? {
    val raw = env.activeVsTrack?.beatMapPayload
    return remember(raw) { runCatching { BeatgridOps.grid(raw) }.getOrNull() }
}

@Composable
internal fun StudioClockHost(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, modifier: Modifier) {
    val countIn = m.countInLeft
    val barLabel = if (countIn > 0) "Contagem $countIn"
        else studioBarLabel(m, env, vsPosSec)
    StudioClock(vsPosSec, env.vsDurSec, barLabel, m.speedPct, onSpeedTap = { m.openCategory = StudioCategory.TEMPO }, modifier = modifier)
}

/** v7.8e: "c. 49", e "c. 49 · ♪ 50" quando a pauta aberta desenha outro número para o mesmo compasso. */
@Composable
private fun studioBarLabel(m: StudioSongModel, env: StudioEnv, vsPosSec: Float): String? {
    val scoreNumber = m.bars.getOrNull(m.currentBarIdx(vsPosSec))?.number
    val bar = StudioCategories.footerBar(rememberVsBarMap(env), vsPosSec, scoreNumber, m.meta?.barOffset ?: 0)
    return StudioBarLabels.clock(StudioCategories.currentBarLabel(bar), bar, scoreNumber, scoreVisible = m.viewMode != StudioViewMode.CIFRA)
}

@Composable
internal fun StudioModeSwitch(m: StudioSongModel, env: StudioEnv, meta: StudioScoreMeta, modifier: Modifier, heightDp: Int = 44) {
    val modes = StudioAudioMode.entries
    StageSegmented(
        options = modes.map { it.label },
        selected = modes.indexOf(meta.audioMode),
        onSelect = { m.onAudioMode(modes[it], env) },
        modifier = modifier, fontSize = 11, height = heightDp.dp
    )
}

@Composable
private fun StudioCategoryHost(m: StudioSongModel, env: StudioEnv, score: Score, meta: StudioScoreMeta, grid: Boolean) {
    val controls = m.controlsState(env, score, meta)
    val open = m.openCategory
    StudioCategoryBar(controls, open, grid = grid, onToggle = { c -> m.openCategory = if (m.openCategory == c) null else c })
    StudioDrawer(open) { StudioDrawerContent(m, env, meta, it) }
}

@Composable
private fun StudioDrawerContent(m: StudioSongModel, env: StudioEnv, meta: StudioScoreMeta, c: StudioCategory) {
    when (c) {
        StudioCategory.TEMPO -> StudioTempoDrawer(m, env)
        StudioCategory.PITCH -> StudioPitchDrawer(m)
        StudioCategory.SYNC -> StudioSyncDrawer(m, env, meta)
    }
}

@Composable
private fun StudioTempoDrawer(m: StudioSongModel, env: StudioEnv) {
    val speeds = StudioSpeed.entries
    StageSegmented(
        options = speeds.map { it.label }, selected = speeds.indexOf(m.speed),
        onSelect = { m.speed = speeds[it] }, accent = LedGreen, modifier = Modifier.fillMaxWidth()
    )
    StudioLoopHost(m, env)
    StudioTrainerChips(m)
    if (m.trainerOn) StudioTrainerSteppers(m)
}

@Composable
private fun StudioLoopHost(m: StudioSongModel, env: StudioEnv) {
    StudioPracticeBar(
        stacked = env.studioLayout.stackedPractice,
        showSpeed = false,
        speed = m.speed,
        onSpeed = { m.speed = it },
        loopState = m.loopState,
        hasBars = m.bars.isNotEmpty(),
        loopStartNumber = m.loopStartNumber,
        loopEndNumber = m.loopEndNumber,
        onToggleLoop = { m.toggleLoop() },
        onLoopStart = { m.nudgeLoopStart(it) },
        onLoopEnd = { m.nudgeLoopEnd(it) }
    )
}

@Composable
private fun StudioTrainerChips(m: StudioSongModel) {
    val countIn = m.countInLeft
    val countText = if (countIn > 0) "Contagem: $countIn" else "Count-in 1 comp."
    val trainerOn = m.trainerOn
    val trainerText = if (trainerOn) "Speed Trainer ligado" else "Speed Trainer"
    StudioChipFlow {
        StudyChip(text = countText, on = m.countInOn, accent = LedAmber, onClick = { m.countInOn = !m.countInOn })
        StudyChip(text = trainerText, on = trainerOn, accent = LedGreen, onClick = { m.toggleTrainer() })
    }
}

@Composable
private fun StudioTrainerSteppers(m: StudioSongModel) {
    val start = m.trainerStart
    val ceil = m.trainerCeil
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        StepperChip(label = "Início", value = "$start%", modifier = Modifier.weight(1f),
            onMinus = { m.nudgeTrainerStart(-5) }, onPlus = { m.nudgeTrainerStart(+5) })
        StepperChip(label = "Teto", value = "$ceil%", modifier = Modifier.weight(1f),
            onMinus = { m.nudgeTrainerCeil(-5) }, onPlus = { m.nudgeTrainerCeil(+5) })
    }
    val text = if (m.trainerRunning) "Agora ${m.trainerPct}% · +5% a cada volta do loop A–B até $ceil% (o tom não muda)."
        else "Marque o loop A–B: a cada volta a velocidade sobe 5% até o teto (o tom não muda)."
    Text(text, color = TextSecondary, fontSize = 11.sp)
}

@Composable
private fun StudioPitchDrawer(m: StudioSongModel) {
    val semis = m.pitchSemis
    StepperChip(label = "Tom (semitons, −6 a +6)", value = StudyTools.semisLabel(semis), modifier = Modifier.fillMaxWidth(),
        onMinus = { m.pitchSemis = StudyTools.clampSemis(m.pitchSemis - 1) },
        onPlus = { m.pitchSemis = StudyTools.clampSemis(m.pitchSemis + 1) })
    StudioChipFlow {
        if (semis != 0) StudyChip(text = "Tom original", on = false, accent = LedAmber, onClick = { m.pitchSemis = 0 })
        StudyChip(text = "Faixas & Mixer", on = m.stemsOn, accent = LedAmber, onClick = { m.showTrackSheet = true })
    }
    val tail = if (!m.abAvailable) "; a chave A/B (stem × synth) aparece lá quando esta música tem stems." else "."
    Text("O tom muda sem mudar a velocidade. Volume, Mute e Solo por instrumento ficam na pílula de Faixas & Mixer no topo$tail",
        color = TextSecondary, fontSize = 11.sp)
}

@Composable
private fun StudioSyncDrawer(m: StudioSongModel, env: StudioEnv, meta: StudioScoreMeta) {
    val needsReview = env.beatPayload?.needsReview == true
    StudioSyncPanel(
        stacked = true,
        hasVs = env.hasVs,
        gridOk = env.beatGrid != null,
        needsReview = needsReview,
        syncPoints = m.syncPointCount,
        barOffset = meta.barOffset,
        fineOffsetMs = meta.fineOffsetMs,
        onBarOffset = { m.nudgeBarOffset(it) },
        onFineOffset = { m.nudgeFineOffset(it) },
        onResetOffsets = { m.resetOffsets() },
        visualOffsetMs = m.visualOffsetMs,
        onVisualOffset = { m.nudgeVisualOffset(it) },
        expanded = true,
        onToggleExpanded = {}
    )
    StudioBarLabels.explain(m.bars.firstOrNull()?.number, meta.barOffset)?.let { Text(it, color = TextSecondary, fontSize = 11.sp) }
}
