package com.stagereaper.console

import android.content.Context
import java.io.File

/**
 * v7.4 — regeneração instantânea da partitura a partir do cache bruto ([TxRaw]): troca de perfil ou de chave no
 * painel de calibração refaz só o pós-processamento (milissegundos) e a gravação do `.gp`, sem rodar rede neural.
 */
object TxRegen {

    sealed class Check {
        /** Nenhuma transcrição desta música tem cache (transcrita antes da v7.4 ou importada). */
        object Missing : Check()
        /** O VS, o .beatmap ou um modelo mudou desde a transcrição: as notas guardadas não valem mais. */
        class Stale(val reason: String) : Check()
        class Ok(val raw: TxRaw) : Check()
    }

    fun file(context: Context, songId: String): File? = ScoreStorage.songDir(context, songId)?.let { File(it, TxRaw.FILE) }

    /** Lê e valida o cache contra o VS e o .beatmap ATUAIS da música (rodar fora da UI thread: lê o VS para o hash). */
    fun check(context: Context, songId: String, vsPcmPath: String?, beatMapJson: String?): Check {
        val f = file(context, songId)?.takeIf { it.isFile } ?: return Check.Missing
        val raw = TxRaw.read(f) ?: return Check.Missing
        modelChange(raw.engines)?.let { return Check.Stale(it) }
        val now = runCatching { TxRaw.keyOf(vsPcmPath?.let { File(it) }, beatMapJson, raw.engines) }.getOrNull()
        if (now != raw.key) return Check.Stale("o VS ou o .beatmap mudou desde a transcrição")
        return Check.Ok(raw)
    }

    /** Pacote de modelo cuja versão (sha) no app não é mais a usada na transcrição, ou null. */
    fun modelChange(engines: String): String? {
        val models = engines.substringAfterLast('|')
        if (models.isBlank()) return null
        for (item in models.split(';')) {
            val name = item.substringBefore('=')
            val sha = item.substringAfter('=', "")
            val pack = runCatching { StudioModelStore.Pack.valueOf(name) }.getOrNull() ?: continue
            if (pack.sha256 != sha) return "o modelo ${pack.label} foi atualizado"
        }
        return null
    }

    class Result(val saved: ScoreStorage.ImportKind.ScoreImported, val report: List<String>, val millis: Double)

    /** Pós-processamento + partitura + gravação. [displayName] = nome do projeto atual. */
    fun regenerate(context: Context, songId: String, raw: TxRaw, settings: TxCalibSettings, displayName: String): Result {
        val t0 = System.nanoTime()
        val res = TxCalibPipeline.run(raw, settings)
        val ms = (System.nanoTime() - t0) / 1e6
        val gridJson = raw.gridJson.ifEmpty { null }
        val grid = TxGrid.from(gridJson)
        val notes = ArrayList(res.notes)
        val final = TxCalibRun.finalCifra(raw.engines, grid, res.parts, raw.chordBeats, notes)
        val built = TxScoreBuilder.build(raw.title, raw.artist, grid, res.parts, final?.first ?: raw.chordBeats, res.labels)
        val saved = ScoreStorage.saveTranscription(context, songId, built.score, displayName, built.barOffset, built.cifra,
            gridJson, final?.second ?: raw.cifraSyncJson?.let { CifraSync.fromJson(it) })
        return Result(saved, listOf(settings.profile.label) + notes, ms)
    }
}
