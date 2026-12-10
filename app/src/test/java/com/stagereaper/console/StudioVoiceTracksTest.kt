package com.stagereaper.console

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.3 Fase 1 — RMVPE Pro (blocos), PESTO calibrado (só no stem de voz) e "+ Nova Pista". */
class StudioVoiceTracksTest {

    @Test
    fun rmvpeChunksCoverEveryFrameOnceAndFitTheUNet() {
        for (frames in listOf(1, 31, 32, 1472, 1473, 2999, 24_368)) {
            val plan = RmvpeVocalExtractor.chunkPlan(frames)
            var next = 0
            for (c in plan) {
                assertEquals(next, c.core0)                                   // sem buraco nem sobreposição
                assertTrue(c.core1 - c.core0 <= RmvpeVocalExtractor.CORE_FRAMES)
                assertTrue(c.core0 - c.a0 <= RmvpeVocalExtractor.CONTEXT_FRAMES && c.b0 - c.core1 <= RmvpeVocalExtractor.CONTEXT_FRAMES)
                assertEquals(0, c.padded % 32)                               // a U-Net do RMVPE exige múltiplo de 32
                assertTrue(c.padded >= c.length && c.padded - c.length < 32)
                next = c.core1
            }
            assertEquals(frames, next)
        }
        // bloco cheio do meio: 1.472 + 2 × 48 = 1.568 = 49 × 32 (sem preenchimento)
        val mid = RmvpeVocalExtractor.chunkPlan(10_000)[1]
        assertEquals(1568, mid.length)
        assertEquals(1568, mid.padded)
    }

    @Test
    fun calibrationOnlyOnTheIsolatedVocalStem() {
        assertTrue(StudioTranscriber.isVocalStem("/x/cache/studio_tx/1/vocals.f32"))
        assertFalse(StudioTranscriber.isVocalStem("/x/cache/studio_tx/1/other.f32"))   // melodia instrumental: PESTO antigo
        assertFalse(StudioTranscriber.isVocalStem("/x/cache/studio_tx/1/mid.f32"))
        assertEquals(18, StudioPitchNet.ANTI_OCTAVE_FRAMES)                             // < 180 ms
    }

    private fun score() = TxScoreBuilder.build(
        "t", "a", TxGrid.from(TxGrid.straightJson(120.0, 4, 4, 48000.0)),
        listOf(StudioTranscriber.Part.GUITAR to listOf(StudioTranscriber.TxNote(1.0, 1.4, 64, 90))), null
    ).score

    @Test
    fun newTrackFollowsTheBarsAndSurvivesTheGpRoundTrip() {
        val base = score()
        val bars = base.masterBars.length.toInt()
        val tracks = base.tracks.length.toInt()
        var idx = -1
        val (gp, parsed) = StudioEditor.edit(StudioEditor.exportGp(base)) { s -> idx = StudioNewTrack.add(s, StudioNewTrack.Kind.GUITAR_SOLO) }
        assertTrue(gp.isNotEmpty())
        assertEquals(tracks, idx)
        assertEquals(tracks + 1, parsed.tracks.length.toInt())
        val t = parsed.tracks[idx]
        assertEquals("Guitarra Solo", t.name)
        assertEquals(30, t.playbackInfo.program.toInt())
        assertNotEquals(9, t.playbackInfo.primaryChannel.toInt())
        val staff = t.staves[0]
        assertEquals(bars, staff.bars.length.toInt())                           // mesmos compassos da partitura
        assertEquals(6, staff.tuning.length.toInt())
        for (b in 0 until bars) {
            val beats = staff.bars[b].voices[0].beats
            assertEquals(4, beats.length.toInt())                                // 4/4 = 4 pausas de semínima
            for (k in 0 until beats.length.toInt()) assertTrue(beats[k].notes.length.toInt() == 0)
        }
        // a 1ª batida da pista nova aceita nota pelo editor de TAB
        StudioEditor.toggleFret(parsed, StudioEditor.BeatRef(track = idx, bar = 0, beat = 0), 1, 5)
        assertEquals(1, StudioEditor.fingeringsAt(parsed, StudioEditor.BeatRef(track = idx, bar = 0, beat = 0)).size)
    }

    @Test
    fun drumsAndBassGetTheirOwnSetupAndNamesNeverRepeat() {
        val s = score()
        val d = StudioNewTrack.add(s, StudioNewTrack.Kind.DRUMS)
        assertTrue(s.tracks[d].staves[0].isPercussion)
        assertEquals(9, s.tracks[d].playbackInfo.primaryChannel.toInt())
        val b = StudioNewTrack.add(s, StudioNewTrack.Kind.BASS)
        assertEquals(4, s.tracks[b].staves[0].tuning.length.toInt())
        val g1 = StudioNewTrack.add(s, StudioNewTrack.Kind.GUITAR_BASE)
        val g2 = StudioNewTrack.add(s, StudioNewTrack.Kind.GUITAR_BASE)
        assertEquals("Guitarra Base", s.tracks[g1].name)
        assertEquals("Guitarra Base 2", s.tracks[g2].name)
        assertNotEquals(s.tracks[g1].playbackInfo.primaryChannel, s.tracks[g2].playbackInfo.primaryChannel)
        assertEquals("X 3", StudioNewTrack.uniqueName(listOf("X", "X 2"), "X"))
        assertEquals(0, StudioNewTrack.freeChannel(emptySet(), false))
        assertEquals(10, StudioNewTrack.freeChannel((0..8).toSet(), false))     // pula o 9 (bateria)
    }

    @Test
    fun removeKeepsAtLeastOneTrackAndRemapsTheMixer() {
        val s = score()
        val i = StudioNewTrack.add(s, StudioNewTrack.Kind.KEYS)
        assertEquals(2, s.tracks.length.toInt())
        assertTrue(StudioNewTrack.remove(s, i))
        assertEquals(1, s.tracks.length.toInt())
        assertFalse(StudioNewTrack.remove(s, 0))                                 // fica ao menos 1
        val meta = StudioScoreMeta(
            songId = "x", sourceFileName = "source.gp", displayedTrackIndex = 3,
            mutedTracks = setOf(1, 3), soloTracks = setOf(2), trackVolumes = mapOf(1 to 0.5f, 3 to 0.2f), manualTracks = setOf(2, 3)
        )
        val m = StudioNewTrack.metaAfterRemove(meta, 2)
        assertEquals(2, m.displayedTrackIndex)
        assertEquals(setOf(1, 2), m.mutedTracks)
        assertEquals(emptySet<Int>(), m.soloTracks)
        assertEquals(mapOf(1 to 0.5f, 2 to 0.2f), m.trackVolumes)
        assertEquals(setOf(2), m.manualTracks)
        val back = StudioScoreMeta.fromJson(JSONObject(meta.toJson().toString()))!!
        assertEquals(setOf(2, 3), back.manualTracks)                            // salvo no meta.json
    }
}
