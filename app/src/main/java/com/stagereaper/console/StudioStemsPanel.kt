package com.stagereaper.console

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt

/** Estado da geração dos stems mostrado no painel. */
class StudioStemsUi(
    val names: List<String>?,          // null = ainda não gerados para este VS
    val generating: Boolean,
    val progress: Float,
    val phase: String,
    val error: String?,
    val packs: List<StudioModelStore.Pack>,   // pacotes HTDemucs instalados
    val estimateMb: (StudioModelStore.Pack) -> Long,
    val clipped: Long = 0
)

/**
 * v7.2.1 — Mixer de stems: Volume 0–150%, Mute e Solo por stem, no mesmo playhead do VS. Com tudo a 100% o motor toca
 * o VS original (bit-exato); soft-limiter −1,0 dBFS na mistura.
 */
@Composable
fun StudioStemsDialog(
    ui: StudioStemsUi,
    enabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    mix: StudioStems.Mix,
    onMix: (StudioStems.Mix) -> Unit,
    onGenerate: (StudioModelStore.Pack) -> Unit,
    onCancelGenerate: () -> Unit,
    onDeleteSongStems: () -> Unit,
    onDismiss: () -> Unit,
    /** v7.2.2: chave A/B (stem da pista × synth da TAB). */
    abSide: StudyTools.AbSide = StudyTools.AbSide.OFF,
    abStemLabel: String? = null,
    abAvailable: Boolean = false,
    onAbSide: (StudyTools.AbSide) -> Unit = {}
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(18.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mixer de stems", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                val names = ui.names
                when {
                    ui.generating -> {
                        Text(ui.phase.ifBlank { "Separando…" }, color = TextSecondary, fontSize = 13.sp)
                        LinearProgressIndicator(progress = { ui.progress.coerceIn(0f, 1f) }, color = AccentCyan,
                            modifier = Modifier.fillMaxWidth())
                        Text("Mantenha o Estúdio aberto até terminar. Sair da aba cancela a geração.",
                            color = TextSecondary, fontSize = 11.sp)
                        TextButton(onClick = onCancelGenerate, modifier = Modifier.align(Alignment.End)) {
                            Text("Cancelar", color = LedRed)
                        }
                    }
                    names == null -> {
                        Text(
                            "Os stems de reprodução (Bateria, Baixo, Voz, Outros… em 48 kHz, no tempo do VS) são gerados uma vez " +
                                "por música pelo separador neural e ficam guardados no aparelho. A soma de todos a 100% é o VS original.",
                            color = TextSecondary, fontSize = 12.sp
                        )
                        ui.error?.let { Text(it, color = LedRed, fontSize = 12.sp) }
                        if (ui.packs.isEmpty()) {
                            Text("Baixe o Pacote Rápido (4 stems) ou o Estúdio HD (6 stems) em Transcrever áudio → Separador neural.",
                                color = AccentAmber, fontSize = 12.sp)
                        }
                        ui.packs.forEach { pack ->
                            StagePrimaryButton(
                                text = "Gerar ${pack.sources.size} stems · ~${ui.estimateMb(pack)} MB",
                                onClick = { onGenerate(pack) },
                                modifier = Modifier.fillMaxWidth(),
                                busy = ui.generating,
                                color = AccentCyan
                            )
                        }
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (enabled) "Tocando os stems" else "Tocando o VS original", color = TextPrimary, fontSize = 14.sp,
                                modifier = Modifier.weight(1f))
                            Switch(checked = enabled, onCheckedChange = onEnabled,
                                colors = SwitchDefaults.colors(checkedTrackColor = AccentCyan))
                        }
                        names.forEachIndexed { i, name ->
                            StemRow(
                                label = StudioStems.label(name),
                                gain = mix.gains[i],
                                mute = mix.mute[i],
                                solo = mix.solo[i],
                                active = enabled,
                                onGain = { g -> onMix(mix.copy().also { it.gains[i] = g }) },
                                onMute = { onMix(mix.copy().also { it.mute[i] = !it.mute[i] }) },
                                onSolo = { onMix(mix.copy().also { it.solo[i] = !it.solo[i] }) }
                            )
                        }
                        Text(
                            if (mix.isUnity) "Tudo a 100%: o som é o VS original, sem nenhuma alteração."
                            else "Mistura alterada · limitador de segurança em −1,0 dBFS.",
                            color = TextSecondary, fontSize = 11.sp
                        )
                        if (abAvailable) {
                            Text("Comparar a transcrição (A/B)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                StudyTools.AbSide.entries.forEach { side ->
                                    val on = side == abSide
                                    val text = when (side) {
                                        StudyTools.AbSide.OFF -> "Desl."
                                        StudyTools.AbSide.STEM -> "A · ${abStemLabel ?: "Stem"}"
                                        StudyTools.AbSide.SYNTH -> "B · Synth"
                                    }
                                    Box(
                                        Modifier.weight(1f).height(48.dp).clip(stageShape(10.dp))
                                            .background(if (on) AccentCyan else BgDark).clickable { onAbSide(side) },
                                        contentAlignment = Alignment.Center
                                    ) { Text(text, color = if (on) Color.Black else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                                }
                            }
                        }
                        if (ui.clipped > 0) Text("Aviso: ${ui.clipped} amostras de \"Outros\" saturaram na montagem.",
                            color = AccentAmber, fontSize = 11.sp)
                        TextButton(onClick = { onMix(StudioStems.Mix.unity(names.size)) }, modifier = Modifier.align(Alignment.End)) {
                            Text("Zerar (100%)", color = AccentCyan, fontSize = 12.sp)
                        }
                        // v7.2.3: ação destrutiva afastada das principais, contorno vermelho + confirmação
                        Spacer(Modifier.height(8.dp))
                        StageDangerButton(
                            text = "Apagar stems desta música",
                            confirmTitle = "Apagar os stems desta música?",
                            confirmText = "O VS, a partitura e a mistura salva não mudam; os stems podem ser gerados de novo.",
                            onConfirm = onDeleteSongStems
                        )
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Fechar", color = TextSecondary) }
            }
        }
    }
}

@Composable
private fun StemRow(
    label: String, gain: Float, mute: Boolean, solo: Boolean, active: Boolean,
    onGain: (Float) -> Unit, onMute: () -> Unit, onSolo: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = if (active) TextPrimary else TextSecondary, fontSize = 13.sp, modifier = Modifier.width(66.dp))
        Slider(
            value = gain,
            onValueChange = { onGain(StudioStems.snapGain(it)) },
            valueRange = 0f..StudioStems.Mix.MAX_GAIN,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
        )
        Text("${(gain * 100).roundToInt()}%", color = TextPrimary, fontSize = 12.sp, textAlign = TextAlign.End,
            modifier = Modifier.width(40.dp))
        ToggleSquare("M", mute, LedRed, onMute)
        ToggleSquare("S", solo, AccentAmber, onSolo)
    }
}

@Composable
private fun ToggleSquare(text: String, on: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(stageShape(10.dp)).background(if (on) color else BgDark).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (on) Color.Black else TextSecondary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

/** v7.2.1 — Perfil: espaço dos stems de reprodução + "Limpar cache de stems". */
@Composable
fun StemsCacheCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var bytes by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(-1L) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { StudioStems.cacheBytes(context) }
    }
    Surface(shape = stageShape(10.dp), color = CardElevated, border = BorderStroke(1.dp, BorderSubtle)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Stems do Estúdio (mixer)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(
                when {
                    bytes < 0 -> "Calculando…"
                    bytes == 0L -> "Nenhum stem guardado."
                    else -> "${bytes / 1_048_576} MB em stems. São gerados de novo quando você abrir o mixer da música."
                },
                color = TextSecondary, fontSize = 11.sp
            )
            if (bytes > 0) {
                StageDangerButton(
                    text = "Limpar cache de stems",
                    confirmTitle = "Limpar cache de stems?",
                    confirmText = "Apaga só os stems de reprodução (${bytes / 1_048_576} MB). VS, gravações, partituras e transcrições não mudam.",
                    confirmLabel = "Limpar",
                    onConfirm = {
                        StudioNativeBridge.stemsClear()
                        scope.launch {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { StudioStems.clearAll(context) }
                            bytes = 0L
                        }
                    }
                )
            }
        }
    }
}
