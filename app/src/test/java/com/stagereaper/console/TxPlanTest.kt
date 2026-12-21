package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.Source
import com.stagereaper.console.TxPlan.Kind
import com.stagereaper.console.TxPlan.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * v7.1 (Frente 1) — prova de que nenhum motor não selecionado roda escondido.
 *
 * Para cada combinação (fonte × pistas ligadas × motor por pista), todo passo do plano tem de ser:
 *  - o motor escolhido da pista (PRIMARY);
 *  - um fallback DECLARADO desse motor (FALLBACK — só usado depois do fato, com aviso âmbar);
 *  - ou apoio da música inteira (separador escolhido como fonte, grade escolhida em "Grade rítmica").
 */
class TxPlanTest {
    private val all: (TxEngine) -> Boolean = { true }

    private fun plan(
        source: Source = Source.NEURAL_HD,
        parts: Set<Part>,
        engines: Map<Part, TxEngine>,
        available: (TxEngine) -> Boolean = all,
        hasVs: Boolean = true,
        grid: Boolean = true,
        beatThis: Boolean = true
    ) = TxPlan.build(source, parts, engines, available, hasVs, grid, beatThis)

    /** Fallback legítimo de cada motor escolhido (o que a v6.3/v6.5/v6.8 já fazia, agora declarado). */
    private fun allowedFallback(part: Part, chosen: TxEngine, kind: Kind): Boolean = when (chosen) {
        TxEngine.MUSCRIPTOR -> when (part) {
            Part.DRUMS -> kind == Kind.ENERGY_DRUMS
            Part.VOCALS -> kind == Kind.PESTO || kind == Kind.BASIC_PITCH || kind == Kind.HPSS
            else -> kind == Kind.BASIC_PITCH || kind == Kind.HPSS
        }
        TxEngine.PESTO -> kind == Kind.BASIC_PITCH
        TxEngine.ADTOF -> kind == Kind.ENERGY_DRUMS
        TxEngine.TRANSKUN -> kind == Kind.BASIC_PITCH || kind == Kind.HPSS
        else -> false
    }

    private fun primaryKinds(part: Part, e: TxEngine): Set<Kind> = when (e) {
        TxEngine.MUSCRIPTOR -> if (part == Part.GUITAR) setOf(Kind.MUSCRIPTOR, Kind.MUSCRIPTOR_SOLO) else setOf(Kind.MUSCRIPTOR)
        TxEngine.PESTO -> setOf(Kind.PESTO)
        TxEngine.ADTOF -> setOf(Kind.ADTOF)
        TxEngine.ENERGY -> setOf(Kind.ENERGY_DRUMS)
        TxEngine.TRANSKUN -> setOf(Kind.TRANSKUN)
        TxEngine.NOTES -> setOf(Kind.CHORDS_FROM_NOTES)
        TxEngine.BASIC_PITCH -> if (part == Part.KEYS) setOf(Kind.BASIC_PITCH, Kind.HPSS) else setOf(Kind.BASIC_PITCH)
    }

    private fun assertNoHiddenEngine(p: TxPlan, label: String) {
        for (s in p.steps) {
            if (s.part == null) {
                when (s.kind) {
                    Kind.DEMUCS -> assertTrue("$label: separador sem fonte neural", p.source == Source.NEURAL_HD || p.source == Source.NEURAL_FAST)
                    Kind.BEAT_THIS, Kind.GRID_ONSETS -> Unit // escolhido em "Grade rítmica"
                    else -> fail("$label: motor ${s.kind} sem pista")
                }
                continue
            }
            assertTrue("$label: ${s.kind} em ${s.part} com a pista desligada", s.part in p.parts)
            val chosen = p.engines.getValue(s.part)
            when (s.role) {
                Role.PRIMARY -> assertTrue("$label: ${s.kind} como principal de ${s.part}, motor escolhido $chosen",
                    s.kind in primaryKinds(s.part, chosen))
                Role.FALLBACK -> assertTrue("$label: fallback ${s.kind} não declarado para ${s.part}/$chosen",
                    allowedFallback(s.part, chosen, s.kind))
                Role.SUPPORT -> fail("$label: apoio ${s.kind} preso a pista")
            }
        }
    }

    @Test
    fun exactS25Case_noHiddenBasicPitchOrHpss() {
        // Log real da V7.0: Estúdio HD, Teclado/Outros OFF, Cifra ON, Guitarra/Baixo/Voz = MuScriptor, Bateria = ADTOF
        val parts = setOf(Part.GUITAR, Part.BASS, Part.DRUMS, Part.VOCALS, Part.CHORDS)
        val p = plan(parts = parts, engines = mapOf(
            Part.GUITAR to TxEngine.MUSCRIPTOR, Part.BASS to TxEngine.MUSCRIPTOR, Part.DRUMS to TxEngine.ADTOF,
            Part.VOCALS to TxEngine.MUSCRIPTOR, Part.CHORDS to TxEngine.NOTES))
        assertNoHiddenEngine(p, "S25")
        // nenhum Basic Pitch/HPSS como motor principal; Cifra sem Basic Pitch
        assertTrue(p.steps.none { (it.kind == Kind.BASIC_PITCH || it.kind == Kind.HPSS) && it.role == Role.PRIMARY })
        assertFalse(p.allows(Kind.BASIC_PITCH, Part.CHORDS))
        assertTrue(p.chordsByNotes)
        // PESTO só como fallback da Voz, nunca principal
        assertEquals(Role.FALLBACK, p.pestoRole())
        // MuScriptor ouviu tudo → Basic Pitch não roda em nenhuma pista
        val muDone = setOf(Part.GUITAR, Part.BASS, Part.VOCALS)
        val bp = p.basicPitchParts(listOf(Part.GUITAR, Part.BASS, Part.DRUMS, Part.VOCALS), muDone, voiceDone = false, keysDone = false)
        assertTrue("Basic Pitch rodaria em $bp", bp.isEmpty())
        assertTrue(p.hpssParts(bp) { true }.isEmpty())
        assertFalse(p.guitarSideForBp(bp))
        // Caso do log: MuScriptor devolveu 0 notas de voz → PESTO (fallback) e, com notas do PESTO, nada de Basic Pitch
        val bp2 = p.basicPitchParts(listOf(Part.GUITAR, Part.BASS, Part.DRUMS, Part.VOCALS), setOf(Part.GUITAR, Part.BASS), voiceDone = true, keysDone = false)
        assertTrue(bp2.isEmpty())
        // muParts = só as pistas atribuídas ao MuScriptor
        assertEquals(setOf(Part.GUITAR, Part.BASS, Part.VOCALS), p.muParts)
    }

    @Test
    fun guardThrowsForUnplannedEngine() {
        val p = plan(parts = setOf(Part.GUITAR, Part.CHORDS), engines = mapOf(Part.GUITAR to TxEngine.MUSCRIPTOR, Part.CHORDS to TxEngine.NOTES))
        try {
            p.require(Kind.BASIC_PITCH, Part.CHORDS); fail("Basic Pitch na Cifra deveria ser barrado")
        } catch (_: IllegalStateException) { }
        try {
            p.require(Kind.HPSS, Part.KEYS); fail("HPSS no Teclado desligado deveria ser barrado")
        } catch (_: IllegalStateException) { }
        val ledger = p.ledger()
        try {
            ledger.ran(Kind.TRANSKUN, Part.KEYS); fail("ledger aceitou motor fora do plano")
        } catch (_: IllegalStateException) { }
        ledger.ran(Kind.MUSCRIPTOR, Part.GUITAR, "medium")
        ledger.ran(Kind.CHORDS_FROM_NOTES, Part.CHORDS, "8827 notas")
        // V7.5: "Motores executados" mostra a lista final da Cifra (A Vila: 8827 antes dos filtros → 8266 finais)
        ledger.retag(Kind.CHORDS_FROM_NOTES, Part.CHORDS, "8266 notas (pistas finais)")
        val block = ledger.reportBlock()
        assertTrue(block.any { it.contains("8266 notas (pistas finais)") } && block.none { it.contains("8827") })
        assertTrue(block.first().startsWith("Motores executados (2)"))
        assertTrue(block.none { it.contains("Basic Pitch") || it.contains("HPSS") })
    }

    @Test
    fun matrixNeverRunsUnselectedEngine() {
        val sources = Source.entries
        val partSets = listOf(
            setOf(Part.GUITAR, Part.BASS, Part.DRUMS, Part.VOCALS, Part.CHORDS),
            setOf(Part.GUITAR, Part.CHORDS),
            setOf(Part.KEYS, Part.OTHER),
            Part.entries.toSet(),
            setOf(Part.DRUMS)
        )
        var count = 0
        for (src in sources) for (ps in partSets) {
            // todas as combinações de motor para as pistas ligadas (produto cartesiano das opções)
            var combos = listOf(emptyMap<Part, TxEngine>())
            for (p in ps) combos = combos.flatMap { m -> StudioEngines.options(p).map { m + (p to it) } }
            for (eng in combos) for (avail in listOf(all, { e: TxEngine -> e == TxEngine.BASIC_PITCH || e == TxEngine.ENERGY || e == TxEngine.NOTES })) {
                for (hasVs in listOf(true, false)) {
                    val p = plan(src, ps, eng, avail, hasVs)
                    assertNoHiddenEngine(p, "$src $ps $eng vs=$hasVs")
                    // pista desligada nunca aparece
                    assertTrue(p.steps.all { it.part == null || it.part in ps })
                    // Teclado/Outros desligados = zero passos neles
                    if (Part.KEYS !in ps) assertTrue(p.steps.none { it.part == Part.KEYS })
                    count++
                }
            }
        }
        println("[v7.1] TxPlanTest: $count planos conferidos sem motor escondido")
        assertTrue(count > 1000)
    }

    @Test
    fun basicPitchOnlyWhereChosenOrFallbackAfterFailure() {
        val parts = setOf(Part.GUITAR, Part.BASS, Part.KEYS, Part.VOCALS, Part.CHORDS)
        val p = plan(Source.MIX, parts, mapOf(Part.GUITAR to TxEngine.MUSCRIPTOR, Part.BASS to TxEngine.BASIC_PITCH,
            Part.KEYS to TxEngine.MUSCRIPTOR, Part.VOCALS to TxEngine.PESTO, Part.CHORDS to TxEngine.BASIC_PITCH))
        val tracks = listOf(Part.GUITAR, Part.BASS, Part.KEYS, Part.VOCALS)
        // MuScriptor devolveu guitarra e teclado; PESTO deu voz → BP só no baixo (escolhido)
        assertEquals(setOf(Part.BASS), p.basicPitchParts(tracks, setOf(Part.GUITAR, Part.KEYS), voiceDone = true, keysDone = false))
        // Teclado vazio no MuScriptor → fallback declarado (v6.3); voz sem PESTO → fallback declarado
        assertEquals(setOf(Part.BASS, Part.KEYS, Part.VOCALS), p.basicPitchParts(tracks, setOf(Part.GUITAR), voiceDone = false, keysDone = false))
        // Lados (L−R) do VS completo só com Guitarra no Basic Pitch
        assertFalse(p.guitarSideForBp(setOf(Part.BASS)))
        assertTrue(p.guitarSideForBp(setOf(Part.GUITAR)))
        // HPSS só onde o Basic Pitch roda e só em stem isolado
        assertEquals(setOf(Part.KEYS), p.hpssParts(setOf(Part.BASS, Part.KEYS)) { true })
        // V7.5 (S25 G4): guitarra no Basic Pitch sem HPSS (a palhetada fica)
        assertTrue(p.hpssParts(setOf(Part.GUITAR)) { true }.isEmpty())
        assertTrue(p.hpssParts(setOf(Part.KEYS)) { false }.isEmpty())
        assertTrue(p.chordsByBasicPitch)
    }

    @Test
    fun pestoNeverPrimaryWhenVoiceIsMuScriptor_andAbsentWhenVoiceOff() {
        val p = plan(parts = setOf(Part.VOCALS), engines = mapOf(Part.VOCALS to TxEngine.MUSCRIPTOR))
        assertEquals(Role.FALLBACK, p.pestoRole())
        val off = plan(parts = setOf(Part.GUITAR), engines = mapOf(Part.GUITAR to TxEngine.MUSCRIPTOR, Part.VOCALS to TxEngine.PESTO))
        assertNull(off.pestoRole())
        val noPesto = plan(parts = setOf(Part.VOCALS), engines = mapOf(Part.VOCALS to TxEngine.MUSCRIPTOR),
            available = { it != TxEngine.PESTO })
        assertNull(noPesto.pestoRole())
        assertEquals(Role.FALLBACK, noPesto.roleOf(Kind.BASIC_PITCH, Part.VOCALS))
    }

    @Test
    fun unavailableEngineIsSubstitutedVisibly() {
        val p = plan(parts = setOf(Part.GUITAR, Part.DRUMS), engines = mapOf(Part.GUITAR to TxEngine.MUSCRIPTOR, Part.DRUMS to TxEngine.ADTOF),
            available = { it == TxEngine.BASIC_PITCH || it == TxEngine.ENERGY })
        assertEquals(TxEngine.BASIC_PITCH, p.engine(Part.GUITAR))
        assertEquals(TxEngine.ENERGY, p.engine(Part.DRUMS))
        assertEquals(2, p.substitutions.size)
        // MuScriptor sem VS (stems sem VS) também é trocado, com motivo
        val noVs = plan(Source.STEMS, setOf(Part.BASS), mapOf(Part.BASS to TxEngine.MUSCRIPTOR), hasVs = false)
        assertEquals(TxEngine.BASIC_PITCH, noVs.engine(Part.BASS))
        assertTrue(noVs.substitutions.single().contains("sem VS"))
    }

    @Test
    fun gridStepsOnlyWhenChosen() {
        val parts = setOf(Part.BASS)
        val e = mapOf(Part.BASS to TxEngine.MUSCRIPTOR)
        assertTrue(plan(parts = parts, engines = e).allows(Kind.BEAT_THIS, null))
        assertFalse(plan(parts = parts, engines = e, grid = false).allows(Kind.BEAT_THIS, null))
        assertFalse(plan(parts = parts, engines = e, grid = false).allows(Kind.GRID_ONSETS, null))
        assertFalse(plan(parts = parts, engines = e, beatThis = false).allows(Kind.BEAT_THIS, null))
        assertFalse(plan(Source.MIX, parts, e).allows(Kind.DEMUCS, null))
    }

    @Test
    fun soloRescanOnlyWhenGuitarIsMuScriptorOnHd() {
        val parts = setOf(Part.GUITAR, Part.BASS)
        val mu = mapOf(Part.GUITAR to TxEngine.MUSCRIPTOR, Part.BASS to TxEngine.MUSCRIPTOR)
        val hd = TxPlan.build(Source.NEURAL_HD, parts, mu, all, true, true, true, soloRescan = true)
        assertTrue(hd.allows(Kind.MUSCRIPTOR_SOLO, Part.GUITAR))
        assertNoHiddenEngine(hd, "solo HD")
        // sem marcar compassos: nunca roda
        assertFalse(TxPlan.build(Source.NEURAL_HD, parts, mu, all, true, true, true).allows(Kind.MUSCRIPTOR_SOLO, Part.GUITAR))
        // VS completo ou guitarra no Basic Pitch: ignorado com aviso
        val mix = TxPlan.build(Source.MIX, parts, mu, all, true, true, true, soloRescan = true)
        assertFalse(mix.allows(Kind.MUSCRIPTOR_SOLO, Part.GUITAR))
        assertTrue(mix.substitutions.any { it.contains("Re-scan de solo ignorado") })
        val bp = TxPlan.build(Source.NEURAL_HD, parts, mapOf(Part.GUITAR to TxEngine.BASIC_PITCH), all, true, true, true, soloRescan = true)
        assertFalse(bp.allows(Kind.MUSCRIPTOR_SOLO, Part.GUITAR))
    }

    @Test
    fun chordsDefaultIsTranscribedNotes() {
        assertEquals(listOf(TxEngine.NOTES, TxEngine.BASIC_PITCH), StudioEngines.options(Part.CHORDS))
        val p = plan(parts = setOf(Part.CHORDS), engines = emptyMap())
        assertEquals(TxEngine.NOTES, p.engine(Part.CHORDS))
        assertTrue(p.steps.none { it.kind == Kind.BASIC_PITCH })
    }
}
