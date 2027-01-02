package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8c-ui, 3ª rodada: Estúdio deitado em Página, com 2 sistemas inteiros (S25: visor de 390 × 290 dp; 626 com os controles recolhidos). */
class StageV78cScoreTest {
    @Test fun twoWholeSystemsSideways() {
        for (w in listOf(306, 390, 626)) for (one in listOf(true, false)) for (beats in listOf(4, 8, 12, 16)) {
            val f = StudioPageFit.of(w, 290, one, beats, 100)
            assertTrue("$w $one $beats: $f", StudioPageFit.neededDp(f.scale, one) <= 290)
            assertTrue("$f", f.barsPerRow in 1..3 && f.scale in 0.5..0.95)
        }
    }

    @Test fun fourToSixBarsOnTheS25() {
        assertEquals("bateria em semicolcheias", 2, StudioPageFit.of(390, 290, true, 16, 100).barsPerRow)
        assertEquals("guitarra em colcheias", 3, StudioPageFit.of(390, 290, false, 8, 100).barsPerRow)
        assertEquals(3, StudioPageFit.of(626, 290, false, 16, 100).barsPerRow)
    }

    @Test fun zoomEnlargesAndDropsBarsInsteadOfSqueezing() {
        val base = StudioPageFit.of(390, 290, false, 16, 100)
        val big = StudioPageFit.of(390, 290, false, 16, 150)
        assertEquals(base.scale * 1.5, big.scale, 0.011)
        assertTrue(big.barsPerRow < base.barsPerRow)
        assertTrue(StudioPageFit.of(390, 290, false, 16, 80).scale < base.scale)
    }

    @Test fun oneDenseBarDoesNotShrinkTheSong() {
        assertEquals(8, StudioPageFit.busyBeats(List(19) { 8 } + 32))
        assertEquals("sem notas", 8, StudioPageFit.busyBeats(listOf(0, 0)))
    }

    @Test fun scrollChipHasWordsInBothPositions() {
        assertEquals("▤ Página", StudioReading.scrollLabel(false))
        assertEquals("↔ Tira", StudioReading.scrollLabel(true))
    }
}
