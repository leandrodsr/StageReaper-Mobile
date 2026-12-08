package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v7.1.9 (A6) — origem do re-scan de solo = origem do TxScoreBuilder, inclusive quando a cifra começa antes da
 * primeira nota (anacruse só de acorde). Antes, o re-scan ignorava a cifra e mirava um compasso adiantado.
 */
class A6OriginTest {
    /** 120 BPM, 4/4: 0 s = semínima −4 (compasso de anacruse), Tempo 1 do compasso 1 em 2 s. */
    private fun pickupGrid(): TxGrid {
        val n = 400
        return TxGrid(DoubleArray(n) { it * 24000.0 }, DoubleArray(n) { it - 4.0 }, 4.0, 120.0, 4, 4, false, null)
    }

    private fun note(s: Double, k: Int) = StudioTranscriber.TxNote(s, s + 0.4, k, 90)

    @Test
    fun chordBeforeFirstNoteMovesBothOriginsTogether() {
        val g = pickupGrid()
        val parts = listOf(StudioTranscriber.Part.GUITAR to listOf(note(2.0, 64), note(6.0, 67), note(20.0, 69)))
        val chords = MutableList<String?>(g.frames.size) { null }.also { it[1] = "E"; it[4] = "E"; it[8] = "A" }

        val built = TxScoreBuilder.build("t", "a", g, parts, chords)
        val q0 = SoloRescan.firstBarQuarter(g, parts, chords)
        assertEquals(-1, built.barOffset)                    // a cifra abre o compasso de anacruse
        assertEquals(built.barOffset * g.barQuarters, q0, 1e-9)

        // compasso 3 da partitura (o 1 é a anacruse) = 4 s–6 s; com a origem antiga (sem a cifra) seria 6 s–8 s
        val (s, e) = SoloRescan.window(g, q0, 3..3)
        assertEquals(4.0, s, 1e-6)
        assertEquals(6.0, e, 1e-6)
    }

    @Test
    fun withoutChordsOriginIsUnchanged() {
        val g = pickupGrid()
        val parts = listOf(StudioTranscriber.Part.GUITAR to listOf(note(2.0, 64), note(6.0, 67)))
        val built = TxScoreBuilder.build("t", "a", g, parts, null)
        assertEquals(0, built.barOffset)
        assertEquals(0.0, SoloRescan.firstBarQuarter(g, parts), 1e-9)
        assertEquals(0.0, SoloRescan.firstBarQuarter(g, parts, List(g.frames.size) { null }), 1e-9)
    }
}
