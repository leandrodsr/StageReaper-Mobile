package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** v7.8e (PR 4) — aba Gravar: nome das gravações, vínculo ao renomear, regras da cabine e trava do Modo show. */
class StageV78eGravarTest {
    private val at = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 29, 11, 30, 5) }

    // ---------------- nomes ----------------

    @Test fun newRecordingTakesBandAndSong() {
        assertEquals("Thriller — YMCA (29/12 11h30)", RecNames.auto("Thriller", "YMCA", at))
        assertEquals("YMCA (29/12 11h30)", RecNames.auto("  ", " YMCA ", at))
        assertEquals("Gravação (29/12 11h30)", RecNames.auto("Thriller", null, at))
        assertEquals("Gravação (29/12 11h30)", RecNames.auto(null, "", at))
    }

    @Test fun sameMinuteGetsASuffix() {
        assertEquals("YMCA (2)", RecNames.unique("YMCA", listOf("ymca")))
        assertEquals("YMCA (3)", RecNames.unique("YMCA", listOf("YMCA", "YMCA (2)", "Outra")))
        assertEquals("YMCA", RecNames.unique("YMCA", emptyList()))
    }

    @Test fun legacyNamesAreReadableAndTheFileIsUntouched() {
        assertEquals("18/12/2026 · 22:06", RecNames.display("StageRec_20261218_220603.wav", null as String?))
        assertEquals("18/12/2026 · 22:06 · parte 2", RecNames.display("StageRec_20261218_220603_parte2.wav", ""))
        // versões antigas salvavam o nome do arquivo como título
        assertEquals("18/12/2026 · 22:06", RecNames.display("StageRec_20261218_220603.wav", "StageRec_20261218_220603"))
        assertEquals("Ensaio — Ação nº 1", RecNames.display("StageRec_20261218_220603.wav", " Ensaio — Ação nº 1 "))
        assertEquals("minha_faixa", RecNames.display("minha_faixa.wav", null as String?))
        assertNull(RecNames.legacy("StageRec_2026"))
    }

    @Test fun sharedFileNameDropsInvalidCharacters() {
        assertEquals("Thriller — YMCA (29-12 11h30)", RecNames.fileSafe("Thriller — YMCA (29/12 11h30)"))
        val bad = "a/b\\c:d*e?f\"g<h>i|j\nk"
        val safe = RecNames.fileSafe(bad)
        assertTrue(safe.none { it in "/\\:*?\"<>|\n" })
        assertEquals("a-b-c-d-e-f-g-h-i-j-k", safe)
        assertEquals("Gravação", RecNames.fileSafe(" ../ "))
        assertEquals("Ação é só", RecNames.fileSafe("Ação  é só."))
        assertTrue(RecNames.fileSafe("x".repeat(400)).length <= 100)
    }

    // ---------------- vínculo ----------------

    private val file = "StageRec_20261229_113005.wav"
    private fun workspace(): StageWorkspace = StageWorkspace(
        bands = listOf(
            BandProfile(id = "b1", name = "Thriller", songs = listOf(SetlistSong(id = "s1", title = "YMCA", linkedRecordingFileName = file), SetlistSong(id = "s2", title = "Zombie"))),
            BandProfile(id = "b2", name = "Outra", songs = listOf(SetlistSong(id = "s9", title = "Hino")))
        )
    )
    private fun StageWorkspace.link(id: String) = bands.flatMap { it.songs }.first { it.id == id }.linkedRecordingFileName

    @Test fun renamingKeepsTheLinkMadeInTheSetlist() {
        val w = workspace()
        val songId = RecLinks.songIdOf(file, null, w.bands[0].songs)
        assertEquals("s1", songId)                                                    // o vínculo só existia na música
        val out = RecLinks.save(w, "b1", RecordingMetadata(file, "Take: bom/ruim?", songId))
        assertEquals(file, out.link("s1"))
        assertEquals("Take: bom/ruim?", out.recordingsMeta.single().customTitle)
        assertEquals("YMCA", out.recordingsMeta.single().linkedSongTitle)
        assertEquals(file, out.recordingsMeta.single().fileName)                      // + Usar como VS continua no mesmo arquivo
        assertEquals("Take: bom/ruim?", StageWorkspace.fromJsonString(out.toJsonString()).recordingsMeta.single().customTitle)
    }

    @Test fun nameLikeASongNeverLinksByItself() {
        val out = RecLinks.save(workspace(), "b1", RecordingMetadata(file, "Zombie", null))
        assertNull(out.link("s2"))
        assertNull(out.link("s1"))                                                    // "Sem vínculo" escolhido na tela
        assertNull(out.recordingsMeta.single().linkedSongId)
        val moved = RecLinks.save(workspace(), "b1", RecordingMetadata(file, "x", "s2"))
        assertEquals(file, moved.link("s2"))
        assertNull(moved.link("s1"))
    }

    @Test fun linkToAnotherBandSurvivesARename() {
        val w = workspace().copy(recordingsMeta = listOf(RecordingMetadata(file, "a", "s9", "Hino")))
        val out = RecLinks.save(w, "b1", RecordingMetadata(file, "b", "s9", "Hino"))
        assertEquals("s9", out.recordingsMeta.single().linkedSongId)
        assertEquals("Hino", out.recordingsMeta.single().linkedSongTitle)
        assertEquals(file, out.link("s1"))
    }

    @Test fun newRecordingIsNamedWithoutLinkingAnything() {
        val w = workspace()
        val a = RecLinks.withNew(w, listOf("n.wav", "n_parte2.wav"), "Thriller — Zombie (29/12 11h30)")
        assertEquals(listOf("Thriller — Zombie (29/12 11h30)", "Thriller — Zombie (29/12 11h30) · parte 2"), a.recordingsMeta.map { it.customTitle })
        assertTrue(a.recordingsMeta.all { it.linkedSongId == null })
        assertEquals(w.bands, a.bands)
        val b = RecLinks.withNew(a, listOf("m.wav"), "Thriller — Zombie (29/12 11h30)")
        assertEquals("Thriller — Zombie (29/12 11h30) (2)", b.recordingsMeta.last().customTitle)
        assertEquals(b, RecLinks.withNew(b, listOf("m.wav"), "de novo"))
        val c = RecLinks.without(b.copy(bands = w.bands), file)
        assertNull(c.link("s1"))
        assertEquals(3, c.recordingsMeta.size)
        assertEquals(2, RecLinks.without(b, "m.wav").recordingsMeta.size)
    }

    // ---------------- cabine ----------------

    @Test fun headerAndWarnings() {
        assertEquals("Pronto · 48,2 GB livres · YMCA", RecBooth.header(false, 48_200_000_000L, "YMCA"))
        assertEquals("Gravando · 850 MB livres", RecBooth.header(true, 850_000_000L, " "))
        assertTrue(RecBooth.lowSpace(850_000_000L))
        assertNull(RecBooth.sourceWarning(input = true, vs = true, click = false, vsLoaded = true))
        assertNull(RecBooth.sourceWarning(input = true, vs = false, click = false, vsLoaded = false))
        assertTrue(RecBooth.sourceWarning(input = true, vs = true, click = true, vsLoaded = false)!!.contains("nenhum VS carregado"))
        assertTrue(RecBooth.sourceWarning(input = false, vs = false, click = false, vsLoaded = true)!!.contains("pelo menos uma"))
    }

    @Test fun stageAudioCountsVsOrLinkedRecording() {
        val song = SetlistSong(id = "s1", title = "YMCA", linkedRecordingFileName = file)
        assertEquals(StageVsIdentity.Stage("YMCA", true), StageVsIdentity.stageOf(song, null, listOf(file)))
        assertFalse(StageVsIdentity.stageOf(song, null, emptyList()).audioLoaded)       // o arquivo sumiu
        assertFalse(StageVsIdentity.stageOf(song.copy(linkedRecordingFileName = null), null, listOf(file)).audioLoaded)
        assertEquals(StageVsIdentity.Stage(null, false), StageVsIdentity.stageOf(null, null, listOf(file)))
    }

    @Test fun reverbAndRoomOnlyWithMixedAudio() {
        assertFalse(RecBooth.showsReverb(StageRecPrefs.MODE_PURE))
        assertTrue(RecBooth.showsReverb(StageRecPrefs.MODE_MIXED))
    }

    @Test fun listDetailsDoNotRepeatTheDate() {
        val mb = 36.5 * 1024 * 1024
        assertEquals("11:30 · 03:21 · 36,5 MB", RecBooth.details("YMCA (29/12 11h30)", file, 201_000, mb.toLong()))
        assertEquals("29/12/2026 · 11:30 · 03:21 · 36,5 MB", RecBooth.details("Take bom", file, 201_000, mb.toLong()))
        assertEquals("11:30 · VS · ST · Mix · 03:21 · 36,5 MB", RecBooth.details("YMCA (29/12 11h30)", file, 201_000, mb.toLong(), "VS · ST · Mix"))
        assertEquals("--:-- · 36,5 MB", RecBooth.details("solta", "solta.wav", 0, mb.toLong()))
    }

    @Test fun sourcesAndRecFitTheFirstScreenEverywhere() {
        for ((name, w) in StageLayout.referenceWindows) {
            val slots = StageLayout.essentials("gravar", w)
            val area = StageLayout.content(w)
            for (id in listOf("fontes", "rec")) assertTrue("$name: $id fora da tela", slots.first { it.id == id }.rect.inside(area))
            assertTrue("$name: FONTES depois do REC", slots.first { it.id == "fontes" }.rect.y < slots.first { it.id == "rec" }.rect.y)
        }
    }

    @Test fun showModeRefusesDeletion() {
        try {
            ShowMode.set(true)
            assertTrue(ShowMode.blocks("excluir uma gravação"))
            assertTrue(ShowMode.message("excluir uma gravação").contains("excluir uma gravação"))
        } finally {
            ShowMode.set(false)
        }
        assertFalse(ShowMode.blocks("excluir uma gravação"))
    }
}
