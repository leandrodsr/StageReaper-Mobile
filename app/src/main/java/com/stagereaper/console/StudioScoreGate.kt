package com.stagereaper.console

import alphaTab.AlphaTabView
import android.os.Looper
import android.os.SystemClock
import android.view.View

/*
 * v7.3 — blindagem do ciclo de vida da partitura (alphaTab 1.6.3) contra a condição de corrida do cursor.
 *
 * Causa (código do alphaTab, AlphaTabApiBase.ts): cada posição nova enfileira no Handler da UI uma tarefa
 * `internalCursorUpdateBeat`, que no cursor animado lê `this._currentBeat!.start`. Ao terminar uma renderização
 * (`onPostRenderFinished`) o alphaTab zera `_currentBeat` e tenta recalcular; logo depois de carregar uma partitura ou
 * trocar de pista o recálculo falha (sem tabela de ticks/limites ainda) e `_currentBeat` fica nulo — as tarefas que já
 * estavam na fila rodam em seguida e derrubam o app (NullPointerException em internalCursorUpdateBeat). Como o Estúdio
 * alimenta o cursor a cada quadro de tela (~120 Hz), sempre há tarefas na fila nesse instante.
 *
 * Blindagem: enquanto houver renderização em voo (de quando começa até o `postRenderFinished` e a fila anterior
 * esvaziar) o cursor não recebe posição, Play/sync/velocidade esperam e o cursor animado fica desligado — o único ramo
 * do alphaTab que lê `_currentBeat!!`. Ao desmontar a tela: pausa + travado antes do destroy da view.
 *
 * v7.4: alphaTab 1.8.4 — a tarefa enfileirada passou a carregar o próprio resultado da busca (sem `_currentBeat!!`) e
 * o `onPostRenderFinished` sai cedo com a API destruída: a causa raiz foi corrigida na biblioteca. A trava continua como
 * segunda barreira (pausa antes de recarregar, Play/sync só com a partitura pronta, nada depois do destroy).
 */

/** Máquina de estados pura (testada na JVM): geração de carga, renderizações em voo, pronto/destruído. */
class ScoreRenderGate(private val watchdogMs: Long = 10_000L) {
    var generation = 0
        private set
    var pendingRenders = 0
        private set
    var isScoreReady = false
        private set
    var isDestroyed = false
        private set
    /** Cursor animado do alphaTab permitido (só com a fila da renderização anterior já drenada). */
    var animatedCursorAllowed = false
        private set
    private var unreadySinceMs = 0L

    /** Antes de load()/renderTracks()/troca de pista/+ Nova Pista/Desfazer/configuração: nova geração, não pronto. */
    @Synchronized
    fun beginLoad(nowMs: Long): Int {
        if (isDestroyed) return generation
        generation++
        markUnready(nowMs)
        return generation
    }

    /** O alphaTab começou a renderizar (inclusive redimensionamento que o app não pediu). */
    @Synchronized
    fun onRenderStarted(nowMs: Long) {
        if (isDestroyed) return
        pendingRenders++
        markUnready(nowMs)
    }

    /**
     * Fim de uma renderização. Fica pronto quando não há outra em voo. Devolve a ficha (geração) que deve ser entregue
     * a [onDrained] por uma tarefa postada DEPOIS desta na mesma fila; -1 se destruído.
     */
    @Synchronized
    fun onPostRenderFinished(): Int {
        if (isDestroyed) return -1
        pendingRenders = maxOf(0, pendingRenders - 1)
        if (pendingRenders == 0) isScoreReady = true
        return generation
    }

    /** A fila anterior ao postRenderFinished esvaziou: o cursor animado volta (se nada novo começou nesse meio). */
    @Synchronized
    fun onDrained(token: Int) {
        if (isDestroyed || token != generation || pendingRenders != 0 || !isScoreReady) return
        animatedCursorAllowed = true
    }

    /** Uma carga que não chegou a renderizar (falhou antes): volta ao estado pronto se nada estiver em voo. */
    @Synchronized
    fun cancelLoad(): Int {
        if (isDestroyed || pendingRenders != 0) return -1
        isScoreReady = true
        return generation
    }

    /** Rede de segurança: renderização que nunca avisou o fim não pode congelar o cursor para sempre. */
    @Synchronized
    fun watchdog(nowMs: Long): Int {
        if (isDestroyed || isScoreReady || nowMs - unreadySinceMs < watchdogMs) return -1
        pendingRenders = 0
        isScoreReady = true
        return generation
    }

    /** Desmontagem: trava tudo antes do destroy do alphaTab (tarefas pendentes na fila ficam inofensivas). */
    @Synchronized
    fun destroy() {
        isDestroyed = true
        isScoreReady = false
        animatedCursorAllowed = false
    }

    /** Posição do VS → cursor (tickPosition/timePosition/updatePosition). */
    val canFeedCursor: Boolean get() = synchronized(this) { isScoreReady && !isDestroyed }

    /** play()/pause()-espelho, sync points, velocidade, scrollToCursor. */
    val canControlPlayer: Boolean get() = synchronized(this) { isScoreReady && !isDestroyed }

    private fun markUnready(nowMs: Long) {
        isScoreReady = false
        animatedCursorAllowed = false
        unreadySinceMs = nowMs
    }
}

/** Ponte Android do [ScoreRenderGate] com a AlphaTabView (fora do composable: método curto no DEX). */
internal class AlphaTabGuard {
    val gate = ScoreRenderGate()
    private fun now() = SystemClock.uptimeMillis()

    /** Antes de mudar partitura, pista ou configuração: pausa o espelho do alphaTab e trava o cursor. */
    fun beforeReload(view: AlphaTabView) {
        gate.beginLoad(now())
        runCatching { view.api.pause() }
        applyCursorPolicy(view)
    }

    /** A carga falhou antes de renderizar. */
    fun loadFailed(view: AlphaTabView, host: View, onReady: () -> Unit) {
        val token = gate.cancelLoad()
        if (token >= 0) drainThen(view, host, token, onReady)
    }

    fun onRenderStarted(view: AlphaTabView, host: View) = onMain(host) {
        gate.onRenderStarted(now())
        applyCursorPolicy(view)
    }

    /** Dentro do postRenderFinished: a tarefa de liberação vai para o FIM da fila (depois das antigas do cursor). */
    fun onPostRenderFinished(view: AlphaTabView, host: View, onReady: () -> Unit) {
        val token = gate.onPostRenderFinished()
        if (token >= 0) drainThen(view, host, token, onReady)
    }

    /** Chamado a cada quadro de tela: rede de segurança do [ScoreRenderGate.watchdog]. */
    fun tick(view: AlphaTabView, host: View, onReady: () -> Unit) {
        val token = gate.watchdog(now())
        if (token >= 0) drainThen(view, host, token, onReady)
    }

    /** Desmontagem da tela/view: pausa e trava ANTES do destroy (que a AlphaTabView faz ao sair da janela). */
    fun release(view: AlphaTabView?) {
        if (view != null) runCatching { view.api.pause() }
        gate.destroy()
        if (view != null) applyCursorPolicy(view)
    }

    /** Reaplica a política do cursor animado (também depois de trocar o objeto de configurações). */
    fun applyCursorPolicy(view: AlphaTabView) {
        runCatching { view.api.settings.player.enableAnimatedBeatCursor = gate.animatedCursorAllowed }
    }

    private fun drainThen(view: AlphaTabView, host: View, token: Int, onReady: () -> Unit) {
        host.post {
            gate.onDrained(token)
            applyCursorPolicy(view)
            if (gate.canFeedCursor) onReady()
        }
    }

    private inline fun onMain(host: View, crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else host.post { block() }
    }
}
