package com.stagereaper.console

import alphaTab.model.Score
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/*
 * v7.3: diálogos do Estúdio (menu ⋯, navegador, transcrição, stems, editor rápido da TAB, remover partitura).
 * Cada um é um composable próprio — antes eram lambdas `@Composable` declaradas dentro do StudioTab.
 */

/** Menu, navegador, transcrição e stems: valem com e sem partitura carregada. */
@Composable
internal fun StudioCommonDialogs(m: StudioSongModel, env: StudioEnv) {
    if (m.showMenu) StudioMenuHost(m, env)
    if (m.showBrowser) StudioBrowserHost(m, env)
    if (m.showTranscribe) StudioTranscribeHost(m, env)
    if (m.showStems) StudioStemsHost(m, env)
    if (m.calibUi.visible) StudioCalibrationHost(m)
    if (m.reportUi.visible) StudioReportDialog(m.reportUi)
    if (m.showCifraDelete) StudioDeleteCifraDialog(m)
    if (m.showRestoreConfirm) StudioRestoreOriginalDialog(m)
}

@Composable
private fun StudioMenuHost(m: StudioSongModel, env: StudioEnv) {
    val hasScore = m.score != null
    val canSeparate = env.hasStageAudio && env.vsPcmPath != null
    val onStems: (() -> Unit)? = when {
        hasScore -> ({ m.showTrackSheet = true })
        canSeparate -> ({ m.showStems = true })
        else -> null
    }
    val onEditScore: (() -> Unit)? = if (hasScore && !m.showCifra) ({ m.toggleEditFromMenu() }) else null
    val title = env.activeSong.title
    val meta = m.meta
    val canRestore = remember(meta) { meta != null && ScoreStorage.hasAiOriginal(m.context, meta) }
    StudioActionsMenu(
        hasScore = hasScore,
        hasCifra = m.cifra != null,
        onImport = { m.launchImport() },
        onWebSearch = { m.showBrowser = true },
        onTranscribe = { m.showTranscribe = true },
        onExportGp = { m.export("gp", title) },
        onExportMidi = { m.export("mid", title) },
        onDeleteScore = { if (!ShowMode.blocks("remover a partitura")) m.showDeleteConfirm = true },
        onDeleteCifra = { if (!ShowMode.blocks("apagar a cifra")) m.showCifraDelete = true },
        onDismiss = { m.showMenu = false },
        onStems = onStems,
        onCalibrate = { m.calibUi.open(env.vsPcmPath, env.activeVsTrack?.beatMapPayload) },
        onReport = { m.reportUi.open() },
        onRegrid = {
            val name = m.meta?.originalFileName?.takeIf { it.isNotBlank() } ?: "Transcrição"
            m.calibUi.regrid(env.vsPcmPath, env.activeVsTrack?.beatMapPayload, name,
                TxTitle.full(env.activeSong.title, env.activeVsTrack?.title)) { m.handleImport(it) }
        },
        editing = m.editing,
        onEditScore = onEditScore,
        onRestoreOriginal = if (hasScore && canRestore) ({ if (!ShowMode.blocks("restaurar o original")) m.showRestoreConfirm = true }) else null,
        onHidePanel = if (env.studioLayout.sidePanel && !m.editing && !m.session.panelHidden) ({ m.session.panelHidden = true }) else null
    )
}

@Composable
private fun StudioBrowserHost(m: StudioSongModel, env: StudioEnv) {
    StudioBrowserDialog(
        songTitle = env.activeSong.title,
        songArtist = env.activeSong.artist,
        onDownloaded = { bytes, name -> m.importBytes(bytes, name) },
        onCapturedText = { text -> m.importBytes(text.toByteArray(Charsets.UTF_8), "cifra.txt") },
        onMessage = { m.onStatusMessage(it) },
        onDismiss = { m.showBrowser = false }
    )
}

@Composable
private fun StudioTranscribeHost(m: StudioSongModel, env: StudioEnv) {
    val tx = m.txState
    StudioTranscribeDialog(
        songId = m.songId,
        hasVs = env.vsPcmPath != null,
        vsPcmPath = env.vsPcmPath,
        gridTrusted = env.beatGrid != null,
        hasScore = m.score != null,
        state = tx,
        onStart = {
            // v7.2.1: separador ocupado gerando stems — uma separação por vez (memória)
            if (env.stemsGenerating) m.onStatusMessage("Aguarde a separação dos instrumentos terminar.")
            else m.startTranscription(it, env)
        },
        onCancelJob = { TranscriptionJobs.cancel() },
        onOpenResult = {
            m.showTranscribe = false
            tx.reset()
            TranscriptionJobs.clear()
        },
        onDismiss = {
            m.showTranscribe = false
            if (!tx.running) { tx.reset(); TranscriptionJobs.clear() }
        },
        currentBeatMapJson = env.activeVsTrack?.beatMapPayload,
        onApplyStemBeatMap = env.onApplyStemBeatMap
    )
}

@Composable
private fun StudioStemsHost(m: StudioSongModel, env: StudioEnv) {
    val installed = remember {
        listOf(StudioModelStore.Pack.HD, StudioModelStore.Pack.FAST).filter { StudioModelStore.isInstalled(m.context, it) }
    }
    val ready = m.stemsReady
    val pcm = env.vsPcmPath
    val ui = StudioStemsUi(
        names = ready?.names,
        generating = env.stemsGenerating,
        progress = m.stemsProgress,
        phase = m.stemsPhase,
        error = m.stemsError,
        packs = installed,
        estimateMb = { p -> pcm?.let { StudioStems.estimateBytes(it, p.sources.size) / 1_048_576 } ?: 0L },
        clipped = ready?.clipped ?: 0L
    )
    val abLabel = ready?.names?.getOrNull(m.abStemIdx)?.let { StudioStems.label(it) }
    StudioStemsDialog(
        ui = ui,
        enabled = m.stemsOn,
        onEnabled = { m.stemsOn = it },
        mix = m.stemsMix,
        onMix = { mix ->
            m.stemsMix = mix
            StudioStems.saveMix(m.context, m.songId, mix)
        },
        onGenerate = { m.generateStems(it, env) },
        onCancelGenerate = { TranscriptionJobs.cancel() },
        abSide = m.abSide,
        abStemLabel = abLabel,
        abAvailable = m.score != null && m.abStemIdx >= 0,
        onAbSide = { m.abSide = it },
        onDeleteSongStems = { m.deleteSongStems() },
        onDismiss = { m.showStems = false }
    )
}

/** v7.2.2: editor rápido na TAB (corda/casa) sem entrar no modo edição. */
@Composable
internal fun StudioQuickTabHost(m: StudioSongModel, score: Score) {
    val ref = m.quickTabRef ?: return
    val fingerings = remember(score, ref) { StudioEditor.fingeringsAt(score, ref) }
    val tuning = remember(score, ref.track) { StudioEditor.tuningLowToHigh(score, ref.track) }
    if (fingerings.isEmpty() || tuning.isEmpty()) {
        // v7.3 (auditoria): limpa fora da composição (antes escrevia estado no meio da composição)
        LaunchedEffect(ref) { m.quickTabRef = null }
        return
    }
    StudioQuickTabDialog(
        fingerings = fingerings,
        tuningLowToHigh = tuning,
        busy = m.editBusy,
        onMove = { from, to -> m.applyEdit { sc -> StudioEditor.moveNote(sc, ref, from.string, to); ref } },
        onDismiss = { m.quickTabRef = null }
    )
}

@Composable
private fun StudioRestoreOriginalDialog(m: StudioSongModel) {
    Dialog(onDismissRequest = { m.showRestoreConfirm = false }) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Restaurar o original da IA?", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "A partitura volta a ficar como a transcrição entregou e as suas edições saem da tela. O VS, a sincronia e a cifra " +
                        "não mudam. Para guardar a versão editada, exporte o .gp antes.",
                    color = TextSecondary, fontSize = 13.sp
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { m.showRestoreConfirm = false }) { Text("Cancelar", color = TextSecondary) }
                    TextButton(onClick = { m.restoreAiOriginal() }) { Text("Restaurar", color = AccentCyan, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun StudioDeleteCifraDialog(m: StudioSongModel) {
    StageConfirm("Apagar cifra?", "Apaga a cifra desta música no Estúdio (com o tom e o capo dela). A partitura, o VS e a letra do Setlist não mudam.",
        "Apagar", onConfirm = { m.showCifraDelete = false; m.deleteCifra() }, onDismiss = { m.showCifraDelete = false })
}

/** Confirmação simples de ação que apaga algo (cifra no Estúdio, gravação na aba Gravar). */
@Composable
internal fun StageConfirm(title: String, text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(text, color = TextSecondary, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) }
                    TextButton(onClick = onConfirm) { Text(action, color = AccentRed, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
internal fun StudioDeleteScoreDialog(m: StudioSongModel) {
    Dialog(onDismissRequest = { m.showDeleteConfirm = false }) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Remover partitura?", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Apaga a partitura (e as edições) do Estúdio desta música. O VS, o .beatmap, a cifra e o Setlist não mudam.",
                    color = TextSecondary, fontSize = 13.sp
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { m.showDeleteConfirm = false }) { Text("Cancelar", color = TextSecondary) }
                    TextButton(onClick = { m.deleteScore() }) { Text("Remover", color = AccentRed, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
