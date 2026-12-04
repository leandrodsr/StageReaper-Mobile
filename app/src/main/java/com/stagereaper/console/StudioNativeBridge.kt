package com.stagereaper.console

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * v7.0 Estúdio — ponte JNI do runtime de áudio do Estúdio (synth TinySoundFont, chave SYNTH|VS|MISTO,
 * mixer por canal, time-stretch e "VS silencioso"). Só funções novas: nenhuma assinatura do
 * [NativeAudioBridge] foi alterada.
 */
object StudioNativeBridge {
    private const val DEFAULT_SF2_ASSET = "soundfonts/sonivox.sf2"
    private const val CUSTOM_SF2_DIR = "studio_soundfont"
    private const val CUSTOM_SF2_FILE = "custom.sf2"
    private const val MAX_SF2_BYTES = 256L * 1024L * 1024L

    @Volatile
    private var initialized = false
    @Volatile
    var soundFontName: String = ""
        private set

    private val ready: Boolean get() = NativeAudioBridge.isLoaded

    /** Inicializa o runtime e carrega a SoundFont (custom do usuário ou SONiVOX). Rodar fora da UI thread. */
    @Synchronized
    fun ensureReady(context: Context): Boolean {
        if (!ready) return false
        if (!initialized) {
            runCatching { nativeStudioInit() }.onFailure { return false }
            initialized = true
        }
        if (runCatching { nativeStudioHasSoundFont() }.getOrDefault(false)) return true
        val custom = customSoundFontFile(context)
        if (custom.isFile && loadSoundFontBytes(runCatching { custom.readBytes() }.getOrNull())) {
            soundFontName = "Personalizada (.sf2)"
            return true
        }
        return loadDefaultSoundFont(context)
    }

    @Synchronized
    fun loadDefaultSoundFont(context: Context): Boolean {
        if (!ready) return false
        val bytes = runCatching { context.assets.open(DEFAULT_SF2_ASSET).use { it.readBytes() } }.getOrNull()
        val ok = loadSoundFontBytes(bytes)
        if (ok) {
            soundFontName = "SONiVOX GM"
            customSoundFontFile(context).delete()
        }
        return ok
    }

    /** Importa um .sf2 do usuário (validado pelo cabeçalho RIFF/sfbk e pelo próprio TinySoundFont). */
    @Synchronized
    fun importSoundFont(context: Context, uri: Uri): Result<String> = runCatching {
        check(ready) { "Motor de áudio indisponível" }
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                check(total <= MAX_SF2_BYTES) { "SoundFont grande demais (máx. 256 MB)" }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: error("Não foi possível abrir o arquivo")
        check(isSoundFont2(bytes)) { "O arquivo não é uma SoundFont .sf2" }
        check(loadSoundFontBytes(bytes)) { "O sintetizador não conseguiu ler esta SoundFont" }
        val file = customSoundFontFile(context)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        soundFontName = "Personalizada (.sf2)"
        soundFontName
    }

    fun setEvents(events: StudioMidi.Events?) {
        if (!ready || !initialized) return
        runCatching {
            if (events == null || events.frames.isEmpty()) nativeStudioClearEvents()
            else nativeStudioSetEvents(events.frames, events.packed)
        }
    }

    fun setChannelGains(gains: FloatArray) {
        if (ready && initialized) runCatching { nativeStudioSetChannelGains(gains) }
    }

    fun setSynthEnabled(enabled: Boolean) {
        if (ready && initialized) runCatching { nativeStudioSetSynthEnabled(enabled) }
    }

    fun setSynthVolume(volume: Float) {
        if (ready && initialized) runCatching { nativeStudioSetSynthVolume(volume) }
    }

    fun setVsGain(gain: Float) {
        if (ready && initialized) runCatching { nativeStudioSetVsGain(gain) }
    }

    fun setPreservePitch(enabled: Boolean) {
        if (ready && initialized) runCatching { nativeStudioSetPreservePitch(enabled) }
    }

    /** Volta ao comportamento do Palco (v6.1): sem synth, VS com ganho 1, sem stretch, sem VS silencioso. */
    fun resetToStage() {
        if (!ready || !initialized) return
        runCatching {
            nativeStudioResetToStage()
            nativeStudioSetSilentTransport(0f)
        }
    }

    /** Transporte sem VS (modo SYNTH em música sem VS vinculado). <= 0 desliga. */
    fun setSilentTransport(durationSec: Float): Boolean {
        if (!ready || !initialized) return false
        return runCatching { nativeStudioSetSilentTransport(durationSec) }.getOrDefault(false)
    }

    fun isSilentTransport(): Boolean {
        if (!ready || !initialized) return false
        return runCatching { nativeStudioIsSilentTransport() }.getOrDefault(false)
    }

    private fun loadSoundFontBytes(bytes: ByteArray?): Boolean {
        if (bytes == null || !isSoundFont2(bytes)) return false
        return runCatching { nativeStudioLoadSoundFont(bytes) }.getOrDefault(false)
    }

    private fun isSoundFont2(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val form = String(bytes, 8, 4, Charsets.US_ASCII)
        return riff == "RIFF" && form.equals("sfbk", ignoreCase = true)
    }

    private fun customSoundFontFile(context: Context): File =
        File(File(context.filesDir, CUSTOM_SF2_DIR), CUSTOM_SF2_FILE)

    private external fun nativeStudioInit()
    private external fun nativeStudioLoadSoundFont(data: ByteArray): Boolean
    private external fun nativeStudioHasSoundFont(): Boolean
    private external fun nativeStudioSetEvents(frames: DoubleArray, packed: IntArray)
    private external fun nativeStudioClearEvents()
    private external fun nativeStudioSetChannelGains(gains: FloatArray)
    private external fun nativeStudioSetSynthEnabled(enabled: Boolean)
    private external fun nativeStudioSetSynthVolume(volume: Float)
    private external fun nativeStudioSetVsGain(gain: Float)
    private external fun nativeStudioSetPreservePitch(enabled: Boolean)
    private external fun nativeStudioResetToStage()
    private external fun nativeStudioSetSilentTransport(durationSec: Float): Boolean
    private external fun nativeStudioIsSilentTransport(): Boolean
}

/** Preferências GLOBAIS do Estúdio (valem para todas as músicas deste aparelho). */
object StudioPrefs {
    private const val PREFS = "stagereaper_studio"
    private const val KEY_VISUAL_OFFSET_MS = "visual_offset_ms"
    private const val KEY_SYNTH_VOLUME = "synth_volume"
    const val VISUAL_OFFSET_LIMIT_MS = 300

    /** Atraso visual do aparelho (ms): positivo = o cursor anda mais tarde. Soma ao ajuste fino da música. */
    fun visualOffsetMs(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_VISUAL_OFFSET_MS, 0)
            .coerceIn(-VISUAL_OFFSET_LIMIT_MS, VISUAL_OFFSET_LIMIT_MS)

    fun setVisualOffsetMs(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_VISUAL_OFFSET_MS, value.coerceIn(-VISUAL_OFFSET_LIMIT_MS, VISUAL_OFFSET_LIMIT_MS)).apply()
    }

    fun synthVolume(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_SYNTH_VOLUME, 0.8f).coerceIn(0f, 1.5f)

    fun setSynthVolume(context: Context, value: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_SYNTH_VOLUME, value.coerceIn(0f, 1.5f)).apply()
    }
}
