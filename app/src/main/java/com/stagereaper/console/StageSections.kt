package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal data class SectionMark(val name: String, val sec: Double)

/**
 * v7.8d-1 — seções da música no tempo do VS (Kotlin puro). Fontes, nesta ordem: seções marcadas pelo músico em
 * Ajustar grade (v7.8.5-2); títulos `[Refrão]` da letra sincronizada; trechos automáticos do mapa (troca de compasso).
 */
internal object StageSections {
    /** Seção em que a música aberta está agora (só o nome, e só muda na virada: o card do Setlist não recompõe a 40 ms). */
    var current by mutableStateOf<String?>(null)

    /** Uma marca só (o começo) não é seção: sem pílulas. */
    const val MIN_MARKS = 2

    fun marks(song: SetlistSong?, grid: BeatgridOps.Grid?, anchors: List<GridAnchor> = emptyList()): List<SectionMark> {
        val own = StageAnchors.marks(anchors, grid)
        if (own.size >= MIN_MARKS) return own
        val fromLyrics = song?.syncedLines.orEmpty().mapNotNull { l -> title(l.text)?.let { SectionMark(it, l.timeSec.toDouble()) } }
        if (fromLyrics.size >= MIN_MARKS) return fromLyrics.sortedBy { it.sec }
        val fromMap = grid?.let { g -> QuantLoop.sections(g).map { (n, t) -> SectionMark(n, t) } }.orEmpty()
        return if (fromMap.size >= MIN_MARKS) fromMap else emptyList()
    }

    /** Saltos da sub-aba Loops: as seções do músico, ou os trechos do mapa. */
    fun jumps(grid: BeatgridOps.Grid, anchors: List<GridAnchor>): List<Pair<String, Double>> =
        if (anchors.isEmpty()) QuantLoop.sections(grid) else StageAnchors.marks(anchors, grid).map { it.name to it.sec }

    private fun title(line: String): String? {
        val t = line.trim()
        return if (t.length > 2 && t.startsWith("[") && t.endsWith("]")) t.substring(1, t.length - 1).trim().ifBlank { null } else null
    }

    /** Última marca em ou antes de [pos] (folga de 20 ms para o salto cair na própria seção); −1 antes da primeira. */
    fun indexAt(marks: List<SectionMark>, pos: Double): Int = marks.indexOfLast { it.sec <= pos + 0.02 }

    /** Compassos do atual até o da próxima seção; null sem próxima ou sem grade. */
    fun barsToNext(grid: BeatgridOps.Grid?, marks: List<SectionMark>, pos: Double): Int? {
        val next = marks.getOrNull(indexAt(marks, pos) + 1) ?: return null
        val heads = grid?.barHeads?.takeIf { it.isNotEmpty() } ?: return null
        val now = heads.indexOfLast { grid.secs[it] <= pos + 0.02 }
        // seção marcada um pouco antes ou depois da cabeça conta como o compasso mais próximo
        var to = 0
        for (k in heads.indices) if (Math.abs(grid.secs[heads[k]] - next.sec) < Math.abs(grid.secs[heads[to]] - next.sec)) to = k
        return (to - now).takeIf { it > 0 }
    }

    /** "c. 49.3" = compasso 49, tempo 3; null antes da primeira batida ou sem grade. */
    fun barBeat(grid: BeatgridOps.Grid?, pos: Double): String? {
        if (grid == null || grid.size == 0) return null
        val i = grid.secs.indexOfLast { it <= pos + 1e-3 }
        return if (i < 0) null else "c. ${grid.barNo[i]}.${grid.inBar[i]}"
    }

    fun nextText(bars: Int?): String? = when (bars) {
        null -> null
        1 -> "Próxima seção em 1 compasso"
        else -> "Próxima seção em $bars compassos"
    }

    /** Texto central da linha de tempo do Cockpit em pé. */
    fun progressText(grid: BeatgridOps.Grid?, marks: List<SectionMark>, pos: Double, fallback: String): String {
        if (marks.isEmpty()) return fallback
        return listOfNotNull(barBeat(grid, pos), nextText(barsToNext(grid, marks, pos))).joinToString(" • ").ifBlank { fallback }
    }

    /** Em pé: a fileira de pílulas (30 dp + espaço) sai do anel, para o Cockpit continuar inteiro sem rolar. */
    const val PILL_DP = 30
    fun ringMaxDp(marks: Int): Float =
        if (marks < MIN_MARKS) PalcoSpace.PORTRAIT_RING_MAX_DP else PalcoSpace.PORTRAIT_RING_MAX_DP - PILL_DP - PalcoSpace.CARD_GAP_DP
}

@Composable
internal fun rememberSectionMarks(ui: PalcoUiState): List<SectionMark> {
    val raw = ui.v.review?.effective?.rawJson
    val song = ui.s.song?.takeIf { it.vsTrackId == ui.v.track?.id }
    val anchors = StageAnchorStore.remember(ui.v.track?.filePath.orEmpty())
    return remember(raw, song?.syncedLines, anchors) { StageSections.marks(song, raw?.let { BeatgridOps.grid(it) }, anchors) }
}

/** Só no Cockpit em pé (no mini player deitado não cabem). Toque salta para a seção. */
@Composable
internal fun SectionPills(marks: List<SectionMark>, posSec: Float, onSeek: (Float) -> Unit) {
    if (marks.size < StageSections.MIN_MARKS) return
    val now = StageSections.indexAt(marks, posSec.toDouble())
    val scroll = rememberScrollState()
    // acompanha a música: a seção atual fica à vista sem o músico arrastar
    LaunchedEffect(now, scroll.maxValue) { if (now >= 0) scroll.animateScrollTo(scroll.maxValue * now / (marks.size - 1)) }
    Row(Modifier.fillMaxWidth().height(StageSections.PILL_DP.dp).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        marks.forEachIndexed { i, m -> SectionPill(m.name, i == now) { onSeek(m.sec.toFloat()) } }
    }
}

@Composable
private fun SectionPill(name: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.height(StageSections.PILL_DP.dp).clip(shape).background(if (on) CockpitTone.Cyan else CockpitTone.Card)
            .border(1.dp, if (on) CockpitTone.Cyan else CockpitTone.Border, shape).stagePress(onClick = onClick)
            .semantics { contentDescription = if (on) "Seção atual: $name" else "Ir para $name" }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text(name, color = if (on) BgDark else CockpitTone.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
}

/** Publica o nome da seção atual da música aberta (só com o VS vinculado a ela no Palco). */
@Composable
internal fun SectionTracker(tp: StageTransportUi, song: SetlistSong?, vs: VsTrackItem?) {
    val anchors = StageAnchorStore.remember(vs?.filePath.orEmpty())
    LaunchedEffect(song?.id, song?.syncedLines, anchors, vs?.id, vs?.beatMapPayload, vs?.manualBeatMapPayload, vs?.autoBeatMapPayload) {
        StageSections.current = null
        if (song == null || vs == null) return@LaunchedEffect
        val marks = withContext(Dispatchers.Default) { StageSections.marks(song, BeatgridOps.grid(vs.resolveEffectiveBeatMapPayload()), anchors) }
        if (marks.isEmpty()) return@LaunchedEffect
        snapshotFlow { tp.vsPosSec }.map { StageSections.indexAt(marks, it.toDouble()) }.distinctUntilChanged()
            .collect { StageSections.current = marks.getOrNull(it)?.name }
    }
}
