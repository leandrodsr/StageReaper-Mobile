package com.stagereaper.console

/**
 * v7.8 — gravações de um mesmo arquivo em fila única. Quem muda o valor tira uma senha na hora ([issue], na thread da
 * tela); a gravação roda depois, em qualquer thread, e uma senha mais velha que a última gravada é descartada. Assim
 * toques muito rápidos nunca deixam no disco um valor antigo por cima do novo.
 */
internal class LatestWriteQueue {
    private val writeLock = Any()
    private val issued = java.util.concurrent.atomic.AtomicLong()
    private var lastWritten = 0L

    fun issue(): Long = issued.incrementAndGet()

    /** Executa [write] se [ticket] ainda for o mais novo a chegar ao disco. Devolve o resultado dela, ou null se descartou. */
    fun <T> commit(ticket: Long, write: () -> T): T? = synchronized(writeLock) {
        if (ticket <= lastWritten) return null
        lastWritten = ticket
        write()
    }
}
