package com.stagereaper.console

import alphaTab.Settings
import alphaTab.midi.AlphaSynthMidiFileHandler
import alphaTab.midi.ControlChangeEvent
import alphaTab.midi.MidiFile
import alphaTab.midi.MidiFileGenerator
import alphaTab.midi.NoteOffEvent
import alphaTab.midi.NoteOnEvent
import alphaTab.midi.PitchBendEvent
import alphaTab.midi.ProgramChangeEvent
import alphaTab.midi.TempoChangeEvent
import alphaTab.model.Score

/**
 * v7.0 Estúdio — converte a partitura em eventos MIDI agendados em FRAMES DO VS (48 kHz).
 *
 * O MIDI é gerado pelo próprio alphaTab (repetições, casas, ligaduras, bends em modo SMF1) e cada tick é
 * convertido para o tempo do VS pelos MESMOS sync points que movem o cursor. Resultado: synth, cursor e VS
 * seguem um único relógio — o playhead do motor Oboe.
 *
 * Estrutura pensada para a Etapa 7.4: a transcrição automática do VS vai gerar uma partitura alphaTab
 * (quantizada no `.beatmap`) e passar por este mesmo caminho, sem nenhuma mudança no motor.
 */
object StudioMidi {
    private const val SAMPLE_RATE = 48000.0

    // Tipos empacotados para o JNI (ver studio::EventType)
    private const val EV_NOTE_ON = 1
    private const val EV_NOTE_OFF = 2
    private const val EV_PROGRAM = 3
    private const val EV_CONTROL = 4
    private const val EV_PITCH = 5

    /** Eventos prontos para o motor: frame 48 kHz + (tipo<<24 | canal<<16 | d1<<8 | d2). */
    class Events(val frames: DoubleArray, val packed: IntArray)

    /** Compasso na ordem tocada (com repetições), em ms da linha do tempo do VS. */
    data class BarTime(val masterBarIndex: Int, val startMs: Double, val endMs: Double) {
        val number: Int get() = masterBarIndex + 1
    }

    class Built(
        val events: Events,
        val bars: List<BarTime>,
        /** Fim musical da partitura (ms do VS) — duração do "VS silencioso". */
        val endMs: Double
    )

    /** Gera eventos + tabela de compassos. Rodar fora da UI thread (só lê a partitura). */
    fun build(score: Score): Built {
        val midi = MidiFile()
        val handler = AlphaSynthMidiFileHandler(midi, true)   // SMF1: bends viram pitch wheel do canal
        val generator = MidiFileGenerator(score, Settings(), handler)
        generator.generate()

        val all = ArrayList<alphaTab.midi.MidiEvent>()
        for (track in midi.tracks) for (e in track.events) all.add(e)
        all.sortBy { it.tick }

        val mapper = TickMapper(all, generator)

        val frames = ArrayList<Double>(all.size)
        val packed = ArrayList<Int>(all.size)
        fun add(tick: Double, type: Int, channel: Double, d1: Int, d2: Int) {
            val ch = channel.toInt()
            if (ch !in 0..15) return
            frames.add(mapper.toMs(tick) * SAMPLE_RATE / 1000.0)
            packed.add((type shl 24) or (ch shl 16) or ((d1 and 0x7F) shl 8) or (d2 and 0x7F))
        }
        var lastMs = 0.0
        for (e in all) {
            when (e) {
                is NoteOnEvent -> add(e.tick, EV_NOTE_ON, e.channel, e.noteKey.toInt(), e.noteVelocity.toInt())
                is NoteOffEvent -> add(e.tick, EV_NOTE_OFF, e.channel, e.noteKey.toInt(), 0)
                is ProgramChangeEvent -> add(e.tick, EV_PROGRAM, e.channel, e.program.toInt(), 0)
                is ControlChangeEvent -> add(e.tick, EV_CONTROL, e.channel, e.controller.value, e.value.toInt())
                is PitchBendEvent -> {
                    val v = e.value.toInt().coerceIn(0, 16383)
                    add(e.tick, EV_PITCH, e.channel, v and 0x7F, (v shr 7) and 0x7F)
                }
                else -> Unit
            }
            lastMs = maxOf(lastMs, mapper.toMs(e.tick))
        }

        val bars = ArrayList<BarTime>()
        for (lookup in generator.tickLookup.masterBars) {
            val start = mapper.toMs(lookup.start)
            val end = mapper.toMs(lookup.end)
            bars.add(BarTime(lookup.masterBar.index.toInt(), start, maxOf(end, start + 1.0)))
        }
        val endMs = maxOf(lastMs, bars.lastOrNull()?.endMs ?: 0.0)
        return Built(Events(frames.toDoubleArray(), packed.toIntArray()), bars, endMs)
    }

    /**
     * Tick do synth → ms do VS, pela mesma regra do alphaTab (BackingTrack/External Media): entre dois sync
     * points o tempo do arquivo é escalado para caber no intervalo real do VS.
     */
    private class TickMapper(events: List<alphaTab.midi.MidiEvent>, generator: MidiFileGenerator) {
        private val tempoTicks: DoubleArray
        private val tempoBpm: DoubleArray
        private val tempoStartMs: DoubleArray
        private val syncTick: DoubleArray
        private val syncSynthMs: DoubleArray
        private val syncVsMs: DoubleArray

        init {
            val tempos = events.filterIsInstance<TempoChangeEvent>()
                .filter { it.beatsPerMinute > 0.0 }
                .sortedBy { it.tick }
            val ticks = ArrayList<Double>()
            val bpms = ArrayList<Double>()
            if (tempos.isEmpty() || tempos.first().tick > 0.0) {
                ticks.add(0.0)
                bpms.add(tempos.firstOrNull()?.beatsPerMinute ?: 120.0)
            }
            for (t in tempos) {
                if (ticks.isNotEmpty() && ticks.last() == t.tick) bpms[bpms.size - 1] = t.beatsPerMinute
                else { ticks.add(t.tick); bpms.add(t.beatsPerMinute) }
            }
            tempoTicks = ticks.toDoubleArray()
            tempoBpm = bpms.toDoubleArray()
            tempoStartMs = DoubleArray(tempoTicks.size)
            for (i in 1 until tempoTicks.size) {
                tempoStartMs[i] = tempoStartMs[i - 1] + ticksToMs(tempoTicks[i] - tempoTicks[i - 1], tempoBpm[i - 1])
            }

            val points = generator.syncPoints.sortedBy { it.synthTick }
            syncTick = DoubleArray(points.size) { points[it].synthTick }
            syncSynthMs = DoubleArray(points.size) { synthMs(syncTick[it]) }
            syncVsMs = DoubleArray(points.size) { points[it].syncTime }
        }

        private fun ticksToMs(ticks: Double, bpm: Double): Double = ticks / 960.0 * 60000.0 / bpm

        fun synthMs(tick: Double): Double {
            var i = tempoTicks.size - 1
            while (i > 0 && tempoTicks[i] > tick) i--
            return tempoStartMs[i] + ticksToMs(tick - tempoTicks[i], tempoBpm[i])
        }

        fun toMs(tick: Double): Double {
            val t = synthMs(tick)
            val n = syncTick.size
            if (n == 0) return t
            var i = 0
            while (i + 1 < n && syncTick[i + 1] <= tick) i++
            val ratio = when {
                i + 1 < n -> segmentRatio(i)
                n >= 2 -> segmentRatio(n - 2)
                else -> 1.0
            }
            return syncVsMs[i] + (t - syncSynthMs[i]) * ratio
        }

        private fun segmentRatio(i: Int): Double {
            val dSynth = syncSynthMs[i + 1] - syncSynthMs[i]
            val dVs = syncVsMs[i + 1] - syncVsMs[i]
            return if (dSynth > 1e-6 && dVs > 0.0) dVs / dSynth else 1.0
        }
    }
}
