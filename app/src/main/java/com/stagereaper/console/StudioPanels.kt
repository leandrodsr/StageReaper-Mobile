package com.stagereaper.console

import alphaTab.AlphaTabView
import alphaTab.LayoutMode
import alphaTab.PlayerMode
import alphaTab.ScrollMode
import alphaTab.Settings
import alphaTab.model.Score
import alphaTab.model.Track
import alphaTab.synth.IExternalMediaHandler
import alphaTab.synth.IExternalMediaSynthOutput
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import alphaTab.model.Color as AtColor


@Composable
internal fun StudioSyncPanel(
    stacked: Boolean,
    hasVs: Boolean,
    gridOk: Boolean,
    needsReview: Boolean,
    syncPoints: Int,
    barOffset: Int,
    fineOffsetMs: Int,
    onBarOffset: (Int) -> Unit,
    onFineOffset: (Int) -> Unit,
    onResetOffsets: () -> Unit,
    visualOffsetMs: Int,
    onVisualOffset: (Int) -> Unit,
    expanded: Boolean,
    onToggleExpanded: () -> Unit
) {
    val (statusText, statusColor) = when {
        !hasVs -> "Sem VS vinculado: o cursor fica parado" to AccentAmber
        !gridOk -> "Sem .beatmap confiável: cursor pelo andamento do arquivo" to AccentAmber
        needsReview -> "Sincronia pelo .beatmap ($syncPoints compassos) — revise o Tempo 1 no Palco" to AccentAmber
        else -> "Sincronia pelo .beatmap: $syncPoints compassos" to AccentGreen
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(stageShape(8.dp)).clickable(onClick = onToggleExpanded)
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(6.dp))
            Text(statusText, color = TextSecondary, fontSize = 11.sp, maxLines = 2, modifier = Modifier.weight(1f))
            if (!stacked) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Recolher ajustes de sincronia" else "Mostrar ajustes de sincronia",
                    tint = TextSecondary, modifier = Modifier.size(18.dp)
                )
            }
        }
        if (!expanded) return@Column
        // v7.3: é o DESLOCAMENTO da partitura em relação ao VS (a transcrição ajusta sozinha), não o compasso atual
        val barValue = StudioCategories.barOffsetLabel(barOffset)
        val reset: @Composable () -> Unit = {
            if (barOffset != 0 || fineOffsetMs != 0) {
                Text("Zerar", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(stageShape(8.dp)).clickable(onClick = onResetOffsets)
                        .padding(horizontal = 6.dp, vertical = 4.dp))
            }
        }
        val fineValue = if (fineOffsetMs > 0) "+$fineOffsetMs" else "$fineOffsetMs"
        val visualValue = if (visualOffsetMs > 0) "+$visualOffsetMs" else "$visualOffsetMs"
        // "Tela (ms)" = atraso visual deste aparelho (vale para todas as músicas); não confundir com o botão "Tela" do topo
        if (stacked) {
            StepperChip(label = "Deslocamento da partitura (compassos)", value = barValue, modifier = Modifier.fillMaxWidth(),
                onMinus = { onBarOffset(-1) }, onPlus = { onBarOffset(+1) })
            StepperChip(label = "Ajuste da música (ms)", value = fineValue, modifier = Modifier.fillMaxWidth(),
                onMinus = { onFineOffset(-10) }, onPlus = { onFineOffset(+10) })
            StepperChip(label = "Tela do aparelho (ms)", value = visualValue, modifier = Modifier.fillMaxWidth(),
                onMinus = { onVisualOffset(-5) }, onPlus = { onVisualOffset(+5) })
            Text("Deslocamento: quantos compassos a partitura começa antes (−) ou depois (+) do VS. O compasso atual " +
                "aparece no transporte, ao lado do tempo.", color = TextSecondary, fontSize = 10.sp)
            reset()
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                StepperChip(label = "Desloc. (comp.)", value = barValue, modifier = Modifier.weight(1f),
                    onMinus = { onBarOffset(-1) }, onPlus = { onBarOffset(+1) })
                StepperChip(label = "Ajuste (ms)", value = fineValue, modifier = Modifier.weight(1f),
                    onMinus = { onFineOffset(-10) }, onPlus = { onFineOffset(+10) })
                StepperChip(label = "Tela (ms)", value = visualValue, modifier = Modifier.weight(1f),
                    onMinus = { onVisualOffset(-5) }, onPlus = { onVisualOffset(+5) })
            }
            reset()
        }
    }
}

@Composable
internal fun StepperChip(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Rótulo em cima; "−  valor  +" numa única linha, com alvos de toque de 40 dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(stageShape(10.dp))
            .border(1.dp, BorderSubtle, stageShape(10.dp))
            .padding(horizontal = 2.dp, vertical = 2.dp)
    ) {
        Text(label, color = TextSecondary, fontSize = 10.sp, maxLines = 1, softWrap = false)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp, 34.dp).clip(stageShape(8.dp)).stagePress(onClick = onMinus)
            ) { Text("−", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            Text(
                value, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 36.dp)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp, 34.dp).clip(stageShape(8.dp)).stagePress(onClick = onPlus)
            ) { Text("+", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

@Composable
internal fun AlphaTabCredit() {
    Text(
        "Partitura renderizada com alphaTab (alphaTab.net · MPL-2.0)",
        color = TextSecondary.copy(alpha = 0.7f), fontSize = 9.sp
    )
}

/** Ganho por canal MIDI a partir do Solo/Mute das faixas (canal sem faixa fica em 1). */
internal fun studioChannelGains(score: Score, meta: StudioScoreMeta): FloatArray {
    val channels = ArrayList<List<Int>>()
    score.tracks.forEachIndexed { _, track ->
        val info = track.playbackInfo
        channels.add(listOf(info.primaryChannel.toInt(), info.secondaryChannel.toInt()))
    }
    return StudioMixer.channelGains(channels, meta)
}


/** v7.3 — mixer por pista (Kotlin puro): canais MIDI de cada faixa + Mute/Solo/volume → ganho dos 16 canais do synth. */
internal object StudioMixer {
    /** Canal compartilhado por duas faixas soa com o MAIOR volume entre as faixas audíveis dele. */
    fun channelGains(trackChannels: List<List<Int>>, meta: StudioScoreMeta): FloatArray {
        val gains = FloatArray(16) { 1f }
        val used = BooleanArray(16)
        val level = FloatArray(16)
        trackChannels.forEachIndexed { idx, chans ->
            for (ch in chans) {
                if (ch !in 0..15) continue
                used[ch] = true
                if (meta.isTrackAudible(idx)) level[ch] = maxOf(level[ch], meta.trackVolume(idx))
            }
        }
        for (ch in 0 until 16) if (used[ch]) gains[ch] = level[ch]
        return gains
    }

    /** Fader: fração da trilha → valor, com trava magnética em 100% (±4%). */
    const val MAGNET = 0.04f
    fun fromFraction(fraction: Float, max: Float): Float = magnet((fraction.coerceIn(0f, 1f) * max))
    fun magnet(v: Float): Float = if (kotlin.math.abs(v - 1f) <= MAGNET) 1f else v
    fun percent(v: Float): String = "${(v * 100f).roundToInt()}%"
}

internal data class InstrumentLabel(val icon: String, val name: String)

internal fun instrumentOf(track: Track): InstrumentLabel {
    val percussion = runCatching { track.staves.length > 0.0 && track.staves[0].isPercussion }.getOrDefault(false)
    if (percussion) return InstrumentLabel("🥁", "Bateria")
    return when (track.playbackInfo.program.toInt()) {
        in 0..7 -> InstrumentLabel("🎹", "Piano")
        in 8..23 -> InstrumentLabel("🎹", "Teclas")
        in 24..31 -> InstrumentLabel("🎸", "Guitarra")
        in 32..39 -> InstrumentLabel("🎸", "Baixo")
        in 40..51 -> InstrumentLabel("🎻", "Cordas")
        in 52..55 -> InstrumentLabel("🎤", "Voz")
        in 56..63 -> InstrumentLabel("🎺", "Metais")
        in 64..79 -> InstrumentLabel("🎷", "Sopros")
        else -> InstrumentLabel("🎵", "Instrumento")
    }
}

@Composable
internal fun StudioPracticeBar(
    stacked: Boolean,
    /** v7.3: a velocidade vai numa chave deslizante própria na gaveta Tempo & Loop. */
    showSpeed: Boolean = true,
    speed: StudioSpeed,
    onSpeed: (StudioSpeed) -> Unit,
    loopState: StudioLoopState,
    hasBars: Boolean,
    loopStartNumber: Int,
    loopEndNumber: Int,
    onToggleLoop: () -> Unit,
    onLoopStart: (Int) -> Unit,
    onLoopEnd: (Int) -> Unit
) {
    val speedRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.clip(stageShape(12.dp)).background(BgDark).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            StudioSpeed.entries.forEach { s ->
                val selected = s == speed
                Text(
                    s.label,
                    color = if (selected) Color.Black else TextPrimary,
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    modifier = Modifier
                        .clip(stageShape(10.dp))
                        .background(if (selected) AccentGreen else Color.Transparent)
                        .clickable { onSpeed(s) }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
    val loopToggle: @Composable () -> Unit = {
        // Três estados com "LED": apagado → A marcado (âmbar) → A–B ativo (verde aceso)
        val (bg, label) = when (loopState) {
            StudioLoopState.OFF -> BgDark to "Loop A–B"
            StudioLoopState.A_SET -> LedAmber to "A: c.$loopStartNumber · toque p/ B"
            StudioLoopState.ACTIVE -> LedGreen to "A–B c.$loopStartNumber–$loopEndNumber"
        }
        val lit = loopState != StudioLoopState.OFF
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(stageShape(10.dp))
                .background(bg)
                .border(if (lit) 2.dp else 1.dp, if (lit) Color.White.copy(alpha = 0.85f) else BorderSubtle, stageShape(10.dp))
                .clickable(enabled = hasBars, onClick = onToggleLoop)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (lit) Color.White else TextSecondary.copy(alpha = 0.4f)))
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Default.Repeat, contentDescription = "Loop A–B", tint = if (lit) Color.Black else TextPrimary,
                modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = if (lit) Color.Black else TextPrimary,
                fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
    val loopRange: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            StepperChip(label = "Início", value = "c.$loopStartNumber", onMinus = { onLoopStart(-1) }, onPlus = { onLoopStart(+1) })
            StepperChip(label = "Fim", value = "c.$loopEndNumber", onMinus = { onLoopEnd(-1) }, onPlus = { onLoopEnd(+1) })
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (stacked || !showSpeed) {
            if (showSpeed) speedRow()
            loopToggle()
            if (loopState == StudioLoopState.ACTIVE) loopRange()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                speedRow()
                Spacer(Modifier.weight(1f))
                loopToggle()
            }
            if (loopState == StudioLoopState.ACTIVE) loopRange()
        }
    }
}

@Composable
internal fun StudioEmptyState(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {},
    tertiaryLabel: String? = null,
    onTertiary: () -> Unit = {}
) {
    // Rolagem: em retrato e em paisagem todos os botões continuam alcançáveis (nada some fora da tela)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(color = CardDark, shape = stageShape(18.dp), border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.widthIn(max = 560.dp)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(22.dp)
            ) {
                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(40.dp))
                Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(message, color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                    shape = stageShape(10.dp)
                ) { Text(actionLabel, fontWeight = FontWeight.Bold) }
                if (secondaryLabel != null) {
                    Button(
                        onClick = onSecondary,
                        colors = ButtonDefaults.buttonColors(containerColor = BgDark, contentColor = AccentCyan),
                        shape = stageShape(10.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(secondaryLabel, fontWeight = FontWeight.Bold)
                    }
                }
                if (tertiaryLabel != null) {
                    Button(
                        onClick = onTertiary,
                        colors = ButtonDefaults.buttonColors(containerColor = BgDark, contentColor = AccentGreen),
                        shape = stageShape(10.dp)
                    ) { Text(tertiaryLabel, fontWeight = FontWeight.Bold) }
                }
                AlphaTabCredit()
            }
        }
    }
}



/** Cores "LED" (acesas) dos botões de estado do Estúdio — fixas, para ficarem vivas em qualquer skin. */
internal val LedAmber = Color(0xFFFFC107)
internal val LedRed = Color(0xFFFF453A)
internal val LedGreen = Color(0xFF30D158)

/** Loop A–B em três toques: marca A no compasso atual, marca B, desliga. */
internal enum class StudioLoopState { OFF, A_SET, ACTIVE }

/** v7.4: SoundFonts opcionais (Release soundfonts-v1/v2): baixar uma vez, usar, apagar. */
@Composable
internal fun StudioSoundFontPacks(onSoundFontChanged: (String) -> Unit, onDefaultSoundFont: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember { SoundFontPacksState() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // v6.1: selo do perfil de desempenho com o SoundFont sugerido; toque alterna o perfil
        val tier = if (st.perfStamp >= 0) DevicePerformanceProfile.active else PerfTier.ESTUDIO_HD
        PerfBadge(
            text = "Perfil: " + DevicePerformanceProfile.badge(context),
            hint = "SoundFont sugerido: " + (tier.suggestedSoundFont?.label ?: "Padrão") + " · toque para alternar",
            onClick = { DevicePerformanceProfile.cycle(context); st.perfStamp++ }
        )
        StudioSoundFontStore.Pack.entries.forEach { pack ->
            SoundFontPackRow(pack, tier, st, onDownload = {
                st.begin(pack)
                scope.launch {
                    val r = StudioSoundFontStore.download(context, pack) { done, total -> st.progress = SoundFontPacksState.fraction(done, total) }
                    val failure = r.exceptionOrNull()
                    val loaded = if (failure != null) Result.failure(failure)
                    else withContext(Dispatchers.IO) { StudioNativeBridge.useSoundFontPack(context, pack) }
                    loaded.onSuccess(onSoundFontChanged)
                    st.end(loaded.exceptionOrNull()?.message)
                }
            }, onUse = {
                st.begin(pack)
                scope.launch {
                    val r = withContext(Dispatchers.IO) { StudioNativeBridge.useSoundFontPack(context, pack) }
                    r.onSuccess(onSoundFontChanged)
                    st.end(r.exceptionOrNull()?.message)
                }
            }, onDelete = { active ->
                StudioSoundFontStore.delete(context, pack)
                if (active) onDefaultSoundFont()
                st.version++
            })
        }
        st.message?.let { Text(it, color = LedRed, fontSize = 11.sp) }
    }
}

/** v7.3: estado do Banco de SoundFonts (fora do composable — método curto no DEX). */
internal class SoundFontPacksState {
    var version by mutableIntStateOf(0)
    var busy by mutableStateOf<StudioSoundFontStore.Pack?>(null)
    var progress by mutableFloatStateOf(0f)
    var message by mutableStateOf<String?>(null)
    var perfStamp by mutableIntStateOf(0)

    fun begin(pack: StudioSoundFontStore.Pack) {
        busy = pack
        message = null
        progress = 0f
    }

    fun end(error: String?) {
        message = error
        busy = null
        version++
    }

    companion object {
        /** v7.3 (auditoria): servidor sem Content-Length (total ≤ 0) não vira NaN/∞ na barra. */
        fun fraction(done: Long, total: Long): Float =
            if (total <= 0L) 0f else (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
    }
}

@Composable
private fun SoundFontPackRow(
    pack: StudioSoundFontStore.Pack,
    tier: PerfTier,
    st: SoundFontPacksState,
    onDownload: () -> Unit,
    onUse: () -> Unit,
    onDelete: (active: Boolean) -> Unit
) {
    val context = LocalContext.current
    val installed = st.version >= 0 && StudioSoundFontStore.isInstalled(context, pack)
    val suggested = pack == tier.suggestedSoundFont
    val active = installed && StudioSoundFontStore.selected(context) == pack
    val busy = st.busy
    val title = pack.label + (if (active) " ✓" else "") + (if (suggested) " · sugerido" else "")
    val titleColor = if (active) AccentGreen else TextPrimary
    val heavy = pack.ramMb > 400 && tier == PerfTier.LEVE
    val rowModifier = Modifier.fillMaxWidth().clip(stageShape(10.dp)).background(BgDark).padding(horizontal = 8.dp, vertical = 4.dp)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = rowModifier) {
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pack.sizeLabel + " · " + pack.description, color = TextSecondary, fontSize = 10.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            // v6.4: bancos grandes (MuseScore General, FatBoy) avisam no perfil Leve
            if (heavy) Text("Pesado para o perfil Leve (~${pack.ramMb} MB de RAM)", color = LedRed, fontSize = 10.sp, maxLines = 1)
            if (busy == pack) LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth(), color = AccentCyan)
        }
        when {
            busy != null -> Unit
            !installed -> TextButton(onClick = onDownload) { Text("Baixar", color = AccentCyan, fontSize = 12.sp) }
            !active -> TextButton(onClick = onUse) { Text("Usar", color = AccentGreen, fontSize = 12.sp) }
            else -> Unit
        }
        if (installed && busy == null) {
            TextButton(onClick = { onDelete(active) }) { Text("Apagar", color = LedRed, fontSize = 12.sp) }
        }
    }
}
