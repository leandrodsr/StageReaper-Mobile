package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8c-ui, 3ª rodada: botão REC compartilhado. */
class StageV78cCamTest {

    @Test fun recCoreMorphsFromCircleToRoundedSquare() {
        for (size in listOf(64f, 72f, 84f)) {
            assertEquals("parado é círculo", RecButtonSpec.coreDp(size, 0f) / 2f, RecButtonSpec.cornerDp(size, 0f), 0.01f)
            assertTrue("gravando é quadrado", RecButtonSpec.cornerDp(size, 1f) < RecButtonSpec.coreDp(size, 1f) / 3f)
            assertTrue(RecButtonSpec.coreDp(size, 1f) < RecButtonSpec.coreDp(size, 0f))
            for (m in 0..10) assertTrue("canto cabe no núcleo", RecButtonSpec.cornerDp(size, m / 10f) <= RecButtonSpec.coreDp(size, m / 10f) / 2f)
        }
        assertEquals(RecButtonSpec.coreDp(72f, 1f), RecButtonSpec.coreDp(72f, 9f), 0f)
    }

    @Test fun recHaloFollowsTheSoundAndIsNeverClipped() {
        assertTrue(RecButtonSpec.haloAlpha(0.5f, 1f) > RecButtonSpec.haloAlpha(0.5f, 0f))
        assertTrue(RecButtonSpec.haloAlpha(1f, 0f) > RecButtonSpec.haloAlpha(0f, 0f))
        for (size in listOf(64f, 72f, 84f)) {
            assertTrue("halo maior que o anel", RecButtonSpec.haloRadiusDp(size, 0f, 0f) > size / 2f)
            assertTrue("halo inteiro no espaço dele", RecButtonSpec.haloRadiusDp(size, 1f, 1f) <= RecButtonSpec.outerDp(size) / 2f)
        }
        assertEquals(RecButtonSpec.haloAlpha(0f, 0f), RecButtonSpec.haloAlpha(Float.NaN, Float.NEGATIVE_INFINITY), 0f)
    }
}
