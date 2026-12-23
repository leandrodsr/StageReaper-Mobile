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
        assertEquals("${PalcoSubTab.MAP.label} ⟳", PalcoTabsState.label(PalcoSubTab.MAP, scanning = true))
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

    @Test
    fun setlistPreviewLoadsTheTrackEmbedOnlyWhenTheSongHasATrackLink() {
        val prev = SetlistReference.TapMode.PREVIEW
        assertEquals("https://open.spotify.com/embed/track/4uLU6hMCjMI75M1A2tKUQC?utm_source=generator&theme=0",
            SetlistReference.previewUrl(prev, "spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        assertEquals("https://open.spotify.com/embed/track/4uLU6hMCjMI75M1A2tKUQC?utm_source=generator&theme=0",
            SetlistReference.previewUrl(prev, "https://open.spotify.com/intl-pt/track/4uLU6hMCjMI75M1A2tKUQC?si=abc"))
        // sem faixa: só a seleção (a playlist do setlist continua como estava)
        assertNull(SetlistReference.previewUrl(prev, ""))
        assertNull(SetlistReference.previewUrl(prev, "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull("Só sel. nunca carrega prévia", SetlistReference.previewUrl(SetlistReference.TapMode.SELECT, "spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        // o campo Link do Setlist segue aceitando só playlist/álbum
        assertFalse(SetlistReference.accepts("spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        assertTrue(SetlistReference.accepts("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        // migração da chave v7.7.1
        assertEquals(SetlistReference.TapMode.APP, SetlistReference.parseMode(null, legacyOpenApp = true))
        assertEquals(SetlistReference.TapMode.SELECT, SetlistReference.parseMode(null, legacyOpenApp = false))
        assertEquals(prev, SetlistReference.parseMode("PREVIEW", legacyOpenApp = true))
        assertEquals(listOf("Só sel.", "Prévia", "App"), SetlistReference.TapMode.entries.map { it.label })
    }
}
