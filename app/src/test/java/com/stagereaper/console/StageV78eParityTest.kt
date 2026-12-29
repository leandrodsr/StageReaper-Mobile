package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8e — Click para junto com qualquer VS; ► Palco e identidade só pelo vínculo manual; textos que cabem na tela. */
class StageV78eParityTest {
    /** O laço de verdade, com um motor de mentira que obedece ao "parar o Click". */
    private class Rig(link: Boolean, songId: String? = null) {
        var engine = TransportFrame(outputActive = true, vsDurSec = 200f)
        var info = StageTransportInfo(songId = songId, bandName = "Thriller", hasStageAudio = true, syncLink = link)
        var stops = 0
        val screen = mutableListOf<TransportFrame>()
        val published = mutableListOf<StageTransportSnapshot>()
        private val loop = StageTransportLoop({ engine }, { _, _ -> }, { published += it }, {}, { 0L },
            stopClick = { stops++; engine = engine.copy(clickPlaying = false) }).also { it.info = { info }; it.onFrame = { f -> screen += f } }

        fun set(vs: Boolean, click: Boolean, count: Int = 0) { engine = engine.copy(vsPlaying = vs, clickPlaying = click, countInRemaining = count); loop.step() }
        fun link(on: Boolean) { info = info.copy(syncLink = on); loop.step() }
        val click get() = engine.clickPlaying
    }

    // ---------------- P0: Click × VS ----------------

    @Test fun looseVsStopsTheClickWithoutAnySong() {
        val r = Rig(link = true, songId = null)
        r.set(vs = true, click = true)
        r.set(vs = false, click = true) // pausa, fim, troca de VS ou erro: o motor só avisa que o VS parou
        assertEquals(1, r.stops)
        assertFalse(r.click)
        assertFalse("a tela recebe os dois parados no mesmo passo", r.screen.last().clickPlaying)
        assertFalse(r.published.last().isPlaying)
    }

    @Test fun startedTogetherStopsTogetherEvenWithTheLinkOff() {
        val r = Rig(link = false)
        r.set(vs = false, click = true, count = 4) // contagem
        r.set(vs = true, click = true)
        r.set(vs = false, click = true)
        assertEquals(1, r.stops)
    }

    @Test fun turningTheLinkOffByHandKeepsTheClick() {
        val r = Rig(link = true)
        r.set(vs = true, click = true)
        r.link(false)
        r.set(vs = false, click = true)
        assertEquals(0, r.stops)
        assertTrue(r.click)
        // religou antes de o VS parar: volta a valer
        r.set(vs = true, click = true)
        r.link(true)
        r.set(vs = false, click = true)
        assertEquals(1, r.stops)
    }

    @Test fun clickAloneIsNeverTouched() {
        val r = Rig(link = true)
        r.set(vs = false, click = true)
        r.set(vs = false, click = true)
        assertEquals(0, r.stops)
        // já tocava sozinho, com o link desligado, e o VS entrou e saiu por cima
        val solo = Rig(link = false)
        solo.set(vs = false, click = true)
        solo.set(vs = true, click = true)
        solo.set(vs = false, click = true)
        assertEquals(0, solo.stops)
        // e o Click ligado depois de o VS parar não é desligado
        val later = Rig(link = true)
        later.set(vs = true, click = false)
        later.set(vs = false, click = false)
        later.set(vs = false, click = true)
        assertEquals(0, later.stops)
    }

    @Test fun aNewCountInIsNotCutAndABandChangeIsNotAManualUnlink() {
        val r = Rig(link = true)
        r.set(vs = true, click = true)
        r.set(vs = false, click = true, count = 4)
        assertEquals(0, r.stops)
        val b = Rig(link = true)
        b.set(vs = true, click = true)
        b.info = b.info.copy(bandName = "Outra", syncLink = false)
        b.set(vs = true, click = true)
        b.set(vs = false, click = true)
        assertEquals(1, b.stops)
    }

    // ---------------- vínculo manual, identidade e ajustes por id ----------------

    private val vs = VsTrackItem(id = "v1", title = "Thriller mix", filePath = "/vs/v1.pcm", durationSec = 240f)
    private val linked = SetlistSong(id = "a", title = "YMCA", artist = "Village People", vsTrackId = "v1", spotifyUrl = "https://open.spotify.com/track/1")
    private val twin = SetlistSong(id = "b", title = "YMCA")
    private val band = BandProfile(id = "t", name = "Thriller", songs = listOf(linked, twin), vsLibrary = listOf(vs))

    @Test fun palcoButtonOnlyWithAManualLink() {
        assertEquals(SetlistPlan.StageLink.PALCO, SetlistPlan.stageLink(linked, band, hasRecording = false))
        assertEquals("título igual não vincula", SetlistPlan.StageLink.CLICK_ONLY, SetlistPlan.stageLink(twin, band, false))
        assertEquals("VS apagado da biblioteca", SetlistPlan.StageLink.CLICK_ONLY,
            SetlistPlan.stageLink(linked.copy(vsTrackId = "sumiu"), band, false))
        assertEquals(SetlistPlan.StageLink.RECORDING, SetlistPlan.stageLink(twin, band, true))
    }

    @Test fun settingsFollowTheIdAfterReorderAndEqualTitles() {
        val ws = StageWorkspace(bands = listOf(band), activeBandId = "t", activeSongId = "a")
        val moved = ws.copy(bands = listOf(band.copy(songs = SetlistPlan.move(band.songs, "b", -1))))
        val after = SongSettings.update(moved, "t", "b") { it.copy(bpm = 126f, countIn = true, colorTag = "azul", vsTrackId = "v1", id = "x") }
        val (first, second) = after.bands.single().songs
        assertEquals("b", first.id)
        assertEquals(126f, first.bpm)
        assertEquals("azul", first.colorTag)
        assertNull("ajuste nunca cria vínculo", first.vsTrackId)
        assertEquals(linked, second)
        // sobrevive a salvar e abrir, com os mesmos ids
        val back = BandProfile.fromJson(after.bands.single().toJson())
        assertEquals(listOf("b", "a"), back.songs.map { it.id })
        assertEquals(126f, back.songs[0].bpm)
    }

    @Test fun identityCardLines() {
        assertEquals("Thriller · 1/2", StageVsIdentity.setlistLine(linked, band))
        assertEquals("Thriller mix", StageVsIdentity.vsLine(linked, band))
        assertEquals("YMCA — Village People (somente leitura)", StageVsIdentity.spotifyLine(linked))
        assertEquals("Thriller · 2/2", StageVsIdentity.setlistLine(twin, band))
        assertEquals("Sem VS (só Click)", StageVsIdentity.vsLine(twin, band))
        assertEquals("Não vinculada", StageVsIdentity.spotifyLine(twin))
    }

    @Test fun aLooseVsIsNeverShownAsTheSongs() {
        val other = vs.copy(id = "v2", title = "Outro")
        val b = band.copy(vsLibrary = listOf(vs, other))
        assertNull(StageVsIdentity.mismatchText(linked, StageVsIdentity.loaded(null, linked, b)))
        assertEquals("VS avulso: Outro · não é o VS de YMCA", StageVsIdentity.mismatchText(linked, StageVsIdentity.loaded("a" to "v2", linked, b)))
        assertNull("a escolha avulsa era de outra música", StageVsIdentity.mismatchText(linked, StageVsIdentity.loaded("b" to "v2", linked, b)))
        assertEquals("VS avulso: Outro", StageVsIdentity.mismatchText(null, StageVsIdentity.loaded(null to "v2", null, b)))
        assertNull(StageVsIdentity.mismatchText(twin, StageVsIdentity.loaded(null, twin, b)))
    }

    // ---------------- textos e medidas ----------------

    @Test fun setlistHeaderFitsNextToTheButtons() {
        fun text(songs: Int, ready: Int, min: Int) = SetlistPlan.summary(SetlistPlan.Totals(songs, ready, min * 60.0))
        assertEquals("7/40 prontas · 28 min (7 VS)", text(40, 7, 28))
        assertEquals("39/40 prontas · 2h45 (39 VS)", text(40, 39, 165))
        assertEquals("40/40 prontas · 3h", text(40, 40, 180))
        assertEquals("0/40 prontas", text(40, 0, 0))
        // em pé (360 dp) sobram ~170 dp ao lado de ↻, Online e +; a letra de 11 sp tem ~5,8 dp em média
        for (n in listOf(text(40, 7, 28), text(40, 39, 165), text(99, 12, 72))) assertTrue(n, n.length * 5.8 <= 170)
    }

    @Test fun faderLineStaysBelowTheHeader() {
        assertEquals(0f, FaderBlocks.lineTop(60f, 3f, FaderBlocks.MAX), 1e-3f)
        assertEquals(57f, FaderBlocks.lineTop(60f, 3f, 0f), 1e-3f)
        assertTrue(FaderBlocks.lineTop(60f, 3f, 1f) in 1f..56f)
        assertEquals(0f, FaderBlocks.lineTop(0f, 3f, 1f), 0f)
    }

    @Test fun presetTilesUseShortNamesAndKeepTheSavedOnes() {
        assertEquals(listOf("USB Direto", "Show In-Ear", "Mic S25", "Bateria"), MixerPresetNames.ALL.map { MixerPresetNames.tileLabel(it, "S25") })
        assertEquals("Mic do celular", MixerPresetNames.tileLabel(MixerPresetNames.PHONE_MIC, "SM-S931B"))
        for (n in MixerPresetNames.ALL) assertEquals("o nome salvo não muda", n, MixerPresetNames.migrate(n))
    }

    @Test fun songColorsFillEveryRow() {
        val rows = StageTrackColors.rows()
        assertEquals(listOf(4, 4), rows.map { it.size })
        assertNull(rows[0][0])
        assertEquals(StageTrackColors.SONG, rows.flatten().filterNotNull())
    }
}
