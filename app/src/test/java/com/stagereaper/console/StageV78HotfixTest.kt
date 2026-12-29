package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Test

/** v7.8 — os 4 bugs reportados no pacote dos PRs #23 a #26. */
class StageV78HotfixTest {
    @Test
    fun clickOnScreenNeverRestartsTheCountInWithTheVsPlaying() {
        val b = listOf(false, true)
        for (lock in b) for (link in b) for (audio in b) {
            val a = ClickToggle.plan(lock, startPending = false, clickPlaying = false, vsPlaying = true, syncLink = link, hasStageAudio = audio)
            assertEquals("bloqueio=$lock link=$link", ClickToggle.Action.CLICK_ON_KEEP_VS, a)
        }
        // com o VS parado nada muda: Link Click ligado parte VS + Click, com a contagem
        assertEquals(ClickToggle.Action.START_WITH_VS, ClickToggle.plan(false, false, false, vsPlaying = false, syncLink = true, hasStageAudio = true))
        assertEquals(ClickToggle.Action.CLICK_ON, ClickToggle.plan(false, false, false, vsPlaying = false, syncLink = false, hasStageAudio = true))
    }
}
