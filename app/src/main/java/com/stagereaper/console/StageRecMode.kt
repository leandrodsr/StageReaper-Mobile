package com.stagereaper.console

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.util.Locale

/**
 * v7.1 (Frente 3) — o que a interface USB grava: **Áudio Puro** (padrão, bypass total) ou **Áudio Mixado**
 * (cadeia do Mixer + Reverb/Sala + Limiter −1 dB), só no arquivo (WAV e áudio do vídeo). Nada volta ao fone.
 * Fica nas preferências, entra no backup (.JSON/.ZIP) e é reaplicado ao motor a cada abertura.
 */
object StageRecPrefs {
    private const val PREFS = "stagereaper_rec_mode"
    const val MODE_PURE = 0
    const val MODE_MIXED = 1

    class Settings(val mode: Int = MODE_PURE, val reverbMix: Float = 0.20f, val roomSize: Float = 0.50f) {
        fun toJson(): JSONObject = JSONObject().put("mode", if (mode == MODE_MIXED) "mixado" else "puro")
            .put("reverbMix", reverbMix.toDouble()).put("roomSize", roomSize.toDouble())

        companion object {
            /** Tolerante: campo ausente/estranho volta ao padrão (Puro). */
            fun fromJson(o: JSONObject?): Settings {
                if (o == null) return Settings()
                val mode = if (o.optString("mode") == "mixado") MODE_MIXED else MODE_PURE
                fun f(k: String, d: Float) = o.optDouble(k, d.toDouble()).toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: d
                return Settings(mode, f("reverbMix", 0.20f), f("roomSize", 0.50f))
            }
        }
    }

    fun load(context: Context): Settings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Settings(
            if (p.getInt("mode", MODE_PURE) == MODE_MIXED) MODE_MIXED else MODE_PURE,
            p.getFloat("reverbMix", 0.20f).coerceIn(0f, 1f),
            p.getFloat("roomSize", 0.50f).coerceIn(0f, 1f)
        )
    }

    fun save(context: Context, s: Settings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("mode", s.mode).putFloat("reverbMix", s.reverbMix).putFloat("roomSize", s.roomSize).apply()
        applyToEngine(s)
    }

    fun applyToEngine(s: Settings) {
        NativeAudioBridge.setRecordingMode(s.mode)
        NativeAudioBridge.setRecordingReverb(s.reverbMix, s.roomSize)
    }

    fun applyToEngine(context: Context) = applyToEngine(load(context))
}

/** Chave rápida da cabine (aba Gravar): Áudio Puro | Áudio Mixado (+ Reverb e Sala quando mixado). */
@Composable
internal fun RecordCaptureModeKeys(isRecording: Boolean) {
    val context = LocalContext.current
    val initial = remember { StageRecPrefs.load(context) }
    var mode by remember { mutableIntStateOf(initial.mode) }
    var mix by remember { mutableFloatStateOf(initial.reverbMix) }
    var room by remember { mutableFloatStateOf(initial.roomSize) }
    fun commit() = StageRecPrefs.save(context, StageRecPrefs.Settings(mode, mix, room))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("ÁUDIO DA INTERFACE NO ARQUIVO (WAV E VÍDEO):", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleSwitchKey("Áudio Puro", active = mode == StageRecPrefs.MODE_PURE, ledColor = AccentGreen, enabled = !isRecording,
                onClick = { mode = StageRecPrefs.MODE_PURE; commit() }, modifier = Modifier.weight(1f))
            ConsoleSwitchKey("Áudio Mixado", active = mode == StageRecPrefs.MODE_MIXED, ledColor = AccentAmber, enabled = !isRecording,
                onClick = { mode = StageRecPrefs.MODE_MIXED; commit() }, modifier = Modifier.weight(1f))
        }
        Text(
            if (mode == StageRecPrefs.MODE_PURE) "Puro: o sinal da interface entra no arquivo sem nenhum processamento."
            else "Mixado: EQ e dinâmica do Mixer + Reverb/Sala + Limiter −1 dB, só no arquivo (o fone não muda).",
            color = TextSecondary, fontSize = 11.sp
        )
        if (mode == StageRecPrefs.MODE_MIXED) {
            @Composable
            fun knob(label: String, value: Float, onChange: (Float) -> Unit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$label ${String.format(Locale.US, "%.0f%%", value * 100)}", color = TextPrimary, fontSize = 12.sp,
                        modifier = Modifier.width(96.dp))
                    Slider(value = value, onValueChange = onChange, onValueChangeFinished = { commit() }, enabled = !isRecording,
                        colors = SliderDefaults.colors(thumbColor = AccentAmber, activeTrackColor = AccentAmber),
                        modifier = Modifier.weight(1f))
                }
            }
            knob("Reverb", mix) { mix = it }
            knob("Sala", room) { room = it }
        }
    }
}
