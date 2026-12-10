package com.stagereaper.console

import alphaTab.model.Bar
import alphaTab.model.Beat
import alphaTab.model.Clef
import alphaTab.model.MasterBar
import alphaTab.model.Score
import alphaTab.model.Staff
import alphaTab.model.Track
import alphaTab.model.Tuning
import alphaTab.model.Voice
import alphaTab.Settings

/**
 * v7.3 — **+ Nova Pista** na Central de Faixas & Mixer: pista manual vazia (pausas) nos compassos da partitura atual
 * (ou 32 compassos 4/4 se a partitura não tiver nenhum), salva no `.gp` e aberta no editor rápido da TAB.
 *
 * Substitui o "2 Guitarras: Base + Solo" automático, medido e descartado na bancada v7.3 (o Solo separado por altura
 * acertava 21–27% das notas no Kiss; o resto era a guitarra base): o músico escolhe a pista e escreve o que quer.
 */
object StudioNewTrack {
    /** Programas GM começando em 0 (29 = Overdriven, 30 = Distortion: os mesmos do karaokê de referência). */
    enum class Kind(val label: String, val program: Int, val strings: Int, val percussion: Boolean = false) {
        GUITAR_SOLO("Guitarra Solo", 30, 6),
        GUITAR_BASE("Guitarra Base", 29, 6),
        ACOUSTIC("Violão", 25, 6),
        BASS("Baixo", 33, 4),
        KEYS("Teclado/Synth", 81, 0),
        DRUMS("Bateria", 0, 0, percussion = true)
    }

    const val EMPTY_SCORE_BARS = 32
    private const val DRUM_CHANNEL = 9

    /** Nome sem repetir os que já existem ("Guitarra Solo", "Guitarra Solo 2", ...). */
    fun uniqueName(existing: List<String>, base: String): String {
        if (base !in existing) return base
        var n = 2
        while ("$base $n" in existing) n++
        return "$base $n"
    }

    /** Canal MIDI livre (nunca o 10 da bateria para instrumentos melódicos). */
    fun freeChannel(used: Set<Int>, percussion: Boolean): Int {
        if (percussion) return DRUM_CHANNEL
        for (c in 0..15) if (c != DRUM_CHANNEL && c !in used) return c
        return 15
    }

    /**
     * Acrescenta a pista em [score] (cópia em edição) e devolve o índice dela. Cada compasso recebe pausas que
     * preenchem a fórmula de compasso exata (N batidas da unidade da fórmula), prontas para o editor rápido.
     */
    fun add(score: Score, kind: Kind): Int {
        if (score.masterBars.length.toInt() == 0) {
            repeat(EMPTY_SCORE_BARS) {
                val mb = MasterBar()
                mb.timeSignatureNumerator = 4.0
                mb.timeSignatureDenominator = 4.0
                score.addMasterBar(mb)
            }
        }
        val names = (0 until score.tracks.length.toInt()).map { score.tracks[it].name }
        val used = HashSet<Int>()
        for (i in 0 until score.tracks.length.toInt()) {
            val pb = score.tracks[i].playbackInfo
            used.add(pb.primaryChannel.toInt())
            used.add(pb.secondaryChannel.toInt())
        }
        val track = Track()
        track.name = uniqueName(names, kind.label)
        track.shortName = kind.label.take(8)
        track.playbackInfo.program = kind.program.toDouble()
        val ch = freeChannel(used, kind.percussion)
        track.playbackInfo.primaryChannel = ch.toDouble()
        track.playbackInfo.secondaryChannel = ch.toDouble()
        score.addTrack(track)
        val staff = Staff()
        when {
            kind.percussion -> { staff.isPercussion = true; staff.showTablature = false; staff.showStandardNotation = true }
            kind.strings > 0 -> {
                val t: Tuning? = Tuning.getDefaultTuningFor(kind.strings.toDouble())
                if (t != null) staff.stringTuning = t
            }
            else -> staff.showTablature = false
        }
        track.addStaff(staff)
        for (i in 0 until score.masterBars.length.toInt()) {
            val mb = score.masterBars[i]
            val bar = Bar()
            if (kind == Kind.BASS) bar.clef = Clef.F4
            if (kind.percussion) bar.clef = Clef.Neutral
            staff.addBar(bar)
            val voice = Voice()
            bar.addVoice(voice)
            val beats = mb.timeSignatureNumerator.toInt().coerceIn(1, 32)
            val unit = mb.timeSignatureDenominator.toInt().takeIf { it in setOf(1, 2, 4, 8, 16, 32) } ?: 4
            repeat(beats) {
                val beat = Beat()
                beat.duration = StudioEditor.durationOf(unit)
                beat.isEmpty = false
                voice.addBeat(beat)
            }
        }
        // Mesmo caminho do StudioImport: sem finish o .gp exportado não volta a abrir (NPE no leitor do alphaTab)
        score.finish(Settings())
        return track.index.toInt()
    }

    /** Remove a pista [index] (mínimo 1 pista) e reindexa as restantes. false = não removeu. */
    fun remove(score: Score, index: Int): Boolean {
        val n = score.tracks.length.toInt()
        if (n <= 1 || index !in 0 until n) return false
        score.tracks.splice(index.toDouble(), 1.0)
        for (i in 0 until score.tracks.length.toInt()) score.tracks[i].index = i.toDouble()
        return true
    }

    /** Mixer/visor depois de remover a pista [index]: índices maiores descem 1; a pista removida sai de tudo. */
    fun metaAfterRemove(meta: StudioScoreMeta, index: Int): StudioScoreMeta {
        fun shift(set: Set<Int>) = set.filter { it != index }.map { if (it > index) it - 1 else it }.toSet()
        val volumes = meta.trackVolumes.filterKeys { it != index }.mapKeys { (k, _) -> if (k > index) k - 1 else k }
        val shown = meta.displayedTrackIndex.let { if (it > index) it - 1 else if (it == index) maxOf(0, it - 1) else it }
        return meta.copy(
            displayedTrackIndex = shown,
            mutedTracks = shift(meta.mutedTracks),
            soloTracks = shift(meta.soloTracks),
            trackVolumes = volumes,
            manualTracks = shift(meta.manualTracks)
        )
    }
}
