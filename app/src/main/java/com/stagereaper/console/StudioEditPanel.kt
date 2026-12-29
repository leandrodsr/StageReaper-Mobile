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
    val onPasteBar: () -> Unit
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
    modifier: Modifier = Modifier,
    barClip: StudioScoreEditorBars.Clip? = null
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
        EditTabContent(tab, info, stringCount, setlistLyrics, actions, busy, barClip)
    }
}

/** Miolo do painel: copiar/colar compasso e a aba aberta (ou a dica, sem batida escolhida). */
@Composable
private fun EditTabContent(
    tab: StudioEditTab, info: StudioBeatInfo?, stringCount: Int, setlistLyrics: String, actions: StudioEditActions, busy: Boolean,
    barClip: StudioScoreEditorBars.Clip?
) {
    if (info == null) {
        Text("Modo edição: toque numa batida da partitura para selecioná-la (o VS não pula enquanto edita).",
            color = TextSecondary, fontSize = 12.sp)
        return
    }
    BarClipRow(info.barNumber, barClip, busy, actions.onCopyBar, actions.onPasteBar)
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

/**
 * Cifra "acordes sobre a letra" com transposição; linhas de acorde em destaque.
 * v6.4: com [sync] (cifra transcrita) vira o modo Cifra Club — acordes coloridos sobre a letra do Setlist, acorde
 * atual destacado e rolagem automática pelo playhead do VS ([positionSec]); sem [sync], a cifra de texto de sempre.
 */
@Composable
internal fun StudioCifraView(
    lines: List<String>,
    modifier: Modifier = Modifier,
    onDelete: () -> Unit,
    sync: CifraSync? = null,
    lyrics: List<Triple<Double, Double, String>> = emptyList(),
    positionSec: Float = 0f,
    playing: Boolean = false,
    /** v7.8.5-1: transposição e capo salvos na música; [songKey] = tom escrito no Setlist (pode estar vazio). */
    tone: CifraTone = CifraTone(),
    songKey: String? = null,
    onTone: (CifraTone) -> Unit = {}
) {
    var fontSp by remember { mutableStateOf(14) }
    var preferFlats by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(lines) { preferFlats = lines.any { l -> StudioChordPro.isChordLine(l) && Regex("[A-G]b").containsMatchIn(l) } }
    Column(modifier.background(BgDark)) {
        // v6.5: em retrato (tela estreita) os controles vão em duas linhas — Tom/Letra em cima, Seguir/Apagar embaixo
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 520.dp
            val tomLetra: @Composable () -> Unit = {
                StepperChip(label = "Tom", value = tone.transposeLabel,
                    onMinus = { onTone(tone.nudgeTranspose(-1)) }, onPlus = { onTone(tone.nudgeTranspose(+1)) })
                StepperChip(label = "Letra", value = "$fontSp",
                    onMinus = { fontSp = (fontSp - 1).coerceIn(10, 28) }, onPlus = { fontSp = (fontSp + 1).coerceIn(10, 28) })
            }
            val capoSeguirApagar: @Composable () -> Unit = {
                StepperChip(label = "Capo", value = if (tone.capo == 0) "Sem" else "${tone.capo}",
                    onMinus = { onTone(tone.nudgeCapo(-1)) }, onPlus = { onTone(tone.nudgeCapo(+1)) })
                if (sync != null) {
                    Text(if (follow) "Seguir: ON" else "Seguir: OFF", color = if (follow) AccentGreen else TextSecondary, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                        modifier = Modifier.clip(stageShape(8.dp)).clickable { follow = !follow }.padding(6.dp))
                }
                Text("Apagar cifra", color = LedRed, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(stageShape(8.dp)).clickable(onClick = onDelete).padding(6.dp))
            }
            if (narrow) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { tomLetra() }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { capoSeguirApagar() }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    tomLetra()
                    Spacer(Modifier.weight(1f))
                    capoSeguirApagar()
                }
            }
        }
        CifraToneLine(lines, sync, tone, songKey)
        if (sync != null && sync.chords.isNotEmpty()) {
            // V7.5: "Seguir" também com o VS pausado (abre/rola até o compasso da posição atual, não só tocando)
            CifraClubLines(sync, lyrics, tone.shapeShift, preferFlats, fontSp, positionSec.toDouble(), follow)
        } else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            itemsIndexed(lines) { _, line ->
                val chordLine = StudioChordPro.isChordLine(line)
                Text(
                    if (chordLine) StudioChordPro.transposeLine(line, tone.shapeShift, preferFlats) else line.ifEmpty { " " },
                    color = if (chordLine) AccentCyan else TextPrimary,
                    fontWeight = if (chordLine) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = FontFamily.Monospace,
                    fontSize = fontSp.sp,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
            item { Spacer(Modifier.height(160.dp)) }
        }
    }
}

/** "Original × Transposição" e capo, sempre à vista: os acordes abaixo são as formas a tocar. */
@Composable
private fun CifraToneLine(lines: List<String>, sync: CifraSync?, tone: CifraTone, songKey: String?) {
    val original = remember(lines, sync, songKey) {
        CifraTone.originalKey(sync?.chords?.map { it.second }?.ifEmpty { null } ?: CifraTone.chordsOf(lines), songKey)
    }
    Text(
        tone.summary(original), color = if (tone == CifraTone()) TextSecondary else AccentAmber, fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 4.dp)
    )
}

private val CifraChordColor = Color(0xFFFF9800)
private val CifraNowBg = Color(0xFFFFC107)

/** v6.4: linhas estilo Cifra Club (acordes acima da letra), acorde atual destacado e rolagem automática. */
@Composable
private fun CifraClubLines(
    sync: CifraSync,
    lyrics: List<Triple<Double, Double, String>>,
    transpose: Int,
    preferFlats: Boolean,
    fontSp: Int,
    positionSec: Double,
    follow: Boolean
) {
    val spelled = remember(sync) { CifraSpelling.respell(sync) }
    val flats = remember(spelled) { preferFlats || CifraSpelling.flats(spelled.chords.map { it.second }) }
    val layout = remember(spelled, lyrics) { CifraLayout.build(spelled, lyrics) }
    val nowChord = CifraLayout.currentChord(spelled, positionSec)
    val nowLine = CifraLayout.currentLine(layout, positionSec)
    val listState = rememberLazyListState()
    LaunchedEffect(nowLine, follow) {
        if (follow && layout.isNotEmpty()) listState.animateScrollToItem((nowLine - 1).coerceAtLeast(0))
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        itemsIndexed(layout) { li, line ->
            val chordText = buildAnnotatedString {
                var col = 0
                for (p in line.chords) {
                    val name = if (p.repeat) "%" else if (transpose % 12 == 0) p.name else StudioChordPro.transposeChord(p.name, transpose, flats)
                    if (p.col > col) { append(" ".repeat(p.col - col)); col = p.col }
                    val now = p.index == nowChord
                    withStyle(SpanStyle(color = if (now) Color.Black else CifraChordColor, fontWeight = FontWeight.Bold,
                        background = if (now) CifraNowBg else Color.Transparent)) { append(name) }
                    append(" ")
                    col += name.length + 1
                }
            }
            val current = li == nowLine && positionSec > 0.0
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)
                .background(if (current) Color(0x1AFFC107) else Color.Transparent)) {
                if (line.chords.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        // v6.5: número do compasso do .beatmap (o destaque segue o tempo real de cada acorde)
                        if (line.bar > 0) Text("${line.bar}".padStart(3), color = TextSecondary.copy(alpha = 0.6f), fontFamily = FontFamily.Monospace,
                            fontSize = (fontSp - 4).coerceAtLeast(8).sp, modifier = Modifier.width((fontSp * 2.2f).dp))
                        Text(chordText, fontFamily = FontFamily.Monospace, fontSize = fontSp.sp, softWrap = false, overflow = TextOverflow.Clip)
                    }
                }
                if (line.text.isNotEmpty()) {
                    Text(line.text, modifier = Modifier.padding(start = if (line.bar > 0) (fontSp * 2.2f).dp else 0.dp), color = if (current) TextPrimary else TextPrimary.copy(alpha = 0.85f), fontFamily = FontFamily.Monospace,
                        fontSize = fontSp.sp, softWrap = false, overflow = TextOverflow.Clip)
                }
            }
        }
        item { Spacer(Modifier.height(200.dp)) }
    }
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
    onRestoreOriginal: (() -> Unit)? = null
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Estúdio", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                StageRegistry.studioExpand?.let { expand ->
                    MenuItem("Barras completas (banda, IN/OUT, perfil)") { onDismiss(); expand() }
                }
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
                if (hasCifra && !hasScore) Text("A cifra pode ser apagada na própria tela da cifra.", color = TextSecondary, fontSize = 11.sp)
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
