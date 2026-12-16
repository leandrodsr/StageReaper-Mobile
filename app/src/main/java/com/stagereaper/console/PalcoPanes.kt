package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

// =====================================================================================================================
// 1. Letra & Deixas
// =====================================================================================================================

/** Letra com Karaokê (verso atual destacado; toque no verso salta o VS e o Click) ou texto livre proporcional. */
@Composable
internal fun PalcoLyricsPane(v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi) {
    val song = s.song
    var karaoke by rememberSaveable { mutableStateOf(true) }
    val eligible = song != null && song.syncedLines.isNotEmpty() && v.hasAudio
    MixerPanel {
        LyricsHeader(song?.title, eligible, karaoke) { karaoke = !karaoke }
        if (song == null) {
            TactileButton("Abrir Setlist para escolher ou criar música", onClick = s.onGoToSetlist, accent = AccentCyan,
                modifier = Modifier.fillMaxWidth(), height = 48.dp)
        } else {
            LyricSections(song)
            if (eligible && karaoke) KaraokeLines(song, v.posSec, va.onSeek) else PlainLyrics(song, v, va, s)
        }
    }
}

@Composable
private fun LyricsHeader(title: String?, eligible: Boolean, karaoke: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("LETRA & DEIXAS", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(title ?: "Nenhuma música selecionada", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (eligible) {
            TactileButton(if (karaoke) "Karaokê: ON" else "Karaokê: OFF", onClick = onToggle, active = karaoke, accent = AccentGreen, fontSize = 12)
        }
    }
}

@Composable
private fun LyricSections(song: SetlistSong) {
    val sections = remember(song.lyricsAndChords) { StageParsers.extractSections(song.lyricsAndChords) }
    if (sections.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        sections.forEach { sec -> BadgePill(text = sec.label, color = AccentCyan) }
    }
}

@Composable
private fun KaraokeLines(song: SetlistSong, posSec: Float, onSeek: (Float) -> Unit) {
    val activeIdx = song.syncedLines.indexOfLast { it.timeSec <= posSec }
    MixerInset {
        Text("Toque em qualquer verso para saltar o VS e o Click:", color = TextSecondary, fontSize = 10.sp)
        song.syncedLines.forEachIndexed { idx, line ->
            KaraokeLine(line.text, line.timeSec, idx == activeIdx) { onSeek(line.timeSec) }
        }
    }
}

@Composable
private fun KaraokeLine(text: String, timeSec: Float, current: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(stageShape(6.dp))
            .background(if (current) AccentGreen.copy(alpha = 0.16f) else BgDark)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(text, color = if (current) AccentGreen else TextPrimary.copy(alpha = 0.85f),
            fontWeight = if (current) FontWeight.ExtraBold else FontWeight.Normal, fontSize = if (current) 17.sp else 14.sp,
            modifier = Modifier.weight(1f))
        Text(StageStudioExtensions.formatDuration(timeSec), color = if (current) AccentGreen else TextSecondary.copy(alpha = 0.6f),
            fontSize = 10.sp, style = TabularNums, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun PlainLyrics(song: SetlistSong, v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi) {
    val lines = remember(song.lyricsAndChords) { song.lyricsAndChords.lines().filter { it.isNotBlank() } }
    if (lines.isEmpty()) {
        PaneHint("Sem letra cadastrada. Edite esta música no Setlist para buscar a letra online.")
        return
    }
    val canJump = v.hasAudio && v.durSec > 1f
    MixerInset {
        Text(
            when {
                canJump -> "Toque em qualquer linha para saltar proporcionalmente no áudio:"
                song.syncedLines.isNotEmpty() -> "Vincule um VS ou gravação para ativar o Karaokê sincronizado."
                else -> "Letra livre."
            },
            color = TextSecondary, fontSize = 10.sp
        )
        lines.forEachIndexed { idx, text ->
            PlainLine(text) {
                if (canJump) va.onSeek(idx.toFloat() / maxOf(1, lines.size - 1) * v.durSec) else s.onNotifyNoVs()
            }
        }
    }
}

@Composable
private fun PlainLine(text: String, onClick: () -> Unit) {
    Text(text, color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp,
        modifier = Modifier.fillMaxWidth().clip(stageShape(4.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp))
}

// =====================================================================================================================
// 2. Loops & Cues (uma grade só: LOOP 1|2|4|8 · A+|B+|C+|D+ · seções · Loop A-B)
// =====================================================================================================================

@Composable
internal fun PalcoLoopsPane(v: PalcoVsUi, va: PalcoVsActions) {
    val review = v.review
    val grid = remember(review?.effective?.rawJson) { review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    MixerPanel {
        MixerHeader("LOOPS & CUES", if (v.loopEnabled) "Loop A-B ligado" else null, AccentAmber)
        if (review == null || grid == null || grid.barHeads.isEmpty()) {
            Text("Escolha um VS com mapa (aba VS & Spotify) para loops por compasso e Hot Cues.", color = TextSecondary, fontSize = 12.sp)
        } else {
            QuantLoopRow(grid, v.posSec.toDouble())
            HotCueRow(grid, review.filePath, v.posSec.toDouble(), va.onSeek)
        }
        LoopAbRow(v, va)
    }
}

@Composable
private fun LoopAbRow(v: PalcoVsUi, va: PalcoVsActions) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TactileButton(
            if (v.loopEnabled) "Loop A-B: ON" else "Loop A-B",
            onClick = { if (v.hasAudio) va.onToggleLoop() }, active = v.loopEnabled, accent = AccentAmber, enabled = v.hasAudio,
            height = 44.dp
        )
        Text(
            if (v.loopEnabled) "${StageStudioExtensions.formatDuration(v.loopStartSec)} → ${StageStudioExtensions.formatDuration(v.loopEndSec)}"
            else "Marca do ponto atual até o fim do trecho",
            color = TextSecondary, fontSize = 11.sp, style = TabularNums, modifier = Modifier.weight(1f)
        )
    }
}

// =====================================================================================================================
// 3. Mapa & Grade
// =====================================================================================================================

@Composable
internal fun PalcoMapPane(v: PalcoVsUi, va: PalcoVsActions) {
    if (v.track == null) {
        PaneHint("O mapa (onda em 3 bandas, Cravar Tempo 1, Ajuste fino, Andamento Fixo × Mapa Variável) aparece com um VS da biblioteca.")
        return
    }
    StageVsMapPanel(
        review = v.review, vsPosSec = v.posSec, vsDurSec = v.durSec, onMapEdit = va.onMapEdit,
        onSaveDownbeat = va.onSaveDownbeat, onResetToAuto = va.onResetToAuto
    )
}

// =====================================================================================================================
// 4. VS & Spotify
// =====================================================================================================================

@Composable
internal fun PalcoVsPane(v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi) {
    var options by remember { mutableStateOf(false) }
    MixerPanel {
        VsPaneHeader(v, va, options) { options = !options }
        StageSubmenuReveal(visible = options, topSpacing = 0.dp) { VsOptions(v, va) }
        VsLibraryList(v, va, s.song)
    }
    SpotifyReferenceCard(
        spotifyUrl = spotifyUrlOf(s), sourceLabel = spotifySourceOf(s), playerExpanded = s.spotifyExpanded,
        onTogglePlayerExpanded = s.onToggleSpotify, onSaveSpotifyUrl = s.onSaveSpotify
    )
}

internal fun spotifyUrlOf(s: PalcoSongUi): String =
    s.song?.spotifyUrl?.takeIf { it.isNotBlank() } ?: s.band?.spotifyPlaylistUrl?.takeIf { it.isNotBlank() } ?: ""

internal fun spotifySourceOf(s: PalcoSongUi): String = when {
    !s.song?.spotifyUrl.isNullOrBlank() -> "Música: ${s.song?.title}"
    !s.band?.spotifyPlaylistUrl.isNullOrBlank() -> "Playlist da Banda: ${s.band?.name}"
    else -> "Cole um link de música ou playlist do Spotify"
}

/** Rótulo do botão de saída/velocidade do VS: "L+R • 1.0x". */
internal fun vsOptionsLabel(routing: Int, rate: Float): String =
    "${routeShortLabel(routing)} • " + String.format(Locale.US, "%.2fx", rate).replace(".00x", ".0x")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VsPaneHeader(v: PalcoVsUi, va: PalcoVsActions, options: Boolean, onOptions: () -> Unit) {
    MixerHeader(if (v.track == null && v.hasAudio) "GRAVAÇÃO VINCULADA NO PALCO" else "BIBLIOTECA DE VS (${v.library.size})",
        "Vincular: Setlist → Editar → Vincular VS")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton("+ Importar", onClick = va.onImport, accent = AccentCyan, fontSize = 13, height = 44.dp)
        TactileButton(vsOptionsLabel(v.routing, v.rate) + " ▾", onClick = onOptions, active = options, accent = AccentCyan,
            fontSize = 13, height = 44.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VsOptions(v: PalcoVsUi, va: PalcoVsActions) {
    MixerInset {
        RoutingSelectorRow(label = "Saída VS:", selectedMode = v.routing, onSelectMode = va.onRouting)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Velocidade:", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterVertically))
            for (r in VS_RATES) {
                TactileButton(String.format(Locale.US, "%.2fx", r).replace(".00x", ".0x"), onClick = { va.onRate(r) },
                    active = abs(v.rate - r) < 0.01f, accent = AccentCyan, fontSize = 12)
            }
        }
    }
}

private val VS_RATES = floatArrayOf(0.85f, 0.90f, 0.95f, 1.0f)

@Composable
private fun VsLibraryList(v: PalcoVsUi, va: PalcoVsActions, song: SetlistSong?) {
    val sorted = remember(v.library, song?.id, song?.title, song?.vsTrackId) { sortedVsLibrary(v.library, song) }
    var renaming by remember { mutableStateOf<String?>(null) }
    if (sorted.isEmpty()) {
        Text("Nenhum áudio importado ainda. Toque em + Importar.", color = TextSecondary, fontSize = 12.sp)
        return
    }
    sorted.forEach { track ->
        VsLibraryRow(track, track.id == v.track?.id, suggestionPct(track, song), renaming == track.id, va,
            onRenameToggle = { renaming = if (renaming == track.id) null else track.id }, onRenamed = { renaming = null })
    }
}

/** Biblioteca com o VS vinculado no topo e títulos parecidos com a música (≥ 80%) logo depois. */
internal fun sortedVsLibrary(library: List<VsTrackItem>, song: SetlistSong?): List<VsTrackItem> {
    if (song == null) return library
    return library.sortedWith(
        compareByDescending<VsTrackItem> { it.id == song.vsTrackId }
            .thenByDescending { val sim = computeTitleSimilarity(it.title, song.title); if (sim >= 0.80f) sim else -1f }
    )
}

/** Sugestão (%) quando o título parece o da música e o VS não é o vinculado; 0 = sem selo. */
internal fun suggestionPct(track: VsTrackItem, song: SetlistSong?): Int {
    if (song == null || track.id == song.vsTrackId) return 0
    val sim = computeTitleSimilarity(track.title, song.title)
    return if (sim >= 0.80f) (sim * 100).toInt() else 0
}

@Composable
private fun VsLibraryRow(
    track: VsTrackItem, current: Boolean, suggestion: Int, renaming: Boolean, va: PalcoVsActions,
    onRenameToggle: () -> Unit, onRenamed: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(stageShape(10.dp)).background(if (current) AccentGreen.copy(alpha = 0.14f) else BgDark)
            .border(1.dp, if (current) AccentGreen else BorderSubtle, stageShape(10.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VsTrackTitle(track, current, suggestion, Modifier.weight(1f).clickable { va.onSelect(track) })
            TactileButton("Nome", onClick = onRenameToggle, active = renaming, accent = AccentCyan, fontSize = 12)
            TactileButton("✕", onClick = { va.onDelete(track) }, accent = AccentRed, fontSize = 13, minWidth = 44.dp)
        }
        if (renaming) VsRenameRow(track) { name -> va.onRename(track.id, name); onRenamed() }
    }
}

@Composable
private fun VsTrackTitle(track: VsTrackItem, current: Boolean, suggestion: Int, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(track.title, color = if (current) AccentGreen else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (suggestion > 0) BadgePill(text = "Sugestão $suggestion%", color = AccentCyan)
        }
        Text("${StageStudioExtensions.formatDuration(track.durationSec)} • ${track.formatInfo}", color = TextSecondary, fontSize = 10.sp,
            style = TabularNums)
    }
}

@Composable
private fun VsRenameRow(track: VsTrackItem, onSave: (String) -> Unit) {
    var draft by remember(track.id) { mutableStateOf(track.title) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = draft, onValueChange = { draft = it }, singleLine = true,
            label = { Text("Novo nome do VS", fontSize = 11.sp) },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentCyan, unfocusedBorderColor = BorderSubtle,
                focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
            modifier = Modifier.weight(1f)
        )
        TactileButton("OK", onClick = { onSave(draft) }, active = true, accent = AccentCyan, modifier = Modifier.width(56.dp), height = 48.dp)
    }
}
