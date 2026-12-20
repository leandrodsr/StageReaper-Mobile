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

/**
 * v7.4 (bug "a partitura some ao trocar de instrumento") — vigia da troca de pista, puro e testado na JVM.
 *
 * Com o alphaTab 1.8 a renderização roda num worker e o Android só pinta os pedaços que a superfície considera
 * visíveis ("lazy"): eles são pedidos no onLayout/rolagem. Na troca de pista dentro da MESMA partitura a superfície
 * limpa os pedaços antigos e pode não reavaliar a área visível — a tela fica vazia até a view ser recriada (sair da aba
 * e voltar, que passa pelo caminho de "partitura nova"). A vigia:
 *  1. ao fim da renderização de uma troca → [ScoreSurfaceKick.kick] (força layout + rolagem de 1 px, que faz a
 *     superfície pedir os pedaços visíveis);
 *  2. ~1,5 s depois, se a partitura ainda está vazia na tela → recria a view (o mesmo caminho de sair e voltar),
 *     no máximo 1 vez por troca — trocas rápidas em sequência só checam a última.
 */
internal class TrackSwitchWatch {
    private var loads = 0
    var switchGen = 0
        private set
    private var pendingGen = -1
    private var remountedGen = -1

    /** Cada pedido de pista. A 1ª carga da view não é troca. Devolve true se for troca. */
    @Synchronized
    fun onTracksRequested(): Boolean {
        val isSwitch = loads++ > 0
        if (isSwitch) { switchGen++; pendingGen = switchGen }
        return isSwitch
    }

    /** Fim de renderização: a geração da troca a conferir (ou null se não há troca pendente). */
    @Synchronized
    fun onRendered(): Int? = pendingGen.takeIf { it >= 0 && it == switchGen }

    /** Conferência atrasada: recria só se ainda é a última troca, a tela está vazia e ainda não recriou por ela. */
    @Synchronized
    fun shouldRemount(gen: Int, blank: Boolean): Boolean {
        if (gen != switchGen || gen != pendingGen) return false
        pendingGen = -1
        if (!blank || remountedGen == gen) return false
        remountedGen = gen
        return true
    }
}

/** v7.4: utilidades de tela para a vigia de troca de pista (só Android). */
internal object ScoreSurfaceKick {
    const val CHECK_DELAY_MS = 1500L

    /** Layout forçado em toda a árvore + rolagem de 1 px ida e volta (a superfície reavalia o que está visível). */
    fun kick(root: View) {
        visit(root) { v ->
            when (v) {
                is android.widget.ScrollView -> { v.scrollBy(0, 1); v.scrollBy(0, -1) }
                is android.widget.HorizontalScrollView -> { v.scrollBy(1, 0); v.scrollBy(-1, 0) }
            }
            v.forceLayout()
            v.invalidate()
        }
        root.requestLayout()
    }

    /** Partitura vazia na tela: quase nenhum pixel difere do fundo (desenho em 1/8 da resolução). */
    fun looksBlank(view: View, background: Int): Boolean {
        val w = view.width / 8
        val h = view.height / 8
        if (w <= 0 || h <= 0) return false
        return runCatching {
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            c.scale(0.125f, 0.125f)
            view.draw(c)
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            bmp.recycle()
            px.count { differs(it, background) } < px.size / 500
        }.getOrDefault(false)
    }

    internal fun differs(a: Int, b: Int): Boolean {
        val dr = kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF))
        val dg = kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF))
        val db = kotlin.math.abs((a and 0xFF) - (b and 0xFF))
        return dr > 24 || dg > 24 || db > 24
    }

    private fun visit(v: View, f: (View) -> Unit) {
        f(v)
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) visit(v.getChildAt(i), f)
    }
}

/**
 * V7.5 (S25) — vigia permanente de partitura vazia (tela 100% preta em "Voz • 6 stems", 0:28 / c. 21).
 *
 * A [TrackSwitchWatch] só cobria a TROCA de pista: a 1ª renderização de uma partitura nova (a carga inicial não conta
 * como troca), as renderizações que o próprio alphaTab dispara (redimensionar, configurações, rolagem contínua para um
 * trecho ainda não desenhado) e a recriação da view ficavam sem rede — se a superfície "lazy" do alphaTab 1.8 não
 * pedisse os pedaços visíveis, o visor ficava no fundo escuro para sempre, sem aviso.
 *
 * A cada [CHECK_MS] com a partitura pronta: vazia 1× → [Action.KICK] (layout + rolagem de 1 px); vazia de novo →
 * [Action.REMOUNT] (recria a view), no máximo [MAX_REMOUNTS] seguidas; se nem assim desenhar → [Action.NOTICE]
 * (aviso visível com "tocar para recarregar"). Uma conferência com desenho zera tudo.
 */
class ScoreBlankWatch {
    enum class Action { NONE, KICK, REMOUNT, NOTICE }

    private var blankChecks = 0
    var remounts = 0
        private set
    var noticeShown = false
        private set

    @Synchronized
    fun onCheck(ready: Boolean, blank: Boolean): Action {
        if (!ready) return Action.NONE
        if (!blank) {
            blankChecks = 0; remounts = 0; noticeShown = false
            return Action.NONE
        }
        blankChecks++
        return when {
            blankChecks == 1 -> Action.KICK
            remounts < MAX_REMOUNTS -> { remounts++; Action.REMOUNT }
            !noticeShown -> { noticeShown = true; Action.NOTICE }
            else -> Action.NONE
        }
    }

    /** O usuário tocou em "recarregar": nova rodada completa de tentativas. */
    @Synchronized
    fun userRetry() { blankChecks = 0; remounts = 0; noticeShown = false }

    companion object {
        const val CHECK_MS = 2_000L
        const val MAX_REMOUNTS = 2
    }
}
