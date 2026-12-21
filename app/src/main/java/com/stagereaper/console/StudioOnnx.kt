package com.stagereaper.console

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.providers.NNAPIFlags
import android.content.Context
import java.util.EnumSet

/**
 * v7.0 Estúdio — Etapa 7.4: ponte JNI do núcleo de transcrição (StudioTranscribe.cpp). Só funções novas.
 * Tudo aqui roda numa thread de trabalho (nunca no callback de áudio nem na UI).
 */
object StudioTranscribeNative {
    /** Passo entre janelas do Demucs (amostras a 44,1 kHz): overlap 25% (separate.py) e 50% (HD). */
    const val DEMUCS_STRIDE_QUARTER = 257985
    const val DEMUCS_STRIDE_HALF = 171990
    private val ready: Boolean get() = NativeAudioBridge.isLoaded

    fun midSide(pcmPath: String, channels: Int, outMid: String, outSide: String): Boolean =
        ready && runCatching { nativeTxMidSide(pcmPath, channels, outMid, outSide) }.getOrDefault(false)

    fun pcmToMono22k(pcmPath: String, channels: Int, outPath: String): Boolean =
        ready && runCatching { nativeTxPcmToMono22k(pcmPath, channels, outPath) }.getOrDefault(false)

    /** Quádruplas (início s, fim s, MIDI, amplitude). [monoMode]: 0 = polifônico, 1 = mais grave, 2 = mais forte, 3 = polifônico sem harmônicos fantasmas. */
    fun basicPitchNotes(
        note: FloatArray, onset: FloatArray, frames: Int, onsetThreshold: Float, frameThreshold: Float,
        minNoteFrames: Int, minMidi: Int, maxMidi: Int, monoMode: Int
    ): FloatArray = if (!ready) FloatArray(0) else runCatching {
        nativeTxBasicPitchNotes(note, onset, frames, onsetThreshold, frameThreshold, minNoteFrames, minMidi, maxMidi, monoMode)
    }.getOrDefault(FloatArray(0))

    /** Entrada do Beat This!: log-mel 128 bandas a 50 quadros/s ([quadros × 128]). */
    fun beatThisMel(path22k: String): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxBeatThisMel(path22k) }.getOrDefault(FloatArray(0))

    fun beatThisPeaks(logits: FloatArray): DoubleArray =
        if (!ready) DoubleArray(0) else runCatching { nativeTxBeatThisPeaks(logits) }.getOrDefault(DoubleArray(0))

    /** Ataques (s) de um stem isolado — re-articulação de notas repetidas. */
    fun onsets(path22k: String, k: Float): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxOnsets(path22k, k) }.getOrDefault(FloatArray(0))

    /**
     * v7.1 (Frente 6a): .beatmap v5 do MESMO analisador do Palco (SmartBeatFlywheel) rodado no stem de bateria
     * (+ baixo) da IA. "" = mapa não utilizável. Não toca no motor nem na faixa carregada.
     */
    fun stemBeatMap(drumsPath: String, drumsRate: Int, bassPath: String?, bassRate: Int, trackFrames: Long, sixEightPref: Int = 0): String =
        if (!ready) "" else runCatching { nativeTxStemBeatMap(drumsPath, drumsRate, bassPath, bassRate, trackFrames, sixEightPref) }.getOrDefault("")

    /** Pares (raiz 0–11 ou -1, qualidade 0 = "5", 1 = maior, 2 = menor) por batida. */
    fun chords(note: FloatArray, frames: Int, beatSec: DoubleArray): IntArray =
        if (!ready) IntArray(0) else runCatching { nativeTxChords(note, frames, beatSec) }.getOrDefault(IntArray(0))

    /** Triplas (tempo s, tecla GM, velocidade 0–1). */
    fun drums(path22k: String, isolated: Boolean, sensitivity: Float): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxDrums(path22k, isolated, sensitivity) }.getOrDefault(FloatArray(0))

    /** v7.4.11: PCM 48 kHz → mono 44,1 kHz em banda cheia (entrada da bateria neural). */
    fun pcmToMono44k(pcmPath: String, channels: Int, outPath: String): Boolean =
        ready && runCatching { nativeTxPcmToMono44k(pcmPath, channels, outPath) }.getOrDefault(false)

    /** Entrada do ADTOF Frame_RNN: espectrograma log de 84 bandas a 100 quadros/s ([quadros × 84]). */
    fun adtofSpec(path44k: String): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxAdtofSpec(path44k) }.getOrDefault(FloatArray(0))

    /** v6.2: bandas do log-mel do MuScriptor. */
    const val MU_MEL_BINS = 512

    /** v6.2: log-mel [501 × 512] de um bloco de 5 s a 16 kHz (entrada do cond.onnx do MuScriptor). */
    fun muMel(chunk16k: FloatArray): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeMuMel(chunk16k) }.getOrDefault(FloatArray(0))

    /** v6.2: true = manter a nota da guitarra (o stem dela não é dominado por teclado + outros no trecho). */
    fun dominanceGate(stemPath: String, refA: String, refB: String, sampleRate: Int, startEnd: FloatArray, ratio: Float): BooleanArray =
        if (!ready) BooleanArray(startEnd.size / 2) { true }
        else runCatching { nativeTxDominanceGate(stemPath, refA, refB, sampleRate, startEnd, ratio) }
            .getOrDefault(BooleanArray(startEnd.size / 2) { true })

    /** v6.1: parte harmônica (HPSS) do stem → arquivo novo. */
    fun hpss(inPath: String, outPath: String): Boolean =
        ready && runCatching { nativeTxHpss(inPath, outPath) }.getOrDefault(false)

    /** v6.1: true = manter a nota (o stem soa de verdade no trecho); false = vazamento do separador. */
    fun leakGate(stemPath: String, mixPath: String, sampleRate: Int, startEnd: FloatArray, ratio: Float): BooleanArray =
        if (!ready) BooleanArray(startEnd.size / 2) { true }
        else runCatching { nativeTxLeakGate(stemPath, mixPath, sampleRate, startEnd, ratio) }.getOrDefault(BooleanArray(startEnd.size / 2) { true })

    fun resample(audio: FloatArray, inRate: Int, outRate: Int): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxResample(audio, inRate, outRate) }.getOrDefault(FloatArray(0))

    /** v6.1: f0 (Hz) + confiança a cada 10 ms → quádruplas (início s, fim s, midi, confiança). */
    fun f0Notes(hz: FloatArray, conf: FloatArray, threshold: Float, minMidi: Int, maxMidi: Int, minDurSec: Float,
                mergeGapSec: Float, median: Int, change: Float, octaveLock: Boolean, antiOctaveFrames: Int = 0): FloatArray =
        if (!ready) FloatArray(0) else runCatching {
            nativeTxF0Notes(hz, conf, threshold, minMidi, maxMidi, minDurSec, mergeGapSec, median, change, octaveLock, antiOctaveFrames)
        }.getOrDefault(FloatArray(0))

    /** v7.3 (PESTO calibrado): passa-banda vocal sem fase (85–1100 Hz) — só no stem de voz isolado. */
    fun vocalBandpass(audio: FloatArray, sampleRate: Int, lo: Float = 85f, hi: Float = 1100f): FloatArray =
        if (!ready) audio else runCatching { nativeTxVocalBandpass(audio, sampleRate, lo, hi) }.getOrDefault(audio)

    /** v7.3 (RMVPE Pro): mel 128 HTK em [128][T] a partir de 16 kHz mono; vazio se indisponível. */
    fun rmvpeMel(audio16: FloatArray): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxRmvpeMel(audio16) }.getOrDefault(FloatArray(0))

    /** v7.3 (RMVPE Pro): saliência [T][360] → [hz(T), confiança(T)]. */
    fun rmvpeDecode(salience: FloatArray, frames: Int): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxRmvpeDecode(salience, frames) }.getOrDefault(FloatArray(0))

    /** Triplas (tempo s, tecla GM 36/38/47/42/49, ativação 0–1) a partir das ativações [quadros × 5]. */
    fun adtofPeaks(act: FloatArray, frames: Int, sensitivity: Float): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxAdtofPeaks(act, frames, sensitivity) }.getOrDefault(FloatArray(0))

    /** v6.5: front-end do Transkun V2 ([quadros × 229 × 6]) de um segmento mono 44,1 kHz. */
    fun transkunFeatures(audio44k: FloatArray, freq2mels: FloatArray, windows: FloatArray): FloatArray =
        if (!ready) FloatArray(0) else runCatching { nativeTxTranskunFeatures(audio44k, freq2mels, windows) }.getOrDefault(FloatArray(0))

    /** v6.3: velocity MIDI (45–127) de cada golpe pelo pico RMS do áudio da bateria (mono 44,1 kHz). Vazio se falhar. */
    fun drumVelocities(path44k: String, times: FloatArray, keys: IntArray): IntArray =
        if (!ready || times.isEmpty()) IntArray(0)
        else runCatching { nativeTxDrumVelocities(path44k, times, keys) }.getOrDefault(IntArray(0))

    /** [deslocamento s, confiança 0–1]: positivo = [pathB] atrasado em relação a [pathA]. */
    fun align(pathA: String, pathB: String, maxLagSec: Double): DoubleArray =
        if (!ready) doubleArrayOf(0.0, 0.0) else runCatching { nativeTxAlign(pathA, pathB, maxLagSec) }
            .getOrDefault(doubleArrayOf(0.0, 0.0))

    /** V7.5 (S25): [overlapHalf] = janelas com sobreposição de 50% (HD); senão 25% como o separate.py. */
    fun demucsCreate(pcmPath: String, channels: Int, sources: Int, overlapHalf: Boolean = false): Long =
        if (!ready) 0L else runCatching {
            nativeDemucsCreate(pcmPath, channels, sources, if (overlapHalf) DEMUCS_STRIDE_HALF else DEMUCS_STRIDE_QUARTER)
        }.getOrDefault(0L)

    fun demucsSegments(handle: Long): Int = if (handle == 0L) 0 else nativeDemucsSegments(handle)
    fun demucsPrepare(handle: Long, k: Int, mix: java.nio.ByteBuffer, spec: java.nio.ByteBuffer, swapLR: Boolean = false): Boolean =
        handle != 0L && nativeDemucsPrepare(handle, k, mix, spec, swapLR)
    fun demucsConsume(
        handle: Long, k: Int, spec: java.nio.ByteBuffer, wave: java.nio.ByteBuffer, swapLR: Boolean = false, finalPass: Boolean = true
    ): Boolean = handle != 0L && nativeDemucsConsume(handle, k, spec, wave, swapLR, finalPass)
    fun demucsWriteSource(handle: Long, source: Int, outPath: String): Boolean =
        handle != 0L && nativeDemucsWriteSource(handle, source, outPath)
    fun demucsWriteSource44k(handle: Long, source: Int, outPath: String): Boolean =
        handle != 0L && runCatching { nativeDemucsWriteSource44k(handle, source, outPath) }.getOrDefault(false)
    fun demucsFree(handle: Long) {
        if (handle != 0L) nativeDemucsFree(handle)
    }

    /** v7.2.1: grava também cada fonte em estéreo 44,1 kHz s16le (uma por fonte), em fluxo. */
    fun demucsSetStereoSink(handle: Long, paths: List<String>): Boolean =
        handle != 0L && runCatching { nativeDemucsSetStereoSink(handle, paths.toTypedArray()) }.getOrDefault(false)
    fun demucsCloseStereoSink(handle: Long): Boolean =
        handle != 0L && runCatching { nativeDemucsCloseStereoSink(handle) }.getOrDefault(false)
    /** v7.2.1: stems 48 kHz com os quadros do VS e o resíduo em "Outros". Amostras saturadas (≥ 0) ou −1 em erro. */
    fun buildPlaybackStems(in44: List<String>, vsPath: String, out48: List<String>, otherIdx: Int): Long =
        if (!ready) -1L else runCatching {
            nativeBuildPlaybackStems(in44.toTypedArray(), vsPath, out48.toTypedArray(), otherIdx)
        }.getOrDefault(-1L)

    /**
     * V6.8: buffer direto ZERADO em memória nativa (calloc + NewDirectByteBuffer). No Android o
     * `ByteBuffer.allocateDirect` mora no heap gerenciado (limite 512 MB com largeHeap) — foi ele que derrubou o
     * MuScriptor large no S25 (261.881.875 bytes). Ordem nativa já aplicada. null = sem memória. Liberar com [directFree].
     */
    fun directAlloc(bytes: Long): java.nio.ByteBuffer? =
        if (!ready || bytes <= 0) null else runCatching { nativeDirectAlloc(bytes) }.getOrNull()?.order(java.nio.ByteOrder.nativeOrder())

    fun directFree(buf: java.nio.ByteBuffer?) {
        if (ready && buf != null) nativeDirectFree(buf)
    }

    /** V6.8: novo cache [blocks][newCap][row] com as [keep] primeiras posições de [old] (que continua vivo). */
    fun muKvGrow(old: java.nio.ByteBuffer?, blocks: Long, oldCap: Long, newCap: Long, keep: Long, rowBytes: Long): java.nio.ByteBuffer? =
        if (!ready) null else runCatching { nativeMuKvGrow(old, blocks, oldCap, newCap, keep, rowBytes) }.getOrNull()
            ?.order(java.nio.ByteOrder.nativeOrder())

    /** V6.8: kv_new [blocks][t][row] → posições [s, s+t) do cache [blocks][cap][row]. */
    fun muKvAppend(cache: java.nio.ByteBuffer, src: java.nio.ByteBuffer, blocks: Long, cap: Long, t: Long, s: Long, rowBytes: Long): Boolean =
        ready && nativeMuKvAppend(cache, src, blocks, cap, t, s, rowBytes)

    /** V6.8: [bytes vivos, pico] dos buffers de [directAlloc]; [resetPeak] recomeça o pico do valor atual. */
    fun directStats(resetPeak: Boolean = false): LongArray =
        if (!ready) longArrayOf(0, 0) else runCatching { nativeDirectStats(resetPeak) }.getOrDefault(longArrayOf(0, 0))

    private external fun nativeDirectAlloc(bytes: Long): java.nio.ByteBuffer?
    private external fun nativeDirectFree(buf: java.nio.ByteBuffer)
    private external fun nativeMuKvGrow(old: java.nio.ByteBuffer?, blocks: Long, oldCap: Long, newCap: Long, keep: Long, rowBytes: Long): java.nio.ByteBuffer?
    private external fun nativeMuKvAppend(cache: java.nio.ByteBuffer, src: java.nio.ByteBuffer, blocks: Long, cap: Long, t: Long, s: Long,
                                          rowBytes: Long): Boolean
    private external fun nativeDirectStats(resetPeak: Boolean): LongArray
    private external fun nativeTxMidSide(pcmPath: String, channels: Int, outMid: String, outSide: String): Boolean
    private external fun nativeTxPcmToMono22k(pcmPath: String, channels: Int, outPath: String): Boolean
    private external fun nativeTxBasicPitchNotes(
        note: FloatArray, onset: FloatArray, nFrames: Int, onsetThreshold: Float, frameThreshold: Float,
        minNoteFrames: Int, minMidi: Int, maxMidi: Int, monoMode: Int
    ): FloatArray
    private external fun nativeTxBeatThisMel(path22k: String): FloatArray
    private external fun nativeTxBeatThisPeaks(logits: FloatArray): DoubleArray
    private external fun nativeTxOnsets(path22k: String, k: Float): FloatArray
    private external fun nativeTxChords(note: FloatArray, nFrames: Int, beatSec: DoubleArray): IntArray
    private external fun nativeTxStemBeatMap(drumsPath: String, drumsRate: Int, bassPath: String?, bassRate: Int,
                                             trackFrames: Long, sixEightPref: Int): String
    private external fun nativeTxDrums(path22k: String, isolated: Boolean, sensitivity: Float): FloatArray
    private external fun nativeTxAlign(pathA: String, pathB: String, maxLagSec: Double): DoubleArray
    private external fun nativeDemucsCreate(pcmPath: String, channels: Int, sources: Int, stride: Int): Long
    private external fun nativeDemucsSegments(handle: Long): Int
    private external fun nativeDemucsPrepare(handle: Long, k: Int, mix: java.nio.ByteBuffer, spec: java.nio.ByteBuffer, swapLR: Boolean): Boolean
    private external fun nativeDemucsConsume(
        handle: Long, k: Int, spec: java.nio.ByteBuffer, wave: java.nio.ByteBuffer, swapLR: Boolean, finalPass: Boolean
    ): Boolean
    private external fun nativeDemucsWriteSource(handle: Long, source: Int, outPath: String): Boolean
    private external fun nativeDemucsFree(handle: Long)
    private external fun nativeTxPcmToMono44k(pcmPath: String, channels: Int, outPath: String): Boolean
    private external fun nativeTxAdtofSpec(path44k: String): FloatArray
    private external fun nativeTxHpss(inPath: String, outPath: String): Boolean
    private external fun nativeMuMel(chunk16k: FloatArray): FloatArray
    private external fun nativeTxDominanceGate(stemPath: String, refA: String, refB: String, sampleRate: Int, startEnd: FloatArray,
                                               ratio: Float): BooleanArray
    private external fun nativeTxLeakGate(stemPath: String, mixPath: String, sampleRate: Int, startEnd: FloatArray, ratio: Float): BooleanArray
    private external fun nativeTxResample(audio: FloatArray, inRate: Int, outRate: Int): FloatArray
    private external fun nativeTxVocalBandpass(audio: FloatArray, sampleRate: Int, lo: Float, hi: Float): FloatArray
    private external fun nativeTxRmvpeMel(audio16: FloatArray): FloatArray
    private external fun nativeTxRmvpeDecode(salience: FloatArray, frames: Int): FloatArray
    private external fun nativeTxF0Notes(hz: FloatArray, conf: FloatArray, threshold: Float, minMidi: Int, maxMidi: Int,
                                         minDurSec: Float, mergeGapSec: Float, median: Int, change: Float, octaveLock: Boolean, antiOctaveFrames: Int): FloatArray
    private external fun nativeTxAdtofPeaks(act: FloatArray, frames: Int, sensitivity: Float): FloatArray
    private external fun nativeDemucsWriteSource44k(handle: Long, source: Int, outPath: String): Boolean
    private external fun nativeDemucsSetStereoSink(handle: Long, paths: Array<String>): Boolean
    private external fun nativeDemucsCloseStereoSink(handle: Long): Boolean
    private external fun nativeBuildPlaybackStems(in44: Array<String>, vsPath: String, out48: Array<String>, otherIdx: Int): Long
    private external fun nativeTxTranskunFeatures(audio: FloatArray, freq2mels: FloatArray, windows: FloatArray): FloatArray
    private external fun nativeTxDrumVelocities(path44k: String, times: FloatArray, keys: IntArray): IntArray
}

/** Aceleração do ONNX Runtime escolhida pelo músico (o Auto testa e cai para a CPU sozinho). */
enum class StudioAccel(val label: String) {
    AUTO("Auto"),
    NNAPI("NNAPI"),
    CPU("CPU")
}

/**
 * v7.0 Estúdio — Etapa 7.4: um único ONNX Runtime (Basic Pitch embutido + separador neural opcional).
 * XNNPACK para as redes convolucionais/transformer no CPU (ARM NEON/dotprod), NNAPI opcional (NPU/GPU do
 * aparelho). Sessões sempre fora da UI thread.
 */
object StudioOnnx {
    const val BASIC_PITCH_ASSET = "models/basic_pitch_nmp.onnx"

    val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    /** Sessão + rótulo do acelerador efetivamente usado (para o relatório da transcrição). */
    class Session(
        val session: OrtSession,
        val accelerator: String,
        private val options: OrtSession.SessionOptions
    ) : AutoCloseable {
        private val open = java.util.concurrent.atomic.AtomicBoolean(true)
        init { live.incrementAndGet() }
        override fun close() {
            if (!open.compareAndSet(true, false)) return
            live.decrementAndGet()
            runCatching { session.close() }
            runCatching { options.close() }
        }
    }

    /** V6.8: sessões ainda abertas (o MuScriptor confere que o HTDemucs e os demais modelos já foram fechados). */
    private val live = java.util.concurrent.atomic.AtomicInteger(0)
    val openSessions: Int get() = live.get()

    /**
     * v6.1: teto do perfil de desempenho (Leve 2, Equilibrado 4, Estúdio HD 6). V6.8: sem o teto fixo de 6 — o teto é
     * só o do perfil e o número de núcleos (no S25, 8 núcleos, o Estúdio HD continua em 6 para os demais modelos).
     */
    internal fun threads(cap: Int = Int.MAX_VALUE): Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        .let { cores -> cores.coerceAtMost(StudioThermalMode.onnxCap(DevicePerformanceProfile.active, cores)) }
        .coerceAtMost(cap.coerceAtLeast(1))

    /** V6.8: [exact] = threads escolhidas pela calibração do MuScriptor (limitadas aos núcleos); [spinning] = espera ativa. */
    private fun resolveThreads(cap: Int, exact: Int?): Int =
        exact?.coerceIn(1, Runtime.getRuntime().availableProcessors().coerceAtLeast(1)) ?: threads(cap)

    private fun options(
        accel: StudioAccel, useXnnpack: Boolean, lowMemory: Boolean, nThreads: Int, spinning: Boolean, ortThreadsWithXnn: Int
    ): OrtSession.SessionOptions {
        val o = OrtSession.SessionOptions()
        if (lowMemory) {
            // Separador neural: sem arena nem plano de memória — o pico de RAM cai e nada fica retido entre janelas
            o.setCPUArenaAllocator(false)
            o.setMemoryPatternOptimization(false)
        }
        o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        // V7.5 (S25 G3): com XNNPACK o pool de threads é dele — o do ORT fica com [ortThreadsWithXnn] (1 = recomendação
        // oficial) e sem espera ativa; antes eram N + N threads girando no mesmo núcleo
        val xnn = accel == StudioAccel.AUTO && useXnnpack
        o.setIntraOpNumThreads(if (xnn) XnnPolicy.ortThreads(nThreads, ortThreadsWithXnn) else nThreads)
        // Sem espera ativa por padrão: as threads não ficam girando entre janelas (menos calor e bateria).
        // V6.8: só o decodificador do MuScriptor liga o spin (milhares de passos curtos seguidos, token a token).
        o.addConfigEntry("session.intra_op.allow_spinning", if (spinning && !xnn) "1" else "0")
        when (accel) {
            StudioAccel.NNAPI -> o.addNnapi(EnumSet.of(NNAPIFlags.USE_FP16))
            StudioAccel.AUTO -> if (useXnnpack) o.addXnnpack(mapOf("intra_op_num_threads" to nThreads.toString()))
            StudioAccel.CPU -> Unit
        }
        return o
    }

    /**
     * Cria a sessão tentando o acelerador pedido e caindo para XNNPACK/CPU se o aparelho recusar.
     * [bytes] (modelo embutido) ou [path] (pacote baixado). [maxThreads]: teto extra de threads da sessão.
     * V6.8: [exactThreads] fixa o número de threads (calibração do MuScriptor) e [spinning] liga a espera ativa.
     */
    fun open(
        bytes: ByteArray?, path: String?, accel: StudioAccel, lowMemory: Boolean = false, maxThreads: Int = Int.MAX_VALUE,
        exactThreads: Int? = null, spinning: Boolean = false,
        /** V7.5 (S25 G3): threads do ORT ao lado do XNNPACK (1 = oficial; o HTDemucs pede mais: ops fora do XNNPACK). */
        ortThreadsWithXnn: Int = 1,
        /** Modo pedido pelo usuário (para o relatório "pedido × real"); o MuScriptor abre em CPU mesmo com Auto pedido. */
        requested: StudioAccel = accel
    ): Session {
        val attempts = when (accel) {
            StudioAccel.NNAPI -> listOf(StudioAccel.NNAPI to false, StudioAccel.AUTO to true, StudioAccel.CPU to false)
            StudioAccel.AUTO -> listOf(StudioAccel.AUTO to true, StudioAccel.CPU to false)
            StudioAccel.CPU -> listOf(StudioAccel.CPU to false)
        }
        val n = resolveThreads(maxThreads, exactThreads)
        var last: Throwable? = null
        for ((mode, xnn) in attempts) {
            val opts = options(mode, xnn, lowMemory || DevicePerformanceProfile.active.lowMemory, n, spinning, ortThreadsWithXnn)
            try {
                val s = if (bytes != null) env.createSession(bytes, opts) else env.createSession(path!!, opts)
                val label = XnnPolicy.label(requested, mode, xnn, n, XnnPolicy.ortThreads(n, ortThreadsWithXnn), spinning)
                return Session(s, label, opts)
            } catch (t: Throwable) {
                last = t
                runCatching { opts.close() }
            }
        }
        throw IllegalStateException("ONNX Runtime não abriu o modelo: ${last?.message ?: "erro"}", last)
    }

    fun basicPitchBytes(context: Context): ByteArray =
        context.assets.open(BASIC_PITCH_ASSET).use { it.readBytes() }
}

/**
 * V7.5 (S25 G3) — divisão de threads entre XNNPACK e ONNX Runtime e o texto "pedido × real" de cada motor no relatório.
 * A documentação do ORT recomenda, com o XNNPACK, o pool do ORT em 1 thread e sem espera ativa; quando o modelo tem
 * operações pesadas que o XNNPACK não cobre (HTDemucs: LayerNorm/Transpose/atenção), o ORT fica com mais threads —
 * ainda sem spin — para essas ops não rodarem numa thread só.
 */
object XnnPolicy {
    /** Threads do ORT ao lado do XNNPACK: [wanted] limitado a 1…[n]. */
    fun ortThreads(n: Int, wanted: Int): Int = wanted.coerceIn(1, n.coerceAtLeast(1))

    /** Threads do ORT para o HTDemucs com XNNPACK: metade (ops fora do XNNPACK precisam de pool próprio). */
    fun demucsOrtThreads(n: Int): Int = (n / 2).coerceAtLeast(1)

    fun label(requested: StudioAccel, real: StudioAccel, xnn: Boolean, n: Int, ortWithXnn: Int, spinning: Boolean): String {
        val realText = when {
            real == StudioAccel.NNAPI -> "NNAPI (FP16)"
            xnn -> "XNNPACK $n threads + ORT $ortWithXnn sem spin"
            else -> "CPU $n threads" + if (spinning) " · spin" else ""
        }
        return "pedido ${requested.label} → $realText"
    }
}
