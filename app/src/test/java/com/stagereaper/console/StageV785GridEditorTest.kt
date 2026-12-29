package com.stagereaper.console

import alphaTab.model.Score
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** v7.8.5-2: âncoras e seções do Grid tool (arquivo auxiliar e Backup .ZIP) e copiar/colar compasso. */
class StageV785GridEditorTest {
    @get:Rule val tmp = TemporaryFolder()

    /** 12 compassos de 4/4 a 120 BPM: cada compasso dura 2 s, o 1º começa em 0. */
    private fun grid(offset: Double = 0.0, turn: Int = 0): BeatgridOps.Grid {
        val n = 48
        return BeatgridOps.Grid(DoubleArray(n) { offset + it * 0.5 }, IntArray(n) { Math.floorMod(it - turn, 4) + 1 },
            IntArray(n) { Math.floorDiv(it - turn, 4) + 1 }, BooleanArray(n))
    }

    // ---- âncoras ----

    @Test fun anchorSnapsToTheBarAndNeverRepeats() {
        val g = grid()
        val one = StageAnchors.add(emptyList(), g, 6.7)          // entre c. 4 (6 s) e c. 5 (8 s)
        assertEquals(listOf(288_000L), one.map { it.frame })
        assertEquals("c. 4", StageAnchors.label(g, one[0]))
        assertEquals(one, StageAnchors.add(one, g, 5.9))         // mesmo compasso
        assertEquals(listOf(2.0, 6.0), StageAnchors.add(one, g, 2.1).map { it.sec })
        assertEquals(emptyList<GridAnchor>(), StageAnchors.remove(one, 0))
    }

    @Test fun namesAreCleanedAndNumbered() {
        var l = StageAnchors.add(StageAnchors.add(emptyList(), grid(), 0.0), grid(), 8.0)
        l = StageAnchors.rename(l, 0, "  Refrão\n ")
        assertEquals("Refrão", l[0].name)
        assertEquals("Refrão 2", StageAnchors.numbered(l, "Refrão", 1))
        assertEquals("Refrão", StageAnchors.numbered(l, "Refrão", 0))
        assertEquals(StageAnchors.MAX_NAME, StageAnchors.cleanName("x".repeat(90)).length)
        assertEquals("Refrão · c. 1", StageAnchors.label(grid(), l[0]))
    }

    @Test fun nudgeWalksBarsWithoutCrossingNeighbours() {
        val g = grid()
        val l = StageAnchors.add(StageAnchors.add(emptyList(), g, 2.0), g, 6.0)
        assertEquals(listOf(4.0, 6.0), StageAnchors.nudge(l, g, 0, 1).map { it.sec })
        assertEquals(l, StageAnchors.nudge(l, g, 0, 2))           // cairia em cima da outra
        assertEquals(StageAnchors.nudge(l, g, 0, -1), StageAnchors.nudge(StageAnchors.nudge(l, g, 0, -1), g, 0, -1)) // borda
    }

    @Test fun anchorFollowsTheAudioWhenTheGridChanges() {
        val l = StageAnchors.rename(StageAnchors.add(emptyList(), grid(), 8.0), 0, "Solo")
        val turned = grid(turn = 1)                                // Tempo 1 passou para 0,5 s; 2,5 s; …
        assertEquals("Solo · c. 5", StageAnchors.label(turned, l[0]))
        assertEquals(8.5, StageAnchors.marks(l, turned).last().sec, 1e-9)
        assertEquals(8.0, l[0].sec, 1e-9)
    }

    @Test fun ownSectionsWinOverLyricsAndMapInCockpitAndLoops() {
        val g = grid()
        val song = SetlistSong(title = "A", syncedLines = listOf(SyncedLyricLine(0f, "[Verso]"), SyncedLyricLine(4f, "[Refrão]")))
        assertEquals(listOf("Verso", "Refrão"), StageSections.marks(song, g).map { it.name })
        val own = StageAnchors.rename(StageAnchors.add(emptyList(), g, 8.0), 0, "Ponte")
        assertEquals(listOf("Início", "Ponte"), StageSections.marks(song, g, own).map { it.name })
        assertEquals(listOf("Início" to 0.0, "Ponte" to 8.0), StageSections.jumps(g, own))
        assertEquals(QuantLoop.sections(g), StageSections.jumps(g, emptyList()))
    }

    // ---- arquivo auxiliar e Backup .ZIP ----

    private val sample = listOf(GridAnchor(0, "Intro"), GridAnchor(96_000, "Refrão É"), GridAnchor(192_000))

    @Test fun auxFileRoundTripAndGarbage() {
        val f = StageAnchorStore.file(tmp.root, "vs-1")
        assertEquals("vs-1.secoes.json", f.name)
        assertEquals(emptyList<GridAnchor>(), StageAnchorStore.read(f))
        assertTrue(StageAnchorStore.write(f, sample))
        assertEquals(sample, StageAnchorStore.read(f))
        assertEquals(listOf(f.name), tmp.root.list()!!.toList())   // sem .tmp esquecido
        f.writeText("{\"anchors\":[{\"frame\":-5},{\"frame\":10,\"name\":\"ok\"},7,{\"name\":\"sem frame\"}")
        assertEquals(emptyList<GridAnchor>(), StageAnchorStore.read(f)) // cortado no meio
        assertEquals(listOf(GridAnchor(10, "ok")), StageAnchors.decode("{\"anchors\":[{\"frame\":-5},{\"frame\":10,\"name\":\"ok\"},7,{\"name\":\"x\"}]}"))
        assertTrue(StageAnchorStore.write(f, emptyList()))
        assertFalse(f.exists())
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): File {
        val f = tmp.newFile()
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return f
    }

    /** Mesmo caminho de `importCompleteWorkspaceZip` para `vs_cache/`. */
    private fun restore(zip: File, vsDir: File): Int =
        BackupRestore.commit(BackupRestore.stage(zip, File(tmp.root, "st${zip.name}")) { Long.MAX_VALUE }) { name, file ->
            name.startsWith("vs_cache/") && BackupRestore.place(file, File(vsDir, File(name).name))
        }

    @Test fun backupZipCarriesTheSections() {
        val src = tmp.newFolder("src")
        StageAnchorStore.write(StageAnchorStore.file(src, "vs-1"), sample)
        val pcm = ByteArray(64) { it.toByte() }
        val z = zip("workspace.json" to "{}".toByteArray(), "vs_cache/vs-1.pcm" to pcm,
            "vs_cache/vs-1.secoes.json" to StageAnchorStore.file(src, "vs-1").readBytes())
        val dst = tmp.newFolder("dst")
        assertEquals(2, restore(z, dst))
        assertEquals(sample, StageAnchorStore.read(StageAnchorStore.file(dst, "vs-1")))
        assertTrue(File(dst, "vs-1.pcm").readBytes().contentEquals(pcm))
    }

    @Test fun oldBackupWithoutTheFileRestoresAsBefore() {
        val dst = tmp.newFolder("dst")
        assertEquals(1, restore(zip("workspace.json" to "{}".toByteArray(), "vs_cache/vs-1.pcm" to ByteArray(8)), dst))
        assertEquals(emptyList<GridAnchor>(), StageAnchorStore.read(StageAnchorStore.file(dst, "vs-1")))
        assertEquals(emptyList<SectionMark>(), StageSections.marks(null, grid(), emptyList()))
    }

    // ---- copiar e colar compasso ----

    private fun guitar(): Score {
        val g = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0))
        val notes = listOf(StudioTranscriber.TxNote(0.0, 0.5, 64, 90), StudioTranscriber.TxNote(1.0, 1.5, 60, 90), StudioTranscriber.TxNote(4.0, 5.0, 67, 90))
        return ScoreStorage.parseScore(StudioEditor.exportGp(TxScoreBuilder.build("t", "a", g, listOf(StudioTranscriber.Part.GUITAR to notes), null).score))
    }

    private fun ref(bar: Int, track: Int = 0) = StudioEditor.BeatRef(track = track, bar = bar, beat = 0)

    private fun dump(s: Score, bar: Int, track: Int = 0): List<String> =
        s.tracks[track].staves[0].bars[bar].voices.toList().filter { !it.isEmpty }.flatMap { v ->
            v.beats.toList().map { b -> "${b.duration}.${b.dots}:" + b.notes.toList().map { "${it.string}/${it.fret}/${it.realValue}" } + (b.lyrics?.toList() ?: "") + (b.chord?.name ?: "") }
        }

    @Test fun pasteCopiesNotesChordAndLyricsAndUndoRestores() {
        val base = StudioEditor.exportGp(guitar())
        val (gp, s0) = StudioEditor.edit(base) { s -> StudioEditor.setChord(s, ref(0), "Am7"); StudioEditor.setLyric(s, ref(0), "lá") }
        val clip = StudioScoreEditorBars.copy(gp, s0, ref(0))
        assertEquals(1, clip.barNumber)
        val wanted = dump(s0, 0)
        assertTrue(wanted.any { "Am7" in it && "lá" in it })
        val before2 = dump(s0, 2)
        val (gp2, s1) = StudioEditor.edit(gp) { s -> assertEquals(0, StudioScoreEditorBars.paste(s, ref(2), clip).beat) }
        assertEquals(wanted, dump(s1, 2))
        assertEquals(wanted, dump(s1, 0))                          // a origem não muda
        assertEquals(dump(s0, 1), dump(s1, 1))                    // nem o vizinho
        assertEquals(s0.masterBars.length, s1.masterBars.length, 0.0)
        assertTrue(StudioEditor.checkBar(s1, ref(2))!!.complete)
        val (_, s2) = StudioEditor.edit(gp2) { s -> StudioScoreEditorBars.paste(s, ref(1), clip) }   // 2ª colagem
        assertEquals(wanted, dump(s2, 1))
        assertEquals(before2, dump(ScoreStorage.parseScore(gp), 2)) // Desfazer = bytes de antes
    }

    @Test fun pasteRefusesDifferentMeterTrackKindAndTuning() {
        val s = guitar()
        val clip = StudioScoreEditorBars.copy(StudioEditor.exportGp(s), s, ref(0))
        assertNull(StudioScoreEditorBars.problem(s, ref(1), clip))
        val drums = StudioNewTrack.add(s, StudioNewTrack.Kind.DRUMS)
        val bass = StudioNewTrack.add(s, StudioNewTrack.Kind.BASS)
        assertTrue(StudioScoreEditorBars.problem(s, ref(1, drums), clip)!!.contains("bateria"))
        assertTrue(StudioScoreEditorBars.problem(s, ref(1, bass), clip)!!.contains("afinação"))
        s.masterBars[1].timeSignatureNumerator = 3.0
        assertTrue(StudioScoreEditorBars.problem(s, ref(1), clip)!!.contains("4/4 e este é 3/4"))
        val had = dump(s, 1)
        assertNotNull(runCatching { StudioScoreEditorBars.paste(s, ref(1), clip) }.exceptionOrNull())
        assertEquals(had, dump(s, 1))                              // recusa não mexe em nada
        assertNotNull(StudioScoreEditorBars.problem(s, ref(9999), clip))
    }

    @Test fun copyRefusesBarThatDoesNotClose() {
        val (gp, s) = StudioEditor.edit(StudioEditor.exportGp(guitar())) { StudioEditor.insertAfter(it, ref(0)) }
        val e = runCatching { StudioScoreEditorBars.copy(gp, s, ref(0)) }.exceptionOrNull()
        assertTrue(e?.message.orEmpty().contains("não fecha"))
    }

    @Test fun drumsKeepThePiecesBetweenBars() {
        val s = guitar()
        val d = StudioNewTrack.add(s, StudioNewTrack.Kind.DRUMS)
        val (gp, s1) = StudioEditor.edit(StudioEditor.exportGp(s)) { StudioEditor.toggleDrum(it, ref(0, d), 36); StudioEditor.toggleDrum(it, ref(0, d), 49) }
        val clip = StudioScoreEditorBars.copy(gp, s1, ref(0, d))
        val (_, s2) = StudioEditor.edit(gp) { StudioScoreEditorBars.paste(it, ref(1, d), clip) }
        assertEquals(setOf(36, 49), StudioEditor.drumKeysAt(s2, ref(1, d)))
        assertEquals(setOf(36, 49), StudioEditor.drumKeysAt(s2, ref(0, d)))
    }

    @Test fun tieIntoThePastedBarDoesNotChangeTheNextNote() {
        val g = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0))
        // o compasso 3 começa ligado à última nota do compasso 2 (conferido abaixo)
        val notes = listOf(StudioTranscriber.TxNote(1.0, 1.5, 60, 90), StudioTranscriber.TxNote(4.5, 5.5, 64, 90))
        val gp = StudioEditor.exportGp(TxScoreBuilder.build("t", "a", g, listOf(StudioTranscriber.Part.GUITAR to notes), null).score)
        val s = ScoreStorage.parseScore(gp)
        val head = { x: Score -> x.tracks[0].staves[0].bars[2].voices[0].beats[0].notes.toList().single() }
        assertTrue(head(s).isTieDestination)
        val (_, out) = StudioEditor.edit(gp) { StudioScoreEditorBars.paste(it, ref(1), StudioScoreEditorBars.copy(gp, s, ref(0))) }
        assertEquals(dump(s, 0), dump(out, 1))
        assertEquals(head(s).realValue, head(out).realValue, 0.0)
        assertFalse(head(out).isTieDestination)
    }
}
