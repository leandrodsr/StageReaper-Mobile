package com.stagereaper.console

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** v7.8b-2 — "Fade ao pausar" configurável: precedência, persistência por id e backups antigos. */
class StageV78b2PauseFadeTest {
    private fun ws(vararg songs: SetlistSong, active: String? = songs.firstOrNull()?.id, modes: PauseFadeModes = PauseFadeModes()) =
        StageWorkspace(bands = listOf(BandProfile(id = "b", name = "Banda", songs = songs.toList(),
            vsLibrary = listOf(VsTrackItem(id = "v1", title = "Um", filePath = "/x/1.pcm"), VsTrackItem(id = "v2", title = "Dois", filePath = "/x/2.pcm")))),
            activeBandId = "b", activeSongId = active, pauseFade = modes)

    private fun reload(w: StageWorkspace) = StageWorkspace.fromJsonString(w.toJsonString())

    // ---------------- precedência ----------------

    @Test fun songThenModeThenDefault() {
        val m = PauseFadeModes(palcoMs = 1000, studioMs = 2000)
        assertEquals(0, PauseFade.effectiveMs(0, false, m))
        assertEquals("a música vale nos dois modos", 0, PauseFade.effectiveMs(0, true, m))
        assertEquals(1000, PauseFade.effectiveMs(null, false, m))
        assertEquals(2000, PauseFade.effectiveMs(null, true, m))
        assertEquals(500, PauseFade.effectiveMs(null, false, PauseFadeModes()))
        assertEquals(500, PauseFade.effectiveMs(null, true, PauseFadeModes()))
        assertEquals("valor estranho não vai ao motor", 500, PauseFade.effectiveMs(77, true, PauseFadeModes(1000, -9)))
    }

    @Test fun theOpenSongDecidesAndALooseVsUsesTheMode() {
        val a = SetlistSong(id = "a", title = "A", vsTrackId = "v1", pauseFadeMs = 2000)
        val b = SetlistSong(id = "b", title = "B")
        val m = PauseFadeModes(palcoMs = 1000, studioMs = 0)
        assertEquals(2000, PauseFade.effectiveMs(ws(a, b, modes = m), null, false))
        assertEquals(2000, PauseFade.effectiveMs(ws(a, b, modes = m), null, true))
        assertEquals(1000, PauseFade.effectiveMs(ws(a, b, active = "b", modes = m), null, false))
        assertEquals(0, PauseFade.effectiveMs(ws(a, b, active = "b", modes = m), null, true))
        assertEquals("VS avulso sobre a música aberta", 1000, PauseFade.effectiveMs(ws(a, b, modes = m), "a" to "v2", false))
        assertEquals("sem música nem banda", 500, PauseFade.effectiveMs(StageWorkspace(), null, false))
    }

    @Test fun eachModeKeepsItsOwnValue() {
        val m = PauseFade.withMode(PauseFade.withMode(PauseFadeModes(), studio = false, ms = 0), studio = true, ms = 2000)
        assertEquals(PauseFadeModes(0, 2000), m)
    }

    // ---------------- persistência ----------------

    @Test fun overrideFollowsTheIdNotTheTitleOrThePosition() {
        val one = SetlistSong(id = "id-1", title = "Igual")
        val two = SetlistSong(id = "id-2", title = "Igual")
        var w = SongSettings.update(ws(one, two), "b", "id-2") { it.copy(pauseFadeMs = 0) }
        w = w.copy(bands = w.bands.map { it.copy(songs = it.songs.reversed()) })
        w = SongSettings.update(w, "b", "id-2") { it.copy(title = "Outro nome") }
        val songs = reload(w).bands.single { it.id == "b" }.songs
        assertEquals(listOf("id-2", "id-1"), songs.map { it.id })
        assertEquals(listOf(0, null), songs.map { it.pauseFadeMs })
        assertEquals("Padrão tira o ajuste", null, SongSettings.update(w, "b", "id-2") { it.copy(pauseFadeMs = null) }
            .bands.single { it.id == "b" }.songs.first().pauseFadeMs)
    }

    @Test fun everyOptionSurvivesTheBackup() {
        for (ms in PauseFade.OPTIONS) {
            val back = reload(ws(SetlistSong(id = "a", title = "A", pauseFadeMs = ms), modes = PauseFadeModes(ms, 2000 - ms)))
            assertEquals(ms, back.bands.single { it.id == "b" }.songs.single().pauseFadeMs)
            assertEquals(ms, back.pauseFade.palcoMs)
        }
        assertEquals(PauseFadeModes(0, 2000), reload(ws(modes = PauseFadeModes(0, 2000))).pauseFade)
    }

    @Test fun oldBackupFallsBackToTheDefaults() {
        val old = JSONObject(ws(SetlistSong(id = "a", title = "A", vsTrackId = "v1", pauseFadeMs = 1000), modes = PauseFadeModes(0, 0)).toJsonString())
        old.remove("pauseFade")
        old.getJSONArray("bands").getJSONObject(0).getJSONArray("songs").getJSONObject(0).remove("pauseFadeMs")
        val back = StageWorkspace.fromJsonString(old.toString())
        assertEquals(PauseFadeModes(500, 500), back.pauseFade)
        val song = back.bands.single { it.id == "b" }.songs.single()
        assertNull(song.pauseFadeMs)
        assertEquals("o vínculo manual não muda", "v1", song.vsTrackId)
        assertEquals(500, PauseFade.effectiveMs(back, null, false))
        assertFalse("Padrão não grava nada na música", song.toJson().has("pauseFadeMs"))
    }

    @Test fun strangeValuesDoNotBreakTheLoad() {
        val s = SetlistSong(id = "a", title = "A").toJson()
        for (bad in listOf<Any>("1 s", 77, -1, true)) assertNull(SetlistSong.fromJson(s.put("pauseFadeMs", bad)).pauseFadeMs)
        assertEquals(PauseFadeModes(500, 1000), PauseFadeModes.fromJson(JSONObject().put("palcoMs", "x").put("estudioMs", 1000)))
    }

    @Test fun labels() {
        assertEquals(listOf("0 s", "0,5 s", "1 s", "2 s"), PauseFade.OPTIONS.map(PauseFade::label))
    }
}
