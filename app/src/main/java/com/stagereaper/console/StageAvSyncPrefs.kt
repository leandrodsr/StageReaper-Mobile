package com.stagereaper.console

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * v7.3 (Aba Vídeo): ajuste fino "Sincronia Áudio/Vídeo (ms)" do MP4, salvo separado por entrada (Mic interno ×
 * Interface USB) e por FPS (30 × 60). Positivo = o som entra mais tarde no MP4 (use quando o som vem antes da imagem).
 * Vale só para o arquivo MP4: monitor ao vivo, WAV da aba Gravar e `mRecLatencyTrimMs` não mudam.
 */
internal enum class AvRoute(val key: String, val label: String) {
    INTERNAL("mic", "Mic interno"),
    USB("usb", "Interface USB")
}

internal object AvSyncPrefs {
    const val MIN_MS = -250
    const val MAX_MS = 250
    private const val PREFS = "stage_video_prefs"

    /**
     * Padrão pré-calibrado por entrada/FPS, somado à compensação automática (relógios do hardware + centro do quadro).
     * Hoje 0 ms nos 4 casos: a medição automática já cobre ADC/DAC e câmera; a tabela recebe a calibração de campo.
     */
    private val defaults: Map<String, Int> = mapOf(
        "av_sync_ms_mic_30" to 0, "av_sync_ms_mic_60" to 0,
        "av_sync_ms_usb_30" to 0, "av_sync_ms_usb_60" to 0
    )

    fun defaultMs(route: AvRoute, fps: Int): Int = defaults[key(route, fps)] ?: 0

    /** 50/60 fps (e acima) contam como 60; o resto como 30. */
    fun fpsSlot(fps: Int): Int = if (fps >= 45) 60 else 30

    fun key(route: AvRoute, fps: Int): String = "av_sync_ms_${route.key}_${fpsSlot(fps)}"

    fun clamp(ms: Int): Int = ms.coerceIn(MIN_MS, MAX_MS)

    fun load(context: Context, route: AvRoute, fps: Int): Int =
        clamp(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(key(route, fps), defaultMs(route, fps)))

    fun save(context: Context, route: AvRoute, fps: Int, ms: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(key(route, fps), clamp(ms)).apply()
    }

    /** Entrada ativa agora: interface USB conectada (Joyo MOMIX CAB etc.) ou microfone interno. */
    fun currentRoute(context: Context): AvRoute {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return AvRoute.INTERNAL
        val usb = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_INPUTS).any { isUsb(it.type) }
        }.getOrDefault(false)
        return if (usb) AvRoute.USB else AvRoute.INTERNAL
    }

    private fun isUsb(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_USB_ACCESSORY)
}

/** Diagnóstico da última gravação (mostrado no painel de sincronia). */
internal object AvSyncDiagnostics {
    @Volatile
    var last: String = ""
}
