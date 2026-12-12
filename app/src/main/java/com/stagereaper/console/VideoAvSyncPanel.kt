package com.stagereaper.console

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/*
 * v7.3 (Aba Vídeo): ajuste fino "Sincronia Áudio/Vídeo (ms)" do MP4 — separado por entrada e FPS.
 * Composable próprio (estado próprio) para não crescer o VideoTabScreen (dívida congelada do dexdump).
 */

/** Rótulo da latência da aba Vídeo pela entrada ativa: microfone do aparelho × interface USB conectada. */
internal fun avLatencyLabel(route: AvRoute): String = if (route == AvRoute.USB) "Latência USB" else "Latência Mic"

/**
 * v7.3: entrada ativa (interface USB × microfone do aparelho), atualizada ao conectar/desconectar a interface
 * (AudioDeviceCallback), sem consultar a cada recomposição.
 */
@Composable
internal fun rememberInputRoute(): AvRoute {
    val context = LocalContext.current
    var route by remember { mutableStateOf(AvSyncPrefs.currentRoute(context)) }
    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) { route = AvSyncPrefs.currentRoute(context) }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) { route = AvSyncPrefs.currentRoute(context) }
        }
        am?.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        onDispose { am?.unregisterAudioDeviceCallback(cb) }
    }
    return route
}

/** Pílula do submenu de áudio: mostra o ajuste da entrada/FPS atuais e abre o painel. */
@Composable
internal fun VideoAvSyncPill(enabled: Boolean) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var stamp by remember { mutableIntStateOf(0) }
    val route = rememberInputRoute()
    val fps = remember(stamp, open) { StageVideoPrefs.loadFps(context, 60) }
    val ms = remember(stamp, open, route) { AvSyncPrefs.load(context, route, fps) }
    val label = "Sincronia A/V: " + avMsLabel(ms)
    val active = ms != AvSyncPrefs.defaultMs(route, fps)
    Surface(
        color = if (active) AccentAmber.copy(alpha = 0.22f) else Color(0xCC0D141B),
        shape = stageShape(8.dp),
        border = BorderStroke(1.dp, if (active) AccentAmber else BorderSubtle),
        modifier = Modifier.clickable(enabled = enabled) { open = true }
    ) {
        Text(label, color = TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
    }
    if (open) {
        VideoAvSyncDialog(route, fps, onDismiss = { open = false; stamp++ })
    }
}

internal fun avMsLabel(ms: Int): String = when {
    ms > 0 -> "+$ms ms"
    ms < 0 -> "$ms ms"
    else -> "0 ms"
}

@Composable
private fun VideoAvSyncDialog(currentRoute: AvRoute, currentFps: Int, onDismiss: () -> Unit) {
    var route by remember { mutableStateOf(currentRoute) }
    var fpsSlot by remember { mutableIntStateOf(AvSyncPrefs.fpsSlot(currentFps)) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle)) {
            Column(
                Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Sincronia Áudio/Vídeo (ms)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Vale só para o arquivo MP4. O retorno no fone continua sem atraso. Positivo atrasa o som " +
                        "(use quando você ouve o som antes de ver o movimento); negativo adianta.",
                    color = TextSecondary, fontSize = 12.sp
                )
                AvSlotSelector(route, fpsSlot, currentRoute, AvSyncPrefs.fpsSlot(currentFps),
                    onRoute = { route = it }, onFps = { fpsSlot = it })
                AvSyncEditor(route, fpsSlot)
                AvSyncLastRecording()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Fechar", color = AccentCyan) }
                }
            }
        }
    }
}

@Composable
private fun AvSlotSelector(
    route: AvRoute,
    fpsSlot: Int,
    liveRoute: AvRoute,
    liveFps: Int,
    onRoute: (AvRoute) -> Unit,
    onFps: (Int) -> Unit
) {
    val routes = AvRoute.entries
    StageSegmented(
        options = routes.map { if (it == liveRoute) it.label + " •" else it.label },
        selected = routes.indexOf(route),
        onSelect = { onRoute(routes[it]) },
        modifier = Modifier.fillMaxWidth(), fontSize = 12
    )
    val slots = listOf(30, 60)
    StageSegmented(
        options = slots.map { if (it == liveFps) "$it fps •" else "$it fps" },
        selected = slots.indexOf(fpsSlot),
        onSelect = { onFps(slots[it]) },
        modifier = Modifier.fillMaxWidth(), fontSize = 12
    )
    Text("• = entrada e FPS da próxima gravação", color = TextSecondary, fontSize = 11.sp)
}

/** Valor do slot escolhido: slider de 1 ms, −5/+5, Padrão. Salva a cada mudança. */
@Composable
private fun AvSyncEditor(route: AvRoute, fpsSlot: Int) {
    val context = LocalContext.current
    var ms by remember(route, fpsSlot) { mutableIntStateOf(AvSyncPrefs.load(context, route, fpsSlot)) }
    val set: (Int) -> Unit = { v ->
        ms = AvSyncPrefs.clamp(v)
        AvSyncPrefs.save(context, route, fpsSlot, ms)
    }
    val def = AvSyncPrefs.defaultMs(route, fpsSlot)
    Text(avMsLabel(ms), color = if (ms == def) TextPrimary else AccentAmber, fontSize = 28.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth())
    Slider(
        value = ms.toFloat(),
        onValueChange = { set(Math.round(it)) },
        valueRange = AvSyncPrefs.MIN_MS.toFloat()..AvSyncPrefs.MAX_MS.toFloat(),
        steps = AvSyncPrefs.MAX_MS - AvSyncPrefs.MIN_MS - 1,
        colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan),
        modifier = Modifier.fillMaxWidth()
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { set(ms - 5) }) { Text("−5 ms", color = AccentCyan, fontWeight = FontWeight.Bold) }
        TextButton(onClick = { set(ms - 1) }) { Text("−1", color = AccentCyan) }
        TextButton(onClick = { set(def) }) { Text("Padrão (${avMsLabel(def)})", color = AccentGreen) }
        TextButton(onClick = { set(ms + 1) }) { Text("+1", color = AccentCyan) }
        TextButton(onClick = { set(ms + 5) }) { Text("+5 ms", color = AccentCyan, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun AvSyncLastRecording() {
    val last = AvSyncDiagnostics.last
    val text = if (last.isBlank()) "Última gravação: nenhuma nesta sessão." else "Última gravação: $last"
    Text(text, color = TextSecondary, fontSize = 11.sp)
}
