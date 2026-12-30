package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8b-2 — fim natural da música: leitura do contador do motor, Click com o Sync Link e "Ao terminar". */
class StageV78b2EndTest {
    /** Motor de mentira com a regra do C++: no fim natural o VS para, o Click obedece ao aviso do Kotlin e o contador anda. */
    private class Rig(link: Boolean) {
        var engine = TransportFrame(outputActive = true, vsDurSec = 200f, vsEndCount = 7)
        var info = StageTransportInfo(songId = "a", bandName = "Banda", hasStageAudio = true, syncLink = link)
        var engineStopsClick = true
        val told = mutableListOf<Boolean>()
        var kotlinStops = 0
        var ended = 0
        var hook: () -> Unit = {}
        val loop = StageTransportLoop({ engine }, { _, _ -> }, {}, {}, { 0L },
            stopClick = { kotlinStops++; engine = engine.copy(clickPlaying = false) },
            clickStopsAtEnd = { told += it; engineStopsClick = it },
            trackEnded = { ended++; hook() }).also { it.info = { info } }

        fun set(vs: Boolean, click: Boolean, count: Int = 0) {
            engine = engine.copy(vsPlaying = vs, clickPlaying = click, countInRemaining = count)
            loop.step()
        }
        /** O fim no motor, sem o laço ler ainda. */
        fun engineEnds() {
            engine = engine.copy(vsPlaying = false, vsPosSec = 0f, vsEndCount = engine.vsEndCount + 1,
                clickPlaying = engine.clickPlaying && !engineStopsClick)
        }
        fun naturalEnd() { engineEnds(); loop.step() }
        val click get() = engine.clickPlaying
    }

    // ---------------- leitura do evento ----------------

    @Test fun oneEventPerNaturalEndAndTheFirstReadingIsOnlyTheBaseline() {
        val r = Rig(link = true)
        r.set(vs = false, click = false)
        assertEquals("app reaberto com o contador em 7: nada acabou agora", 0, r.ended)
        r.set(vs = true, click = true)
        r.naturalEnd()
        assertEquals(1, r.ended)
        repeat(10) { r.loop.step() }
        assertEquals("sem disparo duplo", 1, r.ended)
        r.set(vs = true, click = true)
        r.naturalEnd()
        assertEquals(2, r.ended)
    }

    @Test fun pauseSeekAndTrackSwapAreNotEnds() {
        val r = Rig(link = true)
        r.set(vs = true, click = true)
        r.set(vs = false, click = false)          // pausa ou troca de VS: o contador não anda
        r.engine = r.engine.copy(vsPosSec = 199f)  // seek
        r.loop.step()
        assertEquals(0, r.ended)
    }

    @Test fun aLateReadingStillSeesTheEndButNeverOverANewStart() {
        val r = Rig(link = true)
        r.set(vs = true, click = true)
        r.engineEnds()
        r.set(vs = true, click = true)             // o músico deu Play antes da leitura (tela apagada, 0,3 s)
        assertEquals("a música já recomeçou: não troca", 0, r.ended)
        r.engineEnds()
        r.set(vs = false, click = true, count = 4) // contagem nova
        r.set(vs = false, click = false)
        assertEquals("o fim engolido não volta depois", 0, r.ended)
        r.set(vs = true, click = false)
        r.info = r.info.copy(startPending = true)
        r.naturalEnd()
        assertEquals("Play já pedido, esperando o mapa", 0, r.ended)
    }

    @Test fun anEndDuringTheUpdaterPauseIsForgotten() {
        val r = Rig(link = true)
        r.set(vs = true, click = true)
        r.loop.pause()
        r.engineEnds()
        assertNull(r.loop.step())
        r.loop.resume()
        r.loop.step()
        assertEquals(0, r.ended)
        r.set(vs = true, click = true)
        r.naturalEnd()
        assertEquals("depois volta a valer", 1, r.ended)
    }

    // ---------------- Click: o motor e o Kotlin dão a mesma resposta ----------------

    @Test fun linkOnStopsBothInTheEngine() {
        val r = Rig(link = true)
        r.set(vs = true, click = true)
        r.naturalEnd()
        assertFalse(r.click)
        assertEquals("o motor já parou: o Kotlin não precisa agir", 0, r.kotlinStops)
        assertEquals("avisado uma vez só", listOf(true), r.told)
    }

    @Test fun linkOffKeepsTheClickAndKotlinDoesNotKillItLater() {
        // Click ligado antes, com o Link desligado
        val solo = Rig(link = false)
        solo.set(vs = false, click = true)
        solo.set(vs = true, click = true)
        assertFalse(solo.engineStopsClick)
        solo.naturalEnd()
        repeat(20) { solo.loop.step() }
        assertTrue(solo.click)
        assertEquals(0, solo.kotlinStops)
        assertEquals("o evento de fim sai igual", 1, solo.ended)
        // Click ligado no meio da música
        val mid = Rig(link = false)
        mid.set(vs = true, click = false)
        mid.set(vs = true, click = true)
        mid.naturalEnd()
        repeat(20) { mid.loop.step() }
        assertTrue(mid.click)
        // Link desligado à mão no meio da música
        val hand = Rig(link = true)
        hand.set(vs = true, click = true)
        hand.info = hand.info.copy(syncLink = false)
        hand.loop.step()
        hand.naturalEnd()
        repeat(20) { hand.loop.step() }
        assertTrue(hand.click)
        assertEquals(listOf(true, false), hand.told)
    }

    @Test fun engineAndKotlinAgreeInEveryCase() {
        for (link in listOf(true, false)) for (before in listOf(true, false)) for (count in listOf(0, 4)) for (flip in listOf(true, false)) {
            fun play() = Rig(link).also { r ->
                r.set(vs = false, click = before || count > 0, count = count)
                r.set(vs = true, click = true)
                if (flip) { r.info = r.info.copy(syncLink = !link); r.loop.step() }
            }
            val natural = play().also { it.naturalEnd() }
            val manual = play().also { it.set(vs = false, click = true) } // o mesmo fim, decidido só pelo Kotlin
            assertEquals("link=$link antes=$before contagem=$count virou=$flip", manual.click, natural.click)
            assertEquals(0, natural.kotlinStops)
        }
    }

    // ---------------- Parar × Carregar próxima ----------------

    private val vs1 = VsTrackItem(id = "v1", title = "YMCA", filePath = "/vs/1.pcm", durationSec = 200f)
    private val vs3 = vs1.copy(id = "v3", title = "Billie Jean", filePath = "/vs/3.pcm")
    private val loose = vs1.copy(id = "v9", title = "Avulso", filePath = "/vs/9.pcm")
    private val songs = listOf(SetlistSong(id = "a", title = "YMCA", vsTrackId = "v1"),
        SetlistSong(id = "b", title = "Billie Jean"), // mesmo nome do v3, mas SEM vínculo
        SetlistSong(id = "c", title = "Beat It", artist = "Michael", vsTrackId = "v3"))
    private val ws = StageWorkspace(bands = listOf(BandProfile(id = "t", name = "Thriller", songs = songs, vsLibrary = listOf(vs1, vs3, loose))),
        activeBandId = "t", activeSongId = "a")
    private val load = EndOfSong.Mode.LOAD_NEXT
    private fun next(mode: EndOfSong.Mode = load, w: StageWorkspace = ws, over: Pair<String?, String>? = null, query: String = "", busy: Boolean = false) =
        EndOfSong.next(mode, w, over, query, busy)

    @Test fun stopLoadsNothing() {
        assertNull(next(mode = EndOfSong.Mode.STOP))
    }

    @Test fun loadNextWithoutAVsOpensTheSongAndCreatesNoLink() {
        val n = next()!!
        assertEquals("b", n.workspace.activeSongId)
        assertSame("nenhuma música, VS ou vínculo muda", ws.bands, n.workspace.bands)
        assertNull("título igual ao de um VS não vincula", n.workspace.bands[0].songs[1].vsTrackId)
        assertNull("o Palco fica sem VS", StageVsIdentity.loaded(null, n.song, ws.bands[0]))
        assertEquals("Próxima: Billie Jean (sem VS, só Click)", n.message)
    }

    @Test fun loadNextWithAVsUsesTheManualLinkAndTheLastOneStops() {
        val n = next(w = ws.copy(activeSongId = "b"))!!
        assertEquals("c", n.song.id)
        assertEquals("v3", StageVsIdentity.loaded(null, n.song, ws.bands[0])?.id)
        assertEquals("Próxima carregada: Beat It", n.message)
        assertNull("última do Setlist: não dá a volta", next(w = ws.copy(activeSongId = "c")))
        assertNull("nenhuma música aberta", next(w = ws.copy(activeSongId = null)))
    }

    @Test fun outsideTheShowFlowNothingIsLoaded() {
        assertNull("gravando, no Estúdio ou ajustando a grade", next(busy = true))
        assertNull("VS avulso não anda a fila", next(over = "a" to "v9"))
        assertNotNull("avulso escolhido para outra música não conta", next(over = "c" to "v9"))
    }

    @Test fun theQueueIsTheSameAsTheLockScreenNextButton() {
        assertEquals("busca ativa: segue a lista filtrada", "c", next(w = ws.copy(activeSongId = "a", bands = ws.bands.map { b ->
            b.copy(songs = b.songs.map { if (it.id == "a") it.copy(artist = "Michael") else it }) }), query = "michael")!!.song.id)
        assertNull("a música que tocava está fora da busca", next(query = "beat"))
    }

    /** O laço inteiro: fim natural com o Sync Link desligado → a próxima abre e o Click segue vivo. */
    @Test fun loadNextWithTheLinkOffKeepsTheClickAliveAcrossTheLoad() {
        val r = Rig(link = false)
        var open = ws
        r.hook = {
            open = next(w = open)!!.workspace
            r.info = r.info.copy(songId = open.activeSongId)
        }
        r.set(vs = false, click = true)
        r.set(vs = true, click = true)
        r.naturalEnd()
        repeat(20) { r.loop.step() }
        assertEquals("andou uma música só", "b", open.activeSongId)
        assertTrue(r.click)
        assertEquals(0, r.kotlinStops)
        assertFalse("a próxima entra parada", r.engine.vsPlaying)
    }
}
