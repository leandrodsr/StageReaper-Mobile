package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote

/**
 * v7.4 a) — pistas do MuScriptor por programa GM (puro, testado na JVM).
 *
 * Até a v7.3 o [StudioMuScriptor.partOf] fundia tudo de 24 a 31 numa "Guitarra" só e descartava o que não tinha pista
 * escolhida (cordas, synth lead…). Aqui cada programa não vazio vira a própria pista, com piso de atividade: programa
 * com menos de [MIN_NOTES] notas ou [MIN_ACTIVE_SEC] s soando é ruído do modelo e volta para a maior pista da mesma
 * família (nada se perde); se a família não tem pista, ele sai.
 */
object TxGmTracks {
    /** v7.4 (bancada): Nothing Ever Dies — Cordas (58 notas) ficam, Synth Lead fantasma (37 notas, ausente no .mid do site) sai. */
    const val MIN_NOTES = 40
    const val MIN_ACTIVE_SEC = 4.0

    class GmTrack(val part: Part, val program: Int, val name: String, val notes: List<TxNote>)

    /** [byProgram]: notas já filtradas por extensão, agrupadas pelo programa do MuScriptor (128 = bateria). */
    fun build(byProgram: Map<Int, List<TxNote>>, hasVoice: Boolean,
              /** V7.5 (S25 F5): notas de programas pequenos sem pista da família (saem), por pista — para o relatório. */
              dropped: MutableMap<Part, Int>? = null,
              allowed: (Part) -> Boolean): List<GmTrack> {
        val big = ArrayList<GmTrack>()
        val small = ArrayList<GmTrack>()
        for ((prog, notes) in byProgram) {
            if (notes.isEmpty()) continue
            val part = StudioMuScriptor.partOf(prog, hasVoice) ?: continue
            if (!allowed(part)) continue
            val t = GmTrack(part, if (part == Part.DRUMS) 0 else prog, nameOf(part, prog), notes.sortedBy { it.start })
            if (part == Part.DRUMS || (notes.size >= MIN_NOTES && activeSeconds(notes) >= MIN_ACTIVE_SEC)) big.add(t) else small.add(t)
        }
        // piso: o programa pequeno entra na maior pista da mesma família
        val merged = big.map { it.part to ArrayList(it.notes) }.toMutableList()
        for (s in small) {
            val host = big.indices.filter { big[it].part == s.part }.maxByOrNull { big[it].notes.size }
            if (host == null) { dropped?.merge(s.part, s.notes.size) { a, b -> a + b }; continue }
            merged[host].second.addAll(s.notes)
        }
        return big.indices.map { i ->
            val b = big[i]
            GmTrack(b.part, b.program, b.name, merged[i].second.sortedBy { it.start })
        }.sortedWith(compareBy({ Part.INSTRUMENTS.indexOf(it.part) }, { -it.notes.size }))
            .let(::uniqueNames)
    }

    /** Duração da união dos intervalos das notas (segundos em que o programa soa). */
    fun activeSeconds(notes: List<TxNote>): Double {
        var total = 0.0
        var curS = Double.NaN
        var curE = Double.NaN
        for (n in notes.sortedBy { it.start }) {
            if (curE.isNaN() || n.start > curE) {
                if (!curE.isNaN()) total += curE - curS
                curS = n.start
                curE = n.end
            } else if (n.end > curE) curE = n.end
        }
        if (!curE.isNaN()) total += curE - curS
        return total
    }

    private fun uniqueNames(ts: List<GmTrack>): List<GmTrack> {
        val seen = HashMap<String, Int>()
        return ts.map { t ->
            val k = (seen[t.name] ?: 0) + 1
            seen[t.name] = k
            if (k == 1) t else GmTrack(t.part, t.program, "${t.name} $k", t.notes)
        }
    }

    /** Nome da pista pelo programa GM (grupos do MT3: o programa é o representante do grupo). */
    fun nameOf(part: Part, prog: Int): String = when {
        part == Part.DRUMS -> "Bateria"
        part == Part.VOCALS && prog in 52..54 -> "Voz"
        prog in 0..7 -> "Piano"
        prog in 8..15 -> "Percussão Melódica"
        prog in 16..23 -> "Órgão"
        prog == 24 -> "Violão Nylon"
        prog == 25 -> "Violão Aço"
        prog == 26 -> "Guitarra Jazz"
        prog == 27 -> "Guitarra Limpa"
        prog == 28 -> "Guitarra Abafada"
        prog == 29 -> "Guitarra Overdrive"
        prog == 30 -> "Guitarra Distorcida"
        prog == 31 -> "Guitarra Harmônicos"
        prog in 32..39 || prog == 43 -> "Baixo"
        prog in 40..47 -> "Cordas Solo"
        prog in 48..51 -> "Cordas"
        prog in 52..55 -> "Coro"
        prog in 56..63 -> "Metais"
        prog in 64..71 -> "Palhetas"
        prog in 72..79 -> "Flautas"
        prog in 80..87 -> "Synth Lead"
        prog in 88..95 -> "Synth Pad"
        else -> "Instrumento ($prog)"
    }
}
