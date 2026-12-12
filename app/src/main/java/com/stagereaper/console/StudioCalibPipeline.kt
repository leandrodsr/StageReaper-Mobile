package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote

/**
 * v7.4 — linha de montagem determinística do pós-processamento (puro, sem Android: testado na JVM).
 *
 * Entrada: o cache bruto ([TxRaw]) + as chaves ([TxCalibSettings]). Ordem física obrigatória (evita conflito entre
 * filtros):
 *   decodificação MuScriptor (costura no decodificador) → a) pistas por programa GM → b) harmônicos → c) refratária da
 *   bateria → d) snapping → e) lacunas → f) Voz 2 / Let Ring → g) bends/vibrato → h) Base × Solo → i) quantização e
 *   exportação (no [TxScoreBuilder], na grade final do cache: os sync points nunca são recalculados pelas notas).
 * Com [TxCalibSettings.RAW] a saída é idêntica à da v7.3.
 */
object TxCalibPipeline {

    /** Pistas na ordem final; [labels] = nome/programa por pista (null = o padrão da [Part]). */
    class Result(val parts: List<Pair<Part, List<TxNote>>>, val labels: List<Pair<String, Int>?>, val notes: List<String>)

    fun decodeMu(mu: TxRaw.Mu, stitch: Boolean): Pair<List<MuNote>, Int> {
        val t = MuTracker(stitch = stitch)
        for (c in mu.chunks) {
            t.boundary(c.seek, c.nextOrNull)
            for (k in c.tokens) t.feed(k)
        }
        t.finish()
        return t.notes.sortedBy { it.start } to t.stitched
    }

    fun run(raw: TxRaw, s: TxCalibSettings): Result {
        val log = ArrayList<String>()
        val tracks = ArrayList<Track>()
        val muTracks = raw.mu?.let { muTracks(raw, it, s, log) }.orEmpty()
        val placed = HashSet<Track>()
        for (slot in raw.slots) {
            if (!slot.mu) { tracks.add(Track(slot.part, null, slot.notes)); continue }
            for (t in muTracks) if (t.part == slot.part && placed.add(t)) tracks.add(t)
        }
        // a) programas extras (cordas, synth lead…) sem pista escolhida: entram depois das do MuScriptor
        val firstOther = tracks.indexOfFirst { t -> raw.slots.none { it.mu && it.part == t.part } }.let { if (it < 0) tracks.size else it }
        tracks.addAll(firstOther, muTracks.filter { it !in placed })
        val out = ArrayList<Track>()
        for (t in tracks) out.addAll(filtered(t, raw, s, log))
        return Result(out.map { it.part to it.notes }, out.map { it.label }, log)
    }

    private class Track(val part: Part, val label: Pair<String, Int>?, val notes: List<TxNote>) {
        val program: Int get() = label?.second ?: part.program
    }

    /** Notas do MuScriptor já como pistas: por [Part] (v7.3) ou por programa GM (a), com o re-scan de solo aplicado. */
    private fun muTracks(raw: TxRaw, mu: TxRaw.Mu, s: TxCalibSettings, log: MutableList<String>): List<Track> {
        val (notes, stitched) = decodeMu(mu, s.stitch)
        if (s.stitch) log.add("Costura de 5 s: $stitched emenda(s) no decodificador.")
        val muDone = raw.slots.filter { it.mu }.map { it.part }.toSet()
        val others = raw.slots.filter { !it.mu }.map { it.part }.toSet()
        val byPart = LinkedHashMap<Part, MutableList<TxNote>>()
        val byProg = LinkedHashMap<Int, MutableList<TxNote>>()
        for (n in notes) {
            var part = StudioMuScriptor.partOf(n.program, mu.hasVoice) ?: continue
            var prog = n.program
            val extra = s.gmTracks && part !in muDone && part !in others && (part == Part.KEYS || part == Part.OTHER)
            if (part !in muDone && !extra && !(part == Part.GUITAR && mu.keysOnMu)) continue
            if (!n.isDrum && !MuPost.inRange(part, n.pitch)) continue
            if (part == Part.GUITAR && TxRaw.movedKey(n.pitch, n.start) in mu.moved) {
                if (!mu.keysOnMu) continue
                part = Part.KEYS
                prog = 0
            }
            if (part !in muDone && !extra) continue
            val tx = TxNote(n.start, if (n.isDrum) n.start + 0.1 else n.end, n.pitch, if (n.isDrum) 100 else 90)
            byPart.getOrPut(part) { ArrayList() }.add(tx)
            byProg.getOrPut(if (n.isDrum) MuVocab.DRUM_PROGRAM else prog) { ArrayList() }.add(tx)
        }
        val list = if (!s.gmTracks) {
            muDone.map { p -> Track(p, null, byPart[p].orEmpty().sortedBy { it.start }) }
        } else {
            val gm = TxGmTracks.build(byProg, mu.hasVoice) { p -> p in muDone || (p !in others && (p == Part.KEYS || p == Part.OTHER)) }
            log.add("Pistas GM: " + gm.joinToString { "${it.name} ${it.notes.size}" } + ".")
            gm.map { Track(it.part, it.name to it.program, it.notes) }
        }
        if (mu.soloFresh.isEmpty() && mu.soloSec.isEmpty()) return list
        // re-scan de solo (v7.1): só na maior pista de guitarra
        val g = list.filter { it.part == Part.GUITAR }.maxByOrNull { it.notes.size } ?: return list
        return list.map { if (it === g) Track(it.part, it.label, SoloRescan.merge(it.notes, mu.soloFresh, mu.soloSec)) else it }
    }

    /** b) a h), por pista. Devolve 1 pista (ou 2 no divisor Base × Solo). */
    private fun filtered(t: Track, raw: TxRaw, s: TxCalibSettings, log: MutableList<String>): List<Track> {
        var ns = t.notes
        if (t.part == Part.DRUMS) {
            if (s.drumRefractory) ns = TxDrumRefractory.apply(ns).also { count(log, "Refratária (bateria)", ns.size - it.size) }
            return listOf(Track(t.part, t.label, ns))
        }
        if (s.harmonics && t.part != Part.VOCALS) ns = TxHarmonicPrune.apply(ns).also { count(log, "Harmônicos (${name(t)})", ns.size - it.size) }
        if (s.onsetSnap) raw.onsets?.let { on -> ns = TxOnsetSnap.apply(ns, on) }
        if (s.gapStitch) ns = TxGapStitch.apply(ns, raw.env, TxRaw.ENV_HOP_SEC).also { count(log, "Lacunas (${name(t)})", ns.size - it.size) }
        if (s.voices) ns = TxVoiceLayout.apply(ns, tab = t.program in 24..39)
        if (s.expression && t.part == Part.VOCALS) raw.voiceF0?.let { f0 ->
            ns = TxNoteExpression.apply(ns, f0, TxRaw.ENV_HOP_SEC).also { r ->
                log.add("Expressão (${name(t)}): ${r.count { it.expr?.bend != null }} bend(s), ${r.count { it.expr?.vibrato == true }} vibrato(s).")
            }
        }
        if (s.baseSolo && t.part == Part.GUITAR && ns.size >= 40) {
            val (base, solo) = TxBaseSoloSplit.split(ns)
            if (solo.isNotEmpty() && base.isNotEmpty()) {
                log.add("Base × Solo (experimental): ${base.size} + ${solo.size} notas.")
                return listOf(Track(t.part, "${name(t)} Base" to t.program, base), Track(t.part, "${name(t)} Solo" to t.program, solo))
            }
        }
        return listOf(Track(t.part, t.label, ns))
    }

    private fun name(t: Track) = t.label?.first ?: t.part.label

    private fun count(log: MutableList<String>, what: String, n: Int) { if (n > 0) log.add("$what: $n nota(s) removida(s).") }
}
