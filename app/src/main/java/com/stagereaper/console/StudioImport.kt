package com.stagereaper.console

import alphaTab.Settings
import alphaTab.model.Automation
import alphaTab.model.Bar
import alphaTab.model.Beat
import alphaTab.model.BendPoint
import alphaTab.model.Clef
import alphaTab.model.MasterBar
import alphaTab.model.Note
import alphaTab.model.Score
import alphaTab.model.Staff
import alphaTab.model.Track
import alphaTab.model.Tuning
import alphaTab.model.VibratoType
import alphaTab.model.Voice
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * v7.0 Estúdio — importação de MIDI (.mid) para partitura/tablatura do alphaTab (Etapa 7.3).
 *
 * Quantiza na grade de semicolcheia, resolve corda/casa de guitarra e baixo com o [StudioFretResolver] e monta a
 * partitura direto no modelo do alphaTab. É o mesmo "caminho de notas → partitura" que a Etapa 7.4 vai usar
 * para a transcrição do VS (lá a grade vem do `.beatmap` v5).
 */
object StudioMidiImport {
    private const val MAX_BARS = 2000
    private const val MAX_PARTS = 15

    class MidiNote(val start: Long, val end: Long, val key: Int, val velocity: Int, val channel: Int, val track: Int,
                   val expr: TxExpr? = null)

    class Parsed(
        val division: Int,
        val notes: List<MidiNote>,
        val tempos: List<Pair<Long, Double>>,
        val timeSigs: List<Triple<Long, Int, Int>>,
        val trackNames: Map<Int, String>,
        val programs: Map<Pair<Int, Int>, Int>
    )

    fun isMidi(bytes: ByteArray): Boolean =
        bytes.size >= 14 && bytes[0] == 'M'.code.toByte() && bytes[1] == 'T'.code.toByte() &&
            bytes[2] == 'h'.code.toByte() && bytes[3] == 'd'.code.toByte()

    // ------------------------------------------------------------------
    // Leitura SMF (formatos 0 e 1)
    // ------------------------------------------------------------------

    fun parse(bytes: ByteArray): Parsed {
        var pos = 0
        fun u8(): Int = bytes[pos++].toInt() and 0xFF
        fun u16(): Int = (u8() shl 8) or u8()
        fun u32(): Long = (u16().toLong() shl 16) or u16().toLong()
        fun varLen(): Long {
            var v = 0L
            repeat(4) {
                val b = u8()
                v = (v shl 7) or (b and 0x7F).toLong()
                if (b and 0x80 == 0) return v
            }
            return v
        }
        fun tag(): String { val s = String(bytes, pos, 4, Charsets.US_ASCII); pos += 4; return s }

        require(tag() == "MThd") { "Arquivo MIDI inválido" }
        val headerLen = u32().toInt()
        val headerEnd = pos + headerLen
        u16() // formato
        val trackCount = u16()
        val division = u16()
        require(division and 0x8000 == 0) { "MIDI com tempo SMPTE não é suportado" }
        require(division > 0) { "MIDI sem resolução de tempo" }
        pos = headerEnd

        val notes = ArrayList<MidiNote>()
        val tempos = ArrayList<Pair<Long, Double>>()
        val sigs = ArrayList<Triple<Long, Int, Int>>()
        val names = HashMap<Int, String>()
        val programs = HashMap<Pair<Int, Int>, Int>()

        for (t in 0 until trackCount) {
            if (pos + 8 > bytes.size) break
            val id = tag()
            val len = u32().toInt()
            val end = minOf(bytes.size, pos + len)
            if (id != "MTrk") { pos = end; continue }
            var tick = 0L
            var running = 0
            val open = HashMap<Int, ArrayDeque<Pair<Long, Int>>>()   // (ch<<8|key) -> (início, vel)
            while (pos < end) {
                tick += varLen()
                var status = u8()
                if (status < 0x80) { pos--; status = running } else if (status < 0xF0) running = status
                when {
                    status == 0xFF -> {
                        val type = u8()
                        val l = varLen().toInt()
                        val dataStart = pos
                        when (type) {
                            0x51 -> if (l >= 3) {
                                val us = (u8() shl 16) or (u8() shl 8) or u8()
                                if (us > 0) tempos.add(tick to 60_000_000.0 / us)
                            }
                            0x58 -> if (l >= 2) {
                                val num = u8()
                                val den = 1 shl u8()
                                sigs.add(Triple(tick, num, den))
                            }
                            0x03 -> if (!names.containsKey(t)) names[t] = String(bytes, pos, l, Charsets.ISO_8859_1).trim()
                        }
                        pos = dataStart + l
                    }
                    status == 0xF0 || status == 0xF7 -> pos += varLen().toInt()
                    else -> {
                        val cmd = status and 0xF0
                        val ch = status and 0x0F
                        when (cmd) {
                            0x80, 0x90 -> {
                                val key = u8()
                                val vel = u8()
                                val k = (ch shl 8) or key
                                if (cmd == 0x90 && vel > 0) {
                                    open.getOrPut(k) { ArrayDeque() }.addLast(tick to vel)
                                } else {
                                    val q = open[k]
                                    val on = q?.removeFirstOrNull()
                                    if (on != null) notes.add(MidiNote(on.first, max(tick, on.first + 1), key, on.second, ch, t))
                                }
                            }
                            0xA0, 0xB0, 0xE0 -> pos += 2
                            0xC0 -> { val p = u8(); programs.putIfAbsent(t to ch, p) }
                            0xD0 -> pos += 1
                            else -> pos = end
                        }
                    }
                }
            }
            // notas sem note-off: fecham numa semínima
            for ((k, q) in open) for (on in q) notes.add(MidiNote(on.first, on.first + division, k and 0xFF, on.second, k shr 8, t))
            pos = end
        }
        return Parsed(division, notes, tempos.sortedBy { it.first }, sigs.sortedBy { it.first }, names, programs)
    }

    // ------------------------------------------------------------------
    // Notas → partitura alphaTab
    // ------------------------------------------------------------------

    private class BarSlot(val start: Int, val length: Int, val num: Int, val den: Int)
    private class Segment(val start: Int, val end: Int, val keys: IntArray?, val fingering: StudioFretResolver.Fingering?,
                          val expr: TxExpr? = null)

    /** Grade de quantização: 12 unidades por semínima, semicolcheia/tercina/sextina escolhida por semínima. */
    private class Quant(val div: Double, val modes: Map<Int, Int>) {
        fun stepOf(beat: Int): Int = when (modes[beat]) { 3 -> 4; 6 -> 2; else -> 3 }
        fun q(tick: Long): Int {
            val x = tick / div
            val beat = floor(x + BEAT_LOOKAHEAD).toInt()
            val step = stepOf(beat)
            return beat * UNITS_PER_QUARTER + ((x - beat) * UNITS_PER_QUARTER / step).roundToLong().toInt() * step
        }
    }

    /** Onsets quantizados → segmentos (nota/acorde ou pausa) em toda a linha do tempo de uma voz. */
    private fun segmentsOf(notes: List<MidiNote>, qz: Quant, kind: Kind, tuning: IntArray, endSlot: Int, legatoSlots: Int,
                           rule: LegatoRule?, secondVoice: Boolean): List<Segment> {
        if (notes.isEmpty()) return listOf(Segment(0, endSlot, null, null))
        val byOnset = notes.groupBy { qz.q(it.start) }.toSortedMap()
        val onsets = byOnset.keys.toList()
        val chords = onsets.map { s -> byOnset.getValue(s).map { it.key }.distinct().toIntArray() }
        val fingerings = if (tuning.isNotEmpty()) StudioFretResolver.resolve(chords, tuning) else null
        val segments = ArrayList<Segment>()
        var cursor = 0
        for (i in onsets.indices) {
            val s = onsets[i].coerceAtMost(endSlot - 1)
            if (s < cursor) continue
            if (s > cursor) segments.add(Segment(cursor, s, null, null))
            val group = byOnset.getValue(onsets[i])
            val maxEnd = group.maxOf { qz.q(it.end) }
            val nextOnset = onsets.getOrNull(i + 1) ?: endSlot
            var e = maxOf(s + qz.stepOf(s / UNITS_PER_QUARTER), minOf(maxEnd, nextOnset, endSlot))
            val fill = when {
                secondVoice -> 0
                kind == Kind.DRUMS -> (if (legatoSlots > 0) 4 else 0) * 3
                rule == null -> legatoSlots * 3
                rule.keepTupletRests && qz.stepOf(s / UNITS_PER_QUARTER) != 3 -> 0
                else -> rule.slots * 3
            }
            if (fill > 0 && nextOnset - e in 1..fill) e = minOf(nextOnset, endSlot)
            segments.add(Segment(s, e, chords[i], fingerings?.get(i), exprOf(group)))
            cursor = e
        }
        if (cursor < endSlot) segments.add(Segment(cursor, endSlot, null, null))
        return segments
    }

    /** Expressão do segmento: bend/vibrato só em nota isolada; Let Ring vale para o acorde inteiro. */
    private fun exprOf(group: List<MidiNote>): TxExpr? {
        if (group.size == 1) return group[0].expr
        return if (group.any { it.expr?.letRing == true }) TxExpr(letRing = true) else null
    }

    /** Escreve os segmentos que caem no compasso [barStart, barEnd) na voz. Voz 2 sem nota no compasso fica vazia. */
    private fun writeBar(voice: Voice, barStart: Int, barEnd: Int, segments: List<Segment>, kind: Kind, track: Track, qz: Quant,
                         hideRests: Boolean) {
        if (hideRests && segments.none { it.keys != null && it.start < barEnd && it.end > barStart }) {
            val empty = Beat()
            empty.isEmpty = true
            voice.addBeat(empty)
            return
        }
        for (seg in segments) {
            val s = maxOf(seg.start, barStart)
            val e = minOf(seg.end, barEnd)
            if (e <= s) continue
            var p = s
            while (p < e) {
                // Trecho de mesma grade: semicolcheias retas até a próxima semínima em quiáltera (ou o fim)
                val beatIdx = p / UNITS_PER_QUARTER
                val step = qz.stepOf(beatIdx)
                val pieces: List<Int>
                if (step == 3) {
                    var r = p
                    while (r < e && qz.stepOf(r / UNITS_PER_QUARTER) == 3) r = minOf(e, (r / UNITS_PER_QUARTER + 1) * UNITS_PER_QUARTER)
                    pieces = decompose((r - p) / 3).map { it * 3 }
                } else {
                    val r = minOf(e, (beatIdx + 1) * UNITS_PER_QUARTER)
                    pieces = List((r - p) / step) { step }
                }
                if (pieces.isEmpty()) break
                for (units in pieces) {
                    val beat = Beat()
                    if (units % 3 == 0) applyUnits(beat, units / 3) else applyTuplet(beat, units)
                    val continuation = p != seg.start
                    if (seg.keys != null && !(continuation && kind == Kind.DRUMS)) {
                        addNotes(beat, kind, seg, tied = continuation, track = track)
                    }
                    voice.addBeat(beat)
                    p += units
                }
            }
        }
    }

    /**
     * @param legatoSlots v7.4 (transcrição): pausa de até N semicolcheias entre duas notas é absorvida pela nota
     * anterior — a TAB não fica picotada de pausas de 1/16 que o ouvido não percebe (na bateria, até 1 tempo).
     */
    /**
     * [tuplets] (v7.4.11): cada semínima escolhe a própria grade pelos ataques de todas as faixas — semicolcheias retas,
     * tercinas de colcheia ou sextinas (semicolcheia suingada 0, ⅓, ½, ⅚). Sem isso, tudo vai para semicolcheias.
     * Internamente a linha do tempo usa 12 unidades por semínima (semicolcheia = 3, tercina = 4, sextina = 2).
     */
    /**
     * v6.7: legato de uma faixa. [slots] = semicolcheias de pausa absorvidas pela nota anterior; [keepTupletRests] = nos
     * tempos em tercina/sextina nenhuma pausa é absorvida (a pausa de 1/6 de tempo do shuffle continua escrita).
     */
    class LegatoRule(val slots: Int, val keepTupletRests: Boolean = false)

    fun toScore(parsed: Parsed, title: String, artist: String, legatoSlots: Int = 0, tuplets: Boolean = false,
                legatoByTrack: Map<Int, LegatoRule> = emptyMap()): Score {
        require(parsed.notes.isNotEmpty()) { "O MIDI não tem notas" }
        val div = parsed.division.toDouble()
        // A bateria dita a subdivisão: ataques de notas com altura (Basic Pitch) oscilam demais e inventavam
        // quiálteras numa música reta (Kiss: 119 de 489 semínimas, F1 exato da guitarra 0,265 → 0,231)
        val modes: Map<Int, Int> = if (tuplets) beatModes(parsed.notes.filter { it.channel == 9 }.map { it.start / div }) else emptyMap()
        val qz = Quant(div, modes)
        fun q(tick: Long): Int = qz.q(tick)

        // Compassos (mudanças de fórmula aplicadas no compasso em que caem)
        val lastSlot = parsed.notes.maxOf { max(q(it.end), q(it.start) + 1) }
        val bars = ArrayList<BarSlot>()
        var slot = 0
        var num = 4
        var den = 4
        val sigs = parsed.timeSigs.map { Triple(q(it.first), it.second.coerceIn(1, 32), if (it.third in listOf(2, 4, 8, 16)) it.third else 4) }
        while (slot < lastSlot && bars.size < MAX_BARS) {
            sigs.lastOrNull { it.first <= slot }?.let { num = it.second; den = it.third }
            val len = max(1, num * 4 * UNITS_PER_QUARTER / den)
            bars.add(BarSlot(slot, len, num, den))
            slot += len
        }
        if (bars.isEmpty()) bars.add(BarSlot(0, 4 * UNITS_PER_QUARTER, 4, 4))
        val endSlot = bars.last().start + bars.last().length

        val score = Score()
        score.title = title
        score.artist = artist
        val firstTempo = parsed.tempos.firstOrNull()?.second ?: 120.0
        // v7.4 (alphaTab 1.8): Score.tempo é lido do 1º tempoAutomation (o 1º compasso sempre recebe um abaixo)
        var lastTempo = -1.0
        for (b in bars) {
            val mb = MasterBar()
            mb.timeSignatureNumerator = b.num.toDouble()
            mb.timeSignatureDenominator = b.den.toDouble()
            val tempoHere = parsed.tempos.lastOrNull { q(it.first) <= b.start }?.second ?: firstTempo
            if (tempoHere != lastTempo) {
                mb.tempoAutomations.push(Automation.buildTempoAutomation(false, 0.0, tempoHere, 2.0))
                lastTempo = tempoHere
            }
            score.addMasterBar(mb)
        }

        // Partes = (faixa MIDI, canal)
        val parts = parsed.notes.groupBy { it.track to it.channel }.entries
            .sortedWith(compareBy({ it.key.second == 9 }, { it.key.first }, { it.key.second }))
            .take(MAX_PARTS)
        var nextChannel = 0
        for ((key, notes) in parts) {
            val (trackIdx, ch) = key
            val percussion = ch == 9
            val program = parsed.programs[key] ?: 0
            val kind = when {
                percussion -> Kind.DRUMS
                program in 24..31 -> Kind.GUITAR
                program in 32..39 -> Kind.BASS
                program in 0..7 -> Kind.KEYS
                else -> Kind.OTHER
            }
            val track = Track()
            track.name = parsed.trackNames[trackIdx]?.takeIf { it.isNotBlank() } ?: kind.label
            track.shortName = kind.label
            track.playbackInfo.program = program.toDouble()
            val outCh = if (percussion) 9 else { if (nextChannel == 9) nextChannel++; nextChannel++.coerceAtMost(15) }
            track.playbackInfo.primaryChannel = outCh.toDouble()
            track.playbackInfo.secondaryChannel = outCh.toDouble()
            score.addTrack(track)
            val rule = legatoByTrack[trackIdx]
            // v7.6.8: teclado em pauta dupla (Sol + Fá, divisão em C4 = MIDI 60); as outras pistas seguem numa pauta
            val split = if (kind == Kind.KEYS) KeysStaff.split(notes.map { it.key }) else null
            if (split == null) fillStaff(track, kind, notes, bars, qz, endSlot, legatoSlots, rule, null)
            else {
                fillStaff(track, kind, notes.filter { it.key >= split }, bars, qz, endSlot, legatoSlots, rule, Clef.G2)
                fillStaff(track, kind, notes.filter { it.key < split }, bars, qz, endSlot, legatoSlots, rule, Clef.F4)
            }
        }
        score.finish(Settings())
        return score
    }

    private enum class Kind(val label: String) { DRUMS("Bateria"), GUITAR("Guitarra"), BASS("Baixo"), KEYS("Teclado"), OTHER("Instrumento") }

    /** Uma pauta da faixa (v7.6.8: extraído do toScore; o teclado chama duas vezes, uma por clave). */
    private fun fillStaff(track: Track, kind: Kind, notes: List<MidiNote>, bars: List<BarSlot>, qz: Quant, endSlot: Int,
                          legatoSlots: Int, rule: LegatoRule?, clef: Clef?) {
        val staff = Staff()
        when (kind) {
            Kind.DRUMS -> { staff.isPercussion = true; staff.showTablature = false; staff.showStandardNotation = true }
            // v6.6 (E2): afinação pela nota mais grave da pista — com a afinação padrão fixa, acorde com nota abaixo
            // da 6ª corda virava só a nota aguda e nota solta subia 1 oitava (Kiss: 65 notas perdidas; Spring: 33
            // notas do baixo uma oitava acima)
            Kind.GUITAR -> StudioTabTuning.tuningFor(6, notes.minOf { it.key })?.let { staff.stringTuning = it }
            Kind.BASS -> StudioTabTuning.tuningFor(4, notes.minOf { it.key })?.let { staff.stringTuning = it }
            Kind.KEYS, Kind.OTHER -> staff.showTablature = false
        }
        track.addStaff(staff)
        val tuning = if (kind == Kind.GUITAR || kind == Kind.BASS) {
            val t = staff.tuning
            val n = t.length.toInt()
            IntArray(n) { t[n - 1 - it].toInt() }
        } else IntArray(0)
        // v7.4 (f): sustentação sobre os ataques seguintes vai para a Voz 2 inteira (só nas pautas; na TAB é Let Ring)
        val second = if (kind == Kind.OTHER || kind == Kind.KEYS) notes.filter { it.expr?.voice2 == true } else emptyList()
        val layers = if (second.isEmpty()) listOf(notes) else listOf(notes.filter { it.expr?.voice2 != true }, second)
        val segLists = layers.mapIndexed { li, ns -> segmentsOf(ns, qz, kind, tuning, endSlot, legatoSlots, rule, li > 0) }
        val barClef = clef ?: when (kind) {
            Kind.BASS -> Clef.F4
            Kind.DRUMS -> Clef.Neutral
            else -> null
        }
        for (b in bars) {
            val bar = Bar()
            if (barClef != null) bar.clef = barClef
            staff.addBar(bar)
            segLists.forEachIndexed { li, segs ->
                val voice = Voice()
                bar.addVoice(voice)
                writeBar(voice, b.start, b.start + b.length, segs, kind, track, qz, hideRests = li > 0)
            }
        }
    }

    private fun addNotes(beat: Beat, kind: Kind, seg: Segment, tied: Boolean, track: Track) {
        val keys = seg.keys ?: return
        when (kind) {
            Kind.DRUMS -> for (k in keys) {
                val n = Note()
                n.percussionArticulation = StudioEditor.explicitArticulationIndex(track, k).toDouble()
                beat.addNote(n)
            }
            Kind.GUITAR, Kind.BASS -> {
                val frets = seg.fingering?.frets ?: return
                for (stringIdx in frets.indices) {
                    if (frets[stringIdx] < 0) continue
                    val n = Note()
                    n.string = (stringIdx + 1).toDouble()
                    n.fret = frets[stringIdx].toDouble()
                    n.isTieDestination = tied
                    applyExpr(n, seg.expr, tied)
                    beat.addNote(n)
                }
            }
            Kind.KEYS, Kind.OTHER -> for (k in keys) {
                val n = Note()
                n.octave = (k / 12).toDouble()
                n.tone = (k % 12).toDouble()
                n.isTieDestination = tied
                applyExpr(n, seg.expr, tied)
                beat.addNote(n)
            }
        }
    }

    /** v7.4: Let Ring, vibrato e bend (pontos 0–60 em quartos de tom) na nota; continuação ligada só herda o Let Ring. */
    private fun applyExpr(n: Note, e: TxExpr?, tied: Boolean) {
        if (e == null) return
        if (e.letRing) n.isLetRing = true
        if (tied) return
        if (e.vibrato) n.vibrato = VibratoType.Slight
        val b = e.bend ?: return
        var i = 0
        while (i + 1 < b.size) {
            n.addBendPoint(BendPoint(b[i].toDouble(), b[i + 1].toDouble()))
            i += 2
        }
    }

    /** Divide [sixteenths] em figuras representáveis (semibreve ... semicolcheia, com ponto). */
    private fun decompose(sixteenths: Int): List<Int> {
        val out = ArrayList<Int>()
        var rest = sixteenths
        val values = intArrayOf(16, 12, 8, 6, 4, 3, 2, 1)
        while (rest > 0) {
            val v = values.first { it <= rest }
            out.add(v)
            rest -= v
        }
        return out
    }

    /** Tercina de colcheia (4 unidades) ou de semicolcheia (2 unidades): quiáltera 3:2. */
    private fun applyTuplet(beat: Beat, units: Int) {
        beat.duration = StudioEditor.durationOf(if (units >= 4) 8 else 16)
        beat.dots = 0.0
        beat.tupletNumerator = 3.0
        beat.tupletDenominator = 2.0
        beat.isEmpty = false
    }

    private const val UNITS_PER_QUARTER = 12
    /** Ataque adiantado até 6% de semínima ainda pertence à semínima seguinte. */
    private const val BEAT_LOOKAHEAD = 0.06

    private const val MIN_TUPLET_FRACTION = 0.05
    private val GRID_STRAIGHT = doubleArrayOf(0.0, 0.25, 0.5, 0.75, 1.0)
    private val GRID_TRIPLET = doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3, 1.0)
    private val GRID_SEXTUPLET = doubleArrayOf(0.0, 1.0 / 6, 1.0 / 3, 0.5, 2.0 / 3, 5.0 / 6, 1.0)

    private fun gridCost(f: List<Double>, g: DoubleArray): Double = f.sumOf { x -> g.minOf { (it - x) * (it - x) } }

    /**
     * Grade de cada semínima (3 = tercina, 6 = sextina; ausente = semicolcheias). Só troca com evidência: um ataque
     * numa posição que a semicolcheia não tem (⅙, ⅓, ⅔, ⅚) e erro quadrático menor que metade do reto. No banco de
     * testes: 0 semínimas trocadas em levadas retas; levada suingada sintética F1 ritmo 0,72 → 0,99. Só com bateria.
     */
    internal fun beatModes(quarters: List<Double>): Map<Int, Int> {
        val byBeat = quarters.groupBy { floor(it + BEAT_LOOKAHEAD).toInt() }
        val out = HashMap<Int, Int>()
        for ((beat, xs) in byBeat) {
            val f = xs.map { it - beat }
            val odd = f.count { x ->
                doubleArrayOf(1.0 / 6, 1.0 / 3, 2.0 / 3, 5.0 / 6).any { kotlin.math.abs(x - it) < 0.06 } &&
                    GRID_STRAIGHT.none { kotlin.math.abs(x - it) <= 0.06 }
            }
            if (odd == 0) continue
            val cs = gridCost(f, GRID_STRAIGHT)
            val ct = gridCost(f, GRID_TRIPLET)
            val cx = gridCost(f, GRID_SEXTUPLET)
            if (ct < 0.5 * cs && ct <= 1.5 * cx) out[beat] = 3 else if (cx < 0.5 * cs) out[beat] = 6
        }
        // Portão da música: semínimas ternárias isoladas numa levada reta são ruído (Kiss: 7 de 473 → nenhuma)
        return if (out.size >= max(4.0, MIN_TUPLET_FRACTION * byBeat.size)) out else emptyMap()
    }

    private fun applyUnits(beat: Beat, units: Int) {
        val (value, dotted) = when (units) {
            16 -> 1 to false
            12 -> 2 to true
            8 -> 2 to false
            6 -> 4 to true
            4 -> 4 to false
            3 -> 8 to true
            2 -> 8 to false
            else -> 16 to false
        }
        beat.duration = StudioEditor.durationOf(value)
        beat.dots = if (dotted) 1.0 else 0.0
        beat.isEmpty = false
    }
}

/**
 * v6.6 (E2) — Afinação da TAB escolhida pela nota mais grave da pista (presets do próprio alphaTab).
 * Guitarra: padrão (Mi2 = 40) → Drop D (Ré2 = 38) → Drop C (Dó2 = 36, o limite do filtro de extensão do MuScriptor).
 * Baixo: 4 cordas (Mi1 = 28) → 5 cordas (Si0 = 23).
 */
object StudioTabTuning {
    const val DROP_D = "Guitar Dropped D Tuning"
    const val DROP_C = "Guitar Dropped C Tuning"

    /** Nome do preset de guitarra (null = afinação padrão). */
    fun guitarPreset(lowest: Int): String? = when {
        lowest >= 40 -> null
        lowest >= 38 -> DROP_D
        else -> DROP_C
    }

    /** Cordas do baixo. */
    fun bassStrings(lowest: Int): Int = if (lowest >= 28) 4 else 5

    /** [strings] = 6 (guitarra) ou 4 (baixo, vira 5 se preciso). */
    fun tuningFor(strings: Int, lowest: Int): Tuning? {
        if (strings == 4) return Tuning.getDefaultTuningFor(bassStrings(lowest).toDouble())
        val name = guitarPreset(lowest) ?: return Tuning.getDefaultTuningFor(strings.toDouble())
        val presets = Tuning.getPresetsFor(strings.toDouble())
        for (i in 0 until presets.length.toInt()) if (presets[i].name == name) return presets[i]
        return Tuning.getDefaultTuningFor(strings.toDouble())
    }
}

/**
 * v7.0 Estúdio — cifras ChordPro (`[C]letra`, `{title:}`, `{soc}`) e TXT (acordes sobre a letra), com
 * transposição. A cifra fica em `studio/<songId>/cifra.txt` (formato "acordes sobre a letra").
 */
object StudioChordPro {
    private val CHORD = Regex("^[A-G](#|b)?(m|maj|min|dim|aug|sus|add|M)?[0-9]*(\\([^)]*\\))?((sus|add|maj|M|b|#)?[0-9]*)*(/[A-G](#|b)?)?$")
    private val SHARPS = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLATS = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    data class Sheet(val title: String, val artist: String, val lines: List<String>)

    fun looksLikeChordPro(text: String): Boolean =
        Regex("\\[[A-G][^\\]]{0,8}\\]").containsMatchIn(text) || Regex("\\{(title|t|soc|start_of_chorus)").containsMatchIn(text)

    /** Converte ChordPro ou TXT em linhas "acordes sobre a letra". */
    fun parse(text: String): Sheet {
        val src = text.replace("\r\n", "\n").replace('\r', '\n')
        if (!looksLikeChordPro(src)) return Sheet("", "", src.lines().map { it.trimEnd() }.dropLastWhile { it.isBlank() })
        var title = ""
        var artist = ""
        val out = ArrayList<String>()
        for (raw in src.lines()) {
            val line = raw.trimEnd()
            val directive = Regex("^\\{\\s*([a-zA-Z_]+)\\s*(:\\s*(.*))?}\\s*$").find(line.trim())
            if (directive != null) {
                val name = directive.groupValues[1].lowercase()
                val value = directive.groupValues[3].trim()
                when (name) {
                    "title", "t" -> title = value
                    "artist", "subtitle", "st" -> if (artist.isBlank()) artist = value
                    "comment", "c", "ci", "comment_italic" -> out.add("($value)")
                    "soc", "start_of_chorus" -> out.add("[Refrão]")
                    "eoc", "end_of_chorus" -> out.add("")
                    "sov", "start_of_verse" -> out.add("")
                }
                continue
            }
            if (!line.contains('[')) { out.add(line); continue }
            val chords = StringBuilder()
            val lyric = StringBuilder()
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (c == '[') {
                    val close = line.indexOf(']', i)
                    if (close > i) {
                        val chord = line.substring(i + 1, close)
                        while (chords.length < lyric.length) chords.append(' ')
                        if (chords.isNotEmpty() && chords.last() != ' ') chords.append(' ')
                        chords.append(chord)
                        i = close + 1
                        continue
                    }
                }
                lyric.append(c)
                i++
            }
            if (chords.isNotBlank()) out.add(chords.toString().trimEnd())
            if (lyric.isNotBlank()) out.add(lyric.toString().trimEnd())
        }
        return Sheet(title, artist, out.dropLastWhile { it.isBlank() })
    }

    fun isChordLine(line: String): Boolean {
        val tokens = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        return tokens.any { CHORD.matches(it) } &&
            tokens.all { CHORD.matches(it) || it == "|" || it == "-" || it.startsWith("(") }
    }

    fun transposeLine(line: String, semitones: Int, preferFlats: Boolean): String {
        if (semitones % 12 == 0 || !isChordLine(line)) return line
        val sb = StringBuilder()
        var i = 0
        while (i < line.length) {
            if (line[i] == ' ') { sb.append(' '); i++; continue }
            var j = i
            while (j < line.length && line[j] != ' ') j++
            val token = line.substring(i, j)
            val replaced = if (CHORD.matches(token)) transposeChord(token, semitones, preferFlats) else token
            sb.append(replaced)
            // mantém o alinhamento: compensa diferença de tamanho nos espaços seguintes
            var k = j
            var spaces = 0
            while (k < line.length && line[k] == ' ') { spaces++; k++ }
            val adjust = token.length - replaced.length
            if (k < line.length) repeat(maxOf(1, spaces + adjust)) { sb.append(' ') }
            i = k
        }
        return sb.toString()
    }

    fun transposeChord(chord: String, semitones: Int, preferFlats: Boolean): String {
        val slash = chord.indexOf('/')
        val main = if (slash >= 0) chord.substring(0, slash) else chord
        val bass = if (slash >= 0) chord.substring(slash + 1) else null
        return transposeRoot(main, semitones, preferFlats) + (bass?.let { "/" + transposeRoot(it, semitones, preferFlats) } ?: "")
    }

    private fun transposeRoot(text: String, semitones: Int, preferFlats: Boolean): String {
        val rootLen = if (text.length > 1 && (text[1] == '#' || text[1] == 'b')) 2 else 1
        val root = text.substring(0, rootLen)
        val idx = SHARPS.indexOf(root).takeIf { it >= 0 } ?: FLATS.indexOf(root)
        if (idx < 0) return text
        val n = ((idx + semitones) % 12 + 12) % 12
        return (if (preferFlats) FLATS[n] else SHARPS[n]) + text.substring(rootLen)
    }
}

/**
 * v7.6.8 — pauta dupla do teclado (Sol + Fá). Divide em C4 (MIDI 60) quando há notas dos dois lados; teclado todo
 * agudo ou todo grave fica numa pauta só (null). Antes o piano de *Abandoned* saía inteiro na clave de sol, com a mão
 * esquerda 5 linhas suplementares abaixo, por cima das dinâmicas.
 */
internal object KeysStaff {
    const val SPLIT = 60

    fun split(keys: List<Int>): Int? {
        if (keys.isEmpty()) return null
        val low = keys.count { it < SPLIT }
        return if (low == 0 || low == keys.size) null else SPLIT
    }
}
