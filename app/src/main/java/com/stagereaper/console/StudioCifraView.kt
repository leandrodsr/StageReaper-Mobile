package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CifraChordColor = Color(0xFFFF9800)
private val CifraNowBg = Color(0xFFFFC107)

/**
 * v7.8e — cifra "acordes sobre a letra": barra fina (Original · Tom cifra · Capo · Aa) e as linhas quebradas na largura
 * da tela ([CifraWrap]). Com a linha do tempo da transcrição, o acorde atual acende e a tela rola com o VS.
 */
@Composable
internal fun StudioCifraView(m: StudioSongModel, env: StudioEnv, vsPosSec: Float, lines: List<String>, modifier: Modifier) {
    val sync = m.cifraSync?.takeIf { it.chords.isNotEmpty() }
    Column(modifier.background(BgDark)) {
        CifraReadBar(m, env, lines, sync)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp)) {
            val fontSp = m.session.cifraFontSp
            val barDp = if (sync == null) 0f else fontSp * 2.2f
            val cols = cifraColumns(maxWidth.value - barDp, fontSp)
            if (sync != null) CifraSyncedLines(m, env, vsPosSec.toDouble(), sync, cols, fontSp, barDp)
            else CifraPlainLines(lines, m.cifraTone.shapeShift, cols, fontSp)
        }
    }
}

/** Quantas letras cabem em [widthDp] (fonte de largura fixa, medida no aparelho com o tamanho de texto do sistema). */
@Composable
private fun cifraColumns(widthDp: Float, fontSp: Int): Int {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charPx = remember(measurer, fontSp, density) {
        measurer.measure("0".repeat(MEASURE_CHARS), TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSp.sp, fontWeight = FontWeight.Bold))
            .size.width / MEASURE_CHARS.toFloat()
    }
    return if (charPx <= 0f) CifraWrap.MIN_COLS else (widthDp * density.density / charPx).toInt()
}

private const val MEASURE_CHARS = 40

/** Compasso do VS para o relógio da tela só com cifra. */
@Composable
internal fun cifraBarLabel(m: StudioSongModel, env: StudioEnv, vsPosSec: Float): String? =
    CifraWrap.barAt(rememberVsBarMap(env), m.cifraSync?.bars.orEmpty(), vsPosSec.toDouble()).takeIf { it > 0 }?.let { "c. $it" }

// ---------------- barra fina ----------------

@Composable
private fun CifraReadBar(m: StudioSongModel, env: StudioEnv, lines: List<String>, sync: CifraSync?) {
    val tone = m.cifraTone
    val songKey = env.activeSong.musicalKey
    val original = remember(lines, sync, songKey) {
        CifraTone.originalKey(sync?.chords?.map { it.second } ?: CifraTone.chordsOf(lines), songKey)
    }
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(CIFRA_BAR_DP.dp).background(CardDark).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        CifraField("Original", original ?: "não informado", Modifier.weight(1f), null)
        CifraField("Tom cifra", tone.toneValue(original), Modifier.weight(1.2f), if (tone.transpose != 0) AccentAmber else TextPrimary) { open = true }
        CifraField("Capo", if (tone.capo == 0) "Sem" else "${tone.capo}", Modifier.width(52.dp), if (tone.capo != 0) AccentAmber else TextPrimary) { open = true }
        Box {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.height(38.dp).width(44.dp).clip(stageShape(9.dp)).background(if (open) AccentCyan else BgDark)
                    .border(1.dp, BorderSubtle, stageShape(9.dp))
                    .semantics { contentDescription = "Ajustes de leitura da cifra" }.stagePress { open = true }
            ) { Text("Aa", color = if (open) Color.Black else TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(CardDark)) {
                CifraReadMenu(m, tone.summary(original), sync != null)
            }
        }
    }
}

private const val CIFRA_BAR_DP = 46

/** Rótulo pequeno em cima e valor embaixo; com [onClick], abre os ajustes. */
@Composable
private fun CifraField(label: String, value: String, modifier: Modifier, tint: Color?, onClick: (() -> Unit)? = null) {
    val box = if (onClick == null) modifier else modifier.clip(stageShape(9.dp)).background(BgDark)
        .border(1.dp, BorderSubtle, stageShape(9.dp)).stagePress(onClick = onClick)
    Column(box.height(38.dp).padding(horizontal = 6.dp), verticalArrangement = Arrangement.Center) {
        Text(label, color = TextSecondary, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, softWrap = false)
        Text(value, color = tint ?: TextPrimary, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CifraReadMenu(m: StudioSongModel, summary: String, synced: Boolean) {
    val s = m.session
    val tone = m.cifraTone
    Column(Modifier.width(236.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StepperChip("Tamanho da fonte", "${s.cifraFontSp}", modifier = Modifier.fillMaxWidth(),
            onMinus = { s.cifraFontSp = CifraFont.step(s.cifraFontSp, -1) }, onPlus = { s.cifraFontSp = CifraFont.step(s.cifraFontSp, +1) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepperChip("Tom cifra", tone.transposeLabel, modifier = Modifier.weight(1f),
                onMinus = { m.updateCifraTone(tone.nudgeTranspose(-1)) }, onPlus = { m.updateCifraTone(tone.nudgeTranspose(+1)) })
            StepperChip("Capo", if (tone.capo == 0) "Sem" else "${tone.capo}", modifier = Modifier.weight(1f),
                onMinus = { m.updateCifraTone(tone.nudgeCapo(-1)) }, onPlus = { m.updateCifraTone(tone.nudgeCapo(+1)) })
        }
        if (synced) StudyChip(if (s.cifraFollow) "Seguir a música: ligado" else "Seguir a música: desligado", s.cifraFollow, AccentGreen) {
            s.cifraFollow = !s.cifraFollow
        }
        Text(summary, color = TextPrimary, fontSize = 11.sp)
        Text("Muda só os acordes escritos. O som da música muda em ♯ Tom, no player.", color = TextSecondary, fontSize = 11.sp)
    }
}

internal object CifraFont {
    fun step(current: Int, delta: Int): Int = (current + delta).coerceIn(10, 28)
}

// ---------------- linhas ----------------

@Composable
private fun CifraSyncedLines(m: StudioSongModel, env: StudioEnv, positionSec: Double, sync: CifraSync, cols: Int, fontSp: Int, barDp: Float) {
    val lyrics = env.cifraLyrics
    val shift = m.cifraTone.shapeShift
    val spelled = remember(sync) { CifraSpelling.respell(sync) }
    val flats = remember(spelled) { CifraSpelling.flats(spelled.chords.map { it.second }) || spelled.chords.any { FLAT_CHORD.containsMatchIn(it.second) } }
    val map = rememberVsBarMap(env)
    val rows = remember(spelled, lyrics, cols, shift, flats, map) {
        CifraWrap.timed(CifraLayout.build(spelled, lyrics), cols, { cifraName(it, shift, flats) }) { CifraWrap.barAt(map, spelled.bars, it) }
    }
    val nowChord = CifraLayout.currentChord(spelled, positionSec)
    val nowRow = CifraWrap.currentRow(rows, positionSec)
    // sem acorde novo neste pedaço, o que soa ainda é o último dos pedaços de cima
    val chordRow = (nowRow downTo 0).firstOrNull { r -> rows.getOrNull(r)?.chords?.any { it.index == nowChord } == true } ?: -1
    val nowBar = CifraWrap.barAt(map, spelled.bars, positionSec)
    val follow = m.session.cifraFollow
    val listState = rememberLazyListState()
    // V7.5: segue também com o VS pausado (abre no compasso da posição atual)
    LaunchedEffect(nowRow, follow, rows) {
        if (follow && rows.isNotEmpty()) listState.animateScrollToItem((nowRow - 1).coerceAtLeast(0))
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(rows) { i, row ->
            val current = i == nowRow && positionSec > 0.0
            // a linha atual mostra o compasso que está tocando (o mesmo do player), não só aquele em que ela começa
            CifraRowView(row, if (current) nowBar else row.bar, current, if (i == chordRow) nowChord else -1, fontSp, barDp)
        }
        item { Spacer(Modifier.height(200.dp)) }
    }
}

private val FLAT_CHORD = Regex("[A-G]b")

private fun cifraName(p: CifraLayout.Placed, shift: Int, flats: Boolean): String = when {
    p.repeat -> "%"
    shift % 12 == 0 -> p.name
    else -> StudioChordPro.transposeChord(p.name, shift, flats)
}

@Composable
private fun CifraPlainLines(lines: List<String>, shift: Int, cols: Int, fontSp: Int) {
    val rows = remember(lines, shift, cols) {
        val flats = lines.any { StudioChordPro.isChordLine(it) && FLAT_CHORD.containsMatchIn(it) }
        CifraWrap.plain(lines.map { if (StudioChordPro.isChordLine(it)) StudioChordPro.transposeLine(it, shift, flats) else it }, cols)
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(rows) { CifraRowView(it, 0, false, -1, fontSp, 0f) }
        item { Spacer(Modifier.height(160.dp)) }
    }
}

private fun chordText(chords: List<CifraWrap.Chord>, nowChord: Int): AnnotatedString = buildAnnotatedString {
    for (c in chords) {
        append(" ".repeat((c.col - length).coerceAtLeast(0)))
        val now = c.index >= 0 && c.index == nowChord
        withStyle(SpanStyle(color = if (now) Color.Black else CifraChordColor, fontWeight = FontWeight.Bold,
            background = if (now) CifraNowBg else Color.Transparent)) { append(c.name) }
    }
}

/** Acordes em cima, letra embaixo; número do compasso na margem. */
@Composable
private fun CifraRowView(row: CifraWrap.Row, bar: Int, current: Boolean, nowChord: Int, fontSp: Int, barDp: Float) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).background(if (current) Color(0x1AFFC107) else Color.Transparent)) {
        val hasChords = row.chords.isNotEmpty()
        if (hasChords) Row(verticalAlignment = Alignment.Bottom) {
            CifraBarNumber(bar, current, fontSp, barDp)
            Text(chordText(row.chords, nowChord), fontFamily = FontFamily.Monospace, fontSize = fontSp.sp, maxLines = 1, softWrap = false)
        }
        if (row.text.isNotEmpty() || !hasChords) Row(verticalAlignment = Alignment.Bottom) {
            CifraBarNumber(if (hasChords) 0 else bar, current, fontSp, barDp)
            Text(row.text.ifEmpty { " " }, color = if (current) TextPrimary else TextPrimary.copy(alpha = 0.85f), fontFamily = FontFamily.Monospace,
                fontSize = fontSp.sp, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun CifraBarNumber(bar: Int, current: Boolean, fontSp: Int, widthDp: Float) {
    if (widthDp <= 0f) return
    Text(if (bar > 0) "$bar".padStart(3) else "", color = if (current) CifraNowBg else TextSecondary.copy(alpha = 0.6f), maxLines = 1, softWrap = false,
        fontFamily = FontFamily.Monospace, fontSize = (fontSp - 4).coerceAtLeast(8).sp, modifier = Modifier.width(widthDp.dp))
}
