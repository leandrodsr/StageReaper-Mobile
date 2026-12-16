package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

/** v7.5 — estado do metrônomo lido pelo painel (montado no PalcoTab, sem inflar o método dele). */
internal class MetronomeUi(
    val autoSync: Boolean,
    val detectedBpm: Float,
    val detectedBeatCounter: Int,
    val playing: Boolean,
    val bpm: Float,
    val timeSigNum: Int,
    val timeSigDen: Int,
    val accentFirstBeat: Boolean,
    val currentBeat: Int,
    val clickVolume: Float,
    val clickRouting: Int,
    val clickSubdivision: Int,
    val autoSyncBandMode: Int,
    val vsPlaying: Boolean
)

internal class MetronomeActions(
    val onToggleAutoSync: () -> Unit,
    val onToggleMetronome: () -> Unit,
    val onToggleAccent: () -> Unit,
    val onChangeBpm: (Float) -> Unit,
    val onManualLock: () -> Unit,
    val onChangeTimeSig: (Int, Int) -> Unit,
    val onChangeClickVolume: (Float) -> Unit,
    val onChangeClickRouting: (Int) -> Unit,
    val onChangeClickSubdivision: (Int) -> Unit,
    val onChangeAutoSyncBand: (Int) -> Unit
)

/** Compasso que o clique está tocando agora: o do mapa do VS (12/8 por seção) ou o do metrônomo. */
internal class LiveMeter(val num: Int, val den: Int, val dotted: Boolean, val fromMap: Boolean)

/**
 * V7.5 — compasso vivo do visor de LEDs (antes dentro do painel do metrônomo): com o VS tocando segue o mapa (Virada
 * Composta: 12/8/6/8 em grupos de 3 ou o 4/4 da faixa); parado, o compasso do metrônomo.
 */
@Composable
internal fun rememberLiveMeter(ui: MetronomeUi): LiveMeter {
    var live by remember { mutableStateOf(LiveMeter(ui.timeSigNum, ui.timeSigDen, false, false)) }
    LaunchedEffect(ui.vsPlaying, ui.timeSigNum, ui.timeSigDen) {
        while (true) {
            live = if (ui.vsPlaying && NativeAudioBridge.isVsBeatMapReady()) {
                val m = CompoundTurn.ledMeter(NativeAudioBridge.getCompoundSectionState(),
                    NativeAudioBridge.getDetectedTimeSigNumerator().coerceIn(1, 16), NativeAudioBridge.getDetectedTimeSigDenominator(),
                    NativeAudioBridge.getSixEightFeelMode() == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED)
                LiveMeter(m.num, m.den, m.dotted, true)
            } else {
                LiveMeter(ui.timeSigNum, ui.timeSigDen, NativeAudioBridge.getSixEightFeelMode() == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED, false)
            }
            delay(120L)
        }
    }
    return live
}

/** BPM inteiro mostra sem casa decimal. */
internal fun bpmIsWhole(v: Float): Boolean = kotlin.math.abs(v - Math.round(v)) < 0.05f

/** Diálogo de BPM exato (vírgula ou ponto; 30–300). Usado pelo metrônomo e pelo MAPA DO VS. */
@Composable
internal fun BpmEntryDialog(initial: Double, title: String, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by remember { mutableStateOf(String.format(Locale.US, "%.1f", initial)) }
    val parsed = StageMapEdit.parseBpm(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text(title, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = { text = it.take(7) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = TabularNums.copy(fontSize = 22.sp, color = TextPrimary, fontWeight = FontWeight.Bold),
                    label = { Text("BPM (30–300)", fontSize = 12.sp) }
                )
                Text(if (parsed == null) "Digite um número entre 30 e 300 (ex.: 146.0)." else
                    "Trava o andamento em ${StageMapEditText.trimBpm(parsed)} e desliga o Auto-Sync.",
                    color = if (parsed == null) AccentAmber else TextSecondary, fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onConfirm) }, enabled = parsed != null) {
                Text("Aplicar", color = if (parsed != null) AccentGreen else TextSecondary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextSecondary) } }
    )
}

