package com.stagereaper.console

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v6.2: o porte Kotlin do OpenNoteTracker (MuScriptor) tem de decodificar igual ao original em Python. Tokens do
 * MuScriptor large (paridade do CI) + um segundo bloco com prólogo forçado; o esperado saiu de decode_model_tokens.
 */
class MuTrackerTest {
    private val chunk1 = intArrayOf(1168, 1040, 1134, 30, 1132, 1040, 1133, 1040, 55, 1303, 67, 1132, 1040, 1133, 1040, 92, 1132, 1040,
        1133, 1040, 104, 1132, 1040, 1133, 1040, 1301, 129, 1132, 1040, 1133, 1047, 1307, 154, 1132, 1047, 1133, 1047, 1303, 179, 1307)

    @Test
    fun decodesLikeTheOriginal() {
        val tr = MuTracker()
        tr.boundary(0.0, 5.0)
        chunk1.forEach { tr.feed(it) }
        val prompt = tr.tiePrompt()
        assertArrayEquals(intArrayOf(1168, 1047, 1134), prompt)
        tr.boundary(5.0, null)
        (prompt + intArrayOf(50, 1168, 1132, 1045, 1303)).forEach { tr.feed(it) }
        tr.finish()
        val got = tr.notes.map { Triple(if (it.isDrum) "drums" else it.program.toString(), it.pitch, Math.round(it.start * 1000) to Math.round(it.end * 1000)) }
            .sortedWith(compareBy({ it.first }, { it.second }, { it.third.first }))
        val want = listOf(
            Triple("33", 36, 270L to 640L), Triple("33", 36, 640L to 890L), Triple("33", 36, 890L to 1010L), Triple("33", 36, 1010L to 1260L),
            Triple("33", 43, 1260L to 1510L), Triple("33", 43, 1510L to 1520L),
            Triple("drums", 36, 1010L to 1020L), Triple("drums", 38, 520L to 530L), Triple("drums", 38, 1510L to 1520L),
            Triple("drums", 38, 5470L to 5480L), Triple("drums", 42, 1260L to 1270L), Triple("drums", 42, 1760L to 1770L)
        ).sortedWith(compareBy({ it.first }, { it.second }, { it.third.first }))
        assertEquals(want, got)
    }

    @Test
    fun halfFloatDecoding() {
        assertEquals(1.0f, StudioMuScriptor.halfToFloat(0x3C00.toShort()), 0f)
        assertEquals(-2.0f, StudioMuScriptor.halfToFloat(0xC000.toShort()), 0f)
        assertEquals(0.5f, StudioMuScriptor.halfToFloat(0x3800.toShort()), 0f)
        assertEquals(5.9604645e-8f, StudioMuScriptor.halfToFloat(0x0001.toShort()), 1e-12f)
    }

    @Test
    fun instrumentGroupsGoToTheRightTrack() {
        assertEquals(StudioTranscriber.Part.DRUMS, StudioMuScriptor.partOf(128, true))
        assertEquals(StudioTranscriber.Part.GUITAR, StudioMuScriptor.partOf(29, true))
        assertEquals(StudioTranscriber.Part.BASS, StudioMuScriptor.partOf(33, true))
        assertEquals(StudioTranscriber.Part.VOCALS, StudioMuScriptor.partOf(52, true))
        assertEquals(StudioTranscriber.Part.KEYS, StudioMuScriptor.partOf(0, true))
        assertEquals(StudioTranscriber.Part.VOCALS, StudioMuScriptor.partOf(80, false))
        assertEquals(StudioTranscriber.Part.OTHER, StudioMuScriptor.partOf(80, true))
    }
}
