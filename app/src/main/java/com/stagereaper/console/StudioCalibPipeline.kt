package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote
import kotlin.math.max
import kotlin.math.min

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
    /** v7.4: atraso medido do MuScriptor em relação ao ataque físico (3 músicas, sem deriva início/meio/fim). */
    const val MU_LATENCY_SEC = 0.020
    /** Programas GM de teclado, cordas, metais/sopros e synth — "instrumento próprio" do MuScriptor fora guitarra/baixo/voz. */
    private val OWN_KEYS = (0..23) + (40..51) + (56..95)

    /** Pistas na ordem final; [labels] = nome/programa por pista (null = o padrão da [Part]). */
    class Result(val parts: List<Pair<Part, List<TxNote>>>, val labels: List<Pair<String, Int>?>, val notes: List<String>)

    fun decodeMu(mu: TxRaw.Mu, stitch: Boolean): Pair<List<MuNote>, Int> = tracker(mu, stitch).let { t -> t.notes.sortedBy { it.start } to t.stitched }

    private fun tracker(mu: TxRaw.Mu, stitch: Boolean): MuTracker {
        val t = MuTracker(stitch = stitch)
        for (c in mu.chunks) {
            t.boundary(c.seek, c.nextOrNull)
            for (k in c.tokens) t.feed(k)
        }
        t.finish()
        return t
    }

    /**
     * V7.6: pista de cada metade absorvida pela costura — a mesma que a nota teria no Relabel (troca do stem HD para
     * uma pista do MuScriptor; senão o programa). Fecha a conta da Entrada: Relabel − descartadas − costura.
     */
    fun stitchedByPart(at: List<Pair<Long, Double>>, mu: TxRaw.Mu, muDone: Set<Part>): Map<Part, Int> {
        val out = LinkedHashMap<Part, Int>()
        for ((k, t) in at) {
            val program = (k / 256).toInt()
            val pitch = (k % 256).toInt()
            val label = StudioMuScriptor.partOf(program, mu.hasVoice) ?: continue
            val to = mu.relabel[TxRaw.movedKey(pitch, t)]?.let { Part.entries.getOrNull(it) }?.takeIf { it in muDone } ?: label
            out.merge(to, 1) { a, b -> a + b }
        }
        return out
    }

    fun run(raw: TxRaw, s: TxCalibSettings): Result {
        val log = ArrayList<String>()
        val tracks = ArrayList<Track>()
        val muTracks = raw.mu?.let { muTracks(raw, it, s, log) }.orEmpty()
        // v7.4: "Outros" do Basic Pitch some quando o MuScriptor já deu teclado/cordas/synth com programa próprio
        val dropOthers = s.suppressOthers && muTracks.any { it.ownKeys }
        if (dropOthers && raw.slots.any { !it.mu && it.part == Part.OTHER }) log.add("Outros (Basic Pitch) omitido: o MuScriptor já entregou " +
            muTracks.filter { it.ownKeys }.joinToString { it.label?.first ?: it.part.label } + ".")
        val placed = HashSet<Track>()
        for (slot in raw.slots) {
            if (!slot.mu) { if (!(dropOthers && slot.part == Part.OTHER)) tracks.add(Track(slot.part, null, slot.notes)); continue }
            for (t in muTracks) if (t.part == slot.part && placed.add(t)) tracks.add(t)
        }
        // a) programas extras (cordas, synth lead…) sem pista escolhida: entram depois das do MuScriptor
        val firstOther = tracks.indexOfFirst { t -> raw.slots.none { it.mu && it.part == t.part } }.let { if (it < 0) tracks.size else it }
        tracks.addAll(firstOther, muTracks.filter { it !in placed })
        val out = ArrayList<Track>()
        // V7.5 (S25 G4): Lacunas pela batida da grade da transcrição (sem grade: regra do F5)
        val beatAt = beatAtFor(raw.gridJson)
        for (t in tracks) out.addAll(filtered(t, raw, s, log, beatAt))
        // V7.5 (S25): contagem final, depois de todos os filtros — a mesma lista que vai para SYNTH, MIDI, Cifra e partitura
        log.add(finalTracksLine(out.map { (it.label?.first ?: it.part.label) to it.notes.size }))
        return Result(out.map { it.part to it.notes }, out.map { it.label }, log)
    }

    /** Batida local da grade, guardada para a mesma grade (trocar de perfil no painel não relê o JSON de milhares de batidas). */
    @Volatile private var beatMemo: Pair<String, ((Double) -> Double)?>? = null

    private fun beatAtFor(gridJson: String): ((Double) -> Double)? {
        beatMemo?.let { (k, v) -> if (k === gridJson || k == gridJson) return v }
        val v = runCatching { TxGrid.from(gridJson) }.getOrNull()?.takeIf { !it.fallback }?.let { TxGapStitch.beatAt(it) }
        beatMemo = gridJson to v
        return v
    }

    /** Entrada do pós-processamento por pista + o que saiu antes dos filtros (extensão, programa pequeno…). */
    fun dropsLine(inputs: List<Pair<String, Int>>, drops: Map<String, Int>): String =
        "Entrada do pós-processamento: " + inputs.joinToString { "${it.first} ${it.second}" } +
            (if (drops.isEmpty()) " (nada descartado antes dos filtros)." else " · descartadas antes dos filtros: " +
                drops.entries.joinToString { "${it.key} ${it.value}" } + ".")

    /** Programa GM mais usado pelo MuScriptor em cada pista (destino das notas trocadas pelo rótulo do stem). */
    fun mainPrograms(notes: List<MuNote>, hasVoice: Boolean): Map<Part, Int> {
        val count = HashMap<Part, HashMap<Int, Int>>()
        for (n in notes) {
            if (n.isDrum) continue
            val p = StudioMuScriptor.partOf(n.program, hasVoice) ?: continue
            count.getOrPut(p) { HashMap() }.merge(n.program, 1) { a, b -> a + b }
        }
        return count.mapValues { (_, m) -> m.maxByOrNull { it.value }!!.key }
    }

    /** Linha do relatório com as pistas finais (nome · notas) — a mesma lista do SYNTH/MIDI/Cifra. */
    fun finalTracksLine(tracks: List<Pair<String, Int>>): String =
        "Pistas finais (SYNTH/MIDI/Cifra): " + tracks.joinToString { "${it.first} ${it.second}" } + "."

    private class Track(val part: Part, val label: Pair<String, Int>?, val notes: List<TxNote>, val ownKeys: Boolean = false) {
        val program: Int get() = label?.second ?: part.program
    }

    /** Notas do MuScriptor já como pistas: por [Part] (v7.3) ou por programa GM (a), com o re-scan de solo aplicado. */
    private fun muTracks(raw: TxRaw, mu: TxRaw.Mu, s: TxCalibSettings, log: MutableList<String>): List<Track> {
        val tr = tracker(mu, s.stitch)
        val notes = tr.notes.sortedBy { it.start }
        val muDone = raw.slots.filter { it.mu }.map { it.part }.toSet()
        val seams = if (s.stitch) stitchedByPart(tr.stitchedAt, mu, muDone) else emptyMap()
        if (s.stitch) log.add("Costura de 5 s: ${tr.stitched} emenda(s) no decodificador" +
            (if (seams.isEmpty()) "." else " (" + seams.entries.joinToString { "${it.key.label} ${it.value}" } + ")."))
        val others = raw.slots.filter { !it.mu }.map { it.part }.toSet()
        val byPart = LinkedHashMap<Part, MutableList<TxNote>>()
        val byProg = LinkedHashMap<Int, MutableList<TxNote>>()
        val ownProgs = HashSet<Int>()
        val mainProg = mainPrograms(notes, mu.hasVoice)
        // V7.5 (S25 G2): pistas entregues por especialistas (RMVPE/PESTO, Basic Pitch) com notas válidas
        val specialists = raw.slots.filter { !it.mu && it.notes.isNotEmpty() }.map { it.part }.toSet()
        // V7.5 (S25 F5): descartes ANTES dos filtros, por pista e motivo (antes sumiam do relatório: Dragon Ring
        // Guitarra −5, Baixo −9 sem filtro que os explicasse)
        val drops = LinkedHashMap<String, Int>()
        fun drop(p: Part, why: String) { drops.merge("${p.label} $why", 1) { a, b -> a + b } }
        // V7.6: notas que o stem mandaria para a Voz, mas sem par no RMVPE/PESTO — voltam para a pista de origem
        val voicePairs = raw.slots.filter { !it.mu && it.part == Part.VOCALS }.flatMap { it.notes }.sortedBy { it.start }
        val returned = LinkedHashMap<String, Int>()
        for ((p, k) in seams) drops["${p.label} emendada na costura"] = k
        for (n in notes) {
            var part = StudioMuScriptor.partOf(n.program, mu.hasVoice) ?: continue
            var prog = n.program
            // V7.5 (S25 G2): o stem diz que a nota é de uma pista que OUTRO motor já entregou → sai daqui (antes ficava
            // duplicada: A Vila 20/12, Guitarra→Baixo 703 e Guitarra→Voz 545 com Baixo/Voz fora do MuScriptor)
            val claim = if (n.isDrum) null else mu.relabel[TxRaw.movedKey(n.pitch, n.start)]?.let { Part.entries.getOrNull(it) }
            if (claim != null && claim !in muDone && claim in specialists && claim != part) {
                // V7.6 (S25 A Vila: 545 saíram da Guitarra para um RMVPE com 351): → Voz só sai com nota equivalente
                if (claim != Part.VOCALS || VoicePair.has(voicePairs, n.start - MU_LATENCY_SEC, n.end - MU_LATENCY_SEC, n.pitch)) {
                    drop(part, "levada para ${claim.label} (outro motor)")
                    continue
                }
                returned.merge(part.label, 1) { a, b -> a + b }
            }
            // V7.5 (S25): a mesma troca de pista que o rótulo pelo stem HD fez na transcrição (antes só o relatório a via)
            mu.relabel[TxRaw.movedKey(n.pitch, n.start)]?.takeIf { !n.isDrum }?.let { Part.entries.getOrNull(it) }?.takeIf { it in muDone }?.let { to ->
                part = to
                // V7.5 (S25 F4): a nota trocada entra na pista PRINCIPAL da pista de destino (o programa mais usado
                // pelo MuScriptor nela); com o programa genérico da pista ela abria outra pista GM — "Voz 2" com as 50
                // notas vindas da guitarra na Dragon Ring
                prog = mainProg[to] ?: to.program
            }
            val extra = s.gmTracks && part !in muDone && part !in others && (part == Part.KEYS || part == Part.OTHER)
            if (part !in muDone && !extra && !(part == Part.GUITAR && mu.keysOnMu)) continue
            if (!n.isDrum && !MuPost.inRange(part, n.pitch)) { drop(part, "fora da extensão"); continue }
            if (part == Part.KEYS || part == Part.OTHER) ownProgs.add(prog)
            if (part == Part.GUITAR && TxRaw.movedKey(n.pitch, n.start) in mu.moved) {
                if (!mu.keysOnMu) { drop(part, "teclado no stem (sem pista de teclado)"); continue }
                part = Part.KEYS
                prog = 0
            }
            if (part !in muDone && !extra) continue
            // v7.4 (relógio): o MuScriptor marca o ataque ~20 ms depois do físico (Kiss +30, NED +26, Spring +18 ms × fluxo
            // espectral centrado; ADTOF −2…+11 ms). Compensado aqui, em todos os perfis: é correção de sincronia, não filtro.
            val st = max(0.0, n.start - MU_LATENCY_SEC)
            val tx = TxNote(st, if (n.isDrum) st + 0.1 else max(st + 0.01, n.end - MU_LATENCY_SEC), n.pitch, if (n.isDrum) 100 else 90)
            byPart.getOrPut(part) { ArrayList() }.add(tx)
            byProg.getOrPut(if (n.isDrum) MuVocab.DRUM_PROGRAM else prog) { ArrayList() }.add(tx)
        }
        val list = if (!s.gmTracks) {
            muDone.map { p -> Track(p, null, byPart[p].orEmpty().sortedBy { it.start }) }
        } else {
            val small = LinkedHashMap<Part, Int>()
            val gm = TxGmTracks.build(byProg, mu.hasVoice, small) { p -> p in muDone || (p !in others && (p == Part.KEYS || p == Part.OTHER)) }
            for ((p, k) in small) drops.merge("${p.label} programa pequeno sem pista da família", k) { a, b -> a + b }
            gm.map { Track(it.part, it.name to it.program, it.notes, ownKeys = it.program in OWN_KEYS && it.program in ownProgs) }
        }
        if (returned.isNotEmpty()) log.add(VoicePair.line(returned))
        log.add(dropsLine(list.groupBy { it.part }.map { (p, ts) -> p.label to ts.sumOf { it.notes.size } }, drops))
        if (mu.soloFresh.isEmpty() && mu.soloSec.isEmpty()) return list
        // re-scan de solo (v7.1): só na maior pista de guitarra
        val g = list.filter { it.part == Part.GUITAR }.maxByOrNull { it.notes.size } ?: return list
        val fresh = mu.soloFresh.map { TxNote(max(0.0, it.start - MU_LATENCY_SEC), max(0.01, it.end - MU_LATENCY_SEC), it.key, it.velocity) }
        return list.map { if (it === g) Track(it.part, it.label, SoloRescan.merge(it.notes, fresh, mu.soloSec)) else it }
    }

    /** b) a h), por pista. Devolve 1 pista (ou 2 no divisor Base × Solo). */
    private fun filtered(t: Track, raw: TxRaw, s: TxCalibSettings, log: MutableList<String>, beatAt: ((Double) -> Double)?): List<Track> {
        var ns = t.notes
        if (t.part == Part.DRUMS) {
            if (s.drumRefractory) ns = TxDrumRefractory.apply(ns).also { count(log, "Refratária (bateria)", ns.size - it.size) }
            return listOf(Track(t.part, t.label, ns))
        }
        if (s.harmonics && t.part != Part.VOCALS) ns = TxHarmonicPrune.apply(ns).also { count(log, "Harmônicos (${name(t)})", ns.size - it.size) }
        if (s.onsetSnap) raw.onsets?.let { on -> ns = TxOnsetSnap.apply(ns, on) }
        if (s.gapStitch) ns = TxGapStitch.apply(ns, raw.env, TxRaw.ENV_HOP_SEC, beatAt).also { count(log, "Lacunas (${name(t)})", ns.size - it.size) }
        if (s.voices) ns = TxVoiceLayout.apply(ns, tab = t.program in 24..39)
        if (s.expression && t.part == Part.VOCALS) raw.voiceF0?.let { f0 ->
            ns = TxNoteExpression.apply(ns, f0, TxRaw.ENV_HOP_SEC).also { r ->
                // V7.5 (S25 F5): a nota-alvo "quebrada" absorvida pelo bend sai da contagem — agora aparece (Voz −3)
                log.add("Expressão (${name(t)}): ${r.count { it.expr?.bend != null }} bend(s), ${r.count { it.expr?.vibrato == true }} vibrato(s)" +
                    (if (ns.size > r.size) ", ${ns.size - r.size} nota(s) absorvida(s) pelo bend" else "") + ".")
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

/**
 * V7.6 — trava do "→ Voz": a nota que o stem HD mandaria para a Voz (Guitarra→Voz, Baixo→Voz) só sai da pista de
 * origem se o especialista de voz (RMVPE/PESTO) tiver uma nota equivalente: altura a ±[SEMITONES] (estrito, sem dobrar
 * oitava) cobrindo ≥ [COVER] da nota, com a nota do especialista alargada ±[WIN_SEC]. Sem par, ela volta para a origem.
 * Bancada (WTLAD 60–90 s): das 53 trocas Guitarra→Voz, só 17 tinham par no RMVPE.
 */
object VoicePair {
    const val SEMITONES = 1
    const val COVER = 0.5
    const val WIN_SEC = 0.05

    /** [voice] ordenadas pelo início. */
    fun has(voice: List<TxNote>, start: Double, end: Double, pitch: Int): Boolean {
        val len = (end - start).coerceAtLeast(1e-3)
        var a = 0
        var b = voice.size
        // 1ª nota que pode alcançar [start]: as notas de voz são monofônicas, então o início ordena também o fim
        while (a < b) { val m = (a + b) ushr 1; if (voice[m].start < start - 10.0) a = m + 1 else b = m }
        for (i in a until voice.size) {
            val v = voice[i]
            if (v.start - WIN_SEC >= end) break
            if (kotlin.math.abs(v.key - pitch) > SEMITONES) continue
            val ov = min(v.end + WIN_SEC, end) - max(v.start - WIN_SEC, start)
            if (ov >= COVER * len) return true
        }
        return false
    }

    fun line(returned: Map<String, Int>): String =
        "Voz: ${returned.values.sum()} nota(s) que o stem mandaria para a Voz voltaram para a pista de origem (sem par no " +
            "especialista a ±$SEMITONES semitom): " + returned.entries.joinToString { "${it.key} ${it.value}" } + "."
}
