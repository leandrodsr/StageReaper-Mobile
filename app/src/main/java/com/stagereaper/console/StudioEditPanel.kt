package com.stagereaper.console

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Abas do painel de edição. */
internal enum class StudioEditTab(val label: String) { RHYTHM("Ritmo"), FRETS("Braço"), DRUMS("Bateria"), CHORD("Acorde"), LYRICS("Letra") }

/** Estado da batida selecionada, já lido da partitura (para desenhar o painel). */
internal class StudioBeatInfo(
    val barNumber: Int,
    val beatNumber: Int,
    val durationValue: Int,
    val dotted: Boolean,
    val triplet: Boolean,
    val isRest: Boolean,
    /** casa por corda (índice 0 = corda 1, a mais grave), -1 = vazia */
    val fretsByString: IntArray,
    val drumKeys: Set<Int>,
    val chord: String,
    val lyric: String,
    val barCheck: StudioEditor.BarCheck?
)

/** Ações do painel (cada uma vira uma edição na cópia da partitura). */
internal class StudioEditActions(
    val onPrev: () -> Unit,
    val onNext: () -> Unit,
    val onUndo: () -> Unit,
    val onRedo: () -> Unit,
    val onDone: () -> Unit,
    val onDuration: (Int) -> Unit,
    val onDot: () -> Unit,
    val onTriplet: () -> Unit,
    val onRest: () -> Unit,
    val onInsert: () -> Unit,
    val onDelete: () -> Unit,
    val onFret: (string: Int, fret: Int) -> Unit,
    val onDrum: (gm: Int) -> Unit,
    val onChord: (String?) -> Unit,
    val onLyric: (String) -> Unit,
    val onDistributeLyrics: (String) -> Unit,
    val onCopyBar: () -> Unit,
    val onCopyNote: () -> Unit,
    val onPaste: () -> Unit
)

@Composable
internal fun StudioEditPanel(
    info: StudioBeatInfo?,
    percussion: Boolean,
    stringCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    busy: Boolean,
    setlistLyrics: String,
    actions: StudioEditActions,
    modifier: Modifier = Modifier
) {
    var tab by remember(percussion) { mutableStateOf(StudioEditTab.RHYTHM) }
    Column(modifier.fillMaxWidth().background(CardDark).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Linha de status: navegação, posição, validação do compasso, desfazer/refazer, concluir
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconPill(Icons.Default.ChevronLeft, "Batida anterior", onClick = actions.onPrev)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    if (info != null) "Compasso ${info.barNumber} · batida ${info.beatNumber}" else "Toque numa nota da partitura",
                    color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                val check = info?.barCheck
                if (check != null) {
                    Text(check.label(), color = if (check.complete) LedGreen else LedAmber, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1)
                } else if (busy) {
                    Text("Aplicando…", color = TextSecondary, fontSize = 11.sp)
                }
            }
            IconPill(Icons.Default.ChevronRight, "Próxima batida", onClick = actions.onNext)
            Spacer(Modifier.width(4.dp))
            IconPill(Icons.AutoMirrored.Filled.Undo, "Desfazer", enabled = canUndo, onClick = actions.onUndo)
            IconPill(Icons.AutoMirrored.Filled.Redo, "Refazer", enabled = canRedo, onClick = actions.onRedo)
            Spacer(Modifier.width(4.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(stageShape(10.dp)).background(LedGreen).clickable(onClick = actions.onDone)
            ) { Icon(Icons.Default.Check, contentDescription = "Concluir edição", tint = Color.Black, modifier = Modifier.size(22.dp)) }
        }
        // Abas
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioEditTab.entries.forEach { t ->
                val available = when (t) {
                    StudioEditTab.FRETS -> !percussion && stringCount > 0
                    StudioEditTab.DRUMS -> percussion
                    else -> true
                }
                if (!available) return@forEach
                val sel = t == tab
                Text(
                    t.label, color = if (sel) Color.Black else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(stageShape(10.dp)).background(if (sel) AccentCyan else BgDark)
                        .clickable { tab = t }.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
        EditTabContent(tab, info, stringCount, setlistLyrics, actions)
    }
}

/** Miolo do painel: a aba aberta (ou a dica, sem batida escolhida). */
@Composable
private fun EditTabContent(
    tab: StudioEditTab, info: StudioBeatInfo?, stringCount: Int, setlistLyrics: String, actions: StudioEditActions
) {
    if (info == null) {
        Text("Modo edição: toque numa batida da partitura para selecioná-la (o VS não pula enquanto edita).",
            color = TextSecondary, fontSize = 12.sp)
        return
    }
    when (tab) {
        StudioEditTab.RHYTHM -> RhythmTab(info, actions)
        StudioEditTab.FRETS -> FretboardTab(info, stringCount, actions)
        StudioEditTab.DRUMS -> DrumTab(info, actions)
        StudioEditTab.CHORD -> ChordTab(info, actions)
        StudioEditTab.LYRICS -> LyricsTab(info, setlistLyrics, actions)
    }
}

@Composable
private fun IconPill(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(38.dp).clip(stageShape(10.dp)).background(BgDark).clickable(enabled = enabled, onClick = onClick)
    ) { Icon(icon, contentDescription = desc, tint = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.35f), modifier = Modifier.size(20.dp)) }
}

@Composable
private fun LitChip(label: String, lit: Boolean, litColor: Color = LedAmber, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label, color = if (lit) Color.Black else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
        modifier = modifier.clip(stageShape(10.dp)).background(if (lit) litColor else BgDark)
            .border(if (lit) 2.dp else 1.dp, if (lit) Color.White.copy(alpha = 0.8f) else BorderSubtle, stageShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp)
    )
}

@Composable
private fun RhythmTab(info: StudioBeatInfo, actions: StudioEditActions) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(1 to "1/1", 2 to "1/2", 4 to "1/4", 8 to "1/8", 16 to "1/16", 32 to "1/32").forEach { (v, label) ->
                LitChip(label, info.durationValue == v, LedGreen) { actions.onDuration(v) }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LitChip("Ponto", info.dotted) { actions.onDot() }
            LitChip("Tercina", info.triplet) { actions.onTriplet() }
            LitChip("Pausa", info.isRest, LedRed) { actions.onRest() }
            LitChip("+ Batida", false) { actions.onInsert() }
            LitChip("Apagar", false, LedRed) { actions.onDelete() }
        }
    }
}

@Composable
private fun FretboardTab(info: StudioBeatInfo, stringCount: Int, actions: StudioEditActions) {
    val scroll = rememberScrollState()
    Column(Modifier.horizontalScroll(scroll)) {
        // Corda mais aguda em cima, como na tablatura
        for (row in 0 until stringCount) {
            val string = stringCount - row   // alphaTab: 1 = mais grave
            val current = info.fretsByString.getOrElse(string - 1) { -1 }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$string", color = TextSecondary, fontSize = 10.sp, modifier = Modifier.width(14.dp))
                for (fret in 0..StudioEditor.MAX_FRET) {
                    val lit = current == fret
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(1.dp)
                            .size(width = 34.dp, height = 26.dp)
                            .clip(stageShape(6.dp))
                            .background(if (lit) LedAmber else if (fret in listOf(3, 5, 7, 9, 12, 15, 17, 19, 21, 24)) BgDark.copy(alpha = 0.6f) else BgDark)
                            .border(if (lit) 2.dp else 0.5.dp, if (lit) Color.White else BorderSubtle, stageShape(6.dp))
                            .clickable { actions.onFret(string, fret) }
                    ) {
                        Text("$fret", color = if (lit) Color.Black else TextSecondary, fontSize = 11.sp,
                            fontWeight = if (lit) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
    Text("Toque na casa para pôr a nota naquela corda; toque de novo para tirar.", color = TextSecondary, fontSize = 10.sp)
}

@Composable
private fun DrumTab(info: StudioBeatInfo, actions: StudioEditActions) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StudioEditor.DRUM_PIECES.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { piece ->
                    LitChip(piece.label, piece.gm in info.drumKeys, LedAmber, Modifier.weight(1f)) { actions.onDrum(piece.gm) }
                }
            }
        }
    }
}

private val QUICK_CHORDS = listOf(
    "C", "Cm", "D", "Dm", "E", "Em", "F", "Fm", "G", "Gm", "A", "Am", "B", "Bm",
    "C7", "D7", "E7", "G7", "A7", "B7", "F#m", "C#m", "Bb", "Eb", "Ab", "D5", "E5", "A5"
)

@Composable
private fun ChordTab(info: StudioBeatInfo, actions: StudioEditActions) {
    var custom by remember(info.barNumber, info.beatNumber) { mutableStateOf(info.chord) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            QUICK_CHORDS.forEach { c -> LitChip(c, info.chord == c, LedGreen) { actions.onChord(c) } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioTextField(custom, { custom = it }, "Outro acorde (ex.: Dsus4)", Modifier.weight(1f))
            LitChip("Aplicar", false) { actions.onChord(custom) }
            LitChip("Tirar", false, LedRed) { actions.onChord(null) }
        }
    }
}

@Composable
private fun LyricsTab(info: StudioBeatInfo, setlistLyrics: String, actions: StudioEditActions) {
    var syllable by remember(info.barNumber, info.beatNumber) { mutableStateOf(info.lyric) }
    var block by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioTextField(syllable, { syllable = it }, "Sílaba desta nota", Modifier.weight(1f))
            LitChip("Aplicar ▶", false, LedGreen) { actions.onLyric(syllable) }
        }
        StudioTextField(block, { block = it }, "Letra para distribuir (sílabas: can- tar)", Modifier.fillMaxWidth(), singleLine = false)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LitChip("Distribuir a partir daqui", false, LedGreen) { if (block.isNotBlank()) actions.onDistributeLyrics(block) }
            if (setlistLyrics.isNotBlank()) {
                LitChip("Usar letra do Setlist", false) {
                    block = setlistLyrics.lines().filterNot { StudioChordPro.isChordLine(it) }
                        .joinToString(" ") { it.trim() }.trim()
                }
            }
        }
    }
}

@Composable
internal fun StudioTextField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 3,
        placeholder = { Text(hint, color = TextSecondary, fontSize = 12.sp) },
        textStyle = TextStyle(fontSize = 13.sp, color = TextPrimary),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentCyan, unfocusedBorderColor = BorderSubtle, cursorColor = AccentCyan
        ),
        modifier = modifier.heightIn(min = 48.dp)
    )
}

/** Menu de ações do Estúdio (importar, buscar, exportar). */
@Composable
internal fun StudioActionsMenu(
    hasScore: Boolean,
    hasCifra: Boolean,
    onImport: () -> Unit,
    onWebSearch: () -> Unit,
    onTranscribe: () -> Unit,
    onExportGp: () -> Unit,
    onExportMidi: () -> Unit,
    onDeleteScore: () -> Unit,
    onDeleteCifra: () -> Unit,
    onDismiss: () -> Unit,
    /** v7.2.1: Mixer de stems (null = música sem VS). */
    onStems: (() -> Unit)? = null,
    /** v7.4: painel de calibração da transcrição (perfis Cru/Calibrado/Personalizado). */
    onCalibrate: (() -> Unit)? = null,
    /** v7.4: relatório salvo da última transcrição (Copiar/Compartilhar). */
    onReport: (() -> Unit)? = null,
    /** v7.5.1: requantiza a partitura na grade atual do VS (sem nova transcrição). */
    onRegrid: (() -> Unit)? = null,
    /** v7.3: o lápis saiu do cabeçalho — "Editar partitura" fica aqui (null = sem partitura/cifra na tela). */
    editing: Boolean = false,
    onEditScore: (() -> Unit)? = null,
    /** v7.8.5-1: volta à partitura que a IA entregou (null = sem transcrição guardada). */
    onRestoreOriginal: (() -> Unit)? = null,
    /** Deitado: recolhe a coluna da direita para ler (null = em pé, editando ou já recolhida). */
    onHidePanel: (() -> Unit)? = null
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Estúdio", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                StageRegistry.studioExpand?.let { expand ->
                    MenuItem("Barras completas (banda, IN/OUT, perfil)") { onDismiss(); expand() }
                }
                if (onHidePanel != null) MenuItem("Esconder os controles (ler em tela cheia)") { onDismiss(); onHidePanel() }
                MenuItem("Importar arquivo (.gp, .mid, MusicXML, cifra)") { onDismiss(); onImport() }
                MenuItem("Buscar na web (música + banda)") { onDismiss(); onWebSearch() }
                MenuItem("Transcrever áudio (VS, stems ou IA offline)") { onDismiss(); onTranscribe() }
                if (onCalibrate != null) MenuItem("Calibrar transcrição (perfis e filtros)") { onDismiss(); onCalibrate() }
                if (onReport != null) MenuItem("Ver relatório da transcrição") { onDismiss(); onReport() }
                if (onRegrid != null && hasScore) MenuItem("Refazer grade da partitura (BPM/compassos do VS)") { onDismiss(); onRegrid() }
                if (onEditScore != null) MenuItem(if (editing) "✓ Concluir edição da partitura" else "✎ Editar partitura (notas, letra)") {
                    onDismiss(); onEditScore()
                }
                if (onRestoreOriginal != null) MenuItem("Restaurar original da IA") { onDismiss(); onRestoreOriginal() }
                if (onStems != null) MenuItem("Faixas & Mixer (stems e synth por instrumento)") { onDismiss(); onStems() }
                if (hasScore) {
                    MenuItem("Exportar Guitar Pro (.gp)") { onDismiss(); onExportGp() }
                    MenuItem("Exportar MIDI (.mid)") { onDismiss(); onExportMidi() }
                    MenuItem("Remover partitura", danger = true) { onDismiss(); onDeleteScore() }
                }
                if (hasCifra) MenuItem("Apagar cifra", danger = true) { onDismiss(); onDeleteCifra() }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        label, color = if (danger) LedRed else TextPrimary, fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth().clip(stageShape(10.dp)).background(BgDark).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    )
}
