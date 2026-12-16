package com.stagereaper.console

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

/**
 * v7.5.2 — "Virada Composta: ON / OFF" (card Ajustes do Click, padrão de toggles ciano do Mixer).
 *
 * ON (com Compasso: Auto) — num trecho composto validado do mapa (≥ 4 compassos de 12/8 ou 6/8, ex.: c. 79–107 de
 * Nothing Ever Dies): os 4 pulsos seguem no mesmo relógio (sem multiplicar o BPM, sem reset de fase), os LEDs passam a
 * 4 grupos de 3 (12/8) ou 2 grupos de 3 (6/8), o Sub ligado vira tercina e o Tempo 1 da entrada e da saída do trecho
 * tem um timbre próprio no fone. OFF — acentos, Sub e LEDs em 4/4 a faixa inteira.
 *
 * A regra do clique fica no motor (CompoundTurnRule.hpp, testada no host); aqui ficam a preferência e os LEDs. Estado
 * isolado fora do StageReaperApp/PalcoTab (DEX).
 */
object CompoundTurn {
    private const val PREFS = "stage_click_v752"
    private const val KEY_ON = "compound_turn"

    /** Lido pelo painel do metrônomo. */
    val enabled = androidx.compose.runtime.mutableStateOf(true)

    fun attach(context: Context) {
        enabled.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true)
        NativeAudioBridge.setCompoundTurn(enabled.value)
    }

    fun set(context: Context, on: Boolean) {
        enabled.value = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        NativeAudioBridge.setCompoundTurn(on)
    }

    /** Compasso mostrado nos LEDs. [state] do motor: 0 fora de trecho, 1 trecho com ON, 2 trecho tocado como simples. */
    class Meter(val num: Int, val den: Int, val dotted: Boolean, val section: Boolean)

    fun ledMeter(state: Int, num: Int, den: Int, feelDotted: Boolean): Meter = when {
        state == 1 && den == 8 && num % 3 == 0 -> Meter(num, den, true, true)
        state == 2 && den == 8 && num % 3 == 0 -> Meter((num / 3).coerceAtLeast(1), 4, false, false)
        else -> Meter(num, den, feelDotted, false)
    }

    fun summary(on: Boolean): String = if (on) "Virada ON" else "Virada OFF"
}

/** Chave no card Ajustes do Click (mesmo TactileButton ciano do Mixer). */
@Composable
internal fun CompoundTurnToggle() {
    val ctx = LocalContext.current
    val on = CompoundTurn.enabled.value
    TactileButton(if (on) "Virada Composta: ON" else "Virada Composta: OFF", onClick = { CompoundTurn.set(ctx, !on) },
        active = on, accent = AccentCyan, fontSize = 12)
}

/** Linha de ajuda sob a chave. */
@Composable
internal fun CompoundTurnHint() {
    Text(
        if (CompoundTurn.enabled.value) "Virada Composta: nos trechos 12/8/6/8 do mapa (Compasso Auto) os LEDs viram grupos de 3, o Sub " +
            "vira tercina e o Tempo 1 da entrada/saída soa diferente — mesmo andamento, sem salto."
        else "Virada Composta OFF: acentos, Sub e LEDs em 4/4 a faixa inteira.",
        color = TextSecondary, fontSize = 10.sp
    )
}
