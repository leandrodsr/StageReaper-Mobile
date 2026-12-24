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
 * compasso por seção. Roda uma vez por áudio (fingerprint do PCM); o resultado fica em `files/grid_unified_v763/`
 * (v7.6.3: só grade unificada entra no cache; regras em [StageGridCache]).
 *
 * Caches antigos: o mapa automático salvo antes desta versão (só o analisador nativo) não tem arquivo aqui, então a
 * faixa é reanalisada na próxima carga e o mapa automático salvo é substituído (MainActivity.persistAutoDetection).
 * Mapa revisado pelo músico nunca é tocado.
 */
object StageGridUnifier {
    // v7.6.3: pasta nova — a v761 podia guardar o JSON nativo (85 do Kamelot); as antigas são apagadas uma vez
    private const val DIR = StageGridCache.DIR
    private const val TIMEOUT_MS = 150_000L
    private var appContext: Context? = null

    /** Lido pelo painel do MAPA DO VS (fora do StageReaperApp: o DEX dele não cresce). */
    val busy = mutableStateOf(false)
    /** V7.7.1: etapa atual do escaneamento (null = parado) — a barra de % do MAPA DO VS lê daqui. */
    val scan = mutableStateOf<MapScan.Stage?>(null)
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
        session.forget(pcmPath)
        setAsk(pcmPath, false)
        val ctx = appContext ?: return
        runCatching { cacheFile(ctx, pcmPath)?.delete() }
    }

    private val recalc = HashSet<String>()
    /** O próximo "Voltar ao automático" deste áudio reanalisa do zero (não restaura nada guardado). */
    @Synchronized fun consumeRecalc(pcmPath: String): Boolean = recalc.remove(pcmPath)

    private fun cacheFile(ctx: Context, pcmPath: String): File? =
        VsTrackFingerprint.compute(File(pcmPath))?.let { cacheFileFor(ctx, it) }

    private fun cacheFileFor(ctx: Context, fp: String): File? {
        val dir = File(ctx.filesDir, DIR)
        if (!dir.isDirectory && !dir.mkdirs()) return null
        return File(dir, fp.replace(':', '_') + ".json")
    }

    /** Mapa unificado já calculado para este áudio (ou null). Usado pelo "Voltar ao automático". */
    fun cached(pcmPath: String): String? {
        val ctx = appContext ?: return null
        return cacheFile(ctx, pcmPath)?.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
            ?.takeIf { StageGridCache.isUnified(it) }
    }

    /**
     * Chamado com o PCM já no motor e SEM mapa revisado (thread de IO). Cache: importa na hora. Sem cache: espera o
     * analisador nativo (referência de oitava, tamanho da faixa), roda a cadeia do Estúdio e importa o escolhido.
     * v7.6.3: [savedAuto]/[savedFingerprint] = automático salvo na faixa, reserva para timeout ou análise sem resultado.
     */
    suspend fun ensure(pcmPath: String, savedAuto: String? = null, savedFingerprint: String = ""): Boolean =
        withContext(Dispatchers.IO) { ensureOnIo(pcmPath, savedAuto, savedFingerprint) }

    private val session = StageGridCache.Session()
    @Volatile private var legacyPurged = false
    @Volatile private var pendingBpm: Float? = null

    /** v7.6.3: Play durante a análise da grade usa o BPM do mapa salvo (o motor ainda está no nativo). */
    fun bpmDuringAnalysis(engineMapBpm: Float): Float = StageGridCache.playBpm(engineMapBpm, pendingBpm)

    private fun purgeLegacy(ctx: Context) {
        if (legacyPurged) return
        legacyPurged = true
        ctx.filesDir.listFiles()?.forEach { f ->
            if (f.isDirectory && StageGridCache.isLegacyDir(f.name)) runCatching { f.deleteRecursively() }
        }
    }

    private fun importReserve(reserve: String?): Boolean {
        if (reserve == null || !NativeAudioBridge.importVsBeatMapJson(reserve)) return false
        note.value = "Grade unificada salva desta faixa em uso" + (BeatMapPayload.parse(reserve)?.let {
            String.format(Locale.US, " (%.3f BPM)", it.bpm) } ?: "") + ". Recalcular grade refaz a análise."
        return true
    }

    private suspend fun ensureOnIo(pcmPath: String, savedAuto: String?, savedFingerprint: String): Boolean {
        val ctx = appContext ?: return false
        purgeLegacy(ctx)
        val fp = VsTrackFingerprint.compute(File(pcmPath)) ?: return false
        val cache = cacheFileFor(ctx, fp) ?: return false
        if (cache.isFile) {
            val json = runCatching { cache.readText() }.getOrNull()
            // v7.6.3: só grade unificada; JSON nativo (85) ou ilegível é apagado e a faixa é reanalisada
            if (json != null && StageGridCache.isUnified(json) && NativeAudioBridge.importVsBeatMapJson(json)) {
                markPublished(pcmPath)
                return true
            }
            cache.delete()
        }
        val reserve = StageGridCache.fallback(savedAuto, savedFingerprint, fp)
        if (!StudioModelStore.isInstalled(ctx, StudioModelStore.Pack.BEAT_THIS)) {
            note.value = "Grade unificada: baixe o pacote Beat This! no Estúdio para o Palco usar a mesma grade (motor nativo em uso)."
            markPublished(pcmPath)
            return false
        }
        // já analisado sem resultado nesta sessão: não refaz a cada carga (sem laço); "Recalcular grade" libera
        if (session.skip(pcmPath)) return importReserve(reserve)
        busy.value = true
        scan.value = MapScan.Stage(0, System.currentTimeMillis(), 0f)
        pendingBpm = BeatMapPayload.parse(reserve)?.bpm
        try {
            StageStudioExtensions.awaitVsBeatMapReady(waitForCurrentAnalysis = true)
            val nativeJson = NativeAudioBridge.exportVsBeatMapJson()
            val ref = BeatMapPayload.parse(nativeJson) ?: return false
            if (ref.isManual) return false
            // v7.6.2: timeout ≠ decisão. Sem terminar, nada vai para o cache
            var finished = false
            val chosen = withTimeoutOrNull(TIMEOUT_MS) { analyze(ctx, pcmPath, ref).also { finished = true } }
            if (!finished) {
                note.value = "A análise da grade não terminou a tempo: o motor segue na grade nativa. Reabra a música para tentar de novo."
                return importReserve(reserve)
            }
            // v7.6.3: nunca grava o nativeJson; sem resultado → reserva salva (o persist só guarda o nativo sem reserva)
            val json = StageGridCache.cacheable(chosen?.json)
            if (json == null) {
                session.markNoResult(pcmPath)
                if (importReserve(reserve)) return true
                markPublished(pcmPath)
                return false
            }
            runCatching { cache.writeText(json) }
            markPublished(pcmPath)
            note.value = "Grade unificada (Beat This! + ADTOF): ${chosen?.summary}$extra"
            return NativeAudioBridge.importVsBeatMapJson(json)
        } finally {
            pendingBpm = null
            scan.value = null
            busy.value = false
        }
    }

    private suspend fun analyze(ctx: Context, pcmPath: String, ref: BeatMapPayload): UnifiedGrid.Result? {
        val work = File(ctx.cacheDir, DIR).apply { mkdirs() }
        val mid = File(work, "mid.f32")
        val side = File(work, "side.f32")
        val mix44 = File(work, "mix44.f32")
        try {
            val durSec = (ref.trackFrames / 48000.0).toFloat()
            scan.value = MapScan.stage(1, durSec)
            if (!StudioTranscribeNative.midSide(pcmPath, 2, mid.absolutePath, side.absolutePath)) return null
            // v7.6: ADTOF ANTES do Beat This! — a oitava (85 × 170) e o Tempo 1 saem dos golpes de bumbo/caixa/prato
            val drums = drumTriples(ctx, pcmPath, mix44)
            val kit = drums?.let { DrumKit.fromTriples(it) }
            val nativeBeats = BeatMapJson.frames(ref.rawJson)?.let { f -> DoubleArray(f.size) { f[it] / 48000.0 } } ?: DoubleArray(0)
            val octave = if (kit != null) DrumOctave.factor(ref.bpm.toDouble(), nativeBeats, kit) else 1
            val refBpm = (ref.bpm.toDouble() * octave).takeIf { (ref.isTrusted || octave == 2) && it > 0.0 }
            scan.value = MapScan.stage(2, durSec)
            val neural = runCatching {
                StudioOnnx.open(null, StudioModelStore.file(ctx, StudioModelStore.Pack.BEAT_THIS).absolutePath, StudioPanelPrefs.accel(ctx)).use { s ->
                    StudioBeatGrid.detect(s.session, mid.absolutePath, refBpm)
                }
            }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e }.getOrNull()
            // v7.6.4: Beat This! fora de qualquer oitava do motor (Abandoned: 111,3 × 135) → refaz sem a referência e só
            // aceita se os golpes do ADTOF encaixarem claramente melhor que na grade nativa ([RejectRescue])
            if (neural?.octave?.fold == BpmOctaveLock.Fold.REJECTED && drums != null && kit != null) {
                return rescueRejected(ctx, mid.absolutePath, drums, kit, nativeBeats, ref)
            }
            if (neural == null || neural.octave?.fold == BpmOctaveLock.Fold.REJECTED || neural.beatSec.size < 16) {
                note.value = "Grade do motor mantida (Beat This! fora da oitava do mapa ou sem batidas)."
                return null
            }
            scan.value = MapScan.stage(3, durSec)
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

    /** v7.6.4: segunda passada do Beat This! SEM refBpm; vale só com o ADTOF confirmando (senão, grade do motor mantida). */
    private suspend fun rescueRejected(
        ctx: Context, midPath: String, drums: FloatArray, kit: DrumKit, nativeBeats: DoubleArray, ref: BeatMapPayload
    ): UnifiedGrid.Result? {
        val free = runCatching {
            StudioOnnx.open(null, StudioModelStore.file(ctx, StudioModelStore.Pack.BEAT_THIS).absolutePath, StudioPanelPrefs.accel(ctx)).use { s ->
                StudioBeatGrid.detect(s.session, midPath, null)
            }
        }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e }.getOrNull()
        val hits = DoubleArray(drums.size / 3) { drums[it * 3].toDouble() }
        val errMap = StudioBeatRefine.fitError(hits, nativeBeats)
        val errFree = if (free != null && free.beatSec.size >= 16) StudioBeatRefine.fitError(hits, free.beatSec) else RejectRescue.RANDOM
        if (free == null || !RejectRescue.accept(errFree, errMap, hits.size, free.bpm)) {
            note.value = String.format(Locale.US, "Grade do motor mantida: Beat This! fora da oitava do mapa e sem confirmação " +
                "do ADTOF (encaixe %.3f × %.3f).", errMap, errFree)
            return null
        }
        val r = buildAnchored(free, kit, hits, ref, 1) ?: return null
        extra += String.format(Locale.US, " • Beat This! sem a referência de %.1f BPM do motor (ADTOF: %.3f × %.3f)", ref.bpm, errFree, errMap)
        return r
    }

    /** Golpes do ADTOF no mix (triplas tempo/tecla GM/ativação; bateria neural da v7.4.11), se o pacote estiver instalado. */
    private suspend fun drumTriples(ctx: Context, pcmPath: String, mix44: File): FloatArray? {
        if (!StudioModelStore.isInstalled(ctx, StudioModelStore.Pack.ADTOF)) return null
        if (!StudioTranscribeNative.pcmToMono44k(pcmPath, 2, mix44.absolutePath)) return null
        val raw = runCatching {
            StudioOnnx.open(null, StudioModelStore.file(ctx, StudioModelStore.Pack.ADTOF).absolutePath, StudioPanelPrefs.accel(ctx)).use { s ->
                StudioDrumNet.transcribe(s.session, mix44.absolutePath)
            }
        }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e }.getOrNull() ?: return null
        return if (raw.size < 48) null else raw
    }
}

/**
 * v7.6.4 — quando o Beat This! cai fora de qualquer oitava do mapa nativo (REJECTED), a grade neural SEM referência só
 * substitui a do motor se os golpes do ADTOF provarem: erro ≤ metade do da grade nativa e ≤ 0,10 (0 = perfeito,
 * 0,25 = aleatório), com bateria suficiente. Bancada: Abandoned 0,054 × 0,233 (aceita, 135 BPM no lugar de 111,3);
 * Spring Yard Zone (único REJECTED entre as calibradas) 0,248 × 0,194 (recusa, motor mantido). NED, Kamelot e Kiss não
 * chegam ao REJECTED (razões 1,028 / 1,008 / 0,989).
 */
object RejectRescue {
    const val MAX_RATIO = 0.5
    const val MAX_ERR = 0.10
    const val MIN_HITS = 64
    const val RANDOM = 0.25

    fun accept(errFree: Double, errMap: Double, hits: Int, freeBpm: Double): Boolean =
        hits >= MIN_HITS && freeBpm in 40.0..250.0 && errFree <= MAX_ERR && errFree <= MAX_RATIO * errMap
}

/**
 * V7.7.1 — progresso do escaneamento do mapa (Palco > Mapa). As etapas são as reais do analisador (preparo → Passagem 1/3
 * ADTOF → 2/3 Beat This! → 3/3 encaixe da grade); DENTRO de cada etapa o avanço é estimado pelo tempo decorrido contra a
 * duração esperada (proporcional à música) e se aproxima do fim da faixa da etapa sem nunca alcançá-lo — nunca fica em 0%
 * e nunca mostra 100% antes de a análise terminar (aí a barra some e volta o estado de sempre).
 */
object MapScan {
    class Stage(val index: Int, val startedAt: Long, val expectedSec: Float)

    /** V7.7.2: altura da barra de % (logo abaixo de "MAPA DO VS", recolhido ou aberto). */
    const val BAR_DP = 7
    const val UPDATING = "Grade anterior · atualizando…"

    /** Palavra de estado do resumo: enquanto escaneia, nada de "Sincronizado" verde — a grade mostrada é a anterior. */
    fun statusWord(busy: Boolean, manual: Boolean, synced: Boolean): String = when {
        busy -> UPDATING
        manual -> "Revisado"
        synced -> "Sincronizado"
        else -> "Confira a grade"
    }

    /** Faixa de % de cada etapa: 0 preparo, 1 ADTOF, 2 Beat This!, 3 encaixe. */
    private val FROM = intArrayOf(0, 5, 45, 90)
    private val TO = intArrayOf(5, 45, 90, 99)
    /** Segundos esperados por segundo de música em cada etapa (S25: ADTOF ~4 s e Beat This! ~10 s para 5 min). */
    private val PER_SEC = floatArrayOf(0.01f, 0.015f, 0.035f, 0.005f)

    fun stage(index: Int, durSec: Float): Stage =
        Stage(index, System.currentTimeMillis(), (durSec.coerceAtLeast(30f) * PER_SEC[index.coerceIn(0, 3)]).coerceAtLeast(1f))

    /** % mostrado (1..99) para a etapa e o tempo decorrido. */
    fun percent(index: Int, elapsedSec: Float, expectedSec: Float): Int {
        val i = index.coerceIn(0, 3)
        val k = 1.0 - Math.exp(-(elapsedSec.coerceAtLeast(0f) / expectedSec.coerceAtLeast(0.1f)).toDouble())
        return (FROM[i] + (TO[i] - FROM[i]) * k * 0.97).toInt().coerceIn(maxOf(1, FROM[i]), TO[i] - 1)
    }

    fun label(index: Int): String = when (index) {
        1 -> "Passagem 1/3 • bateria (ADTOF)"
        2 -> "Passagem 2/3 • batidas (Beat This!)"
        3 -> "Passagem 3/3 • encaixe da grade"
        else -> "Preparando o áudio"
    }
}
