package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.5 (S25 F1): visor da partitura nunca fica preto e mudo — tenta, recria e por fim avisa. */
class StageS25ScoreBlankTest {

    @Test
    fun blankScoreIsKickedThenRemountedTwiceThenANoticeShows() {
        val w = ScoreBlankWatch()
        assertEquals(ScoreBlankWatch.Action.NONE, w.onCheck(ready = false, blank = true))     // renderização em voo: não julga
        assertEquals(ScoreBlankWatch.Action.KICK, w.onCheck(true, true))
        assertEquals(ScoreBlankWatch.Action.REMOUNT, w.onCheck(true, true))
        assertEquals(ScoreBlankWatch.Action.REMOUNT, w.onCheck(true, true))
        assertEquals(ScoreBlankWatch.Action.NOTICE, w.onCheck(true, true))
        assertEquals(ScoreBlankWatch.Action.NONE, w.onCheck(true, true))                     // aviso uma vez só (sem laço de recriação)
        assertTrue(w.noticeShown)
        w.userRetry()
        assertEquals(ScoreBlankWatch.Action.KICK, w.onCheck(true, true))
    }

    @Test
    fun aDrawnCheckResetsTheRescue() {
        val w = ScoreBlankWatch()
        assertEquals(ScoreBlankWatch.Action.KICK, w.onCheck(true, true))
        assertEquals(ScoreBlankWatch.Action.REMOUNT, w.onCheck(true, true))
        assertEquals(ScoreBlankWatch.Action.NONE, w.onCheck(true, false))
        assertEquals(0, w.remounts)
        assertEquals(ScoreBlankWatch.Action.KICK, w.onCheck(true, true))                     // nova falha começa do 1º passo
    }

    @Test
    fun staffLinesOnTheDarkBackgroundNeverCountAsBlank() {
        // pauta (118,122,134) e barras (150,154,166) sobre BgDark: diferem → partitura desenhada, mesmo só com pausas
        assertTrue(ScoreSurfaceKick.differs(0xFF767A86.toInt(), 0xFF0E1014.toInt()))
        assertTrue(!ScoreSurfaceKick.differs(0xFF101218.toInt(), 0xFF0E1014.toInt()))
    }
}
