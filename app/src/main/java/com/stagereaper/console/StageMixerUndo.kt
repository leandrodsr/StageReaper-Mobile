package com.stagereaper.console

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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

/** Uma linha abaixo do título da entrada, só depois de uma troca em bloco. */
@Composable
internal fun MixerUndoBar(set: MixerSetters) {
    val (what, _) = MixerUndo.last ?: return
    Row(Modifier.fillMaxWidth().stageEnter(), verticalAlignment = Alignment.CenterVertically) {
        Text("$what aplicado", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        TactileButton("↺ Desfazer", onClick = { MixerUndo.undo(set) }, accent = AccentAmber, height = 44.dp, fontSize = 12)
    }
}
