package com.stagereaper.console

import android.content.Context
import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.TxNote
import java.io.File
import java.util.Locale
import kotlin.math.sqrt

/**
 * v7.4 — fim da transcrição: monta o cache bruto ([TxRaw]), grava na pasta da música e passa pelo pós-processamento
 * calibrado ([TxCalibPipeline]). A regeneração ([TxRegen]) usa exatamente o mesmo caminho a partir do cache.
 */
object TxCalibRun {

    internal class Inputs(
        val vsPcm: String?,
        val work: File,
        val grid: TxGrid,
        val gridJson: String?,
        val parts: List<Pair<Part, List<TxNote>>>,
        /** As primeiras [muCount] pistas de [parts] vieram do MuScriptor. */
        val muCount: Int,
        val chordBeats: List<String?>?,
        val cifraSync: CifraSync?,
        val mu: StudioTranscriber.MuRun,
        val muParts: Set<Part>,
        val moved: Set<Long>,
        val soloFresh: List<TxNote>,
        val soloSec: List<Pair<Double, Double>>,
        val voiceCurve: FloatArray?,
        val vocalPath: String?
    ) {
        /** V7.5 (S25 F7): sincronia da cifra refeita das pistas finais (null = a da transcrição vale). */
        var cifraSyncOut: CifraSync? = null
        /** V7.5: notas que de fato entraram na Cifra final (pós-filtros) — vai para "Motores executados". */
        var finalChordNotes: Int? = null
    }

    internal suspend fun finish(context: Context, req: StudioTranscriber.Request, x: Inputs, report: MutableList<String>): TxScoreBuilder.Built {
        val curve = x.voiceCurve ?: if (req.calib.expression && x.vocalPath != null) extractCurve(context, req.accel, x.vocalPath) else null
        // v7.6.7: mesmo vs22 carimbado pelo VS da transcrição (antes reaproveitava o "vs22.f32" de outro VS)
        val vs22 = if (x.vsPcm != null) TxDerived.vs22(x.work, x.vsPcm) else File(x.work, "vs22.f32")
        val haveVs22 = x.vsPcm != null && TxDerived.ensure(vs22) { StudioTranscribeNative.pcmToMono22k(x.vsPcm, 2, it) }
        val onsets = if (haveVs22) StudioTranscribeNative.onsets(vs22.absolutePath, 2.0f).map { it.toDouble() }.toDoubleArray() else null
        val env = if (haveVs22) envelope(StudioTranscriber.readF32Public(vs22.absolutePath)) else null
        val engines = enginesKey(context, req, x.mu.used)
        val key = runCatching { TxRaw.keyOf(x.vsPcm?.let { File(it) }, req.beatMapJson, engines) }.getOrDefault("")
        val slots = x.parts.mapIndexed { i, (p, ns) -> TxRaw.Slot(p, i < x.muCount, if (i < x.muCount) emptyList() else ns) }
        val mu = if (x.muCount > 0 && x.mu.chunks.isNotEmpty())
            TxRaw.Mu(x.mu.chunks, x.mu.voiceFound, x.moved, Part.KEYS in x.muParts, x.soloFresh, x.soloSec, x.mu.relabel) else null
        // MuScriptor sem tokens (não deveria acontecer): as pistas dele ficam como notas prontas
        val safeSlots = if (mu == null) x.parts.map { (p, ns) -> TxRaw.Slot(p, false, ns) } else slots
        val raw = TxRaw(key, engines, req.title, req.artist, x.gridJson ?: x.grid.json ?: "", x.chordBeats, x.cifraSync?.toJson(),
            safeSlots, mu, curve, onsets, env)
        ScoreStorage.songDir(context, req.songId)?.let { dir ->
            runCatching { dir.mkdirs(); TxRaw.write(File(dir, TxRaw.FILE), raw) }
                .onFailure { report.add("Cache bruto não gravado (${it.message ?: it.javaClass.simpleName}) — chaves do Estúdio exigem nova transcrição.") }
        }
        val t0 = System.nanoTime()
        val res = TxCalibPipeline.run(raw, req.calib)
        report.add(String.format(Locale.US, "Pós-processamento: %s em %.0f ms.", req.calib.profile.label, (System.nanoTime() - t0) / 1e6))
        report.addAll(res.notes)
        val final = finalCifra(engines, x.grid, res.parts, x.chordBeats, report)
        if (final != null) { x.cifraSyncOut = final.second; x.finalChordNotes = NoteChords.harmonicNotes(res.parts).size }
        return TxScoreBuilder.build(req.title, req.artist, x.grid, res.parts, final?.first ?: x.chordBeats, res.labels)
    }

    /**
     * V7.5 (S25 F7): com a Cifra por "Notas transcritas", refaz os acordes das pistas finais (mesma lista do SYNTH/MIDI e
     * de "Pistas finais"). null = cifra por Basic Pitch / sem cifra / decodificador indisponível (fica a da transcrição).
     */
    fun finalCifra(
        engines: String, grid: TxGrid, parts: List<Pair<Part, List<TxNote>>>, chordBeats: List<String?>?, report: MutableList<String>?
    ): Pair<List<String?>, CifraSync>? {
        if (chordBeats == null || !NoteChords.byNotesEngine(engines)) return null
        val r = runCatching { NoteChords.fromParts(grid, parts) }.getOrNull() ?: return null
        val flips = r.first.zipWithNext().count { (a, b) -> a != b }
        report?.add("Cifra (notas finais): ${NoteChords.harmonicNotes(parts).size} notas — as mesmas das pistas finais; trocas $flips.")
        return r
    }

    /** RMS por quadro de 10 ms do VS mono 22,05 kHz (envelope para as emendas). */
    fun envelope(x: FloatArray, sampleRate: Int = 22050): FloatArray {
        val hop = sampleRate / 100
        val n = x.size / hop
        return FloatArray(n) { f ->
            var s = 0.0
            val a = f * hop
            for (i in a until a + hop) s += x[i].toDouble() * x[i]
            sqrt(s / hop).toFloat()
        }
    }

    /** Pedido + motores + versões dos modelos (sha do pacote embutido no app) que geraram o cache. */
    fun enginesKey(context: Context, req: StudioTranscriber.Request, mu: StudioMuScriptorStore.Variant?): String {
        val packs = StudioModelStore.Pack.entries.filter { StudioModelStore.isInstalled(context, it) }.map { it.name }
        return enginesKey(req.source.name, req.parts.map { it.name }.sorted(), req.engines.entries.map { "${it.key.name}=${it.value.name}" }.sorted(),
            req.soloBars.joinToString(), mu?.name, packs)
    }

    fun enginesKey(source: String, parts: List<String>, engines: List<String>, solo: String, mu: String?, packs: List<String>): String {
        val models = packs.sorted().joinToString(";") { n ->
            val p = runCatching { StudioModelStore.Pack.valueOf(n) }.getOrNull()
            "$n=${p?.sha256 ?: "?"}"
        }
        val muSha = mu?.let { n -> runCatching { StudioMuScriptorStore.Variant.valueOf(n) }.getOrNull()?.assets?.joinToString(",") { it.sha256 } }
        return "v1|$source|${parts.joinToString(",")}|${engines.joinToString(",")}|solo=$solo|mu=$mu:${muSha ?: "-"}|$models"
    }

    /** Curva f0 (cents) do stem de voz só para a expressão — quando a voz veio do MuScriptor e o f0 não rodou. */
    private suspend fun extractCurve(context: Context, accel: StudioAccel, path: String): FloatArray? = runCatching {
        val rmvpe = StudioModelStore.isInstalled(context, StudioModelStore.Pack.RMVPE)
        val pack = if (rmvpe) StudioModelStore.Pack.RMVPE else StudioModelStore.Pack.PESTO
        if (!StudioModelStore.isInstalled(context, pack)) return@runCatching null
        StudioOnnx.open(null, StudioModelStore.file(context, pack).absolutePath, accel).use { s ->
            if (rmvpe) RmvpeVocalExtractor.f0(s.session, path)?.let { (hz, cf) -> TxF0Curve.cents(hz, cf, RmvpeVocalExtractor.THRESHOLD) }
            else StudioPitchNet.f0(s.session, path, {}, true)?.let { (hz, cf) -> TxF0Curve.cents(hz, cf, 0.4f) }
        }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
}
