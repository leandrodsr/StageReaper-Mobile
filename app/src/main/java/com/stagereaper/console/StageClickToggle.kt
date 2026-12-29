package com.stagereaper.console

/**
 * v7.8a-2 — o que o botão CLICK faz em cada estado (puro, testado na JVM). Uma regra só para a tela e para a tela de
 * bloqueio; quem executa é o `handleToggleMetronome` do StageReaperApp.
 *
 * Com o VS tocando, ligar o Click só o religa alinhado ao mapa: nunca refaz a contagem nem recomeça o VS (v7.8).
 * Na tela, com o Link Click (Sync Link) ligado, desligar o Click para o VS junto. No bloqueio o toque não pode ser
 * destrutivo no show: com o VS tocando ele só liga ou desliga o Click, e a música segue.
 */
internal object ClickToggle {
    enum class Action(val clickOn: Boolean) {
        /** Play já pedido, esperando o mapa: desiste da partida. */
        CANCEL_START(false),
        /** VS + Click pelo Link Click (com a contagem, se ligada). */
        START_WITH_VS(true),
        CLICK_ON(true),
        /** Religa o Click no meio da música: ele entra alinhado ao mapa do VS, sem tocar no BPM nem na contagem. */
        CLICK_ON_KEEP_VS(true),
        CLICK_OFF(false),
        CLICK_AND_VS_OFF(false)
    }

    fun plan(
        fromLockScreen: Boolean, startPending: Boolean, clickPlaying: Boolean, vsPlaying: Boolean, syncLink: Boolean,
        hasStageAudio: Boolean
    ): Action = when {
        fromLockScreen && vsPlaying -> if (clickPlaying || startPending) Action.CLICK_OFF else Action.CLICK_ON_KEEP_VS
        startPending -> Action.CANCEL_START
        clickPlaying -> if (syncLink && vsPlaying) Action.CLICK_AND_VS_OFF else Action.CLICK_OFF
        vsPlaying -> Action.CLICK_ON_KEEP_VS
        syncLink && hasStageAudio -> Action.START_WITH_VS
        else -> Action.CLICK_ON
    }
}
