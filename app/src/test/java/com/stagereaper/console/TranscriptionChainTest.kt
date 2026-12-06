package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * v6.6 — cadeia REAL da transcrição contra os gabaritos .mid (Creatures of the Night e Spring Yard Zone):
 * notas do MuScriptor/ADTOF/PESTO salvas da bancada → TxGrid → TxScoreBuilder → StudioMidiImport.toScore →
 * StudioFretResolver → ScoreSync (grade do grid.json, como a tela do Estúdio) → StudioMidi (eventos do synth no
 * tempo do VS). Mede o que o usuário OUVE: ataques e durações dos eventos do synth contra o gabarito.
 *
 * Trava as regressões de E1 (grade da transcrição ≠ grade da sincronia), E2 (afinação fixa apagando notas graves)
 * e E3 (legato de 1 tempo esticando notas e engolindo pausas). Os números aparecem no log do CI.
 */
class TranscriptionChainTest {
    class N(val s: Double, val e: Double, val k: Int)

    private fun text(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("transcription/$name")) { "fixture $name" }.readText()

    private fun csv(name: String): List<N> = text(name).lineSequence().filter { it.isNotBlank() }.map { l ->
        val p = l.split(',')
        if (p.size == 2) N(p[0].toDouble(), p[0].toDouble() + 0.1, p[1].toInt()) else N(p[0].toDouble(), p[1].toDouble(), p[2].toInt())
    }.toList()

    private fun tx(list: List<N>, vel: Int = 90) = list.map { StudioTranscriber.TxNote(it.s, it.e, it.k, vel) }

    private fun untrusted(json: String) = json.replace("\"rhythmicConfidenceHigh\":true", "\"rhythmicConfidenceHigh\":false")

    class Delivered(val parts: Map<StudioTranscriber.Part, List<N>>, val built: TxScoreBuilder.Built, val grid: TxGrid)

    /** Mesma sequência do app: transcrição → grid.json → sync points → MIDI do synth no tempo do VS. */
    private fun deliver(beatMapJson: String?, parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>,
                        legacyScreen: Boolean = false): Delivered {
        val grid = TxGrid.from(beatMapJson)
        val built = TxScoreBuilder.build("t", "a", grid, parts, null)
        if (legacyScreen) {
            // Até a v6.5: sem grid.json, mapa não confiável → um único sync point no Tempo 1, sem o barOffset
            val payload = BeatMapPayload.parse(beatMapJson)
            val sync = if (payload?.isTrusted == true) ScoreSync.BeatGrid.fromBeatMapJson(beatMapJson) else null
            ScoreSync.applySyncPoints(built.score, sync, if (sync == null) 0 else built.barOffset, 0, (payload?.downbeatSec ?: 0f) * 1000.0)
        } else {
            // StageScoreScreen: gridOverride (grid.json da transcrição) tem prioridade sobre o .beatmap do VS
            val sync = ScoreSync.BeatGrid.fromBeatMapJson(grid.json)
            ScoreSync.applySyncPoints(built.score, sync, built.barOffset, 0, 0.0)
        }
        val events = StudioMidi.build(built.score).events
        val chToPart = HashMap<Int, StudioTranscriber.Part>()
        val tracks = built.score.tracks
        for (i in 0 until tracks.length.toInt()) {
            val part = StudioTranscriber.Part.entries.firstOrNull { it.label == tracks[i].name } ?: continue
            chToPart[tracks[i].playbackInfo.primaryChannel.toInt()] = part
        }
        val order = events.frames.indices.sortedBy { events.frames[it] }
        val open = HashMap<Int, ArrayDeque<Double>>()
        val out = HashMap<StudioTranscriber.Part, MutableList<N>>()
        for (i in order) {
            val p = events.packed[i]
            val type = p ushr 24
            val ch = (p shr 16) and 0xFF
            val key = (p shr 8) and 0x7F
            val vel = p and 0x7F
            val t = events.frames[i] / 48000.0
            val id = ch * 128 + key
            if (type == 1 && vel > 0) open.getOrPut(id) { ArrayDeque() }.addLast(t)
            else if (type == 2 || (type == 1 && vel == 0)) {
                val st = open[id]?.removeFirstOrNull() ?: continue
                val part = chToPart[ch] ?: continue
                out.getOrPut(part) { ArrayList() }.add(N(st, t, key))
            }
        }
        return Delivered(out, built, grid)
    }

    /** F1 nota (posição ±1/8 de semínima na grade do .beatmap + altura) e fração de durações certas (±1/16). */
    private fun score(est: List<N>, gt: List<N>, g: TxGrid): Pair<Double, Double> {
        val e = est.map { Triple(g.quarterAt(it.s), g.quarterAt(it.e), it.k) }.sortedBy { it.first }
        val eq = e.map { it.first }.toDoubleArray()
        val used = BooleanArray(e.size)
        var tp = 0
        var durOk = 0
        for (x in gt) {
            val q = g.quarterAt(x.s)
            val gd = g.quarterAt(x.e) - q
            var a = java.util.Arrays.binarySearch(eq, q - 0.125).let { if (it < 0) -it - 1 else it }
            var best = -1
            while (a < e.size && eq[a] <= q + 0.125) {
                if (!used[a] && e[a].third == x.k && (best < 0 || abs(eq[a] - q) < abs(eq[best] - q))) best = a
                a++
            }
            if (best >= 0) {
                used[best] = true
                tp++
                if (abs((e[best].second - e[best].first) - gd) <= 0.25) durOk++
            }
        }
        val p = tp.toDouble() / maxOf(1, e.size)
        val r = tp.toDouble() / maxOf(1, gt.size)
        return (if (p + r > 0) 2 * p * r / (p + r) else 0.0) to durOk.toDouble() / maxOf(1, tp)
    }

    private fun kissParts() = listOf(
        StudioTranscriber.Part.GUITAR to tx(csv("kiss_guitar.csv")),
        StudioTranscriber.Part.BASS to tx(csv("kiss_bass.csv")),
        StudioTranscriber.Part.DRUMS to tx(csv("kiss_drums.csv"), 100)
    )

    private fun springParts() = listOf(
        StudioTranscriber.Part.BASS to tx(csv("spring_bass.csv")),
        StudioTranscriber.Part.DRUMS to tx(csv("spring_drums.csv"), 100),
        StudioTranscriber.Part.VOCALS to tx(csv("spring_vocals.csv"))
    )

    @Test
    fun kissDeliveredMatchesGroundTruth() {
        val map = text("kiss.beatmap.json")
        val d = deliver(map, kissParts())
        val g = TxGrid.from(map)
        assertTrue("grade do .beatmap carregada (org.json real no teste)", !g.fallback)
        val guitar = d.parts[StudioTranscriber.Part.GUITAR].orEmpty()
        val (gF1, gDur) = score(guitar, csv("kiss_gt_guitar.csv"), g)
        val (bF1, bDur) = score(d.parts[StudioTranscriber.Part.BASS].orEmpty(), csv("kiss_gt_bass.csv"), g)
        println("[v6.6] Kiss guitarra F1 %.3f dur %.3f notas %d · baixo F1 %.3f dur %.3f · barOffset %d"
            .format(gF1, gDur, guitar.size, bF1, bDur, d.built.barOffset))
        // E2: as 1718 notas do MuScriptor chegam ao synth (afinação padrão: 1653) — acordes tocam inteiros
        assertTrue("guitarra perdeu notas: ${guitar.size}", guitar.size >= 1700)
        assertTrue("guitarra F1 $gF1", gF1 >= 0.84)
        assertTrue("baixo F1 $bF1", bF1 >= 0.88)
        // E3: durações
        assertTrue("guitarra dur $gDur", gDur >= 0.90)
        assertTrue("baixo dur $bDur", bDur >= 0.92)
    }

    @Test
    fun springDeliveredMatchesGroundTruth() {
        val map = text("spring.beatmap.json")
        val d = deliver(map, springParts())
        val g = TxGrid.from(map)
        val (bF1, bDur) = score(d.parts[StudioTranscriber.Part.BASS].orEmpty(), csv("spring_gt_bass.csv"), g)
        val (vF1, vDur) = score(d.parts[StudioTranscriber.Part.VOCALS].orEmpty(), csv("spring_gt_vocals.csv"), g)
        println("[v6.6] Spring baixo F1 %.3f dur %.3f · melodia F1 %.3f dur %.3f".format(bF1, bDur, vF1, vDur))
        // E2: baixo de 5 cordas (Ré1/Ré#1 não sobem mais uma oitava)
        assertTrue("baixo F1 $bF1", bF1 >= 0.76)
        // E3: a melodia não dobra mais de duração (legato de 1 tempo: 0,725)
        assertTrue("melodia dur $vDur", vDur >= 0.85)
        assertTrue("baixo dur $bDur", bDur >= 0.83)
    }

    @Test
    fun untrustedBeatmapPlaysInTheSameGridAsTheNotes() {
        // E1: .beatmap não confiável — a tela não usa o mapa; a transcrição agora leva a própria grade (grid.json)
        class Case(val map: String, val parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>, val gt: String)
        for (c in listOf(Case(text("kiss.beatmap.json"), kissParts(), "kiss_gt_bass.csv"),
                         Case(text("spring.beatmap.json"), springParts(), "spring_gt_bass.csv"))) {
            val g = TxGrid.from(c.map)
            val gt = csv(c.gt)
            val bass = StudioTranscriber.Part.BASS
            val trusted = score(deliver(c.map, c.parts).parts[bass].orEmpty(), gt, g).first
            val d = deliver(untrusted(c.map), c.parts)
            assertNotNull("grid.json sempre gravado", d.grid.json)
            val now = score(d.parts[bass].orEmpty(), gt, g).first
            val before = score(deliver(untrusted(c.map), c.parts, legacyScreen = true).parts[bass].orEmpty(), gt, g).first
            println("[v6.6] E1 ${c.gt}: confiável %.3f · não confiável v6.5 %.3f → v6.6 %.3f".format(trusted, before, now))
            assertEquals(trusted, now, 0.005)
        }
    }

    @Test
    fun withoutBeatmapTheStraightGridIsAlsoTheSyncGrid() {
        // Sem .beatmap: grade fixa de 120 BPM; o synth toca exatamente onde as notas foram quantizadas
        val bass = csv("kiss_bass.csv")
        val d = deliver(null, listOf(StudioTranscriber.Part.BASS to tx(bass)))
        assertTrue(d.grid.fallback)
        assertNotNull(d.grid.json)
        val (f1, _) = score(d.parts[StudioTranscriber.Part.BASS].orEmpty(), bass, d.grid)
        println("[v6.6] sem .beatmap: notas entregues × notas transcritas F1 %.3f".format(f1))
        assertTrue("sem .beatmap F1 $f1", f1 >= 0.95)
    }

    @Test
    fun fallbackSyncPointHonorsBarOffset() {
        val order = listOf(ScoreSync.PlayedBar(0, 0, 0.0), ScoreSync.PlayedBar(1, 0, 4.0), ScoreSync.PlayedBar(2, 0, 8.0))
        val (b0, ms0) = ScoreSync.fallbackSyncPoint(order, 0, 4.0, 120.0, 1520.0)!!
        assertEquals(0, b0.masterBarIndex); assertEquals(1520.0, ms0, 1e-6)
        val (b1, ms1) = ScoreSync.fallbackSyncPoint(order, -1, 4.0, 120.0, 1520.0)!!
        assertEquals(1, b1.masterBarIndex); assertEquals(1520.0, ms1, 1e-6)
        val (b2, ms2) = ScoreSync.fallbackSyncPoint(order, 1, 4.0, 120.0, 1520.0)!!
        assertEquals(0, b2.masterBarIndex); assertEquals(3520.0, ms2, 1e-6)
    }

    @Test
    fun gridWithoutBarNumbersKeepsOneQuarterPerBeatAtTheEnd() {
        // E4: 10 batidas 4/4 sem barNumbers — antes as 2 últimas valiam 2 semínimas cada
        val json = TxGrid.straightJson(120.0, 4, 4, 0.0, count = 10)
        val g = ScoreSync.BeatGrid.fromBeatMapJson(json)!!
        for (k in 1 until 10) assertEquals(1.0, g.quarterPos[k] - g.quarterPos[k - 1], 1e-9)
    }

    @Test
    fun tabTuningFollowsTheLowestNote() {
        assertEquals(null, StudioTabTuning.guitarPreset(40))
        assertEquals(StudioTabTuning.DROP_D, StudioTabTuning.guitarPreset(38))
        assertEquals(StudioTabTuning.DROP_C, StudioTabTuning.guitarPreset(36))
        assertEquals(4, StudioTabTuning.bassStrings(28))
        assertEquals(5, StudioTabTuning.bassStrings(26))
        val dropC = StudioTabTuning.tuningFor(6, 36)!!
        assertEquals(36, dropC.tunings[dropC.tunings.length.toInt() - 1].toInt())
        assertEquals(5, StudioTabTuning.tuningFor(4, 23)!!.tunings.length.toInt())
    }

    @Test
    fun chordWithANoteBelowTheNeckKeepsItsOtherNotes() {
        // Afinação padrão (grave → agudo): Ré2 (38) abaixo da 6ª corda — antes sobrava só a nota mais aguda
        val standard = intArrayOf(40, 45, 50, 55, 59, 64)
        val f = StudioFretResolver.resolve(listOf(intArrayOf(38, 45, 57)), standard).single()
        assertTrue("notas no acorde: ${f.frets.count { it >= 0 }}", f.frets.count { it >= 0 } >= 3)
    }
}
