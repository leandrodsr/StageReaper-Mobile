package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7 — redesenho de UI: cabeçalho do Estúdio e encaixe da coluna da direita em paisagem. */
class StageV77UiTest {
    @Test
    fun studioTitleStripShowsSongAndArtist() {
        assertEquals("When The Lights Are Down — Kamelot", StudioHeaderSpec.title("When The Lights Are Down", "Kamelot", ""))
        assertEquals("artista da partitura quando o Setlist não tem", "A Vila — Banda X", StudioHeaderSpec.title("A Vila", "", "Banda X"))
        assertEquals("Spring Yard Zone", StudioHeaderSpec.title("Spring Yard Zone", " ", ""))
        assertEquals(32, StudioHeaderSpec.TITLE_STRIP_DP)
        assertTrue(StudioHeaderSpec.SCORE_TOP_PAD_DP in 6..8)
    }

    @Test
    fun landscapeStudioSidePanelFitsA360DpScreenWithRoomBelow() {
        // S25 deitado: 360 dp de altura lógica − barra de status (24 dp); folga limpa ≥ 8 dp sob "Sincronia"
        val available = 360 - 24
        val used = StudioHeaderSpec.sidePanelDp()
        assertTrue("$used dp de $available", available - used >= 8)
        assertTrue(StudioHeaderSpec.SIDE_CATEGORY_DP in 36..40)
    }
}
