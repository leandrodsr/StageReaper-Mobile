package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.1 (D1) — piano-roll das notas transcritas no mesmo relógio de quadros do Basic Pitch. */
class NoteChordsTest {
    @Test
    fun frameClockMatchesBasicPitch() {
        // basicPitchFrameTime (C++): quadro × hop − deslocamento × ⌊quadro / 172⌋
        val hop = 256.0 / 22050.0
        assertEquals(0.0, NoteChords.frameTime(0), 1e-12)
        assertEquals(171 * hop, NoteChords.frameTime(171), 1e-12)
        assertTrue("monotônico na virada da janela", NoteChords.frameTime(172) > NoteChords.frameTime(171))
        for (f in 1 until 5000) assertTrue(NoteChords.frameTime(f) > NoteChords.frameTime(f - 1))
    }

    @Test
    fun rollMarksOnlyActiveKeys() {
        val notes = listOf(Triple(1.0, 2.0, 48), Triple(1.0, 2.0, 55), Triple(1.5, 1.6, 40))
        val roll = NoteChords.pianoRoll(notes)
        val frames = NoteChords.frames(roll)
        assertTrue(frames > 0)
        fun on(t: Double, midi: Int): Boolean {
            val f = (0 until frames).first { NoteChords.frameTime(it) >= t }
            return roll[f * NoteChords.KEYS + midi - 21] > 0f
        }
        assertTrue(on(1.2, 48) && on(1.2, 55))
        assertTrue(!on(0.5, 48) && !on(1.2, 60))
        assertTrue(on(1.55, 40) && !on(1.8, 40))
    }

    @Test
    fun invalidNotesAreIgnoredWithoutCrash() {
        assertEquals(0, NoteChords.pianoRoll(emptyList()).size)
        val bad = listOf(Triple(2.0, 1.0, 60), Triple(0.0, 1.0, 5), Triple(Double.NaN, 1.0, 60), Triple(0.0, 1.0, 200))
        assertEquals(0, NoteChords.pianoRoll(bad).size)
    }
}
