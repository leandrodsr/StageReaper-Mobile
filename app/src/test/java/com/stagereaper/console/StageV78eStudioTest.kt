package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8e (PR 3) — Cifra quebrada na largura da tela, um número de compasso só, leitura da partitura e Copiar/Colar visível. */
class StageV78eStudioTest {
    // ---------------- quebra de linha da cifra ----------------

    /** (acorde, letra embaixo dele) de cada linha de tela. */
    private fun pairs(rows: List<CifraWrap.Row>) = rows.flatMap { r -> r.chords.map { it.name to r.text.getOrNull(it.col) } }

    private fun assertFits(rows: List<CifraWrap.Row>, cols: Int) = rows.forEach { r ->
        assertTrue("texto passa da tela: '${r.text}'", r.text.length <= cols)
        r.chords.forEach { assertTrue("acorde passa da tela: $it", it.col >= 0 && it.end <= cols) }
    }

    @Test fun longLineBreaksBetweenWordsAndLosesNothing() {
        val text = "'Cause when the lights are down there"
        val chords = listOf(CifraWrap.Chord(1, "Ab"), CifraWrap.Chord(16, "Eb"), CifraWrap.Chord(32, "Bb5"))
        for (cols in 12..40) {
            val rows = CifraWrap.wrap(text, chords, cols)
            assertFits(rows, cols)
            assertEquals(text, rows.joinToString(" ") { it.text })
            assertEquals(listOf("Ab" to 'C', "Eb" to 'l', "Bb5" to 't'), pairs(rows))
        }
        // o caso do S25: "there" desce inteiro, com o acorde dele
        val rows = CifraWrap.wrap(text, chords, 34)
        assertEquals(listOf("'Cause when the lights are down", "there"), rows.map { it.text })
        assertEquals(listOf(CifraWrap.Chord(0, "Bb5")), rows[1].chords)
    }

    @Test fun neverCutsAChordAndSpreadsTransposedNames() {
        val placed = CifraWrap.spread(listOf(CifraWrap.Chord(0, "C#m/G#"), CifraWrap.Chord(4, "F#"), CifraWrap.Chord(5, "B")))
        assertEquals(listOf(0, 7, 10), placed.map { it.col })
        for (cols in 8..30) {
            val rows = CifraWrap.wrap("", List(6) { CifraWrap.Chord(it * 8, "C#m/G#") }, cols)
            assertFits(rows, cols)
            assertEquals(6, rows.sumOf { it.chords.size })
        }
        // palavra maior que a tela: corta por letra, sem sumir nada
        val long = "a".repeat(30)
        assertEquals(long, CifraWrap.wrap(long, emptyList(), 12).joinToString("") { it.text })
        assertEquals(1, CifraWrap.wrap("", emptyList(), 12).size)
    }

    @Test fun plainCifraKeepsChordOverItsSyllable() {
        val rows = CifraWrap.plain(listOf("[Refrão]", "G        Em          C", "Young man there's no need to feel down", "", "D  A"), 22)
        assertFits(rows, 22)
        assertEquals("[Refrão]", rows[0].text)
        assertEquals('Y', rows[1].text[rows[1].chords[0].col])
        assertEquals(5, pairs(rows).size)
        assertTrue(rows.any { it.text.isEmpty() && it.chords.isEmpty() })              // a linha vazia continua
        assertEquals(listOf("D", "A"), rows.last().chords.map { it.name })
    }

    /** 120 BPM, 4/4: compasso de 2 s. */
    private val bars = List(12) { it * 2.0 }
    private val sync = CifraSync(listOf(0.0 to "C", 2.0 to "G", 4.0 to "Am", 6.0 to "F", 8.0 to "C"), bars, emptyList())

    @Test fun wrappedRowsKeepTimeOrderAndFollowTheSongInsideALine() {
        val lyric = "uma frase bem comprida que ocupa quatro compassos inteiros"
        val rows = CifraWrap.timed(CifraLayout.build(sync, listOf(Triple(0.0, 8.0, lyric))), 20, { if (it.repeat) "%" else it.name }) { CifraWrap.barAt(null, bars, it) }
        assertFits(rows, 20)
        assertEquals(rows.map { it.startSec }.sorted(), rows.map { it.startSec })
        val sung = rows.filter { it.text.isNotEmpty() }
        assertTrue(sung.size >= 3)
        assertEquals(lyric, sung.joinToString(" ") { it.text })
        // nenhum pedaço começa depois do próprio acorde
        rows.forEach { r -> r.chords.firstOrNull()?.let { assertTrue(it.timeSec + 1e-6 >= r.startSec || it.name == "%") } }
        // no meio da frase o destaque já desceu
        assertTrue(CifraWrap.currentRow(rows, 7.0) > CifraWrap.currentRow(rows, 0.5))
        assertEquals(0, CifraWrap.currentRow(rows, -1.0))
    }

    // ---------------- número do compasso: player × Cifra × Partitura ----------------

    /** Mapa com anacruse: 2 tempos soltos (compasso 1) e o primeiro inteiro como compasso 2. */
    private fun pickupMap(n: Int = 42): BeatgridOps.Grid {
        val inBar = IntArray(n) { if (it < 2) it + 3 else (it - 2) % 4 + 1 }
        val barNo = IntArray(n) { if (it < 2) 1 else (it - 2) / 4 + 2 }
        return BeatgridOps.Grid(DoubleArray(n) { it * 0.5 }, inBar, barNo, BooleanArray(n))
    }

    @Test fun cifraUsesTheSameBarAsThePlayer() {
        val map = pickupMap()
        val heads = map.barHeads.map { map.secs[it] }
        var t = 1.1
        while (t < 20.0) {
            assertEquals(StudioCategories.footerBar(map, t.toFloat(), null, 0), CifraWrap.barAt(map, heads, t))
            t += 0.37
        }
        // a conta antiga (só os compassos inteiros gravados na transcrição) dava 1 a menos: o "43 × 44"
        assertEquals(CifraWrap.barAt(map, heads, 5.2) - 1, CifraWrap.barAt(null, heads, 5.2))
        assertEquals(1, CifraWrap.barAt(map, heads, 0.0))
        assertEquals(0, CifraWrap.barAt(null, emptyList(), 5.0))
    }

    @Test fun scoreNumberShowsBesideTheVsBarOnlyWhenDifferent() {
        assertEquals("c. 49 · ♪ 50", StudioBarLabels.clock("c. 49", 49, 50, scoreVisible = true))
        assertEquals("c. 49", StudioBarLabels.clock("c. 49", 49, 49, true))
        assertEquals("c. 49", StudioBarLabels.clock("c. 49", 49, 50, scoreVisible = false))
        assertEquals("c. 1", StudioBarLabels.clock("c. 1", 0, 1, true))
        assertNull(StudioBarLabels.clock(null, null, 3, true))
        assertNull(StudioBarLabels.explain(1, 0))
        val why = StudioBarLabels.explain(1, -1)!!
        assertTrue(why.contains("compasso 11") && why.contains("c. 10") && why.contains("anacruse"))
        assertFalse(StudioBarLabels.explain(1, 2)!!.contains("anacruse"))
    }

    // ---------------- leitura ----------------

    @Test fun zoomStepsAndScale() {
        assertEquals(100, StudioReading.zoom(80, +1))
        assertEquals(150, StudioReading.zoom(150, +1))
        assertEquals(80, StudioReading.zoom(80, -1))
        assertEquals(0.9, StudioReading.scale(false, 500, 100), 1e-9)
        // em linha, a altura do sistema (pauta + TAB) cabe no visor
        for (h in 260..700 step 20) assertTrue(StudioReading.scale(true, h, 100) * StageLayout.ALPHATAB_SYSTEM_DP <= h || StudioReading.scale(true, h, 100) == 0.6)
        assertTrue(StudioReading.scale(true, 400, 150) > StudioReading.scale(true, 400, 100))
        assertEquals(setOf(StudioViewMode.BOTH, StudioViewMode.TAB, StudioViewMode.SCORE), StudioReading.STAVES.toSet())
        val alpha = ScoreCursorStyle.BAR_FILL ushr 24
        assertTrue(alpha in 26..36)                                                   // 10 a 14% de opacidade
    }

    @Test fun cifraToneButtonSaysOriginalOrTheNewKey() {
        assertEquals("Original", CifraTone().toneValue("G"))
        assertEquals("A (+2)", CifraTone(2).toneValue("G"))
        assertEquals("-1", CifraTone(-1).toneValue(null))
        assertEquals("Original", CifraTone(0, 3).toneValue("G"))
        assertEquals(10, CifraFont.step(10, -1))
        assertEquals(28, CifraFont.step(28, +1))
    }

    // ---------------- barra Copiar | Colar | Desfazer ----------------

    private fun ref(bar: Int, beat: Int = 0, track: Int = 0) = StudioEditor.BeatRef(track, 0, bar, 0, beat)

    /** Uma nota por tempo nos 3 primeiros compassos (a grade começa em 1 s), relida do `.gp` como no app. */
    private fun guitar() = ScoreStorage.parseScore(StudioEditor.exportGp(TxScoreBuilder.build("t", "a", TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0)),
        listOf(StudioTranscriber.Part.GUITAR to List(12) { StudioTranscriber.TxNote(1 + it * 0.5, 1.5 + it * 0.5, 52 + it, 90) }), null).score))

    private fun info(s: alphaTab.model.Score, r: StudioEditor.BeatRef) = beatInfoOf(s, r)!!

    @Test fun clipBarStateFollowsSelectionAndClipboard() {
        val s = guitar()
        val empty = StudioClipBarState.of(info(s, ref(0)), null, null, canUndo = false, busy = false)
        assertTrue(empty.copyNote)
        assertEquals("Copiar compasso 1", empty.copyBar)
        assertFalse(empty.pasteOn)
        assertFalse(empty.undoOn)
        val note = StudioNoteClip.copy(s, ref(0))
        val withNote = StudioClipBarState.of(info(s, ref(1)), note, null, canUndo = true, busy = false)
        assertEquals("Colar nota", withNote.paste)
        assertTrue(withNote.pasteOn && withNote.undoOn)
        val bar = StudioScoreEditorBars.copy(StudioEditor.exportGp(s), s, ref(0))
        assertFalse(StudioClipBarState.of(info(s, ref(0)), null, bar, false, false).pasteOn)   // no próprio compasso
        assertTrue(StudioClipBarState.of(info(s, ref(1)), null, bar, false, false).pasteOn)
        val busy = StudioClipBarState.of(info(s, ref(1)), note, null, canUndo = true, busy = true)
        assertFalse(busy.pasteOn || busy.undoOn || busy.copyNote)
    }

    @Test fun clipBarOnlyShowsWhenItIsSafe() {
        fun v(sel: Boolean = true, edit: Boolean = false, play: Boolean = false, cifra: Boolean = false, show: Boolean = false) =
            StudioClipBarState.visible(sel, edit, play, cifra, show)
        assertTrue(v())
        assertTrue(v(edit = true, play = true))
        assertFalse(v(sel = false, edit = true))
        assertFalse(v(play = true))
        assertFalse(v(show = true))
        assertFalse(v(cifra = true))
    }

    private fun fingers(s: alphaTab.model.Score, r: StudioEditor.BeatRef) = StudioEditor.fingeringsAt(s, r)

    @Test fun pasteNoteChangesOnlyThatBeatAndKeepsTheRhythm() {
        val gp = StudioEditor.exportGp(guitar())
        val s = ScoreStorage.parseScore(gp)
        val clip = StudioNoteClip.copy(s, ref(0, 1))
        val target = ref(1, 2)
        val (out, s1) = StudioEditor.edit(gp) { StudioNoteClip.paste(it, target, clip) }
        assertEquals(1, clip.notes.size)
        assertFalse(fingers(s, target) == clip.notes)
        assertEquals(clip.notes, fingers(s1, target))
        assertEquals(StudioEditor.beatAt(s, target)!!.duration, StudioEditor.beatAt(s1, target)!!.duration)
        assertTrue(StudioEditor.checkBar(s1, target)!!.complete)
        for (bar in 0..2) for (beat in 0..3) if (ref(bar, beat) != target) assertEquals(fingers(s, ref(bar, beat)), fingers(s1, ref(bar, beat)))
        // cola de novo, em outra batida: o recorte não se gasta
        val (_, s2) = StudioEditor.edit(out) { StudioNoteClip.paste(it, ref(2, 0), clip) }
        assertEquals(clip.notes, fingers(s2, ref(2, 0)))
    }

    @Test fun noteClipRefusesOtherKindsOfTrackAndEmptyBeats() {
        val s = guitar()
        val clip = StudioNoteClip.copy(s, ref(0))
        val drums = StudioNewTrack.add(s, StudioNewTrack.Kind.DRUMS)
        val bass = StudioNewTrack.add(s, StudioNewTrack.Kind.BASS)
        assertTrue(runCatching { StudioNoteClip.paste(s, ref(0, 0, drums), clip) }.exceptionOrNull()!!.message!!.contains("bateria"))
        assertTrue(runCatching { StudioNoteClip.paste(s, ref(0, 0, bass), clip) }.exceptionOrNull()!!.message!!.contains("afinação"))
        assertNotNull(runCatching { StudioNoteClip.copy(s, ref(0, 0, bass)) }.exceptionOrNull())
        assertFalse(StudioClipBarState.of(info(s, ref(0, 0, bass)), null, null, false, false).copyNote)
        StudioEditor.toggleDrum(s, ref(0, 0, drums), 36)
        val d = StudioNoteClip.copy(s, ref(0, 0, drums))
        StudioNoteClip.paste(s, ref(1, 0, drums), d)
        assertEquals(setOf(36), StudioEditor.drumKeysAt(s, ref(1, 0, drums)))
    }

    @Test fun pasteNoteDoesNotRetuneTheTiedNextBeat() {
        val g = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0))
        val notes = listOf(StudioTranscriber.TxNote(1.0, 1.5, 60, 90), StudioTranscriber.TxNote(4.5, 5.5, 64, 90))
        val gp = StudioEditor.exportGp(TxScoreBuilder.build("t", "a", g, listOf(StudioTranscriber.Part.GUITAR to notes), null).score)
        val s = ScoreStorage.parseScore(gp)
        val tied = s.tracks[0].staves[0].bars[2].voices[0].beats[0]
        assertTrue(tied.notes.toList().single().isTieDestination)
        val src = (0 until 4).flatMap { b -> (0 until 8).map { ref(b, it) } }.first { r -> fingers(s, r).isNotEmpty() }
        val last = StudioEditor.refOf(tied.previousBeat!!)
        val (_, out) = StudioEditor.edit(gp) { StudioNoteClip.paste(it, last, StudioNoteClip.copy(s, src)) }
        val after = out.tracks[0].staves[0].bars[2].voices[0].beats[0].notes.toList().single()
        assertEquals(tied.notes.toList().single().realValue, after.realValue, 0.0)
        assertFalse(after.isTieDestination)
    }
}
