package com.stagereaper.console

import alphaTab.model.Clef
import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.FloatBuffer
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.sin

/**
 * v7.6.8 (sintético; nenhum áudio/MIDI protegido): rótulo do MuScriptor pelo stem HD (A), centro/lados da grade
 * carimbados pelo VS (B), grade do Palco em cache / intro sem bateria na régua do groove (C), mapa de andamento à prova
 * de rubato (D), teclado em pauta dupla (E), limpeza do teclado (F) e diagnóstico mel + tokens (G).
 */
class StageV768Test {

    // ------------------------------------------------------------------ A. rótulo pelo stem

    private fun sine(hz: Double, sec: Double, amp: Float = 0.5f, sr: Int = 22050): FloatBuffer {
        val n = (sec * sr).toInt()
        return FloatBuffer.wrap(FloatArray(n) { (amp * sin(2 * PI * hz * it / sr)).toFloat() })
    }

    private fun silence(sec: Double, sr: Int = 22050): FloatBuffer = FloatBuffer.wrap(FloatArray((sec * sr).toInt()))

    @Test
    fun goertzelEnergySeesTheFundamentalAndSecondHarmonic() {
        val a2 = MuRelabel.midiHz(45)                               // 110 Hz
        assertEquals(110.0, a2, 1e-9)
        val tone = sine(a2, 2.0)
        val onPitch = MuRelabel.energy(tone, 45, 0.5, 1.0)
        val offPitch = MuRelabel.energy(tone, 52, 0.5, 1.0)        // E3: nada em 164,8/329,6 Hz
        assertTrue("energia na altura certa ($onPitch) ≫ fora dela ($offPitch)", onPitch > 50 * offPitch)
        // 2º harmônico conta: nota uma oitava abaixo (55 Hz) ainda vê o 110 Hz como harmônico
        assertTrue(MuRelabel.energy(tone, 33, 0.5, 1.0) > 10 * offPitch)
        assertEquals(0.0, MuRelabel.energy(silence(2.0), 45, 0.5, 1.0), 1e-9)
        assertEquals("sem áudio suficiente no fim do stem", 0.0, MuRelabel.energy(tone, 45, 1.99, 2.5), 0.0)
    }

    @Test
    fun theDominantStemTakesTheNoteOnlyWithMarginAndRange() {
        val e = mapOf(Part.BASS to 10.0, Part.KEYS to 5.0, Part.GUITAR to 1.0, Part.VOCALS to 0.5, Part.OTHER to 0.2)
        assertEquals(Part.BASS, MuRelabel.choose(e, Part.KEYS, 40))
        assertEquals("1,2× não basta (dominância 1,3×)", Part.KEYS,
            MuRelabel.choose(e + (Part.KEYS to 8.4), Part.KEYS, 40))
        assertEquals("acima de 1,3× troca", Part.BASS, MuRelabel.choose(e + (Part.KEYS to 7.6), Part.KEYS, 40))
        assertEquals("fora da extensão do baixo: rótulo do modelo fica", Part.KEYS, MuRelabel.choose(e, Part.KEYS, 80))
        assertEquals("'outros' dominante não vira pista", Part.GUITAR, MuRelabel.choose(e + (Part.OTHER to 99.0), Part.GUITAR, 50))
        assertEquals("tudo mudo", Part.VOCALS, MuRelabel.choose(e.mapValues { 0.0 }, Part.VOCALS, 60))
    }

    @Test
    fun pianoLabelledNotesMoveToTheStemThatPlaysThem() {
        val sec = 4.0
        val stems = MuRelabel.Stems(mapOf(
            Part.BASS to sine(MuRelabel.midiHz(40), sec),          // baixo em E2
            Part.GUITAR to silence(sec),
            Part.VOCALS to sine(MuRelabel.midiHz(69), sec, 0.3f),   // voz em A4
            Part.KEYS to sine(MuRelabel.midiHz(60), sec, 0.2f),     // piano em C4
            Part.OTHER to silence(sec)
        ))
        // tudo rotulado como piano pelo modelo (programa 0) + 1 bateria
        val notes = listOf(MuNote(0, 40, 0.5, 1.0), MuNote(0, 69, 1.0, 1.5), MuNote(0, 60, 1.5, 2.0),
            MuNote(MuVocab.DRUM_PROGRAM, 36, 0.5, 0.5))
        val parts = setOf(Part.BASS, Part.VOCALS, Part.KEYS, Part.DRUMS, Part.GUITAR)
        val a = MuRelabel.assign(notes, hasVoice = false, parts = parts, stems = stems)
        assertEquals(listOf(40), a.notes[Part.BASS]?.map { it.key })
        assertEquals(listOf(69), a.notes[Part.VOCALS]?.map { it.key })
        assertEquals(listOf(60), a.notes[Part.KEYS]?.map { it.key })
        assertEquals(1, a.notes[Part.DRUMS]?.size)
        assertEquals(mapOf("Teclado→Baixo" to 1, "Teclado→Voz (melodia)" to 1), a.moved)
        assertNotNull(a.report())
        // pista fora da transcrição: a nota fica no rótulo do modelo
        val noBass = MuRelabel.assign(notes, false, setOf(Part.KEYS, Part.VOCALS), stems)
        assertEquals(listOf(40, 60), noBass.notes[Part.KEYS]?.map { it.key }?.sorted())
        // V7.5 (S25 G2): …mas a troca fica marcada para o pós-processamento tirar se o Baixo vier de outro motor
        assertEquals(Part.BASS.ordinal, noBass.relabel[TxRaw.movedKey(40, 0.5)])
        // sem stems HD: exatamente o mapeamento antigo (programa GM + extensão)
        val plain = MuRelabel.assign(notes, false, parts, null)
        assertEquals(3, plain.notes[Part.KEYS]?.size)
        assertNull(plain.report())
    }

    @Test
    fun stemsOpenFromTheHdFolderOrNotAtAll() {
        val dir = Files.createTempDirectory("hd").toFile()
        try {
            assertNull(MuRelabel.Stems.open(dir))
            for ((name, _) in MuRelabel.STEMS) File(dir, "$name.f32").writeBytes(ByteArray(4096))
            val s = MuRelabel.Stems.open(dir)
            assertNotNull(s)
            assertEquals(1024, s!!.buffers.getValue(Part.BASS).limit())
        } finally { dir.deleteRecursively() }
    }

    // ------------------------------------------------------------------ B. centro/lados carimbados

    @Test
    fun gridMidSideAreStampedByTheVs() {
        val dir = Files.createTempDirectory("tx").toFile()
        try {
            val vs = File(dir, "a.pcm").apply { writeBytes(ByteArray(400)) }
            val mid1 = TxDerived.gridMid(dir, vs.absolutePath)
            val side1 = TxDerived.gridSide(dir, vs.absolutePath)
            assertTrue(TxDerived.ensure(mid1) { File(it).writeBytes(ByteArray(8)); side1.writeBytes(ByteArray(8)); true })
            File(dir, "mid.f32").writeBytes(ByteArray(8))           // legado sem carimbo
            vs.writeBytes(ByteArray(800))                           // VS trocado
            val mid2 = TxDerived.gridMid(dir, vs.absolutePath)
            val side2 = TxDerived.gridSide(dir, vs.absolutePath)
            assertNotEquals(mid1.name, mid2.name)
            var wrote = false
            assertTrue(TxDerived.ensure(mid2) { File(it).writeBytes(ByteArray(8)); side2.writeBytes(ByteArray(8)); wrote = true; true })
            assertTrue("VS novo = centro reescrito", wrote)
            TxDerived.prune(side2)
            assertFalse("centro do VS antigo apagado", mid1.exists())
            assertFalse("lados do VS antigo apagados", side1.exists())
            assertTrue(mid2.isFile && side2.isFile)
            wrote = false
            assertTrue(TxDerived.ensure(mid2) { wrote = true; true })
            assertFalse("mesmo VS: reaproveitado", wrote)
        } finally { dir.deleteRecursively() }
    }

    // ------------------------------------------------------------------ C. grade do Palco / intro na régua

    private fun beatJson(beats: DoubleArray, bpm: Double, engine: String? = null, trusted: Boolean = true, downIdx: Int = 0): String =
        JSONObject().apply {
            put("version", BeatMapPayload.CURRENT_VERSION)
            put("sampleRate", 48000)
            put("primaryBpm", bpm)
            put("primaryTimeSigNumerator", 4)
            put("primaryTimeSigDenominator", 4)
            put("rhythmicConfidenceHigh", trusted)
            if (engine != null) put("gridEngine", engine)
            put("gridAnchorSample", (beats[0] * 48000).toLong())
            put("downbeatSample", (beats[downIdx] * 48000).toLong())
            put("firstBeatSample", (beats[downIdx] * 48000).toLong())
            put("beatFrames", JSONArray().apply { for (b in beats) put(Math.round(b * 48000.0).toDouble()) })
        }.toString()

    private val p = 60.0 / 135.0

    /** 32 batidas de intro rubato (sem bateria) seguidas de 200 batidas retas a 135 BPM. */
    private fun rubatoBeats(): Pair<DoubleArray, Double> {
        val out = ArrayList<Double>()
        var t = 0.4
        for (i in 0 until 32) { out.add(t); t += p * (0.6 + 0.8 * ((i * 37) % 11) / 10.0) }
        val entry = t
        for (i in 0 until 200) out.add(entry + i * p)
        return out.toDoubleArray() to entry
    }

    @Test
    fun theCachedUnifiedPalcoGridIsUsedWhenTheTrackMapIsNotLocked() {
        val straight = DoubleArray(300) { 0.3 + it * p }
        val unified = beatJson(straight, 135.0, engine = StageGridCache.ENGINE_PREFIX + "/v7.6.3")
        val native = beatJson(straight, 135.0)
        assertEquals("mapa da faixa já travado: ele mesmo", unified, TxGridSource.palcoGrid(unified, false, null))
        assertEquals("mapa nativo + cache unificado do VS: o cache", unified, TxGridSource.palcoGrid(native, false, unified))
        assertEquals(unified, TxGridSource.palcoGrid(null, true, unified))
        assertNull("sem cache: o Estúdio escolhe", TxGridSource.palcoGrid(native, false, null))
        assertNull("cache sem confiança", TxGridSource.palcoGrid(native, false,
            beatJson(straight, 135.0, engine = StageGridCache.ENGINE_PREFIX + "/v7.6.3", trusted = false)))
    }

    @Test
    fun drumEntryIsTheFirstDenseRunOfHits() {
        val sparse = doubleArrayOf(1.0, 5.0, 9.0)                     // 3 batidas soltas na intro
        val groove = DoubleArray(40) { 20.0 + it * p }
        assertEquals(20.0, TxGridSource.drumEntry(sparse + groove)!!, 1e-9)
        assertNull(TxGridSource.drumEntry(sparse))
    }

    @Test
    fun theDrumlessIntroGetsTheGrooveRulerProjectedBackwards() {
        val (beats, entry) = rubatoBeats()
        val (fixed, n) = TxGridSource.straightenIntro(beats, entry)
        assertEquals(32, n)
        assertEquals(beats.size, fixed.size)
        for (k in 1 until fixed.size) assertEquals("batida $k", p, fixed[k] - fixed[k - 1], 1e-6)
        assertEquals("o groove não se move", beats[40], fixed[40], 1e-12)
        // intro curta demais ou sem régua depois: nada muda
        assertEquals(0, TxGridSource.straightenIntro(beats, beats[2]).second)
        assertEquals(0, TxGridSource.straightenIntro(beats.copyOf(40), entry).second)
        // intro projetada antes de 0 s perde as batidas negativas
        val early = DoubleArray(10) { 0.05 + it * 0.1 } + DoubleArray(40) { 1.05 + it * p }
        val (cut, m) = TxGridSource.straightenIntro(early, 1.05)
        assertTrue(cut.all { it >= 0.0 })
        assertEquals(cut.size - 40, m)
    }

    @Test
    fun neuralJsonStraightensTheIntroAndKeepsTempoOneOnTheSameBeat() {
        val (beats, entry) = rubatoBeats()
        val json = beatJson(beats, 135.0, downIdx = 4)
        val onsets = DoubleArray(150) { entry + it * p }
        val report = ArrayList<String>()
        val out = TxGridSource.neuralJson(json, stable = true, onsets = onsets, report = report)
        assertNotEquals(json, out)
        assertEquals(1, report.size)
        val o = JSONObject(out)
        val frames = o.getJSONArray("beatFrames")
        assertEquals(beats.size, frames.length())
        val down = o.getLong("downbeatSample").toDouble()
        assertEquals("Tempo 1 continua na 5ª batida", frames.getDouble(4), down, 1.0)
        val grid = TxGrid.from(out)
        val tempos = TxMeterSections.tempoMap(grid, 0.0, grid.quarterPos.last() - 8.0, 960)
        assertEquals("intro e groove no mesmo andamento: ${tempos}", 1, tempos.size)
        assertEquals(135.0, tempos[0].second, 0.2)
        // grade instável ou sem bateria isolada: JSON intocado
        assertEquals(json, TxGridSource.neuralJson(json, stable = false, onsets = onsets, report = report))
        assertEquals(json, TxGridSource.neuralJson(json, stable = true, onsets = null, report = report))
    }

    // ------------------------------------------------------------------ D. andamento à prova de rubato

    @Test
    fun tempoMapNeverWritesAbsurdOrOneBarTempos() {
        val (beats, entry) = rubatoBeats()
        val grid = TxGrid.from(beatJson(beats, 135.0))
        val end = grid.quarterPos.last() - 8.0
        val loose = TxMeterSections.tempoMap(grid, 0.0, end, 960)
        assertTrue("nada fora de 0,5×–2× do BPM da grade: $loose", loose.all { it.second in 67.5..270.0 })
        val held = TxMeterSections.tempoMap(grid, 0.0, end, 960, holdUntilSec = entry)
        assertEquals("intro sem bateria segura o BPM da grade: $held", 1, held.size)
        assertEquals(135.0, held[0].second, 0.2)
    }

    @Test
    fun onlySustainedChangesOfThreePercentBecomeTempoMarks() {
        fun emit(vararg b: Double) = TxMeterSections.emitTempos(b.indices.map { it.toDouble() }, b.toList(), 120.0) { it.toLong() }
        assertEquals(listOf(0L to 120.0), emit(120.0, 120.0, 150.0, 120.0, 120.0))   // 1 compasso solto
        assertEquals(listOf(0L to 120.0), emit(120.0, 122.0, 121.5, 122.0))        // < 3%
        assertEquals(listOf(0L to 120.0, 2L to 130.0), emit(120.0, 120.0, 130.0, 130.0, 130.0))
        assertEquals("último compasso sozinho não muda", listOf(0L to 120.0), emit(120.0, 120.0, 140.0))
        assertEquals(120.0, TxMeterSections.barBpm(400.0, 120.0, false), 0.0)
        assertEquals(120.0, TxMeterSections.barBpm(55.0, 120.0, false), 0.0)
        assertEquals(120.0, TxMeterSections.barBpm(150.0, 120.0, true), 0.0)
        assertEquals(150.0, TxMeterSections.barBpm(150.04, 120.0, false), 0.0)
    }

    // ------------------------------------------------------------------ E. pauta dupla

    private fun keysScore(keys: List<Int>, program: Int = 0): alphaTab.model.Score {
        val notes = keys.mapIndexed { i, k -> StudioMidiImport.MidiNote(i * 480L, i * 480L + 400, k, 90, 0, 0) }
        val parsed = StudioMidiImport.Parsed(960, notes, listOf(0L to 120.0), listOf(Triple(0L, 4, 4)),
            mapOf(0 to "Teclado"), mapOf((0 to 0) to program))
        return StudioMidiImport.toScore(parsed, "t", "a", legatoSlots = 1, tuplets = true)
    }

    private fun pitchesOf(staff: alphaTab.model.Staff): List<Int> {
        val out = ArrayList<Int>()
        for (b in 0 until staff.bars.length.toInt()) {
            val v = staff.bars[b].voices[0]
            for (i in 0 until v.beats.length.toInt()) {
                val ns = v.beats[i].notes
                for (j in 0 until ns.length.toInt()) if (!ns[j].isTieDestination) out.add(ns[j].realValue.toInt())
            }
        }
        return out
    }

    @Test
    fun keysBecomeAGrandStaffSplitAtMiddleC() {
        val score = keysScore(listOf(72, 48, 60, 59, 76, 36, 67, 43))
        val track = score.tracks[0]
        assertEquals(2, track.staves.length.toInt())
        val treble = track.staves[0]
        val bass = track.staves[1]
        assertFalse(treble.showTablature)
        assertEquals(Clef.G2, treble.bars[0].clef)
        assertEquals(Clef.F4, bass.bars[0].clef)
        assertEquals(treble.bars.length.toInt(), bass.bars.length.toInt())
        assertEquals(listOf(60, 67, 72, 76), pitchesOf(treble).sorted())
        assertEquals(listOf(36, 43, 48, 59), pitchesOf(bass).sorted())
        // só mão direita (ou outro programa): uma pauta só, como antes
        assertEquals(1, keysScore(listOf(72, 64, 60)).tracks[0].staves.length.toInt())
        assertEquals(1, keysScore(listOf(72, 48), program = 48).tracks[0].staves.length.toInt())
        assertEquals(60, KeysStaff.SPLIT)
        assertNull(KeysStaff.split(emptyList()))
    }

    @Test
    fun aTranscribedKeysPartIsEngravedOnTwoStavesAndStillPlaysEveryNote() {
        val grid = TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 0.0))
        val keys = (0 until 16).map { TxNote(it * 0.5, it * 0.5 + 0.4, if (it % 2 == 0) 72 else 45, 80) }
        val built = TxScoreBuilder.build("t", "a", grid, listOf(Part.KEYS to keys), null)
        val t = built.score.tracks[0]
        assertEquals(2, t.staves.length.toInt())
        assertEquals(8, pitchesOf(t.staves[0]).size)
        assertEquals(8, pitchesOf(t.staves[1]).size)
    }

    // ------------------------------------------------------------------ F. limpeza do teclado

    @Test
    fun keysCleanupMergesChordsAndDropsShortWeakPedalHarmonics() {
        val notes = listOf(
            TxNote(1.000, 1.8, 60, 80), TxNote(1.020, 1.8, 64, 80), TxNote(1.034, 1.8, 67, 80),   // acorde espalhado
            TxNote(1.300, 1.33, 79, 30),                                                         // harmônico do pedal
            TxNote(1.500, 1.53, 72, 90),                                                         // curta mas forte: fica
            TxNote(2.000, 2.5, 55, 40), TxNote(2.050, 2.5, 59, 40)                               // 50 ms: ataques separados
        )
        val out = KeysClean.apply(notes)
        assertEquals(6, out.size)
        assertTrue(out.none { it.key == 79 })
        assertEquals(listOf(1.0, 1.0, 1.0), out.filter { it.key in setOf(60, 64, 67) }.map { it.start })
        assertEquals(2.05, out.first { it.key == 59 }.start, 1e-12)
        assertEquals(1.53, out.first { it.key == 72 }.end, 1e-12)
        assertTrue(KeysClean.apply(emptyList()).isEmpty())
        assertEquals(20.0, KeysClean.drumEntry(listOf(Part.DRUMS to (0 until 30).map { TxNote(20.0 + it * p, 20.1 + it * p, 36, 100) }))!!, 1e-9)
        assertNull(KeysClean.drumEntry(listOf(Part.KEYS to notes)))
    }

    // ------------------------------------------------------------------ G. diagnóstico mel + tokens

    @Test
    fun diagLineCarriesMelChecksumAndFirst32Tokens() {
        val mel = FloatArray(512) { (it % 17) * 0.1f - 0.5f }
        val tokens = IntArray(50) { 1004 + it }
        val line = MuDiag.line(15.0, mel, tokens)
        assertTrue(line, line.startsWith(MuDiag.PREFIX))
        assertTrue(line, line.contains("bloco 15 s"))
        assertTrue(line, line.contains(String.format("crc32 %08x", MuDiag.checksum(mel))))
        assertTrue(line, line.contains("50 tokens, 1os 32: " + (1004 until 1036).joinToString(" ")))
        assertFalse(line, line.contains(" 1036"))
        assertEquals(MuDiag.checksum(mel), MuDiag.checksum(mel.copyOf()))
        val other = mel.copyOf().also { it[100] = it[100] + 1e-6f }
        assertNotEquals("um bit no mel muda o crc", MuDiag.checksum(mel), MuDiag.checksum(other))
        assertTrue(MuDiag.line(0.0, FloatArray(0), IntArray(0)).contains("0 tokens"))
    }

    /** Senoide (amplitude 0,3) só nos trechos dados; silêncio no resto. */
    private fun pieces(sec: Double, vararg spans: Pair<Pair<Double, Double>, Double>, sr: Int = 22050): FloatBuffer {
        val x = FloatArray((sec * sr).toInt())
        for ((range, hz) in spans) for (i in (range.first * sr).toInt() until (range.second * sr).toInt())
            x[i] += (0.3 * kotlin.math.sin(2 * Math.PI * hz * i / sr)).toFloat()
        return FloatBuffer.wrap(x)
    }

    // V7.6 (S25 WTLAD): Guitarra→Baixo com travas de dobra (±60 ms, mesma classe) e de nota grave de acorde (±30 ms)
    @Test
    fun guitarNotesDoubledByTheBassOrRootingAChordStayOnGuitar() {
        val sec = 5.0
        val stems = MuRelabel.Stems(mapOf(
            Part.BASS to sine(MuRelabel.midiHz(40), sec),             // baixo dobrando o riff em E2
            Part.GUITAR to pieces(sec, 1.3 to 2.2 to MuRelabel.midiHz(47), 3.3 to 4.2 to MuRelabel.midiHz(64)), // B2 no acorde, E4 depois
            Part.VOCALS to silence(sec), Part.KEYS to silence(sec), Part.OTHER to silence(sec)
        ))
        val notes = listOf(
            MuNote(29, 40, 0.50, 1.0), MuNote(33, 28, 0.55, 1.0),      // dobra: o MuScriptor já tem baixo (E1) no ataque
            MuNote(29, 40, 1.50, 2.0), MuNote(29, 47, 1.52, 2.0),      // power chord E5: E2 é a nota grave
            MuNote(29, 40, 2.50, 3.0),                                 // guitarra sozinha em E2 com o baixo soando: vai
            MuNote(33, 64, 3.50, 4.0)                                  // Baixo→Guitarra continua valendo
        )
        val parts = setOf(Part.BASS, Part.GUITAR)
        val a = MuRelabel.assign(notes, hasVoice = false, parts = parts, stems = stems)
        assertEquals(mapOf("Guitarra→Baixo" to 1, "Baixo→Guitarra" to 1), a.moved)
        assertEquals(mapOf("dobra do baixo" to 1, "nota grave de acorde" to 1), a.kept)
        assertEquals(listOf(40, 40, 47, 64), a.notes[Part.GUITAR]?.map { it.key }?.sorted())
        assertEquals(listOf(28, 40), a.notes[Part.BASS]?.map { it.key }?.sorted())
        assertTrue(a.report()!!.contains("ficaram na Guitarra"))
        // janelas exatas
        val bass = MuRelabel.Attacks.ofPairs(listOf(1.0 to 28))
        val none = MuRelabel.Attacks.ofPairs(emptyList())
        assertEquals("dobra do baixo", MuRelabel.bassGuard(1.059, 40, bass, none))
        assertNull("61 ms: outro ataque", MuRelabel.bassGuard(1.061, 40, bass, none))
        assertNull("outra classe de altura", MuRelabel.bassGuard(1.0, 41, bass, none))
        val gtr = MuRelabel.Attacks.ofPairs(listOf(2.0 to 47, 2.0 to 40))
        assertEquals("nota grave de acorde", MuRelabel.bassGuard(2.029, 40, none, gtr))
        assertNull("31 ms: não é o mesmo acorde", MuRelabel.bassGuard(2.031, 40, none, gtr))
        assertNull("a nota de cima do acorde não é a grave", MuRelabel.bassGuard(2.0, 47, none, gtr))
    }
}
