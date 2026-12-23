package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7.2 — Mapa com a % sempre visível, VS → Cockpit, seletor do Setlist e orçamento vertical do Estúdio deitado. */
class StageV772UiTest {
    @Test
    fun mapScanStatusIsNeutralWhileScanningAndBannerStaysOffTheMapTab() {
        assertEquals("Grade anterior · atualizando…", MapScan.statusWord(busy = true, manual = false, synced = true))
        assertEquals("Grade anterior · atualizando…", MapScan.statusWord(busy = true, manual = true, synced = true))
        assertEquals("Sincronizado", MapScan.statusWord(busy = false, manual = false, synced = true))
        assertEquals("Revisado", MapScan.statusWord(busy = false, manual = true, synced = true))
        assertTrue(MapScan.BAR_DP in 6..8)
        // recolhido: a sub-aba avisa do escaneamento em qualquer outra aba
        assertEquals("Mapa ⟳", PalcoTabsState.label(PalcoSubTab.MAP, scanning = true).replace(PalcoSubTab.MAP.label, "Mapa"))
        assertEquals(PalcoSubTab.VS.label, PalcoTabsState.label(PalcoSubTab.VS, scanning = true))
        try {
            PalcoNav.mapVisible = true
            assertNull(PalcoNav.recalcBanner("Recalculando a grade…"))
            PalcoNav.mapVisible = false
            assertEquals("Recalculando a grade…", PalcoNav.recalcBanner("Recalculando a grade…"))
        } finally { PalcoNav.mapVisible = false }
    }

    @Test
    fun tappingAVsOpensTheCockpitAndOnlyAsksWhenAnotherVsIsPlaying() {
        assertEquals(VsPick.Action.OPEN, VsPick.decide(playing = true, currentId = "a", targetId = "a"))
        assertEquals(VsPick.Action.CONFIRM, VsPick.decide(playing = true, currentId = "a", targetId = "b"))
        assertEquals(VsPick.Action.SWAP, VsPick.decide(playing = false, currentId = "a", targetId = "b"))
        assertEquals(VsPick.Action.SWAP, VsPick.decide(playing = false, currentId = null, targetId = "b"))
    }

    @Test
    fun studioLandscapeRightColumnFitsTheVerticalBudget() {
        assertTrue(StudioHeaderSpec.sidePanelDp() <= 305)
        assertTrue(StudioHeaderSpec.SIDE_ROW2_DP >= StudioHeaderSpec.twoLineMinDp(1.15f))
        assertFalse(StudioHeaderSpec.SIDE_ROW1_DP < 34)
    }
}
