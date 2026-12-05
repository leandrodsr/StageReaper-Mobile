package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.4.11: grade por semínima (reta × tercina × sextina) na montagem da partitura transcrita. */
class StudioTupletTest {
    private val tpq = 960

    private fun parsed(quarters: List<Double>, channel: Int = 9, key: Int = 42) = StudioMidiImport.Parsed(
        division = tpq,
        notes = quarters.map { q ->
            val s = (q * tpq).toLong()
            StudioMidiImport.MidiNote(s, s + tpq / 8, key, 100, channel, 0)
        },
        tempos = listOf(0L to 100.0),
        timeSigs = listOf(Triple(0L, 4, 4)),
        trackNames = mapOf(0 to "Bateria"),
        programs = mapOf((0 to channel) to 0)
    )

    @Test
    fun straightGrooveNeverSwitches() {
        val q = (0 until 64).map { it * 0.25 + (if (it % 3 == 0) 0.02 else -0.015) }
        assertTrue(StudioMidiImport.beatModes(q).isEmpty())
    }

    @Test
    fun swungSixteenthsBecomeSextuplets() {
        val q = (0 until 8).flatMap { b -> listOf(0.0, 1.0 / 3, 0.5, 5.0 / 6).map { b + it + 0.01 } }
        val modes = StudioMidiImport.beatModes(q)
        assertEquals(8, modes.size)
        assertTrue(modes.values.all { it == 6 })
    }

    @Test
    fun eighthTripletsBecomeTriplets() {
        val q = (0 until 8).flatMap { b -> listOf(0.0, 1.0 / 3, 2.0 / 3).map { b + it - 0.01 } }
        val modes = StudioMidiImport.beatModes(q)
        assertTrue(modes.values.all { it == 3 })
        assertEquals(8, modes.size)
    }

    @Test
    fun isolatedOddBeatsAreIgnored() {
        val q = (0 until 160).map { it * 0.25 } + listOf(3.0 + 1.0 / 3, 17.0 + 2.0 / 3)
        assertTrue(StudioMidiImport.beatModes(q).isEmpty())
    }

    @Test
    fun scoreBarsStayComplete() {
        // Compasso 1 reto, compasso 2 em tercinas, compasso 3 suingado, compasso 4 misto — bateria + guitarra iguais
        val q = (0 until 4).flatMap { b -> listOf(0.0, 0.25, 0.5, 0.75).map { b + it } } +
            (4 until 8).flatMap { b -> listOf(0.0, 1.0 / 3, 2.0 / 3).map { b + it } } +
            (8 until 12).flatMap { b -> listOf(0.0, 1.0 / 3, 0.5, 5.0 / 6).map { b + it } } +
            listOf(12.0, 12.5, 13.0, 13.0 + 1.0 / 3, 13.0 + 2.0 / 3, 14.0, 15.0)
        val drums = parsed(q, 9, 42)
        val guitar = parsed(q, 0, 64)
        val both = StudioMidiImport.Parsed(tpq, drums.notes + guitar.notes.map {
            StudioMidiImport.MidiNote(it.start, it.end, it.key, it.velocity, 0, 1)
        }, drums.tempos, drums.timeSigs, mapOf(0 to "Bateria", 1 to "Guitarra"), mapOf((0 to 9) to 0, (1 to 0) to 29))
        val score = StudioMidiImport.toScore(both, "t", "a", legatoSlots = 2, tuplets = true)
        assertEquals(2, score.tracks.length.toInt())
        for (t in 0 until 2) {
            val bars = score.tracks[t].staves[0].bars
            assertEquals(4, bars.length.toInt())
            for (i in 0 until 4) {
                val beats = bars[i].voices[0].beats
                var units = 0.0
                var tuplets = 0
                for (j in 0 until beats.length.toInt()) {
                    val bt = beats[j]
                    val base = 48.0 / durationValue(bt.duration)
                    val dotted = if (bt.dots > 0) 1.5 else 1.0
                    val tup = if (bt.tupletNumerator > 1) bt.tupletDenominator / bt.tupletNumerator else 1.0
                    if (bt.tupletNumerator > 1) tuplets++
                    units += base * dotted * tup
                }
                assertEquals("faixa $t compasso ${i + 1}", 48.0, units, 1e-6)
                if (i == 0) assertEquals(0, tuplets)
                if (i == 1 || i == 2) assertTrue("faixa $t compasso ${i + 1}", tuplets > 0)
            }
        }
        // Só guitarra (sem bateria): nunca vira quiáltera
        val pitched = StudioMidiImport.toScore(guitar, "t", "a", legatoSlots = 2, tuplets = true)
        val pb = pitched.tracks[0].staves[0].bars
        for (i in 0 until pb.length.toInt()) {
            val beats = pb[i].voices[0].beats
            for (j in 0 until beats.length.toInt()) assertTrue(beats[j].tupletNumerator <= 1.0)
        }
    }

    @Test
    fun withoutTupletsNothingChanges() {
        val q = (0 until 32).map { it * 0.25 }
        val a = StudioMidiImport.toScore(parsed(q), "t", "a", legatoSlots = 2, tuplets = false)
        val b = StudioMidiImport.toScore(parsed(q), "t", "a", legatoSlots = 2, tuplets = true)
        val ba = a.tracks[0].staves[0].bars
        val bb = b.tracks[0].staves[0].bars
        assertEquals(ba.length.toInt(), bb.length.toInt())
        for (i in 0 until ba.length.toInt()) assertEquals(ba[i].voices[0].beats.length.toInt(), bb[i].voices[0].beats.length.toInt())
    }

    private fun durationValue(d: alphaTab.model.Duration): Double = when (d) {
        alphaTab.model.Duration.Whole -> 1.0
        alphaTab.model.Duration.Half -> 2.0
        alphaTab.model.Duration.Quarter -> 4.0
        alphaTab.model.Duration.Eighth -> 8.0
        alphaTab.model.Duration.Sixteenth -> 16.0
        alphaTab.model.Duration.ThirtySecond -> 32.0
        else -> 4.0
    }
}
