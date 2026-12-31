package com.stagereaper.console

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * v6.3 — Monitor de hardware estilo MSI Afterburner (cápsula no topo da UI, ligada/desligada no Perfil).
 *
 * Desligado = nenhuma coroutine, nenhum arquivo lido (0% de CPU). Ligado = uma leitura a cada 1,5 s, só com o app em
 * primeiro plano:
 *  • RAM real do processo: RSS de `/proc/self/statm` (inclui a memória nativa do Oboe e do ONNX Runtime, não só a JVM)
 *    contra RAM total/livre do sistema ([ActivityManager.MemoryInfo]);
 *  • CPU do app: delta de utime+stime de `/proc/self/stat` ÷ tempo de parede ÷ núcleos (sem `/proc/stat`, que o
 *    Android bloqueia para apps desde o 8.0);
 *  • temperatura da bateria ([BatteryManager.EXTRA_TEMPERATURE], décimos de °C).
 */
object HardwareTelemetryMonitor {
    const val INTERVAL_MS = 1500L
    /** Acima disso (CPU do app ou RAM do sistema em uso) a cápsula fica vermelha. */
    const val ALERT_PCT = 85.0
    private const val PREFS = "stagereaper_hud"
    private const val KEY_ON = "enabled"

    data class Sample(
        val rssBytes: Long,
        val totalRamBytes: Long,
        val availRamBytes: Long,
        val cpuPct: Double?,
        val tempC: Double?,
        val cores: Int
    ) {
        val systemUsedPct: Double get() = if (totalRamBytes > 0) 100.0 * (totalRamBytes - availRamBytes) / totalRamBytes else 0.0
        val alert: Boolean get() = (cpuPct ?: 0.0) > ALERT_PCT || systemUsedPct > ALERT_PCT
    }

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled
    private val _sample = MutableStateFlow<Sample?>(null)
    val sample: StateFlow<Sample?> = _sample

    fun init(context: Context) {
        _enabled.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)
        HudPlacement.init(context)
    }

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        _enabled.value = on
        if (!on) _sample.value = null
    }

    /** v7.1.9 (M1): modo seguro depois de uma queda — desliga só nesta sessão, sem mudar a preferência salva. */
    fun suspendForSession() {
        _enabled.value = false
        _sample.value = null
    }

    // ---------- parsers puros (testados na JVM) ----------

    /** `/proc/self/statm`: "size resident shared …" em páginas → RSS em bytes. */
    fun parseStatmRss(statm: String, pageSize: Long): Long? =
        statm.trim().split(Regex("\\s+")).getOrNull(1)?.toLongOrNull()?.let { it * pageSize }

    /**
     * `/proc/self/stat`: utime (campo 14) + stime (campo 15) em ticks. O nome do processo (campo 2) vem entre
     * parênteses e pode ter espaços, então a contagem começa depois do último ')'.
     */
    fun parseStatCpuTicks(stat: String): Long? {
        val tail = stat.substringAfterLast(')', "").trim()
        if (tail.isEmpty()) return null
        val f = tail.split(Regex("\\s+"))
        // f[0] = estado (campo 3) → utime = campo 14 = f[11], stime = campo 15 = f[12]
        val u = f.getOrNull(11)?.toLongOrNull() ?: return null
        val s = f.getOrNull(12)?.toLongOrNull() ?: return null
        return u + s
    }

    /** % de CPU do app em relação ao aparelho inteiro (100% = todos os núcleos ocupados). */
    fun cpuPercent(deltaTicks: Long, ticksPerSec: Long, wallMs: Long, cores: Int): Double {
        if (wallMs <= 0 || ticksPerSec <= 0 || cores <= 0) return 0.0
        val busySec = deltaTicks.toDouble() / ticksPerSec
        return (100.0 * busySec / (wallMs / 1000.0) / cores).coerceIn(0.0, 100.0)
    }

    fun gb(bytes: Long): String = String.format(Locale.US, "%.1f", bytes / 1_073_741_824.0)

    fun compactLine(s: Sample): String = buildString {
        append("RAM ").append(gb(s.rssBytes)).append('/').append(gb(s.totalRamBytes)).append(" GB")
        s.cpuPct?.let { append(String.format(Locale.US, " · CPU %.0f%%", it)) }
        s.tempC?.let { append(String.format(Locale.US, " · %.0f°C", it)) }
    }

    /** v7.5: versão curta para cabeçalhos estreitos (S25 em pé): CPU e temperatura, sem a RAM. */
    fun tinyLine(s: Sample): String = buildString {
        s.cpuPct?.let { append(String.format(Locale.US, "CPU %.0f%%", it)) }
        s.tempC?.let { if (isNotEmpty()) append(" · "); append(String.format(Locale.US, "%.0f°C", it)) }
        if (isEmpty()) append("RAM ").append(gb(s.rssBytes)).append(" GB")
    }

    fun detailLines(s: Sample): List<String> = listOf(
        "App (RSS nativo+JVM) ${gb(s.rssBytes)} GB",
        String.format(Locale.US, "Sistema %s / %s GB livres (%.0f%% em uso)", gb(s.availRamBytes), gb(s.totalRamBytes), s.systemUsedPct),
        s.cpuPct?.let { String.format(Locale.US, "CPU do app %.1f%% de %d núcleos", it, s.cores) } ?: "CPU do app: medindo…",
        s.tempC?.let { String.format(Locale.US, "Bateria %.1f °C", it) } ?: "Temperatura indisponível"
    )

    // ---------- leitura (só enquanto ligado e em primeiro plano) ----------

    private fun readText(path: String): String? = runCatching { File(path).readText() }.getOrNull()

    private fun temperatureC(context: Context): Double? {
        val i: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return if (t == Int.MIN_VALUE) null else t / 10.0
    }

    /** Laço de amostragem; termina quando a coroutine é cancelada (HUD desligado ou app em segundo plano). */
    suspend fun sampleLoop(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val page = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrDefault(4096L).takeIf { it > 0 } ?: 4096L
        val hz = runCatching { Os.sysconf(OsConstants._SC_CLK_TCK) }.getOrDefault(100L).takeIf { it > 0 } ?: 100L
        val cores = Runtime.getRuntime().availableProcessors()
        val mi = ActivityManager.MemoryInfo()
        var lastTicks: Long? = null
        var lastWall = 0L
        while (true) {
            val ticks = readText("/proc/self/stat")?.let { parseStatCpuTicks(it) }
            val wall = SystemClock.elapsedRealtime()
            val prev = lastTicks
            val cpu = if (ticks != null && prev != null) cpuPercent(ticks - prev, hz, wall - lastWall, cores) else null
            lastTicks = ticks; lastWall = wall
            am.getMemoryInfo(mi)
            val rss = readText("/proc/self/statm")?.let { parseStatmRss(it, page) } ?: 0L
            _sample.value = Sample(rss, mi.totalMem, mi.availMem, cpu, temperatureC(app), cores)
            delay(INTERVAL_MS)
        }
    }
}

private val HudAmber = Color(0xFFFF9800)
private val HudRed = Color(0xFFFF3B30)

/** v6.4: posição da cápsula — presa na faixa abaixo da barra superior ou solta (arrastada pelo dedo). */
object HudPlacement {
    private const val PREFS = "stagereaper_hud"
    val floating = MutableStateFlow(false)
    val x = MutableStateFlow(0f)
    val y = MutableStateFlow(0f)

    fun init(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        floating.value = p.getBoolean("floating", false)
        x.value = p.getFloat("x", 0f)
        y.value = p.getFloat("y", 0f)
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("floating", floating.value).putFloat("x", x.value).putFloat("y", y.value).apply()
    }

    /** Mantém a cápsula inteira dentro da tela. */
    fun clamp(v: Float, size: Int, limit: Int): Float = v.coerceIn(0f, (limit - size).coerceAtLeast(0).toFloat())
}

/** Laço de leitura: um só para a faixa e a cápsula solta; para com o HUD desligado ou o app em segundo plano. */
@Composable
fun HardwareHudSampler() {
    val on by HardwareTelemetryMonitor.enabled.collectAsState()
    if (!on) return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { HardwareTelemetryMonitor.sampleLoop(context) }
    }
}

@Composable
private fun HudCapsuleBody(sample: HardwareTelemetryMonitor.Sample, detailed: Boolean, modifier: Modifier = Modifier) {
    val color = if (sample.alert) HudRed else HudAmber
    Surface(color = Color(0xCC000000), contentColor = color, shape = stageShape(10.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f)), modifier = modifier) {
        if (!detailed) {
            Text(HardwareTelemetryMonitor.compactLine(sample), color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp))
        } else {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                HardwareTelemetryMonitor.detailLines(sample).forEach {
                    Text(it, color = color, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

/**
 * v6.4 — Faixa fina dedicada logo abaixo da barra superior (ocupa o próprio espaço: não cobre o nome da banda nem
 * botões). Toque = 1 linha ↔ detalhe; segurar e arrastar = solta a cápsula para posicioná-la em qualquer lugar.
 */
@Composable
fun HardwareHudStrip() {
    val on by HardwareTelemetryMonitor.enabled.collectAsState()
    val floating by HudPlacement.floating.collectAsState()
    val s by HardwareTelemetryMonitor.sample.collectAsState()
    // V7.5: a telemetria foi para a pílula de temperatura do cabeçalho (toque abre RAM/CPU); a faixa só volta se o
    // cabeçalho novo for desligado
    if (!on || floating || StageRegistry.headerTelemetry) return
    val context = LocalContext.current
    var detailed by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxWidth().background(Color(0xFF0B0B0B)).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
        val sample = s
        if (sample == null) {
            Text("HUD: medindo…", color = HudAmber, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        } else {
            HudCapsuleBody(sample, detailed, Modifier
                .onGloballyPositioned { origin = it.positionInRoot() }
                .pointerInput(Unit) { detectTapGestures(onTap = { detailed = !detailed }) }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(onDragStart = {
                        HudPlacement.x.value = origin.x
                        HudPlacement.y.value = origin.y
                        HudPlacement.floating.value = true
                        HudPlacement.save(context)
                    }) { change, _ -> change.consume() }
                })
        }
    }
}

/**
 * v6.4 — Cápsula solta: arraste com o dedo para qualquer ponto da tela (a posição fica salva); toque duplo devolve à
 * faixa abaixo da barra superior. Só a própria cápsula recebe toque.
 */
@Composable
fun HardwareHudFloating() {
    val on by HardwareTelemetryMonitor.enabled.collectAsState()
    val floating by HudPlacement.floating.collectAsState()
    val s by HardwareTelemetryMonitor.sample.collectAsState()
    if (!on || !floating) return
    val sample = s ?: return
    val context = LocalContext.current
    val x by HudPlacement.x.collectAsState()
    val y by HudPlacement.y.collectAsState()
    var detailed by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().stageSafePadding()) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        HudCapsuleBody(sample, detailed, Modifier
            .offset { IntOffset(HudPlacement.clamp(x, size.width, w).roundToInt(), HudPlacement.clamp(y, size.height, h).roundToInt()) }
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { detailed = !detailed },
                    onDoubleTap = { HudPlacement.floating.value = false; HudPlacement.save(context) }
                )
            }
            .pointerInput(w, h) {
                detectDragGestures(onDragEnd = { HudPlacement.save(context) }) { change, drag ->
                    change.consume()
                    HudPlacement.x.value = HudPlacement.clamp(HudPlacement.x.value + drag.x, size.width, w)
                    HudPlacement.y.value = HudPlacement.clamp(HudPlacement.y.value + drag.y, size.height, h)
                }
            })
    }
}

/** Chave Ligar/Desligar do monitor (tela de Perfil). */
@Composable
fun HardwareHudToggleCard() {
    val context = LocalContext.current
    val on by HardwareTelemetryMonitor.enabled.collectAsState()
    Surface(color = CardElevated, shape = stageShape(10.dp), border = BorderStroke(1.dp, BorderSubtle)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Monitor de Hardware (HUD)", color = HudAmber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("RAM real do app (nativa + JVM), CPU do app e temperatura no topo da tela, a cada 1,5 s. " +
                    "Fica numa faixa abaixo da barra superior; toque para o detalhe, segure e arraste para soltá-la na tela " +
                    "(toque duplo devolve à faixa). Desligado não gasta CPU.", color = TextSecondary, fontSize = 11.sp)
            }
            Switch(checked = on, onCheckedChange = { HardwareTelemetryMonitor.setEnabled(context, it) },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = HudAmber))
        }
    }
}
