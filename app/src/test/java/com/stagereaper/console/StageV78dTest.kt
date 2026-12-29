package com.stagereaper.console

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8d-1 — números do Setlist, Undo, nota, "Ao terminar", seções e a barrinha fixa do Spotify. */
class StageV78dTest {

    @After fun reset() {
        SetlistUndo.clear()
        SetlistBatch.another = false
        SetlistReference.picked.value = null
    }

    private fun vs(id: String, sec: Float) = VsTrackItem(id = id, title = id, filePath = "/vs/$id.pcm", durationSec = sec)
    private fun song(id: String, vs: String? = null) = SetlistSong(id = id, title = id, vsTrackId = vs)
    private fun band(songs: List<SetlistSong>, lib: List<VsTrackItem> = emptyList()) = BandProfile(id = "b", name = "B", songs = songs, vsLibrary = lib)
    private fun ws(b: BandProfile, active: String?) = StageWorkspace(bands = listOf(b), activeBandId = "b", activeSongId = active)

    // ---------------- duração e "X de Y prontas" ----------------

    @Test fun totalsReadOnlyTheManualLink() {
        val lib = listOf(vs("v1", 200f), vs("v2", 190f), vs("solto", 999f), vs("v3", Float.NaN))
        val b = band(listOf(song("a", "v1"), song("c", "v2"), song("solto"), song("d", "sumiu"), song("e", "v3")), lib)
        val t = SetlistPlan.totals(b)
        assertEquals(5, t.songs)
        assertEquals("nome igual ao do VS não conta como vínculo", 3, t.ready)
        assertEquals(390.0, t.seconds, 1e-6)
        assertEquals("3 de 5 prontas • 7 min com VS", SetlistPlan.summary(t))
        assertNull(b.songs[2].vsTrackId)
        assertEquals("0 de 2 prontas", SetlistPlan.summary(SetlistPlan.totals(band(listOf(song("a"), song("c"))))))
        assertEquals("1 de 1 prontas • 3 min", SetlistPlan.summary(SetlistPlan.totals(band(listOf(song("a", "v2")), lib))))
    }

    @Test fun durationTexts() {
        assertEquals("0 min", SetlistPlan.durationText(0.0))
        assertEquals("menos de 1 min", SetlistPlan.durationText(20.0))
        assertEquals("42 min", SetlistPlan.durationText(42 * 60.0))
        assertEquals("1 h", SetlistPlan.durationText(3600.0))
        assertEquals("1 h 12 min", SetlistPlan.durationText(72 * 60.0))
    }

    // ---------------- nota curta ----------------

    @Test fun noteIsOptionalAndSurvivesTheBackup() {
        val plain = song("a").toJson()
        assertFalse(plain.has("note"))
        assertEquals("", SetlistSong.fromJson(plain).note)
        val s = song("a").copy(note = "capo 2, entrada à capela")
        assertEquals(s, SetlistSong.fromJson(JSONObject(s.toJson().toString())))
        assertEquals("a b", SetlistPlan.cleanNote("  a \n b "))
        assertEquals(SetlistPlan.NOTE_MAX, SetlistPlan.cleanNote("x".repeat(500)).length)
        assertEquals("▶ Refrão • capo 2", SetlistPlan.cardLine("Refrão", "capo 2"))
        assertEquals("capo 2", SetlistPlan.cardLine(null, "capo 2"))
        assertNull(SetlistPlan.cardLine(null, " "))
    }

    // ---------------- Undo ----------------

    @Test fun undoRemovalKeepsLaterChanges() {
        val b = band(listOf(song("a"), song("m", "v1"), song("z")), listOf(vs("v1", 10f)))
        SetlistUndo.removed(b, b.songs[1], "m")
        val later = b.copy(songs = listOf(b.songs[0].copy(bpm = 99f), b.songs[2], song("nova")))
        val back = SetlistUndo.undo(ws(later, "a"))
        assertEquals(listOf("a", "m", "z", "nova"), back.bands[0].songs.map { it.id })
        assertEquals("a edição de depois fica", 99f, back.bands[0].songs[0].bpm)
        assertEquals("o vínculo manual volta", "v1", back.bands[0].songs[1].vsTrackId)
        assertEquals("era a música aberta", "m", back.activeSongId)
        assertNull(SetlistUndo.last)
        assertEquals("sem passo guardado não mexe", back, SetlistUndo.undo(back))
    }

    @Test fun undoRemovalDropsTheLinkOfADeletedVs() {
        val b = band(listOf(song("a"), song("m", "v1")), listOf(vs("v1", 10f)))
        SetlistUndo.removed(b, b.songs[1], "a")
        val back = SetlistUndo.undo(ws(band(listOf(song("a"))), "a"))
        assertNull(back.bands[0].songs[1].vsTrackId)
        assertEquals("a", back.activeSongId)
    }

    @Test fun moveAndUndoTheWholeSequence() {
        val b = band(listOf(song("a"), song("b"), song("c")))
        assertEquals(b.songs, SetlistPlan.move(b.songs, "a", -1))
        assertEquals(b.songs, SetlistPlan.move(b.songs, "c", 1))
        SetlistUndo.moved(b)
        val one = b.copy(songs = SetlistPlan.move(b.songs, "c", -1))
        SetlistUndo.moved(one)
        val two = one.copy(songs = SetlistPlan.move(one.songs, "c", -1))
        assertEquals(listOf("c", "a", "b"), two.songs.map { it.id })
        assertEquals(b.songs, SetlistUndo.undo(ws(two, "a")).bands[0].songs)
    }

    // ---------------- inclusão em lote ----------------

    @Test fun batchAddingKeepsTheStageSong() {
        assertEquals("tocando", SetlistBatch.activeAfterAdd("tocando", "nova"))
        assertEquals("nova", SetlistBatch.activeAfterAdd(null, "nova"))
        assertNull(SetlistBatch.nextEditor(true))
        SetlistBatch.another = true
        val blank = SetlistBatch.nextEditor(true)!!
        assertEquals("", blank.title)
        assertNull(blank.bpm)
        assertNull("vale uma vez só", SetlistBatch.nextEditor(true))
        SetlistBatch.another = true
        assertNull("editando uma existente nunca reabre", SetlistBatch.nextEditor(false))
    }

    // ---------------- Ao terminar ----------------

    @Test fun endOfSongDefaultsToStop() {
        assertEquals(EndOfSong.Mode.STOP, EndOfSong.parse(null))
        assertEquals(EndOfSong.Mode.STOP, EndOfSong.parse("lixo"))
        for (m in EndOfSong.Mode.entries) assertEquals(m, EndOfSong.parse(m.name))
        val ids = listOf("a", "b")
        assertNull(EndOfSong.onTrackEnded(EndOfSong.Mode.STOP, ids, "a", false))
        assertEquals("b", EndOfSong.onTrackEnded(EndOfSong.Mode.LOAD_NEXT, ids, "a", false))
        assertNull("última da lista", EndOfSong.onTrackEnded(EndOfSong.Mode.LOAD_NEXT, ids, "b", false))
        assertNull("gravando não troca", EndOfSong.onTrackEnded(EndOfSong.Mode.LOAD_NEXT, ids, "a", true))
        assertNull(EndOfSong.onTrackEnded(EndOfSong.Mode.LOAD_NEXT, ids, null, false))
    }

    // ---------------- seções ----------------

    /** 12 compassos 4/4 a 120 BPM (2 s cada), começando em 0 s. */
    private fun grid(): BeatgridOps.Grid {
        val n = 48
        return BeatgridOps.grid(JSONObject().put("beatFrames", JSONArray(List(n) { it * 24000L }))
            .put("beatInBars", JSONArray(List(n) { it % 4 + 1 })).put("barNumbers", JSONArray(List(n) { it / 4 + 1 })).toString())!!
    }

    private val lyrics = SetlistSong(title = "x", syncedLines = listOf(SyncedLyricLine(0f, "[Intro]"), SyncedLyricLine(4f, "uma linha"),
        SyncedLyricLine(8f, "[Refrão]"), SyncedLyricLine(16f, "[Solo]")))

    @Test fun sectionsAndBarCount() {
        val g = grid()
        val m = StageSections.marks(lyrics, g)
        assertEquals(listOf("Intro", "Refrão", "Solo"), m.map { it.name })
        assertEquals(0, StageSections.indexAt(m, 7.9))
        assertEquals(1, StageSections.indexAt(m, 8.0))
        assertEquals(4, StageSections.barsToNext(g, m, 0.0))
        assertEquals(1, StageSections.barsToNext(g, m, 7.0))
        assertEquals(4, StageSections.barsToNext(g, m, 8.0))
        assertNull(StageSections.barsToNext(g, m, 17.0))
        assertEquals("c. 4.3", StageSections.barBeat(g, 7.0))
        assertEquals("c. 4.3 • Próxima seção em 1 compasso", StageSections.progressText(g, m, 7.0, "x"))
        assertEquals("c. 1.1 • Próxima seção em 4 compassos", StageSections.progressText(g, m, 0.0, "x"))
        assertEquals("c. 9.1", StageSections.progressText(g, m, 16.0, "x"))
        assertNull(StageSections.barBeat(null, 1.0))
    }

    @Test fun noSectionsKeepsTheCockpitAsBefore() {
        assertTrue(StageSections.marks(null, grid()).isEmpty())
        assertTrue(StageSections.marks(SetlistSong(title = "x"), null).isEmpty())
        assertEquals("c. 1/12", StageSections.progressText(grid(), emptyList(), 0.0, "c. 1/12"))
        assertEquals(PalcoSpace.PORTRAIT_RING_MAX_DP, StageSections.ringMaxDp(0), 0f)
        // com pílulas a altura do Cockpit em pé é exatamente a de antes, e o anel não fica menor que o do deitado apertado
        assertEquals(PalcoSpace.PORTRAIT_RING_MAX_DP, StageSections.ringMaxDp(3) + StageSections.PILL_DP + PalcoSpace.CARD_GAP_DP, 0f)
        assertTrue(StageSections.ringMaxDp(3) >= 150f)
    }

    // ---------------- barrinha do Spotify ----------------

    @Test fun miniBarOnlyInPreviewWithTheCardGone() {
        val p = SetlistReference.TapMode.PREVIEW
        assertTrue(SpotifyMiniBar.visible(p, hasPlayer = true, cardOffScreen = true))
        assertFalse(SpotifyMiniBar.visible(p, hasPlayer = true, cardOffScreen = false))
        assertFalse(SpotifyMiniBar.visible(p, hasPlayer = false, cardOffScreen = true))
        assertFalse(SpotifyMiniBar.visible(SetlistReference.TapMode.SELECT, true, true))
        assertFalse(SpotifyMiniBar.visible(SetlistReference.TapMode.APP, true, true))
        assertFalse(SpotifyMiniBar.cardOffScreen(0))
        assertTrue(SpotifyMiniBar.cardOffScreen(1))
        assertTrue(SpotifyMiniBar.HEIGHT_DP in 44..48)
    }

    @Test fun theCardFollowsTheListAndParksJustOutside() {
        assertEquals(0, SpotifyMiniBar.cardY(0, 0, 500))
        assertEquals(-320, SpotifyMiniBar.cardY(0, 320, 500))
        assertEquals(-500, SpotifyMiniBar.cardY(3, 12, 500))
    }

    @Test fun theIconChangesOnlyTheReference() {
        val songs = listOf(song("a").copy(spotifyUrl = "https://open.spotify.com/track/1"), song("b"))
        assertEquals("a", SetlistReference.shownSong(songs, "a")?.id)
        val before = SetlistReference.scrollRequest.intValue
        SetlistReference.onIcon("b", "a")
        assertEquals("b", SetlistReference.shownSong(songs, "a")?.id)
        assertEquals(before + 1, SetlistReference.scrollRequest.intValue)
        assertTrue(SetlistReference.expanded.value)
        assertEquals("a música aberta mudou: volta a valer a aberta", "a", SetlistReference.shownSong(songs, "a".also { SetlistReference.picked.value = "b" to "z" })?.id)
        assertEquals("a", SpotifyMiniBar.title(songs[0]))
        assertEquals("Playlist do setlist", SpotifyMiniBar.title(songs[1]))
    }
}
