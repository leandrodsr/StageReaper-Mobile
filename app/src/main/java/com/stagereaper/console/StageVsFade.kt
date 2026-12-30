package com.stagereaper.console

/**
 * v7.8b-2 — Play no meio do fade de 2 s da pausa: a música volta de onde está, sem contagem e sem esperar o mapa. O Click, que
 * parou seco junto com a pausa, religa alinhado ao mapa quando o Sync Link está ligado (desligado, ele nem tinha parado).
 */
internal object VsFade {
    /** true = havia fade e o VS voltou a tocar; false = partida normal, com a contagem se estiver ligada. */
    fun resume(
        tp: StageTransportUi, syncLink: Boolean,
        engineResume: () -> Boolean = NativeAudioBridge::resumeVsFromFade,
        clickOn: () -> Unit = { NativeAudioBridge.setMetronomePlaying(true) }
    ): Boolean {
        if (!engineResume()) return false
        tp.isVsPlaying = true
        if (syncLink) {
            clickOn()
            tp.isMetronomePlaying = true
        }
        return true
    }
}
