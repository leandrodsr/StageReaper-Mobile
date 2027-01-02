package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Ganho, EQ e dinâmica da entrada: tudo o que um preset ou o "Zerar EQ" troca de uma vez. */
internal data class MixerSnapshot(
    val preset: String, val gain: Float, val low: Float, val mid: Float, val high: Float,
    val hpf: Boolean, val gate: Boolean, val comp: Boolean, val limiter: Boolean
)

/** Os mesmos comandos que os controles do Mixer usam (aplicam no motor e salvam). */
internal class MixerSetters(
    val preset: (String) -> Unit, val gain: (Float) -> Unit, val eq: (Float, Float, Float) -> Unit,
    val dynamics: (Boolean, Boolean, Boolean, Boolean) -> Unit
)

/** v7.8c — Desfazer do Mixer: 1 passo, da última troca em bloco (preset ou Zerar EQ). Vale até ser usado ou o app fechar. */
internal object MixerUndo {
    var last by mutableStateOf<Pair<String, MixerSnapshot>?>(null)
        private set

    /** Guarda [before] e executa [reset]; com o Modo show ligado não faz nada. */
    fun run(what: String, before: MixerSnapshot, reset: () -> Unit) {
        if (ShowMode.blocks("trocar o som da entrada")) return
        last = what to before
        reset()
    }

    /** O preset vem primeiro (ele reescreve ganho, EQ e dinâmica) e os valores exatos por cima. */
    fun undo(set: MixerSetters) {
        val s = last?.second ?: return
        last = null
        set.preset(s.preset)
        set.gain(s.gain)
        set.eq(s.low, s.mid, s.high)
        set.dynamics(s.hpf, s.gate, s.comp, s.limiter)
    }

    fun clear() { last = null }
}

/** "ENTRADA · GR" e a linha do preset, com o "↺ Desfazer" nela logo depois de uma troca em bloco. Alturas fixas. */
@Composable
internal fun MixerInputHead(preset: String, grDb: Float, set: MixerSetters) {
    Row(Modifier.fillMaxWidth().height(MixerFit.HEAD_DP.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("ENTRADA", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(String.format(java.util.Locale.US, "GR: %.1f dB", grDb), color = if (grDb < -0.5f) AccentAmber else TextSecondary, fontSize = 11.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, style = TabularNums)
    }
    Row(Modifier.fillMaxWidth().height(MixerFit.PRESET_LINE_DP.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Preset: $preset", color = AccentGreen, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (MixerUndo.last != null) MixerUndoPill { MixerUndo.undo(set) }
    }
}

@Composable
private fun MixerUndoPill(onClick: () -> Unit) {
    Box(Modifier.stageEnter().height(26.dp).clip(CircleShape).background(AccentAmber.copy(alpha = 0.16f)).stagePress(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) {
        Text("↺ Desfazer", color = AccentAmber, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}
