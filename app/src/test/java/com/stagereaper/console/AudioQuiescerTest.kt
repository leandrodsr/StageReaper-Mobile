package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.1.9 (A5) — cancelar a atualização devolve exatamente o IN/OUT que estava aberto. */
class AudioQuiescerTest {
    private class Fake(var out: Boolean, var inp: Boolean, override val loaded: Boolean = true) : AudioQuiescer.Control {
        val calls = ArrayList<String>()
        override fun outputActive() = out
        override fun inputActive() = inp
        override fun stopPlayback() { calls += "stopPlayback" }
        override fun stopEngine() { calls += "stopEngine"; out = false; inp = false }
        override fun startEngine(enableInput: Boolean, enableOutput: Boolean): Boolean {
            calls += "start(in=$enableInput,out=$enableOutput)"; inp = enableInput; out = enableOutput; return true
        }
    }

    @Test
    fun cancelRestoresInputAndOutput() {
        val f = Fake(out = true, inp = true)
        val q = AudioQuiescer(f)
        q.quiesce()
        assertFalse(f.out || f.inp)
        assertTrue(q.resume())
        assertTrue(f.out && f.inp)
        assertEquals(listOf("stopPlayback", "stopEngine", "start(in=true,out=true)"), f.calls)
        assertFalse(q.resume())                   // devolve uma vez só
        assertNull(q.saved)
    }

    @Test
    fun outputOnlyStaysOutputOnlyAndSecondQuiesceKeepsFirstSnapshot() {
        val f = Fake(out = true, inp = false)
        val q = AudioQuiescer(f)
        q.quiesce()
        q.quiesce()                               // 2º toque em "Atualizar" com o motor já fechado
        assertTrue(q.resume())
        assertTrue(f.out); assertFalse(f.inp)
    }

    @Test
    fun nothingOpenMeansNothingReopened() {
        val f = Fake(out = false, inp = false)
        val q = AudioQuiescer(f)
        q.quiesce()
        assertFalse(q.resume())
        assertFalse(f.calls.any { it.startsWith("start") })
        val unloaded = Fake(out = true, inp = true, loaded = false)
        AudioQuiescer(unloaded).apply { quiesce(); assertFalse(resume()) }
        assertTrue(unloaded.calls.isEmpty())
    }
}
