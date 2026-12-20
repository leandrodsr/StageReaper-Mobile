package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * V7.5 (S25 F2): When The Lights Are Down — 169,995 BPM, Tempo 1 em 0,379 s, 4/4, 155 c. no mapa, VS 3:41.493.
 * Mede, pela mesma cadeia do app (transcrição → GP salvo → sync points → tabela de compassos do synth), o compasso
 * de 0:28 e de onde vêm os compassos a mais da partitura.
 */
class StageS25BarsTest {
    private val json = TxGrid.straightJson(169.995, 4, 4, 0.379 * 48000.0, count = 620)
    private val grid = TxGrid.from(json)
    // uma nota a cada 0,17 s de 0,10 s até o fim do VS (o baixo/guitarra soam até 3:41)
    private val notes = (0 until 1400).map { i -> 0.10 + i * 0.17 }.filter { it + 0.15 < 221.45 }
        .map { StudioTranscriber.TxNote(it, it + 0.15, 40, 90) }

    private fun chain(): Pair<TxScoreBuilder.Built, List<StudioMidi.BarTime>> {
        val built = TxScoreBuilder.build("t", "a", grid, listOf(StudioTranscriber.Part.BASS to notes), null)
        val parsed = ScoreStorage.parseScore(StudioEditor.exportGp(built.score))      // = ScoreStorage.saveTranscription
        assertFalse("anacruse marcada no GP somaria o barOffset 2×", parsed.masterBars[0].isAnacrusis)
        ScoreSync.applySyncPoints(parsed, ScoreSync.BeatGrid.fromBeatMapJson(grid.json), built.barOffset, 0, 0.0)
        return built to StudioMidi.build(parsed).bars
    }

    private fun barAt(bars: List<StudioMidi.BarTime>, sec: Double) = bars.last { it.startMs <= sec * 1000.0 + 1.0 }

    @Test
    fun scoreBarsAndFooterAt0m28MatchTheVsMap() {
        val (built, bars) = chain()
        val first = bars.first()
        println("[S25 F2] barOffset ${built.barOffset} · compassos ${built.bars} · 1º compasso em ${first.startMs} ms · " +
            "c. em 28,0 s: ${barAt(bars, 28.0).number} · em 28,7 s: ${barAt(bars, 28.7).number}")
        assertEquals(-1, built.barOffset)
        assertEquals(20, StudioCategories.gridBarNumber(barAt(bars, 28.0).number, built.barOffset))
        assertEquals(21, StudioCategories.gridBarNumber(barAt(bars, 28.7).number, built.barOffset))
        assertEquals(62, StudioCategories.gridBarNumber(barAt(bars, 87.0).number, built.barOffset))
        // rodapé pelo mapa do VS (mesma conta do Palco)
        val map = BeatgridOps.grid(json)
        assertEquals(20, StudioCategories.footerBar(map, 28.0f, 99, 0))
        assertEquals(21, StudioCategories.footerBar(map, 28.7f, 99, 0))
        assertEquals(155, barProgress(map, 220f)!!.second)
    }

    @Test
    fun the158BarsAre1Pickup155MapBarsAnd2BarsOfNotesAfterTheMapEnds() {
        val (built, bars) = chain()
        val mapEndSec = 0.379 + 620 * 60.0 / 169.995              // último compasso do mapa termina em 219,20 s
        val beforeMap = bars.count { it.endMs <= 379.0 + 1.0 }
        val afterMap = bars.count { it.startMs >= mapEndSec * 1000.0 - 1.0 }
        println("[S25 F2] antes do Tempo 1: $beforeMap · depois do fim do mapa (${"%.2f".format(mapEndSec)} s): $afterMap · total ${built.bars}")
        assertEquals(158, built.bars)
        assertEquals(1, beforeMap)
        assertEquals(2, afterMap)
        assertEquals(155, built.bars - beforeMap - afterMap)
    }
}
