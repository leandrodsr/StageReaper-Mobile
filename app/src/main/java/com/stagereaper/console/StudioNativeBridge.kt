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
    private const val CUSTOM_SF2_LABEL = "Personalizada (.sf2)"
    private const val MAX_SF2_BYTES = 256L * 1024L * 1024L

    @Volatile
    private var initialized = false

    private val ready: Boolean get() = NativeAudioBridge.isLoaded

    private val runtimeLock = Any()
    private val soundFonts = SoundFontSession()
    val soundFontName: String get() = soundFonts.name

    /** v7.8b-1: só o runtime (rápido, trava própria) — não espera a leitura de uma SoundFont grande. Fora da UI thread. */
    fun ensureRuntime(): Boolean {
        if (!ready) return false
        if (initialized) return true
        return synchronized(runtimeLock) {
            if (!initialized) initialized = runCatching { nativeStudioInit() }.isSuccess
            initialized
        }
    }

    /**
     * v7.8b-1: garante uma SoundFont carregada: pacote escolhido, .sf2 do usuário ou, se nenhum abrir, a SONiVOX só
     * nesta sessão. O fallback não apaga nem troca a escolha salva: a próxima abertura tenta de novo.
     */
    fun ensureSoundFont(context: Context): Boolean = soundFonts.ensure(engine(context)) { savedSoundFonts(context) }

    /** Runtime + SoundFont. Rodar fora da UI thread. */
    fun ensureReady(context: Context): Boolean = ensureRuntime() && ensureSoundFont(context)

    /** Escolhas salvas, na ordem de preferência. V6.8: .sf2 lido pelo C++ direto do arquivo (nada passa pelo heap Java). */
    private fun savedSoundFonts(context: Context): List<SoundFontSession.Saved> = buildList {
        StudioSoundFontStore.selected(context)?.let { pack ->
            add(SoundFontSession.Saved(pack.label, StudioSoundFontStore.file(context, pack)) { StudioSoundFontStore.isInstalled(context, pack) })
        }
        add(SoundFontSession.Saved(CUSTOM_SF2_LABEL, customSoundFontFile(context)))
    }

    private fun engine(context: Context) = object : SoundFontSession.Engine {
        override fun hasSoundFont() = runCatching { nativeStudioHasSoundFont() }.getOrDefault(false)
        override fun loadFile(file: File) = loadSoundFontFile(file.absolutePath)
        override fun loadDefault() =
            loadSoundFontBytes(runCatching { context.assets.open(DEFAULT_SF2_ASSET).use { it.readBytes() } }.getOrNull())
    }

    /** Botão "timbres padrão": escolha explícita do usuário, a única que descarta o .sf2 dele e o pacote selecionado. */
    fun loadDefaultSoundFont(context: Context): Boolean {
        if (!ensureRuntime()) return false
        return soundFonts.restoreDefault(engine(context)) {
            customSoundFontFile(context).delete()
            StudioSoundFontStore.select(context, null)
        }
    }

    /** v7.8b-1: o pacote em uso foi apagado: volta para o .sf2 do usuário, se houver, ou para a SONiVOX. Nada mais é apagado. */
    fun reloadAfterPackRemoved(context: Context): String {
        if (ensureRuntime()) soundFonts.reload(engine(context)) {
            StudioSoundFontStore.select(context, null)
            savedSoundFonts(context)
        }
        return soundFontName
    }

    /** v7.4: ativa um pacote .sf2 baixado (FluidR3 / GeneralUser GS) — lido direto do arquivo pelo C++. */
    fun useSoundFontPack(context: Context, pack: StudioSoundFontStore.Pack): Result<String> = runCatching {
        check(ensureRuntime()) { "Motor de áudio indisponível" }
        soundFonts.userChange {
            check(StudioSoundFontStore.isInstalled(context, pack)) { "Baixe o pacote antes de usar." }
            check(loadSoundFontFile(StudioSoundFontStore.file(context, pack).absolutePath)) { "O sintetizador não conseguiu ler esta SoundFont" }
            StudioSoundFontStore.select(context, pack)
            pack.label
        }
    }

    private fun loadSoundFontFile(path: String): Boolean =
        runCatching { nativeStudioLoadSoundFontFile(path) }.getOrDefault(false)

    /** Importa um .sf2 do usuário (validado pelo cabeçalho RIFF/sfbk e pelo próprio TinySoundFont). */
    fun importSoundFont(context: Context, uri: Uri): Result<String> = runCatching {
        check(ensureRuntime()) { "Motor de áudio indisponível" }
        soundFonts.userChange { copyAndLoadCustom(context, uri) }
    }

    private fun copyAndLoadCustom(context: Context, uri: Uri): String {
        // V6.8: copiado em blocos de 64 KB para um arquivo e lido pelo C++ pelo caminho — nada do .sf2 passa pelo heap Java
        val file = customSoundFontFile(context)
        file.parentFile?.mkdirs()
        val part = File(file.parentFile, "$CUSTOM_SF2_FILE.part")
        try {
            val head = ByteArray(12)
            var headLen = 0
            context.contentResolver.openInputStream(uri)?.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (headLen < head.size) {
                            val k = minOf(n, head.size - headLen)
                            System.arraycopy(buf, 0, head, headLen, k); headLen += k
                        }
                        total += n
                        check(total <= MAX_SF2_BYTES) { "SoundFont grande demais (máx. 256 MB)" }
                        out.write(buf, 0, n)
                    }
                }
            } ?: error("Não foi possível abrir o arquivo")
            check(isSoundFont2(head.copyOf(headLen))) { "O arquivo não é uma SoundFont .sf2" }
            check(loadSoundFontFile(part.absolutePath)) { "O sintetizador não conseguiu ler esta SoundFont" }
            check(part.renameTo(file) || (file.delete() && part.renameTo(file))) { "Não foi possível guardar a SoundFont" }
        } finally {
            part.delete()
        }
        StudioSoundFontStore.select(context, null)
        return CUSTOM_SF2_LABEL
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

    // ---------------- v7.2.1: mixer de stems (mmap no motor; Palco nunca toca stems) ----------------

    /** Mapeia os stems (s16le estéreo 48 kHz, [frames] quadros cada) no motor. Não liga: ver [stemsSetEnabled]. */
    fun stemsLoad(files: List<File>, frames: Int): Boolean {
        if (!ready || !initialized || files.isEmpty()) return false
        return runCatching { nativeStemsLoad(files.map { it.absolutePath }.toTypedArray(), frames) }.getOrDefault(false)
    }

    fun stemsClear() {
        if (ready && initialized) runCatching { nativeStemsClear() }
    }

    fun stemsSetEnabled(on: Boolean) {
        if (ready && initialized) runCatching { nativeStemsSetEnabled(on) }
    }

    /** Volume (0–1,5), Mute e Solo por stem, na ordem do carregamento. */
    fun stemsSetMix(gains: FloatArray, mute: BooleanArray, solo: BooleanArray) {
        if (ready && initialized) runCatching { nativeStemsSetMix(gains, mute, solo) }
    }

    // ---------------- v7.2.2: ferramentas de estudo ----------------

    /** Transposição −6…+6 semitons (VS pelo Signalsmith + synth). O Palco volta a 0 em [resetToStage]. */
    fun setPitchSemitones(semis: Int) {
        if (ready && initialized) runCatching { nativeStudioSetPitchSemitones(StudyTools.clampSemis(semis)) }
    }

    /** Count-in: [beats] batidas de [beatSec] s antes do VS andar (o Play vem logo depois). 0 cancela. */
    fun armCountIn(beats: Int, beatSec: Double) {
        if (ready && initialized) runCatching { nativeStudioArmCountIn(beats, beatSec) }
    }

    fun countInRemaining(): Int =
        if (ready && initialized) runCatching { nativeStudioCountInRemaining() }.getOrDefault(0) else 0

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

    /** v7.0 (auditoria 7.5): a .sf2 importada pelo usuário entra no Backup .ZIP (antes ficava de fora e se perdia). */
    const val BACKUP_SF2_ENTRY = "$CUSTOM_SF2_DIR/$CUSTOM_SF2_FILE"

    fun backupSoundFontFile(context: Context): File? = customSoundFontFile(context).takeIf { it.isFile && it.length() > 0 }

    /** Restaura a .sf2 do backup (só se o cabeçalho RIFF/sfbk conferir e couber no limite de 256 MB). */
    fun restoreSoundFont(context: Context, input: java.io.InputStream): Boolean {
        val file = customSoundFontFile(context)
        file.parentFile?.mkdirs()
        val part = File(file.parentFile, "$CUSTOM_SF2_FILE.part")
        return try {
            val head = ByteArray(12)
            var headLen = 0
            part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (headLen < head.size) {
                        val k = minOf(n, head.size - headLen)
                        System.arraycopy(buf, 0, head, headLen, k); headLen += k
                    }
                    total += n
                    if (total > MAX_SF2_BYTES) return false
                    out.write(buf, 0, n)
                }
            }
            isSoundFont2(head.copyOf(headLen)) && (part.renameTo(file) || (file.delete() && part.renameTo(file)))
        } catch (_: Exception) {
            false
        } finally {
            part.delete()
        }
    }

    private external fun nativeStudioInit()
    private external fun nativeStudioLoadSoundFont(data: ByteArray): Boolean
    private external fun nativeStudioHasSoundFont(): Boolean
    private external fun nativeStudioLoadSoundFontFile(path: String): Boolean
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
    private external fun nativeStudioSetPitchSemitones(semis: Int)
    private external fun nativeStudioArmCountIn(beats: Int, beatSec: Double)
    private external fun nativeStudioCountInRemaining(): Int
    private external fun nativeStemsLoad(paths: Array<String>, frames: Int): Boolean
    private external fun nativeStemsClear()
    private external fun nativeStemsSetEnabled(on: Boolean)
    private external fun nativeStemsSetMix(gains: FloatArray, mute: BooleanArray, solo: BooleanArray)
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

    /** Partitura em tira que rola para o lado (padrão em pé) ou em página (padrão deitado, [side]). */
    fun scoreContinuous(context: Context, side: Boolean = false): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(stripKey(side), !side)

    private fun stripKey(side: Boolean) = if (side) "score_continuous_side" else "score_continuous"

    fun setScoreContinuous(context: Context, value: Boolean, side: Boolean = false) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(stripKey(side), value).apply()
    }

    fun synthVolume(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_SYNTH_VOLUME, 0.8f).coerceIn(0f, 1.5f)

    fun setSynthVolume(context: Context, value: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_SYNTH_VOLUME, value.coerceIn(0f, 1.5f)).apply()
    }
}

/**
 * v7.4: SoundFonts opcionais do Mixer, num Release do GitHub (0 MB no repositório), baixadas uma vez para
 * `filesDir/studio_soundfonts/` com retomada e SHA-256 fixado no app. Ambas conferidas no TinySoundFont no CI.
 */
object StudioSoundFontStore {
    const val RELEASE_TAG = "soundfonts-v1"
    private const val DIR = "studio_soundfonts"
    private const val PREFS = "stagereaper_studio"
    private const val KEY_PACK = "soundfont_pack"

    enum class Pack(
        val label: String,
        val fileName: String,
        val bytes: Long,
        val sha256: String,
        val description: String,
        /** v6.4: Release de onde o pacote vem (v1: FluidR3/GeneralUser; v2: MuseScore General/FatBoy). */
        val tag: String = "soundfonts-v1",
        /** Pico de RAM medido no TinySoundFont (CI), em MB — o perfil Leve recebe aviso acima de 400 MB. */
        val ramMb: Int = 0
    ) {
        FLUID_HD(
            label = "Estúdio Completo HD (FluidR3 GM)",
            fileName = "FluidR3_GM.sf2",
            bytes = 148_398_306L,
            sha256 = "74594e8f4250680adf590507a306655a299935343583256f3b722c48a1bc1cb0",
            description = "General MIDI completo (Frank Wen, licença MIT). Usa ~300 MB de RAM com a música aberta."
        ),
        ROCK_HD(
            label = "Rock & Metal (GeneralUser GS 2.0.3)",
            fileName = "GeneralUser-GS-v2.0.3.sf2",
            bytes = 32_319_396L,
            sha256 = "9575028c7a1f589f5770fccc8cff2734566af40cd26ed836944e9a5152688cfe",
            description = "GM/GS com overdrive e distorção encorpados, baixos elétricos e kits Rock/Power (S. Christian Collins, licença livre)."
        ),
        MUSESCORE_GENERAL(
            label = "MuseScore General",
            fileName = "MuseScore_General.sf2",
            bytes = 215_614_036L,
            sha256 = "ee51d2c4b1525e70f19a45909c4fd7a2e26d91d115fa89dbf5a6bc413d8b9bf3",
            description = "Banco GM do MuseScore (licença MIT): pianos, cordas e sopros mais naturais. Usa ~430 MB de RAM com a música aberta.",
            tag = "soundfonts-v2",
            ramMb = 430
        ),
        FATBOY(
            label = "FatBoy 0.786",
            fileName = "FatBoy-v0.786.sf2",
            bytes = 330_513_518L,
            sha256 = "8aac3471ea8873b6526325918fff5c83008dccecdc89ecc88d32a7205289307e",
            description = "GM gordo para game/rock (Kevin Bakhtiari, CC BY-SA 3.0). Usa ~650 MB de RAM com a música aberta — para o Estúdio HD.",
            tag = "soundfonts-v2",
            ramMb = 650
        );

        val sizeLabel: String get() = "%.0f MB".format(java.util.Locale.US, bytes / 1_000_000.0)
    }

    fun file(context: Context, pack: Pack): File = File(File(context.filesDir, DIR), pack.fileName)
    private fun marker(context: Context, pack: Pack): File = File(File(context.filesDir, DIR), pack.fileName + ".sha256")
    private fun partial(context: Context, pack: Pack): File = File(File(context.filesDir, DIR), pack.fileName + ".part")

    fun isInstalled(context: Context, pack: Pack): Boolean {
        val f = file(context, pack)
        if (!f.isFile || f.length() != pack.bytes) return false
        val m = marker(context, pack)
        return m.isFile && runCatching { m.readText().trim() }.getOrDefault("") == pack.sha256
    }

    fun selected(context: Context): Pack? {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PACK, null) ?: return null
        return Pack.entries.firstOrNull { it.name == name }
    }

    fun select(context: Context, pack: Pack?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (pack == null) remove(KEY_PACK) else putString(KEY_PACK, pack.name)
        }.apply()
    }

    suspend fun download(context: Context, pack: Pack, onProgress: (Long, Long) -> Unit): Result<Unit> =
        StudioModelStore.downloadReleaseAsset(
            context, pack.tag, pack.fileName, pack.bytes, pack.sha256,
            file(context, pack), partial(context, pack), marker(context, pack), pack.sizeLabel, onProgress
        )

    fun delete(context: Context, pack: Pack): Boolean {
        if (selected(context) == pack) select(context, null)
        var ok = true
        listOf(file(context, pack), marker(context, pack), partial(context, pack)).forEach { if (it.exists() && !it.delete()) ok = false }
        return ok
    }
}
