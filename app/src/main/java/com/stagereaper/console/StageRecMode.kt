package com.stagereaper.console

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

/**
 * v7.8e — formato da gravação em 1 fileira: Estéreo | Mono e Áudio Puro | Áudio Mixado. Reverb e Sala só aparecem com o
 * Áudio Mixado ([RecBooth.showsReverb]); no Puro o bloco fica só com a fileira.
 */
@Composable
internal fun RecordFormatBlock(isRecording: Boolean, stereo: Boolean, onStereo: (Boolean) -> Unit) {
    val context = LocalContext.current
    val initial = remember { StageRecPrefs.load(context) }
    var mode by remember { mutableIntStateOf(initial.mode) }
    var mix by remember { mutableFloatStateOf(initial.reverbMix) }
    var room by remember { mutableFloatStateOf(initial.roomSize) }
    var help by remember { mutableStateOf(false) }
    fun commit() = StageRecPrefs.save(context, StageRecPrefs.Settings(mode, mix, room))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StageSegmented(listOf("Estéreo", "Mono"), if (stereo) 0 else 1, { onStereo(it == 0) }, Modifier.weight(0.8f), height = 40.dp,
                fontSize = 11, enabledAt = { !isRecording })
            StageSegmented(listOf("Áudio Puro", "Áudio Mixado"), if (RecBooth.showsReverb(mode)) 1 else 0,
                { mode = if (it == 1) StageRecPrefs.MODE_MIXED else StageRecPrefs.MODE_PURE; commit() }, Modifier.weight(1.2f),
                accent = AccentAmber, height = 40.dp, fontSize = 11, enabledAt = { !isRecording })
        }
        if (RecBooth.showsReverb(mode)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RecReverbKnob("Reverb", mix, !isRecording, { mix = it }, Modifier.weight(1f)) { commit() }
                MixedHelpButton { help = !help }
            }
            RecReverbKnob("Sala", room, !isRecording, { room = it }, Modifier.padding(end = MIXED_HELP_DP.dp)) { commit() }
            if (help) Text(RecBooth.MIXED_HELP, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}

private const val MIXED_HELP_DP = 40

@Composable
private fun MixedHelpButton(onClick: () -> Unit) {
    Box(Modifier.size(MIXED_HELP_DP.dp).clip(CircleShape).stagePress(onClick = onClick)
        .semantics { contentDescription = "O que entra no Áudio Mixado" }, contentAlignment = Alignment.Center) {
        Text("ⓘ", color = TextSecondary, fontSize = 16.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun RecReverbKnob(label: String, value: Float, enabled: Boolean, onChange: (Float) -> Unit, modifier: Modifier, onDone: () -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("$label ${String.format(Locale.US, "%.0f%%", value * 100)}", color = TextPrimary, fontSize = 12.sp, modifier = Modifier.width(96.dp))
        Slider(value = value, onValueChange = onChange, onValueChangeFinished = onDone, enabled = enabled,
            // gravando, o controle trava mas continua na cor do app (o cinza padrão do sistema destoava)
            colors = SliderDefaults.colors(thumbColor = AccentAmber, activeTrackColor = AccentAmber, inactiveTrackColor = BorderSubtle,
                disabledThumbColor = AccentAmber.copy(alpha = 0.55f), disabledActiveTrackColor = AccentAmber.copy(alpha = 0.45f),
                disabledInactiveTrackColor = BorderSubtle), modifier = Modifier.weight(1f))
    }
}
