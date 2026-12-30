package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8b-2 — fade de 2 s da pausa, do lado do app: laço acordado, posição publicada, Auto-Sync e Play no meio. */
class StageV78b2FadeTest {
    private class Rig(link: Boolean = true) {
        var now = 0L
        var engine = TransportFrame(outputActive = true, vsPosSec = 40f, vsDurSec = 200f, vsPlaying = true, clickPlaying = true)
        val published = mutableListOf<StageTransportSnapshot>()
        val source = mutableListOf<Boolean>()
        val awake = mutableListOf<Boolean>()
        val ui = mutableListOf<TransportFrame>()
        var ends = 0
        val loop = StageTransportLoop({ engine }, { _, vs -> source += vs }, { published += it }, {}, { now },
            keepAwake = { awake += it }, stopClick = { engine = engine.copy(clickPlaying = false) }, trackEnded = { ends++ }).also {
            it.visible = false
            it.info = { StageTransportInfo(songId = "a", songTitle = "A", hasStageAudio = true, syncLink = link) }
            it.onFrame = { f -> ui += f }
        }

        fun fadeStep(posSec: Float): Long? {
            engine = engine.copy(vsPlaying = false, vsFading = true, vsPosSec = posSec)
            now += 300
            return loop.step()
        }
        fun fadeEnd(posSec: Float): Long? {
            engine = engine.copy(vsPlaying = false, vsFading = false, vsPosSec = posSec)
            now += 300
            return loop.step()
        }
    }

    @Test fun theLoopStaysAwakeUntilTheFadeEnds() {
        val r = Rig()
        r.loop.step()
        for (k in 0..6) {
            assertEquals("tela apagada, no passo lento", StageTransportRules.ACTIVE_BACKGROUND_MS, r.fadeStep(40f + k * 0.3f))
            assertTrue(r.awake.last())
        }
        assertNull("calou: pode dormir", r.fadeEnd(42f))
        assertFalse(r.awake.last())
        assertEquals("pausa não é fim de música", 0, r.ends)
    }

    @Test fun lockScreenShowsPausedAtOnceAndTheFinalPositionOnce() {
        val r = Rig()
        r.loop.step()
        r.published.clear()
        for (k in 0..6) r.fadeStep(40f + k * 0.3f)
        assertEquals("uma publicação só no fade inteiro", 1, r.published.size)
        assertFalse(r.published[0].isPlaying)
        assertEquals(40_000L, r.published[0].positionMs)
        r.fadeEnd(42f)
        assertEquals(2, r.published.size)
        assertEquals("fica onde o som acabou", 42_000L, r.published[1].positionMs)
        assertEquals("a tela do app acompanha de verdade", 42f, r.ui.last().vsPosSec, 0f)
    }

    @Test fun aSecondFadeHoldsItsOwnPosition() {
        val r = Rig()
        r.loop.step()
        r.fadeStep(40f)
        r.fadeEnd(42f)
        r.engine = r.engine.copy(vsPlaying = true, vsPosSec = 90f)
        r.loop.step()
        r.fadeStep(91f)
        assertEquals(91_000L, r.published.last().positionMs)
    }

    @Test fun theMicStaysOutOfAutoSyncWhileTheVsStillSounds() {
        val r = Rig()
        r.loop.step()
        r.fadeStep(40.3f)
        r.fadeEnd(42f)
        assertEquals(listOf(true, true, false), r.source)
    }

    @Test fun theClickStopsDryWithTheLinkAndLivesWithoutIt() {
        val on = Rig(link = true)
        on.loop.step()
        on.fadeStep(40.1f)
        assertFalse("Click para na hora, não no fim do fade", on.engine.clickPlaying)
        val off = Rig(link = false)
        off.engine = off.engine.copy(vsPlaying = false)
        off.loop.step()                                   // Click sozinho, antes do VS
        off.engine = off.engine.copy(vsPlaying = true)
        off.loop.step()
        off.fadeStep(40.1f)
        off.fadeEnd(42f)
        assertTrue(off.engine.clickPlaying)
    }

    @Test fun playInTheMiddleComesBackWithTheClickOnlyWhenLinked() {
        for (link in listOf(true, false)) {
            val tp = StageTransportUi()
            var clicks = 0
            assertTrue(VsFade.resume(tp, link, { true }) { clicks++ })
            assertTrue(tp.isVsPlaying)
            assertEquals(link, tp.isMetronomePlaying)
            assertEquals(if (link) 1 else 0, clicks)
        }
    }

    @Test fun withoutAFadeThePlayIsTheNormalOne() {
        val tp = StageTransportUi()
        assertFalse(VsFade.resume(tp, true, { false }) { error("não mexe no Click") })
        assertFalse(tp.isVsPlaying)
        assertFalse(tp.isMetronomePlaying)
    }
}
