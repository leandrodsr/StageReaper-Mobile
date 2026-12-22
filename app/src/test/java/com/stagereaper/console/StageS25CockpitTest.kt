package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.5 (S25): cabeçalho do card do anel, vão dos faders e barra lateral deitada. */
class StageS25CockpitTest {
    @Test
    fun ringCardHeaderKeepsWarningsAndAjustesOnOneRowWithRoomAboveTheSteps() {
        // V7.6: UM botão — só os desvios ativos (VS em L+R e 1.0x não aparecem); tudo padrão = "Ajustes" neutro
        val lr = NativeAudioBridge.ROUTE_LR
        assertEquals("Click L", AjustesSpec.buttonLabel(1f, lr, NativeAudioBridge.ROUTE_L))
        assertEquals(null, AjustesSpec.buttonLabel(1f, lr, lr))
        assertEquals("Click R · VS Mudo · 0.90x", AjustesSpec.buttonLabel(0.9f, NativeAudioBridge.ROUTE_MUTE, NativeAudioBridge.ROUTE_R))
        assertEquals("VS L", AjustesSpec.buttonLabel(1f, NativeAudioBridge.ROUTE_L, lr))
        assertTrue("sem seta de menu", listOf(AjustesSpec.BUTTON_NEUTRAL, AjustesSpec.buttonLabel(0.9f, 0, 0)!!).none { "▾" in it })
        assertTrue(PalcoSpace.AJUSTES_BUTTON_MIN_W_DP >= 120f)
        assertEquals(32f, PalcoSpace.HEADER_ROW_DP)
        assertTrue(AjustesSpec.warnings(1f, NativeAudioBridge.ROUTE_LR, NativeAudioBridge.ROUTE_L).contains("Click: L"))
        assertTrue(AjustesSpec.warnings(1f, NativeAudioBridge.ROUTE_LR, NativeAudioBridge.ROUTE_LR).isEmpty())
        // mesma altura de cabeçalho nos 2 cards e ≥ 8 dp de folga antes de −1 / ÷2 / anel / +1 / ×2
        assertTrue(PalcoSpace.HEADER_ROW_DP >= PalcoSpace.AJUSTES_PILL_DP)
        assertTrue(PalcoSpace.HEADER_GAP_DP in 8f..12f)
        // em pé e deitado tudo continua cabendo no S25 (mesmas contas dos testes de layout da V7.5)
        assertTrue(PalcoSpace.portraitCockpitDp() <= 780f - 34f - 84f - 66f - 72f - 48f)
        val available = 360f - 24f - 80f - StageSubNavSpec.DENSE_BAR_HEIGHT_DP - 2 * PalcoSpace.LANDSCAPE_OUTER_PAD_DP
        assertTrue(available - PalcoSpace.transportCardDp() >= 16f)
        // V7.6: anel deitado com 4 dp sob o botão: ≥ 160 dp (com 10 dp eram 154)
        assertTrue("${PalcoSpace.landscapeRingBoxDp(available)} dp", PalcoSpace.landscapeRingBoxDp(available) >= 160f)
    }

    @Test
    fun fadersHaveALiveFingerGutter() {
        assertTrue(PalcoSpace.FADER_GUTTER_DP >= 20f)
        // card de transporte deitado no S25 (~370 dp): cada fader segue com mais de 150 dp de trilha
        val card = (700f - 8f - 6f) * (1f - PalcoSpace.RING_CARD_WEIGHT) - 20f
        assertTrue((card - PalcoSpace.FADER_GUTTER_DP) / 2f > 150f)
    }

    @Test
    fun landscapeRailKeepsTheLastTabOffTheDividerAndScrollsWithBigFonts() {
        assertEquals(StageLayout.RAIL_ITEM_MIN_DP + 1, StageLayout.railItemMinDp(1f))
        assertTrue(StageLayout.railItemMinDp(1.3f) > StageLayout.railItemMinDp(1f))
        // S25 deitado: as 7 abas cabem com a folga de baixo; com fonte 1,5× a barra passa a rolar
        val h = StageLayout.railHeightDp(StageWindow.of(915, 412)) - StageLayout.RAIL_BOTTOM_GAP_DP
        val item = StageLayout.railItemDp(h, STAGE_TAB_LABELS.size)
        assertTrue("$item dp", item >= StageLayout.railItemMinDp(1f))
        assertTrue(item < StageLayout.railItemMinDp(2f))
    }
}
