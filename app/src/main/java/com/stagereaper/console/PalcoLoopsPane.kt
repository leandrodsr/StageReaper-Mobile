package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.5 — textos e medidas da sub-aba Loops (testados na JVM). */
internal object LoopsSpec {
    const val PILL_DP = 44
    const val GROUP_FILL_ALPHA = 0.15f

    /** Hot Cue: "A+" vazio, "A c.12" gravado. */
    fun cueLabel(slot: Int, bar: Int?): String {
        val letter = ('A' + slot).toString()
        return if (bar == null) "$letter+" else "$letter c.$bar"
    }

    /** Salto para seção: "~ c. 121 12/8". */
    /** Cue gravado fora da grade atual (antes do 1º Tempo 1 depois de re-editar o mapa): "A ?" — não reencaixa. */
    fun storedCueLabel(slot: Int, bar: Int?): String = if (bar == null) ('A' + slot) + " ?" else cueLabel(slot, bar)

    fun jumpLabel(section: String): String = "~ $section"

    fun abLabel(on: Boolean): String = if (on) "A-B ON" else "A-B"
}

/**
 * Loops & Cues sem títulos: deitado em 2 fileiras (LOOP 1·2·4·8 comp. | A-B · A+..D+ · saltos ~ c.), em pé em 3. Cada
 * grupo tem fundo fosco suave da sua cor (âmbar loops, verde cues, ciano saltos), sem contornos; só os saltos rolam na
 * horizontal (músicas com 3+ seções). v7.8c-ui: cada grupo tem só a largura do que contém, sem barra vazia esticada.
 */
@Composable
internal fun PalcoLoopsPane(v: PalcoVsUi, va: PalcoVsActions, wide: Boolean) {
    val review = v.review
    val grid = remember(review?.effective?.rawJson) { review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (review == null || grid == null || grid.barHeads.isEmpty()) {
            PaneHint("Escolha um VS com mapa (sub-aba VS) para loops por compasso, Hot Cues e saltos.")
            LoopGroup(AccentAmber, Modifier) { AbPill(v, va) }
            return@Column
        }
        LoopGroup(AccentAmber, Modifier) { LoopPills(grid, v.posSec.toDouble()) }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LoopGroup(AccentGreen, Modifier) { AbPill(v, va); CuePills(grid, review.filePath, v.posSec.toDouble()) }
                LoopGroup(AccentCyan, Modifier.weight(1f, fill = false)) { JumpPills(grid, review.filePath, va) }
            }
        } else {
            LoopGroup(AccentGreen, Modifier, scroll = true) { AbPill(v, va); CuePills(grid, review.filePath, v.posSec.toDouble()) }
            LoopGroup(AccentCyan, Modifier) { JumpPills(grid, review.filePath, va) }
        }
    }
}

@Composable
private fun LoopGroup(color: Color, modifier: Modifier, scroll: Boolean = false, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(26.dp)).then(if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier).background(color.copy(alpha = LoopsSpec.GROUP_FILL_ALPHA)).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = content
    )
}

/** Cápsula de 44 dp sem contorno: ligada = cor cheia; desligada = fosca sobre o fundo do grupo. */
@Composable
private fun LoopPill(label: String, color: Color, on: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.widthIn(min = 52.dp).height(LoopsSpec.PILL_DP.dp).clip(RoundedCornerShape(50))
            .background(if (on) color else BgDark.copy(alpha = 0.45f)).stagePress(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Text(label, color = if (!enabled) TextSecondary else if (on) BgDark else color, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false)
    }
}

@Composable
private fun LoopPills(grid: BeatgridOps.Grid, pos: Double) {
    val loopBars by StageLoopCues.loopBars
    Text("LOOP", color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 8.dp, end = 2.dp))
    for (n in QuantLoop.SIZES) {
        LoopPill("$n", AccentAmber, loopBars == n, true) { StageLoopCues.toggleLoop(grid, pos, n) }
    }
    Text("comp.", color = AccentAmber, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
}

@Composable
private fun AbPill(v: PalcoVsUi, va: PalcoVsActions) {
    LoopPill(LoopsSpec.abLabel(v.loopEnabled), AccentAmber, v.loopEnabled, v.hasAudio) { va.onToggleLoop() }
}

@Composable
private fun CuePills(grid: BeatgridOps.Grid, path: String, pos: Double) {
    LaunchedEffect(path) { StageLoopCues.load(path) }
    val cues by StageLoopCues.cues
    for (slot in 0 until StageLoopCues.SLOTS) {
        val c = cues.getOrNull(slot)
        val bar = c?.let { t -> grid.barHeadAt(t + 1e-3).takeIf { it >= 0 }?.let { grid.barNo[it] } }
        LoopPill(if (c == null) LoopsSpec.cueLabel(slot, null) else LoopsSpec.storedCueLabel(slot, bar), AccentGreen, c != null, true) {
            StageLoopCues.tapCue(grid, path, slot, pos)
        }
    }
    if (cues.any { it != null }) LoopPill("✕", TextSecondary, false, true) { StageLoopCues.clearCues(path) }
}

@Composable
private fun JumpPills(grid: BeatgridOps.Grid, path: String, va: PalcoVsActions) {
    val anchors = StageAnchorStore.remember(path)
    val sections = remember(grid, anchors) { StageSections.jumps(grid, anchors) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((name, t) in sections) LoopPill(LoopsSpec.jumpLabel(name), AccentCyan, false, true) { va.onSeek(t.toFloat()) }
    }
}
