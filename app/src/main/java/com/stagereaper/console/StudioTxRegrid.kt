package com.stagereaper.console

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * v7.5.1 — "Refazer grade da partitura": requantiza as notas guardadas no cache bruto (tx_raw.bin) na grade ATUAL do VS
 * (unificada/curada), sem rodar MuScriptor, HTDemucs ou Basic Pitch de novo. Atualiza juntos:
 *  - a partitura e o grid.json (cursor, sync points e synth seguem a grade nova);
 *  - o tx_raw.bin (grade + chave do .beatmap atual: a calibração volta a regerar sem "cache desatualizado");
 *  - o tx_report.txt (linha da grade nova e título completo da faixa).
 */
object TxRegrid {
    class Result(val saved: ScoreStorage.ImportKind.ScoreImported, val lines: List<String>)

    /** Acordes por batida da grade antiga → batida mais próxima da grade nova (pelo instante em segundos). */
    fun remapChords(old: TxGrid, new: TxGrid, chords: List<String?>?): List<String?>? {
        if (chords == null) return null
        return List(new.frames.size) { j ->
            val q = old.quarterAt(new.frames[j] / 48000.0)
            chords.getOrNull(old.beatIndexAt(q + 1e-6))
        }
    }

    /** Recusa grade corrompida (142,85 do modo variável vazado) ou ausente: o músico recalcula no Palco antes. */
    fun gridProblem(beatMapJson: String?): String? {
        val map = BeatMapPayload.parse(beatMapJson) ?: return "O VS ainda não tem mapa de batidas: abra o MAPA DO VS no Palco."
        if (StageGridHeal.isCorrupted(map)) return "O mapa do VS está inválido (BPM errado): toque em Recalcular grade no Palco antes."
        if (!map.isTrusted) return "O mapa do VS tem confiança baixa: confira o BPM e o Tempo 1 no Palco antes."
        return null
    }

    fun regrid(
        context: Context, songId: String, vsPcmPath: String?, beatMapJson: String?, settings: TxCalibSettings,
        displayName: String, fullTitle: String
    ): Result {
        gridProblem(beatMapJson)?.let { error(it) }
        val f = TxRegen.file(context, songId)?.takeIf { it.isFile } ?: error("Sem cache bruto: transcreva esta música uma vez (v7.4+).")
        val raw = TxRaw.read(f) ?: error("Cache bruto ilegível: transcreva de novo.")
        TxRegen.modelChange(raw.engines)?.let { error("Cache bruto desatualizado: $it.") }
        val oldGrid = TxGrid.from(raw.gridJson.ifEmpty { null })
        val res = TxCalibPipeline.run(raw, settings)
        val report = ArrayList<String>()
        val drums = res.parts.firstOrNull { it.first == StudioTranscriber.Part.DRUMS }?.second.orEmpty()
        val grid = StudioTranscriber.finalizeGrid(TxGrid.from(beatMapJson), drums, report)
        val gridJson = grid.json
        val chords = remapChords(oldGrid, grid, raw.chordBeats)
        val title = fullTitle.ifBlank { raw.title }
        // V7.5 (S25 F7): cifra das pistas finais na grade nova (a do cache segue no cache, remapeada)
        val final = TxCalibRun.finalCifra(raw.engines, grid, res.parts, chords, report)
        val built = TxScoreBuilder.build(title, raw.artist, grid, res.parts, final?.first ?: chords, res.labels)
        val saved = ScoreStorage.saveTranscription(context, songId, built.score, displayName, built.barOffset, built.cifra,
            gridJson, final?.second ?: raw.cifraSyncJson?.let { CifraSync.fromJson(it) })
        // cache bruto com a grade nova e a chave do .beatmap atual (a calibração volta a funcionar)
        runCatching {
            val key = TxRaw.keyOf(vsPcmPath?.let { File(it) }, beatMapJson, raw.engines)
            TxRaw.write(f, TxRaw(key, raw.engines, title, raw.artist, gridJson ?: "", chords, raw.cifraSyncJson, raw.slots, raw.mu,
                raw.voiceF0, raw.onsets, raw.env))
        }
        val line = String.format(Locale.US, "Grade da partitura refeita: %.1f → %.1f BPM, %d batidas (sem nova transcrição).",
            oldGrid.bpm, grid.bpm, grid.frames.size)
        val lines = listOf(line) + report
        runCatching { TxReportFile.addLines(context, songId, title, lines) }
        return Result(saved, lines)
    }
}
