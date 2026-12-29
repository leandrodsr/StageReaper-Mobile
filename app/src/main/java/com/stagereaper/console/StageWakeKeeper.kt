package com.stagereaper.console

/**
 * v7.8a-2 — CPU acordada só enquanto algo toca ou grava (puro; o wakelock do serviço e o relógio são injetados).
 *
 * Antes o serviço pegava o wakelock uma vez, por 6 h: expirava num ensaio longo e segurava a CPU com tudo parado. Agora
 * ele é renovado a cada [RENEW_MS] enquanto houver transporte ativo e solto assim que tudo para, mesmo com VS
 * carregado. O prazo curto de [HOLD_MS] é a rede de segurança se o laço do transporte morrer no meio.
 */
internal class StageWakeKeeper(private val acquire: (Long) -> Unit, private val release: () -> Unit) {
    private var held = false
    private var acquiredAtMs = 0L

    fun update(active: Boolean, nowMs: Long) {
        if (active) {
            if (held && nowMs - acquiredAtMs < RENEW_MS) return
            held = true
            acquiredAtMs = nowMs
            acquire(HOLD_MS)
        } else if (held) {
            held = false
            release()
        }
    }

    companion object {
        const val HOLD_MS = 10 * 60_000L
        const val RENEW_MS = 5 * 60_000L
    }
}
