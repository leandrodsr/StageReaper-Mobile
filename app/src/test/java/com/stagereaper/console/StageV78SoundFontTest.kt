package com.stagereaper.console

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** v7.8b-1: a SoundFont do usuário nunca some por causa do fallback. */
class StageV78SoundFontTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeSynth(var broken: Set<String> = emptySet(), var defaultOk: Boolean = true) : SoundFontSession.Engine {
        @Volatile var loaded: String? = null
        val attempts = java.util.Collections.synchronizedList(ArrayList<String>())
        var onLoad: (String) -> Unit = {}
        override fun hasSoundFont() = loaded != null
        override fun loadFile(file: File): Boolean {
            attempts.add(file.name)
            onLoad(file.name)
            if (file.name in broken) return false
            loaded = file.name
            return true
        }
        override fun loadDefault(): Boolean {
            attempts.add("default")
            if (defaultOk) loaded = "default"
            return defaultOk
        }
    }

    private fun sf(name: String) = File(tmp.root, name).also { if (!it.exists()) it.writeText("sf2") }
    private fun custom() = SoundFontSession.Saved("Personalizada (.sf2)", sf("custom.sf2"))

    @Test
    fun fallbackKeepsTheUserSoundFontAndRetriesNextTime() {
        val synth = FakeSynth(broken = setOf("custom.sf2"))
        val session = SoundFontSession()
        assertTrue(session.ensure(synth) { listOf(custom()) })
        assertEquals("default", synth.loaded)
        assertEquals(SoundFontSession.FALLBACK_LABEL, session.name)
        assertTrue("a .sf2 do usuário continua no aparelho", File(tmp.root, "custom.sf2").isFile)

        val nextLaunch = FakeSynth()
        val again = SoundFontSession()
        assertTrue(again.ensure(nextLaunch) { listOf(custom()) })
        assertEquals("custom.sf2", nextLaunch.loaded)
        assertEquals("Personalizada (.sf2)", again.name)
    }

    @Test
    fun savedChoicesFollowTheOrderAndLoadOnlyOnce() {
        val synth = FakeSynth()
        val session = SoundFontSession()
        val missing = SoundFontSession.Saved("Pacote", File(tmp.root, "nao_existe.sf2"))
        val pack = SoundFontSession.Saved("FluidR3", sf("fluid.sf2"))
        assertTrue(session.ensure(synth) { listOf(missing, pack, custom()) })
        assertTrue(session.ensure(synth) { listOf(custom()) })
        assertEquals(listOf("fluid.sf2"), synth.attempts.toList())
        assertEquals("FluidR3", session.name)

        val nothingSaved = SoundFontSession()
        assertTrue(nothingSaved.ensure(FakeSynth()) { listOf(missing) })
        assertEquals(SoundFontSession.DEFAULT_LABEL, nothingSaved.name)
        assertFalse(SoundFontSession().ensure(FakeSynth(defaultOk = false)) { emptyList() })
    }

    @Test
    fun userChoiceDuringTheAutomaticLoadWins() {
        val synth = FakeSynth(broken = setOf("lenta.sf2"))
        val session = SoundFontSession()
        val loading = CountDownLatch(1)
        val chosen = CountDownLatch(1)
        synth.onLoad = { if (it == "lenta.sf2") { loading.countDown(); chosen.await(5, TimeUnit.SECONDS) } }
        val auto = thread { session.ensure(synth) { listOf(SoundFontSession.Saved("Lenta", sf("lenta.sf2")), custom()) } }
        assertTrue(loading.await(5, TimeUnit.SECONDS))
        val user = thread { session.userChange { synth.loadFile(sf("escolhida.sf2")); "Escolhida" } }
        // a escolha está esperando a trava: a carga automática não pode mais trocar para outra
        while (user.state != Thread.State.BLOCKED && user.isAlive) Thread.sleep(2)
        chosen.countDown()
        auto.join(5000); user.join(5000)
        assertFalse(auto.isAlive || user.isAlive)
        assertEquals("escolhida.sf2", synth.loaded)
        assertEquals("Escolhida", session.name)
    }

    @Test
    fun failedUserChoiceKeepsThePreviousOne() {
        val synth = FakeSynth()
        val session = SoundFontSession()
        session.ensure(synth) { listOf(custom()) }
        assertTrue(runCatching { session.userChange { error("não é uma .sf2") } }.isFailure)
        assertEquals("Personalizada (.sf2)", session.name)
        assertEquals("custom.sf2", synth.loaded)
    }

    @Test
    fun onlyTheExplicitDefaultForgetsTheUserSoundFont() {
        val session = SoundFontSession()
        var forgotten = 0
        assertFalse(session.restoreDefault(FakeSynth(defaultOk = false)) { forgotten++ })
        assertEquals("a SONiVOX não abriu: nada é apagado", 0, forgotten)
        assertTrue(session.restoreDefault(FakeSynth()) { forgotten++ })
        assertEquals(1, forgotten)
        assertEquals(SoundFontSession.DEFAULT_LABEL, session.name)
    }

    @Test
    fun removingTheActivePackGoesBackToTheUserSoundFont() {
        val synth = FakeSynth()
        val session = SoundFontSession()
        session.userChange { synth.loadFile(sf("fluid.sf2")); "FluidR3" }
        assertTrue(session.reload(synth) { listOf(custom()) })
        assertEquals("custom.sf2", synth.loaded)
        assertEquals("Personalizada (.sf2)", session.name)
    }
}
