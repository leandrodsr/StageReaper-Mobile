package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v6.4: harmonia estabilizada pelo baixo e layout estilo Cifra Club. */
class CifraTest {
    @Test
    fun oneBeatFlickerIsRemovedPerHalfBar() {
        // C G C C | G G G C  (meio-compasso = 2 batidas)
        val roots = intArrayOf(0, 7, 0, 0, 7, 7, 7, 0)
        val names = CifraHarmony.stabilize(roots, IntArray(8) { 1 }, IntArray(8) { -1 }, 2)
        assertEquals(listOf("C", "C", "C", "C", "G", "G", "G", "G"), names)
    }

    @Test
    fun bassMakesSlashChordsOnlyOnChordTones() {
        val names = CifraHarmony.stabilize(intArrayOf(0, 0, 0, 0, 9, 9), intArrayOf(1, 1, 1, 1, 2, 2), intArrayOf(4, 4, 2, 2, 4, 4), 2)
        assertEquals(listOf("C/E", "C/E", "C", "C", "Am/E", "Am/E"), names)
        // power chord não ganha barra
        assertEquals(listOf("G5", "G5"), CifraHarmony.stabilize(intArrayOf(7, 7), intArrayOf(0, 0), intArrayOf(2, 2), 2))
    }

    @Test
    fun bassOnPreviousRootHoldsTheChordThroughNoChord() {
        val names = CifraHarmony.stabilize(intArrayOf(9, 9, -1, -1, -1, -1), intArrayOf(2, 2, 0, 0, 0, 0), intArrayOf(9, 9, 9, 9, -1, -1), 2)
        assertEquals(listOf("Am", "Am", "Am", "Am", null, null), names)
    }

    @Test
    fun bassPitchClassPerBeat() {
        val beats = doubleArrayOf(0.0, 0.5, 1.0, 1.5)
        val pc = CifraHarmony.bassPcPerBeat(beats, listOf(Triple(0.0, 0.9, 40), Triple(1.0, 1.4, 43)))
        assertEquals(listOf(4, 4, 7, -1), pc.toList())
    }

    @Test
    fun plainLyricsFollowVocalBlocks() {
        val t = CifraLayout.timePlainLyrics(listOf("primeira linha da letra", "segunda"), listOf(10.0 to 14.0, 20.0 to 22.0))
        assertEquals(2, t.size)
        assertEquals(10.0, t[0].first, 1e-9)
        assertTrue(t[1].first > t[0].first)
        assertEquals("segunda", t[1].third)
        assertTrue(CifraLayout.plainLyrics("[Refrão]\nG  D\nlinha um\n\nlinha dois").let { it == listOf("linha um", "linha dois") })
    }

    @Test
    fun layoutPlacesChordsOverLyricsAndTracksPlayhead() {
        val sync = CifraSync(listOf(0.0 to "G", 4.0 to "D", 6.0 to "Em", 12.0 to "C"), listOf(0.0, 2.0, 4.0, 6.0, 8.0, 10.0, 12.0), emptyList())
        val lines = CifraLayout.build(sync, listOf(Triple(4.0, 8.0, "Eu vou cantar aqui agora"), Triple(8.0, 12.0, "segunda parte")))
        // instrumental 0–4 s (G), letra 1 (D em 0, Em no meio), letra 2 (Em já soando), final (C)
        assertEquals("", lines[0].text)
        assertEquals(listOf("G"), lines[0].chords.map { it.name })
        val l1 = lines.first { it.text.startsWith("Eu vou") }
        assertEquals(listOf("D", "Em"), l1.chords.map { it.name })
        assertEquals(0, l1.chords[0].col)
        assertTrue(l1.chords[1].col >= 2)
        assertEquals(2, CifraLayout.currentChord(sync, 7.0))
        assertEquals(lines.indexOf(l1), CifraLayout.currentLine(lines, 5.0))
        // v6.5: colunas por compasso — Em entra 1 compasso depois de D (24 letras em 2 compassos = 12 colunas por compasso)
        assertEquals(12, l1.chords[1].col)
        assertEquals(3, l1.bar)
        // a segunda linha termina no fim da própria letra (12 s) e o C vira linha instrumental
        assertEquals(listOf("C"), lines.last().chords.map { it.name })
    }

    @Test
    fun lyricStartsSnapToHalfBars() {
        // compassos de 2 s; letra cantada em 4,3 s → começa no compasso 3 (4,0 s), não no tempo da sílaba
        val sync = CifraSync(listOf(0.0 to "A", 4.0 to "E"), List(9) { it * 2.0 }, emptyList())
        val lines = CifraLayout.build(sync, listOf(Triple(4.3, 7.9, "linha cantada")))
        val l = lines.first { it.text.isNotEmpty() }
        assertEquals(4.0, l.startSec, 1e-9)
        assertEquals(2.0, CifraLayout.barPos(sync.bars, 4.0), 1e-9)
    }

    @Test
    fun vocalBlocksMergeShortBreaths() {
        assertEquals(listOf(1.0 to 3.5, 6.0 to 7.0), CifraSync.vocalBlocks(listOf(1.0 to 2.0, 2.5 to 3.5, 6.0 to 7.0)))
    }

    @Test
    fun aVilaRespellsInCMinorAndRepeatsAreMarked() {
        // V7.5: o nativo sai em sustenidos; em Dó menor a cifra é Ab, Bb5, Eb5 (A Vila: Cm · G# · A#5 · G5 · C5 · D#5)
        val raw = listOf("Cm", "Cm", "G#", "A#5", "Cm", "G5", "C5", "D#5", "A#5", null)
        assertEquals(3, CifraSpelling.majorKey(raw))
        assertEquals(listOf("Cm", "Cm", "Ab", "Bb5", "Cm", "G5", "C5", "Eb5", "Bb5", null), CifraSpelling.respell(raw))
        assertEquals("Ab/C", CifraSpelling.spell("G#/C", true))
        // tons de sustenido continuam em sustenido
        assertEquals(listOf("E", "C#m", "A", "B"), CifraSpelling.respell(listOf("E", "C#m", "A", "B")))
        // o mesmo Cm que fecha uma linha e só continua na próxima vira "%" (a linha/compasso continua na lista)
        val bars = (0..8).map { it * 2.0 }
        val lines = CifraLayout.build(CifraSync(listOf(0.0 to "Cm", 9.0 to "Ab"), bars, emptyList()), emptyList())
        assertEquals(listOf(false), lines[0].chords.map { it.repeat })
        assertTrue(lines[1].chords.single().repeat)
        assertEquals(1, lines.first { l -> l.chords.any { it.name == "Ab" } }.chords.count { it.repeat })
    }
}
