package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.5 — medidas do Mini Player (testadas na JVM). */
internal object MiniPlayerSpec {
    const val PORTRAIT_DP = 64
    const val LANDSCAPE_DP = 50
    const val CORNER_DP = 20
    const val FIRE_PORTRAIT_DP = 40
    const val FIRE_LANDSCAPE_DP = 34

    fun heightDp(wide: Boolean): Int = if (wide) LANDSCAPE_DP else PORTRAIT_DP

    /** Título do balão: o VS vinculado, senão a música do Setlist. */
    fun title(vsTitle: String?, songTitle: String?): String =
        vsTitle?.ifBlank { null } ?: songTitle?.ifBlank { null } ?: "Sem VS"
}

/**
 * Mini Player das sub-abas Letra · Loops · Mapa · VS: balão fechado com cantos de 20 dp. Em pé (64 dp): título e
 * "165 BPM • c. 107/177" em 2 linhas + CLICK e VS; deitado (50 dp): BPM e compasso + título que cede com reticências +
 * CLICK e VS. A micro-onda de 4 dp fica na base, recuada dos cantos.
 */
@Composable
internal fun StageMiniPlayer(ui: PalcoUiState, act: PalcoActions, wide: Boolean) {
    val shape = RoundedCornerShape(MiniPlayerSpec.CORNER_DP.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).height(MiniPlayerSpec.heightDp(wide).dp)
            .clip(shape).background(CardDark).border(1.dp, BorderSubtle, shape).padding(top = 3.dp, bottom = 4.dp)
    ) {
        if (wide) MiniRowLandscape(ui, act, Modifier.weight(1f)) else MiniRowPortrait(ui, act, Modifier.weight(1f))
        MicroWave(ui.v, ui.m, Modifier.fillMaxWidth().padding(horizontal = WaveSeekSpec.MICRO_INSET_DP.dp).height(WaveSeekSpec.MICRO_DP.dp))
    }
}

@Composable
private fun miniLabel(ui: PalcoUiState): String {
    val grid = remember(ui.v.review?.effective?.rawJson) { ui.v.review?.effective?.rawJson?.let { BeatgridOps.grid(it) } }
    val clickBar = if (ui.m.playing && !ui.v.playing) NativeAudioBridge.getCurrentBarNumber() else null
    return miniTransportLabel(ui.m.bpm, barProgress(grid, ui.v.posSec), clickBar)
}

@Composable
private fun MiniRowPortrait(ui: PalcoUiState, act: PalcoActions, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(MiniPlayerSpec.title(ui.v.title, ui.s.song?.title), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(miniLabel(ui), color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = TabularNums)
        }
        MiniFires(ui, act, MiniPlayerSpec.FIRE_PORTRAIT_DP, 12)
    }
}

@Composable
private fun MiniRowLandscape(ui: PalcoUiState, act: PalcoActions, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(miniLabel(ui), color = AccentCyan, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false,
            style = TabularNums)
        Text(MiniPlayerSpec.title(ui.v.title, ui.s.song?.title), color = TextSecondary, fontSize = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        MiniFires(ui, act, MiniPlayerSpec.FIRE_LANDSCAPE_DP, 13)
    }
}

/** CLICK e VS com largura mínima fixa (o rótulo ■ PARAR / ❚❚ PAUSAR não muda o tamanho nem espreme o texto). */
@Composable
private fun MiniFires(ui: PalcoUiState, act: PalcoActions, heightDp: Int, font: Int) {
    val toggleClick = rememberDebouncedAction(350L, act.ma.onToggleMetronome)
    val toggleVs = rememberDebouncedAction(350L, act.va.onTogglePlay)
    val v = ui.v
    val fire = Modifier.widthIn(min = CapsuleSpec.MINI_FIRE_MIN_DP.dp).height(heightDp.dp)
    CapsuleFire(CapsuleSpec.clickLabel(ui.m.playing), AccentGreen, ui.m.playing, true, ui.m.playing && ui.m.currentBeat == 1, null, font,
        fire, toggleClick)
    CapsuleFire(CapsuleSpec.vsLabel(v.playing, short = true), AccentCyan, v.playing, v.hasAudio, v.playing && ui.m.currentBeat == 1,
        if (v.playing && v.durSec > 0f) v.posSec / v.durSec else null, font, fire, toggleVs)
}
