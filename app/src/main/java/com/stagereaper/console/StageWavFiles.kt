package com.stagereaper.console

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * v7.1.9 — WAV PCM 16 bits da cabine de gravação, sem Android (testado em `WavFilesTest`).
 *
 *  • A2: reparo de WAV órfão — se o app morrer gravando (falta de memória, bateria), o cabeçalho fica com tamanho 0.
 *    Na abertura seguinte o tamanho é recalculado pelo arquivo (só no cabeçalho canônico de 44 bytes que o app grava).
 *  • M2: divisão automática ao chegar perto de 2 GB (o campo de tamanho do WAV é de 32 bits com sinal em muitos
 *    players): fecha a parte 1 e abre `_parte2.wav` sem perder amostra nem cortar a gravação.
 *  • M7: falha ao fechar o cabeçalho não é engolida — volta como "reparo pendente" para avisar o usuário.
 */
object WavFiles {
    const val HEADER_BYTES = 44
    /** Teto por arquivo: 2 GiB − 1 MiB de folga (o campo RIFF guarda 36 + dados). */
    const val MAX_DATA_BYTES: Long = 2L * 1024 * 1024 * 1024 - 1024 * 1024

    fun header(sampleRate: Int, channels: Int, dataLen: Long): ByteArray {
        val ch = channels.coerceIn(1, 8)
        val byteRate = sampleRate.toLong() * ch * 2L
        return ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36L + dataLen).coerceAtMost(0xFFFFFFFFL).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(ch.toShort())
            putInt(sampleRate)
            putInt(byteRate.toInt())
            putShort((ch * 2).toShort())
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataLen.coerceAtMost(0xFFFFFFFFL).toInt())
        }.array()
    }

    /** Reescreve o cabeçalho com o tamanho final. false = não conseguiu (o arquivo fica para o reparo da abertura). */
    fun finalizeHeader(file: File, sampleRate: Int, channels: Int, dataLen: Long): Boolean = runCatching {
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(header(sampleRate, channels, dataLen))
        }
        true
    }.getOrDefault(false)

    enum class Repair { OK, REPAIRED, NOT_OURS, EMPTY_REMOVED, FAILED }

    /**
     * A2: confere um WAV do app e corrige o tamanho se não bater com o arquivo. Só toca no cabeçalho canônico de
     * 44 bytes (RIFF/WAVE/fmt 16/PCM 16 bits/data); qualquer outro WAV fica como está.
     */
    fun repair(file: File): Repair {
        if (!file.isFile) return Repair.NOT_OURS
        val len = file.length()
        if (len < HEADER_BYTES) return Repair.NOT_OURS
        return runCatching {
            RandomAccessFile(file, "rw").use { raf ->
                val h = ByteArray(HEADER_BYTES)
                raf.readFully(h)
                val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
                fun tag(at: Int) = String(h, at, 4, Charsets.US_ASCII)
                if (tag(0) != "RIFF" || tag(8) != "WAVE" || tag(12) != "fmt " || b.getInt(16) != 16 ||
                    b.getShort(20).toInt() != 1 || b.getShort(34).toInt() != 16 || tag(36) != "data") return Repair.NOT_OURS
                val channels = b.getShort(22).toInt().coerceIn(1, 8)
                val rate = b.getInt(24)
                if (rate !in 8000..192000) return Repair.NOT_OURS
                val block = channels * 2
                val actual = ((len - HEADER_BYTES) / block) * block
                val declared = b.getInt(40).toLong() and 0xFFFFFFFFL
                val riff = b.getInt(4).toLong() and 0xFFFFFFFFL
                // Só cabeçalho (queda antes do 1º bloco de áudio): o app nunca fecha uma parte vazia, então é sobra
                if (actual == 0L) {
                    raf.close()
                    return if (file.delete()) Repair.EMPTY_REMOVED else Repair.FAILED
                }
                if (declared == actual && riff == 36L + actual) return Repair.OK
                raf.seek(0L)
                raf.write(header(rate, channels, actual))
                Repair.REPAIRED
            }
        }.getOrDefault(Repair.FAILED)
    }

    /** A2: varre a pasta de gravações na abertura do app. Devolve quantos arquivos foram reparados. */
    fun repairAll(dir: File): Int =
        dir.listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }.orEmpty()
            .count { repair(it) == Repair.REPAIRED }
}

/**
 * M2: escreve PCM 16 bits em WAV, abrindo `<base>_parte2.wav`, `_parte3`… ao chegar a [maxDataBytes]. Nenhuma amostra
 * se perde na troca e um quadro (L+R) nunca é dividido entre arquivos.
 */
class WavSplitWriter(
    private val dir: File,
    private val baseName: String,
    private val sampleRate: Int,
    private val channels: Int,
    private val maxDataBytes: Long = WavFiles.MAX_DATA_BYTES
) : AutoCloseable {
    private val block = channels.coerceIn(1, 8) * 2
    private val limit = (maxDataBytes / block).coerceAtLeast(1) * block
    private var part = 0
    private var out: FileOutputStream? = null
    private var current: File? = null
    private var currentBytes = 0L
    val files = ArrayList<File>()
    /** M7: partes cujo cabeçalho não pôde ser fechado agora (ficam para o reparo da abertura). */
    val headerRepairPending = ArrayList<File>()
    var totalBytes = 0L
        private set

    private fun open() {
        part++
        val name = if (part == 1) "$baseName.wav" else "${baseName}_parte$part.wav"
        val f = File(dir, name)
        val o = FileOutputStream(f)
        o.write(WavFiles.header(sampleRate, channels, 0L))
        out = o
        current = f
        currentBytes = 0L
        files.add(f)
    }

    private fun closeCurrent() {
        val f = current ?: return
        runCatching { out?.flush(); out?.close() }
        out = null
        current = null
        if (currentBytes <= 0L) {
            runCatching { f.delete() }
            files.remove(f)
            return
        }
        if (!WavFiles.finalizeHeader(f, sampleRate, channels, currentBytes)) headerRepairPending.add(f)
    }

    /** [data] em bytes little-endian (comprimento múltiplo de 2). Lança IOException de disco cheio para quem chamou. */
    fun write(data: ByteArray, offset: Int = 0, length: Int = data.size) {
        var off = offset
        var left = length
        while (left > 0) {
            if (out == null) open()
            val room = (limit - currentBytes).toInt().coerceAtLeast(0)
            if (room == 0) { closeCurrent(); continue }
            val n = minOf(left, room)
            out!!.write(data, off, n)
            currentBytes += n
            totalBytes += n
            off += n
            left -= n
        }
    }

    override fun close() = closeCurrent()
}

/**
 * v7.3 (auditoria Fase 2): rampa de 5 ms no início e no fim do WAV da cabine. O corte começa/termina num valor
 * qualquer da onda (ou num degrau de DC da interface) e vira um clique audível; a rampa só existe no arquivo — o monitor
 * ao vivo e o motor nativo não passam por aqui. Os últimos [fadeFrames] quadros ficam retidos até [finish].
 */
class PcmEdgeFader(sampleRate: Int, private val channels: Int, fadeMs: Int = 5) {
    private val fadeFrames = (sampleRate.coerceIn(8000, 192000) * fadeMs / 1000).coerceAtLeast(1)
    private val holdSamples = fadeFrames * channels.coerceAtLeast(1)
    private var tail = ShortArray(0)
    private var framesIn = 0L

    /** Recebe [count] amostras intercaladas; devolve o que já pode ir para o arquivo (com a rampa de entrada). */
    fun process(buf: ShortArray, count: Int): ShortArray {
        val ch = channels.coerceAtLeast(1)
        val inp = buf.copyOf(count)
        // rampa de entrada nos primeiros quadros da gravação
        var i = 0
        while (i < inp.size && framesIn + i / ch < fadeFrames) {
            val g = (framesIn + i / ch).toDouble() / fadeFrames
            inp[i] = (inp[i] * g).toInt().toShort()
            i++
        }
        framesIn += inp.size / ch
        val all = tail + inp
        val keep = minOf(holdSamples, all.size)
        tail = all.copyOfRange(all.size - keep, all.size)
        return all.copyOfRange(0, all.size - keep)
    }

    /** Fim da gravação: devolve os quadros retidos com a rampa de saída (até zero). */
    fun finish(): ShortArray {
        val ch = channels.coerceAtLeast(1)
        val out = tail.copyOf()
        val frames = out.size / ch
        for (f in 0 until frames) {
            val g = (frames - 1 - f).toDouble() / maxOf(1, frames)
            for (c in 0 until ch) out[f * ch + c] = (out[f * ch + c] * g).toInt().toShort()
        }
        tail = ShortArray(0)
        return out
    }
}
