package com.stagereaper.console

import android.os.StatFs
import java.io.File
import java.util.Locale

/**
 * V7.5 (auditoria C1) — Vídeo à prova de disco cheio: regras puras (testadas na JVM) + leitura do espaço livre.
 * A gravação para sozinha abaixo de 300 MB (fecha o MP4 inteiro) em vez de perder amostras em silêncio.
 */
internal object VideoDiskGuard {
    const val MIN_FREE_BYTES = 300L * 1024L * 1024L
    const val CHECK_EVERY_NS = 2_000_000_000L

    /** -1 = leitura falhou (não para por dúvida). */
    fun shouldStop(freeBytes: Long): Boolean = freeBytes in 0 until MIN_FREE_BYTES

    fun freeBytes(dir: File): Long = runCatching { StatFs(dir.path).availableBytes }.getOrDefault(-1L)

    fun lowSpaceMessage(freeBytes: Long): String = String.format(
        Locale.US, "Gravação encerrada: só %d MB livres no aparelho (mínimo 300 MB). O vídeo até aqui foi salvo.",
        freeBytes / (1024L * 1024L)
    )

    fun writeFailedMessage(detail: String?): String =
        "Gravação encerrada: falha ao escrever o vídeo (${detail ?: "disco cheio ou indisponível"}). O arquivo pode ter ficado incompleto."
}
