package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.FloatBuffer

/** v6.5: Viterbi semi-CRF do Transkun contra o fixture sintético do pacote (ref3c_syn / ref3c_forced). */
class TranskunViterbiTest {
    private val t = 6
    private val k = 90
    private fun syn(): FloatBuffer {
        val s = FloatArray(t * t * k) { -5f }
        fun set(e: Int, b: Int, j: Int, v: Float) { s[(e * t + b) * k + j] = v }
        set(3, 1, 5, 4f); set(5, 5, 5, 2f); set(4, 0, 10, 6f); set(2, 2, 20, 3f)
        return FloatBuffer.wrap(s)
    }

    @Test
    fun syntheticFixture() {
        val iv = TranskunViterbi.decode(syn(), t, k)
        assertEquals(listOf(Triple(5, 1, 3), Triple(5, 5, 5)), iv.filter { it.first == 5 })
        assertEquals(listOf(Triple(10, 0, 4)), iv.filter { it.first == 10 })
        assertEquals(listOf(Triple(20, 2, 2)), iv.filter { it.first == 20 })
        assertEquals(4, iv.size)
    }

    @Test
    fun forcedStartSkipsTheEarlierInterval() {
        val forced = IntArray(k).also { it[5] = 4 }
        val iv = TranskunViterbi.decode(syn(), t, k, forced)
        assertEquals(listOf(Triple(5, 5, 5)), iv.filter { it.first == 5 })
        assertEquals(listOf(Triple(10, 0, 4)), iv.filter { it.first == 10 })
    }

    @Test
    fun notificationTextShowsPercentAndPhase() {
        val s = TranscriptionJobs.State("id", "Música", progress = 0.42f, phase = "MuScriptor: bloco 3 de 10")
        assertEquals("42% · MuScriptor: bloco 3 de 10", TranscriptionJobs.notificationText(s))
        assertEquals("Transcrição cancelada.", TranscriptionJobs.notificationText(s.copy(running = false, error = "Transcrição cancelada.")))
    }
}
