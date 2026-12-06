package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** v6.3: Skip Silence, extensão por pista e emenda do MuTracker quando um bloco de 5 s é pulado. */
class MuPostTest {
    private fun tone(db: Double, n: Int = 80_000): FloatArray {
        val amp = 10.0.pow(db / 20.0) * kotlin.math.sqrt(2.0)
        return FloatArray(n) { (amp * sin(2 * PI * 220.0 * it / 16_000.0)).toFloat() }
    }

    @Test
    fun silenceThresholdIsMinus45DbRms() {
        assertTrue(MuPost.isSilent(FloatArray(80_000)))
        assertTrue(MuPost.isSilent(tone(-50.0)))
        assertFalse(MuPost.isSilent(tone(-40.0)))
        assertEquals(-30.0, MuPost.rmsDb(tone(-30.0)), 0.05)
    }

    @Test
    fun paddedLastBlockIsJudgedOnlyByRealSamples() {
        // 1 s de áudio a −40 dB + 4 s de zeros: no bloco inteiro daria −47 dB (pularia), nas amostras reais −40 dB
        val x = FloatArray(80_000)
        tone(-40.0, 16_000).copyInto(x)
        assertTrue(MuPost.isSilent(x))
        assertFalse(MuPost.isSilent(x, 16_000))
    }

    @Test
    fun rangeGuardPerTrack() {
        assertTrue(MuPost.inRange(StudioTranscriber.Part.GUITAR, 40))
        assertFalse(MuPost.inRange(StudioTranscriber.Part.GUITAR, 28))
        assertTrue(MuPost.inRange(StudioTranscriber.Part.BASS, 28))
        assertFalse(MuPost.inRange(StudioTranscriber.Part.BASS, 76))
        assertTrue(MuPost.inRange(StudioTranscriber.Part.DRUMS, 36))
    }

    @Test
    fun skippedBlockClosesOpenNotesAtItsStart() {
        val chunk1 = intArrayOf(1168, 1040, 1134, 30, 1132, 1040, 1133, 1040, 55, 1303, 67, 1132, 1040, 1133, 1040, 92, 1132, 1040,
            1133, 1040, 104, 1132, 1040, 1133, 1040, 1301, 129, 1132, 1040, 1133, 1047, 1307, 154, 1132, 1047, 1133, 1047, 1303, 179, 1307)
        val tr = MuTracker()
        tr.boundary(0.0, 5.0)
        chunk1.forEach { tr.feed(it) }
        tr.boundary(5.0, 10.0)          // bloco mudo: nada é alimentado
        tr.boundary(10.0, null)
        tr.tiePrompt().forEach { tr.feed(it) }
        tr.finish()
        val held = tr.notes.single { !it.isDrum && it.pitch == 43 && it.start > 1.0 && it.end > 1.6 }
        assertEquals(5.0, held.end, 1e-9)
        assertTrue(tr.notes.none { it.end > 5.0 + 1e-9 })
    }
}
