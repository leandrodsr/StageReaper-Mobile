package com.stagereaper.console

import alphaTab.model.Score

/**
 * v7.8e — copiar e colar as notas de uma batida. O recorte guarda só valores (corda/casa ou peça de bateria), nunca
 * objetos da partitura, e colar usa as mesmas operações do Braço e da Bateria na cópia de `StudioEditor.edit`: a figura
 * da batida de destino não muda, então o compasso continua fechado e nada mais no `.gp` é tocado. Técnicas (bend,
 * slide, ghost…) não vão junto; para levá-las existe Copiar compasso ([StudioScoreEditorBars]).
 */
internal object StudioNoteClip {
    class Clip(val notes: List<StudyTools.Fingering>, val drums: Set<Int>, val percussion: Boolean, val tuning: List<Int>, val barNumber: Int) {
        val label: String get() = if (notes.size + drums.size == 1) "1 nota do compasso $barNumber" else "${notes.size + drums.size} notas do compasso $barNumber"
    }

    fun copy(score: Score, ref: StudioEditor.BeatRef): Clip {
        val staff = StudioScoreEditorBars.staffOf(score, ref) ?: error("pista não encontrada")
        val drums = if (staff.isPercussion) StudioEditor.drumKeysAt(score, ref) else emptySet()
        val notes = if (staff.isPercussion) emptyList() else StudioEditor.fingeringsAt(score, ref)
        check(notes.isNotEmpty() || drums.isNotEmpty()) { "esta batida não tem nota" }
        return Clip(notes, drums, staff.isPercussion, StudioScoreEditorBars.tuningOf(staff), ref.bar + 1)
    }

    /** Troca as notas da batida [ref] pelas copiadas. Lança com o motivo se a pista não combina. */
    fun paste(score: Score, ref: StudioEditor.BeatRef, clip: Clip) {
        val staff = StudioScoreEditorBars.staffOf(score, ref) ?: error("pista não encontrada")
        val beat = StudioEditor.beatAt(score, ref) ?: error("batida não encontrada")
        check(staff.isPercussion == clip.percussion) { "não dá para misturar bateria com outra pista" }
        check(StudioScoreEditorBars.tuningOf(staff) == clip.tuning) { "a afinação desta pista é diferente da pista copiada" }
        for (n in StudioScoreEditorBars.notesOf(beat)) {
            n.tieOrigin?.tieDestination = null
            beat.removeNote(n)
        }
        clip.notes.forEach { StudioEditor.toggleFret(score, ref, it.string, it.fret) }
        clip.drums.forEach { StudioEditor.toggleDrum(score, ref, it) }
        // a batida seguinte só continua ligada se a nota for a mesma (senão mudaria de altura)
        beat.nextBeat?.let { StudioScoreEditorBars.cutTies(it, beat) }
    }
}
