package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.3 — trava do ciclo de vida da partitura (NullPointerException em alphaTab internalCursorUpdateBeat no S25).
 * A fila do Handler da UI é simulada: o que o alphaTab enfileira roda DEPOIS, na ordem.
 */
class ScoreRenderGateTest {
    /**
     * Modelo mínimo do alphaTab 1.6.3: `_currentBeat`, cursor animado e a fila do Handler. v7.4: o app usa a 1.8.4, que
     * já não lê `_currentBeat!!` na tarefa enfileirada; o modelo antigo fica para provar que a trava segura o pior caso.
     */
    private class FakeAlphaTab(val gate: ScoreRenderGate) {
        val queue = ArrayDeque<() -> Unit>()
        var currentBeat: Int? = null
        var animated = true
        var crashes = 0
        /** Posição nova (updatePosition): cursorUpdateBeat guarda o beat e enfileira internalCursorUpdateBeat. */
        fun feed(beat: Int) {
            if (!gate.canFeedCursor) return
            currentBeat = beat
            queue.addLast {
                if (animated) { if (currentBeat == null) crashes++ }   // this._currentBeat!!.start
            }
        }
        /** onPostRenderFinished: zera e recalcula; logo após carregar o recálculo falha (sem ticks/limites). */
        fun postRenderFinished(recalcOk: Boolean) {
            currentBeat = null
            if (recalcOk) currentBeat = 1
            val token = gate.onPostRenderFinished()
            if (token >= 0) queue.addLast { gate.onDrained(token); animated = gate.animatedCursorAllowed }
        }
        fun renderStarted() { gate.onRenderStarted(0); animated = gate.animatedCursorAllowed }
        fun runAll() { while (queue.isNotEmpty()) queue.removeFirst()() }
    }

    @Test
    fun withoutTheGateTheQueuedCursorTaskCrashes() {
        // Reprodução do bug: posição enfileirada, renderização termina e zera _currentBeat antes da tarefa rodar
        val gate = ScoreRenderGate().also { it.onRenderStarted(0); it.onPostRenderFinished(); it.onDrained(it.generation) }
        val at = FakeAlphaTab(gate)
        at.animated = true
        at.feed(5)
        at.currentBeat = null          // o que o onPostRenderFinished do alphaTab faz quando o recálculo falha
        at.runAll()
        assertEquals(1, at.crashes)
    }

    @Test
    fun cursorIsBlockedFromLoadUntilRenderFinishedAndQueueDrained() {
        val gate = ScoreRenderGate()
        val at = FakeAlphaTab(gate)
        // partitura aberta pela 1ª vez: nada de cursor antes do postRenderFinished
        gate.beginLoad(0)
        at.renderStarted()
        assertFalse(gate.canFeedCursor)
        assertFalse(gate.canControlPlayer)
        at.feed(3)
        assertTrue(at.queue.isEmpty())
        at.postRenderFinished(recalcOk = false)
        assertTrue(gate.canFeedCursor)
        assertFalse(at.animated)       // animado só depois que a fila anterior esvaziar
        at.feed(4)                     // posição logo depois: guarda o beat antes de enfileirar (seguro)
        at.runAll()
        assertEquals(0, at.crashes)
        assertTrue(gate.animatedCursorAllowed)
    }

    @Test
    fun taskQueuedBeforeARerenderRunsWithTheAnimatedBranchOff() {
        val gate = ScoreRenderGate()
        val at = FakeAlphaTab(gate)
        gate.beginLoad(0); at.renderStarted(); at.postRenderFinished(true); at.runAll()
        assertTrue(at.animated)
        // tocando: posições a 120 Hz; troca de pista no meio
        repeat(5) { at.feed(10 + it) }
        gate.beginLoad(100); at.animated = gate.animatedCursorAllowed
        at.renderStarted()
        repeat(5) { at.feed(20 + it) }                     // bloqueadas
        at.postRenderFinished(recalcOk = false)            // zera _currentBeat e não consegue recalcular
        at.runAll()                                        // as 5 tarefas antigas rodam no ramo sem _currentBeat!!
        assertEquals(0, at.crashes)
        assertTrue(at.animated)
    }

    @Test
    fun rapidTrackSwitchesAndNewTrackNeverReleaseEarly() {
        val gate = ScoreRenderGate()
        val at = FakeAlphaTab(gate)
        gate.beginLoad(0); at.renderStarted(); at.postRenderFinished(true); at.runAll()
        // troca rápida: três renderizações encavaladas (pista 1 → 2 → + Nova Pista)
        gate.beginLoad(10); at.renderStarted()
        gate.beginLoad(11); at.renderStarted()
        gate.beginLoad(12); at.renderStarted()
        assertEquals(3, gate.pendingRenders)
        at.postRenderFinished(false)
        assertFalse(gate.canFeedCursor)                    // ainda há 2 em voo
        at.postRenderFinished(false)
        at.feed(7)
        assertFalse(gate.canFeedCursor)                    // posição ainda bloqueada
        at.postRenderFinished(false)
        assertTrue(gate.canFeedCursor)
        at.runAll()
        assertEquals(0, at.crashes)
        assertTrue(gate.animatedCursorAllowed)
        // ficha velha não religa o animado se uma carga nova começou depois do fim
        gate.beginLoad(20); at.renderStarted(); val old = gate.onPostRenderFinished()
        gate.beginLoad(21)
        gate.onDrained(old)
        assertFalse(gate.animatedCursorAllowed)
    }

    @Test
    fun destroyNeutralizesEverythingStillInTheQueue() {
        val gate = ScoreRenderGate()
        val at = FakeAlphaTab(gate)
        gate.beginLoad(0); at.renderStarted(); at.postRenderFinished(true); at.runAll()
        repeat(3) { at.feed(it) }
        gate.destroy(); at.animated = gate.animatedCursorAllowed  // saída da tela: pausa + trava antes do destroy
        at.currentBeat = null
        at.postRenderFinished(false)                       // eventos tardios depois do destroy
        at.runAll()
        assertEquals(0, at.crashes)
        assertFalse(gate.canFeedCursor)
        assertFalse(gate.canControlPlayer)
        assertEquals(-1, gate.onPostRenderFinished())
        assertEquals(gate.generation, gate.beginLoad(99))  // depois de destruído nada reabre
        at.feed(1)
        assertTrue(at.queue.isEmpty())
    }

    @Test
    fun watchdogAndFailedLoadNeverFreezeTheCursorForever() {
        val gate = ScoreRenderGate(watchdogMs = 10_000)
        gate.beginLoad(0)
        gate.onRenderStarted(0)                            // renderização que nunca avisa o fim
        assertEquals(-1, gate.watchdog(9_999))
        val t = gate.watchdog(10_000)
        assertTrue(t >= 0 && gate.canFeedCursor && gate.pendingRenders == 0)
        val g2 = ScoreRenderGate()
        g2.beginLoad(0)                                    // falhou antes de renderizar
        assertTrue(g2.cancelLoad() >= 0 && g2.canFeedCursor)
    }
}
