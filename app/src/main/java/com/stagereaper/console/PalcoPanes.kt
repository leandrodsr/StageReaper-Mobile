package com.stagereaper.console

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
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
// 2. Loops & Cues (uma grade só: LOOP 1|2|4|8 · A+|B+|C+|D+ · seções · Loop A-B)
// =====================================================================================================================

// =====================================================================================================================
// 3. Mapa & Grade
// =====================================================================================================================

@Composable
internal fun PalcoMapPane(v: PalcoVsUi, va: PalcoVsActions, ringBpm: Float) {
    if (v.track == null) {
        PaneHint("O mapa (onda em 3 bandas, Cravar Tempo 1, Ajuste fino, Andamento Fixo × Mapa Variável) aparece com um VS da biblioteca.")
        return
    }
    StageVsMapPanel(
        review = v.review, vsPosSec = v.posSec, vsDurSec = v.durSec, onMapEdit = va.onMapEdit,
        onSaveDownbeat = va.onSaveDownbeat, onResetToAuto = va.onResetToAuto, ringBpm = ringBpm
    )
}

// =====================================================================================================================
// 4. VS & Spotify
// =====================================================================================================================

@Composable
internal fun PalcoVsPane(v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi, wide: Boolean) {
    var options by remember { mutableStateOf(false) }
    MixerPanel {
        VsPaneHeader(v, va, options, wide) { options = !options }
        StageSubmenuReveal(visible = options, topSpacing = 0.dp) { VsOptions(v, va) }
        VsLibraryList(v, va, s.song, wide)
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

/** Título da biblioteca com a contagem sempre visível (em pé e deitado). */
internal fun vsLibraryTitle(linkedRecording: Boolean, count: Int): String =
    if (linkedRecording) "GRAVAÇÃO VINCULADA NO PALCO" else "BIBLIOTECA DE VS ($count)"

internal const val VS_LINK_HINT = "Vincular: Setlist → Editar → Vincular VS"

/** Deitado: título (N) · ⓘ · + Importar · L+R • 1.0x ▾ numa linha; em pé, os 2 botões descem para a linha de baixo. */
@Composable
private fun VsPaneHeader(v: PalcoVsUi, va: PalcoVsActions, options: Boolean, wide: Boolean, onOptions: () -> Unit) {
    var help by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(vsLibraryTitle(v.track == null && v.hasAudio, v.library.size), color = AccentCyan, fontSize = 13.sp,
            fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
        if (v.library.isNotEmpty()) HelpDot(help) { help = !help }
        Spacer(Modifier.weight(1f))
        if (wide) VsHeaderButtons(v, va, options, onOptions)
    }
    if (!wide) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { VsHeaderButtons(v, va, options, onOptions) }
    if (help || v.library.isEmpty()) Text(VS_LINK_HINT, color = TextSecondary, fontSize = 11.sp)
}

@Composable
private fun HelpDot(open: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(32.dp).clip(CircleShape).background(if (open) AccentCyan.copy(alpha = 0.2f) else Color.Transparent)
            .stagePress(onClick = onClick)
    ) { Text("ⓘ", color = TextSecondary, fontSize = 16.sp) }
}

@Composable
private fun VsHeaderButtons(v: PalcoVsUi, va: PalcoVsActions, options: Boolean, onOptions: () -> Unit) {
    TactileButton("+ Importar", onClick = va.onImport, accent = AccentCyan, fontSize = 13, height = 40.dp)
    TactileButton(vsOptionsLabel(v.routing, v.rate) + " ▾", onClick = onOptions, active = options, accent = AccentCyan,
        fontSize = 13, height = 40.dp)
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
private fun VsLibraryList(v: PalcoVsUi, va: PalcoVsActions, song: SetlistSong?, wide: Boolean) {
    val sorted = remember(v.library, song?.id, song?.title, song?.vsTrackId) { sortedVsLibrary(v.library, song) }
    var renaming by remember { mutableStateOf<String?>(null) }
    if (sorted.isEmpty()) {
        Text("Nenhum áudio importado ainda. Toque em + Importar.", color = TextSecondary, fontSize = 12.sp)
        return
    }
    sorted.forEach { track ->
        VsLibraryRow(track, track.id == v.track?.id, suggestionPct(track, song), renaming == track.id, if (wide) 1 else 2, va,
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
    track: VsTrackItem, current: Boolean, suggestion: Int, renaming: Boolean, lines: Int, va: PalcoVsActions,
    onRenameToggle: () -> Unit, onRenamed: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(stageShape(10.dp)).background(if (current) AccentGreen.copy(alpha = 0.14f) else BgDark)
            .border(1.dp, if (current) AccentGreen else BorderSubtle, stageShape(10.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VsTrackTitle(track, current, suggestion, lines, Modifier.weight(1f).clickable { va.onSelect(track) })
            VsRowMenu(track, onRenameToggle) { va.onDelete(track) }
        }
        if (renaming) VsRenameRow(track) { name -> va.onRename(track.id, name); onRenamed() }
    }
}

@Composable
private fun VsTrackTitle(track: VsTrackItem, current: Boolean, suggestion: Int, lines: Int, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(track.title, color = if (current) AccentGreen else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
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
        // V7.5 (DEX): campo padrão do app (o OutlinedTextField com cores próprias passava de 120 registradores)
        StageTextField(value = draft, onValueChange = { draft = it }, label = "Novo nome do VS", placeholder = track.title,
            modifier = Modifier.weight(1f))
        TactileButton("OK", onClick = { onSave(draft) }, active = true, accent = AccentCyan, modifier = Modifier.width(56.dp), height = 48.dp)
    }
}

/** Um único ⋮ por VS (Material 3): Renomear e Remover… (com confirmação). O título ganha a largura toda. */
@Composable
private fun VsRowMenu(track: VsTrackItem, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Box {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).stagePress { open = true }) {
            Text("⋮", color = TextSecondary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(CardDark)) {
            DropdownMenuItem(text = { Text("Renomear", color = TextPrimary) }, onClick = { open = false; onRename() })
            DropdownMenuItem(text = { Text("Remover…", color = AccentRed) }, onClick = { open = false; confirm = true })
        }
    }
    if (confirm) VsDeleteDialog(track.title, { confirm = false }) { confirm = false; onDelete() }
}

@Composable
private fun VsDeleteDialog(title: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CardDark,
        title = { Text("Remover VS?", color = TextPrimary) },
        text = { Text("\"$title\" sai da biblioteca.", color = TextSecondary) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Remover", color = AccentRed) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = AccentCyan) } }
    )
}
