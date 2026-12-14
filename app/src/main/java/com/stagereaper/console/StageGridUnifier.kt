package com.stagereaper.console

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale

/**
 * v7.5 — executor da grade unificada no Palco (MAPA DO VS / Detecção automática), na MESMA cadeia do Estúdio:
 * Beat This! (trava de oitava + refinamento) → golpes do ADTOF no mix → regra única de escolha → `.beatmap v5` com
 * compasso por seção. Roda uma vez por áudio (fingerprint do PCM); o resultado fica em `files/grid_unified_v761/`.
 *
 * Caches antigos: o mapa automático salvo antes desta versão (só o analisador nativo) não tem arquivo aqui, então a
 * faixa é reanalisada na próxima carga e o mapa automático salvo é substituído (MainActivity.persistAutoDetection).
 * Mapa revisado pelo músico nunca é tocado.
 */
object StageGridUnifier {
    // v7.6.1: pasta nova = cada áudio é refeito uma vez (Steady-First e pico falso; v7.6: oitava/Tempo 1 pelo ADTOF)
    private const val DIR = "grid_unified_v761"
    private const val TIMEOUT_MS = 150_000L
    private var appContext: Context? = null

    /** Lido pelo painel do MAPA DO VS (fora do StageReaperApp: o DEX dele não cresce). */
    val busy = mutableStateOf(false)
    val note = mutableStateOf("")

    fun attach(context: Context) {
        appContext = context.applicationContext
        CompoundTurn.attach(context.applicationContext)    // v7.5.2: chave Virada Composta salva → motor
        StageLoopCues.attach(context.applicationContext)   // v7.6: Hot Cues por áudio
    }

    // v7.5.1: o que a carga publicou no motor e o persist deve guardar (sem comparar JSON a cada carga — regressão v7.5)
    private val published = HashSet<String>()
    private val healed = HashSet<String>()
    /** Áudios com revisão manual intencional em cima de mapa corrompido: o painel pede confirmação. */
    val askHeal = mutableStateOf<Set<String>>(emptySet())

    @Synchronized fun markPublished(pcmPath: String) { published.add(pcmPath) }
    @Synchronized fun consumePublished(pcmPath: String): Boolean = published.remove(pcmPath)
    @Synchronized fun markHealed(pcmPath: String) { healed.add(pcmPath) }
    @Synchronized fun consumeHealed(pcmPath: String): Boolean = healed.remove(pcmPath)
    fun setAsk(pcmPath: String, ask: Boolean) {
        askHeal.value = if (ask) askHeal.value + pcmPath else askHeal.value - pcmPath
    }

    /** "Recalcular grade": apaga a grade unificada guardada deste áudio (a próxima carga/restauração refaz). */
    fun invalidate(pcmPath: String) {
        synchronized(this) { recalc.add(pcmPath) }
        setAsk(pcmPath, false)
        val ctx = appContext ?: return
        runCatching { cacheFile(ctx, pcmPath)?.delete() }
    }

    private val recalc = HashSet<String>()
    /** O próximo "Voltar ao automático" deste áudio reanalisa do zero (não restaura nada guardado). */
    @Synchronized fun consumeRecalc(pcmPath: String): Boolean = recalc.remove(pcmPath)

    private fun cacheFile(ctx: Context, pcmPath: String): File? {
        val fp = VsTrackFingerprint.compute(File(pcmPath)) ?: return null
        val dir = File(ctx.filesDir, DIR)
        if (!dir.isDirectory && !dir.mkdirs()) return null
        return File(dir, fp.replace(':', '_') + ".json")
    }

    /** Mapa unificado já calculado para este áudio (ou null). Usado pelo "Voltar ao automático". */
    fun cached(pcmPath: String): String? {
        val ctx = appContext ?: return null
        return cacheFile(ctx, pcmPath)?.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
    }

    /**
     * Chamado com o PCM já no motor e SEM mapa revisado (thread de IO). Cache: importa na hora. Sem cache: espera o
     * analisador nativo (referência de oitava, tamanho da faixa), roda a cadeia do Estúdio e importa o escolhido.
     */
    suspend fun ensure(pcmPath: String): Boolean = withContext(Dispatchers.IO) { ensureOnIo(pcmPath) }

    private suspend fun ensureOnIo(pcmPath: String): Boolean {
        val ctx = appContext ?: return false
        val cache = cacheFile(ctx, pcmPath) ?: return false
        if (cache.isFile) {
            val json = runCatching { cache.readText() }.getOrNull()
            if (json != null && NativeAudioBridge.importVsBeatMapJson(json)) {
                markPublished(pcmPath)
                return true
            }
            cache.delete()
        }
        if (!StudioModelStore.isInstalled(ctx, StudioModelStore.Pack.BEAT_THIS)) {
            note.value = "Grade unificada: baixe o pacote Beat This! no Estúdio para o Palco usar a mesma grade (motor nativo em uso)."
            markPublished(pcmPath)
            return false
        }
        busy.value = true
        try {
            StageStudioExtensions.awaitVsBeatMapReady(waitForCurrentAnalysis = true)
            val nativeJson = NativeAudioBridge.exportVsBeatMapJson()
            val ref = BeatMapPayload.parse(nativeJson) ?: return false
            if (ref.isManual) return false
            // v7.6.2: timeout ≠ decisão. Sem terminar, nada vai para o cache (antes o 85 nativo ficava salvo para sempre)
            var finished = false
            val chosen = withTimeoutOrNull(TIMEOUT_MS) { analyze(ctx, pcmPath, ref).also { finished = true } }
            if (!finished) {
                note.value = "A análise da grade não terminou a tempo: o motor segue na grade nativa. Reabra a música para tentar de novo."
                return false
            }
            val json = chosen?.json ?: nativeJson
            runCatching { cache.writeText(json) }
            markPublished(pcmPath)
            note.value = if (chosen != null) "Grade unificada (Beat This! + ADTOF): ${chosen.summary}$extra" else note.value
            return chosen != null && NativeAudioBridge.importVsBeatMapJson(json)
        } finally {
            busy.value = false
        }
    }

    private suspend fun analyze(ctx: Context, pcmPath: String, ref: BeatMapPayload): UnifiedGrid.Result? {
        val work = File(ctx.cacheDir, DIR).apply { mkdirs() }
        val mid = File(work, "mid.f32")
        val side = File(work, "side.f32")
        val mix44 = File(work, "mix44.f32")
        try {
            if (!StudioTranscribeNative.midSide(pcmPath, 2, mid.absolutePath, side.absolutePath)) return null
            // v7.6: ADTOF ANTES do Beat This! — a oitava (85 × 170) e o Tempo 1 saem dos golpes de bumbo/caixa/prato
            val drums = drumTriples(ctx, pcmPath, mix44)
            val kit = drums?.let { DrumKit.fromTriples(it) }
            val nativeBeats = BeatMapJson.frames(ref.rawJson)?.let { f -> DoubleArray(f.size) { f[it] / 48000.0 } } ?: DoubleArray(0)
            val octave = if (kit != null) DrumOctave.factor(ref.bpm.toDouble(), nativeBeats, kit) else 1
            val refBpm = (ref.bpm.toDouble() * octave).takeIf { (ref.isTrusted || octave == 2) && it > 0.0 }
            val neural = runCatching {
                StudioOnnx.open(null, StudioModelStore.file(ctx, StudioModelStore.Pack.BEAT_THIS).absolutePath, StudioAccel.AUTO).use { s ->
                    StudioBeatGrid.detect(s.session, mid.absolutePath, refBpm)
                }
            }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e }.getOrNull()
            if (neural == null || neural.octave?.fold == BpmOctaveLock.Fold.REJECTED || neural.beatSec.size < 16) {
                note.value = "Grade do motor mantida (Beat This! fora da oitava do mapa ou sem batidas)."
                return null
            }
            val hits = drums?.let { raw -> DoubleArray(raw.size / 3) { raw[it * 3].toDouble() } }
                ?: StudioTranscribeNative.drums(mid.absolutePath, false, 1f).let { raw -> DoubleArray(raw.size / 3) { raw[it * 3].toDouble() } }
            val errMap = StudioBeatRefine.fitError(hits, nativeBeats)
            val errNeural = StudioBeatRefine.fitError(hits, neural.beatSec)
            // v7.5.1: + contagem de batidas (o motor sem forçar perde 3 batidas no 12/8 do NED e ainda encaixava bem)
            val drift = StudioBeatRefine.beatCountDrift(neural.beatSec, nativeBeats, hits)
            // v7.6: com a oitava corrigida pelo ADTOF a grade do motor está no meio-tempo: a neural vence sempre
            if (octave == 1 && !StudioBeatRefine.chooseNeural(neural.stable, !ref.isTrusted, errNeural, errMap, drift)) {
                note.value = String.format(Locale.US, "Grade do motor mantida: encaixe %.3f × Beat This! %.3f, %.1f batida(s) de " +
                    "diferença (mesma regra do Estúdio).", errMap, errNeural, drift)
                return null
            }
            return buildAnchored(neural, kit, hits, ref, octave)
        } finally {
            mid.delete()
            side.delete()
            mix44.delete()
        }
    }

    /** v7.6: Tempo 1 pelo ADTOF + régua até 0:00, e a nota do painel com a oitava/âncora usadas. */
    private fun buildAnchored(neural: StudioBeatGrid.Neural, kit: DrumKit?, hits: DoubleArray, ref: BeatMapPayload, octave: Int): UnifiedGrid.Result? {
        val anchor = kit?.let { DrumAnchor.anchor(neural.beatSec, neural.downbeatIndex, it, neural.meter) }
        val (all, added) = DrumAnchor.projectBack(neural.beatSec)
        val phase = (anchor?.phase ?: neural.downbeatIndex) + added
        val beats = UnifiedGrid.fromDownbeat(all, phase, neural.meter)
        val r = UnifiedGrid.build(beats, neural.meter, hits, ref.trackFrames, ref.firstAudibleSample, drumHits = kit?.kickSnare) ?: return null
        extra = (if (octave == 2) String.format(Locale.US, " • oitava pelo ADTOF: %.1f → %.1f BPM", ref.bpm, r.bpm) else "") +
            when (anchor?.source) {
                "adtof" -> " • Tempo 1 pelo ADTOF"
                "agree" -> " • Tempo 1 confirmado pela bateria"
                else -> ""
            }
        return r
    }

    @Volatile private var extra = ""

    /** Golpes do ADTOF no mix (triplas tempo/tecla GM/ativação; bateria neural da v7.4.11), se o pacote estiver instalado. */
    private suspend fun drumTriples(ctx: Context, pcmPath: String, mix44: File): FloatArray? {
        if (!StudioModelStore.isInstalled(ctx, StudioModelStore.Pack.ADTOF)) return null
        if (!StudioTranscribeNative.pcmToMono44k(pcmPath, 2, mix44.absolutePath)) return null
        val raw = runCatching {
            StudioOnnx.open(null, StudioModelStore.file(ctx, StudioModelStore.Pack.ADTOF).absolutePath, StudioAccel.AUTO).use { s ->
                StudioDrumNet.transcribe(s.session, mix44.absolutePath)
            }
        }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e }.getOrNull() ?: return null
        return if (raw.size < 48) null else raw
    }
}
