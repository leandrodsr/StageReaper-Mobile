package com.stagereaper.console

/**
 * v7.3 (Aba Vídeo): caminho do PCM até o encoder AAC do MP4 — fila até o 1º quadro de vídeo, descarte do áudio
 * anterior a ele, linha de atraso, correção de deriva e entrega em quadros inteiros. Sem Android (testado na JVM).
 *
 * Índices: "quadro de entrada" = quadro recebido do motor (contando os descartados); "quadro de saída" = quadro
 * entregue ao encoder, cujo PTS é saída / taxa (t = 0 no 1º quadro de vídeo).
 */
internal class AvAudioFeeder(
    private val sampleRate: Int,
    private val channels: Int,
    private val sink: (ShortArray, Int) -> Unit
) {
    private val maxQueueSamples = sampleRate.toLong() * channels * 6L
    private val queue = ArrayDeque<ShortArray>()
    private var queuedSamples = 0L
    private var carry: ShortArray = ShortArray(0)
    private var dropRemaining = 0L
    private var delay: PcmDelayLine? = null
    private var drift: AvDriftCorrector? = null
    private var pendingCorrection = 0
    private var netCorrection = 0L

    var anchor: AvAnchor? = null
        private set
    /** Quadros mais antigos descartados pela fila antes da decisão. */
    var trimmedFrames = 0L
        private set
    /** Quadros recebidos do motor (inteiros). */
    var inputFrames = 0L
        private set
    /** Quadros entregues ao encoder (define o PTS do próximo). */
    var outputFrames = 0L
        private set
    val decided: Boolean get() = anchor != null
    val correctionFrames: Long get() = netCorrection

    /** PCM intercalado do motor. Antes da decisão fica na fila (até 6 s; o mais antigo sai primeiro). */
    fun push(chunk: ShortArray, count: Int) {
        val whole = takeWholeFrames(chunk, count) ?: return
        inputFrames += whole.size / channels
        if (anchor == null) {
            queue.addLast(whole)
            queuedSamples += whole.size
            while (queuedSamples > maxQueueSamples && queue.isNotEmpty()) {
                val old = queue.removeFirst()
                queuedSamples -= old.size
                trimmedFrames += old.size / channels
            }
            return
        }
        feed(whole)
    }

    /** Aplica a decisão (descarte ou atraso) e libera a fila. [driftEnabled] liga a correção pelo relógio. */
    fun decide(a: AvAnchor, driftEnabled: Boolean) {
        if (anchor != null) return
        anchor = a
        dropRemaining = a.dropFrames * channels
        if (a.delayFrames > 0L) delay = PcmDelayLine(a.delayFrames.toInt(), channels)
        if (driftEnabled && a.clockTrusted) drift = AvDriftCorrector(sampleRate)
        while (queue.isNotEmpty()) feed(queue.removeFirst())
        queuedSamples = 0L
    }

    /**
     * Relógio do hardware: [inputFrame] (índice de entrada) foi captado/tocado em [hwNs] (CLOCK_MONOTONIC). Agenda
     * inserção/remoção de quadros para o áudio seguir a linha do tempo do vídeo em gravações longas.
     */
    fun onClock(inputFrame: Long, hwNs: Long) {
        val a = anchor ?: return
        val d = drift ?: return
        if (hwNs <= 0L) return
        val ideal = (hwNs - a.v0Ns).toDouble() * sampleRate / 1e9 + a.trimFrames
        val actual = (inputFrame - trimmedFrames - a.dropFrames + a.delayFrames + netCorrection + pendingCorrection).toDouble()
        pendingCorrection += d.update(ideal - actual)
    }

    private fun takeWholeFrames(chunk: ShortArray, count: Int): ShortArray? {
        if (count <= 0) return null
        val total = carry.size + count
        val usable = (total / channels) * channels
        if (usable == 0) {
            carry = carry + chunk.copyOf(count)
            return null
        }
        val out = ShortArray(usable)
        carry.copyInto(out, 0, 0, minOf(carry.size, usable))
        val fromChunk = usable - carry.size
        chunk.copyInto(out, carry.size, 0, fromChunk)
        carry = chunk.copyOfRange(fromChunk, count)
        return out
    }

    private fun feed(whole: ShortArray) {
        var start = 0
        if (dropRemaining > 0L) {
            val d = minOf(dropRemaining, whole.size.toLong()).toInt()
            dropRemaining -= d
            start = d
        }
        if (start >= whole.size) return
        val data = if (start == 0) whole else whole.copyOfRange(start, whole.size)
        delay?.process(data, data.size)
        emit(applyCorrection(data))
    }

    /** Deriva: +n repete o último quadro n vezes; −n remove n quadros do fim (limitado ao bloco). */
    private fun applyCorrection(data: ShortArray): ShortArray {
        val c = pendingCorrection
        if (c == 0) return data
        val frames = data.size / channels
        if (c > 0) {
            val n = minOf(c, 4800)
            val out = data.copyOf(data.size + n * channels)
            for (k in 0 until n) {
                for (ch in 0 until channels) out[data.size + k * channels + ch] = data[data.size - channels + ch]
            }
            pendingCorrection -= n
            netCorrection += n
            return out
        }
        val n = minOf(-c, frames - 1)
        if (n <= 0) return data
        pendingCorrection += n
        netCorrection -= n
        return data.copyOf(data.size - n * channels)
    }

    private fun emit(data: ShortArray) {
        if (data.isEmpty()) return
        sink(data, data.size)
        outputFrames += data.size / channels
    }
}
