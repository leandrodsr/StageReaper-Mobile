package com.stagereaper.console

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import java.io.File

// ============================================================================
// ABA GRAVAR: cabine ([RecordingBoothCard]) e gravações salvas
// ============================================================================

@Composable
internal fun GravarTab(
    hwStatus: HardwareRouteStatus,
    inputEnabled: Boolean,
    isInStreamActive: Boolean,
    inputLevelDb: Float,
    isRecording: Boolean,
    recElapsedSec: Int,
    recIncludeInput: Boolean,
    recIncludeVs: Boolean,
    recIncludeClick: Boolean,
    recStereo: Boolean,
    recordings: List<File>,
    recordingsMeta: List<RecordingMetadata>,
    bandSongs: List<SetlistSong>,
    onToggleIncludeInput: () -> Unit,
    onToggleIncludeVs: () -> Unit,
    onToggleIncludeClick: () -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onPlaybackStateChanged: (String?, Boolean) -> Unit,
    onToggleRecord: () -> Unit,
    onSaveRecordingMeta: (RecordingMetadata) -> Unit,
    onPromoteRecordingToVs: (File, String) -> Unit,
    onOpenLinkedSongOnStage: (String) -> Unit,
    onDeleteRecording: (File) -> Unit
) {
    val list = remember { RecListState() }
    val stage = StageVsIdentity.stage
    FocusTabWhileShown(FocusTabs.GRAVAR)
    RecListEffects(list, onPlaybackStateChanged)
    val actions = RecListActions(onSaveRecordingMeta, onPromoteRecordingToVs, onOpenLinkedSongOnStage, onDeleteRecording)
    list.pendingDelete?.let { RecDeleteDialog(it, list, recordingsMeta, onDeleteRecording) }
    val format = rememberRecFormat()
    val sources = RecSources(recIncludeInput, recIncludeVs, recIncludeClick, stage.audioLoaded)
    val takes = rememberTakes(recordings)
    // paisagem → gravador fixo à esquerda e lista de gravações à direita
    RecPanes(
        booth = {
            RecordingBoothCard(
                inputLabel = hwStatus.inputLabel, inputEnabled = inputEnabled, isInStreamActive = isInStreamActive,
                inputLevelDb = inputLevelDb, isRecording = isRecording, recElapsedSec = recElapsedSec,
                sources = sources, recStereo = recStereo, stage = stage, format = format,
                onToggleIncludeInput = onToggleIncludeInput, onToggleIncludeVs = onToggleIncludeVs,
                onToggleIncludeClick = onToggleIncludeClick, onToggleStereo = onToggleStereo,
                onToggleRecord = {
                    if (!isRecording) RecTakes.begin(RecTakes.tag(sources, recStereo, format.mixed), recordings.map { it.name })
                    onToggleRecord()
                }
            )
        },
        saved = {
            if (recIncludeVs && StageLayout.recordCompact(LocalStageWindow.current)) VsMismatchNotice()
            Text("Gravações salvas (${recordings.size})", color = RecPalette.cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp)
            if (recordings.isEmpty()) ConsoleCard { Text("Nenhuma gravação salva ainda.", color = TextSecondary, fontSize = 13.sp) }
            else recordings.forEach { file -> RecordingItem(file, recordingsMeta, bandSongs, list, takes[file.name], actions) }
        }
    )
}

/** Deitado no celular a cabine cabe inteira e não rola; o relógio e o REC nunca saem da tela. Nas outras janelas, as colunas de sempre. */
@Composable
private fun RecPanes(booth: @Composable () -> Unit, saved: @Composable () -> Unit) {
    val w = LocalStageWindow.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val two = StageLayout.adaptiveTwoPane(maxWidth.value, maxHeight.value, w.landscape, w.width == StageSizeClass.EXPANDED)
        if (!RecBooth.cabinFixed(StageLayout.recordCompact(w), two, maxHeight.value)) AdaptivePaneLayout(left = { booth() }, right = { saved() })
        else Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { booth() }
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f).fillMaxHeight().scrollHint(scroll).verticalScroll(scroll).padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) { saved() }
        }
    }
}

@Composable
private fun rememberRecFormat(): RecFormatState {
    val context = LocalContext.current
    return remember { RecFormatState(context.applicationContext) }
}

/** Etiquetas dos takes; a do que acabou de ser gravado entra quando o arquivo aparece na lista. */
@Composable
private fun rememberTakes(recordings: List<File>): Map<String, String> {
    val context = LocalContext.current
    return remember(recordings) {
        val saved = RecTakes.load(context)
        RecTakes.settle(saved, recordings.map { it.name }).also { if (it != saved) RecTakes.save(context, it) }
    }
}

private class RecListActions(
    val onSave: (RecordingMetadata) -> Unit,
    val onUseAsVs: (File, String) -> Unit,
    val onOpenSong: (String) -> Unit,
    val onDelete: (File) -> Unit
)

/** Player da lista, qual gravação está aberta e o rascunho de edição. */
@Stable
private class RecListState {
    val player = RecordingTimelinePlayer()
    val draft = RecordingDraft()
    /** A gravação ativa (a única expandida): a que está no player ou a que foi tocada na lista. */
    var active by mutableStateOf<String?>(null)
    var playingPath by mutableStateOf<String?>(null)
    var playingTitle by mutableStateOf<String?>(null)
    var playing by mutableStateOf(false)
    var posMs by mutableIntStateOf(0)
    var durMs by mutableIntStateOf(0)
    var pendingDelete by mutableStateOf<File?>(null)

    fun isOn(file: File): Boolean = playingPath == file.absolutePath

    private fun start(file: File, title: String, estimatedMs: Int) {
        player.playFile(file) { playing = false; posMs = 0 }
        playingPath = file.absolutePath
        active = file.absolutePath
        playingTitle = title
        posMs = 0
        durMs = player.getDurationMs().takeIf { it > 0 } ?: estimatedMs
        playing = true
    }

    fun toggle(file: File, title: String, estimatedMs: Int) {
        if (isOn(file) && playing) { player.pause(); playing = false } else start(file, title, estimatedMs)
    }

    fun seek(file: File, title: String, estimatedMs: Int, targetMs: Int) {
        if (!isOn(file)) start(file, title, estimatedMs)
        player.seekToMs(targetMs)
        posMs = targetMs
    }

    /** Abre/fecha a linha; fechar a que está tocando pausa (não sobra som sem controle na tela). */
    fun open(file: File) {
        if (active == file.absolutePath) {
            if (isOn(file) && playing) { player.pause(); playing = false }
            active = null
        } else active = file.absolutePath
    }

    fun release(file: File) {
        if (!isOn(file)) return
        runCatching { player.stop() }
        playingPath = null
        playingTitle = null
        playing = false
    }
}

@Composable
private fun RecListEffects(s: RecListState, onPlaybackStateChanged: (String?, Boolean) -> Unit) {
    DisposableEffect(Unit) {
        onDispose {
            runCatching { s.player.stop() }
            onPlaybackStateChanged(null, false)
        }
    }
    LaunchedEffect(s.playingTitle, s.playing) { onPlaybackStateChanged(s.playingTitle, s.playing) }
    LaunchedEffect(s.playingPath, s.playing) {
        while (s.playingPath != null && s.playing) {
            s.posMs = s.player.getCurrentMs()
            s.durMs = s.player.getDurationMs()
            s.playing = s.player.isPlaying()
            delay(100L)
        }
    }
}

@Composable
private fun RecDeleteDialog(file: File, s: RecListState, metas: List<RecordingMetadata>, onDelete: (File) -> Unit) {
    val title = RecNames.display(file.name, metas)
    StageConfirm("Excluir gravação?", "\"$title\" será apagada do aparelho. Não dá para desfazer.", "Excluir",
        onConfirm = {
            s.pendingDelete = null
            // o Modo show pode ter sido ligado com o diálogo aberto
            if (!ShowMode.blocks("excluir uma gravação")) { s.release(file); onDelete(file) }
        }, onDismiss = { s.pendingDelete = null })
}

/** Uma gravação: ▶ · nome · data/duração · MB · ⋮ numa linha; a ativa abre a barra de posição e o + Usar como VS. */
@Composable
private fun RecordingItem(file: File, metas: List<RecordingMetadata>, bandSongs: List<SetlistSong>, s: RecListState, take: String?, act: RecListActions) {
    val meta = metas.firstOrNull { it.fileName == file.name }
    val title = RecNames.display(file.name, meta?.customTitle)
    val estimatedMs = remember(file.absolutePath, file.length()) { estimateWavDurationMs(file) }
    val tag = take ?: remember(file.absolutePath, file.length()) { RecTakes.fromHeader(file) }
    val active = s.active == file.absolutePath
    val editing = s.draft.fileName == file.name
    Surface(shape = stageShape(12.dp), color = CardDark, border = BorderStroke(1.dp, if (active) AccentGreen.copy(alpha = 0.6f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
            val songId = RecLinks.songIdOf(file.name, meta, bandSongs)
            val linked = bandSongs.firstOrNull { it.id == songId }
            val details = RecBooth.withSong(RecBooth.details(title, file.name, estimatedMs, file.length(), tag), title, linked?.title ?: meta?.linkedSongTitle)
            RecordingLine(file, title, details, s, estimatedMs) {
                RecordingMenu(file, title, linked, act, onEdit = { s.draft.toggle(file, title, meta, songId, editing) }, onDelete = { s.pendingDelete = file })
            }
            if (editing) RecordingEditPanel(file, s.draft, bandSongs, act.onSave)
            if (active) RecordingActivePanel(file, title, estimatedMs, s) {
                RecordingBadges(linked, meta, act.onOpenSong) { act.onUseAsVs(file, title) }
            }
        }
    }
}

@Composable
private fun RecordingLine(file: File, title: String, details: String, s: RecListState, estimatedMs: Int, menu: @Composable () -> Unit) {
    val on = s.isOn(file) && s.playing
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp).clip(CircleShape).stagePress { s.toggle(file, title, estimatedMs) }
        ) {
            Icon(if (on) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (on) "Pausar $title" else "Ouvir $title",
                tint = if (on) AccentAmber else AccentGreen, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).clickable { s.open(file) }.padding(horizontal = 4.dp, vertical = 4.dp)) {
            Text(title, color = if (s.isOn(file)) AccentGreen else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(details, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        menu()
    }
}

@Composable
private fun RecordingMenu(file: File, title: String, linked: SetlistSong?, act: RecListActions, onEdit: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).stagePress { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Opções de $title", tint = TextSecondary, modifier = Modifier.size(22.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(CardElevated)) {
            RecMenuItem("Renomear e vincular") { open = false; onEdit() }
            RecMenuItem("Compartilhar") { open = false; shareRecording(context, file, title) }
            if (linked != null) RecMenuItem("Abrir no Palco: ${linked.title}") { open = false; act.onOpenSong(linked.id) }
            RecMenuItem("Excluir", danger = true) { open = false; if (!ShowMode.blocks("excluir uma gravação")) onDelete() }
        }
    }
}

@Composable
private fun RecMenuItem(label: String, danger: Boolean = false, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label, color = if (danger) AccentRed else TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        onClick = onClick)
}

/** Compartilha com o nome bonito (sem os caracteres que Windows e nuvens recusam); o arquivo do aparelho não muda. */
private fun shareRecording(context: Context, file: File, title: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, RecNames.fileSafe(title) + ".wav")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar áudio"))
    }
}

/** Barra de posição, |◄ −10s +10s e os selos da gravação ativa. */
@Composable
private fun RecordingActivePanel(file: File, title: String, estimatedMs: Int, s: RecListState, badges: @Composable () -> Unit) {
    val on = s.isOn(file)
    val dur = (if (on && s.durMs > 0) s.durMs else estimatedMs).coerceAtLeast(1)
    val pos = if (on) s.posMs else 0
    Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Slider(value = pos.toFloat().coerceIn(0f, dur.toFloat()), onValueChange = { s.seek(file, title, estimatedMs, it.toInt()) },
            valueRange = 0f..dur.toFloat(), colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(StageStudioExtensions.formatDurationMs(pos), color = TextSecondary, fontSize = 11.sp)
            RecordingTransportRow(s.player, on, { s.posMs = it }) {}
            Text(StageStudioExtensions.formatDurationMs(dur), color = TextSecondary, fontSize = 11.sp)
        }
        badges()
    }
}

/** Rascunho do painel "Renomear e vincular" ([fileName] = qual está aberta; null = nenhuma). */
@Stable
private class RecordingDraft {
    var fileName by mutableStateOf<String?>(null)
    var customTitle by mutableStateOf("")
    var notes by mutableStateOf("")
    var linkedSongId by mutableStateOf<String?>(null)
    /** Título da música guardado nos metadados (música de outra banda não está na lista desta tela). */
    var linkedSongTitle = ""

    fun toggle(file: File, title: String, meta: RecordingMetadata?, songId: String?, isOpen: Boolean) {
        if (isOpen) { fileName = null; return }
        fileName = file.name
        customTitle = title
        notes = meta?.qualityLabel?.takeIf { it != "Estéreo 48 kHz" }.orEmpty()
        linkedSongId = songId
        linkedSongTitle = meta?.linkedSongTitle.orEmpty()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingBadges(
    linkedSong: SetlistSong?, meta: RecordingMetadata?, onOpenLinkedSongOnStage: (String) -> Unit, onUseAsVs: () -> Unit
) {
    FlowRow(
        modifier = Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (linkedSong != null) {
            Surface(
                onClick = { onOpenLinkedSongOnStage(linkedSong.id) },
                shape = RoundedCornerShape(6.dp),
                color = AccentGreen.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, AccentGreen)
            ) {
                Text(
                    text = "Abrir no Palco: ${linkedSong.title}",
                    color = AccentGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        } else if (!meta?.linkedSongTitle.isNullOrBlank()) {
            BadgePill("Música: ${meta!!.linkedSongTitle}", AccentGreen)
        }

        if (!meta?.qualityLabel.isNullOrBlank() && meta?.qualityLabel != "Estéreo 48 kHz") {
            BadgePill(meta!!.qualityLabel, AccentAmber)
        }

        Surface(
            onClick = onUseAsVs,
            shape = RoundedCornerShape(6.dp),
            color = AccentCyan.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, AccentCyan)
        ) {
            Text(
                text = "+ Usar como VS",
                color = AccentCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingEditPanel(
    file: File, draft: RecordingDraft, bandSongs: List<SetlistSong>, onSaveRecordingMeta: (RecordingMetadata) -> Unit
) {
    Spacer(modifier = Modifier.height(8.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B1115))
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Nome, anotações e vínculo",
            color = AccentAmber,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )

        StageTextField(
            value = draft.customTitle,
            onValueChange = { draft.customTitle = it },
            label = "Nome da Gravação",
            placeholder = "Ex.: Ensaio — Primeiros Erros (take 2)"
        )

        StageTextField(
            value = draft.notes,
            onValueChange = { draft.notes = it },
            label = "Anotações / Deixas de Ensaio",
            placeholder = "Ex: Virada no refrão + click em L"
        )

        if (bandSongs.isNotEmpty()) {
            Text(
                text = "Vincular a uma Música / Letra do Setlist:",
                color = TextSecondary,
                fontSize = 11.sp
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = { draft.linkedSongId = null; draft.linkedSongTitle = "" },
                    shape = RoundedCornerShape(6.dp),
                    color = if (draft.linkedSongId == null) AccentCyan.copy(alpha = 0.2f) else CardElevated,
                    border = BorderStroke(1.dp, if (draft.linkedSongId == null) AccentCyan else BorderSubtle)
                ) {
                    Text(
                        text = "Sem vínculo",
                        color = if (draft.linkedSongId == null) AccentCyan else TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                bandSongs.forEach { s ->
                    val selected = draft.linkedSongId == s.id
                    Surface(
                        onClick = { draft.linkedSongId = s.id },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selected) AccentGreen.copy(alpha = 0.2f) else CardElevated,
                        border = BorderStroke(1.dp, if (selected) AccentGreen else BorderSubtle)
                    ) {
                        Text(
                            text = s.title,
                            color = if (selected) AccentGreen else TextPrimary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = { draft.fileName = null }) {
                Text("Cancelar", color = TextSecondary, fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Button(
                onClick = {
                    val chosenSong = bandSongs.firstOrNull { it.id == draft.linkedSongId }
                    onSaveRecordingMeta(
                        RecordingMetadata(
                            fileName = file.name,
                            customTitle = draft.customTitle.trim(),
                            linkedSongId = draft.linkedSongId,
                            linkedSongTitle = chosenSong?.title ?: draft.linkedSongTitle,
                            qualityLabel = draft.notes.trim()
                        )
                    )
                    draft.fileName = null
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text("Salvar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}
