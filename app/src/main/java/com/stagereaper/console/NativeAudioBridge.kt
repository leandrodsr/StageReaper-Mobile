package com.stagereaper.console

import org.json.JSONObject
import kotlin.math.abs

/**
 * Snapshot consolidado da análise profunda do VS (BPM real, fórmula de compasso,
 * parâmetros de confiança e ponto zero da primeira batida) para consumo limpo pela UI.
 */
data class VsBeatMapAnalysis(
    val bpm: Float,
    val timeSigNumerator: Int,
    val timeSigDenominator: Int,
    val subdivision: Int,
    val firstBeatSample: Long,
    val firstBeatSec: Float,
    val regularityScore: Float,
    val isConfidenceHigh: Boolean,
    val lockMode: Int,
    val sixEightFeelMode: Int,
    val hasMeterChanges: Boolean,
    val hasSubdivisionChanges: Boolean,
    val isTernaryGroup: Boolean,
    val isUserVerified: Boolean,
    val liveConfidence: Float = 0f,
    val intervalOutlierRatio: Float = 0f
)

/**
 * Estado de prontidão do beatmap do VS no motor nativo.
 * `loadVsTrack` apenas inicia o carregamento/análise: o mapa só pode ser lido, salvo
 * ou exportado quando o estado for [READY].
 */
enum class VsBeatMapReadiness {
    /** Biblioteca nativa não carregada (ou falha na ponte JNI). */
    ENGINE_UNAVAILABLE,
    /** Nenhum PCM de VS carregado no motor. */
    NO_TRACK,
    /** VS carregado e análise offline em fila/em andamento; ainda não há mapa publicado. */
    ANALYZING,
    /** Mapa publicado e pronto para leitura (pode haver uma reanálise em andamento). */
    READY,
    /** Análise terminou sem publicar mapa (áudio curto, sem pulso detectável etc.). */
    FAILED
}

/**
 * Resultado explícito de [NativeAudioBridge.seekVsToZeroPoint].
 */
enum class VsZeroPointSeekResult {
    /** VS posicionado no Ponto Zero (Tempo 1) do mapa. */
    SUCCESS,
    /** Biblioteca nativa não carregada. */
    ENGINE_UNAVAILABLE,
    /** Nenhum VS carregado no motor (ou duração inválida). */
    NO_TRACK,
    /** O mapa ainda está sendo analisado; tente novamente após a prontidão. */
    MAP_PENDING,
    /** A análise terminou sem mapa utilizável. */
    MAP_UNAVAILABLE,
    /** Ponto Zero fora dos limites da duração do VS. */
    OUT_OF_RANGE,
    /** O motor não aceitou o seek (erro na ponte ou posição não confirmada). */
    SEEK_FAILED;

    val isSuccess: Boolean get() = this == SUCCESS
}

/**
 * Ponte JNI blindada entre a interface Compose (Kotlin) e o motor de áudio C++ Oboe (stagereaper_audio).
 * Todos os métodos validam se a biblioteca nativa foi carregada com sucesso e aplicam faixas seguras.
 */
object NativeAudioBridge {

    // Modos de roteamento estéreo (Click e VS)
    const val ROUTE_MUTE = 0
    const val ROUTE_L = 1
    const val ROUTE_R = 2
    const val ROUTE_LR = 3

    // Fontes do Auto-Sync BPM
    const val AUTO_SYNC_SOURCE_AUTO = 0
    const val AUTO_SYNC_SOURCE_VS = 1
    const val AUTO_SYNC_SOURCE_INPUT = 2

    // Bandas espectrais para detecção de batida em tempo real
    const val AUTO_SYNC_BAND_FULL = 0
    const val AUTO_SYNC_BAND_LOWS = 1   // 40 - 150 Hz (Bumbo / Baixo)
    const val AUTO_SYNC_BAND_MIDS = 2   // 250 Hz - 1.5 kHz (Caixa / Guitarras / Voz)
    const val AUTO_SYNC_BAND_HIGHS = 3  // 3 - 8 kHz (Chimbal / Pratos / Ataque)

    // Subdivisões do metrônomo
    const val SUBDIV_QUARTER = 1        // Semínima (1x)
    const val SUBDIV_EIGHTH = 2         // Colcheia (2x)
    const val SUBDIV_TRIPLET = 3        // Tercina (3x)
    const val SUBDIV_SIXTEENTH = 4      // Semicolcheia (4x)

    // Modo de trava do mapa do VS
    const val MAP_MODE_LOCKED_GRID = 0   // Pulso estável sample-accurate
    const val MAP_MODE_VARIABLE_MAP = 1  // Mapa variável ancorado (rubato / mudanças)

    // Sensação de pulso para compasso composto 6/8
    const val SIX_EIGHT_TWO_DOTTED = 1   // 2 pulsos de semínima pontuada (1 - 2)
    const val SIX_EIGHT_SIX_EIGHTHS = 2  // 6 colcheias (1 - 2 - 3 - 4 - 5 - 6)

    // Linha do tempo do VS no motor nativo (PCM interno sempre a 48 kHz)
    const val VS_SAMPLE_RATE = 48000
    private const val ZERO_POINT_SEEK_TOLERANCE_SEC = 0.05f

    @Volatile
    var isLoaded: Boolean = false
        private set

    @Volatile
    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("stagereaper_audio")
            isLoaded = true
            loadError = null
        } catch (t: Throwable) {
            isLoaded = false
            loadError = t.message ?: t.javaClass.simpleName
        }
    }

    // ========================================================================
    // 1. Ciclo de Vida e Streams Oboe
    // ========================================================================

    fun startEngine(enableInput: Boolean, enableOutput: Boolean): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeStartEngine(enableInput, enableOutput) }.getOrDefault(false)
    }

    fun stopEngine() {
        if (!isLoaded) return
        runCatching { nativeStopEngine() }
    }

    fun restartOnDeviceChange() {
        if (!isLoaded) return
        runCatching { nativeRestartOnDeviceChange() }
    }

    fun setInputEnabled(enabled: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetInputEnabled(enabled) }
    }

    fun setOutputEnabled(enabled: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetOutputEnabled(enabled) }
    }

    fun isInputEnabled(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsInputEnabled() }.getOrDefault(false)
    }

    fun isOutputEnabled(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsOutputEnabled() }.getOrDefault(false)
    }

    fun isOutputStreamActive(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsOutputStreamActive() }.getOrDefault(false)
    }

    fun isInputStreamActive(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsInputStreamActive() }.getOrDefault(false)
    }

    // ========================================================================
    // 2. Metrônomo Inteligente, Travas Manuais, Auto-Sync e Edição Cirúrgica
    // ========================================================================

    fun setMetronomePlaying(playing: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetMetronomePlaying(playing) }
        // V7.7.4: telemetria leve (logcat "MetronomePerf" a cada 2 s enquanto o Click toca; nada no callback)
        if (playing) MetronomePerf.ensureRunning()
    }

    /** V7.7.4: estatísticas do stream de saída (10 campos, ver AudioEngine::getOutputStreamStats) ou null. */
    fun getOutputStreamStats(): IntArray? {
        if (!isLoaded) return null
        return runCatching { nativeGetOutputStreamStats() }.getOrNull()?.takeIf { it.size >= 10 }
    }

    /** V7.7.4: [média µs, máximo µs, nº de callbacks] desde a última leitura (zera a janela). */
    fun takeCallbackTiming(): FloatArray? {
        if (!isLoaded) return null
        return runCatching { nativeTakeCallbackTiming() }.getOrNull()?.takeIf { it.size >= 3 }
    }

    fun setBpm(bpm: Float) {
        if (!isLoaded) return
        runCatching { nativeSetBpm(bpm.coerceIn(30f, 300f)) }
    }

    fun setManualBpm(bpm: Float) {
        if (!isLoaded) return
        runCatching { nativeSetManualBpm(bpm.coerceIn(30f, 300f)) }
    }

    fun setAutoSyncBpmEnabled(enabled: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetAutoSyncBpmEnabled(enabled) }
    }

    fun isAutoSyncBpmEnabled(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsAutoSyncBpmEnabled() }.getOrDefault(false)
    }

    fun setAutoSyncSource(sourceMode: Int) {
        if (!isLoaded) return
        runCatching { nativeSetAutoSyncSource(sourceMode.coerceIn(0, 2)) }
    }

    fun getAutoSyncSource(): Int {
        if (!isLoaded) return AUTO_SYNC_SOURCE_AUTO
        return runCatching { nativeGetAutoSyncSource() }.getOrDefault(AUTO_SYNC_SOURCE_AUTO)
    }

    fun setAutoSyncBandMode(bandMode: Int) {
        if (!isLoaded) return
        runCatching { nativeSetAutoSyncBandMode(bandMode.coerceIn(0, 3)) }
    }

    fun getAutoSyncBandMode(): Int {
        if (!isLoaded) return AUTO_SYNC_BAND_FULL
        return runCatching { nativeGetAutoSyncBandMode() }.getOrDefault(AUTO_SYNC_BAND_FULL)
    }

    fun setAutoSyncSensitivity(sensitivity: Float) {
        if (!isLoaded) return
        runCatching { nativeSetAutoSyncSensitivity(sensitivity.coerceIn(0.1f, 1.0f)) }
    }

    fun getAutoSyncSensitivity(): Float {
        if (!isLoaded) return 0.55f
        return runCatching { nativeGetAutoSyncSensitivity() }.getOrDefault(0.55f)
    }

    fun getAutoSyncConfidence(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetAutoSyncConfidence().coerceIn(0f, 1f) }.getOrDefault(0f)
    }

    fun getBpm(): Float {
        if (!isLoaded) return 120f
        return runCatching { nativeGetBpm() }.getOrDefault(120f)
    }

    fun getDetectedBpm(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetDetectedBpm() }.getOrDefault(0f)
    }

    fun getDetectedSubdivision(): Int {
        if (!isLoaded) return SUBDIV_QUARTER
        return runCatching { nativeGetDetectedSubdivision() }.getOrDefault(SUBDIV_QUARTER)
    }

    fun getDetectedTimeSigNumerator(): Int {
        if (!isLoaded) return 4
        return runCatching { nativeGetDetectedTimeSigNumerator() }.getOrDefault(4)
    }

    fun getDetectedTimeSigDenominator(): Int {
        if (!isLoaded) return 4
        return runCatching { nativeGetDetectedTimeSigDenominator() }.getOrDefault(4)
    }

    fun getCurrentBarNumber(): Int {
        if (!isLoaded) return 1
        return runCatching { nativeGetCurrentBarNumber() }.getOrDefault(1)
    }

    fun hasBeatMapMeterChanges(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeHasBeatMapMeterChanges() }.getOrDefault(false)
    }

    fun hasBeatMapSubdivisionChanges(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeHasBeatMapSubdivisionChanges() }.getOrDefault(false)
    }

    fun isBeatMapConfidenceHigh(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsBeatMapConfidenceHigh() }.getOrDefault(false)
    }

    fun getBeatMapRegularityScore(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetBeatMapRegularityScore().coerceIn(0f, 1f) }.getOrDefault(0f)
    }

    fun getBeatMapLockMode(): Int {
        if (!isLoaded) return MAP_MODE_LOCKED_GRID
        return runCatching { nativeGetBeatMapLockMode() }.getOrDefault(MAP_MODE_LOCKED_GRID)
    }

    fun getSixEightFeelMode(): Int {
        if (!isLoaded) return SIX_EIGHT_SIX_EIGHTHS
        return runCatching { nativeGetSixEightFeelMode() }.getOrDefault(SIX_EIGHT_SIX_EIGHTHS)
    }

    fun isDetectedTernaryGroup(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsDetectedTernaryGroup() }.getOrDefault(false)
    }

    fun getDetectedBeatCounter(): Int {
        if (!isLoaded) return 0
        return runCatching { nativeGetDetectedBeatCounter() }.getOrDefault(0)
    }

    fun resetBeatDetector() {
        if (!isLoaded) return
        runCatching { nativeResetBeatDetector() }
    }

    fun setBeatMapLockMode(lockMode: Int) {
        if (!isLoaded) return
        val safeMode = if (lockMode == MAP_MODE_VARIABLE_MAP) MAP_MODE_VARIABLE_MAP else MAP_MODE_LOCKED_GRID
        runCatching { nativeSetBeatMapLockMode(safeMode) }
    }

    fun setSixEightFeelMode(feelMode: Int) {
        if (!isLoaded) return
        val safeFeel = if (feelMode == SIX_EIGHT_TWO_DOTTED) SIX_EIGHT_TWO_DOTTED else SIX_EIGHT_SIX_EIGHTHS
        runCatching { nativeSetSixEightFeelMode(safeFeel) }
    }

    fun setBeatMapDownbeatAtCurrentPos() {
        if (!isLoaded) return
        runCatching { nativeSetBeatMapDownbeatAtCurrentPos() }
    }

    fun shiftBeatMapPhaseMs(deltaMs: Float) {
        if (!isLoaded) return
        runCatching { nativeShiftBeatMapPhaseMs(deltaMs.coerceIn(-2000f, 2000f)) }
    }

    fun scaleBeatMapTempo(factor: Float) {
        if (!isLoaded || factor <= 0f) return
        runCatching { nativeScaleBeatMapTempo(factor.coerceIn(0.25f, 4.0f)) }
    }

    fun reanalyzeCurrentVs(forceVariableMap: Boolean = false) {
        if (!isLoaded) return
        runCatching { nativeReanalyzeCurrentVs(forceVariableMap) }
    }

    fun startCountIn(bars: Int, startVsAfter: Boolean, keepClickAfter: Boolean) {
        if (!isLoaded) return
        runCatching { nativeStartCountIn(bars.coerceIn(1, 8), startVsAfter, keepClickAfter) }
    }

    fun isCountingIn(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsCountingIn() }.getOrDefault(false)
    }

    fun getCountInBeatsRemaining(): Int {
        if (!isLoaded) return 0
        return runCatching { nativeGetCountInBeatsRemaining() }.getOrDefault(0)
    }

    fun setTimeSignature(numerator: Int, denominator: Int) {
        if (!isLoaded) return
        runCatching { nativeSetTimeSignature(numerator.coerceIn(1, 16), if (denominator == 8) 8 else 4) }
    }

    fun setManualTimeSignature(numerator: Int, denominator: Int) {
        if (!isLoaded) return
        runCatching { nativeSetManualTimeSignature(numerator.coerceIn(1, 16), if (denominator == 8) 8 else 4) }
    }

    fun getTimeSigNumerator(): Int {
        if (!isLoaded) return 4
        return runCatching { nativeGetTimeSigNumerator() }.getOrDefault(4)
    }

    fun getTimeSigDenominator(): Int {
        if (!isLoaded) return 4
        return runCatching { nativeGetTimeSigDenominator() }.getOrDefault(4)
    }

    fun setSubdivision(subdivision: Int) {
        if (!isLoaded) return
        runCatching { nativeSetSubdivision(subdivision.coerceIn(1, 4)) }
    }

    fun setManualSubdivision(subdivision: Int) {
        if (!isLoaded) return
        runCatching { nativeSetManualSubdivision(subdivision.coerceIn(1, 4)) }
    }

    fun getSubdivision(): Int {
        if (!isLoaded) return SUBDIV_QUARTER
        return runCatching { nativeGetSubdivision() }.getOrDefault(SUBDIV_QUARTER)
    }

    fun clearManualRhythmOverrides() {
        if (!isLoaded) return
        runCatching { nativeClearManualRhythmOverrides() }
    }

    fun setAccentFirstBeat(enabled: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetAccentFirstBeat(enabled) }
    }

    /** v7.5.2: chave "Virada Composta" (trechos 12/8/6/8 do mapa numa faixa de compasso simples). */
    fun setCompoundTurn(enabled: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetCompoundTurn(enabled) }
    }

    /** 0 = fora de trecho composto, 1 = trecho com Virada Composta ON, 2 = trecho tocado como 4/4 (OFF/compasso manual). */
    fun getCompoundSectionState(): Int = if (!isLoaded) 0 else runCatching { nativeGetCompoundSectionState() }.getOrDefault(0)

    fun setClickVolume(volume: Float) {
        if (!isLoaded) return
        runCatching { nativeSetClickVolume(volume.coerceIn(0f, 1.5f)) }
    }

    fun setClickRouting(mode: Int) {
        if (!isLoaded) return
        runCatching { nativeSetClickRouting(mode.coerceIn(0, 3)) }
    }

    fun getCurrentBeat(): Int {
        if (!isLoaded) return 0
        return runCatching { nativeGetCurrentBeat() }.getOrDefault(0)
    }

    fun isMetronomePlaying(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsMetronomePlaying() }.getOrDefault(false)
    }

    fun isAccentFirstBeat(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsAccentFirstBeat() }.getOrDefault(false)
    }

    // ========================================================================
    // 3. Backing Track / VS, Análise Profunda e Cache .beatmap.json
    // ========================================================================

    fun loadVsTrack(pcmData: ShortArray, numFrames: Int, channels: Int) {
        if (!isLoaded) return
        if (pcmData.isEmpty() || numFrames <= 0 || channels <= 0) {
            unloadVsTrack()
            return
        }
        runCatching { nativeLoadVsTrack(pcmData, numFrames, channels) }
    }

    fun unloadVsTrack() {
        if (!isLoaded) return
        runCatching { nativeUnloadVsTrack() }
    }

    fun setVsPlaying(playing: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetVsPlaying(playing) }
    }

    /**
     * v7.8b-2: pausa com fade só no VS, na duração de [setPauseFadeMs]. [isVsPlaying] já responde false; [setVsPlaying] (true ou false) e [seekVs]
     * cancelam o fade na hora. Sem VS tocando, na contagem ou com a saída fechada é um stop comum.
     */
    fun pauseVsWithFade() {
        if (!isLoaded) return
        runCatching { nativePauseVsWithFade() }
    }

    /** Duração do próximo fade, 0..4000 ms; 0 = corte com micro-rampa anti-estalo. Quem decide é o [PauseFade]. */
    fun setPauseFadeMs(ms: Int) {
        if (!isLoaded) return
        runCatching { nativeSetPauseFadeMs(ms) }
    }

    /** Desfaz um fade em andamento (o ganho volta em 0,15 s). false = não havia fade: a partida é a normal. */
    fun resumeVsFromFade(): Boolean = isLoaded && runCatching { nativeResumeVsFromFade() }.getOrDefault(false)

    fun isVsFading(): Boolean = isLoaded && runCatching { nativeIsVsFading() }.getOrDefault(false)

    fun seekVs(positionSec: Float) {
        if (!isLoaded) return
        runCatching { nativeSeekVs(maxOf(0f, positionSec)) }
    }

    /**
     * Posiciona o VS no Ponto Zero (Tempo 1) do beatmap nativo publicado.
     * Valida biblioteca carregada, VS presente, mapa pronto e limites de duração antes do seek,
     * e confirma a nova posição. Nunca bloqueia nem espera a análise: quem precisar aguardar
     * deve usar `StageStudioExtensions.awaitVsBeatMapReady` fora da UI thread.
     */
    fun seekVsToZeroPoint(): VsZeroPointSeekResult {
        when (getVsBeatMapReadiness()) {
            VsBeatMapReadiness.ENGINE_UNAVAILABLE -> return VsZeroPointSeekResult.ENGINE_UNAVAILABLE
            VsBeatMapReadiness.NO_TRACK -> return VsZeroPointSeekResult.NO_TRACK
            VsBeatMapReadiness.ANALYZING -> return VsZeroPointSeekResult.MAP_PENDING
            VsBeatMapReadiness.FAILED -> return VsZeroPointSeekResult.MAP_UNAVAILABLE
            VsBeatMapReadiness.READY -> Unit
        }

        val firstBeatSample = getVsBeatMapFirstBeatSample()
        if (firstBeatSample < 0L) {
            // O mapa foi trocado/descarregado entre a checagem e a leitura.
            return if (isVsBeatMapAnalysisBusy()) {
                VsZeroPointSeekResult.MAP_PENDING
            } else {
                VsZeroPointSeekResult.MAP_UNAVAILABLE
            }
        }

        val durationSec = getVsDurationSec()
        if (!durationSec.isFinite() || durationSec <= 0f) return VsZeroPointSeekResult.NO_TRACK

        val targetSec = (firstBeatSample.toDouble() / VS_SAMPLE_RATE.toDouble()).toFloat()
        if (!targetSec.isFinite() || targetSec < 0f || targetSec >= durationSec) {
            return VsZeroPointSeekResult.OUT_OF_RANGE
        }

        val seekOk = runCatching { nativeSeekVs(targetSec) }.isSuccess
        if (!seekOk) return VsZeroPointSeekResult.SEEK_FAILED

        val confirmedSec = getVsPositionSec()
        return if (abs(confirmedSec - targetSec) <= ZERO_POINT_SEEK_TOLERANCE_SEC) {
            VsZeroPointSeekResult.SUCCESS
        } else {
            VsZeroPointSeekResult.SEEK_FAILED
        }
    }

    /** Último volume do VS enviado ao motor (o medidor do Gravar usa). */
    @Volatile var vsVolumeSent: Float = 1f
        private set

    fun setVsVolume(volume: Float) {
        vsVolumeSent = volume.coerceIn(0f, 1.5f)
        if (!isLoaded) return
        runCatching { nativeSetVsVolume(volume.coerceIn(0f, 1.5f)) }
    }

    fun setVsRouting(mode: Int) {
        if (!isLoaded) return
        runCatching { nativeSetVsRouting(mode.coerceIn(0, 3)) }
    }

    fun setVsPlaybackRate(rate: Float) {
        if (!isLoaded) return
        runCatching { nativeSetVsPlaybackRate(rate.coerceIn(0.5f, 1.5f)) }
    }

    fun setVsLoop(enabled: Boolean, startSec: Float, endSec: Float) {
        if (!isLoaded) return
        runCatching { nativeSetVsLoop(enabled, maxOf(0f, startSec), maxOf(0f, endSec)) }
    }

    fun getVsPositionSec(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetVsPositionSec() }.getOrDefault(0f)
    }

    fun getVsDurationSec(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetVsDurationSec() }.getOrDefault(0f)
    }

    fun isVsPlaying(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsVsPlaying() }.getOrDefault(false)
    }

    /** v7.8b-2: quantas vezes um VS chegou sozinho ao fim. Ler ANTES de [isVsPlaying] na mesma leitura. */
    fun getVsNaturalEndCount(): Int {
        if (!isLoaded) return 0
        return runCatching { nativeGetVsNaturalEndCount() }.getOrDefault(0)
    }

    /** v7.8b-2: no fim natural o motor para o Click junto (Sync Link) ou o deixa seguir. Decide o [ClickFollow]. */
    fun setClickStopsAtVsEnd(stops: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetClickStopsAtVsEnd(stops) }
    }

    fun isVsBeatMapReady(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsVsBeatMapReady() }.getOrDefault(false)
    }

    fun isVsBeatMapAnalysisBusy(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsVsBeatMapAnalysisBusy() }.getOrDefault(false)
    }

    /** Há PCM de VS carregado no motor (o mapa pode ainda estar em análise). */
    fun hasVsTrack(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeHasVsTrack() }.getOrDefault(false)
    }

    /** Ponto Zero do mapa publicado em samples a 48 kHz, ou -1 se o mapa não estiver pronto. */
    fun getVsBeatMapFirstBeatSample(): Long {
        if (!isLoaded) return -1L
        return runCatching { nativeGetVsBeatMapFirstBeatSample() }.getOrDefault(-1L)
    }

    /**
     * Consulta segura e não bloqueante da prontidão do beatmap.
     * Nunca reporta [VsBeatMapReadiness.READY] sem mapa publicado no motor.
     */
    fun getVsBeatMapReadiness(): VsBeatMapReadiness {
        if (!isLoaded) return VsBeatMapReadiness.ENGINE_UNAVAILABLE
        return runCatching {
            val ready = nativeIsVsBeatMapReady()
            val busy = nativeIsVsBeatMapAnalysisBusy()
            val hasTrack = nativeHasVsTrack()
            when {
                !hasTrack -> VsBeatMapReadiness.NO_TRACK
                ready -> VsBeatMapReadiness.READY
                busy -> VsBeatMapReadiness.ANALYZING
                else -> VsBeatMapReadiness.FAILED
            }
        }.getOrDefault(VsBeatMapReadiness.ENGINE_UNAVAILABLE)
    }

    /**
     * Exporta o mapa publicado. Retorna "" enquanto o mapa não estiver pronto,
     * para que um estado pendente nunca seja salvo como mapa concluído.
     */
    fun exportVsBeatMapJson(): String {
        if (!isLoaded || !isVsBeatMapReady()) return ""
        return runCatching { nativeExportVsBeatMapJson() ?: "" }.getOrDefault("")
    }

    fun importVsBeatMapJson(jsonStr: String): Boolean {
        if (!isLoaded || jsonStr.isBlank()) return false
        return runCatching { nativeImportVsBeatMapJson(jsonStr) }.getOrDefault(false)
    }

    /**
     * Lê de forma segura os resultados da análise profunda publicada no motor nativo:
     * BPM real, fórmula de compasso, parâmetros de confiança e ponto zero da primeira batida.
     */
    fun getVsBeatMapAnalysis(): VsBeatMapAnalysis? {
        if (!isLoaded || !isVsBeatMapReady()) return null
        return runCatching {
            val rawJson = exportVsBeatMapJson()
            // Mapa trocado/descarregado entre a checagem e a exportação: não inventa um Ponto Zero.
            if (rawJson.isBlank()) return null
            val obj = JSONObject(rawJson)

            val primaryBpmJson = obj.optDouble("primaryBpm", 0.0).toFloat()
            val legacyBpmJson = obj.optDouble("bpm", 0.0).toFloat()
            val resolvedBpm = when {
                primaryBpmJson > 0f -> primaryBpmJson
                legacyBpmJson > 0f -> legacyBpmJson
                else -> getDetectedBpm()
            }

            val numFromJson = obj.optInt("primaryTimeSigNumerator", 0)
            val denFromJson = obj.optInt("primaryTimeSigDenominator", 0)
            val resolvedNum = if (numFromJson > 0) numFromJson else getDetectedTimeSigNumerator()
            val resolvedDen = if (denFromJson > 0) denFromJson else getDetectedTimeSigDenominator()

            val detectedSubJson = obj.optInt("detectedSubdivision", 0)
            val suggestedSubJson = obj.optInt("suggestedSubdivision", 0)
            val resolvedSub = when {
                detectedSubJson in 1..4 -> detectedSubJson
                suggestedSubJson in 1..4 -> suggestedSubJson
                else -> getDetectedSubdivision()
            }

            val firstBeatSample = obj.optLong("firstBeatSample", 0L).coerceAtLeast(0L)
            val firstBeatSec = (firstBeatSample.toDouble() / VS_SAMPLE_RATE.toDouble()).toFloat()

            val regScore = obj.optDouble("regularityScore", getBeatMapRegularityScore().toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
            val outlierRatio = obj.optDouble("intervalOutlierRatio", 0.0)
                .toFloat()
                .coerceIn(0f, 1f)

            VsBeatMapAnalysis(
                bpm = resolvedBpm,
                timeSigNumerator = resolvedNum,
                timeSigDenominator = resolvedDen,
                subdivision = resolvedSub,
                firstBeatSample = firstBeatSample,
                firstBeatSec = firstBeatSec,
                regularityScore = regScore,
                isConfidenceHigh = isBeatMapConfidenceHigh(),
                lockMode = getBeatMapLockMode(),
                sixEightFeelMode = getSixEightFeelMode(),
                hasMeterChanges = hasBeatMapMeterChanges(),
                hasSubdivisionChanges = hasBeatMapSubdivisionChanges(),
                isTernaryGroup = isDetectedTernaryGroup(),
                isUserVerified = obj.optBoolean("isUserVerified", false),
                liveConfidence = getAutoSyncConfidence(),
                intervalOutlierRatio = outlierRatio
            )
        }.getOrNull()
    }

    // ========================================================================
    // 4. Master, Monitoração Direta e DSP da Entrada
    // ========================================================================

    fun setMasterVolume(volume: Float) {
        if (!isLoaded) return
        runCatching { nativeSetMasterVolume(volume.coerceIn(0f, 1.5f)) }
    }

    fun setInputMonitorEnabled(enabled: Boolean) {
        if (!isLoaded) return
        runCatching { nativeSetInputMonitorEnabled(enabled) }
    }

    fun isInputMonitorEnabled(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsInputMonitorEnabled() }.getOrDefault(false)
    }

    fun setInputMonitorVolume(volume: Float) {
        if (!isLoaded) return
        runCatching { nativeSetInputMonitorVolume(volume.coerceIn(0f, 1.5f)) }
    }

    fun getInputMonitorVolume(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetInputMonitorVolume() }.getOrDefault(0f)
    }

    fun setInputGainDb(gainDb: Float) {
        if (!isLoaded) return
        runCatching { nativeSetInputGainDb(gainDb.coerceIn(-24f, 24f)) }
    }

    fun setEqBandsDb(lowDb: Float, midDb: Float, highDb: Float) {
        if (!isLoaded) return
        runCatching {
            nativeSetEqBandsDb(
                lowDb.coerceIn(-15f, 15f),
                midDb.coerceIn(-15f, 15f),
                highDb.coerceIn(-15f, 15f)
            )
        }
    }

    fun setDynamics(
        hpfEnabled: Boolean,
        gateEnabled: Boolean,
        compEnabled: Boolean,
        limiterEnabled: Boolean
    ) {
        if (!isLoaded) return
        runCatching { nativeSetDynamics(hpfEnabled, gateEnabled, compEnabled, limiterEnabled) }
    }

    fun setGateThresholdDb(thresholdDb: Float) {
        if (!isLoaded) return
        runCatching { nativeSetGateThresholdDb(thresholdDb.coerceIn(-75f, -20f)) }
    }

    fun getGateThresholdDb(): Float {
        if (!isLoaded) return -50f
        return runCatching { nativeGetGateThresholdDb() }.getOrDefault(-50f)
    }

    // ========================================================================
    // 5. Telemetria e Afinador
    // ========================================================================

    fun getInputLevelDb(): Float {
        if (!isLoaded) return -96f
        return runCatching { nativeGetInputLevelDb() }.getOrDefault(-96f)
    }

    fun getCompressorGrDb(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetCompressorGrDb() }.getOrDefault(0f)
    }

    fun getDetectedPitchHz(): Float {
        if (!isLoaded) return 0f
        return runCatching { nativeGetDetectedPitchHz() }.getOrDefault(0f)
    }

    fun getOutputSampleRate(): Int {
        if (!isLoaded) return 48000
        return runCatching { nativeGetOutputSampleRate() }.getOrDefault(48000)
    }

    fun getInputSampleRate(): Int {
        if (!isLoaded) return 48000
        return runCatching { nativeGetInputSampleRate() }.getOrDefault(48000)
    }

    fun getInputChannelCount(): Int {
        if (!isLoaded) return 1
        return runCatching { nativeGetInputChannelCount() }.getOrDefault(1)
    }

    // ========================================================================
    // 6. Tom de Referência e Vinheta Rock de Abertura
    // ========================================================================

    fun playReferenceTone(freqHz: Float, durationSec: Float) {
        if (!isLoaded) return
        runCatching { nativePlayReferenceTone(freqHz.coerceIn(30f, 2000f), durationSec.coerceIn(0.1f, 5f)) }
    }

    fun playStartupRockRiff() {
        if (!isLoaded) return
        runCatching { nativePlayStartupRockRiff() }
    }

    // ========================================================================
    // 7. Gravação WAV Lock-Free (Matriz 3 Fontes Independentes: Entrada / VS / Click)
    // ========================================================================

    fun startRecording(
        includeInput: Boolean,
        includeVs: Boolean,
        includeClick: Boolean,
        stereo: Boolean
    ) {
        if (!isLoaded) return
        runCatching { nativeStartRecording(includeInput, includeVs, includeClick, stereo) }
    }

    fun stopRecording() {
        if (!isLoaded) return
        runCatching { nativeStopRecording() }
    }

    fun isRecording(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsRecording() }.getOrDefault(false)
    }

    fun drainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int {
        if (!isLoaded || outBuffer.isEmpty() || maxSamples <= 0) return 0
        val safeMax = minOf(maxSamples, outBuffer.size)
        return runCatching { nativeDrainRecordingBuffer(outBuffer, safeMax) }.getOrDefault(0)
    }

    // ========================================================================
    // Etapa 4 — Relógio da gravação e latência de hardware/USB
    // ========================================================================

    /**
     * Instante (base System.nanoTime / CLOCK_MONOTONIC) em que a amostra 0 da gravação soou no fone
     * (gravação só de VS/Click) ou chegou ao conversor da entrada (gravação com Joyo/interface).
     * -1 enquanto a 1ª amostra não saiu ou o Android ainda não entregou timestamp confiável.
     */
    fun getRecordingStartTimeNanos(): Long {
        if (!isLoaded) return -1L
        return runCatching { nativeGetRecordingStartTimeNanos() }.getOrDefault(-1L)
    }

    /**
     * v7.3 (A/V do MP4): instante (CLOCK_MONOTONIC) do quadro [offset] da gravação — ADC da entrada ou DAC da saída,
     * pelo timestamp mais recente do Oboe (acompanha a deriva do relógio da interface). -1 se indisponível.
     */
    fun getRecordingFrameTimeNanos(offset: Long): Long {
        if (!isLoaded) return -1L
        return runCatching { nativeGetRecordingFrameTimeNanos(offset) }.getOrDefault(-1L)
    }

    /** v7.3: amostras da gravação que não couberam no anel (dreno atrasado). */
    fun getRecordingDroppedSamples(): Long {
        if (!isLoaded) return 0L
        return runCatching { nativeGetRecordingDroppedSamples() }.getOrDefault(0L)
    }

    /** v7.3: true quando a gravação é conduzida pela entrada (ADC); false = pela saída (VS/Click no DAC). */
    fun isRecordingDrivenByInput(): Boolean {
        if (!isLoaded) return false
        return runCatching { nativeIsRecordingDrivenByInput() }.getOrDefault(false)
    }

    /** Latências medidas pelo Oboe e compensação ida-e-volta aplicada ao VS/Click na gravação com entrada. */
    fun getAudioClockInfo(): AudioClockInfo {
        if (!isLoaded) return AudioClockInfo()
        val raw = runCatching { nativeGetAudioClockInfo() }.getOrNull() ?: return AudioClockInfo()
        if (raw.size < 5) return AudioClockInfo()
        return AudioClockInfo(
            outputLatencyMs = raw[0],
            inputLatencyMs = raw[1],
            roundTripMs = raw[2],
            timestampsValid = raw[3] >= 0.5f,
            latencyTrimMs = raw[4]
        )
    }

    /** Ajuste fino manual (ms, ±250) da latência da interface USB na gravação com entrada. */
    /** v7.1 (Frente 3): 0 = Áudio Puro (bypass total, padrão), 1 = Áudio Mixado. Ignorado durante a gravação. */
    fun setRecordingMode(mode: Int) {
        if (!isLoaded) return
        runCatching { nativeSetRecordingMode(mode) }
    }

    fun getRecordingMode(): Int = if (!isLoaded) 0 else runCatching { nativeGetRecordingMode() }.getOrDefault(0)

    /** v7.1: reverb/sala do Áudio Mixado ([mix] e [roomSize] de 0 a 1). */
    fun setRecordingReverb(mix: Float, roomSize: Float) {
        if (!isLoaded) return
        runCatching { nativeSetRecordingReverb(mix.coerceIn(0f, 1f), roomSize.coerceIn(0f, 1f)) }
    }

    fun setRecordingLatencyTrimMs(trimMs: Float) {
        if (!isLoaded) return
        val safe = if (trimMs.isFinite()) trimMs.coerceIn(-250f, 250f) else 0f
        runCatching { nativeSetRecordingLatencyTrimMs(safe) }
    }

    // ========================================================================
    // Declarações JNI Externas (Mapeadas em jni_bridge.cpp)
    // ========================================================================

    private external fun nativeStartEngine(enableInput: Boolean, enableOutput: Boolean): Boolean
    private external fun nativeStopEngine()
    private external fun nativeRestartOnDeviceChange()
    private external fun nativeSetInputEnabled(enabled: Boolean)
    private external fun nativeSetOutputEnabled(enabled: Boolean)
    private external fun nativeIsInputEnabled(): Boolean
    private external fun nativeIsOutputEnabled(): Boolean
    private external fun nativeIsOutputStreamActive(): Boolean
    private external fun nativeIsInputStreamActive(): Boolean

    private external fun nativeSetMetronomePlaying(playing: Boolean)
    private external fun nativeSetBpm(bpm: Float)
    private external fun nativeSetManualBpm(bpm: Float)
    private external fun nativeSetAutoSyncBpmEnabled(enabled: Boolean)
    private external fun nativeIsAutoSyncBpmEnabled(): Boolean
    private external fun nativeSetAutoSyncSource(sourceMode: Int)
    private external fun nativeGetAutoSyncSource(): Int
    private external fun nativeSetAutoSyncBandMode(bandMode: Int)
    private external fun nativeGetAutoSyncBandMode(): Int
    private external fun nativeSetAutoSyncSensitivity(sensitivity: Float)
    private external fun nativeGetAutoSyncSensitivity(): Float
    private external fun nativeGetAutoSyncConfidence(): Float
    private external fun nativeGetBpm(): Float
    private external fun nativeGetDetectedBpm(): Float
    private external fun nativeGetDetectedSubdivision(): Int
    private external fun nativeGetDetectedTimeSigNumerator(): Int
    private external fun nativeGetDetectedTimeSigDenominator(): Int
    private external fun nativeGetCurrentBarNumber(): Int
    private external fun nativeHasBeatMapMeterChanges(): Boolean
    private external fun nativeHasBeatMapSubdivisionChanges(): Boolean
    private external fun nativeIsBeatMapConfidenceHigh(): Boolean
    private external fun nativeGetBeatMapRegularityScore(): Float
    private external fun nativeGetBeatMapLockMode(): Int
    private external fun nativeGetSixEightFeelMode(): Int
    private external fun nativeIsDetectedTernaryGroup(): Boolean
    private external fun nativeGetDetectedBeatCounter(): Int
    private external fun nativeResetBeatDetector()
    private external fun nativeSetBeatMapLockMode(lockMode: Int)
    private external fun nativeSetSixEightFeelMode(feelMode: Int)
    private external fun nativeSetBeatMapDownbeatAtCurrentPos()
    private external fun nativeShiftBeatMapPhaseMs(deltaMs: Float)
    private external fun nativeScaleBeatMapTempo(factor: Float)
    private external fun nativeReanalyzeCurrentVs(forceVariableMap: Boolean)
    private external fun nativeStartCountIn(bars: Int, startVsAfter: Boolean, keepClickAfter: Boolean)
    private external fun nativeIsCountingIn(): Boolean
    private external fun nativeGetCountInBeatsRemaining(): Int
    private external fun nativeSetTimeSignature(numerator: Int, denominator: Int)
    private external fun nativeSetManualTimeSignature(numerator: Int, denominator: Int)
    private external fun nativeGetTimeSigNumerator(): Int
    private external fun nativeGetTimeSigDenominator(): Int
    private external fun nativeSetSubdivision(subdivision: Int)
    private external fun nativeSetManualSubdivision(subdivision: Int)
    private external fun nativeGetSubdivision(): Int
    private external fun nativeClearManualRhythmOverrides()
    private external fun nativeSetAccentFirstBeat(enabled: Boolean)
    private external fun nativeSetCompoundTurn(enabled: Boolean)
    private external fun nativeGetCompoundSectionState(): Int
    private external fun nativeSetClickVolume(volume: Float)
    private external fun nativeSetClickRouting(mode: Int)
    private external fun nativeGetCurrentBeat(): Int
    private external fun nativeIsMetronomePlaying(): Boolean
    private external fun nativeIsAccentFirstBeat(): Boolean

    private external fun nativeLoadVsTrack(pcmData: ShortArray, numFrames: Int, channels: Int)
    private external fun nativeUnloadVsTrack()
    private external fun nativeSetVsPlaying(playing: Boolean)
    private external fun nativePauseVsWithFade()
    private external fun nativeSetPauseFadeMs(ms: Int)
    private external fun nativeResumeVsFromFade(): Boolean
    private external fun nativeIsVsFading(): Boolean
    private external fun nativeSeekVs(positionSec: Float)
    private external fun nativeSetVsVolume(volume: Float)
    private external fun nativeSetVsRouting(mode: Int)
    private external fun nativeSetVsPlaybackRate(rate: Float)
    private external fun nativeSetVsLoop(enabled: Boolean, startSec: Float, endSec: Float)
    private external fun nativeGetVsPositionSec(): Float
    private external fun nativeGetVsDurationSec(): Float
    private external fun nativeIsVsPlaying(): Boolean
    private external fun nativeGetVsNaturalEndCount(): Int
    private external fun nativeSetClickStopsAtVsEnd(stops: Boolean)
    private external fun nativeIsVsBeatMapReady(): Boolean
    private external fun nativeIsVsBeatMapAnalysisBusy(): Boolean
    private external fun nativeHasVsTrack(): Boolean
    private external fun nativeGetVsBeatMapFirstBeatSample(): Long
    private external fun nativeExportVsBeatMapJson(): String?
    private external fun nativeImportVsBeatMapJson(jsonStr: String): Boolean

    private external fun nativeSetMasterVolume(volume: Float)
    private external fun nativeSetInputMonitorEnabled(enabled: Boolean)
    private external fun nativeIsInputMonitorEnabled(): Boolean
    private external fun nativeSetInputMonitorVolume(volume: Float)
    private external fun nativeGetInputMonitorVolume(): Float
    private external fun nativeSetInputGainDb(gainDb: Float)
    private external fun nativeSetEqBandsDb(lowDb: Float, midDb: Float, highDb: Float)
    private external fun nativeSetDynamics(
        hpfEnabled: Boolean,
        gateEnabled: Boolean,
        compEnabled: Boolean,
        limiterEnabled: Boolean
    )
    private external fun nativeSetGateThresholdDb(thresholdDb: Float)
    private external fun nativeGetGateThresholdDb(): Float

    private external fun nativeGetInputLevelDb(): Float
    private external fun nativeGetCompressorGrDb(): Float
    private external fun nativeGetDetectedPitchHz(): Float
    private external fun nativeGetOutputSampleRate(): Int
    private external fun nativeGetInputSampleRate(): Int
    private external fun nativeGetInputChannelCount(): Int

    private external fun nativePlayReferenceTone(freqHz: Float, durationSec: Float)
    private external fun nativePlayStartupRockRiff()

    private external fun nativeStartRecording(
        includeInput: Boolean,
        includeVs: Boolean,
        includeClick: Boolean,
        stereo: Boolean
    )
    private external fun nativeStopRecording()
    private external fun nativeIsRecording(): Boolean
    private external fun nativeDrainRecordingBuffer(outBuffer: ShortArray, maxSamples: Int): Int
    private external fun nativeGetRecordingStartTimeNanos(): Long
    private external fun nativeGetRecordingFrameTimeNanos(offset: Long): Long
    private external fun nativeGetRecordingDroppedSamples(): Long
    private external fun nativeIsRecordingDrivenByInput(): Boolean
    private external fun nativeGetAudioClockInfo(): FloatArray
    private external fun nativeGetOutputStreamStats(): IntArray
    private external fun nativeTakeCallbackTiming(): FloatArray
    private external fun nativeSetRecordingLatencyTrimMs(trimMs: Float)
    private external fun nativeSetRecordingMode(mode: Int)
    private external fun nativeGetRecordingMode(): Int
    private external fun nativeSetRecordingReverb(mix: Float, roomSize: Float)
}

/** Etapa 4 — leitura dos relógios do Oboe (valores negativos = ainda não medido). */
data class AudioClockInfo(
    val outputLatencyMs: Float = -1f,
    val inputLatencyMs: Float = -1f,
    val roundTripMs: Float = -1f,
    val timestampsValid: Boolean = false,
    val latencyTrimMs: Float = 0f
)
