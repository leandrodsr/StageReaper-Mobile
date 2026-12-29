package com.stagereaper.console

import alphaTab.model.Beat
import alphaTab.model.Note
import alphaTab.model.Score
import alphaTab.model.Staff
import alphaTab.model.Voice
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * v7.8.5-2 — copiar e colar compasso. O recorte guarda os bytes da partitura no momento da cópia e a posição
 * do compasso; colar relê esses bytes (nota, figura, acorde, letra e efeitos vêm inteiros, sem objeto dividido) e troca o conteúdo do compasso de destino dentro de `StudioEditor.edit`, então o Desfazer da edição já cobre.
 * Colar só acontece com fórmula, tipo de pista e afinação iguais; senão lança [IllegalStateException] com o motivo e a
 * partitura fica como estava.
 */
internal object StudioScoreEditorBars {
    /** Um compasso copiado de uma pista. */
    class Clip(val source: ByteArray, val ref: StudioEditor.BeatRef, val meter: Pair<Int, Int>, val percussion: Boolean, val tuning: List<Int>) {
        val barNumber: Int get() = ref.bar + 1
    }

    private fun staffOf(score: Score, ref: StudioEditor.BeatRef): Staff? =
        runCatching { score.tracks[ref.track].staves[ref.staff] }.getOrNull()

    private fun meterOf(score: Score, bar: Int) =
        score.masterBars[bar].let { it.timeSignatureNumerator.toInt() to it.timeSignatureDenominator.toInt() }

    private fun tuningOf(staff: Staff): List<Int> = (0 until staff.tuning.length.toInt()).map { staff.tuning[it].toInt() }

    private fun notesOf(b: Beat): List<Note> = b.notes.toList()

    private fun beatsOf(v: Voice): List<Beat> = if (v.isEmpty) emptyList() else v.beats.toList()

    /** [bytes] = o `.gp` de que [score] foi lida. */
    fun copy(bytes: ByteArray, score: Score, ref: StudioEditor.BeatRef): Clip {
        val staff = staffOf(score, ref) ?: error("pista não encontrada")
        val bar = staff.bars[ref.bar]
        val voices = bar.voices.toList().map { beatsOf(it) }
        check(voices.any { it.isNotEmpty() }) { "o compasso ${ref.bar + 1} está vazio" }
        voices.forEachIndexed { v, beats ->
            val state = if (beats.isEmpty()) null else StudioEditor.checkBar(score, ref.copy(voice = v, beat = 0))
            check(state == null || state.complete) { "o compasso ${ref.bar + 1} não fecha (${state?.label()?.lowercase()}); acerte o ritmo antes de copiar" }
        }
        return Clip(bytes, ref, meterOf(score, ref.bar), staff.isPercussion, tuningOf(staff))
    }

    /** Por que não dá para colar em [ref]; null = pode. */
    fun problem(score: Score, ref: StudioEditor.BeatRef, clip: Clip): String? {
        val staff = staffOf(score, ref) ?: return "pista não encontrada"
        if (ref.bar !in 0 until staff.bars.length.toInt()) return "compasso não encontrado"
        val m = meterOf(score, ref.bar)
        return when {
            m != clip.meter -> "o compasso copiado é ${clip.meter.first}/${clip.meter.second} e este é ${m.first}/${m.second}"
            staff.isPercussion != clip.percussion -> "não dá para misturar bateria com outra pista"
            tuningOf(staff) != clip.tuning -> "a afinação desta pista é diferente da pista copiada"
            score.masterBars[ref.bar].isAnacrusis -> "este compasso é uma anacruse"
            else -> null
        }
    }

    /** Troca o compasso de [ref] pelo recorte (pode colar o mesmo recorte várias vezes). Devolve a 1ª batida dele. */
    fun paste(score: Score, ref: StudioEditor.BeatRef, clip: Clip): StudioEditor.BeatRef {
        problem(score, ref, clip)?.let { error(it) }
        val from = staffOf(ScoreStorage.parseScore(clip.source), clip.ref) ?: error("o compasso copiado não pôde ser lido")
        val voices = from.bars[clip.ref.bar].voices.toList().map { beatsOf(it) }
        val staff = score.tracks[ref.track].staves[ref.staff]
        val bar = staff.bars[ref.bar]
        for (id in voices.flatten().mapNotNull { it.chordId }.toSet()) {
            if (!staff.hasChord(id)) from.getChord(id)?.let { staff.addChord(id, it) }
        }
        while (bar.voices.length.toInt() < voices.size) bar.addVoice(Voice())
        for (v in 0 until bar.voices.length.toInt()) {
            val voice = bar.voices[v]
            val beats = voices.getOrNull(v).orEmpty()
            if (clip.percussion) for (n in beats.flatMap { notesOf(it) }) remapDrum(from, staff, n)
            voice.beats.splice(0.0, voice.beats.length)
            beats.forEach { voice.addBeat(it) }
            if (beats.isEmpty()) voice.addBeat(Beat().apply { isEmpty = true })
            // ligadura que vinha do compasso anterior à cópia não tem de onde vir aqui
            beats.firstOrNull()?.let { b -> notesOf(b).forEach { it.isTieDestination = false; it.tieOrigin = null } }
            beats.lastOrNull()?.let { b -> notesOf(b).forEach { it.tieDestination = null } }
            cutTiesInto(staff, ref.bar + 1, v, beats.lastOrNull())
        }
        renumber(score)
        return ref.copy(voice = voices.indexOfFirst { it.isNotEmpty() }.coerceAtLeast(0), beat = 0)
    }

    /**
     * O alphaTab reinicia a contagem de ids a cada leitura, então batidas de duas leituras repetem números; o exportador
     * GP7 agrupa por id e misturaria os compassos. Numera a partitura inteira de novo antes de exportar.
     */
    private fun renumber(score: Score) {
        var voiceId = 0
        var beatId = 0
        var noteId = 0
        for (voice in score.tracks.toList().flatMap { it.staves.toList() }.flatMap { it.bars.toList() }.flatMap { it.voices.toList() }) {
            voice.id = (voiceId++).toDouble()
            for (b in voice.beats) {
                b.id = (beatId++).toDouble()
                for (n in b.notes) n.id = (noteId++).toDouble()
            }
        }
    }

    /** O índice da articulação muda de pista para pista: vai pela peça GM. */
    private fun remapDrum(from: Staff, to: Staff, n: Note) {
        StudioEditor.gmOf(from.track, n)?.let { n.percussionArticulation = StudioEditor.articulationIndexFor(to.track, it).toDouble() }
    }

    /** O compasso seguinte só continua ligado se a última batida colada tiver a mesma nota (senão mudaria de altura). */
    private fun cutTiesInto(staff: Staff, bar: Int, voice: Int, last: Beat?) {
        if (bar >= staff.bars.length.toInt()) return
        val next = staff.bars[bar].voices.toList().getOrNull(voice)?.beats?.toList()?.firstOrNull() ?: return
        for (n in notesOf(next)) {
            if (!n.isTieDestination) continue
            val same = last != null && notesOf(last).any { it.string == n.string && it.fret == n.fret && it.octave == n.octave && it.tone == n.tone }
            if (!same) { n.isTieDestination = false; n.tieOrigin = null }
        }
    }
}

/** Fileira Copiar / Colar compasso no topo do painel de edição. */
@Composable
internal fun BarClipRow(barNumber: Int, clip: StudioScoreEditorBars.Clip?, busy: Boolean, onCopy: () -> Unit, onPaste: () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton("Copiar compasso $barNumber", onClick = onCopy, accent = AccentCyan, height = 44.dp, fontSize = 12, enabled = !busy)
        if (clip != null) TactileButton("Colar o ${clip.barNumber} aqui", onClick = onPaste, accent = AccentGreen, height = 44.dp,
            fontSize = 12, enabled = !busy && clip.barNumber != barNumber)
    }
}
