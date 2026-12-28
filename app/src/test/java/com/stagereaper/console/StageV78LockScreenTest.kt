package com.stagereaper.console

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v7.8a-2 — Click e ►| da tela de bloqueio, wakelock por estado, poller parado no atualizador e leitor do manual. */
class StageV78LockScreenTest {
    private val songs = listOf(
        SetlistSong(id = "a", title = "Abandoned", artist = "Kamelot"),
        SetlistSong(id = "b", title = "Paranoid", artist = "Black Sabbath"),
        SetlistSong(id = "c", title = "Forever", artist = "Kamelot"),
        SetlistSong(id = "d", title = "Iron Man", artist = "Black Sabbath")
    )

    /** Laço real com motor e relógio de mentira, como no StageTransportPoller. */
    private class Rig(songs: List<SetlistSong>) {
        var now = 0L
        var engine = TransportFrame(outputActive = true, vsDurSec = 200f)
        var info = StageTransportInfo(songId = "a", songTitle = "Abandoned", bandName = "Banda", songs = songs, hasStageAudio = true)
        val published = mutableListOf<StageTransportSnapshot>()
        val wake = mutableListOf<String>()
        var shutdowns = 0
        private val keeper = StageWakeKeeper({ wake += "acquire $it" }, { wake += "release" })
        val loop = StageTransportLoop({ engine }, { _, _ -> }, { published += it }, { shutdowns++ }, { now }, { keeper.update(it, now) })
            .also { it.info = { info } }

        fun run(ms: Long, stepMs: Long = 300L) {
            val end = now + ms
            while (now < end) { now += stepMs; loop.step() }
        }
    }

    @After
    fun clearCallbacks() {
        StageAudioService.onSystemToggleClick = null
        SetlistSearch.query = ""
    }

    private fun plan(lock: Boolean, pending: Boolean = false, click: Boolean, vs: Boolean, link: Boolean = true, audio: Boolean = true) =
        ClickToggle.plan(lock, pending, click, vs, link, audio)

    @Test
    fun lockScreenClickNeverStopsTheVsWithSyncLinkOn() {
        assertEquals("Link Click ligado, música tocando: só o Click sai", ClickToggle.Action.CLICK_OFF, plan(lock = true, click = true, vs = true))
        assertEquals(ClickToggle.Action.CLICK_ON_KEEP_VS, plan(lock = true, click = false, vs = true))
        // em nenhuma combinação com o VS tocando o bloqueio cai numa ação que pare ou recomece o VS
        val safe = setOf(ClickToggle.Action.CLICK_OFF, ClickToggle.Action.CLICK_ON_KEEP_VS)
        val b = listOf(false, true)
        for (pending in b) for (click in b) for (link in b)
            assertTrue("$pending $click $link", plan(true, pending, click, vs = true, link = link) in safe)
        // com tudo parado o bloqueio é igual ao botão da tela
        for (pending in b) for (click in b) for (link in b) for (audio in b)
            assertEquals(plan(false, pending, click, false, link, audio), plan(true, pending, click, false, link, audio))
    }

    @Test
    fun onScreenClickButtonKeepsTheOldBehaviour() {
        assertEquals("Link Click: desliga os dois", ClickToggle.Action.CLICK_AND_VS_OFF, plan(lock = false, click = true, vs = true))
        assertEquals(ClickToggle.Action.CLICK_OFF, plan(lock = false, click = true, vs = true, link = false))
        assertEquals(ClickToggle.Action.CLICK_OFF, plan(lock = false, click = true, vs = false))
        assertEquals(ClickToggle.Action.START_WITH_VS, plan(lock = false, click = false, vs = false))
        assertEquals(ClickToggle.Action.START_WITH_VS, plan(lock = false, click = false, vs = true))
        assertEquals(ClickToggle.Action.CLICK_ON, plan(lock = false, click = false, vs = false, link = false))
        assertEquals("sem áudio no Palco", ClickToggle.Action.CLICK_ON, plan(lock = false, click = false, vs = false, audio = false))
        assertEquals(ClickToggle.Action.CANCEL_START, plan(lock = false, pending = true, click = false, vs = false))
        assertTrue(ClickToggle.Action.CLICK_ON.clickOn && ClickToggle.Action.CLICK_ON_KEEP_VS.clickOn)
        assertFalse(ClickToggle.Action.CLICK_OFF.clickOn || ClickToggle.Action.CLICK_AND_VS_OFF.clickOn)
    }

    @Test
    fun lockScreenClickGoesThroughTheAppAndIsBlockedInTheCountIn() {
        var toggles = 0
        StageAudioService.onSystemToggleClick = { toggles++ }
        val snap = StageTransportSnapshot(hasVs = true, vsPlaying = true, clickPlaying = true, isPlaying = true, durationMs = 200_000L)
        StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.TOGGLE_CLICK, snap)
        assertEquals(1, toggles)
        StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.TOGGLE_CLICK, snap.copy(isCountingIn = true))
        StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.TOGGLE_CLICK, snap.copy(isRecording = true))
        assertEquals("contagem e gravação não são mexidas", 1, toggles)
    }

    @Test
    fun nextFollowsTheBandOrderWithoutSearchAndTheFilterWithIt() {
        val rig = Rig(songs)
        rig.loop.step()
        assertEquals("sem busca: ordem da banda", "b", rig.published.last().nextSongId)
        rig.info = rig.info.copy(searchQuery = "  kamelot ")
        rig.loop.step()
        assertEquals("busca ativa: próxima do filtro, publicada na hora", "c", rig.published.last().nextSongId)
        rig.info = rig.info.copy(songId = "c")
        rig.loop.step()
        assertNull("última do filtro: sem ►|", rig.published.last().nextSongId)
        rig.info = rig.info.copy(searchQuery = "   ")
        rig.loop.step()
        assertEquals("busca apagada: volta à banda", "d", rig.published.last().nextSongId)
        rig.info = rig.info.copy(songId = "a", searchQuery = "sabbath")
        rig.loop.step()
        assertEquals("ativa fora do filtro: a 1ª da lista na tela", "b", rig.published.last().nextSongId)
        rig.info = rig.info.copy(searchQuery = "xyz")
        rig.loop.step()
        assertNull("lista vazia na tela", rig.published.last().nextSongId)
    }

    @Test
    fun searchFilterIsTheSameOfTheSetlistScreen() {
        assertTrue("sem busca devolve a própria lista", SetlistSearch.filter(songs, " ") === songs)
        assertEquals(listOf("a", "c"), SetlistSearch.filter(songs, "KAMELOT").map { it.id })
        assertEquals(listOf("d"), SetlistSearch.filter(songs, "iron").map { it.id })
    }

    @Test
    fun wakeLockFollowsTheTransport() {
        val hold = "acquire ${StageWakeKeeper.HOLD_MS}"
        val rig = Rig(songs)
        rig.run(60_000)
        assertTrue("VS carregado e parado não segura a CPU", rig.wake.isEmpty())
        rig.engine = rig.engine.copy(vsPlaying = true)
        rig.run(1000)
        assertEquals(listOf(hold), rig.wake)
        // ensaio de 8 h (mais que as 6 h do wakelock antigo): nunca passa do prazo sem renovar
        rig.run(8 * 3_600_000L, stepMs = 10_000L)
        assertTrue(rig.wake.all { it == hold })
        assertTrue("${rig.wake.size} renovações", rig.wake.size >= 8 * 3_600_000L / StageWakeKeeper.HOLD_MS)
        assertTrue(StageWakeKeeper.RENEW_MS + 10_000L < StageWakeKeeper.HOLD_MS)
        rig.engine = rig.engine.copy(vsPlaying = false)
        rig.run(1000)
        assertEquals("parou com o VS carregado: solta, uma vez só", listOf("release"), rig.wake.filter { it != hold })
        assertEquals("release", rig.wake.last())
        // gravando sem VS nem Click também segura
        rig.wake.clear()
        rig.info = rig.info.copy(isRecording = true)
        rig.run(1000)
        rig.info = rig.info.copy(isRecording = false)
        rig.run(1000)
        assertEquals(listOf(hold, "release"), rig.wake)
    }

    @Test
    fun everyKindOfTransportHoldsTheCpuAndListeningDoesNot() {
        val r = StageTransportRules
        val f = TransportFrame()
        val i = StageTransportInfo(hasStageAudio = true)
        assertFalse(r.needsCpu(f, i))
        for (x in listOf(f.copy(vsPlaying = true), f.copy(clickPlaying = true), f.copy(countInRemaining = 2))) assertTrue(r.needsCpu(x, i))
        for (x in listOf(i.copy(startPending = true), i.copy(isRecording = true), i.copy(recPlaybackPlaying = true))) assertTrue(r.needsCpu(f, x))
        assertFalse("só ouvindo a entrada", r.needsCpu(f.copy(autoSync = true, inputActive = true), i))
    }

    @Test
    fun updaterStopsThePollerBeforeTheServiceAndNothingRevivesIt() {
        val rig = Rig(songs)
        rig.engine = rig.engine.copy(vsPlaying = true)
        rig.run(1000)
        val order = mutableListOf<String>()
        InstallSequence.quiesce(
            pausePoller = { order += "poller"; rig.loop.pause() },
            stopAudio = { order += "audio"; rig.engine = rig.engine.copy(vsPlaying = false); rig.loop.wake(); rig.loop.step() },
            shutdownService = { order += "service"; error("serviço já parado") }
        )
        assertEquals(listOf("poller", "audio", "service"), order)
        val n = rig.published.size
        rig.loop.wake()
        assertNull("pausado: nem o kick acorda", rig.loop.step())
        rig.run(30_000)
        assertEquals("nenhuma publicação religa o serviço", n, rig.published.size)
        assertEquals(0, rig.shutdowns)
        // cancelou a atualização: publica de novo mesmo sem nada ter mudado
        rig.loop.resume()
        assertTrue(rig.loop.step() != null)
        assertEquals(n + 1, rig.published.size)
        assertFalse(rig.published.last().vsPlaying)
    }

    // ---- Manual embutido -------------------------------------------------------------------------------------------

    private val manual by lazy {
        val f = listOf("../MANUAL_STAGEREAPER.md", "MANUAL_STAGEREAPER.md").map(::File).first { it.isFile }
        StageManual.parse(f.readText())
    }

    private fun ManualDocument.allBlocks() = preface + chapters.flatMap { c -> c.intro + c.sections.flatMap { it.blocks } }

    @Test
    fun embeddedManualRendersTheCurrentTextWithoutRawMarkdown() {
        val outsideCode = { t: String -> t.split('`').filterIndexed { i, _ -> i % 2 == 0 }.joinToString("").replace("**", "") }
        for (b in manual.allBlocks()) for (t in listOf(b.text) + b.header + b.rows.flatten())
            assertFalse(t, Regex("""\\[<>|*]|\]\(http|(?<!\S)\*\S""").containsMatchIn(outsideCode(t)))
        for (b in manual.allBlocks().filter { it.kind == ManualBlockKind.TABLE })
            assertTrue("coluna a mais em ${b.header}", b.rows.all { it.size == b.header.size })
        val lock = manual.chapters.single { it.title.startsWith("Tela de bloqueio") }
        assertEquals("11.1", lock.number)
        assertTrue(lock.intro.any { it.searchKey.contains("busca ativa") })
        assertEquals(listOf("1", "2", "3"), manual.chapters.take(3).map { it.number })
    }

    @Test
    fun everyManualShortcutFindsSomething() {
        val doc = manual
        for (term in ManualQuickSearches) {
            val q = foldForSearch(term)
            assertTrue(term, doc.chapters.any { c -> c.titleKey.contains(q) || c.intro.any { it.searchKey.contains(q) } || c.sections.any { it.matches(q) } })
        }
    }

    @Test
    fun inlineCleanupKeepsCodeAndBold() {
        assertEquals("IN: <nome>", cleanInline("""IN: \<nome\>"""))
        assertEquals("preset Unprocessed e **negrito**", cleanInline("preset *Unprocessed* e **negrito**"))
        assertEquals("`*cru*` e 2 * 3 * 4", cleanInline("`*cru*` e 2 * 3 * 4"))
        assertEquals("veja o guia", cleanInline("veja o [guia](https://exemplo.com)"))
        assertEquals(listOf("`|◄`", "volta | início"), splitTableRow("""| `|◄` | volta \| início |"""))
    }
}
