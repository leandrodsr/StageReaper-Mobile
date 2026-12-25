package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8a-1 — transporte e MediaSession fora do Compose: cadência, tela apagada, fim da música e contagem. */
class StageV78TransportTest {
    /** Motor de mentira com relógio virtual: agenda os passos como o StageTransportPoller faz na thread principal. */
    private class Rig {
        var now = 0L
        var engine: TransportFrame? = TransportFrame(outputActive = true, vsDurSec = 200f)
        var info = StageTransportInfo(songId = "s1", songTitle = "Kamelot", bandName = "Banda", hasStageAudio = true, bpm = 170f)
        val published = mutableListOf<StageTransportSnapshot>()
        val sources = mutableListOf<Pair<Boolean, Boolean>>()
        val ui = mutableListOf<TransportFrame>()
        var shutdowns = 0
        var steps = 0
        private var nextAt: Long? = null
        val loop = StageTransportLoop({ engine }, { a, v -> sources += a to v }, { published += it }, { shutdowns++ }, { now })
            .also { it.info = { info }; it.onFrame = { f -> ui += f } }

        val sleeping get() = nextAt == null
        fun step() { steps++; nextAt = loop.step()?.let { now + it } }
        fun kick() { loop.wake(); step() }
        fun visible(v: Boolean) { loop.visible = v; step() }

        /** Avança o relógio; tocando, a posição do motor anda junto. Devolve quantos passos rodaram. */
        fun run(ms: Long): Int {
            val end = now + ms
            val before = steps
            while (true) {
                val at = nextAt?.takeIf { it <= end } ?: break
                advanceTo(at)
                step()
            }
            advanceTo(end)
            return steps - before
        }

        private fun advanceTo(t: Long) {
            engine = engine?.let { if (it.vsPlaying) it.copy(vsPosSec = it.vsPosSec + (t - now) / 1000f) else it }
            now = t
        }

        fun play() { engine = engine!!.copy(vsPlaying = true, clickPlaying = true); kick() }
    }

    @Test
    fun cadencePerState() {
        val r = StageTransportRules
        assertEquals("tocando e visível: 25 Hz", 40L, r.intervalMs(visible = true, active = true, inputActive = false, settling = false))
        assertEquals("parado e visível: 4 Hz", 250L, r.intervalMs(visible = true, active = false, inputActive = false, settling = false))
        val bg = r.intervalMs(visible = false, active = true, inputActive = false, settling = false)!!
        assertTrue("segundo plano tocando: 2 a 4 Hz", 1000.0 / bg in 2.0..4.0)
        assertNull("nada ativo em segundo plano: 0 Hz", r.intervalMs(visible = false, active = false, inputActive = false, settling = false))
        // Afinador e medidor de nível leem do mesmo laço: entrada ligada na tela não pode cair para 4 Hz
        assertEquals(40L, r.intervalMs(visible = true, active = false, inputActive = true, settling = false))
        assertNull(r.intervalMs(visible = false, active = false, inputActive = true, settling = false))
    }

    @Test
    fun whatCountsAsActive() {
        val r = StageTransportRules
        val f = TransportFrame()
        val i = StageTransportInfo()
        assertFalse(r.isActive(f, i))
        assertFalse("VS carregado e parado não é atividade", r.isActive(f, i.copy(hasStageAudio = true)))
        assertTrue(r.isActive(f.copy(vsPlaying = true), i))
        assertTrue(r.isActive(f.copy(clickPlaying = true), i))
        assertTrue("contagem", r.isActive(f.copy(countInRemaining = 4), i))
        assertTrue("Play esperando o mapa", r.isActive(f, i.copy(startPending = true)))
        assertTrue(r.isActive(f, i.copy(isRecording = true)))
        assertTrue(r.isActive(f, i.copy(recPlaybackPlaying = true)))
        assertTrue("Auto-Sync ouvindo a banda", r.isActive(f.copy(autoSync = true, inputActive = true), i))
    }

    @Test
    fun measuredRatesFollowTheScreenAndTheTransport() {
        val rig = Rig()
        rig.step()
        assertEquals("parado e visível", 4, rig.run(1000))
        rig.play()
        assertEquals("tocando e visível", 25, rig.run(1000))
        rig.visible(false)
        assertTrue("tela apagada tocando", rig.run(10_000) in 20..40)
        rig.engine = rig.engine!!.copy(vsPlaying = false, clickPlaying = false)
        rig.run(2000)
        assertTrue("parou com a tela apagada: dorme", rig.sleeping)
        assertEquals(0, rig.run(600_000))
        rig.visible(true)
        assertFalse("a tela voltou: acorda na hora", rig.sleeping)
        assertEquals(4, rig.run(1000))
    }

    @Test
    fun publishesWithTheScreenOffAndOnlyOnRealChanges() {
        val rig = Rig()
        rig.step()
        rig.play()
        rig.run(1000)
        rig.visible(false)
        rig.published.clear()
        rig.run(60_000)
        assertEquals("tocando 1 min: só o ressincronismo de 15 s", 4, rig.published.size)
        assertTrue(rig.published.all { it.isPlaying && it.vsPlaying && it.clickPlaying })
        // o Click é desligado no motor pela tela de bloqueio: o card acompanha
        rig.published.clear()
        rig.engine = rig.engine!!.copy(clickPlaying = false)
        rig.kick()
        assertEquals(1, rig.published.size)
        assertFalse(rig.published.single().clickPlaying)
        assertTrue(rig.published.single().vsPlaying)
    }

    /** Antes o salto só chegava ao card na próxima virada de 15 s: |◄ aos 0:12 deixava a barra correndo em 0:12+. */
    @Test
    fun seekInsideTheSame15sBlockCorrectsTheLockScreenPosition() {
        val rig = Rig()
        rig.step()
        rig.play()
        rig.visible(false)
        rig.run(12_000)
        val n = rig.published.size
        rig.engine = rig.engine!!.copy(vsPosSec = 0f)
        rig.run(300)
        assertEquals(n + 1, rig.published.size)
        assertTrue(rig.published.last().positionMs < 500L)
        rig.run(10_000)
        assertEquals("depois do salto volta a extrapolar sem republicar", n + 1, rig.published.size)
        // em 0,75x a posição anda mais devagar, e isso não é salto
        val slow = StageTransportSnapshot(isPlaying = true, vsPlaying = true, playbackSpeed = 0.75f)
        assertFalse(StageTransportRules.jumped(slow, 10_000L, slow.copy(positionMs = 7_500L)))
        assertTrue(StageTransportRules.jumped(slow, 10_000L, slow.copy(positionMs = 0L)))
        assertFalse("parado quem manda é a chave de 0,25 s", StageTransportRules.jumped(slow.copy(vsPlaying = false), 10_000L, slow))
    }

    @Test
    fun aSystemButtonWakesASleepingLoop() {
        val rig = Rig()
        rig.step()
        rig.visible(false)
        rig.run(5000)
        assertTrue(rig.sleeping)
        // Play no relógio: o pedido fica pendente até o mapa do VS responder, depois o motor toca
        rig.info = rig.info.copy(startPending = true)
        rig.kick()
        rig.run(4000)
        assertFalse("não dorme esperando o mapa", rig.sleeping)
        rig.engine = rig.engine!!.copy(vsPlaying = true)
        rig.info = rig.info.copy(startPending = false)
        rig.run(400)
        assertTrue(rig.published.last().vsPlaying)
        assertEquals("170 BPM • Tocando", StageMediaSessionHelper.artist(rig.published.last()))
        // troca de música parada: a duração chega depois da carga, dentro da janela acordada
        rig.engine = rig.engine!!.copy(vsPlaying = false, vsPosSec = 0f)
        rig.run(3000)
        assertTrue(rig.sleeping)
        rig.info = rig.info.copy(songId = "s2", songTitle = "Outra")
        rig.kick()
        rig.engine = rig.engine!!.copy(vsDurSec = 321f)
        rig.run(2000)
        assertEquals("Outra", rig.published.last().songTitle)
        assertEquals(321_000L, rig.published.last().durationMs)
        assertTrue(rig.sleeping)
    }

    @Test
    fun endOfSongWithTheScreenOffReachesTheLockScreenAndTheUi() {
        val rig = Rig()
        rig.step()
        rig.play()
        rig.visible(false)
        rig.run(20_000)
        rig.engine = rig.engine!!.copy(vsPlaying = false, clickPlaying = false, vsPosSec = 200f)
        rig.run(1000)
        val last = rig.published.last()
        assertFalse(last.isPlaying)
        assertEquals("170 BPM • Pronto", StageMediaSessionHelper.artist(last))
        assertEquals(200_000L, last.positionMs)
        assertFalse("a tela também fica sabendo, senão o próximo Play pausaria", rig.ui.last().vsPlaying)
        assertTrue(rig.sleeping)
        assertEquals("o VS segue carregado: o card fica", 0, rig.shutdowns)
    }

    @Test
    fun countInIsPublishedAndHandsOverToPlayingWithTheScreenOff() {
        val rig = Rig()
        rig.step()
        rig.visible(false)
        rig.engine = rig.engine!!.copy(countInRemaining = 4, clickPlaying = true)
        rig.kick()
        assertTrue(rig.published.last().isCountingIn)
        assertEquals("170 BPM • Contagem", StageMediaSessionHelper.artist(rig.published.last()))
        val n = rig.published.size
        for (left in 3 downTo 1) {
            rig.engine = rig.engine!!.copy(countInRemaining = left)
            rig.run(350)
            assertEquals(left, rig.ui.last().countInRemaining)
        }
        assertEquals("cada tempo da contagem não republica o card", n, rig.published.size)
        rig.engine = rig.engine!!.copy(countInRemaining = 0, vsPlaying = true)
        rig.run(350)
        assertFalse(rig.published.last().isCountingIn)
        assertTrue(rig.published.last().vsPlaying)
    }

    @Test
    fun autoSyncGuardRunsEveryStepAndItsBpmReachesTheCard() {
        val rig = Rig()
        rig.engine = rig.engine!!.copy(autoSync = true, liveBpm = 171.6f, inputActive = true)
        rig.step()
        assertEquals(171.6f, rig.published.last().bpm, 0.001f)
        assertEquals(true to false, rig.sources.last())
        rig.visible(false)
        rig.engine = rig.engine!!.copy(vsPlaying = true)
        rig.run(1000)
        assertEquals("VS tocando com a tela apagada: volta a seguir o mapa", true to true, rig.sources.last())
        assertEquals("uma chamada por passo", rig.steps, rig.sources.size)
        // a fração do BPM ao vivo não republica o card a cada leitura; o inteiro sim
        val n = rig.published.size
        rig.engine = rig.engine!!.copy(liveBpm = 171.9f)
        rig.run(1000)
        assertEquals(n, rig.published.size)
        rig.engine = rig.engine!!.copy(liveBpm = 173f)
        rig.run(1000)
        assertEquals(n + 1, rig.published.size)
        // desligado, ou leitura inválida: vale o BPM da tela
        assertNull(TransportFrame(autoSync = false, liveBpm = 90f).autoSyncBpm)
        assertNull(TransportFrame(autoSync = true, liveBpm = 0f).autoSyncBpm)
    }

    @Test
    fun serviceGoesDownOnceWithNothingLoadedAndComesBack() {
        val rig = Rig()
        rig.info = StageTransportInfo()
        rig.step()
        rig.run(5000)
        assertEquals(1, rig.shutdowns)
        assertTrue(rig.published.isEmpty())
        rig.engine = rig.engine!!.copy(clickPlaying = true)
        rig.run(300)
        assertEquals("Metrônomo 120 BPM (4/4)", rig.published.single().title)
        rig.engine = rig.engine!!.copy(clickPlaying = false)
        rig.run(300)
        assertEquals(2, rig.shutdowns)
    }

    @Test
    fun screenGoneKeepsPublishingWhatTheEnginePlays() {
        val gone = StageTransportInfo(songTitle = "Kamelot", hasStageAudio = true, isRecording = true, startPending = true, recPlaybackPlaying = true).detached()
        assertFalse(gone.isRecording || gone.startPending || gone.recPlaybackPlaying)
        assertEquals("Kamelot", gone.songTitle)
        assertTrue(StageTransportRules.keepAlive(TransportFrame(), gone))
    }

    @Test
    fun missingNativeEngineStillPublishesTheLoadedSong() {
        val rig = Rig()
        rig.engine = null
        rig.step()
        assertEquals("Kamelot", rig.published.single().title)
        assertTrue(rig.sources.isEmpty() && rig.ui.isEmpty())
    }

    @Test
    fun textsMatchTheV77Card() {
        val r = StageTransportRules
        val f = TransportFrame()
        val i = StageTransportInfo(songTitle = "Kamelot", bandName = "Banda", hasStageAudio = true, bpm = 169.9f)
        assertEquals("Pronto (Pausado) • Banda", r.subtitle(f, i, i.bpm))
        assertEquals("VS + Click (169 BPM) • Banda", r.subtitle(f.copy(vsPlaying = true, clickPlaying = true), i, i.bpm))
        assertEquals("Tocando • Banda", r.subtitle(f.copy(vsPlaying = true), i, i.bpm))
        assertEquals("Click 169 BPM (4/4) • Banda", r.subtitle(f.copy(clickPlaying = true), i, i.bpm))
        assertEquals("Gravando: Entrada + VS • Estéreo", r.subtitle(f, i.copy(isRecording = true), i.bpm))
        assertEquals("StageReaper Console", r.subtitle(f, StageTransportInfo(), 120f))
        assertEquals("Ouvindo: take 1", r.title(i.copy(recPlaybackPlaying = true, recPlaybackTitle = "take 1"), i.bpm))
        assertEquals("VS solto", r.title(i.copy(songTitle = null, stageAudioTitle = "VS solto"), i.bpm))
        assertEquals("Áudio no Palco", r.title(i.copy(songTitle = null), i.bpm))
        val s = r.snapshot(f.copy(vsPlaying = true, vsPosSec = 12.5f, vsDurSec = 200f), i.copy(vsRate = 0.85f), "s2")
        assertEquals(12_500L, s.positionMs)
        assertEquals(0.85f, s.playbackSpeed, 0f)
        assertEquals("s2", s.nextSongId)
        assertEquals("parado não usa a velocidade do VS", 1f, r.snapshot(f, i.copy(vsRate = 0.85f), null).playbackSpeed, 0f)
    }
}
