package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * v7.6.8 (A) — rótulo das notas do MuScriptor pelo stem que realmente soa. O MuScriptor medium põe a banda quase
 * toda no "piano" (Abandoned: teclado 1762 notas contra 1185 do gabarito; voz F1 0,08, baixo 0,18). Para cada nota
 * não percussiva mede a energia da fundamental + 2º harmônico (±3%) em cada stem do Estúdio HD (baixo, guitarra, voz,
 * piano, outros): se um stem domina ≥ [DOMINANCE]× o segundo, a nota vai para a pista dele (se a altura couber na
 * extensão dela e a pista estiver na transcrição); senão o rótulo do MuScriptor fica. Bancada (Abandoned): teclado
 * 1762 → 1113 (gabarito 1185), voz F1 0,08 → 0,32, baixo 0,18 → 0,33.
 */
internal object MuRelabel {
    const val DOMINANCE = 1.3
    /**
     * V7.5 (S25): o stem vencedor só leva a nota se ela for fundamental DELE — com ≥ [SUB_OCTAVE_RATIO]× a energia
     * uma oitava abaixo, a nota é o 2º harmônico de algo mais grave (baixo dobrando o riff da guitarra no metal) e o
     * rótulo original fica. When The Lights Are Down: 1606 notas Guitarra→Baixo com a regra antiga.
     */
    const val SUB_OCTAVE_RATIO = 1.0
    /**
     * V7.5 (S25 F4): para ir À Voz a nota precisa de dominância real do stem vocal sobre o stem da pista original
     * (≥ 2×, não 1,3×) e não pode cair em cima de uma nota que o MuScriptor já pôs na Voz (a voz principal é
     * monofônica: a sobra virava "Voz 2"). Dragon Ring: 52 Guitarra→Voz, terminando em Voz 97 + Voz 2 50.
     */
    const val VOICE_DOMINANCE = 2.0
    /** Fração da nota coberta por uma nota de voz já existente a partir da qual é conflito. */
    const val VOICE_OVERLAP = 0.3
    /**
     * V7.6 (S25 WTLAD, Guitarra→Baixo 1406 = 40,4%): o stem de baixo sempre "vence" na altura em que o baixo dobra o
     * riff. Bancada (WTLAD 60–90 s, medium): das 357 trocas, 177 caíam no mesmo ataque de uma nota de baixo que o
     * próprio MuScriptor já tinha (dobra) e 211 eram a nota grave de um acorde de guitarra. Com as 2 travas: ~100.
     * Dobra = nota de Baixo do MuScriptor com ataque a ±[DOUBLE_WIN_SEC] e a mesma classe de altura (qualquer oitava).
     */
    const val DOUBLE_WIN_SEC = 0.06
    /** Acorde = outra nota da Guitarra com ataque a ±[CHORD_WIN_SEC] e 5, 7 ou 12 semitons ACIMA (power chord/oitava). */
    const val CHORD_WIN_SEC = 0.03
    val CHORD_INTERVALS = intArrayOf(5, 7, 12)
    const val SAMPLE_RATE = 22050
    private const val MAX_WIN_SEC = 0.3
    private const val MAX_WIN = 4096
    private const val MIN_WIN = 1024
    private const val MIN_AVAILABLE = 512
    private const val BAND = 0.03

    /** Stem do Estúdio HD → pista (outros = nenhuma pista: só conta como concorrente). */
    val STEMS = listOf("bass" to Part.BASS, "guitar" to Part.GUITAR, "vocals" to Part.VOCALS, "piano" to Part.KEYS, "other" to Part.OTHER)

    /** Stems mapeados (float32 LE mono 22,05 kHz), sem copiar para o heap. */
    class Stems(val buffers: Map<Part, FloatBuffer>) {
        companion object {
            fun open(dir: File): Stems? {
                val map = LinkedHashMap<Part, FloatBuffer>()
                for ((name, part) in STEMS) {
                    val f = File(dir, "$name.f32")
                    if (!f.isFile || f.length() < 4) return null
                    map[part] = RandomAccessFile(f, "r").use { raf ->
                        raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.channel.size()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                    }
                }
                return Stems(map)
            }
        }
    }

    /**
     * [relabel]: V7.5 (S25) — nota do MuScriptor ([TxRaw.movedKey]) → pista de destino (ordinal de [Part]) de cada troca,
     * gravada no cache bruto para a partitura/SYNTH/MIDI/Cifra usarem a MESMA lista do relatório.
     */
    class Assigned(
        val notes: HashMap<Part, MutableList<StudioTranscriber.TxNote>>, val outOfRange: Int, val moved: Map<String, Int>,
        val relabel: Map<Long, Int> = emptyMap(), val kept: Map<String, Int> = emptyMap()
    ) {
        /** Linha do relatório com as trocas de pista (null = nenhuma). */
        fun report(): String? = if (moved.isEmpty() && kept.isEmpty()) null else
            "MuScriptor: rótulo pelo stem HD (fundamental + 2º harmônico, dominância ${String.format(Locale.US, "%.1f", DOMINANCE)}×): " +
                (if (moved.isEmpty()) "nenhuma troca" else moved.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" }) +
                (if (kept.isEmpty()) "" else " · ficaram na Guitarra: " + kept.entries.joinToString { "${it.value} ${it.key}" }) + "."
    }

    fun midiHz(pitch: Int): Double = 440.0 * 2.0.pow((pitch - 69) / 12.0)

    /** Magnitude de Goertzel de [freq] Hz em [n] amostras a partir de [from], com janela de Hann. */
    fun goertzel(buf: FloatBuffer, from: Int, n: Int, freq: Double, sr: Int = SAMPLE_RATE): Double {
        val w = 2.0 * PI * freq / sr
        val c = 2.0 * cos(w)
        var s1 = 0.0
        var s2 = 0.0
        val hann = hannOf(n)
        for (i in 0 until n) {
            val s0 = buf.get(from + i) * hann[i] + c * s1 - s2
            s2 = s1
            s1 = s0
        }
        return sqrt(max(0.0, s1 * s1 + s2 * s2 - c * s1 * s2))
    }

    /**
     * V7.5 (S25 F8): janela de Hann da última largura usada (mesma fórmula, valores idênticos). Antes cada Goertzel
     * recalculava `cos` por amostra: ~45 Goertzels × até 4096 amostras por nota × 5 stems — dezenas de segundos no
     * relatório do MuScriptor fora das fases medidas.
     */
    private val lastHann = ThreadLocal<DoubleArray>()

    fun hannOf(n: Int): DoubleArray {
        lastHann.get()?.takeIf { it.size == n }?.let { return it }
        val h = DoubleArray(n) { i -> 0.5 - 0.5 * cos(2.0 * PI * i / (n - 1)) }
        lastHann.set(h)
        return h
    }

    /** Energia da fundamental + 2º harmônico (banda ±3%, 3 pontos) da nota no stem; 0 sem áudio suficiente. */
    fun energy(buf: FloatBuffer, pitch: Int, start: Double, end: Double, sr: Int = SAMPLE_RATE): Double {
        val from = (start * sr).toInt().coerceAtLeast(0)
        val want = ((min(end, start + MAX_WIN_SEC) - start) * sr).toInt().coerceIn(MIN_WIN, MAX_WIN)
        val n = min(want, buf.limit() - from)
        if (n < MIN_AVAILABLE) return 0.0
        val f0 = midiHz(pitch)
        var total = 0.0
        for (h in 1..2) {
            val f = f0 * h
            if (f * (1 + BAND) >= sr / 2.0) break
            val band = goertzel(buf, from, n, f * (1 - BAND), sr) + goertzel(buf, from, n, f, sr) + goertzel(buf, from, n, f * (1 + BAND), sr)
            total += band * band / h
        }
        return total
    }

    /**
     * Regra pura: o stem mais forte leva a nota se for ≥ [dominance]× o segundo, não for "outros" e a altura couber
     * na pista; senão fica o rótulo [original].
     */
    fun choose(energies: Map<Part, Double>, original: Part, pitch: Int, dominance: Double = DOMINANCE): Part {
        val ranked = energies.entries.sortedByDescending { it.value }
        val top = ranked.firstOrNull() ?: return original
        if (top.value <= 0.0 || top.key == Part.OTHER) return original
        val second = ranked.getOrNull(1)?.value ?: 0.0
        if (top.value < dominance * second) return original
        return if (MuPost.inRange(top.key, pitch)) top.key else original
    }

    /** Notas do MuScriptor → pistas da transcrição (filtro de extensão da v6.3 + rótulo pelo stem quando há HD). */
    fun assign(notes: List<MuNote>, hasVoice: Boolean, parts: Set<Part>, stems: Stems?): Assigned {
        val out = HashMap<Part, MutableList<StudioTranscriber.TxNote>>()
        val moved = LinkedHashMap<String, Int>()
        val relabel = HashMap<Long, Int>()
        var outOfRange = 0
        // notas que o próprio MuScriptor já pôs na Voz (para a guarda de conflito de Guitarra/Outros → Voz)
        val voiced = notes.filter { !it.isDrum && StudioMuScriptor.partOf(it.program, hasVoice) == Part.VOCALS }
            .map { it.start to it.end }.sortedBy { it.first }
        // V7.6: ataques do próprio MuScriptor no Baixo e na Guitarra (travas de dobra e de acorde do Guitarra→Baixo)
        val bass = Attacks.of(notes.filter { !it.isDrum && StudioMuScriptor.partOf(it.program, hasVoice) == Part.BASS })
        val guitar = Attacks.of(notes.filter { !it.isDrum && StudioMuScriptor.partOf(it.program, hasVoice) == Part.GUITAR })
        val kept = LinkedHashMap<String, Int>()
        for (n in notes) {
            val label = StudioMuScriptor.partOf(n.program, hasVoice) ?: continue
            var part = if (n.isDrum || stems == null) label else relabel(n, label, parts, stems, voiced)
            if (label == Part.GUITAR && part == Part.BASS) bassGuard(n.start, n.pitch, bass, guitar)?.let { why ->
                kept.merge(why, 1) { a, b -> a + b }
                part = label
            }
            if (part != label) {
                moved.merge("${label.label}→${part.label}", 1) { a, b -> a + b }
                relabel[TxRaw.movedKey(n.pitch, n.start)] = part.ordinal
            }
            // V7.5 (S25 G2): destino de outro motor (RMVPE/PESTO, Basic Pitch) — a nota fica provisoriamente na pista
            // original; o pós-processamento a tira de lá se o especialista entregar notas (TxCalibPipeline.muTracks)
            val dest = if (part !in parts && part != label && label in parts) label else part
            if (dest !in parts) continue
            if (!n.isDrum && !MuPost.inRange(dest, n.pitch)) { outOfRange++; continue }
            val vel = if (n.isDrum) 100 else 90
            out.getOrPut(dest) { ArrayList() }.add(StudioTranscriber.TxNote(n.start, if (n.isDrum) n.start + 0.1 else n.end, n.pitch, vel))
        }
        return Assigned(out, outOfRange, moved, relabel, kept)
    }

    /** Ataques (s) e alturas ordenados pelo início — busca binária para as travas do Guitarra→Baixo. */
    class Attacks(val starts: DoubleArray, val pitches: IntArray) {
        /** Índice do 1º ataque ≥ [t]. */
        fun from(t: Double): Int {
            var a = 0
            var b = starts.size
            while (a < b) { val m = (a + b) ushr 1; if (starts[m] < t) a = m + 1 else b = m }
            return a
        }

        companion object {
            fun of(notes: List<MuNote>): Attacks {
                val xs = notes.sortedBy { it.start }
                return Attacks(DoubleArray(xs.size) { xs[it].start }, IntArray(xs.size) { xs[it].pitch })
            }
            fun ofPairs(pairs: List<Pair<Double, Int>>): Attacks {
                val xs = pairs.sortedBy { it.first }
                return Attacks(DoubleArray(xs.size) { xs[it].first }, IntArray(xs.size) { xs[it].second })
            }
        }
    }

    /**
     * V7.6: motivo para uma nota de Guitarra NÃO ir ao Baixo (null = pode ir): "dobra do baixo" (o MuScriptor já tem
     * baixo no mesmo ataque, mesma classe de altura) ou "nota grave de acorde" (5ª, 4ª ou oitava da guitarra junto).
     * Só vale para Guitarra→Baixo: Baixo→Guitarra e as outras trocas não passam por aqui.
     */
    fun bassGuard(start: Double, pitch: Int, bass: Attacks, guitar: Attacks): String? {
        var i = bass.from(start - DOUBLE_WIN_SEC)
        while (i < bass.starts.size && bass.starts[i] <= start + DOUBLE_WIN_SEC) {
            if (Math.floorMod(bass.pitches[i] - pitch, 12) == 0) return "dobra do baixo"
            i++
        }
        var j = guitar.from(start - CHORD_WIN_SEC)
        while (j < guitar.starts.size && guitar.starts[j] <= start + CHORD_WIN_SEC) {
            if (guitar.pitches[j] - pitch in CHORD_INTERVALS) return "nota grave de acorde"
            j++
        }
        return null
    }

    private fun relabel(n: MuNote, label: Part, parts: Set<Part>, stems: Stems, voiced: List<Pair<Double, Double>>): Part {
        val e = HashMap<Part, Double>()
        for ((part, buf) in stems.buffers) e[part] = energy(buf, n.pitch, n.start, n.end)
        val chosen = choose(e, label, n.pitch)
        // V7.5 (S25 G2): destino fora do MuScriptor também é marcado (o especialista decide depois se leva a nota)
        if (chosen == label || (chosen !in parts && label !in parts)) return label
        if (chosen == Part.VOCALS && !acceptVoice(e, label, overlapsVoice(voiced, n.start, n.end))) return label
        val buf = stems.buffers[chosen] ?: return label
        val atPitch = bandEnergy(buf, midiHz(n.pitch), n.start, n.end)
        val below = bandEnergy(buf, midiHz(n.pitch) / 2.0, n.start, n.end)
        return if (isHarmonicOfLower(atPitch, below)) label else chosen
    }

    /** Guarda da Voz: stem vocal ≥ [VOICE_DOMINANCE]× o stem da pista original e sem nota de voz por cima. */
    fun acceptVoice(energies: Map<Part, Double>, original: Part, overlapsVoice: Boolean): Boolean {
        if (overlapsVoice) return false
        val v = energies[Part.VOCALS] ?: return false
        val o = energies[original] ?: 0.0
        return v > 0.0 && v >= VOICE_DOMINANCE * o
    }

    /** A nota [start, end] tem ≥ [VOICE_OVERLAP] coberta por alguma nota de [voiced] (ordenadas pelo início). */
    fun overlapsVoice(voiced: List<Pair<Double, Double>>, start: Double, end: Double): Boolean {
        val len = (end - start).coerceAtLeast(1e-3)
        for ((a, b) in voiced) {
            if (a >= end) break
            val ov = min(b, end) - max(a, start)
            if (ov >= VOICE_OVERLAP * len) return true
        }
        return false
    }

    /** A nota é harmônico de uma nota uma oitava abaixo no mesmo stem (não é fundamental dele). */
    fun isHarmonicOfLower(atPitch: Double, octaveBelow: Double): Boolean =
        octaveBelow > 0.0 && octaveBelow >= SUB_OCTAVE_RATIO * atPitch

    /** Energia de uma única banda (±3%, 3 pontos) em [freq] Hz no trecho da nota; 0 sem áudio suficiente. */
    fun bandEnergy(buf: FloatBuffer, freq: Double, start: Double, end: Double, sr: Int = SAMPLE_RATE): Double {
        val from = (start * sr).toInt().coerceAtLeast(0)
        val want = ((min(end, start + MAX_WIN_SEC) - start) * sr).toInt().coerceIn(MIN_WIN, MAX_WIN)
        val n = min(want, buf.limit() - from)
        if (n < MIN_AVAILABLE || freq * (1 + BAND) >= sr / 2.0 || freq <= 20.0) return 0.0
        val band = goertzel(buf, from, n, freq * (1 - BAND), sr) + goertzel(buf, from, n, freq, sr) + goertzel(buf, from, n, freq * (1 + BAND), sr)
        return band * band
    }
}
