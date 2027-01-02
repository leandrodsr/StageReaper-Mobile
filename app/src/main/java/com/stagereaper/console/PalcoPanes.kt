package com.stagereaper.console

import androidx.compose.foundation.layout.height
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// =====================================================================================================================
// 2. Loops & Cues (uma grade só: LOOP 1|2|4|8 · A+|B+|C+|D+ · seções · Loop A-B)
// =====================================================================================================================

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
// 4. VS (V7.7: só as faixas do show; a referência do Spotify fica no Setlist)
// =====================================================================================================================

@Composable
internal fun PalcoVsPane(v: PalcoVsUi, va: PalcoVsActions, s: PalcoSongUi, wide: Boolean, modifier: Modifier, onOpenCockpit: () -> Unit = {}) {
    // V7.5 (auditoria): LazyColumn — só as faixas visíveis compõem (antes todas, com o parse do mapa de cada uma)
    val sorted = remember(v.library, s.song?.id, s.song?.title, s.song?.vsTrackId) { sortedVsLibrary(v.library, s.song) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var confirmSwap by remember { mutableStateOf<VsTrackItem?>(null) }
    // V7.7.2: tocar no corpo do card escolhe o VS e abre o Cockpit; com OUTRO VS tocando, pede confirmação antes
    val pick: (VsTrackItem) -> Unit = { t ->
        when (VsPick.decide(v.playing, v.track?.id, t.id)) {
            VsPick.Action.OPEN -> onOpenCockpit()
            VsPick.Action.SWAP -> { va.onSelect(t); onOpenCockpit() }
            VsPick.Action.CONFIRM -> confirmSwap = t
        }
    }
    confirmSwap?.let { t -> VsSwapDialog(t.title, { confirmSwap = null }) { confirmSwap = null; va.onSelect(t); onOpenCockpit() } }
    val list = rememberLazyListState()
    LazyColumn(
        modifier.fillMaxSize().scrollHint(list, 14.dp), state = list,
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = VsPaneSpec.padDp(wide).dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(VsPaneSpec.gapDp(wide).dp)
    ) {
        item(key = "vs-header") {
            // v7.8c-ui: o título não precisa de caixa própria (os 28 dp de margem dela valem meia música)
            Column {
                VsPaneHeader(v, va, wide)
                if (sorted.isEmpty()) Text("Nenhum áudio importado ainda. Toque em + Importar.", color = TextSecondary, fontSize = 12.sp)
            }
        }
        items(sorted, key = { it.id }) { track ->
            VsLibraryRow(track, track.id == v.track?.id, suggestionPct(track, s.song), renaming == track.id, if (wide) 1 else 2, va,
                linkedSongs = VsLibraryActions.linkedSongs(s.band, track.id), onPick = pick,
                onRenameToggle = { renaming = if (renaming == track.id) null else track.id }, onRenamed = { renaming = null })
        }
    }
}

/** Rótulo do botão de saída/velocidade do VS: "L+R • 1.0x". */
internal fun vsOptionsLabel(routing: Int, rate: Float): String =
    "${routeShortLabel(routing)} • " + String.format(Locale.US, "%.2fx", rate).replace(".00x", ".0x")

/** v7.8c-ui — medidas da sub-aba VS: deitado, 2 músicas inteiras entre o título e o mini player (testado na JVM). */
internal object VsPaneSpec {
    fun padDp(wide: Boolean): Int = if (wide) 4 else 8
    fun gapDp(wide: Boolean): Int = if (wide) 5 else 8
    fun headerDp(wide: Boolean): Int = if (wide) 34 else 40
    fun cardPadDp(wide: Boolean): Int = if (wide) 3 else 8
    /** Título 14 sp + 2 linhas de 10 sp, ou os botões de 44 dp: o maior. */
    fun cardDp(wide: Boolean): Int = 2 * cardPadDp(wide) + 46

    fun wholeCards(heightDp: Float): Int = ((heightDp - padDp(true) - headerDp(true)) / (gapDp(true) + cardDp(true))).toInt()
}

/** Título da biblioteca com a contagem sempre visível (em pé e deitado). */
internal fun vsLibraryTitle(linkedRecording: Boolean, count: Int): String =
    if (linkedRecording) "GRAVAÇÃO VINCULADA NO PALCO" else "BIBLIOTECA DE VS ($count)"

internal const val VS_LINK_HINT = "Vincular: Setlist → Editar → Vincular VS"

/** Uma linha: BIBLIOTECA DE VS (N) · ⓘ · + Importar (Saída VS e Velocidade agora ficam em Ajustes no Cockpit). */
@Composable
private fun VsPaneHeader(v: PalcoVsUi, va: PalcoVsActions, wide: Boolean) {
    var help by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(vsLibraryTitle(v.track == null && v.hasAudio, v.library.size), color = AccentCyan, fontSize = 13.sp,
            fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
        if (v.library.isNotEmpty()) HelpDot(help) { help = !help }
        Spacer(Modifier.weight(1f))
        TactileButton("+ Importar", onClick = va.onImport, accent = AccentCyan, fontSize = 13, height = VsPaneSpec.headerDp(wide).dp)
    }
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
    linkedSongs: List<String>, onPick: (VsTrackItem) -> Unit, onRenameToggle: () -> Unit, onRenamed: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(stageShape(10.dp)).background(if (current) AccentGreen.copy(alpha = 0.14f) else BgDark)
            .border(1.dp, if (current) AccentGreen else BorderSubtle, stageShape(10.dp))
            .padding(horizontal = 8.dp, vertical = VsPaneSpec.cardPadDp(lines == 1).dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VsTrackTitle(track, current, suggestion, lines, Modifier.weight(1f).clickable { onPick(track) })
            VsEditButton(track, renaming, onRenameToggle)
        }
        if (renaming) {
            VsRenameRow(track) { name -> va.onRename(track.id, name); onRenamed() }
            VsRemoveRow(track, linkedSongs) { va.onDelete(track); onRenamed() }
        }
    }
}

@Composable
private fun VsTrackTitle(track: VsTrackItem, current: Boolean, suggestion: Int, lines: Int, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(track.title, color = if (current) AccentGreen else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp,
                maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (suggestion > 0) BadgePill(text = "Sugestão $suggestion%", color = AccentCyan)
        }
        Text("${StageStudioExtensions.formatDuration(track.durationSec)} • ${track.formatInfo}", color = TextSecondary, fontSize = 10.sp,
            lineHeight = 13.sp, maxLines = 1, style = TabularNums)
        val mapLine = rememberVsMapLine(track)
        Text(mapLine, color = if (mapLine == VS_NO_MAP) TextSecondary else AccentCyan, fontSize = 10.sp, lineHeight = 13.sp, style = TabularNums, maxLines = 1)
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

/** v7.8c-ui — só o lápis na linha: a lixeira ao lado do dedo, no palco, virou uma ação dentro da edição. */
@Composable
private fun VsEditButton(track: VsTrackItem, open: Boolean, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape)
        .background(if (open) AccentCyan.copy(alpha = 0.18f) else Color.Transparent).stagePress(onClick = onClick)) {
        Icon(Icons.Outlined.Edit, contentDescription = if (open) "Fechar a edição de ${track.title}" else "Editar ${track.title}",
            tint = if (open) AccentCyan else CockpitTone.Icon, modifier = Modifier.size(20.dp))
    }
}

/** Dentro da edição: remover da biblioteca, SEMPRE com confirmação (e recusado no Modo show). */
@Composable
private fun VsRemoveRow(track: VsTrackItem, linkedSongs: List<String>, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(44.dp).clip(stageShape(10.dp)).stagePress { if (!ShowMode.blocks("excluir um VS")) confirm = true }
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = VsLibraryActions.TRASH, modifier = Modifier.size(18.dp))
        Text(VsLibraryActions.REMOVE, color = VsLibraryActions.TRASH, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
    if (confirm) VsDeleteDialog(track.title, linkedSongs, { confirm = false }) { confirm = false; onDelete() }
}

/** V7.7.2 — tocar num VS da biblioteca: abre o Cockpit; trocar a faixa que está TOCANDO pede confirmação (esbarrão no show). */
internal object VsPick {
    enum class Action { OPEN, SWAP, CONFIRM }

    fun decide(playing: Boolean, currentId: String?, targetId: String): Action = when {
        currentId == targetId -> Action.OPEN
        playing && currentId != null -> Action.CONFIRM
        else -> Action.SWAP
    }
}

@Composable
private fun VsSwapDialog(title: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CardDark,
        title = { Text("Trocar o VS que está tocando?", color = TextPrimary) },
        text = { Text("O VS atual para e \"$title\" entra no Cockpit.", color = TextSecondary) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Trocar", color = AccentAmber) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = AccentCyan) } }
    )
}

/** V7.7.1: textos e regras da exclusão de VS (testados na JVM). */
internal object VsLibraryActions {
    const val REMOVE = "Remover da biblioteca"
    val TRASH = androidx.compose.ui.graphics.Color(0xFFE57373)

    /** Títulos das músicas do setlist ligadas (vínculo manual) a este VS. */
    fun linkedSongs(band: BandProfile?, trackId: String): List<String> =
        band?.songs.orEmpty().filter { it.vsTrackId == trackId }.map { it.title.ifBlank { "(sem nome)" } }

    fun deleteMessage(title: String, linked: List<String>): String =
        "\"$title\" sai da biblioteca." + when (linked.size) {
            0 -> ""
            1 -> " Atenção: está vinculado a \"${linked[0]}\" no setlist — a música fica sem VS."
            else -> " Atenção: está vinculado a ${linked.size} músicas do setlist (${linked.take(3).joinToString(", ")}" +
                (if (linked.size > 3) ", …" else "") + ") — elas ficam sem VS."
        }
}

@Composable
private fun VsDeleteDialog(title: String, linked: List<String>, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = CardDark,
        title = { Text("Remover VS?", color = TextPrimary) },
        text = { Text(VsLibraryActions.deleteMessage(title, linked), color = if (linked.isEmpty()) TextSecondary else AccentAmber) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Remover", color = AccentRed) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = AccentCyan) } }
    )
}

internal const val VS_NO_MAP = "Sem mapa"

/** "170 BPM • 155 c. • 4/4" ou "164.95 BPM • 177 c. • 4/4 + 12/8"; sem mapa salvo, "Sem mapa". */
internal fun vsMapLine(bpm: Double?, bars: Int, meters: List<String>): String {
    if (bpm == null || bpm <= 0.0 || bars <= 0) return VS_NO_MAP
    val m = meters.distinct().ifEmpty { listOf("4/4") }.joinToString(" + ")
    return "${formatBpmDisplay(StageMapEditText.roundBpm2(bpm))} BPM • $bars c. • $m"
}

/** Só o JSON do mapa já guardado no VS (manual > salvo > automático): nunca decodifica nem analisa o áudio. */
internal fun vsMapLineOf(track: VsTrackItem): String {
    val raw = sequenceOf(track.manualBeatMapPayload, track.beatMapPayload, track.autoBeatMapPayload).firstOrNull { it.isNotBlank() }
        ?: return VS_NO_MAP
    val map = BeatMapPayload.parse(raw) ?: return VS_NO_MAP
    val grid = runCatching { BeatgridOps.grid(raw) }.getOrNull()
    val segs = MeterStrip.segments(grid)
    val bars = segs.lastOrNull()?.lastBar ?: 0
    return vsMapLine(StageMapEdits.pulseBpm(map), bars, segs.map { it.meter })
}

/** Cache leve da linha de mapa por ID do VS + hash do JSON salvo (troca de mapa gera nova chave). */
internal object VsMapLineCache {
    private const val MAX = 256
    private val map = LinkedHashMap<String, String>(64, 0.75f, true)

    fun key(track: VsTrackItem): String =
        track.id + ":" + (track.manualBeatMapPayload.hashCode() * 31 + track.beatMapPayload.hashCode()) * 31 +
            track.autoBeatMapPayload.hashCode()

    @Synchronized fun get(key: String): String? = map[key]

    /** V7.5 (S25 F9): memória do sistema crítica — o cache se refaz sob demanda. */
    @Synchronized fun clear() = map.clear()

    @Synchronized fun put(key: String, line: String) {
        map[key] = line
        if (map.size > MAX) map.remove(map.keys.first())
    }
}

/** Parse do mapa fora da thread principal; enquanto calcula, mostra "…" (nunca decodifica áudio). */
@Composable
private fun rememberVsMapLine(track: VsTrackItem): String {
    val key = VsMapLineCache.key(track)
    val state = produceState(initialValue = VsMapLineCache.get(key) ?: "…", key) {
        if (VsMapLineCache.get(key) == null) {
            value = withContext(Dispatchers.Default) { vsMapLineOf(track).also { VsMapLineCache.put(key, it) } }
        } else {
            value = VsMapLineCache.get(key) ?: value
        }
    }
    return state.value
}
