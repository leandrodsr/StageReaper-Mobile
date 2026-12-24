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
        // V7.7: split normal mostra só "Click L" (verde-menta); Click dividindo canal com o VS ou algo mudo = âmbar
        val L = NativeAudioBridge.ROUTE_L
        val R = NativeAudioBridge.ROUTE_R
        val mute = NativeAudioBridge.ROUTE_MUTE
        assertEquals("Click L", AjustesSpec.buttonLabel(1f, R, L))
        assertEquals("Click R · 0.90x", AjustesSpec.buttonLabel(0.9f, L, R))
        assertEquals(AjustesSpec.Dot.MINT, AjustesSpec.dot(1f, R, L))
        assertEquals(AjustesSpec.Dot.MINT, AjustesSpec.dot(0.9f, L, R))
        assertEquals(AjustesSpec.Dot.AMBER, AjustesSpec.dot(1f, lr, L))
        assertEquals(AjustesSpec.Dot.AMBER, AjustesSpec.dot(1f, L, L))
        assertEquals(AjustesSpec.Dot.AMBER, AjustesSpec.dot(1f, mute, lr))
        assertEquals(AjustesSpec.Dot.AMBER, AjustesSpec.dot(1f, mute, L))
        assertEquals(AjustesSpec.Dot.CYAN, AjustesSpec.dot(0.9f, lr, lr))
        assertEquals(AjustesSpec.Dot.NONE, AjustesSpec.dot(1f, lr, lr))
        assertEquals(null, CockpitTone.dotColor(AjustesSpec.Dot.NONE))
        assertEquals(CockpitTone.Amber, CockpitTone.dotColor(AjustesSpec.Dot.AMBER))
        // Tela: nada de âmbar chapado
        assertEquals(CockpitTone.Text, HeaderMenus.screenColor(false, true))
        assertEquals(CockpitTone.Cyan, HeaderMenus.screenColor(true, false))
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

    // V7.7: BPM arredondado SÓ na exibição (anel, mini-barra, cartões do VS)
    @Test
    fun bpmDisplaySnapsWithinTwoHundredthsOnly() {
        assertEquals("170", formatBpmDisplay(169.99))
        assertEquals("100", formatBpmDisplay(99.99))
        assertEquals("96", formatBpmDisplay(95.99))
        assertEquals("140", formatBpmDisplay(140.02))
        assertEquals("140.03", formatBpmDisplay(140.03))
        assertEquals("164.95", formatBpmDisplay(164.95))
        assertEquals("98.5", formatBpmDisplay(98.5))
        assertEquals("--", formatBpmDisplay(Double.NaN))
        assertEquals("170", ringBpmText(169.99f))
        assertEquals("100 BPM • 53 c. • 4/4", vsMapLine(99.99, 53, listOf("4/4")))
        assertEquals("96 BPM • 137 c. • 4/4", vsMapLine(95.99, 137, listOf("4/4")))
    }

    // V7.7: onda normalizada (p10 → 0, p95 → 1, ^1,8), barras de 4–40 dp, 30 fps e altura em pé de 44 dp
    @Test
    fun waveformNormalizesTheBrickWallAndFitsTheCockpit() {
        val flat = FloatArray(100) { 0.8f + 0.01f * (it % 10) }      // metal comprimido: 0,80–0,89
        val n = WaveSeek.normalized(flat)
        assertEquals(0f, n.minOrNull()!!, 1e-6f)
        assertEquals(1f, n.maxOrNull()!!, 1e-6f)
        assertTrue("vale fica baixo: ${n[2]}", n[2] < 0.1f)                 // 0,82 → ((0,02/0,09)^1,8) ≈ 0,07
        assertTrue(WaveSeek.normalized(FloatArray(5) { 0.5f }).all { it > 0.25f })  // constante: silhueta neutra
        assertEquals(40f, WaveSeek.barDp(1f, 44f), 1e-6f)
        assertEquals(26f, WaveSeek.barDp(1f, 28f), 1e-6f)                    // deitado cabe nos 28 dp
        assertEquals(33L, WaveSeek.PULSE_FRAME_MS)
        assertEquals(44, WaveSeekSpec.COCKPIT_PORTRAIT_DP)
        assertTrue("${PalcoSpace.portraitCockpitDp()}", PalcoSpace.portraitCockpitDp() <= 476f)
    }
}
