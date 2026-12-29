package com.stagereaper.console

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8c — ajustes por música, Modo show, Desfazer do mixer, grade de faders e "Pronto para o show". */
class StageV78cTest {

    @After fun reset() { ShowMode.set(false); MixerUndo.clear() }

    private val trusted = """{"version":5,"sampleRate":48000,"primaryBpm":82.0,"primaryTimeSigNumerator":6,"primaryTimeSigDenominator":8,
        |"rhythmicConfidenceHigh":true,"confidencePct":90}""".trimMargin()

    private fun vs(id: String, map: String = trusted, bpm: Float = 82f) = VsTrackItem(id = id, title = id, filePath = "/vs/$id.pcm",
        detectedBpm = bpm, detectedTimeSigNum = 6, detectedTimeSigDen = 8, autoBeatMapPayload = map)

    private fun band(vararg songs: SetlistSong, lib: List<VsTrackItem> = emptyList()) =
        BandProfile(id = "b", name = "Banda", songs = songs.toList(), vsLibrary = lib)

    // ---------------- persistência opcional ----------------

    @Test fun songSettingsAreOptionalInJson() {
        val plain = SetlistSong(id = "s", title = "A").toJson()
        assertFalse(plain.has("countIn"))
        assertFalse(plain.has("colorTag"))
        val old = SetlistSong.fromJson(plain)
        assertNull(old.countIn)
        assertEquals("", old.colorTag)

        for (v in listOf(true, false)) {
            val s = SetlistSong(id = "s", title = "A", countIn = v, colorTag = "roxo", vsTrackId = "v1")
            assertEquals(s, SetlistSong.fromJson(JSONObject(s.toJson().toString())))
        }
        // valor estranho de outra versão não derruba a música
        val odd = SetlistSong.fromJson(plain.put("countIn", "talvez").put("colorTag", "ultravioleta"))
        assertNull(odd.countIn)
        assertEquals("", odd.colorTag)
    }

    @Test fun oldWorkspaceBackupKeepsItsSongsAndLinks() {
        val ws = StageWorkspace(bands = listOf(band(SetlistSong(id = "s", title = "A", vsTrackId = "v1"), lib = listOf(vs("v1")))),
            activeBandId = "b", activeSongId = "s")
        val back = StageWorkspace.fromJsonString(ws.toJsonString())
        assertEquals("v1", back.bands.first { it.id == "b" }.songs.single().vsTrackId)
        assertNull(back.bands.first { it.id == "b" }.songs.single().countIn)
    }

    @Test fun updateNeverTouchesTheManualLinkNorOtherSongs() {
        val a = SetlistSong(id = "a", title = "A", vsTrackId = "v1")
        val c = SetlistSong(id = "c", title = "C")
        val ws = StageWorkspace(bands = listOf(band(a, c, lib = listOf(vs("v1")))), activeBandId = "b", activeSongId = "a")
        val next = SongSettings.update(ws, "b", "a") { it.copy(vsTrackId = null, colorTag = "azul", id = "x") }.bands.single()
        assertEquals(a.copy(colorTag = "azul"), next.songs[0])
        assertEquals(c, next.songs[1])
    }

    // ---------------- Efetivo × Original ----------------

    @Test fun trustedMapWinsAndExplainsTheIgnoredBpm() {
        val s = SetlistSong(id = "s", title = "A", bpm = 120f, vsTrackId = "v1")
        val b = band(s, lib = listOf(vs("v1")))
        val r = SongSettings.bpm(s, b)
        assertEquals("82", r.effective)
        assertEquals("82", r.original)
        assertEquals(SongSettings.FROM_MAP, r.source)
        assertTrue(r.overridden && r.note!!.contains("120"))
        assertFalse(SongSettings.canEditBpm(s, b))
    }

    @Test fun withoutMapTheSongBeatsTheBandAndRestoreGoesBack() {
        val b = BandProfile(id = "b", name = "B", defaultBpm = 100f, defaultTimeSigNum = 3, defaultTimeSigDen = 4)
        val s = SetlistSong(id = "s", title = "A", bpm = 135.5f, timeSignature = "6/8")
        assertEquals("135,50", SongSettings.bpm(s, b).effective)
        assertEquals("100", SongSettings.bpm(s, b).original)
        assertEquals("6/8", SongSettings.meter(s, b).effective)
        assertEquals("3/4", SongSettings.meter(s, b).original)
        val back = s.copy(bpm = null, timeSignature = "")
        assertFalse(SongSettings.bpm(back, b).overridden)
        assertEquals("100", SongSettings.bpm(back, b).effective)
        assertEquals("3/4", SongSettings.meter(back, b).effective)
    }

    @Test fun meterOfTheSongBeatsTheMap() {
        val s = SetlistSong(id = "s", title = "A", vsTrackId = "v1")
        val b = band(s, lib = listOf(vs("v1")))
        assertEquals("6/8", SongSettings.meter(s, b).effective)
        assertEquals(SongSettings.FROM_MAP, SongSettings.meter(s, b).source)
        assertEquals("12/8", SongSettings.meter(s.copy(timeSignature = "12/8"), b).effective)
    }

    @Test fun countInFollowsTheSongThenTheBand() {
        val s = SetlistSong(id = "s", title = "A")
        assertTrue(SongSettings.countInActive(s, true))
        assertFalse(SongSettings.countInActive(s.copy(countIn = false), true))
        assertTrue(SongSettings.countInActive(null, true))

        // botão do Palco: sem ajuste próprio muda a banda (como antes); com ajuste, só a música
        val ws = StageWorkspace(bands = listOf(band(s)), activeBandId = "b", activeSongId = "s")
        val byBand = SongSettings.toggleCountIn(ws, "b", s, false).bands.single()
        assertTrue(byBand.countInEnabled)
        assertNull(byBand.songs.single().countIn)
        val own = s.copy(countIn = true)
        val bySong = SongSettings.toggleCountIn(ws.copy(bands = listOf(band(own))), "b", own, false).bands.single()
        assertFalse(bySong.countInEnabled)
        assertEquals(false, bySong.songs.single().countIn)
    }

    // ---------------- Modo show ----------------

    @Test fun showModeBlocksOnlyWhileOnAndNeedsTwoTapsToOpen() {
        assertFalse(ShowMode.blocks("excluir"))
        ShowMode.set(true)
        assertTrue(ShowMode.blocks("excluir"))
        assertTrue(ShowMode.message("excluir um VS").contains("não dá para excluir um VS"))
        assertFalse(ShowMode.unlockConfirmed(0L, 10L))
        assertTrue(ShowMode.unlockConfirmed(1000L, 1000L + ShowMode.ARM_MS))
        assertFalse(ShowMode.unlockConfirmed(1000L, 1001L + ShowMode.ARM_MS))
    }

    // ---------------- Desfazer do mixer ----------------

    @Test fun mixerUndoBringsBackTheExactValues() {
        var now = MixerSnapshot("Show In-Ear", 4.5f, -2f, 3f, 1f, hpf = true, gate = false, comp = true, limiter = false)
        val before = now
        val set = MixerSetters(
            preset = { now = MixerSnapshot(it, 0f, 0f, 0f, 0f, false, false, false, true) },
            gain = { now = now.copy(gain = it) },
            eq = { l, m, h -> now = now.copy(low = l, mid = m, high = h) },
            dynamics = { a, b, c, d -> now = now.copy(hpf = a, gate = b, comp = c, limiter = d) }
        )
        MixerUndo.run("Preset", before) { set.preset(MixerPresetNames.DIRECT) }
        assertEquals(MixerPresetNames.DIRECT, now.preset)
        MixerUndo.undo(set)
        assertEquals(before, now)
        assertNull(MixerUndo.last)

        MixerUndo.run("Zerar EQ", now) { set.gain(0f); set.eq(0f, 0f, 0f) }
        MixerUndo.undo(set)
        assertEquals(before, now)
        MixerUndo.undo(set) // sem nada guardado não mexe
        assertEquals(before, now)

        ShowMode.set(true)
        MixerUndo.run("Preset", now) { set.preset(MixerPresetNames.DIRECT) }
        assertEquals("Modo show não troca o preset", before, now)
        assertNull(MixerUndo.last)
    }

    // ---------------- grade de faders ----------------

    @Test fun faderBlocksKeepTheRangeAndSteps() {
        assertEquals(1.3f, FaderBlocks.afterDrag(1f, -500f, 200f), 0f)
        assertEquals(0f, FaderBlocks.afterDrag(0.2f, 900f, 200f), 0f)
        assertEquals(0.65f, FaderBlocks.afterDrag(0f, -100f, 200f), 1e-4f)
        assertEquals(0.9f, FaderBlocks.step(0.85f, true), 1e-4f)
        assertEquals(0.85f, FaderBlocks.step(0.87f, false).let { FaderBlocks.step(it, true) }, 0.051f)
        assertEquals(0f, FaderBlocks.step(0f, false), 0f)
        assertEquals(1.3f, FaderBlocks.step(1.3f, true), 0f)
        assertEquals(0f, FaderBlocks.clamp(Float.NaN), 0f)
        assertEquals("85%", FaderBlocks.percent(0.85f))
    }

    // ---------------- Pronto para o show ----------------

    private fun facts(missing: List<String> = emptyList(), weak: List<String> = emptyList(), free: Long = 9_000_000_000L, pct: Int? = 80,
                      charging: Boolean = false, bt: Boolean = false, notif: Boolean = true, none: Int = 0) =
        ShowReady.Facts(10, none, missing, weak, free, pct, charging, bt, notif)

    @Test fun readyChecklistRules() {
        fun seal(f: ShowReady.Facts) = ShowReady.summary(ShowReady.evaluate(f), f)
        assertEquals("Tudo pronto", seal(facts()))
        assertEquals("6 com VS · 4 só Click", seal(facts(none = 4)))
        assertTrue("sem VS não é problema: continua verde", ShowReady.allOk(ShowReady.evaluate(facts(none = 4))))
        assertEquals("Tudo pronto", seal(facts(pct = 10, charging = true)))
        fun level(f: ShowReady.Facts, title: String) = ShowReady.evaluate(f).first { it.title == title }.level
        assertEquals(ShowReady.Level.BAD, level(facts(missing = listOf("A")), "Arquivos"))
        assertEquals(ShowReady.Level.WARN, level(facts(weak = listOf("A")), "Mapa de batidas"))
        assertEquals(ShowReady.Level.WARN, level(facts(free = 1_000_000_000L), "Espaço"))
        assertEquals(ShowReady.Level.BAD, level(facts(free = 100_000_000L), "Espaço"))
        assertEquals(ShowReady.Level.WARN, level(facts(pct = 49), "Bateria"))
        assertEquals(ShowReady.Level.BAD, level(facts(pct = 19), "Bateria"))
        assertEquals(ShowReady.Level.WARN, level(facts(pct = null), "Bateria"))
        assertEquals(ShowReady.Level.BAD, level(facts(bt = true), "Saída de áudio"))
        assertEquals(ShowReady.Level.WARN, level(facts(notif = false), "Notificações"))
        assertEquals("2 pontos para resolver", seal(facts(bt = true, pct = 5, notif = false, none = 4)))
        assertFalse(ShowReady.allOk(ShowReady.evaluate(facts(bt = true))))
        assertEquals("a, b, c, d +2", ShowReady.names(listOf("a", "b", "c", "d", "e", "f")))
    }

    @Test fun repertoireReadsTheManualLinkOnly() {
        val weak = trusted.replace("\"rhythmicConfidenceHigh\":true", "\"rhythmicConfidenceHigh\":false")
        val b = band(
            SetlistSong(id = "1", title = "Ok", vsTrackId = "v1"),
            SetlistSong(id = "2", title = "Sumiu", vsTrackId = "v2"),
            SetlistSong(id = "3", title = "Fraco", vsTrackId = "v3"),
            SetlistSong(id = "4", title = "v1"), // mesmo nome do VS, sem vínculo: continua sem VS
            SetlistSong(id = "5", title = "Órfã", vsTrackId = "nao-existe"),
            SetlistSong(id = "6", title = "Gravação", linkedRecordingFileName = "x.wav"),
            lib = listOf(vs("v1"), vs("v2"), vs("v3", weak))
        )
        val (none, missing, weakMaps) = ShowReady.repertoire(b, { it != "/vs/v2.pcm" }, { it == "x.wav" })
        assertEquals(1, none)
        assertEquals(listOf("Sumiu", "Órfã"), missing)
        assertEquals(listOf("Fraco"), weakMaps)
        assertNull(b.songs[3].vsTrackId)
    }

    // ---------------- orçamento de altura das telas que faltavam ----------------

    @Test fun newScreensFitTheS25UprightAndSideways() {
        val s25 = listOf(StageWindow.of(360, 780), StageWindow.of(780, 360))
        for (screen in listOf("setlist", "afinador", "video", "mixer_blocos")) for (w in s25)
            assertEquals("$screen ${w.widthDp}×${w.heightDp}", emptyList<String>(), StageLayout.problems(screen, w))
    }
}
