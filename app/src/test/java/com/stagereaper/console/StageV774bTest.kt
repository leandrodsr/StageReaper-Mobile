package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V7.7.4b — Afinador deitado no S25: rótulos do arco sem colisão, linha única nota | cents | Hz e toggle sem corte. */
class StageV774bTest {
    @Test
    fun compactArcShowsSpacedLabelsWithoutCollisionsOrTouchingTheTicks() {
        // v7.8c-ui: sem o "0" embaixo do ponteiro em repouso
        assertEquals(listOf(-50, -25, 25, 50), TunerSpec.arcLabelCents(true))
        // raio real deitado: altura 96 dp − pivô 14 − margem 4 = 78 dp (e telas mais apertadas/folgadas)
        for (r in listOf(60f, 78f, 96f, 120f)) {
            val ls = TunerSpec.labelLayout(r, compact = true)
            assertEquals(listOf("-50", "-25", "+25", "+50"), ls.map { it.text })
            assertTrue("$r dp: rótulos encostando", TunerSpec.noCollision(ls))
            assertTrue("$r dp: rótulo raspando nos traços", ls.all { TunerSpec.clearOfTicks(it, r, compact = true) })
            assertTrue("$r dp: acima da linha do pivô", ls.all { it.y + it.h / 2f < 0f })
            assertTrue(ls.all { it.fontDp in 8f..10f })
        }
        // de pé: a cada 10 só sem colisão; se não couber, os 4 espaçados — nunca "-20100+1020"
        for (r in listOf(100f, 107f, 130f, 160f)) {
            val ls = TunerSpec.labelLayout(r, compact = false)
            assertTrue("$r dp", TunerSpec.noCollision(ls))
            assertTrue(ls.all { TunerSpec.clearOfTicks(it, r, compact = false) })
        }
    }

    @Test
    fun singleLineReadoutFollowsTheRealTwoPaneDecision() {
        // S25 deitado: painel real ~ 612 × 300 dp → duas colunas (regra do AdaptivePaneLayout)…
        assertTrue(StageLayout.adaptiveTwoPane(612f, 300f, landscape = true, expanded = false))
        // …e o cartão do arco fica compacto (nota | cents | Hz numa linha) sempre que as duas colunas abrirem
        assertTrue(TunerSpec.compactGauge(paneTwoColumns = true))
        assertFalse(TunerSpec.compactGauge(paneTwoColumns = false))
        // a estimativa antiga (≥ 600 dp de conteúdo) podia ficar abaixo disso com o painel já em duas colunas
        assertTrue(StageLayout.ADAPTIVE_TWO_PANE_MIN_DP < StageLayout.TWO_PANE_MIN_DP)
        assertFalse(StageLayout.adaptiveTwoPane(360f, 700f, landscape = false, expanded = false))
        assertEquals(28, TunerSpec.READOUT_LANDSCAPE_DP)
    }

    @Test
    fun modeToggleLabelNeverTouchesThePillEdges() {
        assertEquals("Cromático / Cordas", TunerSpec.modeLabel(0, 200f))
        // painel direito deitado: pílula ~ 270 dp → segmento ~ 135 dp. v7.8c-ui: o nome inteiro cabe (11 sp, margem 4 dp)
        fun width(l: String, seg: Float) = if (TunerSpec.modeTight(seg) && l == TunerSpec.MODES[0])
            TunerSpec.labelWidthDp(l, TunerSpec.MODE_TIGHT_FONT_SP, TunerSpec.MODE_TIGHT_PAD_DP) else TunerSpec.labelWidthDp(l)
        val narrow = TunerSpec.modeLabel(0, 135f)
        assertTrue(narrow, width(narrow, 135f) <= 135f)
        assertEquals("Cromático / Cordas", narrow)
        assertEquals("Cordas", TunerSpec.modeLabel(0, 70f))
        assertEquals("Bateria (Hz)", TunerSpec.modeLabel(1, 135f))
        assertTrue("Bateria (Hz) também cabe", TunerSpec.labelWidthDp("Bateria (Hz)") <= 135f)
        for (w in listOf(70f, 110f, 135f, 160f, 220f)) {
            val l = TunerSpec.modeLabel(0, w)
            assertTrue("$w: $l", width(l, w) <= w || l == "Cordas")
        }
    }
}
