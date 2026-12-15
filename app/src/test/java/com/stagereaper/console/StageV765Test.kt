package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs

/**
 * v7.6.5 (sintético; nenhum áudio protegido): tela acesa durante a transcrição, corte preventivo do MuScriptor,
 * publicação atômica dos stems da transcrição e partitura/cursor/synth travados na grade validada do Palco
 * (Abandoned: intro rubato sem bateria + groove a 135 BPM).
 */
class StageV765Test {

    // ------------------------------------------------------------------ 1. tela acesa

    @Test
    fun screenStaysOnWithTelaOnOrWhileTranscribing() {
        // "Tela:ON" segura em qualquer aba, com ou sem trabalho pesado
        assertTrue(OledRules.keepScreenOn(userKeep = true, recordingVideo = false, jobRunning = false, playing = false, oled = false))
        assertTrue("Tela:ON durante a transcrição (antes a flag era solta)",
            OledRules.keepScreenOn(userKeep = true, recordingVideo = false, jobRunning = true, playing = false, oled = false))
        // transcrição em andamento segura mesmo com "Tela" desligada...
        assertTrue(OledRules.keepScreenOn(userKeep = false, recordingVideo = false, jobRunning = true, playing = false, oled = false))
        // ...e solta sozinha quando termina
        assertFalse(OledRules.keepScreenOn(userKeep = false, recordingVideo = false, jobRunning = false, playing = false, oled = false))
        assertTrue(OledRules.keepScreenOn(userKeep = false, recordingVideo = true, jobRunning = false, playing = false, oled = false))
        assertTrue(OledRules.keepScreenOn(userKeep = false, recordingVideo = false, jobRunning = false, playing = false, oled = true))
    }

    // ------------------------------------------------------------------ 2. stems da transcrição (atômico)

    @Test
    fun transcriptionStemsArePublishedOnlyWhenCompleteAndWithRoom() {
        val vs = 47L * 1024 * 1024                       // ~4 min de VS 48 kHz estéreo
        assertTrue(StemsPublish.hasRoom(2_000L * 1024 * 1024, vs, 6))
        assertFalse("sem folga: transcrição segue, sem stems de reprodução", StemsPublish.hasRoom(800L * 1024 * 1024, vs, 6))
        assertFalse(StemsPublish.hasRoom(10L shl 30, 0, 6))
        val full = 43_000_000L
        assertTrue(StemsPublish.complete(List(6) { full }))
        assertFalse("separação cortada no meio (um stem menor)", StemsPublish.complete(List(5) { full } + (full - 4096)))
        assertFalse("stem vazio", StemsPublish.complete(List(5) { full } + 0L))
        assertFalse(StemsPublish.complete(listOf(full)))
        assertFalse("tamanho fora do quadro estéreo s16", StemsPublish.complete(List(4) { full + 2 }))
    }

    // ------------------------------------------------------------------ 3. MuScriptor: corte preventivo

    private fun pianoBlock(notes: Int, program: Int = 0): IntArray {
        val out = ArrayList<Int>()
        out.add(MuVocab.PROGRAM0 + program)
        out.add(MuVocab.VELOCITY0 + 1)
        repeat(notes) { out.add(MuVocab.SHIFT0 + 10 * (it + 1)); out.add(MuVocab.PITCH0 + 60 + it % 12) }
        out.add(MuVocab.EOS)
        return out.toIntArray()
    }

    @Test
    fun muScriptorStopsAtHalfWhenNoRequestedPartAppears() {
        val wanted = setOf(Part.GUITAR, Part.BASS, Part.VOCALS)
        val total = MuEarlyCut.blocksOf(247 * 16_000)
        assertEquals(50, total)
        val cut = MuEarlyCut(wanted, total)
        var stoppedAt = -1
        try {
            for (b in 0 until total) cut.feed(if (b % 7 == 3) IntArray(0) else pianoBlock(12))
        } catch (s: MuEarlyCut.Stop) {
            stoppedAt = cut.blocks
            assertTrue(s.message!!.contains("0 notas para Guitarra"))
        }
        assertEquals("para na metade (25 de 50 blocos), não no fim", 25, stoppedAt)
        assertEquals(0, cut.hits)
    }

    @Test
    fun muScriptorKeepsRunningWhenARequestedPartShowsUp() {
        val wanted = setOf(Part.GUITAR, Part.BASS, Part.VOCALS)
        val cut = MuEarlyCut(wanted, 50)
        try {
            for (b in 0 until 50) cut.feed(if (b == 40) pianoBlock(3, program = 33) else pianoBlock(12))
            fail("baixo no bloco 41 não pode ser cortado antes")
        } catch (s: MuEarlyCut.Stop) {
            assertEquals(25, cut.blocks)   // metade sem nenhuma nota pedida: o corte vale (mesma regra)
        }
        val early = MuEarlyCut(wanted, 50)
        for (b in 0 until 50) early.feed(if (b == 2) pianoBlock(4, program = 26) else pianoBlock(12))   // guitarra no início
        assertEquals("qualquer nota de pista pedida desarma o corte", 50, early.blocks)
        assertTrue(early.hits > 0)
        // bateria pedida: golpes de bateria contam como pista pedida
        val drums = MuEarlyCut(setOf(Part.DRUMS), 10)
        for (b in 0 until 10) drums.feed(intArrayOf(MuVocab.DRUM0 + 36) + pianoBlock(20))
        assertEquals(10, drums.blocks)
        // regra pura
        assertFalse(MuEarlyCut.shouldStop(24, 50, 0, 1000))
        assertTrue(MuEarlyCut.shouldStop(25, 50, 0, 150))
        assertFalse("poucas notas: música calma, não corta", MuEarlyCut.shouldStop(25, 50, 0, 149))
        assertFalse(MuEarlyCut.shouldStop(49, 50, 1, 5000))
    }

    @Test
    fun guardTurnsTheStopIntoAnEmptyResultAndAReportLine() = runBlocking {
        val report = ArrayList<String>()
        val notes = MuEarlyCut.guard(report) { throw MuEarlyCut.Stop("MuScriptor interrompido em 25 de 50 blocos") }
        assertTrue(notes.isEmpty())
        assertEquals(listOf("MuScriptor interrompido em 25 de 50 blocos"), report)
        val ok = MuEarlyCut.guard(report) { listOf(MuNote(24, 52, 1.0, 1.5)) }
        assertEquals(1, ok.size)
    }

    // ------------------------------------------------------------------ 4/5. grade do Palco → partitura → cursor → synth

    private val bpm = 135.0
    private val p = 60.0 / bpm

    private fun palcoJson(engine: String? = "beat_this+adtof/v7.6.1", verified: Boolean = false, trusted: Boolean = true): String {
        val beats = DoubleArray(560) { 0.3 + it * p }
        return JSONObject().apply {
            put("version", BeatMapPayload.CURRENT_VERSION)
            put("sampleRate", 48000)
            put("primaryBpm", bpm)
            put("primaryTimeSigNumerator", 4)
            put("primaryTimeSigDenominator", 4)
            put("rhythmicConfidenceHigh", trusted)
            put("isUserVerified", verified)
            if (engine != null) put("gridEngine", engine)
            put("gridAnchorSample", (beats[0] * 48000).toLong())
            put("downbeatSample", (beats[0] * 48000).toLong())
            put("firstBeatSample", (beats[0] * 48000).toLong())
            put("beatFrames", JSONArray().apply { for (b in beats) put(Math.round(b * 48000.0).toDouble()) })
        }.toString()
    }

    @Test
    fun transcriptionLocksToThePalcoGrid() {
        assertTrue(TxGridSource.lockToPalco(palcoJson(), fallback = false))
        assertTrue("revisão manual do músico", TxGridSource.lockToPalco(palcoJson(engine = null, verified = true), false))
        assertFalse("mapa do analisador nativo: o Estúdio pode escolher o Beat This!", TxGridSource.lockToPalco(palcoJson(engine = null), false))
        assertFalse("grade sem confiança", TxGridSource.lockToPalco(palcoJson(trusted = false), false))
        assertFalse(TxGridSource.lockToPalco(palcoJson(), fallback = true))
        assertFalse(TxGridSource.lockToPalco(null, false))
    }

    /** Intro rubato só de piano (0–140 s, sem bateria) + groove com bateria a 135: notas em segundos do VS. */
    private fun abandonedLike(): List<Pair<Part, List<TxNote>>> {
        val piano = ArrayList<TxNote>()
        var t = 0.9
        var i = 0
        while (t < 140.0) {
            piano.add(TxNote(t, t + 0.35, 48 + (i * 5) % 24, 80))
            t += 0.31 + 0.47 * ((i * 37) % 11) / 10.0     // rubato: 0,31–0,78 s sem pulso fixo
            i++
        }
        val drums = ArrayList<TxNote>()
        var k = 0
        while (0.3 + k * p < 225.0) {
            val b = 0.3 + k * p
            if (b >= 140.0) drums.add(TxNote(b, b + 0.1, if (k % 2 == 0) 36 else 38, 100))
            if (b >= 140.0) piano.add(TxNote(b, b + p * 0.9, 60 + k % 7, 80))
            k++
        }
        return listOf(Part.KEYS to piano, Part.DRUMS to drums)
    }

    @Test
    fun scoreCursorAndSynthFollowThePalcoGridWithoutRubatoDistortion() {
        val json = palcoJson()
        val report = ArrayList<String>()
        val parts = abandonedLike()
        val grid = StudioTranscriber.finalizeGrid(TxGrid.from(json), parts[1].second, report)
        assertTrue("Tempo 1 do Palco não é movido de novo: $report", report.none { it.startsWith("Compasso: Tempo 1 movido") })
        val built = TxScoreBuilder.build("t", "a", grid, parts, null)
        val mbs = built.score.masterBars
        // compassos sem andamentos absurdos: todos a 135 (antes 151,9 / 214,3 / 266,7 … na intro)
        for (i in 0 until mbs.length.toInt()) {
            val autos = mbs[i].tempoAutomations
            for (a in 0 until autos.length.toInt()) assertEquals("compasso ${i + 1}", bpm, autos[a].value, 0.1)
        }
        // cursor: cada compasso começa numa batida da grade do Palco (sem deslocamento acumulado até o fim)
        val bg = ScoreSync.BeatGrid.fromBeatMapJson(grid.json)!!
        ScoreSync.applySyncPoints(built.score, bg, built.barOffset, 0, 0.0)
        var checked = 0
        for (i in 0 until mbs.length.toInt()) {
            val sp = mbs[i].syncPoints ?: continue
            if (sp.length <= 0.0) continue
            val ms = sp[0].syncPointValue!!.millisecondOffset
            val beatsFromStart = (ms / 1000.0 - 0.3) / p
            assertEquals("compasso ${i + 1} no Tempo 1 de uma batida", Math.round(beatsFromStart).toDouble(), beatsFromStart, 0.002)
            checked++
        }
        assertTrue(checked > 100)
        // synth: cada nota tocada na hora do áudio (quantização ≤ meia semicolcheia a 135 ≈ 56 ms), intro e groove
        val onsets = parts.flatMap { pr -> pr.second.map { it.start } }.sorted().toDoubleArray()
        val ev = StudioMidi.build(built.score).events
        var worst = 0.0
        var n = 0
        for (i in ev.frames.indices) {
            val pk = ev.packed[i]
            if (pk ushr 24 != 1 || (pk and 0x7F) == 0) continue
            val t = ev.frames[i] / 48000.0
            var lo = 0
            var hi = onsets.size - 1
            while (hi - lo > 1) { val mid = (lo + hi) ushr 1; if (onsets[mid] <= t) lo = mid else hi = mid }
            worst = maxOf(worst, minOf(abs(onsets[lo] - t), abs(onsets[hi] - t)))
            n++
        }
        assertTrue(n > 300)
        assertTrue("pior distância synth × áudio: ${worst * 1000} ms", worst <= 0.060)
    }

    @Test
    fun fineOffsetMovesCursorAndSynthTogether() {
        val json = palcoJson()
        val parts = abandonedLike()
        val grid = TxGrid.from(json)
        val bg = ScoreSync.BeatGrid.fromBeatMapJson(grid.json)!!
        val a = TxScoreBuilder.build("t", "a", grid, parts, null)
        ScoreSync.applySyncPoints(a.score, bg, a.barOffset, 0, 0.0)
        val e0 = StudioMidi.build(a.score).events
        val b = TxScoreBuilder.build("t", "a", grid, parts, null)
        ScoreSync.applySyncPoints(b.score, bg, b.barOffset, 40, 0.0)
        val e1 = StudioMidi.build(b.score).events
        assertEquals(e0.frames.size, e1.frames.size)
        for (i in e0.frames.indices) assertEquals(e0.frames[i] + 0.040 * 48000.0, e1.frames[i], 1.0)
        val c0 = a.score.masterBars[10].syncPoints!![0].syncPointValue!!.millisecondOffset
        val c1 = b.score.masterBars[10].syncPoints!![0].syncPointValue!!.millisecondOffset
        assertEquals("cursor anda junto com o synth", c0 + 40.0, c1, 1e-6)
    }
}
