package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/** Fade ao pausar por modo, em ms. Mora no workspace: vai nos backups; backup antigo, sem o campo, cai no padrão. */
data class PauseFadeModes(val palcoMs: Int = PauseFade.DEFAULT_MS, val studioMs: Int = PauseFade.DEFAULT_MS) {
    fun toJson(): JSONObject = JSONObject().put("palcoMs", palcoMs).put("estudioMs", studioMs)

    companion object {
        fun fromJson(o: JSONObject?): PauseFadeModes = PauseFadeModes(
            PauseFade.clean(o?.opt("palcoMs")) ?: PauseFade.DEFAULT_MS, PauseFade.clean(o?.opt("estudioMs")) ?: PauseFade.DEFAULT_MS)
    }
}

/**
 * v7.8b-2 — "Fade ao pausar": quanto dura, por modo e por música (regra pura, testada na JVM). O motor só recebe o resultado, no
 * instante da pausa. Parar, seek e troca de música não passam por aqui: cortam na hora.
 */
internal object PauseFade {
    const val DEFAULT_MS = 500
    val OPTIONS = listOf(0, 500, 1000, 2000)
    const val NOTE = "0 s usa micro-rampa anti-estalo. Se pausar gravando, o fade também entra na gravação."

    /** Espelho do workspace para a folha de Ajustes. */
    var modes by mutableStateOf(PauseFadeModes())

    /** Só as opções da tela valem; ausente ou estranho = null (Padrão). */
    fun clean(raw: Any?): Int? = (raw as? Number)?.toInt()?.takeIf { it in OPTIONS }

    /** Música (se diferente de Padrão) > modo ativo > 500 ms. */
    fun effectiveMs(songMs: Int?, studio: Boolean, modes: PauseFadeModes): Int =
        clean(songMs) ?: clean(if (studio) modes.studioMs else modes.palcoMs) ?: DEFAULT_MS

    /** A mesma regra sobre o repertório aberto. Com VS avulso tocando, o ajuste da música aberta não é dele: vale o modo. */
    fun effectiveMs(ws: StageWorkspace, stageVsOverride: Pair<String?, String>?, studio: Boolean): Int {
        val band = ws.bands.firstOrNull { it.id == ws.activeBandId } ?: ws.bands.firstOrNull()
        val song = band?.songs?.firstOrNull { it.id == ws.activeSongId }
        val loose = StageVsIdentity.mismatchText(song, StageVsIdentity.loaded(stageVsOverride, song, band)) != null
        return effectiveMs(song?.pauseFadeMs?.takeIf { !loose }, studio, ws.pauseFade)
    }

    /** Pausa o VS. Lê o estado na hora do toque, então vale também com a tela apagada. */
    fun pauseVs(ui: StageAppUi) {
        NativeAudioBridge.setPauseFadeMs(effectiveMs(ui.workspace, ui.stageVsOverride, ui.currentTab == STUDIO_TAB_INDEX))
        NativeAudioBridge.pauseVsWithFade()
    }

    fun withMode(m: PauseFadeModes, studio: Boolean, ms: Int): PauseFadeModes = if (studio) m.copy(studioMs = ms) else m.copy(palcoMs = ms)

    fun setMode(studio: Boolean, ms: Int) {
        SetlistCommands.edit?.invoke { ws -> ws.copy(pauseFade = withMode(ws.pauseFade, studio, ms)) }
    }

    fun label(ms: Int): String = when {
        ms % 1000 == 0 -> "${ms / 1000} s"
        else -> "${ms / 1000},${ms % 1000 / 100} s"
    }
}

/** Palco → Ajustes: uma linha por modo. */
@Composable
internal fun PauseFadeRows() {
    PauseFadeRow("Fade ao pausar — Palco", PauseFade.modes.palcoMs) { PauseFade.setMode(false, it) }
    PauseFadeRow("Fade ao pausar — Estúdio", PauseFade.modes.studioMs) { PauseFade.setMode(true, it) }
    Text(PauseFade.NOTE, color = TextSecondary, fontSize = 11.sp)
}

@Composable
private fun PauseFadeRow(label: String, selected: Int, onSelect: (Int) -> Unit) {
    Text(label, color = TextPrimary, fontSize = 12.sp)
    Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50)).background(CardElevated)) {
        for (ms in PauseFade.OPTIONS) SegmentCell(PauseFade.label(ms), ms == selected, AccentCyan, Modifier.weight(1f)) { onSelect(ms) }
    }
}

/** ♪ Música: Padrão ou uma duração só desta música. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PauseFadeSongBlock(song: SetlistSong, onChange: ((SetlistSong) -> SetlistSong) -> Unit) {
    val m = PauseFade.modes
    MixerInset {
        Text("Fade ao pausar", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton("Padrão", onClick = { onChange { it.copy(pauseFadeMs = null) } }, active = song.pauseFadeMs == null, height = 44.dp)
            for (ms in PauseFade.OPTIONS) TactileButton(PauseFade.label(ms), onClick = { onChange { it.copy(pauseFadeMs = ms) } },
                active = song.pauseFadeMs == ms, height = 44.dp)
        }
        Text("Padrão: Palco ${PauseFade.label(m.palcoMs)} · Estúdio ${PauseFade.label(m.studioMs)}", color = TextSecondary, fontSize = 11.sp)
    }
}
