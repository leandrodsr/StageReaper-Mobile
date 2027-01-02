package com.stagereaper.console

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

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

/** Formato da gravação: modo, Reverb/Sala e a gaveta FX. Grava e aplica no motor ao mudar. */
@Stable
internal class RecFormatState(private val context: Context) {
    private val initial = StageRecPrefs.load(context)
    var mode by mutableIntStateOf(initial.mode)
        private set
    var mix by mutableFloatStateOf(initial.reverbMix)
    var room by mutableFloatStateOf(initial.roomSize)
    var open by mutableStateOf(false)
    val mixed: Boolean get() = RecBooth.showsReverb(mode)

    fun commit() = StageRecPrefs.save(context, StageRecPrefs.Settings(mode, mix, room))

    fun select(next: Int) {
        mode = next
        commit()
    }
}

/**
 * v7.8c-ui — Estéreo | Mono e Puro | Mixado numa linha. Reverb e Sala ficam atrás do "FX": em pé numa linha embaixo, deitado no
 * fim desta. No Puro o FX não age ([RecBooth.showsReverb]) e aparece apagado, no mesmo lugar.
 */
@Composable
internal fun RecFormatRow(f: RecFormatState, isRecording: Boolean, stereo: Boolean, compact: Boolean, onStereo: (Boolean) -> Unit) {
    val h = RecBooth.formatDp(compact).dp
    Column(verticalArrangement = Arrangement.spacedBy(RecBooth.gapDp(compact).dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StageSegmented(if (compact) listOf("ST", "MN") else listOf("Estéreo", "Mono"), if (stereo) 0 else 1, { onStereo(it == 0) },
                Modifier.weight(if (compact) 0.8f else 1f), accent = RecPalette.cyan, height = h, fontSize = 11, enabledAt = { !isRecording })
            StageSegmented(listOf("Puro", if (compact) "Mix" else "Mixado"), if (f.mixed) 1 else 0,
                { f.select(if (it == 1) StageRecPrefs.MODE_MIXED else StageRecPrefs.MODE_PURE) }, Modifier.weight(1f),
                accent = RecPalette.cyan, height = h, fontSize = 11, enabledAt = { !isRecording })
            if (compact) RecFxChip(f, "FX", Modifier.width(64.dp).height(h))
        }
        if (!compact) RecFxChip(f, RecBooth.fxLabel(f.mixed, f.mix, f.room), Modifier.fillMaxWidth().height(RecBooth.FX_DP.dp))
    }
}

/** "FX: Rev 15% • Sala 13% ▾": abre e fecha os dois controles. */
@Composable
private fun RecFxChip(f: RecFormatState, label: String, modifier: Modifier) {
    val open = f.open && f.mixed
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(200), label = "fx_seta")
    val color = if (!f.mixed) TextSecondary.copy(alpha = 0.55f) else if (open) RecPalette.cyan else RecPalette.ICE
    Row(modifier.clip(stageShape(12.dp)).background(RecPalette.bg).stagePress(enabled = f.mixed) { f.open = !f.open }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        Text(label, color = color, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = TabularNums)
        if (f.mixed) Text("▾", color = color, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** Em pé: os dois controles e a explicação, embaixo da linha do FX. */
@Composable
internal fun RecFxDrawer(f: RecFormatState, isRecording: Boolean) {
    var help by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RecFxSliders(f, isRecording, Modifier.weight(1f))
            MixedHelpButton { help = !help }
        }
        if (help) Text(RecBooth.MIXED_HELP, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

/** Deitado: ocupa o lugar da linha FONTES enquanto está aberta, e a cabine não cresce. */
@Composable
internal fun RecFxRow(f: RecFormatState, isRecording: Boolean) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().height(RecBooth.sourcesDp(true).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RecFxSliders(f, isRecording, Modifier.weight(1f))
        MixedHelpButton { Toast.makeText(context, RecBooth.MIXED_HELP, Toast.LENGTH_LONG).show() }
    }
}

@Composable
private fun RecFxSliders(f: RecFormatState, isRecording: Boolean, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RecMiniSlider("Rev", "Reverb", f.mix, !isRecording, { f.mix = it }, { f.commit() }, Modifier.weight(1f))
        RecMiniSlider("Sala", "Sala", f.room, !isRecording, { f.room = it }, { f.commit() }, Modifier.weight(1f))
    }
}

@Composable
private fun MixedHelpButton(onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).stagePress(onClick = onClick)
        .semantics { contentDescription = "O que entra no Áudio Mixado" }, contentAlignment = Alignment.Center) {
        Text("ⓘ", color = RecPalette.ICE, fontSize = 16.sp, lineHeight = 20.sp)
    }
}

/** Controle fino: rótulo em cima, trilho embaixo; arrasta e aceita toque. Gravando ele trava, mas a cor continua a mesma. */
@Composable
private fun RecMiniSlider(label: String, name: String, value: Float, enabled: Boolean, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val input = if (!enabled) Modifier else Modifier
        .pointerInput(Unit) { detectTapGestures { change(RecBooth.sliderAt(it.x, size.width.toFloat())); done() } }
        .pointerInput(Unit) { detectHorizontalDragGestures(onDragEnd = { done() }) { p, _ -> change(RecBooth.sliderAt(p.position.x, size.width.toFloat())) } }
    Column(modifier.height(40.dp).then(input).semantics {
        contentDescription = name
        progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
        if (enabled) setProgress { change(it.coerceIn(0f, 1f)); done(); true }
    }, verticalArrangement = Arrangement.Center) {
        Text("$label ${RecBooth.percent(value)}", color = RecPalette.ICE, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
            style = TabularNums)
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val r = 7.dp.toPx()
            val x = r + (size.width - 2 * r) * value
            val y = size.height / 2f
            drawLine(RecPalette.line, Offset(r, y), Offset(size.width - r, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(RecPalette.cyan, Offset(r, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
            drawCircle(RecPalette.cyan, r, Offset(x, y))
        }
    }
}
