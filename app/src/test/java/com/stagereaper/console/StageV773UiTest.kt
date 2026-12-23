package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7.3 — |◄ (contrato único), mini player, Setlist compacto, barra de instrumento do Estúdio. */
class StageV773UiTest {
    @Test
    fun restartFromStartKeepsPlayingWhenPlayingAndOnlyMovesTheNeedleWhenStopped() {
        // tocando VS + Click: seek a 0 (o motor realinha o Click) e segue tocando — nada de reiniciar o Click à parte
        assertEquals(TransportRestart.Plan(seekVs = true, restartClick = false), TransportRestart.plan(true, vsPlaying = true, clickPlaying = true))
        // VS pausado: só posiciona (nenhum áudio dispara)
        assertEquals(TransportRestart.Plan(seekVs = true, restartClick = false), TransportRestart.plan(true, vsPlaying = false, clickPlaying = false))
        // só o Click tocando: volta ao tempo 1 e segue
        assertEquals(TransportRestart.Plan(seekVs = false, restartClick = true), TransportRestart.plan(false, vsPlaying = false, clickPlaying = true))
        // VS pausado + Click tocando: agulha a 0 e Click do tempo 1
        assertEquals(TransportRestart.Plan(seekVs = true, restartClick = true), TransportRestart.plan(true, vsPlaying = false, clickPlaying = true))
        // nada carregado: não faz nada (sem crash)
        assertEquals(TransportRestart.Plan(seekVs = false, restartClick = false), TransportRestart.plan(false, vsPlaying = false, clickPlaying = false))

        val calls = mutableListOf<String>()
        TransportRestart.restartFromStart(true, vsPlaying = true, clickPlaying = true, seekVs = { calls += "seek:$it" }, restartClick = { calls += "click" })
        assertEquals(listOf("seek:0.0"), calls)
        calls.clear()
        // um seek que lança (player não pronto) não derruba quem chamou
        TransportRestart.restartFromStart(true, vsPlaying = false, clickPlaying = true, seekVs = { error("não pronto") }, restartClick = { calls += "click" })
        assertEquals(listOf("click"), calls)
        assertFalse("MediaPlayer nulo ou não preparado: nada", TransportRestart.restartMedia(null, prepared = true))
        assertTrue(TransportRestart.TOUCH_DP in 40..44)
    }

    @Test
    fun cockpitRestartFitsTheTitleRowWithoutGrowingTheCockpit() {
        assertTrue(PalcoSpace.RESTART_COCKPIT_DP <= PalcoSpace.HEADER_ROW_DP)
        assertTrue("${PalcoSpace.portraitCockpitDp()}", PalcoSpace.portraitCockpitDp() <= 476f)
        assertEquals("TAP | PARAR | PAUSAR mantêm o tamanho", 52f, PalcoSpace.TRIO_PORTRAIT_DP)
    }

    @Test
    fun miniPlayerHasTitleThenBpmAndAThinTappableBar() {
        for (wide in listOf(false, true)) {
            assertTrue("$wide: ${MiniPlayerSpec.contentDp(wide)} ≤ ${MiniPlayerSpec.heightDp(wide)}",
                MiniPlayerSpec.contentDp(wide) <= MiniPlayerSpec.heightDp(wide))
        }
        assertTrue(MiniPlayerSpec.BAR_DP in 3..4)
        assertTrue(MiniPlayerSpec.SMALL_DP >= 40 && MiniPlayerSpec.PLAY_DP >= 44)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF152831), MiniPlayerSpec.BG_TOP)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0D1519), MiniPlayerSpec.BG_BOTTOM)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF263740), MiniPlayerSpec.TRACK)
        assertEquals(0f, MiniPlayerSpec.fraction(Float.NaN, 100f), 0f)
        assertEquals(0f, MiniPlayerSpec.fraction(10f, 0f), 0f)
        assertEquals(1f, MiniPlayerSpec.fraction(120f, 100f), 0f)
        assertNull("em pé o título tem prioridade", MiniPlayerSpec.timesLabel(false, 83f, 250f))
        assertEquals("01:23 / 04:10", MiniPlayerSpec.timesLabel(true, 83f, 250f))
    }
}
