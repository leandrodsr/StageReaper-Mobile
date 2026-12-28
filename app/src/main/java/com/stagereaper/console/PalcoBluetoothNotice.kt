package com.stagereaper.console

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** v7.8b-1 — aviso discreto de atraso com a saída em Bluetooth. Só informa: não troca a rota nem mexe no áudio. */
internal object BluetoothNotice {
    const val TEXT = "Saída Bluetooth: atraso alto"

    /** O motor reabre o stream uns 350 ms depois da troca de aparelho; ler antes traria a rota antiga. */
    const val SETTLE_MS = 1200L

    /** Aparelho cujo aviso foi dispensado com um toque (vale até ele sair da rota). */
    var dismissedId by mutableStateOf<Int?>(null)

    /** Aparelho Bluetooth na saída ativa, ou null. A rota vem do stream de saída, como no [MetronomePerf]. */
    fun activeDevice(context: Context): Int? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val streamDevice = NativeAudioBridge.getOutputStreamStats()?.get(8) ?: 0
        return MetronomePerf.outputDevice(am, streamDevice)?.takeIf { MetronomePerf.isBluetooth(it.type) }?.id
    }

    /** Novo valor de [dismissedId] quando a rota passa a ser [active]. */
    fun dismissedAfter(active: Int?, dismissed: Int?): Int? = dismissed?.takeIf { it == active }

    fun visible(active: Int?, dismissed: Int?): Boolean = active != null && active != dismissed
}

/** Sem laço de leitura: só consulta a rota quando um aparelho entra ou sai e quando o som começa ou para. */
@Composable
internal fun PalcoBluetoothNotice(playing: Boolean) {
    val context = LocalContext.current.applicationContext
    var changes by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { changes++ }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { changes++ }
        }
        am?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { am?.unregisterAudioDeviceCallback(callback) }
    }
    LaunchedEffect(changes, playing) {
        delay(BluetoothNotice.SETTLE_MS)
        val now = withContext(Dispatchers.Default) { BluetoothNotice.activeDevice(context) }
        active = now
        BluetoothNotice.dismissedId = BluetoothNotice.dismissedAfter(now, BluetoothNotice.dismissedId)
    }
    if (!BluetoothNotice.visible(active, BluetoothNotice.dismissedId)) return
    Row(
        Modifier.fillMaxWidth().background(AccentAmber.copy(alpha = 0.14f))
            .clickable(onClickLabel = "Dispensar aviso") { BluetoothNotice.dismissedId = active }
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            BluetoothNotice.TEXT, color = AccentAmber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        Text("✕", color = AccentAmber, fontSize = 11.sp, maxLines = 1)
    }
}
