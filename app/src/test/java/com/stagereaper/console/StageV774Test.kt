package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7.4 — Spotify aberto no Setlist, Afinador sem cortes, MediaSession e telemetria do metrônomo. */
class StageV774Test {
    @Test
    fun setlistSpotifyCardOpensByDefaultScrollsWithTheListAndHasNoHideButton() {
        assertTrue(SetlistReference.OPEN_BY_DEFAULT)
        assertTrue(SetlistReference.expanded.value)
        assertTrue(SetlistReference.SCROLLS_WITH_LIST)
        assertFalse(SetlistReference.ACTIONS.contains("Ocultar"))
        assertEquals(listOf("Link", "Abrir no Spotify"), SetlistReference.ACTIONS)
    }

    @Test
    fun tunerGridIsSymmetricWithoutHolesInBothModes() {
        val g = TunerSpec.rows(0)
        assertEquals(listOf("Cromático", "Drop D"), g[0].map { it.label })
        assertEquals(listOf("6ª E2", "5ª A2", "4ª D3"), g[1].map { it.label })
        assertEquals(listOf("3ª G3", "2ª B3", "1ª E4"), g[2].map { it.label })
        assertEquals(StageStudioExtensions.GUITAR_TARGETS.toSet(), g.flatten().toSet())
        assertEquals(StageStudioExtensions.GUITAR_TARGETS.size, g.flatten().size)
        val d = TunerSpec.rows(1)
        assertTrue("bateria: fileiras de 3 iguais", d.all { it.size == 3 })
        assertEquals(StageStudioExtensions.DRUM_TARGETS, d.flatten())
        assertEquals(listOf("Cromático / Cordas", "Bateria (Hz)"), TunerSpec.MODES)
    }

    @Test
    fun tunerFitsTheS25WithTheReferenceToneVisibleInPortraitAndLandscape() {
        val portrait = TunerSpec.portraitDp(360f)
        assertTrue("retrato: $portrait ≤ ${TunerSpec.S25_PORTRAIT_AVAILABLE_DP}", portrait <= TunerSpec.S25_PORTRAIT_AVAILABLE_DP)
        val landscape = TunerSpec.landscapeDp()
        assertTrue("paisagem: $landscape ≤ ${TunerSpec.S25_LANDSCAPE_AVAILABLE_DP}", landscape <= TunerSpec.S25_LANDSCAPE_AVAILABLE_DP)
        // toggle 34–38 dp sempre visível, gaps de 6 dp, botões de toque ≥ 34 dp
        for (w in listOf(false, true)) {
            assertTrue(TunerSpec.toggleDp(w) in 34..38)
            assertTrue(TunerSpec.rowDp(w) >= 34 && TunerSpec.toneDp(w) >= 38)
        }
        assertEquals(6, TunerSpec.GAP_DP)
        assertTrue("respiro no topo do cartão", TunerSpec.CARD_PAD_DP + TunerSpec.TOP_EXTRA_DP >= 14)
        assertEquals("--- cents", TunerSpec.centsText(null))
        assertEquals("+3.2 cents", TunerSpec.centsText(3.2f))
        assertEquals("--- Hz", TunerSpec.hzText(false, 0f))
        assertEquals("Ouvir Tom Alvo (440.0 Hz)", TunerSpec.toneLabel(440f))
    }
}
