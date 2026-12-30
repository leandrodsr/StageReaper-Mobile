package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pedidos de abrir as folhas do Palco, de qualquer aba, sem passar parâmetro por PalcoTab / SetlistTab (dex-guard). */
internal object StageSheets {
    var songId by mutableStateOf<String?>(null)
    var ready by mutableStateOf(false)
}

/** Montado uma vez, depois do Scaffold do StageReaperApp. */
@Composable
internal fun StageSheetsHost(
    ui: StageAppUi, bandUi: StageBandUi, tp: StageTransportUi, band: BandProfile?, activeSong: SetlistSong?, onWorkspace: (StageWorkspace) -> Unit
) {
    val fades = ui.workspace.pauseFade
    SideEffect {
        PauseFade.modes = fades
        bandUi.songCountIn = activeSong?.countIn
        val loaded = StageVsIdentity.loaded(ui.stageVsOverride, activeSong, band)
        StageVsIdentity.mismatch = StageVsIdentity.mismatchText(activeSong, loaded)
        StageVsIdentity.stage = StageVsIdentity.stageOf(activeSong, loaded, ui.recordingsList.map { it.name }, band?.name)
        SetlistCommands.edit = { change -> onWorkspace(change(ui.workspace)) }
    }
    DisposableEffect(Unit) { onDispose { SetlistCommands.edit = null } }
    EndOfSongHost(ui, onWorkspace)
    SectionTracker(tp, activeSong, band?.vsLibrary?.firstOrNull { it.id == activeSong?.vsTrackId }?.takeIf { ui.stageVsOverride == null })
    if (band == null) return
    if (StageSheets.ready) ShowReadySheet(band, ui.recordingsList) { StageSheets.ready = false }
    val song = StageSheets.songId?.let { id -> band.songs.firstOrNull { it.id == id } } ?: return
    SongSettingsSheet(song, band, bandUi.countInEnabled, { StageSheets.songId = null }) { change ->
        val next = SongSettings.update(ui.workspace, band.id, song.id, change)
        onWorkspace(next)
        val after = next.bands.firstOrNull { it.id == band.id }?.songs?.firstOrNull { it.id == song.id }
        if (after != null && activeSong?.id == song.id && ui.stageVsOverride == null) pushToEngine(song, after, band, bandUi, tp)
    }
}

/** A música aberta no Palco passa a valer na hora (só o que mudou; com mapa confiável o BPM fica o do VS). */
private fun pushToEngine(before: SetlistSong, after: SetlistSong, band: BandProfile, bandUi: StageBandUi, tp: StageTransportUi) {
    if (before.manualBpm != after.manualBpm && SongSettings.canEditBpm(after, band)) {
        val bpm = SongSettings.effectiveBpm(after, band)
        val decision = ManualTempoRule.decide(bpm, tp.autoSyncBpmEnabled)
        tp.autoSyncBpmEnabled = decision.autoSync
        bandUi.bpm = decision.bpm
        if (NativeAudioBridge.isLoaded) {
            NativeAudioBridge.setAutoSyncBpmEnabled(decision.autoSync)
            NativeAudioBridge.setManualBpm(decision.bpm)
        }
    }
    if (before.timeSignature != after.timeSignature) {
        val (n, d) = SetlistSong.parseTimeSignature(SongSettings.meter(after, band).effective) ?: return
        bandUi.timeSigNum = n
        bandUi.timeSigDen = d
        if (NativeAudioBridge.isLoaded) NativeAudioBridge.setTimeSignature(n, d)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongSettingsSheet(
    song: SetlistSong, band: BandProfile, bandCountIn: Boolean, onDismiss: () -> Unit, onChange: ((SetlistSong) -> SetlistSong) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardDark) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp)
                .navigationBarsPadding().stageEnter(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(song.title.ifBlank { "Sem título" }, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            IdentityCard(song, band)
            Text("Os ajustes valem só para esta música. ↺ volta ao original.", color = TextSecondary, fontSize = 11.sp)
            BpmBlock(song, band, onChange)
            MeterBlock(song, band, onChange)
            CountInBlock(song, bandCountIn, onChange)
            PauseFadeSongBlock(song, onChange)
            ColorBlock(song, onChange)
            OrderBlock(song, band)
        }
    }
}

/** v7.8e: de qual música, de qual VS e de qual faixa são os ajustes abaixo. Só leitura. */
@Composable
private fun IdentityCard(song: SetlistSong, band: BandProfile) {
    MixerInset {
        IdentityLine("Setlist", StageVsIdentity.setlistLine(song, band))
        IdentityLine("VS manual", StageVsIdentity.vsLine(song, band))
        IdentityLine("Spotify", StageVsIdentity.spotifyLine(song))
        Text("Nada daqui muda a sua conta ou playlist do Spotify.", color = TextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun IdentityLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text("$label:", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.width(80.dp))
        Text(value, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** Título, Efetivo × Original e o ↺ (só aparece quando há ajuste próprio). */
@Composable
private fun SettingBlock(title: String, s: SongSetting, onRestore: () -> Unit, content: @Composable () -> Unit) {
    MixerInset {
        SettingHeader(title, s, onRestore)
        s.note?.let { Text(it, color = AccentAmber, fontSize = 11.sp) }
        content()
    }
}

@Composable
private fun SettingTexts(title: String, s: SongSetting, modifier: Modifier) {
    Column(modifier) {
        Text(title, color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text("Efetivo: ${s.effective} (${s.source})", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = TabularNums)
        Text("Original: ${s.original}", color = TextSecondary, fontSize = 11.sp, maxLines = 1, style = TabularNums)
    }
}

@Composable
private fun SettingHeader(title: String, s: SongSetting, onRestore: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SettingTexts(title, s, Modifier.weight(1f))
        if (s.overridden) TactileButton("↺", onClick = onRestore, accent = AccentAmber, height = 44.dp, fontSize = 18,
            modifier = Modifier.semantics { contentDescription = "Restaurar $title original" })
    }
}

@Composable
private fun BpmBlock(song: SetlistSong, band: BandProfile, onChange: ((SetlistSong) -> SetlistSong) -> Unit) {
    val taps = remember(song.id) { TapHolder() }
    SettingBlock("BPM", SongSettings.bpm(song, band), { taps.taps = emptyList(); onChange { it.copy(bpm = null) } }) {
        if (!SongSettings.canEditBpm(song, band)) {
            Text("O VS vinculado tem mapa confiável. Para mudar o andamento, use Palco → Mapa.", color = TextSecondary, fontSize = 11.sp)
            return@SettingBlock
        }
        val step: (String) -> Unit = { l ->
            taps.taps = emptyList()
            onChange { it.copy(bpm = bpmAfterStep(l, SongSettings.effectiveBpm(it, band))) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TactileButton("−1", onClick = { step("-1") }, height = 48.dp, modifier = Modifier.weight(1f))
            TactileButton("TAP", onClick = {
                val t = TapTempo.tap(taps.taps, System.currentTimeMillis())
                taps.taps = t.taps
                t.bpm?.let { b -> onChange { it.copy(bpm = b) } }
            }, accent = AccentAmber, height = 48.dp, modifier = Modifier.weight(1.4f))
            TactileButton("+1", onClick = { step("+1") }, height = 48.dp, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeterBlock(song: SetlistSong, band: BandProfile, onChange: ((SetlistSong) -> SetlistSong) -> Unit) {
    val s = SongSettings.meter(song, band)
    SettingBlock("Compasso", s, { onChange { it.copy(timeSignature = "") } }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (m in SongSettings.METERS) TactileButton(m, onClick = { onChange { it.copy(timeSignature = m) } },
                active = s.effective == m, height = 44.dp)
        }
    }
}

@Composable
private fun CountInBlock(song: SetlistSong, bandCountIn: Boolean, onChange: ((SetlistSong) -> SetlistSong) -> Unit) {
    SettingBlock("Count-in", SongSettings.countIn(song, bandCountIn), { onChange { it.copy(countIn = null) } }) {
        val active = SongSettings.countInActive(song, bandCountIn)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TactileButton("Com contagem", onClick = { onChange { it.copy(countIn = true) } }, active = active, accent = AccentGreen,
                height = 44.dp, fontSize = 12, modifier = Modifier.weight(1f))
            TactileButton("Sem contagem", onClick = { onChange { it.copy(countIn = false) } }, active = !active, accent = AccentGreen,
                height = 44.dp, fontSize = 12, modifier = Modifier.weight(1f))
        }
    }
}

/** 8 opções em 4×2: colunas de largura igual, nenhuma bolinha sobra numa linha só dela. */
@Composable
private fun ColorBlock(song: SetlistSong, onChange: ((SetlistSong) -> SetlistSong) -> Unit) {
    MixerInset {
        Text("Cor no Setlist", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        for (row in StageTrackColors.rows()) Row(Modifier.fillMaxWidth()) {
            for (c in row) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                ColorDot(c?.label ?: "Sem cor", c?.color, song.colorTag == c?.id.orEmpty()) { onChange { it.copy(colorTag = c?.id.orEmpty()) } }
            }
        }
    }
}

/** Posição no Setlist: uma casa por toque, com Desfazer no topo da lista. */
@Composable
private fun OrderBlock(song: SetlistSong, band: BandProfile) {
    val at = band.songs.indexOfFirst { it.id == song.id }
    if (at < 0 || band.songs.size < 2) return
    val move: (Int) -> Unit = { d ->
        if (at + d in band.songs.indices && !ShowMode.blocks("mudar a ordem do Setlist")) {
            SetlistUndo.moved(band)
            SetlistCommands.edit?.invoke { ws -> ws.copy(bands = ws.bands.map { if (it.id == band.id) it.copy(songs = SetlistPlan.move(it.songs, song.id, d)) else it }) }
        }
    }
    MixerInset {
        Text("Posição no Setlist: ${at + 1} de ${band.songs.size}", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TactileButton("▲ Subir", onClick = { move(-1) }, height = 44.dp, fontSize = 12, modifier = Modifier.weight(1f))
            TactileButton("▼ Descer", onClick = { move(1) }, height = 44.dp, fontSize = 12, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ColorDot(label: String, color: Color?, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).stagePress(onClick = onClick).semantics { contentDescription = label; selected = on },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(if (on) 32.dp else 26.dp).clip(CircleShape).background(color ?: CardElevated)
            .border(if (on) 3.dp else 1.dp, if (on) TextPrimary else BorderSubtle, CircleShape))
    }
}
