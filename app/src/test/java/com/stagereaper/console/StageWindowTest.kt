package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.1 (Frente 5, D4) — classes de janela e regra da barra lateral. */
class StageWindowTest {
    @Test
    fun phonePortraitUsesBottomBar_landscapeAndTabletsUseRail() {
        val portrait = StageWindow.of(384, 832)           // celular em pé (ex.: 6,2")
        assertEquals(StageSizeClass.COMPACT, portrait.width)
        assertFalse(portrait.useNavRail)
        val landscape = StageWindow.of(832, 384)          // celular deitado
        assertTrue(landscape.landscape && landscape.useNavRail)
        assertEquals(StageSizeClass.COMPACT, landscape.height)
        val tablet8 = StageWindow.of(700, 1100)           // tablet 8" em pé
        assertEquals(StageSizeClass.MEDIUM, tablet8.width)
        assertTrue(tablet8.useNavRail && tablet8.isTablet)
        val tablet12 = StageWindow.of(1280, 800)          // tablet 12" deitado
        assertEquals(StageSizeClass.EXPANDED, tablet12.width)
        assertEquals(960, tablet12.contentMaxWidthDp)
        assertFalse(StageWindow.of(384, 832).isTablet)
        // valores estranhos do sistema (0 dp em multi-janela) não quebram
        assertEquals(StageSizeClass.COMPACT, StageWindow.of(0, 0).width)
    }
}
