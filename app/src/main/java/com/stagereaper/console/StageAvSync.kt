package com.stagereaper.console

import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * v7.3 (Aba Vídeo) — sincronia áudio/vídeo do MP4. Núcleo puro (sem Android), testado na JVM.
 *
 * Linha do tempo única: nanossegundos de CLOCK_MONOTONIC (System.nanoTime / AAudio getTimestamp(CLOCK_MONOTONIC)).
 * - Vídeo: o timestamp do quadro é o do sensor (início da exposição), em CLOCK_BOOTTIME ou CLOCK_MONOTONIC conforme a
 *   câmera. A base é detectada pela proximidade com os dois relógios (o SENSOR_INFO_TIMESTAMP_SOURCE só desempata) e
 *   convertida para MONOTONIC com a ponte elapsedRealtimeNanos − nanoTime medida no mesmo instante.
 * - Áudio: o instante físico de cada quadro PCM vem do timestamp do Oboe (ADC da entrada ou DAC da saída).
 * - t = 0 do MP4 = 1º quadro de vídeo escrito (IDR). O áudio anterior é descartado; se o áudio começou depois,
 *   entra atrasado pela linha de atraso. A compensação vale SÓ para o MP4 (o monitor ao vivo não passa por aqui).
 */

/** Detecção e conversão da base de tempo da câmera. */
internal object AvClock {
    enum class CameraBase { MONOTONIC, BOOTTIME }

    /**
     * Base do relógio do quadro. A câmera pode declarar REALTIME/UNKNOWN de forma errada; o que decide é de qual relógio
     * o quadro recém-chegado está mais perto. Se o aparelho nunca dormiu (relógios iguais em ±2 ms) tanto faz.
     */
    fun detectCameraBase(frameNs: Long, monoNowNs: Long, bootNowNs: Long, halSaysRealtime: Boolean): CameraBase {
        if (abs(bootNowNs - monoNowNs) < 2_000_000L) {
            return if (halSaysRealtime) CameraBase.BOOTTIME else CameraBase.MONOTONIC
        }
        return if (abs(bootNowNs - frameNs) < abs(monoNowNs - frameNs)) CameraBase.BOOTTIME else CameraBase.MONOTONIC
    }

    /** Quadro da câmera → CLOCK_MONOTONIC. [bootMinusMonoNs] = elapsedRealtimeNanos − nanoTime no mesmo instante. */
    fun cameraToMonoNs(frameNs: Long, base: CameraBase, bootMinusMonoNs: Long): Long =
        if (base == CameraBase.BOOTTIME) frameNs - bootMinusMonoNs else frameNs
}

/** Instante escolhido para o início de uma trilha e se veio de relógio de hardware confiável. */
internal data class AvStart(val ns: Long, val trusted: Boolean, val note: String)

/** Decisão de alinhamento do áudio no 1º quadro de vídeo. */
internal data class AvAnchor(
    val v0Ns: Long,
    val a0Ns: Long,
    val trimFrames: Long,
    val dropFrames: Long,
    val delayFrames: Long,
    /** true quando o início do áudio veio do timestamp do Oboe: só então a correção de deriva usa o relógio. */
    val clockTrusted: Boolean
) {
    val skewMs: Double get() = (v0Ns - a0Ns) / 1e6
}

internal object AvAligner {
    const val MAX_DELAY_MS = 2500L
    private const val MS = 1_000_000L

    /**
     * Início do vídeo. [encoderPtsNs] = PTS do 1º quadro codificado (timestamp do sensor), [arrivalMonoNs] = quando o
     * quadro saiu do encoder. Válido se ficou entre 1,5 s antes e 1 ms depois da chegada. [centerOffsetNs] desloca do
     * início da exposição para o centro do quadro (exposição/2 + rolling shutter/2), quando a câmera informa.
     */
    fun pickVideoStart(
        encoderPtsNs: Long,
        arrivalMonoNs: Long,
        bootNowNs: Long,
        halSaysRealtime: Boolean,
        frameIntervalNs: Long,
        centerOffsetNs: Long
    ): AvStart {
        val base = AvClock.detectCameraBase(encoderPtsNs, arrivalMonoNs, bootNowNs, halSaysRealtime)
        val mono = AvClock.cameraToMonoNs(encoderPtsNs, base, bootNowNs - arrivalMonoNs)
        val ok = mono <= arrivalMonoNs + MS && mono >= arrivalMonoNs - 1_500 * MS
        return if (ok) {
            AvStart(mono + centerOffsetNs.coerceIn(0L, 100 * MS), true, "câmera ${base.name}")
        } else {
            // Base desconhecida: o quadro foi captado pelo menos ~2 quadros antes de sair do encoder
            AvStart(arrivalMonoNs - 2 * frameIntervalNs, false, "câmera estimada")
        }
    }

    /**
     * Início do áudio. [upperNs] = limite pela chegada: a amostra 0 entrou no anel do app no máximo neste instante
     * (hora do 1º dreno − duração do que veio nele). Entrada: o ADC captou antes disso (até 300 ms). Saída (só VS/Click):
     * o DAC tocou depois (até 600 ms). Fora disso o timestamp do Android é rejeitado e a latência medida é usada.
     */
    fun pickAudioStart(tsNs: Long, upperNs: Long, inputDriven: Boolean, inLatNs: Long, outLatNs: Long): AvStart {
        if (inputDriven) {
            if (tsNs > 0L && tsNs <= upperNs + 2 * MS && tsNs >= upperNs - 300 * MS) return AvStart(tsNs, true, "ADC (Oboe)")
            return AvStart(upperNs - inLatNs.coerceIn(0L, 200 * MS), false, "ADC estimado")
        }
        if (tsNs > 0L && tsNs >= upperNs - 20 * MS && tsNs <= upperNs + 600 * MS) return AvStart(tsNs, true, "DAC (Oboe)")
        return AvStart(upperNs + outLatNs.coerceIn(0L, 300 * MS), false, "DAC estimado")
    }

    /**
     * Quadros de áudio a descartar (áudio começou antes do vídeo) ou a atrasar (começou depois). [trimMs] positivo
     * atrasa o som no MP4. [trimmedFrames] = quadros mais antigos já descartados pela fila (câmera lenta para abrir).
     */
    fun decide(video: AvStart, audio: AvStart, trimMs: Int, sampleRate: Int, trimmedFrames: Long): AvAnchor {
        val trimFrames = (trimMs.toDouble() * sampleRate / 1000.0).roundToLong()
        val delta = ((video.ns - audio.ns).toDouble() * sampleRate / 1e9).roundToLong() - trimFrames - trimmedFrames
        val maxDelay = MAX_DELAY_MS * sampleRate / 1000L
        return if (delta >= 0L) {
            AvAnchor(video.ns, audio.ns, trimFrames, delta, 0L, audio.trusted)
        } else {
            AvAnchor(video.ns, audio.ns, trimFrames, 0L, minOf(-delta, maxDelay), audio.trusted)
        }
    }
}

/**
 * Linha de atraso de PCM (anel pré-carregado com silêncio): a saída é a entrada atrasada em [delayFrames] quadros.
 * Usada só no áudio que vai para o MP4. O que sobra no anel ao parar é cortado (o vídeo terminou junto).
 */
internal class PcmDelayLine(delayFrames: Int, channels: Int) {
    private val size = maxOf(0, delayFrames) * maxOf(1, channels)
    private val ring = ShortArray(maxOf(1, size))
    private var pos = 0

    /** Processa no lugar os [count] primeiros valores de [buf]. */
    fun process(buf: ShortArray, count: Int) {
        if (size == 0) return
        for (i in 0 until count) {
            val out = ring[pos]
            ring[pos] = buf[i]
            buf[i] = out
            pos++
            if (pos == size) pos = 0
        }
    }
}

/**
 * Deriva de relógio (interface USB × celular): compara onde cada quadro DEVERIA cair na linha do tempo (pelo relógio do
 * hardware) com onde ele caiu (contagem de amostras). Pequenos desvios: ±1 quadro por vez, só fora da zona morta;
 * saltos grandes (amostras perdidas no anel) sustentados: corrige de uma vez.
 */
internal class AvDriftCorrector(sampleRate: Int, deadbandMs: Double = 2.0, jumpMs: Double = 40.0, rebaseMs: Double = 500.0) {
    private val deadband = deadbandMs * sampleRate / 1000.0
    private val jump = jumpMs * sampleRate / 1000.0
    /** v7.3 (auditoria): acima disto não é deriva nem amostra perdida — é o motor reabrindo o stream (USB plugada/
     *  desplugada, rota trocada): o contador de quadros recomeça e o relógio salta. Reancora, sem mexer no áudio. */
    private val rebase = rebaseMs * sampleRate / 1000.0
    private var base = Double.NaN
    private var ema = Double.NaN
    private var jumpCount = 0

    /** [errFrames] = posição ideal − posição real. Retorna quadros a inserir (+) ou remover (−) agora. */
    fun update(errFrames: Double): Int {
        if (base.isNaN()) {
            base = errFrames
            return 0
        }
        val e = errFrames - base
        if (abs(e) > rebase) {
            base = errFrames
            ema = Double.NaN
            jumpCount = 0
            return 0
        }
        if (abs(e) > jump) {
            if (++jumpCount >= 3) {
                jumpCount = 0
                ema = 0.0
                return e.roundToLong().toInt()
            }
            return 0
        }
        jumpCount = 0
        ema = if (ema.isNaN()) e else ema + 0.05 * (e - ema)
        if (ema > deadband) {
            ema -= 1.0
            return 1
        }
        if (ema < -deadband) {
            ema += 1.0
            return -1
        }
        return 0
    }
}

/** PTS estritamente crescente para o MediaMuxer (MPEG4Writer derruba o processo com PTS repetido/voltando). */
internal class MonotonicPts {
    var last = Long.MIN_VALUE
        private set

    fun next(ptsUs: Long): Long {
        val v = if (ptsUs <= last) last + 1 else maxOf(0L, ptsUs)
        last = v
        return v
    }

    fun reset() {
        last = Long.MIN_VALUE
    }
}
