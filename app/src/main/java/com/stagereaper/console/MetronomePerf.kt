package com.stagereaper.console

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.util.Log
import java.util.Locale

/**
 * V7.7.4 — diagnóstico leve dos engasgos do metrônomo (S25 / Bluetooth), SEM mexer no áudio: uma thread de baixa
 * prioridade lê a cada [INTERVAL_MS] o stream de saída (xruns, burst, buffer, modos, taxa, API, rota) e o tempo do
 * callback (média/máximo em µs, medidos com atômicos no motor) e escreve uma linha no logcat ("MetronomePerf").
 * Só roda enquanto o Click toca; nunca loga dentro do callback de áudio.
 */
internal object MetronomePerf {
    const val TAG = "MetronomePerf"
    const val INTERVAL_MS = 2000L

    @Volatile private var appContext: Context? = null
    @Volatile private var running = false

    fun attach(context: Context) { appContext = context.applicationContext }

    fun ensureRunning() {
        if (running) return
        synchronized(this) {
            if (running) return
            running = true
            Thread({ loop() }, "MetronomePerf").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
                start()
            }
        }
    }

    private fun loop() {
        var lastXruns = -1
        try {
            while (NativeAudioBridge.isLoaded && runCatching { NativeAudioBridge.isMetronomePlaying() }.getOrDefault(false)) {
                Thread.sleep(INTERVAL_MS)
                val stats = NativeAudioBridge.getOutputStreamStats() ?: continue
                val timing = NativeAudioBridge.takeCallbackTiming()
                val route = route(stats[8])
                runCatching { Log.d(TAG, line(stats, timing, route, lastXruns)) }
                lastXruns = stats[0]
            }
        } catch (_: InterruptedException) {
        } finally {
            running = false
        }
    }

    /** Saída ativa pelo id do stream (AAudio devolve o dispositivo real); sem id, o Bluetooth ligado ou o alto-falante. */
    private fun route(deviceId: Int): String {
        val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "?"
        val dev = outputDevice(am, deviceId) ?: return "?"
        return routeLabel(dev.type, dev.productName?.toString())
    }

    fun outputDevice(am: AudioManager, deviceId: Int): AudioDeviceInfo? {
        val outs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()
        return outs.firstOrNull { it.id == deviceId }
            ?: outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            ?: outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    }

    fun isBluetooth(type: Int): Boolean = routeLabel(type, null).startsWith("Bluetooth")

    fun routeLabel(type: Int, name: String?): String {
        val kind = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Alto-falante"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Auricular"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
            26, 27 -> "Bluetooth LE"
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Fone com fio"
            else -> "tipo $type"
        }
        return if (name.isNullOrBlank()) kind else "$kind '$name'"
    }

    fun sharingLabel(v: Int) = when (v) { 0 -> "Exclusive"; 1 -> "Shared"; else -> "?" }
    fun perfLabel(v: Int) = when (v) { 10 -> "None"; 11 -> "PowerSaving"; 12 -> "LowLatency"; else -> "?" }
    fun apiLabel(v: Int) = when (v) { 1 -> "OpenSLES"; 2 -> "AAudio"; else -> "?" }

    /** Orçamento de um callback: a duração de um burst (µs). */
    fun burstBudgetUs(framesPerBurst: Int, sampleRate: Int): Float =
        if (framesPerBurst <= 0 || sampleRate <= 0) 0f else framesPerBurst * 1_000_000f / sampleRate

    fun line(stats: IntArray, timing: FloatArray?, route: String, lastXruns: Int): String {
        val xr = stats[0]
        val delta = if (lastXruns >= 0 && xr >= lastXruns) " (+${xr - lastXruns})" else ""
        val budget = burstBudgetUs(stats[1], stats[6])
        val cb = timing?.let {
            val warn = if (budget > 0f && it[1] > 0.8f * budget) " ⚠ máx > 80% do burst" else ""
            String.format(Locale.US, " cb=média %.0fµs máx %.0fµs (burst %.0fµs) n=%d%s", it[0], it[1], budget, it[2].toInt(), warn)
        }.orEmpty()
        return "xruns=$xr$delta burst=${stats[1]} buffer=${stats[2]}/${stats[3]} sharing=${sharingLabel(stats[4])} " +
            "perf=${perfLabel(stats[5])} sr=${stats[6]} api=${apiLabel(stats[7])} rota=$route$cb"
    }
}
