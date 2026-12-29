package com.stagereaper.console

import alphaTab.Settings
import alphaTab.core.ecmaScript.Uint8Array
import alphaTab.exporter.Gp7Exporter
import alphaTab.midi.AlphaSynthMidiFileHandler
import alphaTab.midi.MidiFile
import alphaTab.midi.MidiFileGenerator
import alphaTab.model.Beat
import alphaTab.model.Chord
import alphaTab.model.Duration
import alphaTab.model.Note
import alphaTab.model.InstrumentArticulation
import alphaTab.model.MusicFontSymbol
import alphaTab.model.Score
import alphaTab.model.Track
import kotlin.math.abs
import kotlin.math.max

/**
 * v7.0 Estúdio — edição por toque (Etapa 7.3).
 *
 * Toda edição segue o mesmo ciclo, seguro para o renderizador do alphaTab (que desenha numa thread própria):
 * 1. abre uma CÓPIA da partitura a partir dos bytes atuais;
 * 2. aplica a operação na cópia;
 * 3. exporta a cópia em Guitar Pro 7 (`score.gp`, formato canônico) e reabre — o alphaTab recalcula tudo.
 * Os bytes de cada versão alimentam o Desfazer/Refazer e o projeto salvo (incluído no Backup .ZIP).
 */
object StudioEditor {
    private const val TICKS_PER_QUARTER = 960.0
    const val MAX_FRET = 24

    /** Posição de uma batida: faixa / pauta / compasso / voz / batida (índices do alphaTab). */
    data class BeatRef(val track: Int, val staff: Int = 0, val bar: Int, val voice: Int = 0, val beat: Int)

    /** Situação do compasso editado em relação à fórmula de compasso. */
    data class BarCheck(val filledTicks: Double, val expectedTicks: Double) {
        val diff: Double get() = filledTicks - expectedTicks
        val complete: Boolean get() = abs(diff) < 1.0
        fun label(): String = when {
            complete -> "Compasso completo"
            diff < 0 -> "Falta ${ticksLabel(-diff)}"
            else -> "Sobra ${ticksLabel(diff)}"
        }
    }

    // ------------------------------------------------------------------
    // Bytes <-> partitura
    // ------------------------------------------------------------------

    fun exportGp(score: Score): ByteArray {
        StudioAlphaTabCompat.ensure()
        return Gp7Exporter().export(score, Settings()).toByteArray()
    }

    /** MIDI (SMF) da partitura no andamento do arquivo — para levar a outros apps/DAWs. */
    fun exportMidi(score: Score): ByteArray {
        val midi = MidiFile()
        val generator = MidiFileGenerator(score, Settings(), AlphaSynthMidiFileHandler(midi, true))
        generator.generate()
        return midi.toBinary().toByteArray()
    }

    /** Aplica [op] numa cópia e devolve (bytes .gp, partitura recarregada). Rodar fora da UI thread. */
    fun edit(currentBytes: ByteArray, op: (Score) -> Unit): Pair<ByteArray, Score> {
        val copy = ScoreStorage.parseScore(currentBytes)
        op(copy)
        val out = exportGp(copy)
        return out to ScoreStorage.parseScore(out)
    }

    private fun Uint8Array.toByteArray(): ByteArray {
        val n = length.toInt()
        return ByteArray(n) { this[it].toInt().toByte() }
    }

    // ------------------------------------------------------------------
    // Navegação
    // ------------------------------------------------------------------

    fun beatAt(score: Score, ref: BeatRef): Beat? = runCatching {
        val track = score.tracks[ref.track]
        val staff = track.staves[ref.staff]
        val bar = staff.bars[ref.bar]
        val voice = bar.voices[ref.voice]
        voice.beats[ref.beat]
    }.getOrNull()

    fun refOf(beat: Beat): BeatRef {
        val voice = beat.voice
        val bar = voice.bar
        val staff = bar.staff
        return BeatRef(staff.track.index.toInt(), staff.index.toInt(), bar.index.toInt(), voice.index.toInt(), beat.index.toInt())
    }

    /** Batida vizinha (atravessa compassos). */
    fun step(score: Score, ref: BeatRef, delta: Int): BeatRef {
        val staff = runCatching { score.tracks[ref.track].staves[ref.staff] }.getOrNull() ?: return ref
        var bar = ref.bar
        var beat = ref.beat + delta
        val barCount = staff.bars.length.toInt()
        while (bar in 0 until barCount) {
            val count = staff.bars[bar].voices[ref.voice].beats.length.toInt()
            if (beat in 0 until count) return ref.copy(bar = bar, beat = beat)
            if (beat < 0) {
                bar--
                if (bar < 0) break
                beat += staff.bars[bar].voices[ref.voice].beats.length.toInt()
            } else {
                beat -= count
                bar++
            }
        }
        return ref
    }

    fun checkBar(score: Score, ref: BeatRef): BarCheck? = runCatching {
        val bar = score.tracks[ref.track].staves[ref.staff].bars[ref.bar]
        val expected = bar.masterBar.calculateDuration(false)
        var filled = 0.0
        for (b in bar.voices[ref.voice].beats) filled += b.playbackDuration
        BarCheck(filled, expected)
    }.getOrNull()

    fun isPercussion(score: Score, trackIndex: Int): Boolean = runCatching {
        score.tracks[trackIndex].staves[0].isPercussion
    }.getOrDefault(false)

    fun stringCount(score: Score, trackIndex: Int): Int = runCatching {
        score.tracks[trackIndex].staves[0].tuning.length.toInt()
    }.getOrDefault(0)

    /** Afinação em MIDI, índice 0 = corda 1 do alphaTab (a mais GRAVE). */
    fun tuningLowToHigh(score: Score, trackIndex: Int): IntArray = runCatching {
        val t = score.tracks[trackIndex].staves[0].tuning
        val n = t.length.toInt()
        IntArray(n) { t[n - 1 - it].toInt() }
    }.getOrDefault(IntArray(0))

    // ------------------------------------------------------------------
    // Operações (sempre na CÓPIA dentro de edit { })
    // ------------------------------------------------------------------

    fun setDuration(score: Score, ref: BeatRef, value: Int) {
        val beat = beatAt(score, ref) ?: return
        beat.duration = durationOf(value)
    }

    fun toggleDot(score: Score, ref: BeatRef) {
        val beat = beatAt(score, ref) ?: return
        beat.dots = if (beat.dots > 0.0) 0.0 else 1.0
    }

    fun toggleTriplet(score: Score, ref: BeatRef) {
        val beat = beatAt(score, ref) ?: return
        if (beat.tupletNumerator == 3.0) {
            beat.tupletNumerator = -1.0
            beat.tupletDenominator = -1.0
        } else {
            beat.tupletNumerator = 3.0
            beat.tupletDenominator = 2.0
        }
    }

    fun makeRest(score: Score, ref: BeatRef) {
        val beat = beatAt(score, ref) ?: return
        for (n in beat.notes.toList()) beat.removeNote(n)
        beat.isEmpty = false
    }

    /** Insere uma pausa de mesma duração depois da batida; devolve a referência da nova. */
    fun insertAfter(score: Score, ref: BeatRef): BeatRef {
        val beat = beatAt(score, ref) ?: return ref
        val newBeat = Beat()
        newBeat.duration = beat.duration
        newBeat.dots = beat.dots
        newBeat.isEmpty = false
        beat.voice.insertBeat(beat, newBeat)
        return ref.copy(beat = ref.beat + 1)
    }

    /** Apaga a batida (se for a única do compasso, vira pausa). */
    fun deleteBeat(score: Score, ref: BeatRef): BeatRef {
        val beat = beatAt(score, ref) ?: return ref
        val voice = beat.voice
        if (voice.beats.length <= 1.0) {
            makeRest(score, ref)
            return ref
        }
        voice.beats.splice(ref.beat.toDouble(), 1.0)
        return ref.copy(beat = max(0, ref.beat - 1))
    }

    /** Liga/desliga a nota da corda [string] (1 = mais grave) na casa [fret]. */
    fun toggleFret(score: Score, ref: BeatRef, string: Int, fret: Int) {
        val beat = beatAt(score, ref) ?: return
        val existing = beat.notes.firstOrNull { it.string.toInt() == string }
        if (existing != null) {
            if (existing.fret.toInt() == fret) {
                beat.removeNote(existing)
                return
            }
            existing.fret = fret.toDouble()
            return
        }
        val note = Note()
        note.string = string.toDouble()
        note.fret = fret.toDouble()
        beat.isEmpty = false
        beat.addNote(note)
    }

    /** v7.2.2: notas da batida como (corda, casa), corda 1 = a mais grave. */
    fun fingeringsAt(score: Score, ref: BeatRef): List<StudyTools.Fingering> = runCatching {
        val beat = beatAt(score, ref) ?: return emptyList()
        beat.notes.toList().filter { it.string.toInt() > 0 }
            .map { StudyTools.Fingering(it.string.toInt(), it.fret.toInt()) }.sortedBy { it.string }
    }.getOrDefault(emptyList())

    /** v7.2.2 (editor rápido na TAB): move a nota da corda [fromString] para [to]. false = nada mudou. */
    fun moveNote(score: Score, ref: BeatRef, fromString: Int, to: StudyTools.Fingering): Boolean {
        val beat = beatAt(score, ref) ?: return false
        val note = beat.notes.firstOrNull { it.string.toInt() == fromString } ?: return false
        if (to.string != fromString && beat.notes.any { it.string.toInt() == to.string }) return false
        if (to.fret !in 0..MAX_FRET || to.string < 1) return false
        note.string = to.string.toDouble()
        note.fret = to.fret.toDouble()
        return true
    }

    /** Liga/desliga uma peça da bateria (número GM) na batida. */
    fun toggleDrum(score: Score, ref: BeatRef, gmKey: Int) {
        val beat = beatAt(score, ref) ?: return
        val track = beat.voice.bar.staff.track
        val existing = beat.notes.firstOrNull { gmOf(track, it) == gmKey }
        if (existing != null) {
            beat.removeNote(existing)
            return
        }
        val note = Note()
        note.percussionArticulation = articulationIndexFor(track, gmKey).toDouble()
        beat.isEmpty = false
        beat.addNote(note)
    }

    fun drumKeysAt(score: Score, ref: BeatRef): Set<Int> {
        val beat = beatAt(score, ref) ?: return emptySet()
        val track = beat.voice.bar.staff.track
        return beat.notes.mapNotNull { gmOf(track, it) }.toSet()
    }

    fun setChord(score: Score, ref: BeatRef, name: String?) {
        val beat = beatAt(score, ref) ?: return
        val clean = name?.trim().orEmpty()
        if (clean.isEmpty()) {
            beat.chordId = null
            return
        }
        val staff = beat.voice.bar.staff
        val id = "sr_" + clean.replace(Regex("[^A-Za-z0-9#b+/]"), "_")
        val chord = Chord()
        chord.name = clean
        chord.showDiagram = false
        chord.showName = true
        staff.addChord(id, chord)
        beat.chordId = id
    }

    fun setLyric(score: Score, ref: BeatRef, text: String?) {
        val beat = beatAt(score, ref) ?: return
        val clean = text?.trim().orEmpty()
        beat.lyrics = if (clean.isEmpty()) null else alphaTab.collections.List(clean)
    }

    /**
     * Distribui sílabas (separadas por espaço; "-" marca sílaba que continua) pelas batidas COM NOTA a partir
     * de [ref]. Devolve a referência da última batida preenchida.
     */
    fun distributeLyrics(score: Score, ref: BeatRef, text: String): BeatRef {
        val syllables = splitSyllables(text)
        var current: BeatRef? = ref
        var last = ref
        var guard = 0
        for (s in syllables) {
            // avança até uma batida com nota
            while (current != null && guard < 100_000) {
                guard++
                val b = beatAt(score, current)
                if (b != null && b.notes.length > 0.0) break
                val next = step(score, current, 1)
                current = if (next == current) null else next
            }
            val target = current ?: break
            setLyric(score, target, s)
            last = target
            val next = step(score, target, 1)
            current = if (next == target) null else next
        }
        return last
    }

    fun splitSyllables(text: String): List<String> =
        text.replace("\n", " ")
            .split(" ")
            .flatMap { word -> word.split(Regex("(?<=-)")) }   // "can-tar" -> "can-", "tar"
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    // ------------------------------------------------------------------
    // Bateria (GM)
    // ------------------------------------------------------------------

    data class DrumPiece(val gm: Int, val label: String)

    val DRUM_PIECES = listOf(
        DrumPiece(49, "Ataque"), DrumPiece(51, "Condução"), DrumPiece(42, "Chimbal F"),
        DrumPiece(46, "Chimbal A"), DrumPiece(48, "Tom 1"), DrumPiece(45, "Tom 2"),
        DrumPiece(38, "Caixa"), DrumPiece(41, "Surdo"), DrumPiece(36, "Bumbo")
    )

    internal fun gmOf(track: Track, note: Note): Int? {
        val idx = note.percussionArticulation.toInt()
        if (idx < 0) return null
        val list = track.percussionArticulations
        return if (idx < list.length.toInt()) list[idx].outputMidiNumber.toInt() else idx
    }

    internal fun articulationIndexFor(track: Track, gm: Int): Int {
        val list = track.percussionArticulations
        if (list.length <= 0.0) return gm   // arquivos GP3-5: o índice É o número GM
        return explicitArticulationIndex(track, gm)
    }

    /**
     * v7.4: índice de articulação SEMPRE explícito (cria a lista da faixa se preciso). Partituras geradas no app
     * (MIDI importado, transcrição) precisam disso: sem lista, o exportador GP7 usa o kit padrão do Guitar Pro e o
     * índice deixa de ser o número GM — a bateria ficava muda e desenhada como notas na clave de Sol.
     */
    internal fun explicitArticulationIndex(track: Track, gm: Int): Int {
        val list = track.percussionArticulations
        for (i in 0 until list.length.toInt()) {
            if (list[i].outputMidiNumber.toInt() == gm) return i
        }
        list.push(articulationFor(gm))
        return list.length.toInt() - 1
    }

    /** Articulações GM (mesmos valores do mapa interno do alphaTab); peças fora do editor ganham uma linha próxima. */
    private fun articulationFor(gm: Int): InstrumentArticulation {
        val black = MusicFontSymbol.NoteheadBlack
        val half = MusicFontSymbol.NoteheadHalf
        val whole = MusicFontSymbol.NoteheadWhole
        val x = MusicFontSymbol.NoteheadXBlack
        return when (gm) {
            36 -> InstrumentArticulation("kickDrum", 7.0, 36.0, black, half, whole)
            38 -> InstrumentArticulation("snare", 3.0, 38.0, black, half, whole)
            41 -> InstrumentArticulation("tom", 5.0, 41.0, black, half, whole)
            45 -> InstrumentArticulation("tom", 4.0, 45.0, black, half, whole)
            48 -> InstrumentArticulation("tom", 2.0, 48.0, black, half, whole)
            42 -> InstrumentArticulation("hiHat", -1.0, 42.0, x, x, x)
            46 -> InstrumentArticulation("hiHat", -1.0, 46.0, MusicFontSymbol.NoteheadCircleX, MusicFontSymbol.NoteheadCircleX, MusicFontSymbol.NoteheadCircleX)
            49 -> InstrumentArticulation("crash", -2.0, 49.0, MusicFontSymbol.NoteheadHeavyX, MusicFontSymbol.NoteheadHeavyX, MusicFontSymbol.NoteheadHeavyX)
            51 -> InstrumentArticulation("ride", 0.0, 51.0, x, x, x)
            35 -> InstrumentArticulation("kickDrum", 8.0, 35.0, black, half, whole)
            37, 39, 40 -> InstrumentArticulation("snare", 3.0, gm.toDouble(), if (gm == 37) x else black, half, whole)
            43 -> InstrumentArticulation("tom", 6.0, 43.0, black, half, whole)
            44 -> InstrumentArticulation("hiHat", 9.0, 44.0, x, x, x)
            47, 50 -> InstrumentArticulation("tom", if (gm == 47) 3.0 else 1.0, gm.toDouble(), black, half, whole)
            52, 55, 57 -> InstrumentArticulation("crash", -2.0, gm.toDouble(), MusicFontSymbol.NoteheadHeavyX, MusicFontSymbol.NoteheadHeavyX, MusicFontSymbol.NoteheadHeavyX)
            53, 59 -> InstrumentArticulation("ride", 0.0, gm.toDouble(), x, x, x)
            else -> InstrumentArticulation("percussion", 1.0, gm.toDouble(), black, half, whole)
        }
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    fun durationOf(value: Int): Duration = when (value) {
        1 -> Duration.Whole
        2 -> Duration.Half
        4 -> Duration.Quarter
        8 -> Duration.Eighth
        16 -> Duration.Sixteenth
        32 -> Duration.ThirtySecond
        else -> Duration.Quarter
    }

    fun durationValue(beat: Beat): Int = beat.duration.value

    private fun ticksLabel(ticks: Double): String {
        val sixteenths = ticks / (TICKS_PER_QUARTER / 4.0)
        return when {
            abs(sixteenths - sixteenths.toInt()) < 0.01 -> "${sixteenths.toInt()}/16"
            else -> String.format(java.util.Locale.US, "%.1f/16", sixteenths)
        }
    }
}

/**
 * Resolvedor de braço por programação dinâmica (Viterbi): escolhe corda/casa para cada nota/acorde
 * minimizando saltos de posição, abertura de mão e casas altas. Usado na importação de .mid e, na Etapa 7.4,
 * na transcrição automática do VS.
 */
object StudioFretResolver {
    /** Uma posição: casa por corda (índice 0 = corda mais grave), -1 = corda sem nota. */
    class Fingering(val frets: IntArray) {
        val fretted: List<Int> get() = frets.filter { it > 0 }
        val position: Double get() = fretted.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        val span: Int get() = fretted.takeIf { it.size > 1 }?.let { it.max() - it.min() } ?: 0
    }

    /**
     * @param events cada item = notas MIDI simultâneas.
     * @param tuningLowToHigh afinação, índice 0 = corda mais grave.
     * @return uma digitação por evento (notas fora da extensão do instrumento ficam de fora).
     */
    fun resolve(events: List<IntArray>, tuningLowToHigh: IntArray, maxFret: Int = StudioEditor.MAX_FRET): List<Fingering> {
        if (events.isEmpty() || tuningLowToHigh.isEmpty()) return events.map { Fingering(IntArray(tuningLowToHigh.size) { -1 }) }
        val candidates = events.map { candidatesFor(it, tuningLowToHigh, maxFret) }
        val n = events.size
        val cost = Array(n) { DoubleArray(candidates[it].size) }
        val back = Array(n) { IntArray(candidates[it].size) }
        for (j in candidates[0].indices) cost[0][j] = localCost(candidates[0][j])
        for (i in 1 until n) {
            for (j in candidates[i].indices) {
                var best = Double.MAX_VALUE
                var bestK = 0
                for (k in candidates[i - 1].indices) {
                    val c = cost[i - 1][k] + transitionCost(candidates[i - 1][k], candidates[i][j])
                    if (c < best) { best = c; bestK = k }
                }
                cost[i][j] = best + localCost(candidates[i][j])
                back[i][j] = bestK
            }
        }
        val out = arrayOfNulls<Fingering>(n)
        var j = cost[n - 1].indices.minByOrNull { cost[n - 1][it] } ?: 0
        for (i in n - 1 downTo 0) {
            out[i] = candidates[i][j]
            j = back[i][j]
        }
        return out.map { it!! }
    }

    /**
     * Custo de uma digitação isolada. Calibrado na bancada da Fase 7.4 com o riff do Kiss (.gp3): reproduz
     * E8/A10/D10 → E10/A12/D12 em vez de formas abertas com corda pulada.
     */
    private fun localCost(f: Fingering): Double {
        var c = f.span * 1.5
        for (fr in f.frets) if (fr > 12) c += (fr - 12) * 0.35
        if (f.span > 4) c += (f.span - 4) * 6.0
        val used = f.frets.indices.filter { f.frets[it] >= 0 }
        if (used.size > 1) {
            c += 4.0 * ((used.max() - used.min() + 1) - used.size)          // corda pulada dentro do acorde
            val fretted = used.map { f.frets[it] }.filter { it > 0 }
            val opens = used.count { f.frets[it] == 0 }
            if (fretted.isNotEmpty() && fretted.min() > 4) c += 3.0 * opens  // corda solta com mão em posição alta
            c += 1.0 * opens                                                // acordes: formas móveis
            c += 0.3 * used.min()                                           // fundamental na corda mais grave
        }
        return c
    }

    /** Forma da mão (cordas e casas relativas); nula para nota isolada. */
    private fun shapeOf(f: Fingering): List<Pair<Int, Int>>? {
        val used = f.frets.indices.filter { f.frets[it] >= 0 }
        if (used.size < 2) return null
        val s0 = used.min()
        val f0 = used.minOf { f.frets[it] }
        return used.map { (it - s0) to (f.frets[it] - f0) }
    }

    private fun transitionCost(a: Fingering, b: Fingering): Double {
        var c = if (b.fretted.isEmpty() || a.fretted.isEmpty()) 0.0 else abs(a.position - b.position) * 1.2
        val sa = shapeOf(a)
        val sb = shapeOf(b)
        if (sa != null && sb != null && sa != sb) c += 2.5   // riffs mantêm a mesma forma de mão
        return c
    }

    /** Todas as digitações possíveis do acorde (uma nota por corda), limitadas às 24 de menor custo. */
    private fun candidatesFor(keys: IntArray, tuning: IntArray, maxFret: Int): List<Fingering> {
        val strings = tuning.size
        val out = ArrayList<Fingering>()
        val frets = IntArray(strings) { -1 }
        fun enumerate(sorted: List<Int>) {
            fun place(i: Int) {
                if (out.size > 400) return
                if (i == sorted.size) {
                    out.add(Fingering(frets.copyOf()))
                    return
                }
                val key = sorted[i]
                for (s in 0 until strings) {
                    if (frets[s] >= 0) continue
                    val fret = key - tuning[s]
                    if (fret < 0 || fret > maxFret) continue
                    frets[s] = fret
                    place(i + 1)
                    frets[s] = -1
                }
            }
            place(0)
        }
        val sorted = keys.distinct().sortedDescending().take(strings)
        enumerate(sorted)
        if (out.isEmpty() && sorted.size > 1) {
            // v6.6 (E2): acorde com nota fora do braço — antes sobrava só a nota mais aguda; agora cada nota
            // inalcançável vai para a oitava tocável mais próxima e o acorde inteiro continua na TAB
            enumerate(sorted.map { foldIntoNeck(it, tuning, maxFret) }.distinct().sortedDescending().take(strings))
        }
        if (out.isEmpty()) {
            // Nota fora da extensão: tenta a nota mais aguda sozinha numa oitava alcançável
            val fallback = IntArray(strings) { -1 }
            val key = sorted.firstOrNull() ?: return listOf(Fingering(fallback))
            val k = foldIntoNeck(key, tuning, maxFret)
            for (s in strings - 1 downTo 0) {
                val fret = k - tuning[s]
                if (fret in 0..maxFret) { fallback[s] = fret; break }
            }
            return listOf(Fingering(fallback))
        }
        return out.sortedBy { localCost(it) }.take(24)
    }

    private fun foldIntoNeck(key: Int, tuning: IntArray, maxFret: Int): Int {
        var k = key
        while (k < tuning[0]) k += 12
        while (k - tuning[tuning.size - 1] > maxFret) k -= 12
        return k
    }
}
