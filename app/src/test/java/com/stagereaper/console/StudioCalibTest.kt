package com.stagereaper.console

import alphaTab.model.VibratoType
import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v7.4 — transcrição calibrada: costura no decodificador, filtros puros, pistas GM, cache bruto, linha de montagem e a
 * ida e volta da partitura (Voz 2 / Let Ring / bend / vibrato) pelo .gp. Tudo sintético (nenhum áudio/MIDI protegido).
 */
class StudioCalibTest {
    // Vocabulário do MuScriptor
    private fun shift(sec: Double) = 3 + Math.round(sec * 100).toInt()
    private val bass = 1135 + 33
    private val on = 1133
    private val off = 1132
    private val tie = 1134
    private fun pitch(k: Int) = 1004 + k

    private fun decode(stitch: Boolean, vararg chunks: Pair<Double, IntArray>, promptFrom: Boolean = true): List<MuNote> {
        val t = MuTracker(stitch = stitch)
        chunks.forEachIndexed { i, (seek, toks) ->
            val next = chunks.getOrNull(i + 1)?.first
            val prompt = if (i > 0 && promptFrom) t.tiePrompt() else intArrayOf(tie)
            t.boundary(seek, next)
            (prompt + toks).forEach { t.feed(it) }
        }
        t.finish()
        return t.notes.sortedBy { it.start }
    }

    private fun spans(ns: List<MuNote>) = ns.filter { !it.isDrum }.map { Math.round(it.start * 100) to Math.round(it.end * 100) }

    @Test
    fun reattackRightAfterTheTiePromptIsStitched() {
        val a = 0.0 to intArrayOf(shift(4.0), bass, on, pitch(40))
        val b = 5.0 to intArrayOf(shift(0.02), bass, on, pitch(40), shift(1.0), off, pitch(40))
        assertEquals(listOf(400L to 502L, 502L to 600L), spans(decode(false, a, b)))
        assertEquals(listOf(400L to 600L), spans(decode(true, a, b)))
    }

    @Test
    fun offAndOnInsideTheWindowBecomeOneNote() {
        val a = 0.0 to intArrayOf(shift(4.0), bass, on, pitch(40))
        val b = 5.0 to intArrayOf(shift(0.01), bass, off, pitch(40), shift(0.03), on, pitch(40), shift(1.0), off, pitch(40))
        assertEquals(listOf(400L to 501L, 503L to 600L), spans(decode(false, a, b)))
        assertEquals(listOf(400L to 600L), spans(decode(true, a, b)))
    }

    @Test
    fun noteEndingJustBeforeTheBoundaryIsJoinedWithItsReattack() {
        val a = 0.0 to intArrayOf(shift(4.0), bass, on, pitch(40), shift(4.97), off, pitch(40))
        val b = 5.0 to intArrayOf(shift(0.02), bass, on, pitch(40), shift(1.0), off, pitch(40))
        assertEquals(listOf(400L to 497L, 502L to 600L), spans(decode(false, a, b)))
        assertEquals(listOf(400L to 600L), spans(decode(true, a, b)))
    }

    @Test
    fun reattackOutsideTheWindowStaysARealNewNote() {
        val a = 0.0 to intArrayOf(shift(4.0), bass, on, pitch(40))
        val b = 5.0 to intArrayOf(shift(0.10), bass, on, pitch(40), shift(1.0), off, pitch(40))
        assertEquals(listOf(400L to 510L, 510L to 600L), spans(decode(true, a, b)))
    }

    @Test
    fun noteStillSoundingAtTheEndKeepsItsTailOnlyWithStitch() {
        val a = 0.0 to intArrayOf(shift(1.0), bass, on, pitch(40))
        assertEquals(listOf(100L to 101L), spans(decode(false, a)))
        assertEquals(listOf(100L to 500L), spans(decode(true, a)))
    }

    // ------------------------------------------------------------------ filtros

    private fun n(s: Double, e: Double, k: Int, v: Int = 90) = TxNote(s, e, k, v)

    @Test
    fun harmonicsArePrunedOnlyWhenWeakAndSimultaneous() {
        val ns = listOf(n(1.0, 2.0, 40), n(1.01, 1.3, 52), n(3.0, 4.0, 40), n(3.0, 4.0, 52), n(5.0, 6.0, 40), n(5.2, 5.4, 59))
        val out = TxHarmonicPrune.apply(ns).map { it.start to it.key }
        assertFalse(1.01 to 52 in out)              // oitava fraca junto da fundamental: harmônico
        assertTrue(3.0 to 52 in out)                // power chord com oitava de mesma duração: fica
        assertTrue(5.2 to 59 in out)                // +19 mas 200 ms depois: nota real
    }

    @Test
    fun refractoryWorksPerPieceOnly() {
        val hits = listOf(n(1.0, 1.1, 42), n(1.02, 1.1, 42), n(1.02, 1.1, 38), n(1.01, 1.1, 49), n(1.2, 1.3, 42))
        val out = TxDrumRefractory.apply(hits).map { it.start to it.key }
        assertEquals(listOf(1.0 to 42, 1.01 to 49, 1.02 to 38, 1.2 to 42), out)
    }

    @Test
    fun snappingMovesOnlyWithinFortyMilliseconds() {
        val out = TxOnsetSnap.apply(listOf(n(1.03, 2.0, 50), n(3.0, 4.0, 50)), doubleArrayOf(1.0, 3.06))
        assertEquals(1.0, out[0].start, 1e-9)
        assertEquals(3.0, out[1].start, 1e-9)
        assertEquals(2.0, out[0].end, 1e-9)
    }

    @Test
    fun gapStitchNeverJoinsExplicitReattacksNorRisingEnergy() {
        val flat = FloatArray(1000) { 0.5f }
        val rising = FloatArray(1000) { if (it >= 104) 0.9f else 0.5f }
        val zeroGap = listOf(n(1.0, 1.05, 50), n(1.05, 1.2, 50))
        assertEquals(2, TxGapStitch.apply(zeroGap, flat).size)
        val gap = listOf(n(0.5, 1.0, 50), n(1.05, 1.5, 50))
        assertEquals(1, TxGapStitch.apply(gap, flat).size)
        assertEquals(2, TxGapStitch.apply(gap, rising).size)
    }

    @Test
    fun longNoteOverLaterAttacksGetsVoice2OrLetRing() {
        val ns = listOf(n(0.0, 2.0, 60), n(0.5, 0.8, 67), n(1.0, 1.3, 69))
        val staff = TxVoiceLayout.apply(ns, tab = false)
        assertTrue(staff.first { it.key == 60 }.expr!!.voice2)
        assertNull(staff.first { it.key == 67 }.expr)
        val tab = TxVoiceLayout.apply(ns, tab = true)
        assertTrue(tab.first { it.key == 60 }.expr!!.letRing)
        assertFalse(tab.first { it.key == 60 }.expr!!.voice2)
    }

    private fun curve(sec: Double, f: (Double) -> Double): FloatArray = FloatArray((sec * 100).toInt()) { f(it / 100.0).toFloat() }

    @Test
    fun bendAbsorbsTheBrokenTargetNoteAndVibratoIsDetected() {
        // 64 por 0,3 s, sobe 1 tom até 0,45 s e fica: o transcritor escreveu 64 + 66 colados
        val f0 = curve(3.0) { t ->
            when {
                t < 1.3 -> 6400.0
                t < 1.45 -> 6400.0 + 200.0 * (t - 1.3) / 0.15
                t < 2.0 -> 6600.0
                else -> 6000.0 + 50.0 * kotlin.math.sin(2 * Math.PI * 6.0 * t)
            }
        }
        val out = TxNoteExpression.apply(listOf(n(1.0, 1.42, 64), n(1.42, 2.0, 66), n(2.0, 2.9, 60)), f0)
        assertEquals(2, out.size)
        val bent = out[0]
        assertEquals(64, bent.key)
        assertEquals(2.0, bent.end, 1e-9)
        assertEquals(4, bent.expr!!.bend!![3])               // 1 tom = 4 quartos de tom
        assertTrue(out[1].expr!!.vibrato)
    }

    @Test
    fun chordsNeverGetExpression() {
        val f0 = curve(3.0) { t -> if (t < 1.3) 6400.0 else 6600.0 }
        val out = TxNoteExpression.apply(listOf(n(1.0, 2.0, 64), n(1.0, 2.0, 60)), f0)
        assertTrue(out.all { it.expr == null })
    }

    @Test
    fun gmTracksKeepEachProgramAndFoldTinyOnes() {
        fun many(k: Int, count: Int) = List(count) { n(it * 0.5, it * 0.5 + 0.45, k) }
        val tracks = TxGmTracks.build(mapOf(29 to many(52, 60), 30 to many(64, 50), 27 to many(70, 3), 48 to many(60, 45), 80 to many(72, 37)),
            hasVoice = true) { true }
        assertEquals(listOf("Guitarra Overdrive", "Guitarra Distorcida", "Cordas"), tracks.map { it.name })
        assertEquals(63, tracks[0].notes.size)                 // a "Guitarra Limpa" de 3 notas voltou para a maior guitarra
        // Synth Lead com 37 notas e sem pista da família: abaixo do piso, sai (fantasma do Nothing Ever Dies)
        assertEquals(Part.KEYS, tracks[2].part)
    }

    @Test
    fun baseSoloSplitsChordsFromAHighSingleLine() {
        val chords = (0 until 20).flatMap { i -> listOf(n(i * 0.5, i * 0.5 + 0.45, 40), n(i * 0.5, i * 0.5 + 0.45, 47)) }
        val solo = (0 until 20).map { i -> n(20.0 + i * 0.25, 20.0 + i * 0.25 + 0.2, 72 + i % 5) }
        val (b, s) = TxBaseSoloSplit.split(chords + solo)
        assertEquals(40, b.size)
        assertEquals(20, s.size)
    }

    // ------------------------------------------------------------------ cache bruto + linha de montagem

    private fun raw(chunks: List<TxRaw.Chunk>, slots: List<TxRaw.Slot>): TxRaw = TxRaw(
        "k", "e", "t", "a", TxGrid.straightJson(120.0, 4, 4, 48000.0), null, null, slots,
        TxRaw.Mu(chunks, false, emptySet(), false, emptyList(), emptyList()), null, null, null
    )

    private fun guitarChunks(): List<TxRaw.Chunk> {
        val od = 1135 + 29
        val dist = 1135 + 30
        val a = ArrayList<Int>().apply { add(tie) }
        for (i in 0 until 45) {
            val t = 0.2 * i                                   // até 9,2 s: o deslocamento máximo do vocabulário é 10 s
            a.addAll(listOf(shift(t), od, on, pitch(52), shift(t + 0.05), dist, on, pitch(64)))
            a.addAll(listOf(shift(t + 0.18), od, off, pitch(52), shift(t + 0.19), dist, off, pitch(64)))
        }
        return listOf(TxRaw.Chunk(0.0, -1.0, a.toIntArray()))
    }

    @Test
    fun rawProfileReproducesTheOldSinglePartOutput() {
        val r = raw(guitarChunks(), listOf(TxRaw.Slot(Part.GUITAR, true, emptyList()), TxRaw.Slot(Part.BASS, false, listOf(n(1.0, 2.0, 40)))))
        val res = TxCalibPipeline.run(r, TxCalibSettings.RAW)
        assertEquals(listOf(Part.GUITAR, Part.BASS), res.parts.map { it.first })
        assertEquals(90, res.parts[0].second.size)
        assertTrue(res.labels.all { it == null })
        val cal = TxCalibPipeline.run(r, TxCalibSettings.CALIBRATED)
        assertEquals(listOf("Guitarra Overdrive", "Guitarra Distorcida", null), cal.labels.map { it?.first })
    }

    @Test
    fun rawCacheRoundTrip() {
        val f = File.createTempFile("txraw", ".bin")
        val r = TxRaw("key", "eng", "T", "A", TxGrid.straightJson(100.0, 3, 4, 48000.0), listOf("G", null, "D"), "{}",
            listOf(TxRaw.Slot(Part.DRUMS, false, listOf(n(1.0, 1.1, 36, 101)))),
            TxRaw.Mu(guitarChunks(), true, setOf(TxRaw.movedKey(64, 1.25)), true, listOf(n(2.0, 2.5, 70)), listOf(1.5 to 3.0)),
            floatArrayOf(6400f, Float.NaN), doubleArrayOf(0.5, 1.0), floatArrayOf(0.1f))
        TxRaw.write(f, r)
        val b = TxRaw.read(f)!!
        f.delete()
        assertEquals("key", b.key); assertEquals("eng", b.engines); assertEquals(listOf("G", null, "D"), b.chordBeats)
        assertEquals(101, b.slots[0].notes[0].velocity)
        assertEquals(r.mu!!.chunks[0].tokens.toList(), b.mu!!.chunks[0].tokens.toList())
        assertTrue(TxRaw.movedKey(64, 1.25) in b.mu!!.moved)
        assertEquals(1.5 to 3.0, b.mu!!.soloSec[0])
        assertTrue(b.voiceF0!![1].isNaN())
        TxCalibPipeline.run(b, TxCalibSettings.CALIBRATED)                    // aquece a JVM
        val t0 = System.nanoTime()
        TxCalibPipeline.run(b, TxCalibSettings.CALIBRATED)
        assertTrue("pós-processamento < 50 ms", (System.nanoTime() - t0) / 1e6 < 50.0)
    }

    @Test
    fun settingsJsonAndProfiles() {
        assertEquals(TxCalibSettings.Profile.RAW, TxCalibSettings.RAW.profile)
        assertEquals(TxCalibSettings.Profile.CALIBRATED, TxCalibSettings.CALIBRATED.profile)
        val custom = TxCalibSettings.CALIBRATED.copy(baseSolo = true)
        assertEquals(TxCalibSettings.Profile.CUSTOM, custom.profile)
        assertEquals(custom, TxCalibSettings.fromJson(custom.toJson()))
    }

    // ------------------------------------------------------------------ partitura: ida e volta pelo .gp

    @Test
    fun voice2LetRingBendAndVibratoSurviveTheGpRoundTrip() {
        val grid = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 0.0))
        val strings = listOf(
            TxNote(0.0, 2.0, 60, 90, TxExpr(voice2 = true)),
            n(0.5, 0.75, 67), n(1.0, 1.25, 69), n(2.0, 2.5, 72)
        )
        val guitar = listOf(TxNote(0.0, 1.0, 52, 90, TxExpr(letRing = true)), n(0.5, 0.75, 59))
        val voice = listOf(TxNote(0.0, 1.0, 64, 90, TxExpr(bend = intArrayOf(0, 0, 30, 4, 60, 4))), TxNote(1.0, 2.0, 62, 90, TxExpr(vibrato = true)))
        val built = TxScoreBuilder.build("t", "a", grid,
            listOf(Part.KEYS to strings, Part.GUITAR to guitar, Part.VOCALS to voice), null,
            listOf("Cordas" to 48, "Guitarra Overdrive" to 29, null))
        val parsed = ScoreStorage.parseScore(StudioEditor.exportGp(built.score))
        assertEquals(listOf("Cordas", "Guitarra Overdrive", StudioTranscriber.Part.VOCALS.label),
            (0 until parsed.tracks.length.toInt()).map { parsed.tracks[it].name })
        // Voz 2 com a nota longa inteira
        val bar0 = parsed.tracks[0].staves[0].bars[0]
        assertEquals(2, bar0.voices.length.toInt())
        val v2notes = (0 until bar0.voices[1].beats.length.toInt()).flatMap { i ->
            val b = bar0.voices[1].beats[i]; (0 until b.notes.length.toInt()).map { b.notes[it].realValue.toInt() }
        }
        assertTrue(60 in v2notes)
        // Let Ring na TAB
        val gBeat = parsed.tracks[1].staves[0].bars[0].voices[0].beats[0]
        assertTrue((0 until gBeat.notes.length.toInt()).any { gBeat.notes[it].isLetRing })
        // bend e vibrato na voz
        val vBeats = parsed.tracks[2].staves[0].bars[0].voices[0].beats
        val vNotes = (0 until vBeats.length.toInt()).flatMap { i -> (0 until vBeats[i].notes.length.toInt()).map { vBeats[i].notes[it] } }
        assertNotNull(vNotes.firstOrNull { it.hasBend })
        assertTrue(vNotes.any { it.vibrato != VibratoType.None })
    }

    // V7.5 (S25): o rótulo pelo stem HD vai para o cache bruto e a partitura/SYNTH/MIDI usam a mesma lista do relatório
    @Test
    fun stemRelabelFromTheTranscriptionReachesTheFinalTracks() {
        val relabel = (0 until 45).associate { TxRaw.movedKey(52, 0.2 * it) to Part.BASS.ordinal }
        val mu = TxRaw.Mu(guitarChunks(), false, emptySet(), false, emptyList(), emptyList(), relabel)
        val r = TxRaw("k", "e", "t", "a", TxGrid.straightJson(120.0, 4, 4, 48000.0), null, null,
            listOf(TxRaw.Slot(Part.GUITAR, true, emptyList()), TxRaw.Slot(Part.BASS, true, emptyList())), mu, null, null, null)
        val res = TxCalibPipeline.run(r, TxCalibSettings.RAW)
        val byPart = res.parts.associate { it.first to it.second.size }
        assertEquals("as notas graves trocadas para o Baixo", 45, byPart[Part.BASS])
        assertEquals(45, byPart[Part.GUITAR])
        assertTrue(res.notes.last().startsWith("Pistas finais (SYNTH/MIDI/Cifra): "))
        // cache bruto v2 guarda as trocas
        val f = File.createTempFile("txraw2", ".bin")
        TxRaw.write(f, r)
        val b = TxRaw.read(f)!!
        f.delete()
        assertEquals(relabel, b.mu!!.relabel)
    }

    // V7.5 (S25 F4): Guitarra → Voz só com dominância real do stem vocal e sem nota de voz por cima; a nota trocada
    // entra na pista de Voz que já existe (antes abria "Voz 2": Dragon Ring Voz 97 + Voz 2 50)
    @Test
    fun guitarToVoiceNeedsRealDominanceNoOverlapAndJoinsTheMainVoiceTrack() {
        val e = mapOf(Part.VOCALS to 1.5, Part.GUITAR to 1.0, Part.BASS to 0.1)
        assertTrue("1,5× passava na regra geral de 1,3×", MuRelabel.choose(e, Part.GUITAR, 64) == Part.VOCALS)
        assertFalse("mas não chega aos 2× da Voz", MuRelabel.acceptVoice(e, Part.GUITAR, overlapsVoice = false))
        assertTrue(MuRelabel.acceptVoice(mapOf(Part.VOCALS to 2.5, Part.GUITAR to 1.0), Part.GUITAR, false))
        assertFalse("nota de voz já soando por cima", MuRelabel.acceptVoice(mapOf(Part.VOCALS to 9.0, Part.GUITAR to 1.0), Part.GUITAR, true))
        val voiced = listOf(1.0 to 2.0, 5.0 to 5.2)
        assertTrue(MuRelabel.overlapsVoice(voiced, 1.5, 2.5))
        assertFalse(MuRelabel.overlapsVoice(voiced, 1.9, 2.9))           // só 10% coberta
        assertFalse(MuRelabel.overlapsVoice(voiced, 3.0, 4.0))

        // cadeia: voz do MuScriptor no programa 52 + 45 notas de guitarra trocadas para a Voz pelo stem
        val voiceProg = 1135 + 52
        val a = ArrayList<Int>().apply { add(tie) }
        for (i in 0 until 45) {
            val t = 0.2 * i
            a.addAll(listOf(shift(t), voiceProg, on, pitch(60), shift(t + 0.15), voiceProg, off, pitch(60)))
        }
        val chunks = listOf(TxRaw.Chunk(0.0, 10.0, a.toIntArray())) + guitarChunks().map { TxRaw.Chunk(10.0, -1.0, it.tokens) }
        val relabel = (0 until 45).associate { TxRaw.movedKey(64, 10.0 + 0.2 * it + 0.05) to Part.VOCALS.ordinal }
        val mu = TxRaw.Mu(chunks, true, emptySet(), false, emptyList(), emptyList(), relabel)
        assertEquals(52, TxCalibPipeline.mainPrograms(TxCalibPipeline.decodeMu(mu, false).first, true)[Part.VOCALS])
        val r = TxRaw("k", "e", "t", "a", TxGrid.straightJson(120.0, 4, 4, 48000.0), null, null,
            listOf(TxRaw.Slot(Part.GUITAR, true, emptyList()), TxRaw.Slot(Part.VOCALS, true, emptyList())), mu, null, null, null)
        val names = TxCalibPipeline.run(r, TxCalibSettings.CALIBRATED).labels.mapNotNull { it?.first }
        assertTrue(names.toString(), names.count { it.startsWith("Voz") } == 1)
    }

    // V7.5 (S25 F5): pinch harmonic sustentado fica; riff rápido de notas repetidas não vira nota longa
    @Test
    fun pinchHarmonicsSurviveAndFastRiffsAreNotStitched() {
        val ns = listOf(n(1.0, 2.0, 40), n(1.01, 1.4, 59), n(3.0, 4.0, 40), n(3.01, 3.1, 59), n(5.0, 6.0, 40), n(5.01, 5.4, 52))
        val out = TxHarmonicPrune.apply(ns).map { it.start to it.key }
        assertTrue("+19 de 390 ms sustentando = pinch", 1.01 to 59 in out)
        assertFalse("+19 de 90 ms colado na palhetada = fantasma", 3.01 to 59 in out)
        assertFalse("+12 curto segue podado", 5.01 to 52 in out)
        val flat = FloatArray(4000) { 0.5f }
        // semicolcheias a 170 BPM (88 ms): 60 ms de nota + 28 ms de lacuna, 16 re-ataques da mesma corda
        val riff = (0 until 16).map { n(1.0 + it * 0.088, 1.0 + it * 0.088 + 0.06, 40) }
        assertEquals(16, TxGapStitch.apply(riff, flat).size)
        // nota longa partida pelo modelo (400 + 300 ms, lacuna de 50 ms) continua emendada
        assertEquals(1, TxGapStitch.apply(listOf(n(0.5, 0.9, 50), n(0.95, 1.25, 50)), flat).size)
        val line = TxCalibPipeline.dropsLine(listOf("Guitarra" to 1983), mapOf("Guitarra fora da extensão" to 5))
        assertTrue(line, line.contains("Guitarra 1983") && line.contains("Guitarra fora da extensão 5"))
    }

    // V7.5 (S25 F7): Cifra "Notas transcritas" = as mesmas notas de "Pistas finais" (não as cruas do MuScriptor)
    @Test
    fun cifraByNotesReadsTheFinalTracks() {
        val r = raw(guitarChunks(), listOf(TxRaw.Slot(Part.GUITAR, true, emptyList()), TxRaw.Slot(Part.BASS, false, listOf(n(1.0, 2.0, 40)))))
        val res = TxCalibPipeline.run(r, TxCalibSettings.CALIBRATED)
        val finalCount = res.parts.filter { it.first in NoteChords.HARMONIC_PARTS }.sumOf { it.second.size }
        assertEquals(finalCount, NoteChords.harmonicNotes(res.parts).size)
        val line = res.notes.last()
        assertTrue(line, line.startsWith("Pistas finais") && finalCount == Regex("(\\d+)").findAll(line.substringAfter(":")).sumOf { it.value.toInt() })
        assertTrue(NoteChords.byNotesEngine(TxCalibRun.enginesKey("NEURAL_HD", listOf("BASS", "CHORDS", "GUITAR"),
            listOf("CHORDS=NOTES", "GUITAR=MUSCRIPTOR"), "", "MEDIUM", emptyList())))
        assertFalse(NoteChords.byNotesEngine("CHORDS=BASIC_PITCH"))
        // Basic Pitch na Cifra (ou sem cifra): fica a da transcrição, sem decodificar nada
        assertNull(TxCalibRun.finalCifra("CHORDS=BASIC_PITCH", TxGrid.from(null), res.parts, listOf("C"), null))
        assertNull(TxCalibRun.finalCifra("CHORDS=NOTES", TxGrid.from(null), res.parts, null, null))
    }

    // V7.5 (S25 G2): nota que o stem dá a uma pista de OUTRO motor sai da guitarra só se esse motor entregou notas
    @Test
    fun guitarNotesClaimedByASpecialistTrackLeaveOnlyWhenTheSpecialistDelivered() {
        val claimed = (0 until 45).associate { TxRaw.movedKey(64, 0.2 * it + 0.05) to Part.VOCALS.ordinal }
        fun run(voiceNotes: List<TxNote>, left: Int = 45): Map<Part, Int> {
            val mu = TxRaw.Mu(guitarChunks(), false, emptySet(), false, emptyList(), emptyList(), claimed)
            val r = TxRaw("k", "e", "t", "a", TxGrid.straightJson(120.0, 4, 4, 48000.0), null, null,
                listOf(TxRaw.Slot(Part.GUITAR, true, emptyList()), TxRaw.Slot(Part.VOCALS, false, voiceNotes)), mu, null, null, null)
            val res = TxCalibPipeline.run(r, TxCalibSettings.RAW)
            assertTrue(res.notes.toString(), voiceNotes.isEmpty() || left == 0 || res.notes.any { "levada para ${Part.VOCALS.label} (outro motor) $left" in it })
            if (voiceNotes.isNotEmpty() && left < 45) assertTrue(res.notes.toString(), res.notes.any { it.startsWith("Voz: ${45 - left} nota(s)") && "Guitarra ${45 - left}" in it })
            return res.parts.groupBy { it.first }.mapValues { (_, v) -> v.sumOf { it.second.size } }
        }
        // RMVPE entregou a voz NA MESMA ALTURA durante as notas: as 45 que o stem vocal "reclamou" saem da guitarra
        assertEquals(45, run(listOf(n(0.0, 9.5, 64)))[Part.GUITAR])
        assertEquals("±1 semitom vale", 45, run(listOf(n(0.0, 9.5, 65)))[Part.GUITAR])
        // V7.6: só as que têm par saem (voz em 1,0–1,5 s cobre 3 das 45); as outras 42 voltam para a guitarra
        assertEquals(87, run(listOf(n(1.0, 1.5, 64)), left = 3)[Part.GUITAR])
        assertEquals("altura diferente: nenhuma sai", 90, run(listOf(n(0.0, 9.5, 67)), left = 0)[Part.GUITAR])
        assertEquals("oitava não conta (estrito)", 90, run(listOf(n(0.0, 9.5, 76)), left = 0)[Part.GUITAR])
        // especialista sem saída: a guitarra fica com tudo (nada se perde)
        assertEquals(90, run(emptyList())[Part.GUITAR])
        // portão do teclado: piano a −76 dBFS nunca corta guitarra
        val minus76 = Math.pow(10.0, -76.0 / 20)
        assertFalse(KeysGate.pianoActive(minus76, 0.1))
        assertTrue(KeysGate.offLine(minus76).contains("−76 dBFS") || KeysGate.offLine(minus76).contains("-76 dBFS"))
        assertTrue(KeysGate.pianoActive(0.05, 0.1))
        assertFalse("piano audível mas 10× abaixo da guitarra", KeysGate.pianoActive(0.01, 0.1))
    }

    // V7.5 (S25 G4): Lacunas pela batida — os 5 cenários do S25 (sem envoltória: só a regra de tempo decide)
    @Test
    fun gapStitchAnchoredOnTheBeatSeparatesRiffsAndJoinsBrokenSustains() {
        val flat = FloatArray(4000) { 0.5f }
        fun beats(bpm: Double): (Double) -> Double = { _ -> 60.0 / bpm }
        fun pair(d1: Double, gap: Double, d2: Double, bpm: Double) =
            TxGapStitch.apply(listOf(n(1.0, 1.0 + d1, 40), n(1.0 + d1 + gap, 1.0 + d1 + gap + d2, 40)), flat, 0.01, beats(bpm)).size
        assertEquals("semicolcheias 155 BPM", 2, pair(0.070, 0.027, 0.070, 155.0))
        assertEquals("semicolcheias 170 BPM", 2, pair(0.060, 0.028, 0.060, 170.0))
        assertEquals("colcheias abafadas 170 BPM (o F5 emendava)", 2, pair(0.150, 0.026, 0.150, 170.0))
        assertEquals("nota longa partida 250+250/70 ms (o F5 não emendava)", 1, pair(0.250, 0.070, 0.250, 140.0))
        assertEquals("baixo legato 200+200/60 ms (o F5 não emendava)", 1, pair(0.200, 0.060, 0.200, 140.0))
        // batida local pela grade (quadros a 48 kHz)
        val g = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0))
        assertEquals(0.5, TxGapStitch.beatAt(g)!!(10.0), 1e-6)
        assertTrue(TxGapStitch.isReattack(0.150, 0.026, 60.0 / 170))
        assertFalse(TxGapStitch.isReattack(0.250, 0.070, 60.0 / 140))
    }

    // V7.6: sextina/fusa e 6/8 (grade por colcheia OU por semínima pontuada) a 100/140/170 BPM, sem envoltória
    @Test
    fun gapStitchKeepsSextupletsThirtySecondsAndCompoundMeterReattacks() {
        val flat = FloatArray(40000) { 0.5f }
        // grade reta: passo de [step] semínimas por batida da grade (1 = 4/4 e 3/4; 0,5 = 6/8 por colcheia; 1,5 = 6/8 pontuada)
        fun grid(bpm: Double, step: Double, num: Int, den: Int): TxGrid {
            val beat = 60.0 / bpm * step
            val n = 400
            return TxGrid(DoubleArray(n) { it * beat * 48000.0 }, DoubleArray(n) { it * step }, num * 4.0 / den, bpm, num, den, false)
        }
        for (bpm in listOf(100.0, 140.0, 170.0)) {
            val q = 60.0 / bpm
            for ((meter, g) in listOf("4/4" to grid(bpm, 1.0, 4, 4), "3/4" to grid(bpm, 1.0, 3, 4),
                    "6/8 colcheia" to grid(bpm, 0.5, 6, 8), "6/8 pontuada" to grid(bpm, 1.5, 6, 8))) {
                val beatAt = TxGapStitch.beatAt(g)!!
                assertEquals("$meter $bpm: semínima", q, beatAt(10.0), 1e-9)
                for ((fig, frac) in listOf("fusa" to 0.125, "sextina" to 1.0 / 6.0, "semicolcheia" to 0.25, "colcheia" to 0.5)) {
                    for (r in listOf(0.6, 0.75, 0.9)) {
                        val ioi = frac * q
                        val d = r * ioi
                        val notes = listOf(n(10.0, 10.0 + d, 40), n(10.0 + ioi, 10.0 + ioi + d, 40))
                        assertEquals("$meter $bpm BPM $fig ${(r * 100).toInt()}%: re-ataque não emenda", 2,
                            TxGapStitch.apply(notes, flat, 0.01, beatAt).size)
                    }
                }
                if (bpm == 140.0) {
                    // os 2 casos que DEVEM emendar continuam emendando com qualquer jeito de contar o compasso
                    assertEquals("$meter nota longa partida", 1, TxGapStitch.apply(listOf(n(10.0, 10.25, 40), n(10.32, 10.57, 40)), flat, 0.01, beatAt).size)
                    assertEquals("$meter baixo legato", 1, TxGapStitch.apply(listOf(n(10.0, 10.2, 40), n(10.26, 10.46, 40)), flat, 0.01, beatAt).size)
                }
            }
        }
    }

    // V7.6: Baixo→Voz passa pela mesma trava do par no RMVPE (com e sem par) + janelas exatas
    @Test
    fun bassNotesClaimedByTheVoiceLeaveOnlyWithAMatchingRmvpeNote() {
        val bassProg = 1135 + 33
        val a = ArrayList<Int>().apply { add(tie) }
        for (i in 0 until 20) {
            val t = 0.4 * i
            a.addAll(listOf(shift(t), bassProg, on, pitch(52), shift(t + 0.3), bassProg, off, pitch(52)))
        }
        val claimed = (0 until 20).associate { TxRaw.movedKey(52, 0.4 * it) to Part.VOCALS.ordinal }
        fun bass(voice: List<TxNote>): Int {
            val mu = TxRaw.Mu(listOf(TxRaw.Chunk(0.0, -1.0, a.toIntArray())), false, emptySet(), false, emptyList(), emptyList(), claimed)
            val r = TxRaw("k", "e", "t", "a", TxGrid.straightJson(120.0, 4, 4, 48000.0), null, null,
                listOf(TxRaw.Slot(Part.BASS, true, emptyList()), TxRaw.Slot(Part.VOCALS, false, voice)), mu, null, null, null)
            return TxCalibPipeline.run(r, TxCalibSettings.RAW).parts.filter { it.first == Part.BASS }.sumOf { it.second.size }
        }
        assertEquals("com par: as 20 saem do baixo", 0, bass(listOf(n(0.0, 9.0, 52))))
        assertEquals("sem par (voz em outra altura): ficam no baixo", 20, bass(listOf(n(0.0, 9.0, 60))))
        // janelas: cobertura ≥ 50% com a nota de voz alargada ±50 ms
        val v = listOf(n(1.0, 1.2, 60))
        assertTrue(VoicePair.has(v, 1.0, 1.4, 61))                 // 0,25 de 0,4 s com a folga = 62%
        assertFalse(VoicePair.has(v, 1.0, 1.4, 62))                // 2 semitons
        assertFalse(VoicePair.has(v, 1.2, 1.6, 60))                // só 0,05 s de 0,4 s
        assertTrue(VoicePair.has(v, 1.21, 1.27, 60))               // nota curta logo depois: 40 de 60 ms dentro da folga de 50 ms
        assertFalse(VoicePair.has(emptyList(), 1.0, 1.4, 60))
    }

    // V7.6 (S25 A Vila 16 = Guitarra 10 + Baixo 6; WTLAD 13 = 5 + 8): costura contada por pista, como o Relabel a contou
    @Test
    fun stitchedHalvesAreCountedPerTrackSoTheEntryLineAddsUp() {
        fun k(program: Int, pitch: Int) = program.toLong() * 256 + pitch
        val relabel = mapOf(TxRaw.movedKey(52, 3.0) to Part.BASS.ordinal, TxRaw.movedKey(60, 4.0) to Part.VOCALS.ordinal)
        val mu = TxRaw.Mu(emptyList(), false, emptySet(), false, emptyList(), emptyList(), relabel)
        val at = listOf(k(29, 64) to 1.0, k(33, 40) to 2.0, k(29, 52) to 3.0, k(29, 60) to 4.0)
        // Guitarra→Baixo trocada pelo stem conta no Baixo; →Voz (fora do MuScriptor) fica na origem
        assertEquals(mapOf(Part.GUITAR to 2, Part.BASS to 2), TxCalibPipeline.stitchedByPart(at, mu, setOf(Part.GUITAR, Part.BASS)))
        val line = TxCalibPipeline.dropsLine(listOf("Guitarra" to 4214, "Baixo" to 1635), mapOf("Guitarra emendada na costura" to 10, "Baixo emendada na costura" to 6))
        assertTrue(line, line.contains("Guitarra emendada na costura 10") && line.contains("Baixo emendada na costura 6"))
    }

    // V7.6: aviso do piano vazio só no texto do relatório
    @Test
    fun emptyPianoStemSaysWhereTheKeyboardWent() {
        val minus76 = Math.pow(10.0, -76.0 / 20)
        val keys = KeysGate.silentLine(Part.KEYS, minus76)
        assertTrue(keys, keys.contains("-76 dBFS") && keys.endsWith(KeysGate.EMPTY_PIANO_HINT))
        assertFalse(KeysGate.silentLine(Part.GUITAR, minus76).contains("Outros"))
        assertTrue(mutableListOf<String>().also { KeysGate.reportOff(minus76, it) }.single().endsWith(KeysGate.EMPTY_PIANO_HINT))
    }

    // v7.8.5-1: no relatório de A Vila a dica do piano saía em "Teclado" e de novo em "Teclado (piano)"
    @Test
    fun emptyPianoHintAppearsOncePerReport() {
        val rms = Math.pow(10.0, -76.0 / 20)
        val report = mutableListOf(KeysGate.silentLine(Part.KEYS, rms))
        repeat(3) { KeysGate.reportOff(rms, report) }
        assertEquals("a explicação do portão entra uma vez", 2, report.size)
        assertEquals(1, report.count { KeysGate.EMPTY_PIANO_HINT in it })
        assertTrue(report[1].startsWith("Teclado (piano): stem vazio"))

        val semTeclado = mutableListOf<String>()
        repeat(2) { KeysGate.reportOff(rms, semTeclado) }
        assertEquals("sem a linha Teclado, a dica vem no portão", 1, semTeclado.count { KeysGate.EMPTY_PIANO_HINT in it })
        assertEquals(1, semTeclado.size)
    }
}
